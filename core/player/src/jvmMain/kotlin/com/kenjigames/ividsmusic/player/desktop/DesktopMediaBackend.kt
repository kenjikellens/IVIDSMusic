package com.kenjigames.ividsmusic.player.desktop

import com.kenjigames.ividsmusic.domain.model.EqualizerPreset
import javafx.beans.value.ChangeListener
import javafx.scene.media.Media
import javafx.scene.media.MediaPlayer
import javafx.util.Duration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import java.io.Closeable
import java.io.File
import java.net.URI
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume

/**
 * Abstraction over desktop media player creation enabling deterministic JVM tests without audio hardware.
 * Implemented in production by [JavaFxMediaBackend] using OpenJFX 17.0.12.
 */
internal interface DesktopMediaBackend {

    /**
     * Creates a native playback handle for [mediaUri] with optional HTTP [headers], [initialVolume], and [cacheKeyHint].
     * Binds lifecycle [callbacks] and begins playback, returning [Result.failure] on initialization errors.
     */
    suspend fun createAndStart(
        mediaUri: String,
        headers: Map<String, String>,
        initialVolume: Float,
        callbacks: MediaHandleCallbacks,
        cacheKeyHint: String? = null,
    ): Result<DesktopMediaHandle>
}

/**
 * Lifecycle-managed handle to an active desktop audio player instance.
 * Guarantees deterministic teardown via [stop] followed by [dispose].
 */
internal interface DesktopMediaHandle {

    /**
     * Starts or resumes audio output on the underlying desktop player.
     * Safe no-op once [dispose] has completed.
     */
    fun play()

    /**
     * Pauses audio output on the underlying desktop player without releasing native resources.
     * Safe no-op once [dispose] has completed.
     */
    fun pause()

    /**
     * Seeks playback cursor to [positionMs] milliseconds on the underlying desktop player.
     * Safe no-op once [dispose] has completed.
     */
    fun seekTo(positionMs: Long)

    /**
     * Applies normalized [volume] (`0.0f..1.0f`) to the underlying desktop player.
     * Safe no-op once [dispose] has completed.
     */
    fun setVolume(volume: Float)

    /**
     * Stops active audio output before [dispose] releases native resources.
     * Safe no-op once [dispose] has completed.
     */
    fun stop()

    /**
     * Detaches listeners, disposes native GStreamer/JavaFX media resources, and closes auxiliary sockets.
     * Must be idempotent and safe to invoke in `finally` blocks even if [stop] throws.
     */
    fun dispose()

    /**
     * Returns current playback position in milliseconds, or `0L` when unknown or disposed.
     * Used by the 250ms position polling coroutine in [DesktopAudioEngine].
     */
    fun currentPositionMs(): Long

    /**
     * Returns total track duration in milliseconds, or `0L` when unknown or disposed.
     * Guards against JavaFX `Duration.UNKNOWN` and `Duration.INDEFINITE`.
     */
    fun durationMs(): Long

    /**
     * Applies [preset] equalizer gain bands to the active desktop audio pipeline.
     * Default no-op for headless JVM test handles.
     */
    fun applyEqualizer(preset: EqualizerPreset) {}
}

/**
 * Callback bundle forwarded from a [DesktopMediaHandle] into [DesktopAudioEngine].
 * All callbacks are generation-checked inside [DesktopAudioEngine] to reject stale events.
 */
internal data class MediaHandleCallbacks(
    val onReady: (durationMs: Long) -> Unit,
    val onPlaying: (durationMs: Long) -> Unit,
    val onPaused: () -> Unit,
    val onStalled: () -> Unit,
    val onEndOfMedia: () -> Unit,
    val onError: (Throwable) -> Unit,
)

/**
 * Production [DesktopMediaBackend] powered by OpenJFX 17.0.12 `Media` and `MediaPlayer`.
 * Starts [JavaFxRuntime] idempotently and bridges custom HTTP headers via [LocalHeaderProxy] when needed.
 */
internal class JavaFxMediaBackend : DesktopMediaBackend {

    /**
     * Initializes the JavaFX toolkit, prepares a cached `.mp3` URI via [DesktopAudioCacheTranscoder] (falling back
     * to [LocalHeaderProxy] when `ffmpeg` is absent), and starts `MediaPlayer`. Fails fast if remote transcode fails.
     */
    override suspend fun createAndStart(
        mediaUri: String,
        headers: Map<String, String>,
        initialVolume: Float,
        callbacks: MediaHandleCallbacks,
        cacheKeyHint: String?,
    ): Result<DesktopMediaHandle> {
        JavaFxRuntime.ensureStarted().getOrElse { failure ->
            return Result.failure(failure)
        }

        val isRemoteHttp = mediaUri.startsWith("http://", ignoreCase = true) ||
            mediaUri.startsWith("https://", ignoreCase = true)
        val cachedLocalMp3Uri = DesktopAudioCacheTranscoder.findCachedFileUri(
            mediaUri = mediaUri,
            cacheKeyHint = cacheKeyHint,
        )
        val fastStartHeadUri = if (cachedLocalMp3Uri == null && isRemoteHttp) {
            DesktopAudioCacheTranscoder.prepareFastStartHeadMp3(
                mediaUri = mediaUri,
                headers = headers,
                cacheKeyHint = cacheKeyHint,
            )
        } else {
            null
        }
        val preparedLocalMp3Uri = when {
            cachedLocalMp3Uri != null -> cachedLocalMp3Uri
            fastStartHeadUri == null && !isRemoteHttp -> DesktopAudioCacheTranscoder.prepareJavaFxCompatibleUri(
                mediaUri = mediaUri,
                headers = headers,
                cacheKeyHint = cacheKeyHint,
            )
            else -> null
        }
        val headerProxy = if (preparedLocalMp3Uri == null && fastStartHeadUri == null && (isRemoteHttp || headers.isNotEmpty())) {
            try {
                LocalHeaderProxy(targetUrl = mediaUri, headers = headers)
            } catch (throwable: Throwable) {
                return Result.failure(throwable)
            }
        } else {
            null
        }
        val effectiveUri = preparedLocalMp3Uri ?: fastStartHeadUri ?: headerProxy?.localUrl ?: mediaUri

        return suspendCancellableCoroutine { continuation ->
            continuation.invokeOnCancellation {
                runCatching { headerProxy?.close() }
                deleteHeadTempFile(fastStartHeadUri)
            }
            JavaFxRuntime.runOnFxThread {
                if (!continuation.isActive) {
                    runCatching { headerProxy?.close() }
                    deleteHeadTempFile(fastStartHeadUri)
                    return@runOnFxThread
                }
                var media: Media? = null
                var player: MediaPlayer? = null
                try {
                    val createdMedia = Media(effectiveUri)
                    media = createdMedia
                    val createdPlayer = MediaPlayer(createdMedia)
                    player = createdPlayer
                    val handle = JavaFxMediaHandle(
                        initialMedia = createdMedia,
                        initialPlayer = createdPlayer,
                        proxy = headerProxy,
                        callbacks = callbacks,
                        fastStartHeadUri = fastStartHeadUri,
                        fullRemoteUri = if (fastStartHeadUri != null) mediaUri else null,
                        fullRemoteHeaders = headers,
                        cacheKeyHint = cacheKeyHint,
                        initialVolume = initialVolume,
                    )
                    if (!continuation.isActive) {
                        handle.dispose()
                        return@runOnFxThread
                    }
                    createdPlayer.volume = initialVolume.toDouble()
                    createdPlayer.isAutoPlay = true
                    createdPlayer.play()
                    continuation.resume(Result.success(handle))
                } catch (throwable: Throwable) {
                    runCatching { player?.dispose() }
                    runCatching { headerProxy?.close() }
                    deleteHeadTempFile(fastStartHeadUri)
                    media?.onError = null
                    if (continuation.isActive) {
                        continuation.resume(Result.failure(throwable))
                    }
                }
            }
        }
    }

    /**
     * Deletes a temporary `head_*.mp3` file URI if present on disk.
     */
    private fun deleteHeadTempFile(headUri: String?) {
        if (headUri.isNullOrBlank() || !headUri.startsWith("file:", ignoreCase = true)) return
        runCatching { File(URI(headUri)).delete() }
    }

    /**
     * Wraps a single JavaFX `Media` / `MediaPlayer` pair and optional [LocalHeaderProxy] for deterministic disposal.
     * Executes JavaFX control calls on the FX Application Thread and guards against post-disposal invocations.
     */
    private class JavaFxMediaHandle(
        initialMedia: Media,
        initialPlayer: MediaPlayer,
        private val proxy: Closeable?,
        private val callbacks: MediaHandleCallbacks,
        private val fastStartHeadUri: String? = null,
        private val fullRemoteUri: String? = null,
        private val fullRemoteHeaders: Map<String, String> = emptyMap(),
        private val cacheKeyHint: String? = null,
        initialVolume: Float = 1.0f,
    ) : DesktopMediaHandle {

        private val disposed = AtomicBoolean(false)
        private val handleScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        @Volatile private var media: Media = initialMedia
        @Volatile private var player: MediaPlayer = initialPlayer
        @Volatile private var fallbackProxy: LocalHeaderProxy? = null
        @Volatile private var isPlayingHead: Boolean = fastStartHeadUri != null
        @Volatile private var fullMp3Uri: String? = null
        @Volatile private var fullPrepareJob: Job? = null
        private val swapStarted = AtomicBoolean(false)
        @Volatile private var shouldBePlaying: Boolean = true
        @Volatile private var currentVolume: Float = initialVolume
        @Volatile private var activePreset: EqualizerPreset = EqualizerPreset.FLAT
        @Volatile private var cachedPositionMs: Long = 0L
        @Volatile private var cachedDurationMs: Long = 0L

        private val positionListener = ChangeListener<Duration> { _, _, newTime ->
            if (!disposed.get()) cachedPositionMs = toValidMillis(newTime)
        }

        private val durationListener = ChangeListener<Duration> { _, _, newDuration ->
            if (!disposed.get() && !isPlayingHead) cachedDurationMs = toValidMillis(newDuration)
        }

        private val statusListener = ChangeListener<MediaPlayer.Status> { _, _, newStatus ->
            if (disposed.get()) return@ChangeListener
            if (newStatus == MediaPlayer.Status.HALTED) {
                val error = player.error ?: IllegalStateException("JavaFX MediaPlayer halted unexpectedly")
                callbacks.onError(error)
            }
        }

        init {
            attachListeners(initialMedia, initialPlayer, isHead = isPlayingHead)
            if (isPlayingHead && fullRemoteUri != null) {
                fullPrepareJob = handleScope.launch {
                    val prepared = DesktopAudioCacheTranscoder.prepareJavaFxCompatibleUri(
                        mediaUri = fullRemoteUri,
                        headers = fullRemoteHeaders,
                        cacheKeyHint = cacheKeyHint,
                    )
                    if (!disposed.get()) {
                        fullMp3Uri = prepared
                    }
                }
            }
        }

        /**
         * Attaches lifecycle, position, and completion listeners to [targetMedia] and [targetPlayer].
         */
        private fun attachListeners(
            targetMedia: Media,
            targetPlayer: MediaPlayer,
            isHead: Boolean,
            initialSeekOnReadyMs: Long = 0L,
        ) {
            targetMedia.onError = Runnable {
                if (disposed.get()) return@Runnable
                val error = targetMedia.error ?: IllegalStateException("JavaFX Media error")
                callbacks.onError(error)
            }
            targetPlayer.onError = Runnable {
                if (disposed.get()) return@Runnable
                val error = targetPlayer.error ?: IllegalStateException("JavaFX MediaPlayer error")
                callbacks.onError(error)
            }
            targetPlayer.onReady = Runnable {
                if (disposed.get()) return@Runnable
                if (initialSeekOnReadyMs > 0L) {
                    targetPlayer.seek(Duration.millis(initialSeekOnReadyMs.toDouble()))
                    if (shouldBePlaying) {
                        targetPlayer.play()
                    }
                }
                callbacks.onReady(durationMs())
            }
            targetPlayer.onPlaying = Runnable {
                if (!disposed.get()) callbacks.onPlaying(durationMs())
            }
            targetPlayer.onPaused = Runnable {
                if (!disposed.get()) callbacks.onPaused()
            }
            targetPlayer.onStalled = Runnable {
                if (!disposed.get()) callbacks.onStalled()
            }
            targetPlayer.onEndOfMedia = Runnable {
                if (disposed.get()) return@Runnable
                if (isHead) {
                    val handoffPos = cachedPositionMs.coerceAtLeast(toValidMillis(targetPlayer.totalDuration))
                    triggerSwapToFullPlayer(seekMs = handoffPos)
                } else {
                    callbacks.onEndOfMedia()
                }
            }
            targetPlayer.statusProperty().addListener(statusListener)
            targetPlayer.currentTimeProperty().addListener(positionListener)
            targetPlayer.totalDurationProperty().addListener(durationListener)
        }

        /**
         * Detaches listeners and disposes [oldMedia] / [oldPlayer] safely on the JavaFX Application Thread.
         */
        private fun detachAndDisposePlayer(oldMedia: Media, oldPlayer: MediaPlayer) {
            oldMedia.onError = null
            oldPlayer.onError = null
            oldPlayer.onReady = null
            oldPlayer.onPlaying = null
            oldPlayer.onPaused = null
            oldPlayer.onStalled = null
            oldPlayer.onEndOfMedia = null
            runCatching {
                oldPlayer.statusProperty().removeListener(statusListener)
                oldPlayer.currentTimeProperty().removeListener(positionListener)
                oldPlayer.totalDurationProperty().removeListener(durationListener)
            }
            runCatching { oldPlayer.stop() }
            runCatching { oldPlayer.dispose() }
        }

        /**
         * Transitions playback from the 15s fast-start head file to the full cached `.mp3` at [seekMs].
         */
        private fun triggerSwapToFullPlayer(seekMs: Long) {
            if (disposed.get() || !swapStarted.compareAndSet(false, true)) return
            handleScope.launch {
                val job = fullPrepareJob
                if (fullMp3Uri == null && job != null && job.isActive) {
                    callbacks.onStalled()
                    runCatching { job.join() }
                }
                var resolvedFullUri = fullMp3Uri
                var swapProxy: LocalHeaderProxy? = null
                if (resolvedFullUri == null && fullRemoteUri != null && !disposed.get()) {
                    swapProxy = runCatching {
                        LocalHeaderProxy(targetUrl = fullRemoteUri, headers = fullRemoteHeaders)
                    }.getOrNull()
                    resolvedFullUri = swapProxy?.localUrl
                }
                if (disposed.get()) {
                    runCatching { swapProxy?.close() }
                    return@launch
                }
                if (resolvedFullUri == null) {
                    callbacks.onError(IllegalStateException("Failed to prepare full desktop audio stream"))
                    return@launch
                }
                runCatching { fallbackProxy?.close() }
                fallbackProxy = swapProxy
                JavaFxRuntime.runOnFxThread {
                    if (disposed.get()) {
                        runCatching { swapProxy?.close() }
                        return@runOnFxThread
                    }
                    val prevMedia = media
                    val prevPlayer = player
                    try {
                        val nextMedia = Media(resolvedFullUri)
                        val nextPlayer = MediaPlayer(nextMedia)
                        isPlayingHead = false
                        media = nextMedia
                        player = nextPlayer
                        attachListeners(nextMedia, nextPlayer, isHead = false, initialSeekOnReadyMs = seekMs)
                        nextPlayer.volume = currentVolume.toDouble()
                        applyEqualizerOnPlayer(nextPlayer, activePreset)
                        nextPlayer.isAutoPlay = shouldBePlaying
                        if (shouldBePlaying) {
                            nextPlayer.play()
                        }
                        detachAndDisposePlayer(prevMedia, prevPlayer)
                        deleteHeadFileIfPresent()
                    } catch (throwable: Throwable) {
                        runCatching { swapProxy?.close() }
                        callbacks.onError(throwable)
                    }
                }
            }
        }

        /**
         * Deletes the temporary fast-start head `.mp3` file once swapped or disposed.
         */
        private fun deleteHeadFileIfPresent() {
            val headUri = fastStartHeadUri ?: return
            if (!headUri.startsWith("file:", ignoreCase = true)) return
            runCatching { File(URI(headUri)).delete() }
        }

        /**
         * Resumes playback on the JavaFX Application Thread when handle is still active.
         * Safely ignored after [dispose].
         */
        override fun play() {
            if (disposed.get()) return
            shouldBePlaying = true
            JavaFxRuntime.runOnFxThread {
                if (!disposed.get()) player.play()
            }
        }

        /**
         * Pauses playback on the JavaFX Application Thread when handle is still active.
         * Safely ignored after [dispose].
         */
        override fun pause() {
            if (disposed.get()) return
            shouldBePlaying = false
            JavaFxRuntime.runOnFxThread {
                if (!disposed.get()) player.pause()
            }
        }

        /**
         * Seeks the JavaFX player cursor to [positionMs] milliseconds, swapping to the full track if needed.
         */
        override fun seekTo(positionMs: Long) {
            if (disposed.get()) return
            if (isPlayingHead && (fullMp3Uri != null || positionMs >= 8_500L)) {
                cachedPositionMs = positionMs
                triggerSwapToFullPlayer(seekMs = positionMs)
                return
            }
            JavaFxRuntime.runOnFxThread {
                if (!disposed.get()) player.seek(Duration.millis(positionMs.toDouble()))
            }
        }

        /**
         * Sets JavaFX player volume on the FX thread.
         * Safely ignored after [dispose].
         */
        override fun setVolume(volume: Float) {
            if (disposed.get()) return
            currentVolume = volume
            JavaFxRuntime.runOnFxThread {
                if (!disposed.get()) player.volume = volume.toDouble()
            }
        }

        /**
         * Applies a 5-band [EqualizerPreset] across the 10-band JavaFX `AudioEqualizer` on the FX thread.
         */
        override fun applyEqualizer(preset: EqualizerPreset) {
            activePreset = preset
            if (disposed.get()) return
            JavaFxRuntime.runOnFxThread {
                if (!disposed.get()) {
                    applyEqualizerOnPlayer(player, preset)
                }
            }
        }

        /** Configures JavaFX `AudioEqualizer` bands cleanly from the 5 preset gain values. */
        private fun applyEqualizerOnPlayer(targetPlayer: MediaPlayer, preset: EqualizerPreset) {
            runCatching {
                val eq = targetPlayer.audioEqualizer
                eq.isEnabled = preset != EqualizerPreset.FLAT
                val bands = eq.bands
                if (bands.isEmpty()) return
                val gains = preset.bandGainsDb
                bands.forEachIndexed { idx, band ->
                    val mappedIdx = ((idx * gains.size) / bands.size).coerceIn(0, gains.lastIndex)
                    band.gain = gains[mappedIdx].toDouble()
                }
            }
        }

        /**
         * Stops the underlying JavaFX `MediaPlayer` on the FX thread prior to disposal.
         * Safely ignored after [dispose].
         */
        override fun stop() {
            if (disposed.get()) return
            shouldBePlaying = false
            JavaFxRuntime.runOnFxThread {
                if (!disposed.get()) player.stop()
            }
        }

        /**
         * Idempotently closes [LocalHeaderProxy], cancels background transcode, and disposes JavaFX players.
         */
        override fun dispose() {
            if (!disposed.compareAndSet(false, true)) return
            fullPrepareJob?.cancel()
            handleScope.cancel()
            runCatching { proxy?.close() }
            runCatching { fallbackProxy?.close() }
            JavaFxRuntime.runOnFxThread {
                detachAndDisposePlayer(media, player)
                deleteHeadFileIfPresent()
            }
        }

        /**
         * Reads current JavaFX player cursor position safely as non-negative milliseconds.
         * Returns `0L` if disposed or duration is unknown/NaN.
         */
        override fun currentPositionMs(): Long {
            if (disposed.get()) return 0L
            return cachedPositionMs
        }

        /**
         * Reads total JavaFX media duration safely as non-negative milliseconds.
         * Returns `0L` if disposed or duration is unknown/indefinite.
         */
        override fun durationMs(): Long {
            if (disposed.get()) return 0L
            return cachedDurationMs
        }

        /**
         * Converts a JavaFX [Duration] to non-negative milliseconds, guarding against unknown/indefinite/NaN values.
         * Returns `0L` when duration metadata has not yet loaded.
         */
        private fun toValidMillis(duration: Duration?): Long {
            if (duration == null || duration.isUnknown || duration.isIndefinite) return 0L
            val millis = duration.toMillis()
            if (millis.isNaN() || millis < 0.0) return 0L
            return millis.toLong()
        }
    }
}

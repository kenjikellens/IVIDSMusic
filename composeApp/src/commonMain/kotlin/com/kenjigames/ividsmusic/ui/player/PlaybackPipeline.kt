package com.kenjigames.ividsmusic.ui.player

import com.kenjigames.ividsmusic.domain.model.AppResult
import com.kenjigames.ividsmusic.domain.model.Track
import com.kenjigames.ividsmusic.domain.port.AudioEngine
import com.kenjigames.ividsmusic.domain.port.LibraryRepository
import com.kenjigames.ividsmusic.domain.port.MusicDiscoveryRepository
import com.kenjigames.ividsmusic.domain.port.PlaybackSessionRepository
import com.kenjigames.ividsmusic.domain.port.PreferencesRepository
import com.kenjigames.ividsmusic.domain.port.StreamPrefetcher
import com.kenjigames.ividsmusic.domain.usecase.PlaybackQueueController
import com.kenjigames.ividsmusic.domain.usecase.RecommendationEngine
import com.kenjigames.ividsmusic.domain.usecase.ResolveTrackStreamUseCase
import com.kenjigames.ividsmusic.domain.usecase.SleepTimerController
import com.kenjigames.ividsmusic.ui.components.AppErrorLog
import com.kenjigames.ividsmusic.ui.components.ToastController
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** Keeps stream resolution, engine telemetry and completion tied to one playback sequence. */
internal class PlaybackPipeline(
    private val scope: CoroutineScope,
    private val playerState: PlayerStateEditor,
    private val audioEngine: AudioEngine,
    private val queueController: PlaybackQueueController,
    resolveStream: ResolveTrackStreamUseCase,
    private val libraryRepository: LibraryRepository,
    private val recommendationEngine: RecommendationEngine,
    private val preferencesRepository: PreferencesRepository,
    private val toastController: ToastController,
    sessionRepository: PlaybackSessionRepository?,
    streamPrefetcher: StreamPrefetcher?,
    discoveryRepository: MusicDiscoveryRepository?,
    sleepTimer: SleepTimerController,
    private val feedback: PlaybackFeedbackCoordinator,
    private val volumeControl: VolumeControlCoordinator
) {
    private val _playbackStartedEvents = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    /** One-shot events emitted when user-initiated playback starts, used by TV shell to open Now Playing Stage. */
    val playbackStartedEvents: SharedFlow<Unit> = _playbackStartedEvents.asSharedFlow()

    private var activePlaybackJob: Job? = null
    private val streams = PlaybackStreamStarter(audioEngine, resolveStream)
    private var playbackSessionSeq: Long = 0L
    private var lastPrefetchedForTrackId: String? = null
    val prefetchCoordinator = SmartPrefetchCoordinator(streamPrefetcher, scope)

    val sessions = PlaybackSessionCoordinator(scope, playerState.state, queueController, sessionRepository)
    private val accent = TrackAccentCoordinator(scope, playerState)
    val radio = AutoplayRadioCoordinator(
        scope, playerState, queueController, recommendationEngine, discoveryRepository,
        preferencesRepository, PREFETCH_STABILITY_DELAY_MS, ::refreshPrefetchWindow
    )

    private val completion = PlaybackCompletionCoordinator(
        scope, feedback, preferencesRepository, sleepTimer, queueController, radio
    ) { launchTrackPlayback(it, userInitiated = false) }

    private val observer = PlaybackObserver(
        scope, audioEngine, queueController, playerState, volumeControl, sessions, feedback, completion
    ) { track ->
        if (lastPrefetchedForTrackId != track.id) {
            lastPrefetchedForTrackId = track.id
            refreshPrefetchWindow(immediate = false)
            radio.maybeSeedAutoplayProactively(track)
        }
    }

    private fun cancelTrackWork() {
        observer.attach(null)
        playbackSessionSeq++
        activePlaybackJob?.cancel()
        completion.cancel()
        prefetchCoordinator.cancelAll()
        radio.cancel()
        lastPrefetchedForTrackId = null
    }

    fun stop(clearSession: Boolean) {
        cancelTrackWork()
        sessions.prepareSeek(0L)
        if (clearSession) {
            accent.cancel()
            scope.launch { sessions.clear() }
        }
        playerState.update {
            it.copy(
                currentTrack = queueController.state.value.currentTrack,
                isResolving = false, isBuffering = false, isPlaying = false,
                positionMs = 0L, durationMs = 0L, errorMessage = null
            )
        }
        // A later selection may cancel resolution, but must not cancel an already requested stop.
        scope.launch(start = CoroutineStart.UNDISPATCHED) { streams.stop() }
    }

    /**
     * Resolves [track]'s audio stream, invokes [AudioEngine.play] (with one cache-invalidated retry on failure),
     * seeks to [initialPositionMs] once playing, records history, and optionally emits [playbackStartedEvents].
     */
    fun launchTrackPlayback(
        track: Track,
        initialPositionMs: Long = 0L,
        userInitiated: Boolean = true
    ) {
        if (userInitiated) {
            _playbackStartedEvents.tryEmit(Unit)
        }
        cancelTrackWork()
        sessions.prepareSeek(initialPositionMs)
        feedback.beginTrack()
        val sessionId = playbackSessionSeq
        playerState.update {
            it.copy(
                currentTrack = track,
                isPlaying = false,
                isResolving = true,
                isBuffering = true,
                positionMs = initialPositionMs.coerceAtLeast(0L),
                durationMs = track.durationSeconds * 1000L,
                errorMessage = null
            )
        }
        accent.extractAccentForTrack(track)
        scope.launch { sessions.saveSessionNow() }

        activePlaybackJob = scope.launch {
            try {
                val result = streams.start(track, playerState.value.activeQuality)
                if (sessionId != playbackSessionSeq) return@launch
                when (result) {
                    is AppResult.Failure -> {
                        playerState.update {
                            it.copy(isResolving = false, isBuffering = false, isPlaying = false,
                                errorMessage = result.error.message)
                        }
                        toastController.show(result.error.message, isError = true)
                    }
                    is AppResult.Success -> {
                        playerState.update { it.copy(isResolving = false, errorMessage = null) }
                        observer.attach(sessionId)
                        scope.launch {
                            runCatching { libraryRepository.recordHistory(track, System.currentTimeMillis()) }
                            runCatching { recommendationEngine.recordTrackClick(track) }
                        }
                    }
                }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (error: Exception) {
                if (sessionId == playbackSessionSeq) {
                    val msg = error.message ?: "Playback error"
                    AppErrorLog.record(msg)
                    playerState.update {
                        it.copy(
                            isResolving = false,
                            isBuffering = false,
                            errorMessage = msg
                        )
                    }
                }
            }
        }
    }

    /**
     * Subscribes to [AudioEngine.snapshot] and [PlaybackQueueController.state] to synchronize UI
     * telemetry and handle track-completion auto-advance once per playback session.
     */
    fun start() {
        observer.start()
        observeLibraryAndPreferences()
    }

    private fun observeLibraryAndPreferences() {
        scope.launch {
            preferencesRepository.preferences.collect { prefs ->
                volumeControl.restoreOnce(prefs)
                audioEngine.applyEqualizerPreset(prefs.equalizerPreset)
                audioEngine.setCrossfadeSeconds(prefs.crossfadeSeconds)
                playerState.update { it.copy(activeQuality = prefs.downloadQuality, autoplayEnabled = prefs.autoplayEnabled) }
            }
        }
        scope.launch {
            combine(
                playerState.state.map { it.currentTrack?.id }.distinctUntilChanged(),
                libraryRepository.observeLikedTracks().map { tracks -> tracks.mapTo(hashSetOf()) { it.id } },
                libraryRepository.observeDownloadedTracks().map { tracks -> tracks.mapTo(hashSetOf()) { it.id } }
            ) { id, liked, downloaded -> Triple(id, id in liked, id in downloaded) }
                .collect { (id, liked, downloaded) ->
                    playerState.update {
                        if (it.currentTrack?.id != id) it
                        else it.copy(isCurrentLiked = liked, isCurrentDownloaded = downloaded)
                    }
                }
        }
    }

    /**
     * Refreshes the sliding-window prefetch (`N+1` audio cache + `N+2` URL prewarm) for the active queue.
     */
    fun refreshPrefetchWindow(immediate: Boolean = false) {
        val activeTrack = queueController.state.value.currentTrack ?: return
        val upcoming = queueController.peekUpcoming(2)
        val delayMs = if (immediate) QUEUE_MUTATION_PREFETCH_DELAY_MS else PREFETCH_STABILITY_DELAY_MS
        prefetchCoordinator.scheduleWindow(
            activeTrackId = activeTrack.id,
            upcoming = upcoming,
            quality = playerState.value.activeQuality,
            delayMs = delayMs,
        )
    }

    private companion object {
        const val PREFETCH_STABILITY_DELAY_MS = 2_500L
        const val QUEUE_MUTATION_PREFETCH_DELAY_MS = 300L
    }
}

package com.kenjigames.ividsmusic.player.android

import android.app.PendingIntent
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.media.audiofx.Equalizer
import android.os.Bundle
import android.os.Process
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSourceBitmapLoader
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.CacheBitmapLoader
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionCommand
import com.google.common.util.concurrent.ListenableFuture
import com.kenjigames.ividsmusic.player.R
import okhttp3.OkHttpClient
import java.util.concurrent.Executor
import java.util.concurrent.TimeUnit

/**
 * Background Media3 [MediaSessionService] hosting [ExoPlayer], 500 MB LRU caching, and system notifications.
 * Bridges hardware, lockscreen, and notification next/previous controls back to [AndroidAudioEngine].
 */
@OptIn(UnstableApi::class)
class AndroidPlaybackService : MediaSessionService() {

    private var exoPlayer: ExoPlayer? = null
    private var mediaSession: MediaSession? = null
    private var okHttpClient: OkHttpClient? = null
    private var hardwareEqualizer: Equalizer? = null

    /**
     * Initializes [OkHttpClient], singleton [AudioCacheProvider], [ExoPlayer], [MediaSession], and notifications.
     * Configures music audio attributes, noisy-output auto-pause, and network wake lock.
     */
    override fun onCreate() {
        super.onCreate()
        val client = AndroidNetworkGuard.buildSafeStreamingClient(readTimeoutSeconds = 30L)
        okHttpClient = client

        val cache = AudioCacheProvider.getCache(applicationContext)
        val dataSourceFactory = PlaybackDataSourceFactory(
            context = applicationContext,
            cache = cache,
            okHttpClient = client,
            headerRegistry = StreamHeaderRegistry,
        )

        val audioAttributes = AudioAttributes.Builder()
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .setUsage(C.USAGE_MEDIA)
            .build()

        val player = ExoPlayer.Builder(this)
            .setMediaSourceFactory(DefaultMediaSourceFactory(dataSourceFactory))
            .setAudioAttributes(audioAttributes, true)
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()
        exoPlayer = player

        val sessionPlayer = ExternalSkipForwardingPlayer(
            wrapped = player,
            onSkipNext = { broadcastCustomSessionCommand(ACTION_COMMAND_NEXT) },
            onSkipPrevious = { broadcastCustomSessionCommand(ACTION_COMMAND_PREVIOUS) },
        )

        val bitmapLoader = CacheBitmapLoader(
            DataSourceBitmapLoader(
                DataSourceBitmapLoader.DEFAULT_EXECUTOR_SERVICE.get(),
                OkHttpDataSource.Factory(client),
            ),
        )
        val sessionBuilder = MediaSession.Builder(this, sessionPlayer)
            .setCallback(
                IvidsMediaSessionCallback(
                    hostPackageName = packageName,
                    onApplyEqualizer = ::applyEqualizerGains
                )
            )
            .setBitmapLoader(bitmapLoader)
        createLaunchActivityPendingIntent()?.let { pendingIntent ->
            sessionBuilder.setSessionActivity(pendingIntent)
        }

        mediaSession = sessionBuilder.build()
        val notificationProvider = DefaultMediaNotificationProvider.Builder(this)
            .setChannelId(NOTIFICATION_CHANNEL_ID)
            .setChannelName(R.string.ivids_notification_channel_playback)
            .build()
        notificationProvider.setSmallIcon(R.drawable.ic_notification_music)
        setMediaNotificationProvider(notificationProvider)
    }

    /**
     * Returns the active [MediaSession] for in-app callers, Media3-trusted controllers, or verified
     * system-installed Bluetooth/Auto/SystemUI packages; returns null for untrusted external callers.
     */
    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? {
        val pkg = controllerInfo.packageName
        if (pkg == packageName || controllerInfo.uid == Process.myUid() || controllerInfo.uid == Process.SYSTEM_UID) {
            return mediaSession
        }
        val isAllowedPkg = pkg == "android" || pkg in TRUSTED_MEDIA_PACKAGES
        if (!isAllowedPkg) return null
        val isTrusted = controllerInfo.isTrusted || isSystemInstalledPackage(pkg)
        return if (isTrusted) mediaSession else null
    }

    /**
     * Verifies that [pkg] is installed on the Android system/updated-system partition so sideloaded
     * packages cannot impersonate trusted system media controllers.
     */
    private fun isSystemInstalledPackage(pkg: String): Boolean = runCatching {
        val appInfo = packageManager.getApplicationInfo(pkg, 0)
        (appInfo.flags and (ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP)) != 0
    }.getOrDefault(false)

    /**
     * Stops this foreground service when the user dismisses the app task while playback is paused or empty.
     * Keeps active background playback alive if the player is currently playing.
     */
    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = exoPlayer
        if (player == null || !player.playWhenReady || player.mediaItemCount == 0) {
            stopSelf()
        }
        super.onTaskRemoved(rootIntent)
    }

    /**
     * Releases [mediaSession], [exoPlayer], [StreamHeaderRegistry], and OkHttp executor pools deterministically.
     * Prevents player, binder, and HTTP dispatcher leaks when Android tears down the service.
     */
    override fun onDestroy() {
        runCatching { hardwareEqualizer?.release() }
        hardwareEqualizer = null
        mediaSession?.release()
        mediaSession = null
        exoPlayer?.release()
        exoPlayer = null
        StreamHeaderRegistry.clear()
        okHttpClient?.dispatcher?.executorService?.shutdown()
        okHttpClient = null
        super.onDestroy()
    }

    /**
     * Broadcasts a custom Media3 [SessionCommand] to connected controllers for external skip controls.
     * Safely no-ops if [mediaSession] has already been released.
     */
    private fun broadcastCustomSessionCommand(action: String) {
        mediaSession?.broadcastCustomCommand(SessionCommand(action, Bundle.EMPTY), Bundle.EMPTY)
    }

    /**
     * Builds a launch [PendingIntent] targeting the host application's launcher activity with
     * [EXTRA_OPEN_NOW_PLAYING] set so tapping the media notification opens the Now Playing sheet.
     */
    private fun createLaunchActivityPendingIntent(): PendingIntent? {
        val launchIntent = packageManager.getLaunchIntentForPackage(packageName) ?: return null
        launchIntent.addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        launchIntent.putExtra(EXTRA_OPEN_NOW_PLAYING, true)
        return PendingIntent.getActivity(
            this,
            0,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    /**
     * Reconstructs playable URIs, MIME types, and HTTP header mappings for MediaItems arriving over IPC.
     * Preserves custom request headers inside [StreamHeaderRegistry] prior to ExoPlayer data-source opening.
     */
    /**
     * Applies a 5-band [gainsDb] curve using Android's native [Equalizer] attached to ExoPlayer's audio session.
     */
    private fun applyEqualizerGains(gainsDb: FloatArray) {
        val player = exoPlayer ?: return
        runCatching {
            val sessionId = player.audioSessionId
            if (sessionId <= 0) return
            val eq = hardwareEqualizer ?: Equalizer(0, sessionId).also { hardwareEqualizer = it }
            val numBands = eq.numberOfBands.toInt()
            if (numBands <= 0 || gainsDb.isEmpty()) return
            val isFlat = gainsDb.all { kotlin.math.abs(it) < 0.05f }
            eq.enabled = !isFlat
            val minLevel = eq.bandLevelRange[0].toInt()
            val maxLevel = eq.bandLevelRange[1].toInt()
            for (band in 0 until numBands) {
                val mappedIdx = ((band * gainsDb.size) / numBands).coerceIn(0, gainsDb.lastIndex)
                val millibels = (gainsDb[mappedIdx] * 100f).toInt().coerceIn(minLevel, maxLevel)
                eq.setBandLevel(band.toShort(), millibels.toShort())
            }
        }
    }

    /**
     * Intercepts [MediaSession] media additions and equalizer commands for self-controllers.
     */
    private class IvidsMediaSessionCallback(
        private val hostPackageName: String,
        private val onApplyEqualizer: (FloatArray) -> Unit
    ) : MediaSession.Callback {

        /** Grants custom equalizer session commands to in-app controllers. */
        override fun onConnect(
            session: MediaSession,
            controller: MediaSession.ControllerInfo
        ): MediaSession.ConnectionResult {
            val isSelf = controller.packageName == hostPackageName || controller.uid == Process.myUid()
            val base = super.onConnect(session, controller)
            if (!isSelf) return base
            val sessionCommands = base.availableSessionCommands.buildUpon()
                .add(SessionCommand(ACTION_SET_EQUALIZER, Bundle.EMPTY))
                .build()
            return MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                .setAvailableSessionCommands(sessionCommands)
                .setAvailablePlayerCommands(base.availablePlayerCommands)
                .build()
        }

        /** Applies custom equalizer gains sent by [AndroidAudioEngine]. */
        override fun onCustomCommand(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
            customCommand: SessionCommand,
            args: Bundle
        ): ListenableFuture<androidx.media3.session.SessionResult> {
            val isSelf = controller.packageName == hostPackageName || controller.uid == Process.myUid()
            if (isSelf && customCommand.customAction == ACTION_SET_EQUALIZER) {
                val gains = args.getFloatArray(EXTRA_EQ_GAINS_DB)
                if (gains != null) onApplyEqualizer(gains)
                return ImmediateListenableFuture(
                    androidx.media3.session.SessionResult(androidx.media3.session.SessionResult.RESULT_SUCCESS)
                )
            }
            return super.onCustomCommand(session, controller, customCommand, args)
        }

        /**
         * Rebuilds [mediaItems] with resolved request URIs and registers custom HTTP headers in [StreamHeaderRegistry]
         * strictly for in-app callers, blocking external controllers from injecting arbitrary URIs or headers.
         */
        /**
         * Resolves incoming self-controller [MediaItem] entries, stores per-URI playback headers, and rejects unsafe schemes.
         * Uses non-DNS [AndroidNetworkGuard.validatePublicHttpUriSyntax] because Media3 invokes this callback synchronously on the Main Thread.
         */
        override fun onAddMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: MutableList<MediaItem>,
        ): ListenableFuture<MutableList<MediaItem>> {
            val isSelfController = controller.packageName == hostPackageName || controller.uid == Process.myUid()
            if (!isSelfController) {
                return ImmediateListenableFuture(mutableListOf())
            }
            val resolved = mediaItems.mapNotNull { item ->
                val uri = item.requestMetadata.mediaUri ?: item.localConfiguration?.uri
                val scheme = uri?.scheme?.lowercase()
                if (scheme != null && scheme !in setOf("http", "https", "content", "file")) {
                    return@mapNotNull null
                }
                if (scheme == "http" || scheme == "https") {
                    if (AndroidNetworkGuard.validatePublicHttpUriSyntax(uri.toString()) == null) {
                        return@mapNotNull null
                    }
                }
                val extras = item.mediaMetadata.extras
                val mimeType = extras?.getString(StreamHeaderRegistry.EXTRA_MIME_TYPE)
                    ?: item.localConfiguration?.mimeType
                val headers = StreamHeaderRegistry.decodeHeadersBundle(extras)
                if (uri != null) {
                    StreamHeaderRegistry.putHeaders(uri.toString(), headers)
                }
                item.buildUpon()
                    .apply {
                        if (uri != null) setUri(uri)
                        if (!mimeType.isNullOrBlank()) setMimeType(mimeType)
                    }
                    .build()
            }.toMutableList()
            return ImmediateListenableFuture(resolved)
        }
    }

    /**
     * Wraps [ExoPlayer] to advertise next/previous commands on single-item sessions and forward them upstream.
     * Enables lockscreen, notification, and Bluetooth skip buttons to drive [AndroidAudioEngine.externalCommands].
     */
    private class ExternalSkipForwardingPlayer(
        wrapped: Player,
        private val onSkipNext: () -> Unit,
        private val onSkipPrevious: () -> Unit,
    ) : ForwardingPlayer(wrapped) {

        /**
         * Adds skip-next and skip-previous commands onto the underlying player's [Player.Commands].
         * Ensures Media3 renders transport next/previous actions even with a single active [MediaItem].
         */
        override fun getAvailableCommands(): Player.Commands {
            return super.getAvailableCommands().buildUpon()
                .addAll(
                    COMMAND_SEEK_TO_NEXT,
                    COMMAND_SEEK_TO_NEXT_MEDIA_ITEM,
                    COMMAND_SEEK_TO_PREVIOUS,
                    COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM,
                )
                .build()
        }

        /**
         * Reports next and previous commands as available so system media controllers invoke [seekToNext] / [seekToPrevious].
         * Delegates all other command queries to the wrapped [ExoPlayer].
         */
        override fun isCommandAvailable(command: Int): Boolean {
            return when (command) {
                COMMAND_SEEK_TO_NEXT,
                COMMAND_SEEK_TO_NEXT_MEDIA_ITEM,
                COMMAND_SEEK_TO_PREVIOUS,
                COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM -> true
                else -> super.isCommandAvailable(command)
            }
        }

        /**
         * Emits the skip-next command to connected controllers instead of seeking within a single-item queue.
         * Allows the domain queue controller to resolve and play the next track.
         */
        override fun seekToNext() {
            onSkipNext()
        }

        /**
         * Emits the skip-next command for media-item-scoped next requests from Media3 notifications.
         * Keeps headset and lockscreen controls consistent with [seekToNext].
         */
        override fun seekToNextMediaItem() {
            onSkipNext()
        }

        /**
         * Emits the skip-previous command to connected controllers instead of restarting single-item timelines.
         * Allows the domain queue controller to handle previous-track navigation.
         */
        override fun seekToPrevious() {
            onSkipPrevious()
        }

        /**
         * Emits the skip-previous command for media-item-scoped previous requests from Media3 notifications.
         * Keeps headset and lockscreen controls consistent with [seekToPrevious].
         */
        override fun seekToPreviousMediaItem() {
            onSkipPrevious()
        }
    }

    /**
     * Minimal completed [ListenableFuture] avoiding direct compile dependency on Guava's `Futures` helper.
     * Immediately invokes listeners on the provided [Executor] with [result].
     */
    private class ImmediateListenableFuture<T>(
        private val result: T,
    ) : ListenableFuture<T> {

        /** Reports cancellation as unsupported because [result] is already resolved. */
        override fun cancel(mayInterruptIfRunning: Boolean): Boolean = false

        /** Always returns false because immediate results cannot be cancelled. */
        override fun isCancelled(): Boolean = false

        /** Always returns true because [result] is available immediately on construction. */
        override fun isDone(): Boolean = true

        /** Returns the precomputed [result] immediately without blocking. */
        override fun get(): T = result

        /** Returns the precomputed [result] immediately regardless of timeout parameters. */
        override fun get(timeout: Long, unit: TimeUnit): T = result

        /**
         * Executes [listener] immediately via [executor] because [result] is already computed.
         * Satisfies Media3's asynchronous callback contract without background threads.
         */
        override fun addListener(listener: Runnable, executor: Executor) {
            executor.execute(listener)
        }
    }

    companion object {
        const val ACTION_COMMAND_NEXT: String = "com.kenjigames.ividsmusic.ACTION_NEXT"
        const val ACTION_COMMAND_PREVIOUS: String = "com.kenjigames.ividsmusic.ACTION_PREVIOUS"
        const val ACTION_SET_EQUALIZER: String = "com.kenjigames.ividsmusic.ACTION_SET_EQUALIZER"
        const val EXTRA_EQ_GAINS_DB: String = "eq_gains_db"
        const val NOTIFICATION_CHANNEL_ID: String = "ivids_playback"
        const val EXTRA_OPEN_NOW_PLAYING: String = "com.kenjigames.ividsmusic.EXTRA_OPEN_NOW_PLAYING"
        private val TRUSTED_MEDIA_PACKAGES: Set<String> = setOf(
            "com.android.systemui",
            "com.google.android.projection.gearhead",
            "com.google.android.wearable.app",
            "com.android.bluetooth",
            "com.google.android.gms",
        )
    }
}

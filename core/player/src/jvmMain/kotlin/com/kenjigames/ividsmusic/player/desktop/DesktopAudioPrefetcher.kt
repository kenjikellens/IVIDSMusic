package com.kenjigames.ividsmusic.player.desktop

/**
 * Exposes safe desktop audio pre-transcoding from `:core:player` to `:composeApp`'s [com.kenjigames.ividsmusic.domain.port.StreamPrefetcher].
 * Warms cached local `.mp3` files ahead of track transitions without blocking playback start.
 */
object DesktopAudioPrefetcher {

    /**
     * Resolves any installed or managed `ffmpeg.exe` path on Desktop, or returns `null` if unavailable.
     */
    fun findAvailableFfmpegPath(): String? = DesktopAudioCacheTranscoder.findFfmpegExecutable()

    /**
     * Returns `true` when a valid transcoded `.mp3` file already exists on disk for [mediaUri] / [cacheKeyHint].
     */
    fun isCachedOnDisk(mediaUri: String, cacheKeyHint: String? = null): Boolean =
        DesktopAudioCacheTranscoder.findCachedFileUri(mediaUri, cacheKeyHint) != null

    /**
     * Pre-warms the OpenJFX toolkit on Desktop and cleans up orphaned fast-start/partial temp files.
     */
    fun warmUpRuntime() {
        DesktopAudioCacheTranscoder.cleanupTransientFiles()
        JavaFxRuntime.ensureStarted()
    }

    /**
     * Resolves and transcodes a remote stream into the local JavaFX `.mp3` cache using [cacheKeyHint].
     * Safe no-op when `ffmpeg` is absent or the target file is already cached.
     */
    suspend fun prefetchToMp3Cache(
        mediaUri: String,
        headers: Map<String, String>,
        cacheKeyHint: String? = null,
    ) {
        DesktopAudioCacheTranscoder.prepareJavaFxCompatibleUri(
            mediaUri = mediaUri,
            headers = headers,
            cacheKeyHint = cacheKeyHint,
        )
    }
}

package com.kenjigames.ividsmusic.domain.usecase

import com.kenjigames.ividsmusic.domain.model.AppResult
import com.kenjigames.ividsmusic.domain.model.AudioQuality
import com.kenjigames.ividsmusic.domain.model.StreamSource
import com.kenjigames.ividsmusic.domain.model.Track
import com.kenjigames.ividsmusic.domain.port.LibraryRepository
import com.kenjigames.ividsmusic.domain.port.StreamResolver

/**
 * Coordinates local offline lookup hydration with multi-tier stream resolution prior to audio playback.
 * Ensures a downloaded track plays locally even when the caller holds a fresh remote search [Track] instance.
 */
class ResolveTrackStreamUseCase(
    private val libraryRepository: LibraryRepository,
    private val streamResolver: StreamResolver
) {
    /**
     * Hydrates any locally persisted offline file path and cached YouTube `videoId` for [track], resolves
     * the optimal [StreamSource], and persists newly discovered `videoId` mappings in [LibraryRepository].
     */
    suspend operator fun invoke(
        track: Track,
        preferredQuality: AudioQuality = AudioQuality.Q196
    ): AppResult<StreamSource> {
        val persisted = libraryRepository.getTrack(track.id)
        val cachedVideoId = track.videoId?.takeIf { it.isNotBlank() }
            ?: persisted?.videoId?.takeIf { it.isNotBlank() }
            ?: libraryRepository.getCachedVideoId(track.id)?.takeIf { it.isNotBlank() }

        val hydratedTrack = track.copy(
            isDownloaded = persisted?.isDownloaded ?: track.isDownloaded,
            localFilePath = persisted?.localFilePath?.takeIf { it.isNotBlank() } ?: track.localFilePath,
            bitrateKbps = persisted?.bitrateKbps ?: track.bitrateKbps,
            videoId = cachedVideoId
        )

        val result = streamResolver.resolve(hydratedTrack, preferredQuality)
        if (result is AppResult.Success) {
            val remote = result.data as? StreamSource.RemoteUrl
            val resolvedVideoId = remote?.videoId?.takeIf { it.isNotBlank() }
            if (resolvedVideoId != null && resolvedVideoId != cachedVideoId) {
                libraryRepository.cacheVideoId(track.id, resolvedVideoId)
            }
        }
        return result
    }

    /**
     * Evicts cached stream URLs for [trackId] inside [StreamResolver] so retries fetch fresh endpoints.
     */
    fun invalidate(trackId: String) {
        streamResolver.invalidate(trackId)
    }
}

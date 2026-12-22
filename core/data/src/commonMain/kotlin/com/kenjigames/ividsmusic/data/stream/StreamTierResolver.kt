package com.kenjigames.ividsmusic.data.stream

import com.kenjigames.ividsmusic.domain.model.AppResult
import com.kenjigames.ividsmusic.domain.model.AudioQuality
import com.kenjigames.ividsmusic.domain.model.StreamSource
import com.kenjigames.ividsmusic.domain.model.Track
import io.ktor.client.request.get

/**
 * Abstraction for an individual remote audio stream extraction strategy such as NewPipe, Invidious, or yt-dlp.
 * Invoked sequentially or in races by [CompositeStreamResolver].
 */
interface StreamTierResolver {
    /** Resolves a remote [StreamSource.RemoteUrl] matching [track] and [preferredQuality]. */
    suspend fun resolveTrack(
        track: Track,
        preferredQuality: AudioQuality
    ): AppResult<StreamSource.RemoteUrl>

    /** Resolves a remote [StreamSource.RemoteUrl] directly from a YouTube watch URL or video ID. */
    suspend fun resolveDirectUrl(
        videoUrlOrId: String,
        preferredQuality: AudioQuality
    ): AppResult<StreamSource.RemoteUrl>
}

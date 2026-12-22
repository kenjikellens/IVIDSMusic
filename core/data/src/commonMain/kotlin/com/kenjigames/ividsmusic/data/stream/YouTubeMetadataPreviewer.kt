package com.kenjigames.ividsmusic.data.stream

import com.kenjigames.ividsmusic.domain.model.AppResult
import com.kenjigames.ividsmusic.domain.model.Track
import io.ktor.client.request.get

/**
 * Abstraction for extracting preview track metadata from a YouTube video or playlist URL prior to downloading.
 */
interface YouTubeMetadataPreviewer {
    /** Fetches one or more candidate [Track] records described by [youtubeUrl]. */
    suspend fun previewUrl(youtubeUrl: String): AppResult<List<Track>>
}

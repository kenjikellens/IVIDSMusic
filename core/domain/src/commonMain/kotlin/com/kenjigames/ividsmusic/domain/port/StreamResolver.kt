package com.kenjigames.ividsmusic.domain.port

import com.kenjigames.ividsmusic.domain.model.AppResult
import com.kenjigames.ividsmusic.domain.model.AudioQuality
import com.kenjigames.ividsmusic.domain.model.StreamSource
import com.kenjigames.ividsmusic.domain.model.Track

/**
 * Port for resolving playable local or remote audio streams for tracks and direct YouTube URLs.
 * Implemented as a multi-tier resolver prioritizing local offline files before remote extraction.
 */
interface StreamResolver {
    /** Resolves a playable [StreamSource] for [track] targeting [preferredQuality]. */
    suspend fun resolve(track: Track, preferredQuality: AudioQuality = AudioQuality.Q196): AppResult<StreamSource>

    /** Resolves a remote stream for [track] bypassing local offline file shortcuts (e.g., quality re-downloads). */
    suspend fun resolveRemoteOnly(
        track: Track,
        preferredQuality: AudioQuality = AudioQuality.Q196
    ): AppResult<StreamSource> = resolve(track, preferredQuality)

    /** Resolves a playable [StreamSource] directly from a YouTube watch URL or video ID. */
    suspend fun resolveUrl(videoUrlOrId: String, preferredQuality: AudioQuality = AudioQuality.Q196): AppResult<StreamSource>

    /** Evicts cached remote stream entries for [trackId] so subsequent playback re-resolves a fresh URL. */
    fun invalidate(trackId: String)
}

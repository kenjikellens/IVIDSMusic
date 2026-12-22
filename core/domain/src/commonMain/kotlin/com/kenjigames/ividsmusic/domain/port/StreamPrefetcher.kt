package com.kenjigames.ividsmusic.domain.port

import com.kenjigames.ividsmusic.domain.model.AudioQuality
import com.kenjigames.ividsmusic.domain.model.Track

/**
 * Coordinates silent background prefetching for the upcoming queue track (URL resolution + optional MP3 cache).
 */
interface StreamPrefetcher {
    /** Warms stream caches (URL + audio bytes) for [track] targeting [preferredQuality] ahead of track transition. */
    suspend fun prefetch(track: Track, preferredQuality: AudioQuality)

    /** Resolves only the remote stream URL into the TTL cache without downloading audio bytes. */
    suspend fun prewarmUrl(track: Track, preferredQuality: AudioQuality) {}

    /** Cancels any active prefetch or prewarm task associated with [trackId]. */
    fun cancelPrefetch(trackId: String) {}
}

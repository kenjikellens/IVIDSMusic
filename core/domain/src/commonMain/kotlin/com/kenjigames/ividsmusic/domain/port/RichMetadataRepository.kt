package com.kenjigames.ividsmusic.domain.port

import com.kenjigames.ividsmusic.domain.model.AppResult
import com.kenjigames.ividsmusic.domain.model.MetadataEntityType
import com.kenjigames.ividsmusic.domain.model.Track
import com.kenjigames.ividsmusic.domain.model.TrackLyrics

/**
 * Fetches optional song lyrics and verified editorial descriptions for tracks, albums, and artists
 * from zero-auth public sources with in-memory TTL caching.
 */
interface RichMetadataRepository {
    /** Retrieves plain and synced lyrics for [track], returning `null` if unavailable. */
    suspend fun getLyrics(track: Track): AppResult<TrackLyrics?>

    /** Retrieves a concise editorial description for [title] scoped by [entityType] and [languageCode]. */
    suspend fun getDescription(
        title: String,
        artistHint: String = "",
        entityType: MetadataEntityType,
        languageCode: String = "en"
    ): AppResult<String?>
}

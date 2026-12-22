package com.kenjigames.ividsmusic.domain.port

import com.kenjigames.ividsmusic.domain.model.Album
import com.kenjigames.ividsmusic.domain.model.AlbumDetails
import com.kenjigames.ividsmusic.domain.model.AppResult
import com.kenjigames.ividsmusic.domain.model.Artist
import com.kenjigames.ividsmusic.domain.model.ArtistDetails
import com.kenjigames.ividsmusic.domain.model.CategoryRow
import com.kenjigames.ividsmusic.domain.model.Genre
import com.kenjigames.ividsmusic.domain.model.SearchOverview
import com.kenjigames.ividsmusic.domain.model.Track

/**
 * Port for querying remote music metadata catalogs, genre charts, artist discographies, and related tracks.
 * Implemented in `:core:data` using Deezer as primary source with automatic iTunes fallback.
 */
interface MusicDiscoveryRepository {
    /** Searches tracks matching [query] with pagination ([limit], [offset]) and optional [yearRange] filter. */
    suspend fun searchTracks(
        query: String,
        limit: Int = 24,
        offset: Int = 0,
        yearRange: IntRange? = null
    ): AppResult<List<Track>>

    /** Searches artists matching [query] with pagination via [limit] and [offset]. */
    suspend fun searchArtists(query: String, limit: Int = 24, offset: Int = 0): AppResult<List<Artist>>

    /** Searches albums matching [query] with pagination ([limit], [offset]) and optional [yearRange] filter. */
    suspend fun searchAlbums(
        query: String,
        limit: Int = 24,
        offset: Int = 0,
        yearRange: IntRange? = null
    ): AppResult<List<Album>>

    /** Fetches grouped artist, song, and album shelves concurrently for an unfiltered Search query. */
    suspend fun searchOverview(
        query: String,
        limitPerSection: Int = 12,
        yearRange: IntRange? = null
    ): AppResult<SearchOverview>

    /** Fetches available music genres dynamically from the remote catalog API. */
    suspend fun getGenres(): AppResult<List<Genre>> = AppResult.Success(emptyList())

    /** Loads genre chart rows deduplicated by artist; when [genres] is empty, uses live API genres. */
    suspend fun getGenreCharts(genres: List<String> = emptyList()): AppResult<List<CategoryRow>>

    /** Retrieves top global chart tracks up to [limit] items. */
    suspend fun getChartTracks(limit: Int = 20): AppResult<List<Track>>

    /** Retrieves top chart artists with portrait artwork up to [limit] items. */
    suspend fun getChartArtists(limit: Int = 20): AppResult<List<Artist>> = AppResult.Success(emptyList())

    /** Retrieves top chart albums up to [limit] items. */
    suspend fun getChartAlbums(limit: Int = 20): AppResult<List<Album>> = AppResult.Success(emptyList())

    /** Fetches full metadata including album release year and genre tags for [trackId]. */
    suspend fun getTrackDetails(trackId: String): AppResult<Track>

    /** Fetches artist profile, top tracks, albums, and related artists using [artistId] or [artistNameHint]. */
    suspend fun getArtistDetails(artistId: String, artistNameHint: String = ""): AppResult<ArtistDetails>

    /** Fetches album metadata and its complete tracklist for [albumId]. */
    suspend fun getAlbumDetails(albumId: String): AppResult<AlbumDetails>

    /** Retrieves radio/related tracks seeded from [trackId] up to [limit] items. */
    suspend fun getRelatedTracks(trackId: String, limit: Int = 15): AppResult<List<Track>>

    /** Retrieves popular chart tracks associated with [genreName] up to [limit] items. */
    suspend fun getGenreTracks(genreName: String, limit: Int = 20): AppResult<List<Track>>

    /**
     * Returns an already-cached [Track] snapshot for [trackId] without network I/O, or `null` when
     * no discovery response has indexed that track yet.
     */
    fun findCachedTrack(trackId: String): Track? = null

    /** Clears any cached remote discovery responses so subsequent fetches pull fresh data. */
    suspend fun clearCache() {}

    companion object {
        val DEFAULT_GENRES = listOf("Pop", "Rock", "Hip-Hop", "Hardcore", "Electronic", "Jazz", "Dance")
    }
}

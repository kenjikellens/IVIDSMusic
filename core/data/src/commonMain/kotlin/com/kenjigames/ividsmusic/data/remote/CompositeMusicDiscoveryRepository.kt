package com.kenjigames.ividsmusic.data.remote

import com.kenjigames.ividsmusic.domain.model.Album
import com.kenjigames.ividsmusic.domain.model.AlbumDetails
import com.kenjigames.ividsmusic.domain.model.AppResult
import com.kenjigames.ividsmusic.domain.model.Artist
import com.kenjigames.ividsmusic.domain.model.ArtistDetails
import com.kenjigames.ividsmusic.domain.model.CategoryRow
import com.kenjigames.ividsmusic.domain.model.DomainError
import com.kenjigames.ividsmusic.domain.model.Genre
import com.kenjigames.ividsmusic.domain.model.SearchOverview
import com.kenjigames.ividsmusic.domain.model.Track
import com.kenjigames.ividsmusic.domain.port.MusicDiscoveryRepository
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.coroutines.cancellation.CancellationException

/**
 * Unified [MusicDiscoveryRepository] orchestrating Deezer primary calls, automatic iTunes fallback, and 15-minute TTL caching.
 * Thread-safe bounded LRU cache prevents redundant remote API requests across rapid screen switches.
 */
class CompositeMusicDiscoveryRepository(
    private val deezerClient: DeezerApiClient,
    private val itunesClient: ItunesApiClient,
    private val clockMs: () -> Long = { System.currentTimeMillis() },
    private val cacheTtlMs: Long = DEFAULT_CACHE_TTL_MS
) : MusicDiscoveryRepository {

    private val cacheMutex = Mutex()
    private val inFlightMutex = Mutex()
    private val inFlightRequests = LinkedHashMap<String, CompletableDeferred<AppResult<Any>>>()
    private val trackSeedCache = object : LinkedHashMap<String, Track>(MAX_TRACK_SEEDS + 1, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Track>?): Boolean =
            size > MAX_TRACK_SEEDS
    }
    @kotlin.concurrent.Volatile
    private var trackSeedIndex: Map<String, Track> = emptyMap()
    private val cache = object : LinkedHashMap<String, CacheEntry>(MAX_CACHE_ENTRIES + 1, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CacheEntry>?): Boolean =
            size > MAX_CACHE_ENTRIES
    }

    /** Searches songs via Deezer with automatic iTunes fallback and 15-minute TTL caching. */
    override suspend fun searchTracks(
        query: String,
        limit: Int,
        offset: Int,
        yearRange: IntRange?
    ): AppResult<List<Track>> {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) {
            return AppResult.Failure(DomainError.Validation("Search query cannot be empty"))
        }
        val key = "tracks:$trimmed:$limit:$offset:${yearRange?.first}-${yearRange?.last}"
        return cached(key) {
            val primary = deezerClient.searchTracks(trimmed, limit, offset, yearRange)
            if (primary is AppResult.Success && primary.data.isNotEmpty()) {
                primary
            } else {
                val fallback = itunesClient.searchTracks(trimmed, limit, offset, yearRange)
                if (fallback is AppResult.Success && fallback.data.isNotEmpty()) fallback else primary
            }
        }
    }

    /** Searches artists via Deezer with automatic iTunes fallback and 15-minute TTL caching. */
    override suspend fun searchArtists(
        query: String,
        limit: Int,
        offset: Int
    ): AppResult<List<Artist>> {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) {
            return AppResult.Failure(DomainError.Validation("Search query cannot be empty"))
        }
        val key = "artists:$trimmed:$limit:$offset"
        return cached(key) {
            val primary = deezerClient.searchArtists(trimmed, limit, offset)
            if (primary is AppResult.Success && primary.data.isNotEmpty()) {
                primary
            } else {
                val fallback = itunesClient.searchArtists(trimmed, limit, offset)
                if (fallback is AppResult.Success && fallback.data.isNotEmpty()) fallback else primary
            }
        }
    }

    /** Searches albums via Deezer with automatic iTunes fallback and 15-minute TTL caching. */
    override suspend fun searchAlbums(
        query: String,
        limit: Int,
        offset: Int,
        yearRange: IntRange?
    ): AppResult<List<Album>> {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) {
            return AppResult.Failure(DomainError.Validation("Search query cannot be empty"))
        }
        val key = "albums:$trimmed:$limit:$offset:${yearRange?.first}-${yearRange?.last}"
        return cached(key) {
            val primary = deezerClient.searchAlbums(trimmed, limit, offset, yearRange)
            if (primary is AppResult.Success && primary.data.isNotEmpty()) {
                primary
            } else {
                val fallback = itunesClient.searchAlbums(trimmed, limit, offset, yearRange)
                if (fallback is AppResult.Success && fallback.data.isNotEmpty()) fallback else primary
            }
        }
    }

    /** Concurrently executes artist, song, and album searches for unfiltered Search results. */
    override suspend fun searchOverview(
        query: String,
        limitPerSection: Int,
        yearRange: IntRange?
    ): AppResult<SearchOverview> {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) {
            return AppResult.Failure(DomainError.Validation("Search query cannot be empty"))
        }
        return coroutineScope {
            val artistsDef = async { searchArtists(trimmed, limitPerSection, 0) }
            val songsDef = async { searchTracks(trimmed, limitPerSection, 0, yearRange) }
            val albumsDef = async { searchAlbums(trimmed, limitPerSection, 0, yearRange) }

            val artistsRes = artistsDef.await()
            val songsRes = songsDef.await()
            val albumsRes = albumsDef.await()

            val firstError = listOf(artistsRes, songsRes, albumsRes)
                .filterIsInstance<AppResult.Failure>()
                .firstOrNull()?.error

            val artists = (artistsRes as? AppResult.Success)?.data.orEmpty()
            val songs = (songsRes as? AppResult.Success)?.data.orEmpty()
            val albums = (albumsRes as? AppResult.Success)?.data.orEmpty()

            if (artists.isEmpty() && songs.isEmpty() && albums.isEmpty() && firstError != null) {
                AppResult.Failure(firstError)
            } else {
                AppResult.Success(SearchOverview(artists = artists, songs = songs, albums = albums))
            }
        }
    }

    /** Fetches all available music genres dynamically from Deezer with 15-minute TTL caching. */
    override suspend fun getGenres(): AppResult<List<Genre>> =
        cached("genres:all") {
            val primary = deezerClient.getGenres()
            if (primary is AppResult.Success && primary.data.isNotEmpty()) {
                primary
            } else {
                AppResult.Success(
                    MusicDiscoveryRepository.DEFAULT_GENRES.map { name ->
                        Genre(id = name.lowercase(), name = name)
                    }
                )
            }
        }

    /** Loads genre chart rows dynamically from the API (or [genres] when provided) with iTunes fallback. */
    override suspend fun getGenreCharts(genres: List<String>): AppResult<List<CategoryRow>> {
        val targetGenres = if (genres.isNotEmpty()) {
            genres
        } else {
            val apiGenres = (getGenres() as? AppResult.Success)?.data.orEmpty()
                .map { it.name }
                .take(8)
            apiGenres.ifEmpty { MusicDiscoveryRepository.DEFAULT_GENRES }
        }
        val key = "genreCharts:${targetGenres.joinToString(",")}"
        return cached(key) {
            val primary = deezerClient.getGenreCharts(targetGenres)
            if (primary is AppResult.Success && primary.data.isNotEmpty()) {
                primary
            } else {
                val fallbackRows = coroutineScope {
                    targetGenres.map { genre ->
                        async {
                            val tracks = (itunesClient.searchTracks(genre, limit = 12) as? AppResult.Success)
                                ?.data.orEmpty()
                            CategoryRow(
                                id = genre.lowercase().replace(WHITESPACE_REGEX, "-"),
                                title = genre,
                                tracks = tracks
                            )
                        }
                    }.awaitAll().filter { it.tracks.isNotEmpty() }
                }
                if (fallbackRows.isNotEmpty()) AppResult.Success(fallbackRows) else primary
            }
        }
    }

    /** Retrieves top global chart tracks with iTunes fallback when Deezer fails. */
    /**
     * Retrieves top global chart tracks up to [limit] items by combining Deezer and Apple Music
     * RSS charts with rank-based point scoring (plus a cross-chart consensus bonus).
     */
    override suspend fun getChartTracks(limit: Int): AppResult<List<Track>> {
        val key = "chart:$limit"
        return cached(key) {
            coroutineScope {
                val deezerJob = async { deezerClient.getChartTracks(limit) }
                val appleJob = async { itunesClient.getChartTracks(limit) }
                val deezerRes = deezerJob.await()
                val appleRes = appleJob.await()
                val deezerTracks = (deezerRes as? AppResult.Success)?.data.orEmpty()
                val appleTracks = (appleRes as? AppResult.Success)?.data.orEmpty()
                val merged = mergeAndRankCharts(deezerTracks, appleTracks, limit)
                if (merged.isNotEmpty()) {
                    AppResult.Success(merged)
                } else {
                    val fallback = itunesClient.searchTracks("top hits", limit = limit)
                    if (fallback is AppResult.Success && fallback.data.isNotEmpty()) fallback else deezerRes
                }
            }
        }
    }

    /** Retrieves top chart artists with portrait artwork, cached for 15 minutes. */
    override suspend fun getChartArtists(limit: Int): AppResult<List<Artist>> =
        cached("chart_artists:$limit") {
            deezerClient.getChartArtists(limit)
        }

    /** Retrieves top chart albums by combining Deezer and Apple Music RSS album charts. */
    override suspend fun getChartAlbums(limit: Int): AppResult<List<Album>> =
        cached("chart_albums:$limit") {
            coroutineScope {
                val deezerJob = async { deezerClient.getChartAlbums(limit) }
                val appleJob = async { itunesClient.getChartAlbums(limit) }
                val deezerRes = deezerJob.await()
                val appleAlbums = (appleJob.await() as? AppResult.Success)?.data.orEmpty()
                val deezerAlbums = (deezerRes as? AppResult.Success)?.data.orEmpty()
                val merged = mergeAndRankAlbums(deezerAlbums, appleAlbums, limit)
                if (merged.isNotEmpty()) AppResult.Success(merged) else deezerRes
            }
        }

    /** Retrieves detailed track metadata with automatic iTunes lookup fallback. */
    override suspend fun getTrackDetails(trackId: String): AppResult<Track> {
        if (trackId.isBlank()) {
            return AppResult.Failure(DomainError.Validation("Track ID cannot be blank"))
        }
        return cached("track:$trackId") {
            val primary = deezerClient.getTrackDetails(trackId)
            if (primary is AppResult.Success) primary
            else itunesClient.getTrackDetails(trackId).let { fb -> if (fb is AppResult.Success) fb else primary }
        }
    }

    /** Retrieves artist profile, top tracks, albums, and peers with iTunes fallback. */
    override suspend fun getArtistDetails(
        artistId: String,
        artistNameHint: String
    ): AppResult<ArtistDetails> {
        if (artistId.isBlank() && artistNameHint.isBlank()) {
            return AppResult.Failure(DomainError.Validation("Artist ID or name hint is required"))
        }
        return cached("artist:$artistId:${artistNameHint.lowercase()}") {
            val primary = deezerClient.getArtistDetails(artistId, artistNameHint)
            if (primary is AppResult.Success) primary
            else itunesClient.getArtistDetails(artistId, artistNameHint).let { fb ->
                if (fb is AppResult.Success) fb else primary
            }
        }
    }

    /** Retrieves album details and tracklist with iTunes lookup fallback. */
    override suspend fun getAlbumDetails(albumId: String): AppResult<AlbumDetails> {
        if (albumId.isBlank()) {
            return AppResult.Failure(DomainError.Validation("Album ID cannot be blank"))
        }
        return cached("album:$albumId") {
            val primary = deezerClient.getAlbumDetails(albumId)
            if (primary is AppResult.Success) primary
            else itunesClient.getAlbumDetails(albumId).let { fb -> if (fb is AppResult.Success) fb else primary }
        }
    }

    /** Retrieves radio/related tracks for [trackId], falling back to track artist search when empty. */
    override suspend fun getRelatedTracks(trackId: String, limit: Int): AppResult<List<Track>> {
        if (trackId.isBlank()) {
            return AppResult.Failure(DomainError.Validation("Track ID cannot be blank"))
        }
        return cached("related:$trackId:$limit") {
            val primary = deezerClient.getRelatedTracks(trackId, limit)
            if (primary is AppResult.Success && primary.data.isNotEmpty()) {
                primary
            } else {
                val track = (getTrackDetails(trackId) as? AppResult.Success)?.data
                if (track != null && track.artist.isNotBlank()) {
                    searchTracks(track.artist, limit = limit)
                } else {
                    primary
                }
            }
        }
    }

    /** Retrieves genre chart tracks with automatic iTunes search fallback. */
    override suspend fun getGenreTracks(genreName: String, limit: Int): AppResult<List<Track>> {
        if (genreName.isBlank()) {
            return AppResult.Failure(DomainError.Validation("Genre name cannot be blank"))
        }
        return cached("genre:$genreName:$limit") {
            val primary = deezerClient.getGenreTracks(genreName, limit)
            if (primary is AppResult.Success && primary.data.isNotEmpty()) {
                primary
            } else {
                val fallback = itunesClient.searchTracks(genreName, limit = limit)
                if (fallback is AppResult.Success && fallback.data.isNotEmpty()) fallback else primary
            }
        }
    }

    /**
     * Returns an already-indexed [Track] snapshot for [trackId] from memory without network I/O.
     */
    override fun findCachedTrack(trackId: String): Track? =
        if (trackId.isBlank()) null else trackSeedIndex[trackId]

    /** Clears all cached remote discovery responses so subsequent Home and Search loads fetch fresh tracks. */
    override suspend fun clearCache() {
        cacheMutex.withLock {
            cache.clear()
            trackSeedCache.clear()
            trackSeedIndex = emptyMap()
        }
    }

    @Suppress("UNCHECKED_CAST")
    private suspend inline fun <T> cached(
        key: String,
        crossinline loader: suspend () -> AppResult<T>
    ): AppResult<T> {
        val now = clockMs()
        val hit = cacheMutex.withLock {
            val entry = cache[key]
            if (entry != null && (now - entry.storedAtMs) < cacheTtlMs) {
                entry.value as? T
            } else {
                cache.remove(key)
                null
            }
        }
        if (hit != null) return AppResult.Success(hit)

        var isOwner = false
        val deferred = inFlightMutex.withLock {
            inFlightRequests[key] ?: CompletableDeferred<AppResult<Any>>().also { created ->
                inFlightRequests[key] = created
                isOwner = true
            }
        }
        if (!isOwner) {
            return deferred.await() as AppResult<T>
        }

        return try {
            val result = loader()
            if (result is AppResult.Success) {
                cacheMutex.withLock {
                    cache[key] = CacheEntry(value = result.data as Any, storedAtMs = clockMs())
                    indexTrackSeedsLocked(result.data)
                }
            }
            deferred.complete(result as AppResult<Any>)
            result
        } catch (cancel: CancellationException) {
            deferred.cancel(cancel)
            throw cancel
        } catch (error: Exception) {
            val failure = AppResult.Failure(DomainError.Network(error.message ?: "Discovery request failed"))
            deferred.complete(failure)
            failure
        } finally {
            inFlightMutex.withLock {
                if (inFlightRequests[key] === deferred) {
                    inFlightRequests.remove(key)
                }
            }
        }
    }

    /**
     * Indexes any [Track] instances inside [payload] into [trackSeedCache] and publishes a
     * lock-free immutable snapshot in [trackSeedIndex] while holding [cacheMutex].
     */
    private fun indexTrackSeedsLocked(payload: Any?) {
        val tracks = when (payload) {
            is Track -> listOf(payload)
            is AlbumDetails -> payload.tracks
            is ArtistDetails -> payload.topTracks
            is SearchOverview -> payload.songs
            is List<*> -> payload.flatMap { element ->
                when (element) {
                    is Track -> listOf(element)
                    is CategoryRow -> element.tracks
                    else -> emptyList()
                }
            }
            else -> emptyList()
        }
        if (tracks.isEmpty()) return
        var changed = false
        for (track in tracks) {
            if (track.id.isBlank()) continue
            val existing = trackSeedCache[track.id]
            if (existing == null || (track.genres.isNotEmpty() || existing.genres.isEmpty())) {
                trackSeedCache[track.id] = track
                changed = true
            }
        }
        if (changed) {
            trackSeedIndex = trackSeedCache.toMap()
        }
    }

    private data class CacheEntry(
        val value: Any,
        val storedAtMs: Long
    )

    companion object {
        const val DEFAULT_CACHE_TTL_MS = 15 * 60 * 1000L
        private const val MAX_CACHE_ENTRIES = 200
        private const val MAX_TRACK_SEEDS = 500
        private val WHITESPACE_REGEX = Regex("\\s+")
        private const val CROSS_CHART_CONSENSUS_BONUS = 15
    }
}

/**
 * Combines [deezerTracks] and [appleTracks] using rank-based points (`maxSize - index`) plus a
 * consensus bonus when a track charts on both platforms, returning up to [limit] sorted tracks.
 */
internal fun mergeAndRankCharts(
    deezerTracks: List<Track>,
    appleTracks: List<Track>,
    limit: Int
): List<Track> {
    if (deezerTracks.isEmpty() && appleTracks.isEmpty()) return emptyList()
    val maxRankScore = maxOf(deezerTracks.size, appleTracks.size, 1)
    data class ScoredTrack(val track: Track, var score: Int, val sources: MutableSet<String>)

    val scored = linkedMapOf<String, ScoredTrack>()

    fun record(tracks: List<Track>, source: String) {
        tracks.forEachIndexed { index, track ->
            val key = chartMatchKey(track.title, track.artist)
            val points = (maxRankScore - index).coerceAtLeast(1)
            val existing = scored[key]
            if (existing == null) {
                scored[key] = ScoredTrack(track = track, score = points, sources = mutableSetOf(source))
            } else if (existing.sources.add(source)) {
                existing.score += points + 15
            }
        }
    }

    record(deezerTracks, "deezer")
    record(appleTracks, "apple")

    return scored.values
        .sortedByDescending { it.score }
        .take(limit)
        .map { it.track }
}

/**
 * Combines [deezerAlbums] and [appleAlbums] using rank-based points plus a consensus bonus.
 */
internal fun mergeAndRankAlbums(
    deezerAlbums: List<Album>,
    appleAlbums: List<Album>,
    limit: Int
): List<Album> {
    if (deezerAlbums.isEmpty() && appleAlbums.isEmpty()) return emptyList()
    val maxRankScore = maxOf(deezerAlbums.size, appleAlbums.size, 1)
    data class ScoredAlbum(val album: Album, var score: Int, val sources: MutableSet<String>)

    val scored = linkedMapOf<String, ScoredAlbum>()

    fun record(albums: List<Album>, source: String) {
        albums.forEachIndexed { index, album ->
            val key = chartMatchKey(album.title, album.artist)
            val points = (maxRankScore - index).coerceAtLeast(1)
            val existing = scored[key]
            if (existing == null) {
                scored[key] = ScoredAlbum(album = album, score = points, sources = mutableSetOf(source))
            } else if (existing.sources.add(source)) {
                existing.score += points + 15
            }
        }
    }

    record(deezerAlbums, "deezer")
    record(appleAlbums, "apple")

    return scored.values
        .sortedByDescending { it.score }
        .take(limit)
        .map { it.album }
}

/**
 * Produces a normalized `title|primaryArtist` key for matching tracks across Deezer and Apple charts.
 */
internal fun chartMatchKey(title: String, artist: String): String {
    val cleanTitle = title.lowercase()
        .replace(Regex("\\([^)]*\\)|\\[[^\\]]*\\]"), " ")
        .replace(Regex("[^a-z0-9\\s]"), " ")
        .replace(Regex("\\s+"), " ")
        .trim()
    val cleanArtist = artist.lowercase()
        .split(Regex("\\s*(?:,|&|feat\\.?|ft\\.?|with|x)\\s*"), limit = 2)
        .firstOrNull()
        .orEmpty()
        .replace(Regex("[^a-z0-9\\s]"), " ")
        .replace(Regex("\\s+"), " ")
        .trim()
    return "$cleanTitle|$cleanArtist"
}

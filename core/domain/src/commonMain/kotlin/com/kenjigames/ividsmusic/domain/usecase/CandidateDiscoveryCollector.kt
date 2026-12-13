package com.kenjigames.ividsmusic.domain.usecase

import com.kenjigames.ividsmusic.domain.model.Album
import com.kenjigames.ividsmusic.domain.model.InterestScore
import com.kenjigames.ividsmusic.domain.model.Track
import com.kenjigames.ividsmusic.domain.model.getOrNull
import com.kenjigames.ividsmusic.domain.port.LibraryRepository
import com.kenjigames.ividsmusic.domain.port.MusicDiscoveryRepository
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlin.coroutines.cancellation.CancellationException

/**
 * Pure domain candidate-expansion collaborator hydrating library context and gathering tracks
 * concurrently from track radio, top artists, 1-hop peers, deep-cut albums, and genre charts.
 */
class CandidateDiscoveryCollector(
    private val discoveryRepository: MusicDiscoveryRepository,
    private val libraryRepository: LibraryRepository?,
    private val noiseFilter: CatalogNoiseFilter,
    private val vectorModeler: TasteVectorModeler,
    private val clockMs: () -> Long
) {
    /** Aggregated candidate tracks and inferred 1-hop related artist affinity weights. */
    data class CandidateBundle(
        val tracks: List<Track>,
        val relatedArtistWeights: Map<String, Double>
    )

    /** Hydrated local playback history, seed metadata tracks, and saved albums from [LibraryRepository]. */
    data class LibraryHydrationResult(
        val recentIds: Set<String>,
        val seedMetadata: List<Track>,
        val savedAlbums: List<Album> = emptyList()
    )

    /**
     * Hydrates recent history IDs, liked/playlist seed track metadata, and saved albums from [libraryRepository].
     */
    suspend fun hydrateLibraryContext(
        recentPlayedTrackIds: Set<String>,
        seedMetadataTracks: List<Track>
    ): LibraryHydrationResult {
        val repo = libraryRepository ?: return LibraryHydrationResult(recentPlayedTrackIds, seedMetadataTracks)
        return try {
            val historyTracks = repo.observeHistory().first().map { it.track }
            val likedTracks = repo.observeLikedTracks().first()
            val playlistTracks = repo.observePlaylists().first().flatMap { it.tracks }
            val savedAlbums = repo.observeSavedAlbums().first()
            val effectiveRecent = recentPlayedTrackIds.ifEmpty { historyTracks.map { it.id }.toSet() }
            val libraryPool = (likedTracks + playlistTracks + historyTracks).distinctBy { it.id }
            val effectiveSeeds = if (seedMetadataTracks.isNotEmpty()) {
                (seedMetadataTracks + playlistTracks).distinctBy { it.id }
            } else {
                libraryPool
            }
            LibraryHydrationResult(
                recentIds = effectiveRecent,
                seedMetadata = effectiveSeeds,
                savedAlbums = savedAlbums
            )
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (_: Exception) {
            LibraryHydrationResult(recentPlayedTrackIds, seedMetadataTracks)
        }
    }

    /**
     * Fetches candidate tracks in parallel from track radio, top artists (plus 1-hop related artists with
     * propagated genres and deep-cut albums), and top genres, filtering seasonal noise and coalescing duplicates.
     */
    suspend fun collectCandidates(
        topTracks: List<InterestScore>,
        topArtists: List<InterestScore>,
        topGenres: List<InterestScore>,
        seedMetadata: List<Track>,
        userAllowsSeasonal: Boolean,
        dislikedGenreKeys: Set<String>
    ): CandidateBundle = coroutineScope {
        val artistGenresFromSeeds = buildMap<String, List<String>> {
            seedMetadata.forEach { track ->
                if (track.artistId.isNotBlank() && track.genres.isNotEmpty()) {
                    val existing = this[track.artistId].orEmpty()
                    put(track.artistId, (existing + track.genres).distinctBy { it.lowercase() })
                }
            }
        }

        val relatedJobs = topTracks.map { seed ->
            async { discoveryRepository.getRelatedTracks(seed.entityId, limit = 10).getOrNull().orEmpty() }
        }
        val artistDetailsJobs = topArtists.map { seed ->
            async { seed to discoveryRepository.getArtistDetails(seed.entityId, seed.displayName).getOrNull() }
        }
        val genreJobs = topGenres.map { seed ->
            async {
                discoveryRepository.getGenreTracks(seed.displayName, limit = 15)
                    .getOrNull().orEmpty()
                    .map { track ->
                        val hasGenre = track.genres.any { it.equals(seed.displayName, ignoreCase = true) }
                        if (hasGenre) track else track.copy(genres = (track.genres + seed.displayName).distinct())
                    }
            }
        }

        val resolvedArtistPairs = artistDetailsJobs.awaitAll()
        val seededArtistIds = topArtists.map { it.entityId }.toSet()
        val nowMs = clockMs()

        val directArtistTracks = resolvedArtistPairs.flatMap { (seed, details) ->
            if (details == null) return@flatMap emptyList()
            val inferredGenres = buildList {
                if (details.artist.genre.isNotBlank()) add(details.artist.genre)
                addAll(artistGenresFromSeeds[seed.entityId].orEmpty())
            }.distinctBy { it.lowercase() }
            details.topTracks.map { track ->
                if (track.genres.isNotEmpty() || inferredGenres.isEmpty()) track
                else track.copy(genres = inferredGenres)
            }
        }

        val relatedArtistsWithParent = resolvedArtistPairs
            .flatMap { (seed, details) ->
                if (details == null) return@flatMap emptyList()
                val parentGenres = buildList {
                    if (details.artist.genre.isNotBlank()) add(details.artist.genre)
                    addAll(artistGenresFromSeeds[seed.entityId].orEmpty())
                }.distinctBy { it.lowercase() }
                val parentWeight = vectorModeler.positiveLogWeight(seed.score.coerceAtLeast(1)) *
                    vectorModeler.recencyWeight(seed.lastUpdatedMs, nowMs)
                details.relatedArtists.map { peer ->
                    Triple(peer, parentGenres, parentWeight * RELATED_ARTIST_AFFINITY_RATIO)
                }
            }
            .filter { (peer, _, _) ->
                peer.id.isNotBlank() &&
                    peer.id !in seededArtistIds &&
                    !noiseFilter.isNoisyArtist(peer, userAllowsSeasonal)
            }
            .distinctBy { it.first.id }
            .take(MAX_RELATED_ARTIST_SEEDS)

        val relatedArtistWeights = relatedArtistsWithParent.associate { (peer, _, weight) -> peer.id to weight }
        val relatedArtistJobs = relatedArtistsWithParent.map { (peer, parentGenres, _) ->
            async {
                val details = discoveryRepository.getArtistDetails(peer.id, peer.name).getOrNull()
                val peerGenres = buildList {
                    if (details?.artist?.genre?.isNotBlank() == true) add(details.artist.genre)
                    if (peer.genre.isNotBlank()) add(peer.genre)
                    addAll(parentGenres)
                }.distinctBy { it.lowercase() }
                details?.topTracks.orEmpty().take(RELATED_ARTIST_TRACK_LIMIT).map { track ->
                    if (track.genres.isNotEmpty() || peerGenres.isEmpty()) track
                    else track.copy(genres = peerGenres)
                }
            }
        }

        val deepCutAlbumJobs = resolvedArtistPairs.take(2).mapNotNull { (seed, details) ->
            val album = details?.albums?.firstOrNull { it.trackCount >= 4 } ?: details?.albums?.firstOrNull()
            if (album == null || album.id.isBlank()) return@mapNotNull null
            val inferredGenres = buildList {
                if (details?.artist?.genre?.isNotBlank() == true) add(details.artist.genre)
                addAll(artistGenresFromSeeds[seed.entityId].orEmpty())
            }.distinctBy { it.lowercase() }
            async {
                discoveryRepository.getAlbumDetails(album.id).getOrNull()?.tracks.orEmpty()
                    .take(6)
                    .map { track ->
                        if (track.genres.isNotEmpty() || inferredGenres.isEmpty()) track
                        else track.copy(genres = inferredGenres)
                    }
            }
        }

        val warmCombined = buildList {
            addAll(directArtistTracks)
            deepCutAlbumJobs.awaitAll().forEach(::addAll)
            relatedArtistJobs.awaitAll().forEach(::addAll)
            relatedJobs.awaitAll().forEach(::addAll)
            genreJobs.awaitAll().forEach(::addAll)
        }
        val withFallbackCharts = if (warmCombined.size < MIN_CANDIDATE_POOL) {
            warmCombined + discoveryRepository.getChartTracks(limit = 20).getOrNull().orEmpty()
        } else {
            warmCombined
        }
        val filtered = coalesceCandidates(withFallbackCharts).filter { candidate ->
            !noiseFilter.isSeasonalNoise(candidate, userAllowsSeasonal) &&
                !(candidate.genres.isNotEmpty() && candidate.genres.all { it.trim().lowercase() in dislikedGenreKeys })
        }
        CandidateBundle(tracks = filtered, relatedArtistWeights = relatedArtistWeights)
    }

    /**
     * Merges duplicate [tracks] sharing either the same `id` or canonical `(title, artist)` key,
     * uniting genre tags and keeping the richest available year, rank, cover URL, and IDs.
     */
    fun coalesceCandidates(tracks: List<Track>): List<Track> {
        if (tracks.isEmpty()) return emptyList()
        val byId = LinkedHashMap<String, Track>(tracks.size)
        val matchToId = HashMap<String, String>(tracks.size)

        for (track in tracks) {
            if (track.id.isBlank()) continue
            val matchKey = normalizeMatchKey(track.title, track.artist)
            val existingId = if (byId.containsKey(track.id)) track.id else matchToId[matchKey]
            val existing = existingId?.let { byId[it] }
            if (existing == null) {
                byId[track.id] = track
                if (matchKey.isNotEmpty()) matchToId[matchKey] = track.id
            } else {
                val mergedGenres = (existing.genres + track.genres)
                    .map { it.trim() }
                    .filter { it.isNotEmpty() }
                    .distinctBy { it.lowercase() }
                byId[existing.id] = existing.copy(
                    artistId = existing.artistId.ifBlank { track.artistId },
                    album = existing.album.ifBlank { track.album },
                    albumId = existing.albumId.ifBlank { track.albumId },
                    coverUrl = existing.coverUrl.ifBlank { track.coverUrl },
                    durationSeconds = if (existing.durationSeconds > 0) existing.durationSeconds else track.durationSeconds,
                    genres = mergedGenres,
                    releaseYear = existing.releaseYear ?: track.releaseYear,
                    rank = maxOf(existing.rank, track.rank),
                    isLiked = existing.isLiked || track.isLiked
                )
            }
        }
        return byId.values.toList()
    }

    /** Produces a canonical lowercase `title|artist` deduplication key. */
    fun normalizeMatchKey(title: String, artist: String): String =
        "${title.trim().lowercase()}|${artist.trim().lowercase()}"

    private companion object {
        const val MAX_RELATED_ARTIST_SEEDS = 8
        const val RELATED_ARTIST_TRACK_LIMIT = 6
        const val MIN_CANDIDATE_POOL = 24
        const val RELATED_ARTIST_AFFINITY_RATIO = 0.45
    }
}

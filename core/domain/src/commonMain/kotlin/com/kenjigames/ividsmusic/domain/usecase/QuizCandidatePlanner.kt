package com.kenjigames.ividsmusic.domain.usecase

import com.kenjigames.ividsmusic.domain.model.Artist
import com.kenjigames.ividsmusic.domain.model.Genre
import com.kenjigames.ividsmusic.domain.model.TasteQuizAnswer
import com.kenjigames.ividsmusic.domain.model.TasteQuizQuestion
import com.kenjigames.ividsmusic.domain.model.TasteSignalSnapshot
import com.kenjigames.ividsmusic.domain.model.Track
import com.kenjigames.ividsmusic.domain.model.getOrNull
import com.kenjigames.ividsmusic.domain.port.MusicDiscoveryRepository
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope

/**
 * Pure domain planner selecting genre, warm/peer artist, and taste-matched track candidates
 * for [BuildTasteQuizUseCase] while filtering disliked and seasonal catalog noise.
 */
class QuizCandidatePlanner(
    private val discoveryRepository: MusicDiscoveryRepository,
    private val noiseFilter: CatalogNoiseFilter
) {

    /**
     * Builds an ordered, non-repeating calibration deck of up to [targetCount] interleaved questions
     * adapted to [snapshot] and [inSessionAnswers].
     */
    suspend fun assembleDeck(
        targetCount: Int,
        batchIndex: Int,
        snapshot: TasteSignalSnapshot,
        rawGenres: List<Genre>,
        excludedIds: Set<String>,
        inSessionAnswers: List<TasteQuizAnswer>
    ): List<TasteQuizQuestion> = coroutineScope {
        val allowSeasonal = snapshot.allowsSeasonalContent()
        val sessionArtistIds = inSessionAnswers
            .filterIsInstance<TasteQuizAnswer.ArtistAnswer>()
            .map { it.artist.id }
            .toSet()

        val genreQuota = if (snapshot.positiveGenreScores.size >= 4) {
            maxOf(1, targetCount / 5)
        } else {
            (targetCount / 3).coerceAtLeast(1)
        }
        val artistQuota = ((targetCount - genreQuota) / 2).coerceAtLeast(1)

        val resolvedGenres = resolveEligibleGenres(rawGenres, snapshot)
        val genreCandidates = selectGenreQuestions(resolvedGenres, snapshot, excludedIds, genreQuota)

        val preferredArtists = snapshot.topPreferredArtists(MAX_WARM_ARTIST_SEEDS)
        val preferredGenres = snapshot.topPreferredGenres(MAX_WARM_GENRE_SEEDS)

        val artistDetailsDef = async {
            preferredArtists.map { seed ->
                async { discoveryRepository.getArtistDetails(seed.id, seed.name).getOrNull() }
            }.awaitAll().filterNotNull()
        }
        val genreArtistsDef = async {
            preferredGenres.mapIndexed { idx, genre ->
                async {
                    val offset = ((batchIndex + idx) * 8) % 24
                    discoveryRepository.searchArtists(genre, limit = 16, offset = offset).getOrNull().orEmpty()
                }
            }.awaitAll().flatten()
        }
        val genreTracksDef = async {
            preferredGenres.map { genre ->
                async {
                    discoveryRepository.getGenreTracks(genre, limit = 15)
                        .getOrNull().orEmpty()
                        .map { track ->
                            if (track.genres.any { it.equals(genre, ignoreCase = true) }) track
                            else track.copy(genres = (track.genres + genre).distinct())
                        }
                }
            }.awaitAll().flatten()
        }
        val relatedTracksDef = async {
            snapshot.libraryTracks
                .filter { it.id.isNotBlank() && it.id !in snapshot.dislikedTrackIds }
                .take(2)
                .map { seed ->
                    async { discoveryRepository.getRelatedTracks(seed.id, limit = 10).getOrNull().orEmpty() }
                }.awaitAll().flatten()
        }

        val artistDetails = artistDetailsDef.await()
        val genreSearchArtists = genreArtistsDef.await()
        val genreTracks = genreTracksDef.await()
        val relatedSeedTracks = relatedTracksDef.await()

        val warmPeerArtists = artistDetails.flatMap { details ->
            val parentGenre = details.artist.genre.takeIf { it.isNotBlank() }
            details.relatedArtists.map { peer ->
                if (peer.genre.isNotBlank() || parentGenre == null) peer else peer.copy(genre = parentGenre)
            }
        }

        var artistPool = filterEligibleArtists(
            artists = warmPeerArtists + genreSearchArtists,
            snapshot = snapshot,
            excludedIds = excludedIds,
            sessionArtistIds = sessionArtistIds,
            allowSeasonal = allowSeasonal
        )
        if (artistPool.size < artistQuota) {
            val chartArtists = discoveryRepository.getChartArtists(limit = 40).getOrNull().orEmpty()
            val fallbackArtists = if (chartArtists.isEmpty() && resolvedGenres.isNotEmpty()) {
                val fallbackGenre = resolvedGenres[batchIndex % resolvedGenres.size].name
                discoveryRepository.searchArtists(fallbackGenre, limit = 20, offset = (batchIndex / resolvedGenres.size) * 16)
                    .getOrNull().orEmpty()
            } else {
                chartArtists
            }
            artistPool = filterEligibleArtists(
                artists = artistPool + fallbackArtists,
                snapshot = snapshot,
                excludedIds = excludedIds,
                sessionArtistIds = sessionArtistIds,
                allowSeasonal = allowSeasonal
            )
        }

        val artistCandidates = artistPool.take(artistQuota).map { artist ->
            TasteQuizQuestion.ArtistQuestion(id = "quiz_artist_${artist.id}", artist = artist)
        }

        val likedArtistTracks = artistDetails.flatMap { details ->
            val artistGenre = details.artist.genre.takeIf { it.isNotBlank() }
            details.topTracks.map { track ->
                if (track.genres.isNotEmpty() || artistGenre == null) track else track.copy(genres = listOf(artistGenre))
            }
        }
        val peerTrackPool = warmPeerArtists
            .filter { it.id !in snapshot.dislikedArtistIds }
            .distinctBy { it.id }
            .take(3)
            .map { peer ->
                async {
                    val details = discoveryRepository.getArtistDetails(peer.id, peer.name).getOrNull()
                    val peerGenre = details?.artist?.genre?.takeIf { it.isNotBlank() } ?: peer.genre.takeIf { it.isNotBlank() }
                    details?.topTracks.orEmpty().take(5).map { track ->
                        if (track.genres.isNotEmpty() || peerGenre == null) track else track.copy(genres = listOf(peerGenre))
                    }
                }
            }.awaitAll().flatten()

        var trackPool = filterEligibleTracks(
            tracks = interleaveLists(
                rotateForBatch(likedArtistTracks, batchIndex),
                peerTrackPool,
                relatedSeedTracks,
                genreTracks
            ),
            snapshot = snapshot,
            excludedIds = excludedIds,
            allowSeasonal = allowSeasonal
        )
        val trackQuota = (targetCount - genreCandidates.size - artistCandidates.size).coerceAtLeast(1)
        if (trackPool.size < trackQuota) {
            val chartDef = async { discoveryRepository.getChartTracks(limit = 30).getOrNull().orEmpty() }
            val searchDef = async {
                when {
                    preferredGenres.isNotEmpty() -> {
                        val g = preferredGenres[batchIndex % preferredGenres.size]
                        discoveryRepository.searchTracks(g, limit = 20, offset = batchIndex * 10).getOrNull().orEmpty()
                    }
                    resolvedGenres.isNotEmpty() -> {
                        val g = resolvedGenres[batchIndex % resolvedGenres.size].name
                        discoveryRepository.searchTracks(g, limit = 20, offset = (batchIndex / resolvedGenres.size) * 16)
                            .getOrNull().orEmpty()
                    }
                    else -> emptyList()
                }
            }
            trackPool = filterEligibleTracks(
                tracks = trackPool + chartDef.await() + searchDef.await(),
                snapshot = snapshot,
                excludedIds = excludedIds,
                allowSeasonal = allowSeasonal
            )
        }

        val trackCandidates = trackPool
            .distinctBy { it.artistId.ifBlank { it.artist.lowercase() } }
            .take(trackQuota)
            .map { track -> TasteQuizQuestion.TrackRatingQuestion(id = "quiz_track_${track.id}", track = track) }

        interleaveQuestions(genreCandidates, artistCandidates, trackCandidates)
            .distinctBy { it.id }
            .filter { it.id !in excludedIds }
            .take(targetCount)
    }

    /** Filters remote or fallback genres against listener dislikes and [CatalogNoiseFilter]. */
    private fun resolveEligibleGenres(rawGenres: List<Genre>, snapshot: TasteSignalSnapshot): List<Genre> {
        val cleaned = rawGenres
            .filter { it.name.isNotBlank() }
            .distinctBy { it.name.lowercase() }
            .ifEmpty {
                MusicDiscoveryRepository.DEFAULT_GENRES.mapIndexed { idx, name ->
                    Genre(id = "default_$idx", name = name)
                }
            }
        return cleaned.filter { genre ->
            val liked = snapshot.isLikedGenre(genre.name)
            !snapshot.isDislikedGenre(genre.name) && !noiseFilter.isExcludedGenre(genre.name, userAllowsGenre = liked)
        }
    }

    /** Selects unrated genres ordered by core musical relevance before falling back to liked genres. */
    private fun selectGenreQuestions(
        resolvedGenres: List<Genre>,
        snapshot: TasteSignalSnapshot,
        excludedIds: Set<String>,
        quota: Int
    ): List<TasteQuizQuestion.GenreQuestion> {
        val candidates = resolvedGenres
            .map { genre ->
                TasteQuizQuestion.GenreQuestion(
                    id = "quiz_genre_${genre.name.lowercase()}",
                    genreName = genre.name,
                    artworkUrl = genre.coverUrl.ifBlank { null }
                )
            }
            .filter { it.id !in excludedIds }
        val unrated = candidates
            .filter { !snapshot.isLikedGenre(it.genreName) }
            .sortedBy { coreGenrePriority(it.genreName) }
        if (unrated.size >= quota) return unrated.take(quota)
        val fallback = candidates
            .filter { snapshot.isLikedGenre(it.genreName) }
            .sortedBy { coreGenrePriority(it.genreName) }
        return (unrated + fallback).take(quota)
    }

    /** Maps core musical genres to ascending priority indices so mainstream genres surface first. */
    private fun coreGenrePriority(genreName: String): Int {
        val idx = CORE_GENRE_PRIORITY.indexOf(genreName.trim().lowercase())
        return if (idx >= 0) idx else CORE_GENRE_PRIORITY.size
    }

    /** Filters and deduplicates [artists] against exclusions, dislikes, and catalog noise. */
    private fun filterEligibleArtists(
        artists: List<Artist>,
        snapshot: TasteSignalSnapshot,
        excludedIds: Set<String>,
        sessionArtistIds: Set<String>,
        allowSeasonal: Boolean
    ): List<Artist> = artists
        .filter { artist ->
            artist.id.isNotBlank() &&
                artist.name.isNotBlank() &&
                "quiz_artist_${artist.id}" !in excludedIds &&
                artist.id !in sessionArtistIds &&
                !snapshot.isDislikedArtist(artist.id) &&
                !noiseFilter.isNoisyArtist(artist, allowSeasonal)
        }
        .distinctBy { it.id }

    /** Filters and deduplicates [tracks] against exclusions, dislikes, and seasonal noise. */
    private fun filterEligibleTracks(
        tracks: List<Track>,
        snapshot: TasteSignalSnapshot,
        excludedIds: Set<String>,
        allowSeasonal: Boolean
    ): List<Track> = tracks
        .filter { track ->
            track.id.isNotBlank() &&
                track.title.isNotBlank() &&
                "quiz_track_${track.id}" !in excludedIds &&
                track.id !in snapshot.dislikedTrackIds &&
                !snapshot.isDislikedArtist(track.artistId) &&
                !(track.genres.isNotEmpty() && track.genres.all { snapshot.isDislikedGenre(it) }) &&
                !noiseFilter.isSeasonalNoise(track, allowSeasonal)
        }
        .distinctBy { it.id }

    /** Rotates track order across [batchIndex] so repeated quiz batches stay fresh. */
    private fun rotateForBatch(tracks: List<Track>, batchIndex: Int): List<Track> {
        if (tracks.size <= 1 || batchIndex <= 0) return tracks
        val offset = batchIndex % tracks.size
        return tracks.drop(offset) + tracks.take(offset)
    }

    /** Interleaves multiple track lists round-robin to blend artists and genres. */
    private fun interleaveLists(vararg lists: List<Track>): List<Track> {
        val result = mutableListOf<Track>()
        val maxLen = lists.maxOfOrNull { it.size } ?: 0
        for (i in 0 until maxLen) {
            for (list in lists) list.getOrNull(i)?.let(result::add)
        }
        return result
    }

    /** Interleaves genre, artist, and track questions round-robin. */
    private fun interleaveQuestions(
        genres: List<TasteQuizQuestion>,
        artists: List<TasteQuizQuestion>,
        tracks: List<TasteQuizQuestion>
    ): List<TasteQuizQuestion> {
        val result = mutableListOf<TasteQuizQuestion>()
        val maxLen = maxOf(genres.size, artists.size, tracks.size)
        for (i in 0 until maxLen) {
            genres.getOrNull(i)?.let(result::add)
            artists.getOrNull(i)?.let(result::add)
            tracks.getOrNull(i)?.let(result::add)
        }
        return result
    }

    private companion object {
        const val MAX_WARM_ARTIST_SEEDS = 4
        const val MAX_WARM_GENRE_SEEDS = 3
        val CORE_GENRE_PRIORITY = listOf(
            "pop", "rock", "hip-hop", "rap/hip hop", "electronic", "electro",
            "dance", "r&b", "alternative", "indie", "hardcore", "metal",
            "jazz", "soul", "latin", "reggae", "blues", "classical", "folk", "country"
        )
    }
}

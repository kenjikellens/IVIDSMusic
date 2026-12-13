package com.kenjigames.ividsmusic.domain.usecase

import com.kenjigames.ividsmusic.domain.model.AppResult
import com.kenjigames.ividsmusic.domain.model.Artist
import com.kenjigames.ividsmusic.domain.model.DomainError
import com.kenjigames.ividsmusic.domain.model.Genre
import com.kenjigames.ividsmusic.domain.model.ScoreEntityType
import com.kenjigames.ividsmusic.domain.model.TasteQuizAnswer
import com.kenjigames.ividsmusic.domain.model.TasteQuizQuestion
import com.kenjigames.ividsmusic.domain.model.TasteSignalSnapshot
import com.kenjigames.ividsmusic.domain.model.Track
import com.kenjigames.ividsmusic.domain.model.getOrNull
import com.kenjigames.ividsmusic.domain.port.LibraryRepository
import com.kenjigames.ividsmusic.domain.port.MusicDiscoveryRepository
import com.kenjigames.ividsmusic.domain.port.ScoreRepository
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlin.coroutines.cancellation.CancellationException

/**
 * Pure domain use case assembling an adaptive, non-repeating calibration deck of Genre, Artist,
 * and Track-rating questions. Prioritizes the listener's liked/library artists, 1-hop related peers,
 * and preferred genres while suppressing seasonal holiday and non-music catalog noise.
 */
class BuildTasteQuizUseCase(
    private val discoveryRepository: MusicDiscoveryRepository,
    private val scoreRepository: ScoreRepository,
    private val libraryRepository: LibraryRepository? = null,
    private val noiseFilter: CatalogNoiseFilter = CatalogNoiseFilter(),
    private val clockMs: () -> Long = { System.currentTimeMillis() }
) {

    /**
     * Fetches taste signals, genres, artist peers, and genre-seeded catalog items concurrently to build
     * a non-repeating deck of up to [maxQuestions] questions adapted to [inSessionAnswers].
     */
    suspend operator fun invoke(
        maxQuestions: Int = DEFAULT_MAX_QUESTIONS,
        excludedQuestionIds: Set<String> = emptySet(),
        batchIndex: Int = 0,
        inSessionAnswers: List<TasteQuizAnswer> = emptyList()
    ): AppResult<List<TasteQuizQuestion>> = try {
        val targetCount = maxQuestions.coerceAtLeast(3)
        val (existingScores, libraryContext, rawGenres) = coroutineScope {
            val scoresDef = async { scoreRepository.getAllScores() }
            val libraryDef = async { loadLibraryContext() }
            val genresDef = async { discoveryRepository.getGenres().getOrNull().orEmpty() }
            Triple(scoresDef.await(), libraryDef.await(), genresDef.await())
        }

        val snapshot = TasteSignalSnapshot.from(
            scores = existingScores,
            libraryTracks = libraryContext.tracks,
            savedAlbums = libraryContext.savedAlbums,
            inSessionAnswers = inSessionAnswers,
            nowMs = clockMs(),
            noiseFilter = noiseFilter
        )
        val allowSeasonal = snapshot.allowsSeasonalContent()
        val answeredIds = buildAnsweredExclusionSet(excludedQuestionIds, inSessionAnswers)
        val sessionArtistIds = inSessionAnswers
            .filterIsInstance<TasteQuizAnswer.ArtistAnswer>()
            .map { it.artist.id }
            .toSet()

        val likedGenresCount = snapshot.positiveGenreScores.size
        val genreQuota = when {
            likedGenresCount >= 4 -> maxOf(1, targetCount / 5)
            else -> (targetCount / 3).coerceAtLeast(1)
        }
        val artistQuota = ((targetCount - genreQuota) / 2).coerceAtLeast(1)

        val resolvedGenres = resolveEligibleGenres(rawGenres, snapshot)
        val genreCandidates = selectGenreQuestions(
            resolvedGenres = resolvedGenres,
            snapshot = snapshot,
            excludedIds = answeredIds,
            quota = genreQuota
        )

        val preferredArtists = snapshot.topPreferredArtists(MAX_WARM_ARTIST_SEEDS)
        val preferredGenres = snapshot.topPreferredGenres(MAX_WARM_GENRE_SEEDS)

        val (artistDetails, genreSearchArtists, genreTracks, relatedSeedTracks) = coroutineScope {
            val artistDetailsDef = async {
                preferredArtists.map { seed ->
                    async { discoveryRepository.getArtistDetails(seed.id, seed.name).getOrNull() }
                }.awaitAll().filterNotNull()
            }
            val genreArtistsDef = async {
                preferredGenres.mapIndexed { idx, genre ->
                    async {
                        val offset = ((batchIndex + idx) * 8) % 24
                        discoveryRepository.searchArtists(genre, limit = 16, offset = offset)
                            .getOrNull().orEmpty()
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
            Quadruple(
                artistDetailsDef.await(),
                genreArtistsDef.await(),
                genreTracksDef.await(),
                relatedTracksDef.await()
            )
        }

        val warmPeerArtists = artistDetails.flatMap { details ->
            val parentGenres = listOf(details.artist.genre).filter { it.isNotBlank() }
            details.relatedArtists.map { peer ->
                if (peer.genre.isNotBlank() || parentGenres.isEmpty()) peer
                else peer.copy(genre = parentGenres.first())
            }
        }

        var artistPool = (warmPeerArtists + genreSearchArtists)
            .filterEligibleArtists(snapshot, answeredIds, sessionArtistIds, allowSeasonal)

        if (artistPool.size < artistQuota) {
            val chartArtists = discoveryRepository.getChartArtists(limit = 40).getOrNull().orEmpty()
            val fallbackArtists = if (chartArtists.isEmpty() && resolvedGenres.isNotEmpty()) {
                val fallbackGenre = resolvedGenres[batchIndex % resolvedGenres.size].name
                discoveryRepository.searchArtists(fallbackGenre, limit = 20, offset = (batchIndex / resolvedGenres.size) * 16)
                    .getOrNull().orEmpty()
            } else {
                chartArtists
            }
            artistPool = (artistPool + fallbackArtists)
                .filterEligibleArtists(snapshot, answeredIds, sessionArtistIds, allowSeasonal)
        }

        val artistCandidates = artistPool
            .take(artistQuota)
            .map { artist ->
                TasteQuizQuestion.ArtistQuestion(
                    id = "quiz_artist_${artist.id}",
                    artist = artist
                )
            }

        val likedArtistTracks = artistDetails.flatMap { details ->
            val artistGenre = details.artist.genre.takeIf { it.isNotBlank() }
            details.topTracks.map { track ->
                if (track.genres.isNotEmpty() || artistGenre == null) track
                else track.copy(genres = listOf(artistGenre))
            }
        }

        val peerTrackPool = coroutineScope {
            warmPeerArtists
                .filter { it.id !in snapshot.dislikedArtistIds }
                .distinctBy { it.id }
                .take(3)
                .map { peer ->
                    async {
                        val details = discoveryRepository.getArtistDetails(peer.id, peer.name).getOrNull()
                        val peerGenre = details?.artist?.genre?.takeIf { it.isNotBlank() } ?: peer.genre.takeIf { it.isNotBlank() }
                        details?.topTracks.orEmpty().take(5).map { track ->
                            if (track.genres.isNotEmpty() || peerGenre == null) track
                            else track.copy(genres = listOf(peerGenre))
                        }
                    }
                }.awaitAll().flatten()
        }

        var trackPool = interleaveLists(
            likedArtistTracks.shuffledIfVaried(batchIndex),
            peerTrackPool,
            relatedSeedTracks,
            genreTracks
        ).filterEligibleTracks(snapshot, answeredIds, allowSeasonal)

        val trackQuota = (targetCount - genreCandidates.size - artistCandidates.size).coerceAtLeast(1)
        if (trackPool.size < trackQuota) {
            val fallbackTracks = coroutineScope {
                val chartDef = async { discoveryRepository.getChartTracks(limit = 30).getOrNull().orEmpty() }
                val searchDef = async {
                    if (preferredGenres.isNotEmpty()) {
                        val g = preferredGenres[batchIndex % preferredGenres.size]
                        discoveryRepository.searchTracks(g, limit = 20, offset = batchIndex * 10).getOrNull().orEmpty()
                    } else if (resolvedGenres.isNotEmpty()) {
                        val g = resolvedGenres[batchIndex % resolvedGenres.size].name
                        discoveryRepository.searchTracks(g, limit = 20, offset = (batchIndex / resolvedGenres.size) * 16).getOrNull().orEmpty()
                    } else {
                        emptyList()
                    }
                }
                chartDef.await() + searchDef.await()
            }
            trackPool = (trackPool + fallbackTracks)
                .filterEligibleTracks(snapshot, answeredIds, allowSeasonal)
        }

        val trackCandidates = trackPool
            .distinctBy { it.artistId.ifBlank { it.artist.lowercase() } }
            .take(trackQuota)
            .map { track ->
                TasteQuizQuestion.TrackRatingQuestion(
                    id = "quiz_track_${track.id}",
                    track = track
                )
            }

        val deck = interleaveQuestions(genreCandidates, artistCandidates, trackCandidates)
            .distinctBy { it.id }
            .filter { it.id !in answeredIds }
            .take(targetCount)

        if (deck.isEmpty()) {
            AppResult.Failure(DomainError.Network("No catalog items available for the interest test"))
        } else {
            AppResult.Success(deck)
        }
    } catch (cancel: CancellationException) {
        throw cancel
    } catch (error: Exception) {
        AppResult.Failure(DomainError.Unknown(error.message ?: "Failed to build interest test", error::class.simpleName))
    }

    /** Loads liked, playlist, history, and saved album signals from [libraryRepository] safely. */
    private suspend fun loadLibraryContext(): LibraryContext {
        val repo = libraryRepository ?: return LibraryContext()
        return try {
            val liked = repo.observeLikedTracks().first()
            val playlistTracks = repo.observePlaylists().first().flatMap { it.tracks }
            val historyTracks = repo.observeHistory().first().map { it.track }
            val albums = repo.observeSavedAlbums().first()
            LibraryContext(
                tracks = (liked + playlistTracks + historyTracks).distinctBy { it.id },
                savedAlbums = albums
            )
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (_: Exception) {
            LibraryContext()
        }
    }

    /** Collects question and entity IDs already answered in-session or excluded from prior batches. */
    private fun buildAnsweredExclusionSet(
        excludedIds: Set<String>,
        inSessionAnswers: List<TasteQuizAnswer>
    ): Set<String> {
        val set = HashSet<String>(excludedIds)
        for (answer in inSessionAnswers) {
            set += answer.questionId
            when (answer) {
                is TasteQuizAnswer.GenreAnswer -> set += "quiz_genre_${answer.genreName.trim().lowercase()}"
                is TasteQuizAnswer.ArtistAnswer -> set += "quiz_artist_${answer.artist.id}"
                is TasteQuizAnswer.TrackStarAnswer -> set += "quiz_track_${answer.track.id}"
            }
        }
        return set
    }

    /** Filters remote or default genres against listener dislikes and [CatalogNoiseFilter]. */
    private fun resolveEligibleGenres(
        rawGenres: List<Genre>,
        snapshot: TasteSignalSnapshot
    ): List<Genre> {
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
            !snapshot.isDislikedGenre(genre.name) &&
                !noiseFilter.isExcludedGenre(genre.name, userAllowsGenre = liked)
        }
    }

    /** Selects unrated, non-disliked genres prioritized by core musical relevance. */
    private fun selectGenreQuestions(
        resolvedGenres: List<Genre>,
        snapshot: TasteSignalSnapshot,
        excludedIds: Set<String>,
        quota: Int
    ): List<TasteQuizQuestion.GenreQuestion> {
        val unrated = resolvedGenres
            .map { genre ->
                TasteQuizQuestion.GenreQuestion(
                    id = "quiz_genre_${genre.name.lowercase()}",
                    genreName = genre.name,
                    artworkUrl = genre.coverUrl.ifBlank { null }
                )
            }
            .filter { it.id !in excludedIds }

        val notYetLiked = unrated
            .filter { !snapshot.isLikedGenre(it.genreName) }
            .sortedBy { coreGenrePriority(it.genreName) }
        if (notYetLiked.size >= quota) return notYetLiked.take(quota)

        val fallbackLiked = unrated
            .filter { snapshot.isLikedGenre(it.genreName) }
            .sortedBy { coreGenrePriority(it.genreName) }
        return (notYetLiked + fallbackLiked).take(quota)
    }

    /** Maps core musical genres to ascending priority indices so mainstream genres surface first. */
    private fun coreGenrePriority(genreName: String): Int {
        val idx = CORE_GENRE_PRIORITY.indexOf(genreName.trim().lowercase())
        return if (idx >= 0) idx else CORE_GENRE_PRIORITY.size
    }

    /** Filters and deduplicates candidate artists against exclusions, dislikes, and catalog noise. */
    private fun List<Artist>.filterEligibleArtists(
        snapshot: TasteSignalSnapshot,
        excludedIds: Set<String>,
        sessionArtistIds: Set<String>,
        allowSeasonal: Boolean
    ): List<Artist> = this
        .filter { artist ->
            artist.id.isNotBlank() &&
                artist.name.isNotBlank() &&
                "quiz_artist_${artist.id}" !in excludedIds &&
                artist.id !in sessionArtistIds &&
                !snapshot.isDislikedArtist(artist.id) &&
                !noiseFilter.isNoisyArtist(artist, allowSeasonal)
        }
        .distinctBy { it.id }

    /** Filters and deduplicates candidate tracks against exclusions, dislikes, and seasonal noise. */
    private fun List<Track>.filterEligibleTracks(
        snapshot: TasteSignalSnapshot,
        excludedIds: Set<String>,
        allowSeasonal: Boolean
    ): List<Track> = this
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

    /** Rotates track list order across [batchIndex] so repeated quiz batches stay varied. */
    private fun List<Track>.shuffledIfVaried(batchIndex: Int): List<Track> {
        if (size <= 1 || batchIndex <= 0) return this
        val offset = batchIndex % size
        return drop(offset) + take(offset)
    }

    /** Interleaves multiple candidate track lists round-robin to blend artists and genres. */
    private fun interleaveLists(vararg lists: List<Track>): List<Track> {
        val result = mutableListOf<Track>()
        val maxLen = lists.maxOfOrNull { it.size } ?: 0
        for (i in 0 until maxLen) {
            for (list in lists) {
                list.getOrNull(i)?.let(result::add)
            }
        }
        return result
    }

    /** Interleaves genre, artist, and track questions round-robin so every endless batch feels varied. */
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

    private data class LibraryContext(
        val tracks: List<Track> = emptyList(),
        val savedAlbums: List<com.kenjigames.ividsmusic.domain.model.Album> = emptyList()
    )

    private data class Quadruple<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)

    companion object {
        const val DEFAULT_MAX_QUESTIONS = 12
        private const val MAX_WARM_ARTIST_SEEDS = 4
        private const val MAX_WARM_GENRE_SEEDS = 3
        private val CORE_GENRE_PRIORITY = listOf(
            "pop",
            "rock",
            "hip-hop",
            "rap/hip hop",
            "electronic",
            "electro",
            "dance",
            "r&b",
            "alternative",
            "indie",
            "hardcore",
            "metal",
            "jazz",
            "soul",
            "latin",
            "reggae",
            "blues",
            "classical",
            "folk",
            "country"
        )
    }
}

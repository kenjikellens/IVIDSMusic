package com.kenjigames.ividsmusic.domain.usecase

import com.kenjigames.ividsmusic.domain.model.AppResult
import com.kenjigames.ividsmusic.domain.model.DomainError
import com.kenjigames.ividsmusic.domain.model.ScoreEntityType
import com.kenjigames.ividsmusic.domain.model.TasteQuizQuestion
import com.kenjigames.ividsmusic.domain.model.getOrNull
import com.kenjigames.ividsmusic.domain.port.MusicDiscoveryRepository
import com.kenjigames.ividsmusic.domain.port.ScoreRepository
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlin.coroutines.cancellation.CancellationException

/**
 * Pure domain use case that assembles a balanced calibration deck of Genre, Artist, and Track-rating questions.
 * Prioritizes lower-scored or unrated catalog entities from [MusicDiscoveryRepository] and [ScoreRepository] to maximize taste signal.
 */
class BuildTasteQuizUseCase(
    private val discoveryRepository: MusicDiscoveryRepository,
    private val scoreRepository: ScoreRepository
) {

    /**
     * Fetches genres, chart items, and paged genre-seeded catalog items concurrently to build a non-repeating
     * batch of up to [maxQuestions] questions, excluding every ID in [excludedQuestionIds].
     */
    suspend operator fun invoke(
        maxQuestions: Int = DEFAULT_MAX_QUESTIONS,
        excludedQuestionIds: Set<String> = emptySet(),
        batchIndex: Int = 0
    ): AppResult<List<TasteQuizQuestion>> = try {
        val targetCount = maxQuestions.coerceAtLeast(3)
        val perCategory = (targetCount / 3).coerceAtLeast(1)

        val (existingScores, genres, chartArtists, chartTracks) = coroutineScope {
            val scoresDeferred = async { scoreRepository.getAllScores() }
            val genresDeferred = async { discoveryRepository.getGenres().getOrNull().orEmpty() }
            val artistsDeferred = async {
                if (batchIndex == 0) discoveryRepository.getChartArtists(limit = 40).getOrNull().orEmpty()
                else emptyList()
            }
            val tracksDeferred = async {
                if (batchIndex == 0) discoveryRepository.getChartTracks(limit = 40).getOrNull().orEmpty()
                else emptyList()
            }
            Quadruple(
                scoresDeferred.await(),
                genresDeferred.await(),
                artistsDeferred.await(),
                tracksDeferred.await()
            )
        }

        val genreScores = existingScores
            .filter { it.entityType == ScoreEntityType.GENRE }
            .associate { it.entityId.lowercase() to it.score }
        val artistScores = existingScores
            .filter { it.entityType == ScoreEntityType.ARTIST }
            .associate { it.entityId to it.score }
        val trackScores = existingScores
            .filter { it.entityType == ScoreEntityType.TRACK }
            .associate { it.entityId to it.score }

        val resolvedGenres = genres
            .filter { it.name.isNotBlank() }
            .distinctBy { it.name.lowercase() }
            .ifEmpty {
                MusicDiscoveryRepository.DEFAULT_GENRES.mapIndexed { idx, name ->
                    com.kenjigames.ividsmusic.domain.model.Genre(id = "default_$idx", name = name)
                }
            }

        val genreCandidates = resolvedGenres
            .map { genre ->
                TasteQuizQuestion.GenreQuestion(
                    id = "quiz_genre_${genre.name.lowercase()}",
                    genreName = genre.name,
                    artworkUrl = genre.coverUrl.ifBlank { null }
                )
            }
            .filter { it.id !in excludedQuestionIds }
            .sortedBy { genreScores[it.genreName.lowercase()] ?: -1 }
            .take(perCategory)

        var artistPool = chartArtists
            .filter { it.id.isNotBlank() && it.name.isNotBlank() }
            .distinctBy { it.id }
            .filter { "quiz_artist_${it.id}" !in excludedQuestionIds }

        var trackPool = chartTracks
            .filter { it.id.isNotBlank() && it.title.isNotBlank() }
            .distinctBy { it.id }
            .filter { "quiz_track_${it.id}" !in excludedQuestionIds }

        if (artistPool.size < perCategory || trackPool.size < perCategory) {
            val seedGenre = resolvedGenres[batchIndex % resolvedGenres.size].name
            val searchOffset = (batchIndex / resolvedGenres.size) * 24
            val (searchedArtists, searchedTracks) = coroutineScope {
                val aDeferred = async {
                    if (artistPool.size < perCategory) {
                        discoveryRepository.searchArtists(seedGenre, limit = 24, offset = searchOffset)
                            .getOrNull().orEmpty()
                    } else emptyList()
                }
                val tDeferred = async {
                    if (trackPool.size < perCategory) {
                        discoveryRepository.searchTracks(seedGenre, limit = 24, offset = searchOffset)
                            .getOrNull().orEmpty()
                    } else emptyList()
                }
                aDeferred.await() to tDeferred.await()
            }
            artistPool = (artistPool + searchedArtists)
                .filter { it.id.isNotBlank() && it.name.isNotBlank() }
                .distinctBy { it.id }
                .filter { "quiz_artist_${it.id}" !in excludedQuestionIds }
            trackPool = (trackPool + searchedTracks)
                .filter { it.id.isNotBlank() && it.title.isNotBlank() }
                .distinctBy { it.id }
                .filter { "quiz_track_${it.id}" !in excludedQuestionIds }
        }

        val artistCandidates = artistPool
            .sortedBy { artistScores[it.id] ?: -1 }
            .take(perCategory)
            .map { artist ->
                TasteQuizQuestion.ArtistQuestion(
                    id = "quiz_artist_${artist.id}",
                    artist = artist
                )
            }

        val trackCandidates = trackPool
            .distinctBy { it.artistId.ifBlank { it.artist.lowercase() } }
            .sortedBy { trackScores[it.id] ?: -1 }
            .take(targetCount - genreCandidates.size - artistCandidates.size)
            .map { track ->
                TasteQuizQuestion.TrackRatingQuestion(
                    id = "quiz_track_${track.id}",
                    track = track
                )
            }

        val deck = interleave(genreCandidates, artistCandidates, trackCandidates)
            .distinctBy { it.id }
            .filter { it.id !in excludedQuestionIds }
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

    /** Interleaves genre, artist, and track questions round-robin so every endless batch feels varied. */
    private fun interleave(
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

    private data class Quadruple<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)

    companion object {
        const val DEFAULT_MAX_QUESTIONS = 12
    }
}

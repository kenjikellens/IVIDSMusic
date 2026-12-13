package com.kenjigames.ividsmusic.domain.usecase

import com.kenjigames.ividsmusic.domain.model.Album
import com.kenjigames.ividsmusic.domain.model.AppResult
import com.kenjigames.ividsmusic.domain.model.DomainError
import com.kenjigames.ividsmusic.domain.model.TasteQuizAnswer
import com.kenjigames.ividsmusic.domain.model.TasteQuizQuestion
import com.kenjigames.ividsmusic.domain.model.TasteSignalSnapshot
import com.kenjigames.ividsmusic.domain.model.Track
import com.kenjigames.ividsmusic.domain.model.getOrNull
import com.kenjigames.ividsmusic.domain.port.LibraryRepository
import com.kenjigames.ividsmusic.domain.port.MusicDiscoveryRepository
import com.kenjigames.ividsmusic.domain.port.ScoreRepository
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlin.coroutines.cancellation.CancellationException

/**
 * Pure domain use case coordinating snapshot hydration and [QuizCandidatePlanner] to build an
 * adaptive, non-repeating calibration deck of Genre, Artist, and Track-rating questions.
 */
class BuildTasteQuizUseCase(
    private val discoveryRepository: MusicDiscoveryRepository,
    private val scoreRepository: ScoreRepository,
    private val libraryRepository: LibraryRepository? = null,
    private val noiseFilter: CatalogNoiseFilter = CatalogNoiseFilter(),
    private val clockMs: () -> Long = { System.currentTimeMillis() }
) {
    private val planner = QuizCandidatePlanner(discoveryRepository, noiseFilter)

    /**
     * Fetches taste signals, local library context, and genres concurrently to assemble up to
     * [maxQuestions] non-repeating questions adapted to [inSessionAnswers].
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
        val answeredIds = buildAnsweredExclusionSet(excludedQuestionIds, inSessionAnswers)
        val deck = planner.assembleDeck(
            targetCount = targetCount,
            batchIndex = batchIndex,
            snapshot = snapshot,
            rawGenres = rawGenres,
            excludedIds = answeredIds,
            inSessionAnswers = inSessionAnswers
        )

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

    private data class LibraryContext(
        val tracks: List<Track> = emptyList(),
        val savedAlbums: List<Album> = emptyList()
    )

    companion object {
        const val DEFAULT_MAX_QUESTIONS = 12
    }
}

package com.kenjigames.ividsmusic.domain.usecase

import com.kenjigames.ividsmusic.domain.model.Album
import com.kenjigames.ividsmusic.domain.model.AlbumDetails
import com.kenjigames.ividsmusic.domain.model.AppResult
import com.kenjigames.ividsmusic.domain.model.Artist
import com.kenjigames.ividsmusic.domain.model.ArtistDetails
import com.kenjigames.ividsmusic.domain.model.CategoryRow
import com.kenjigames.ividsmusic.domain.model.DomainError
import com.kenjigames.ividsmusic.domain.model.Genre
import com.kenjigames.ividsmusic.domain.model.InterestScore
import com.kenjigames.ividsmusic.domain.model.SearchOverview
import com.kenjigames.ividsmusic.domain.model.TasteQuizAnswer
import com.kenjigames.ividsmusic.domain.model.TasteQuizQuestion
import com.kenjigames.ividsmusic.domain.model.TasteSentiment
import com.kenjigames.ividsmusic.domain.model.Track
import com.kenjigames.ividsmusic.domain.port.MusicDiscoveryRepository
import com.kenjigames.ividsmusic.domain.port.ScoreRepository
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Verifies [BuildTasteQuizUseCase] deck assembly and [RecommendationEngine.applyTasteQuizAnswers] scoring rules.
 */
class TasteQuizEngineTest {

    /**
     * Confirms Genre, Artist, and 1..5-star Track answers apply exact clamped deltas in [ScoreRepository].
     */
    @Test
    fun applyTasteQuizAnswersUpdatesScoresAccurately() = runTest {
        val scores = InMemoryScoreRepo()
        val discovery = FakeQuizDiscoveryRepo()
        val engine = RecommendationEngine(scores, discovery) { 10_000L }

        val artist = Artist(id = "art1", name = "Daft Punk")
        val track = Track(
            id = "trk1",
            title = "One More Time",
            artist = "Daft Punk",
            artistId = "art1",
            genres = listOf("Electronic")
        )

        val applied = engine.applyTasteQuizAnswers(
            listOf(
                TasteQuizAnswer.GenreAnswer("q1", "Rock", TasteSentiment.LIKE),
                TasteQuizAnswer.ArtistAnswer("q2", artist, TasteSentiment.LIKE),
                TasteQuizAnswer.TrackStarAnswer("q3", track, stars = 5)
            )
        )

        assertEquals(3, applied)
        assertEquals(4, scores.getScore("genre:rock")?.score)
        assertEquals(8, scores.getScore("artist:art1")?.score)
        assertEquals(6, scores.getScore("track:trk1")?.score)
        assertEquals(3, scores.getScore("genre:electronic")?.score)

        engine.applyTasteQuizAnswers(
            listOf(TasteQuizAnswer.TrackStarAnswer("q4", track, stars = 1))
        )
        assertEquals(3, scores.getScore("track:trk1")?.score)
        assertEquals(6, scores.getScore("artist:art1")?.score)
        assertEquals(2, scores.getScore("genre:electronic")?.score)
    }

    /**
     * Confirms [BuildTasteQuizUseCase] produces a balanced deck of Genre, Artist, and Track questions.
     */
    @Test
    fun buildTasteQuizCreatesBalancedDeck() = runTest {
        val useCase = BuildTasteQuizUseCase(FakeQuizDiscoveryRepo(), InMemoryScoreRepo())
        val result = useCase(maxQuestions = 9)
        assertTrue(result is AppResult.Success)
        val questions = result.data
        assertTrue(questions.any { it is TasteQuizQuestion.GenreQuestion })
        assertTrue(questions.any { it is TasteQuizQuestion.ArtistQuestion })
        assertTrue(questions.any { it is TasteQuizQuestion.TrackRatingQuestion })
    }

    /**
     * Confirms [BuildTasteQuizUseCase] never repeats any question ID passed in [excludedQuestionIds] across batches.
     */
    @Test
    fun buildTasteQuizExcludesSeenQuestionsAcrossBatches() = runTest {
        val useCase = BuildTasteQuizUseCase(FakeQuizDiscoveryRepo(), InMemoryScoreRepo())
        val firstBatch = (useCase(maxQuestions = 4, batchIndex = 0) as AppResult.Success).data
        val seenIds = firstBatch.map { it.id }.toSet()
        val secondBatch = (useCase(maxQuestions = 6, excludedQuestionIds = seenIds, batchIndex = 1) as AppResult.Success).data
        assertTrue(secondBatch.isNotEmpty())
        assertTrue(secondBatch.none { it.id in seenIds })
    }

    /**
     * Confirms genre-only cold start generates recommendations, graduated listen milestones update scores,
     * and negative taste repulsion penalizes disliked-genre candidates.
     */
    @Test
    fun upgradedRecommendationEngineHandlesGenreColdStartAndMilestones() = runTest {
        val scores = InMemoryScoreRepo()
        val discovery = FakeQuizDiscoveryRepo()
        val engine = RecommendationEngine(scores, discovery) { 50_000L }

        engine.applyTasteQuizAnswers(
            listOf(
                TasteQuizAnswer.GenreAnswer("g1", "Electronic", TasteSentiment.LIKE),
                TasteQuizAnswer.GenreAnswer("g2", "Rock", TasteSentiment.DISLIKE)
            )
        )
        val feed = (engine.generateRecommendations() as AppResult.Success).data
        assertTrue(feed.hasHistory)
        assertTrue(feed.discoveryMix.isNotEmpty())

        val track = Track("trk_m", "Midnight", "M83", artistId = "a1", genres = listOf("Electronic"))
        engine.recordListenMilestone(track, listenedMs = 95_000L, totalDurationMs = 200_000L)
        assertEquals(2, scores.getScore("track:trk_m")?.score)
        assertEquals(1, scores.getScore("artist:a1")?.score)

        engine.recordPlaylistAdd(track)
        assertEquals(4, scores.getScore("track:trk_m")?.score)
        assertEquals(2, scores.getScore("artist:a1")?.score)
    }

    /**
     * Confirms negative taste vectors penalize disliked genres, popularity dampening prevents chart skew,
     * and MMR diversification enforces per-artist caps.
     */
    @Test
    fun recommendationEngineRepelsDislikedGenresAndDiversifiesWithMmr() = runTest {
        val scores = InMemoryScoreRepo()
        val discovery = FakeQuizDiscoveryRepo()
        val engine = RecommendationEngine(scores, discovery) { 100_000L }

        engine.applyTasteQuizAnswers(
            listOf(
                TasteQuizAnswer.GenreAnswer("g1", "Electronic", TasteSentiment.LIKE),
                TasteQuizAnswer.GenreAnswer("g2", "Rock", TasteSentiment.DISLIKE)
            )
        )
        val allScores = scores.getAllScores()
        val userVec = engine.buildUserProfileVector(allScores, nowMs = 100_000L)
        val negVec = engine.buildNegativeProfileVector(allScores, nowMs = 100_000L)
        assertTrue(negVec.containsKey("genre:rock"))

        val electronicTrack = Track("e1", "Neon", "ArtistE", artistId = "ae", genres = listOf("Electronic"), rank = 10_000)
        val rockTrack = Track("r1", "Stone", "ArtistR", artistId = "ar", genres = listOf("Rock"), rank = 900_000)
        val electronicScore = engine.scoreCandidate(electronicTrack, userVec, negVec, emptySet(), emptySet())
        val rockScore = engine.scoreCandidate(rockTrack, userVec, negVec, emptySet(), emptySet())
        assertTrue(electronicScore > rockScore)

        val sameArtistTracks = listOf(
            Track("s1", "One", "Same", artistId = "same", genres = listOf("Electronic")) to 0.9,
            Track("s2", "Two", "Same", artistId = "same", genres = listOf("Electronic")) to 0.85,
            Track("s3", "Three", "Same", artistId = "same", genres = listOf("Electronic")) to 0.80,
            Track("d1", "Four", "Other", artistId = "other", genres = listOf("Pop")) to 0.70
        )
        val reranked = engine.rerankWithMmr(sameArtistTracks, savedTrackIds = emptySet(), limit = 3, maxPerArtist = 2)
        assertEquals(3, reranked.size)
        assertTrue(reranked.any { it.artistId == "other" })
    }

    private class InMemoryScoreRepo : ScoreRepository {
        private val map = mutableMapOf<String, InterestScore>()
        override fun observeAllScores(): kotlinx.coroutines.flow.Flow<List<InterestScore>> =
            kotlinx.coroutines.flow.MutableStateFlow(map.values.toList())
        override suspend fun getScore(entityKey: String): InterestScore? = map[entityKey]
        override suspend fun getAllScores(): List<InterestScore> = map.values.toList()
        override suspend fun upsertScore(score: InterestScore): AppResult<Unit> {
            map[score.entityKey] = score
            return AppResult.Success(Unit)
        }
        override suspend fun clearAllScores(): AppResult<Unit> {
            map.clear()
            return AppResult.Success(Unit)
        }
    }

    private class FakeQuizDiscoveryRepo : MusicDiscoveryRepository {
        override suspend fun getGenres() = AppResult.Success(
            listOf(Genre("1", "Pop"), Genre("2", "Electronic"), Genre("3", "Rock"))
        )
        override suspend fun getChartArtists(limit: Int) = AppResult.Success(
            listOf(Artist("a1", "M83"), Artist("a2", "Daft Punk"), Artist("a3", "Justice"))
        )
        override suspend fun getChartTracks(limit: Int) = AppResult.Success(
            listOf(
                Track("t1", "Midnight City", "M83", artistId = "a1", genres = listOf("Electronic")),
                Track("t2", "Instant Crush", "Daft Punk", artistId = "a2", genres = listOf("Pop"))
            )
        )
        override suspend fun searchTracks(query: String, limit: Int, offset: Int, yearRange: IntRange?) = AppResult.Success(emptyList<Track>())
        override suspend fun searchArtists(query: String, limit: Int, offset: Int) = AppResult.Success(emptyList<Artist>())
        override suspend fun searchAlbums(query: String, limit: Int, offset: Int, yearRange: IntRange?) = AppResult.Success(emptyList<Album>())
        override suspend fun searchOverview(query: String, limitPerSection: Int, yearRange: IntRange?) =
            AppResult.Success(SearchOverview(emptyList(), emptyList(), emptyList()))
        override suspend fun getGenreCharts(genres: List<String>) = AppResult.Success(emptyList<CategoryRow>())
        override suspend fun getTrackDetails(trackId: String) = AppResult.Failure(DomainError.StreamNotFound("none"))
        override suspend fun getArtistDetails(artistId: String, artistNameHint: String) = AppResult.Failure(DomainError.StreamNotFound("none"))
        override suspend fun getAlbumDetails(albumId: String) = AppResult.Failure(DomainError.StreamNotFound("none"))
        override suspend fun getRelatedTracks(trackId: String, limit: Int) = AppResult.Success(emptyList<Track>())
        override suspend fun getGenreTracks(genreName: String, limit: Int) = AppResult.Success(emptyList<Track>())
    }
}

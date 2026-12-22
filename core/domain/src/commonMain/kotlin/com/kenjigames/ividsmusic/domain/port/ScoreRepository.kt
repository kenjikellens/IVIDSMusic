package com.kenjigames.ividsmusic.domain.port

import com.kenjigames.ividsmusic.domain.model.AppResult
import com.kenjigames.ividsmusic.domain.model.InterestScore
import com.kenjigames.ividsmusic.domain.model.ScoreEntityType
import kotlinx.coroutines.flow.Flow

/**
 * Persistence port storing local privacy-first interest scores (`0..100`) for tracks, artists, and genres.
 * Consumed exclusively by [com.kenjigames.ividsmusic.domain.usecase.RecommendationEngine] and Profile stats.
 */
interface ScoreRepository {
    /** Emits reactive changes across all stored [InterestScore] entries. */
    fun observeAllScores(): Flow<List<InterestScore>>

    /** Returns a point-in-time snapshot of all stored [InterestScore] entries. */
    suspend fun getAllScores(): List<InterestScore>

    /** Retrieves a single score record matching [entityKey], or `null` if none exists yet. */
    suspend fun getScore(entityKey: String): InterestScore?

    /** Inserts or updates [score] after clamping its value to `0..100`. */
    suspend fun upsertScore(score: InterestScore): AppResult<Unit>

    /** Clears all stored recommendation interest scores locally. */
    suspend fun clearAllScores(): AppResult<Unit>

    /** Returns persisted Taste Quiz question IDs previously seen or skipped across restarts. */
    suspend fun getSeenQuizQuestionIds(): Set<String> = emptySet()

    /** Records [questionIds] as seen at [timestampMs] so Taste Quiz decks stay non-repeating across restarts. */
    suspend fun markQuizQuestionsSeen(questionIds: Collection<String>, timestampMs: Long): AppResult<Unit> =
        AppResult.Success(Unit)

    /** Clears persisted Taste Quiz seen-question history. */
    suspend fun clearSeenQuizQuestions(): AppResult<Unit> = AppResult.Success(Unit)

    /** Returns persisted `"track:<id>"` / `"artist:<id>"` keys explicitly marked Not Interested. */
    suspend fun getDismissedKeys(): Set<String> = emptySet()

    /** Persists an explicit Not Interested dismissal for [entityKey] at [timestampMs]. */
    suspend fun dismissEntity(
        entityKey: String,
        entityType: ScoreEntityType,
        entityId: String,
        timestampMs: Long
    ): AppResult<Unit> = AppResult.Success(Unit)
}

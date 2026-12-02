package com.kenjigames.ividsmusic.ui.screens.recommended

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import com.kenjigames.ividsmusic.domain.model.AppResult
import com.kenjigames.ividsmusic.domain.model.TasteQuizAnswer
import com.kenjigames.ividsmusic.domain.model.TasteQuizQuestion
import com.kenjigames.ividsmusic.domain.usecase.BuildTasteQuizUseCase
import com.kenjigames.ividsmusic.domain.usecase.RecommendationEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Immutable UI state for the OOP [TasteQuizPage] rendered inside Desktop's floating sidebar or full screen.
 */
@Immutable
data class TasteQuizUiState(
    val isLoading: Boolean = false,
    val isLoadingMore: Boolean = false,
    val isSaving: Boolean = false,
    val questions: List<TasteQuizQuestion> = emptyList(),
    val currentIndex: Int = 0,
    val answers: Map<String, TasteQuizAnswer> = emptyMap(),
    val errorMessage: String? = null
) {
    /** Returns the active [TasteQuizQuestion] at [currentIndex], or `null` when empty or out of bounds. */
    val currentQuestion: TasteQuizQuestion?
        get() = questions.getOrNull(currentIndex)

    /** Number of unique questions answered in the current calibration session. */
    val answeredCount: Int
        get() = answers.size

    /** Enables Save once at least one rating is recorded and no save is in flight. */
    val canSave: Boolean
        get() = answers.isNotEmpty() && !isSaving
}

/**
 * Coordinates the endless interactive taste calibration page lifecycle: fetching non-repeating question batches
 * via [BuildTasteQuizUseCase], collecting Like/Dislike and 1..5 star ratings, and applying them via
 * [RecommendationEngine.applyTasteQuizAnswers].
 */
@Stable
class TasteQuizViewModel(
    private val buildQuiz: BuildTasteQuizUseCase,
    private val recommendationEngine: RecommendationEngine
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val _uiState = MutableStateFlow(TasteQuizUiState())
    private val askedQuestionIds = mutableSetOf<String>()
    private var nextBatchIndex = 0

    /** Observable quiz state consumed by [TasteQuizPage]. */
    val uiState: StateFlow<TasteQuizUiState> = _uiState.asStateFlow()

    /**
     * Loads the initial endless calibration batch when empty or after an error without resetting an active session.
     */
    fun ensureLoaded() {
        val current = _uiState.value
        if (current.isLoading || current.questions.isNotEmpty()) return
        startFreshSession()
    }

    /**
     * Clears previous session answers and fetches a fresh batch of never-before-asked questions via [BuildTasteQuizUseCase].
     */
    fun startFreshSession() {
        scope.launch {
            _uiState.value = TasteQuizUiState(isLoading = true)
            when (val res = buildQuiz(excludedQuestionIds = askedQuestionIds.toSet(), batchIndex = nextBatchIndex++)) {
                is AppResult.Success -> {
                    val fresh = res.data.filter { askedQuestionIds.add(it.id) }
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            questions = fresh,
                            currentIndex = 0,
                            errorMessage = null
                        )
                    }
                }
                is AppResult.Failure -> _uiState.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = res.error.message
                    )
                }
            }
        }
    }

    /**
     * Records [answer] for its question, advances to the next question, and prefetches more endless questions if needed.
     */
    fun submitAnswer(answer: TasteQuizAnswer) {
        advanceToNext(updatedAnswers = _uiState.value.answers + (answer.questionId to answer))
    }

    /**
     * Skips the active question without recording a score mutation and prefetches more endless questions if needed.
     */
    fun skipCurrent() {
        advanceToNext(updatedAnswers = _uiState.value.answers)
    }

    /**
     * Steps backward by one question so the listener can revise an earlier answer.
     */
    fun previousQuestion() {
        _uiState.update { state ->
            state.copy(currentIndex = (state.currentIndex - 1).coerceAtLeast(0))
        }
    }

    /**
     * Persists all collected answers into [RecommendationEngine], resets the active session while retaining
     * [askedQuestionIds] so questions never repeat, and invokes [onSaved].
     */
    fun saveAndFinish(onSaved: (appliedCount: Int) -> Unit) {
        val snapshot = _uiState.value
        if (!snapshot.canSave) return
        scope.launch {
            _uiState.update { it.copy(isSaving = true) }
            val applied = recommendationEngine.applyTasteQuizAnswers(snapshot.answers.values.toList())
            _uiState.value = TasteQuizUiState()
            onSaved(applied)
        }
    }

    /** Advances [currentIndex] cleanly and triggers background prefetching when approaching the buffer tail. */
    private fun advanceToNext(updatedAnswers: Map<String, TasteQuizAnswer>) {
        var shouldLoadMore = false
        _uiState.update { state ->
            val nextIdx = state.currentIndex + 1
            if (nextIdx >= state.questions.size - PREFETCH_THRESHOLD && !state.isLoadingMore) {
                shouldLoadMore = true
            }
            val boundedIdx = nextIdx.coerceAtMost((state.questions.size - 1).coerceAtLeast(0))
            state.copy(answers = updatedAnswers, currentIndex = boundedIdx)
        }
        if (shouldLoadMore) loadMoreQuestions()
    }

    /** Appends a deduplicated batch of new questions to the endless deck without resetting current progress. */
    private fun loadMoreQuestions() {
        if (_uiState.value.isLoadingMore) return
        scope.launch {
            _uiState.update { it.copy(isLoadingMore = true) }
            val res = buildQuiz(excludedQuestionIds = askedQuestionIds.toSet(), batchIndex = nextBatchIndex++)
            when (res) {
                is AppResult.Success -> {
                    val fresh = res.data.filter { askedQuestionIds.add(it.id) }
                    _uiState.update { state ->
                        val wasAtTail = state.currentIndex >= state.questions.lastIndex && fresh.isNotEmpty()
                        val merged = state.questions + fresh
                        state.copy(
                            isLoadingMore = false,
                            questions = merged,
                            currentIndex = if (wasAtTail) state.currentIndex + 1 else state.currentIndex
                        )
                    }
                }
                is AppResult.Failure -> _uiState.update { it.copy(isLoadingMore = false) }
            }
        }
    }

    /**
     * Cancels active coroutines when disposed.
     */
    fun dispose() {
        scope.cancel()
    }

    private companion object {
        const val PREFETCH_THRESHOLD = 4
    }
}

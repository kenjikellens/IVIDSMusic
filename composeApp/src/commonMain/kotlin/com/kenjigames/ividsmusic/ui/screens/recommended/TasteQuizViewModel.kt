package com.kenjigames.ividsmusic.ui.screens.recommended

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import com.kenjigames.ividsmusic.domain.model.AppResult
import com.kenjigames.ividsmusic.domain.model.Artist
import com.kenjigames.ividsmusic.domain.model.TasteQuizAnswer
import com.kenjigames.ividsmusic.domain.model.TasteQuizQuestion
import com.kenjigames.ividsmusic.domain.model.TasteSentiment
import com.kenjigames.ividsmusic.domain.port.MusicDiscoveryRepository
import com.kenjigames.ividsmusic.domain.port.ScoreRepository
import com.kenjigames.ividsmusic.domain.usecase.BuildTasteQuizUseCase
import com.kenjigames.ividsmusic.domain.usecase.CatalogNoiseFilter
import com.kenjigames.ividsmusic.domain.usecase.RecommendationEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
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
    val artistSearchQuery: String = "",
    val artistSearchResults: List<Artist> = emptyList(),
    val isSearchingArtists: Boolean = false,
    val addedSeedArtists: List<Artist> = emptyList(),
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
 * Coordinates the endless interactive taste calibration page lifecycle: fetching adaptive question
 * batches via [BuildTasteQuizUseCase], supporting live artist seed search, adapting upcoming cards
 * in-session after genre/artist ratings, and persisting answers via [RecommendationEngine].
 */
@Stable
class TasteQuizViewModel(
    private val buildQuiz: BuildTasteQuizUseCase,
    private val recommendationEngine: RecommendationEngine,
    private val discoveryRepository: MusicDiscoveryRepository? = null,
    private val noiseFilter: CatalogNoiseFilter = CatalogNoiseFilter(),
    private val scoreRepository: ScoreRepository? = null,
    private val clockMs: () -> Long = { System.currentTimeMillis() }
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val _uiState = MutableStateFlow(TasteQuizUiState())
    private val askedQuestionIds = mutableSetOf<String>()
    private var seenIdsHydrated = false
    private var nextBatchIndex = 0
    private var artistSearchJob: Job? = null
    private var tailRebuildJob: Job? = null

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
        tailRebuildJob?.cancel()
        artistSearchJob?.cancel()
        scope.launch {
            _uiState.value = TasteQuizUiState(isLoading = true)
            hydrateSeenIdsIfNeeded()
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
     * Updates the live artist search query and debounces a remote [MusicDiscoveryRepository.searchArtists] lookup.
     */
    fun updateArtistSearchQuery(query: String) {
        artistSearchJob?.cancel()
        _uiState.update { it.copy(artistSearchQuery = query) }
        val trimmed = query.trim()
        if (trimmed.length < MIN_ARTIST_SEARCH_CHARS || discoveryRepository == null) {
            _uiState.update { it.copy(artistSearchResults = emptyList(), isSearchingArtists = false) }
            return
        }
        artistSearchJob = scope.launch {
            _uiState.update { it.copy(isSearchingArtists = true) }
            delay(SEARCH_DEBOUNCE_MS)
            val addedIds = _uiState.value.addedSeedArtists.map { it.id }.toSet()
            val results = when (val res = discoveryRepository.searchArtists(trimmed, limit = ARTIST_SEARCH_LIMIT)) {
                is AppResult.Success -> res.data
                    .filter { artist ->
                        artist.id.isNotBlank() &&
                            artist.name.isNotBlank() &&
                            artist.id !in addedIds &&
                            !noiseFilter.isNoisyArtist(artist, userAllowsSeasonal = false)
                    }
                    .take(MAX_VISIBLE_SEARCH_RESULTS)
                is AppResult.Failure -> emptyList()
            }
            _uiState.update { state ->
                if (state.artistSearchQuery.trim() == trimmed) {
                    state.copy(artistSearchResults = results, isSearchingArtists = false)
                } else {
                    state
                }
            }
        }
    }

    /**
     * Clears the inline artist seed search query and dropdown results.
     */
    fun clearArtistSearch() {
        artistSearchJob?.cancel()
        _uiState.update {
            it.copy(artistSearchQuery = "", artistSearchResults = emptyList(), isSearchingArtists = false)
        }
    }

    /**
     * Pins [artist] as an in-session liked seed, clears the search dropdown, and immediately adapts
     * upcoming quiz questions around [artist] and its 1-hop peers.
     */
    fun addSeedArtist(artist: Artist) {
        if (artist.id.isBlank()) return
        artistSearchJob?.cancel()
        val seedAnswer = TasteQuizAnswer.ArtistAnswer(
            questionId = "seed_artist_${artist.id}",
            artist = artist,
            sentiment = TasteSentiment.LIKE
        )
        _uiState.update { state ->
            val updatedSeeds = if (state.addedSeedArtists.any { it.id == artist.id }) {
                state.addedSeedArtists
            } else {
                state.addedSeedArtists + artist
            }
            state.copy(
                answers = state.answers + (seedAnswer.questionId to seedAnswer),
                addedSeedArtists = updatedSeeds,
                artistSearchQuery = "",
                artistSearchResults = emptyList(),
                isSearchingArtists = false
            )
        }
        rebuildAdaptiveTail()
    }

    /**
     * Removes a previously searched seed artist by [artistId] and re-adapts the upcoming deck.
     */
    fun removeSeedArtist(artistId: String) {
        if (artistId.isBlank()) return
        _uiState.update { state ->
            state.copy(
                answers = state.answers - "seed_artist_$artistId",
                addedSeedArtists = state.addedSeedArtists.filterNot { it.id == artistId }
            )
        }
        rebuildAdaptiveTail()
    }

    /**
     * Records [answer] for its question, persists the question ID as seen, advances to the next question,
     * and adapts the remaining deck immediately when [answer] modifies genre or artist preferences.
     */
    fun submitAnswer(answer: TasteQuizAnswer) {
        persistSeenIds(listOf(answer.questionId))
        advanceToNext(updatedAnswers = _uiState.value.answers + (answer.questionId to answer))
        if (answer is TasteQuizAnswer.GenreAnswer || answer is TasteQuizAnswer.ArtistAnswer) {
            rebuildAdaptiveTail()
        }
    }

    /**
     * Skips the active question, persists its ID so it does not repeat after restart, and prefetches more questions.
     */
    fun skipCurrent() {
        _uiState.value.currentQuestion?.id?.let { id -> persistSeenIds(listOf(id)) }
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
        tailRebuildJob?.cancel()
        artistSearchJob?.cancel()
        scope.launch {
            _uiState.update { it.copy(isSaving = true) }
            val applied = recommendationEngine.applyTasteQuizAnswers(snapshot.answers.values.toList())
            scoreRepository?.markQuizQuestionsSeen(snapshot.answers.keys, clockMs())
            _uiState.value = TasteQuizUiState()
            onSaved(applied)
        }
    }

    /**
     * Resets session history and cached question exclusions after local scores are cleared in Settings.
     */
    fun resetAfterScoresCleared() {
        tailRebuildJob?.cancel()
        artistSearchJob?.cancel()
        askedQuestionIds.clear()
        seenIdsHydrated = false
        nextBatchIndex = 0
        _uiState.value = TasteQuizUiState()
    }

    /** Hydrates persisted seen/skipped question IDs from [scoreRepository] once per lifecycle. */
    private suspend fun hydrateSeenIdsIfNeeded() {
        val repo = scoreRepository
        if (seenIdsHydrated || repo == null) return
        seenIdsHydrated = true
        runCatching { askedQuestionIds.addAll(repo.getSeenQuizQuestionIds()) }
    }

    /** Persists [questionIds] in background so skipped/answered questions stay hidden after app restarts. */
    private fun persistSeenIds(questionIds: Collection<String>) {
        val repo = scoreRepository ?: return
        if (questionIds.isEmpty()) return
        askedQuestionIds.addAll(questionIds)
        scope.launch {
            repo.markQuizQuestionsSeen(questionIds, clockMs())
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

    /** Rebuilds the unanswered question tail beyond [TasteQuizUiState.currentIndex] using live session answers. */
    private fun rebuildAdaptiveTail() {
        val stateSnapshot = _uiState.value
        if (stateSnapshot.isLoading || stateSnapshot.isSaving) return
        tailRebuildJob?.cancel()
        tailRebuildJob = scope.launch {
            val currentState = _uiState.value
            val prefixCount = if (currentState.questions.isEmpty()) 0 else (currentState.currentIndex + 1).coerceAtMost(currentState.questions.size)
            val prefix = currentState.questions.take(prefixCount)
            val prefixIds = prefix.map { it.id }.toSet()
            val excluded = askedQuestionIds + prefixIds
            val res = buildQuiz(
                excludedQuestionIds = excluded,
                batchIndex = nextBatchIndex++,
                inSessionAnswers = currentState.answers.values.toList()
            )
            if (res is AppResult.Success) {
                val freshTail = res.data.filter { it.id !in prefixIds && askedQuestionIds.add(it.id) }
                if (freshTail.isNotEmpty()) {
                    _uiState.update { latest ->
                        val safePrefixCount = if (latest.questions.isEmpty()) 0 else (latest.currentIndex + 1).coerceAtMost(latest.questions.size)
                        val latestPrefix = latest.questions.take(safePrefixCount)
                        val latestPrefixIds = latestPrefix.map { it.id }.toSet()
                        val filteredTail = freshTail.filter { it.id !in latestPrefixIds }
                        latest.copy(questions = latestPrefix + filteredTail)
                    }
                }
            }
        }
    }

    /** Appends a deduplicated batch of new questions to the endless deck without resetting current progress. */
    private fun loadMoreQuestions() {
        if (_uiState.value.isLoadingMore) return
        scope.launch {
            _uiState.update { it.copy(isLoadingMore = true) }
            val currentAnswers = _uiState.value.answers.values.toList()
            val res = buildQuiz(
                excludedQuestionIds = askedQuestionIds.toSet(),
                batchIndex = nextBatchIndex++,
                inSessionAnswers = currentAnswers
            )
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
        const val MIN_ARTIST_SEARCH_CHARS = 2
        const val SEARCH_DEBOUNCE_MS = 280L
        const val ARTIST_SEARCH_LIMIT = 8
        const val MAX_VISIBLE_SEARCH_RESULTS = 5
    }
}

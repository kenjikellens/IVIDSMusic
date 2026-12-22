package com.kenjigames.ividsmusic.ui.screens.recommended

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import com.kenjigames.ividsmusic.domain.model.AppResult
import com.kenjigames.ividsmusic.domain.model.InterestScore
import com.kenjigames.ividsmusic.domain.model.RecommendationEraFilter
import com.kenjigames.ividsmusic.domain.model.RecommendationFeed
import com.kenjigames.ividsmusic.domain.model.ScoreEntityType
import com.kenjigames.ividsmusic.domain.port.LibraryRepository
import com.kenjigames.ividsmusic.domain.port.ScoreRepository
import com.kenjigames.ividsmusic.domain.usecase.RecommendationEngine
import com.kenjigames.ividsmusic.ui.BaseViewModel
import com.kenjigames.ividsmusic.ui.DomainInvalidation
import com.kenjigames.ividsmusic.ui.DomainInvalidationBus
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Immutable UI state for [RecommendedScreen] containing the personalized [RecommendationFeed],
 * top interest chips, and loading/error status.
 */
@Immutable
data class RecommendedUiState(
    val feed: RecommendationFeed = RecommendationFeed(
        discoveryMix = emptyList(),
        genreFusionTitle = null,
        genreFusionTracks = emptyList(),
        tasteMatchTitle = null,
        tasteMatchTracks = emptyList(),
        hasHistory = false
    ),
    val topInterests: List<InterestScore> = emptyList(),
    val selectedEraFilter: RecommendationEraFilter = RecommendationEraFilter.ALL,
    val likedIds: Set<String> = emptySet(),
    val downloadedIds: Set<String> = emptySet(),
    val isLoading: Boolean = true,
    val errorMessage: String? = null
)

/**
 * Triggers cosine-similarity personalized discovery via [RecommendationEngine] and surfaces
 * local interest weights from [ScoreRepository].
 */
@Stable
class RecommendedViewModel(
    private val recommendationEngine: RecommendationEngine,
    private val scoreRepository: ScoreRepository,
    private val libraryRepository: LibraryRepository,
    invalidations: DomainInvalidationBus = DomainInvalidationBus()
) : BaseViewModel<RecommendedUiState>(RecommendedUiState()) {

    init {
        invalidations.observe(scope) { if (it == DomainInvalidation.SCORES) refresh() }
        refresh()
    }

    /**
     * Switches the active [RecommendationEraFilter] and refreshes personalized recommendations.
     */
    fun selectEraFilter(filter: RecommendationEraFilter) {
        if (uiState.value.selectedEraFilter == filter) return
        updateState { it.copy(selectedEraFilter = filter) }
        refresh()
    }

    /**
     * Immediately removes a track marked Not Interested from all rendered For You sections.
     */
    fun hideTrack(trackId: String) {
        updateState { state ->
            state.copy(
                feed = state.feed.copy(
                    discoveryMix = state.feed.discoveryMix.filterNot { it.id == trackId },
                    genreFusionTracks = state.feed.genreFusionTracks.filterNot { it.id == trackId },
                    tasteMatchTracks = state.feed.tasteMatchTracks.filterNot { it.id == trackId }
                )
            )
        }
    }

    /**
     * Recomputes personalized recommendations from local SQLite interest scores, downloaded IDs,
     * and the selected [RecommendationEraFilter].
     */
    fun refresh() {
        scope.launch {
            val activeEra = uiState.value.selectedEraFilter
            updateState { it.copy(isLoading = true, errorMessage = null) }
            val scores = scoreRepository.getAllScores()
                .filter { it.score > 0 && (it.entityType == ScoreEntityType.GENRE || it.entityType == ScoreEntityType.ARTIST) }
                .sortedByDescending { it.score }
                .take(10)
            val downloadedIds = libraryRepository.observeDownloadedTracks().first().map { it.id }.toSet()
            val likedTracks = libraryRepository.observeLikedTracks().first()
            val likedIds = likedTracks.map { it.id }.toSet()
            val historyTracks = libraryRepository.observeHistory().first().map { it.track }
            val recentPlayedIds = historyTracks.map { it.id }.toSet()
            val seedMetadata = (likedTracks + historyTracks).distinctBy { it.id }

            when (
                val res = recommendationEngine.generateRecommendations(
                    savedTrackIds = downloadedIds,
                    recentPlayedTrackIds = recentPlayedIds,
                    seedMetadataTracks = seedMetadata,
                    eraFilter = activeEra
                )
            ) {
                is AppResult.Success -> updateState {
                    it.copy(
                        feed = res.data,
                        topInterests = scores,
                        likedIds = likedIds,
                        downloadedIds = downloadedIds,
                        isLoading = false,
                        errorMessage = null
                    )
                }
                is AppResult.Failure -> updateState {
                    it.copy(
                        topInterests = scores,
                        likedIds = likedIds,
                        downloadedIds = downloadedIds,
                        isLoading = false,
                        errorMessage = res.error.message
                    )
                }
            }
        }
    }
}

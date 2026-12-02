package com.kenjigames.ividsmusic.ui.screens.genre

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import com.kenjigames.ividsmusic.domain.model.AppResult
import com.kenjigames.ividsmusic.domain.model.Track
import com.kenjigames.ividsmusic.domain.port.MusicDiscoveryRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Immutable UI state for [GenreDetailScreen] holding the genre title, fetched tracks,
 * and progressive loading or error indicators.
 */
@Immutable
data class GenreUiState(
    val genreName: String,
    val tracks: List<Track> = emptyList(),
    val isLoading: Boolean = true,
    val errorMessage: String? = null
)

/**
 * Loads top tracks for a single genre via [MusicDiscoveryRepository] and manages lifecycle
 * cancellation for [GenreDetailScreen].
 */
@Stable
class GenreViewModel(
    private val genreName: String,
    private val discoveryRepository: MusicDiscoveryRepository
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val _uiState = MutableStateFlow(GenreUiState(genreName = genreName))
    private var loadJob: Job? = null

    /** Observable genre tracklist state consumed by [GenreDetailScreen]. */
    val uiState: StateFlow<GenreUiState> = _uiState.asStateFlow()

    init {
        load()
    }

    /**
     * Fetches up to 40 tracks for [genreName] from [MusicDiscoveryRepository] and updates [uiState].
     */
    fun load() {
        loadJob?.cancel()
        loadJob = scope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            when (val res = discoveryRepository.getGenreTracks(genreName, limit = 40)) {
                is AppResult.Success -> _uiState.update {
                    it.copy(
                        tracks = res.data,
                        isLoading = false,
                        errorMessage = null
                    )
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
     * Cancels active coroutines when leaving the genre detail route.
     */
    fun dispose() {
        loadJob?.cancel()
        scope.cancel()
    }
}

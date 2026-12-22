package com.kenjigames.ividsmusic.ui.screens.genre

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import com.kenjigames.ividsmusic.domain.model.AppResult
import com.kenjigames.ividsmusic.domain.model.Track
import com.kenjigames.ividsmusic.domain.port.MusicDiscoveryRepository
import com.kenjigames.ividsmusic.ui.BaseViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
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
) : BaseViewModel<GenreUiState>(GenreUiState(genreName = genreName)) {
    private var loadJob: Job? = null

    init {
        load()
    }

    /**
     * Fetches up to 40 tracks for [genreName] from [MusicDiscoveryRepository] and updates [uiState].
     */
    fun load() {
        loadJob?.cancel()
        loadJob = scope.launch {
            updateState { it.copy(isLoading = true, errorMessage = null) }
            when (val res = discoveryRepository.getGenreTracks(genreName, limit = 40)) {
                is AppResult.Success -> updateState {
                    it.copy(
                        tracks = res.data,
                        isLoading = false,
                        errorMessage = null
                    )
                }
                is AppResult.Failure -> updateState {
                    it.copy(
                        isLoading = false,
                        errorMessage = res.error.message
                    )
                }
            }
        }
    }
}

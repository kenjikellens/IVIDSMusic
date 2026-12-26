package com.kenjigames.ividsmusic.ui.screens.lyrics

import com.kenjigames.ividsmusic.domain.model.AppResult
import com.kenjigames.ividsmusic.domain.model.Track
import com.kenjigames.ividsmusic.domain.model.TrackLyrics
import com.kenjigames.ividsmusic.domain.model.getOrNull
import com.kenjigames.ividsmusic.domain.port.LibraryRepository
import com.kenjigames.ividsmusic.domain.port.MusicDiscoveryRepository
import com.kenjigames.ividsmusic.domain.port.RichMetadataRepository
import com.kenjigames.ividsmusic.ui.BaseViewModel
import com.kenjigames.ividsmusic.ui.player.PlayerViewModel
import com.kenjigames.ividsmusic.ui.state.AsyncFieldState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

data class LyricsUiState(
    val track: Track? = null,
    val lyrics: AsyncFieldState<TrackLyrics> = AsyncFieldState.Loading,
    val failed: Boolean = false
)

class LyricsViewModel(
    trackId: String,
    discoveryRepository: MusicDiscoveryRepository,
    libraryRepository: LibraryRepository,
    private val richMetadataRepository: RichMetadataRepository,
    playerViewModel: PlayerViewModel
) : BaseViewModel<LyricsUiState>(LyricsUiState()) {
    init {
        val player = playerViewModel.uiState.value
        val seed = player.currentTrack?.takeIf { it.id == trackId }
            ?: player.queue.firstOrNull { it.id == trackId }
            ?: discoveryRepository.findCachedTrack(trackId)
        scope.launch {
            val track = seed ?: libraryRepository.getTrack(trackId)
                ?: discoveryRepository.getTrackDetails(trackId).getOrNull()
            updateState { it.copy(track = track) }
            if (track == null) updateState { it.copy(lyrics = AsyncFieldState.Empty) }
            else loadLyrics(track)
        }
    }

    fun retry() {
        val track = uiState.value.track ?: return
        scope.launch { loadLyrics(track) }
    }

    private suspend fun loadLyrics(track: Track) {
        updateState { LyricsUiState(track) }
        val result = fetchLyrics(track, richMetadataRepository)
        updateState { result }
    }
}

internal suspend fun fetchLyrics(track: Track, repository: RichMetadataRepository): LyricsUiState {
    val result = try {
        repository.getLyrics(track)
    } catch (cancel: CancellationException) {
        throw cancel
    } catch (_: Exception) {
        return LyricsUiState(track, failed = true)
    }
    return when (result) {
        is AppResult.Failure -> LyricsUiState(track, failed = true)
        is AppResult.Success -> LyricsUiState(
            track, result.data?.let { AsyncFieldState.Ready(it) } ?: AsyncFieldState.Empty
        )
    }
}

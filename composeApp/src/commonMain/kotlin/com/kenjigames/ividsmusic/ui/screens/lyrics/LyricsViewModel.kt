package com.kenjigames.ividsmusic.ui.screens.lyrics

import com.kenjigames.ividsmusic.domain.model.Track
import com.kenjigames.ividsmusic.domain.model.TrackLyrics
import com.kenjigames.ividsmusic.domain.model.getOrNull
import com.kenjigames.ividsmusic.domain.port.LibraryRepository
import com.kenjigames.ividsmusic.domain.port.MusicDiscoveryRepository
import com.kenjigames.ividsmusic.domain.port.RichMetadataRepository
import com.kenjigames.ividsmusic.ui.BaseViewModel
import com.kenjigames.ividsmusic.ui.player.PlayerViewModel
import com.kenjigames.ividsmusic.ui.state.AsyncFieldLoader
import com.kenjigames.ividsmusic.ui.state.AsyncFieldState
import kotlinx.coroutines.launch

data class LyricsUiState(
    val track: Track? = null,
    val lyrics: AsyncFieldState<TrackLyrics> = AsyncFieldState.Loading
)

class LyricsViewModel(
    trackId: String,
    discoveryRepository: MusicDiscoveryRepository,
    libraryRepository: LibraryRepository,
    richMetadataRepository: RichMetadataRepository,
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
            val lyrics = if (track == null) AsyncFieldState.Empty else {
                AsyncFieldLoader.loadValue { richMetadataRepository.getLyrics(track).getOrNull() }
            }
            updateState { it.copy(lyrics = lyrics) }
        }
    }
}

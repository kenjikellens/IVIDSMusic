package com.kenjigames.ividsmusic.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import com.kenjigames.ividsmusic.domain.model.Track
import com.kenjigames.ividsmusic.ui.player.PlayerViewModel

/**
 * Reusable OOP factory constructing [TrackItemActions] for track cards, list rows, and queue
 * rows without duplicating callback lambdas across screens.
 */
@Stable
class TrackActionsFactory(
    private val playerViewModel: PlayerViewModel,
    private val playlistModal: TrackPlaylistModalState? = null,
    private val onOpenSongDetail: (String) -> Unit = {},
    private val onOpenArtist: (String, String) -> Unit = { _, _ -> },
    private val onNotInterestedTrack: ((Track) -> Unit)? = null
) {
    /**
     * Builds [TrackItemActions] for [track] playing within [contextQueue].
     */
    fun forTrack(track: Track, contextQueue: List<Track> = listOf(track)): TrackItemActions =
        TrackItemActions(
            onPlay = { playerViewModel.playTrack(track, contextQueue) },
            onOpenDetails = { onOpenSongDetail(track.id) },
            onPlayNext = { playerViewModel.enqueueNext(track) },
            onAddToQueue = { playerViewModel.enqueueLast(track) },
            onAddToPlaylist = playlistModal?.let { modal -> { modal.openPicker(track) } },
            onDownload = { playerViewModel.downloadTrack(track) },
            onToggleLike = { playerViewModel.toggleTrackLike(track) },
            onNotInterested = {
                playerViewModel.markNotInterested(track)
                onNotInterestedTrack?.invoke(track)
            },
            onOpenArtist = { onOpenArtist(track.artistId, track.artist) }
        )

    /**
     * Builds [TrackItemActions] for a queue entry at [index] supporting jump, reorder, and remove.
     */
    fun forQueueIndex(index: Int, track: Track): TrackItemActions =
        TrackItemActions(
            onPlay = { playerViewModel.jumpToQueueIndex(index) },
            onOpenDetails = { onOpenSongDetail(track.id) },
            onOpenArtist = { onOpenArtist(track.artistId, track.artist) },
            onMoveUp = { playerViewModel.moveQueueTrack(index, index - 1) },
            onMoveDown = { playerViewModel.moveQueueTrack(index, index + 1) },
            onRemove = { playerViewModel.removeFromQueue(index) }
        )
}

/**
 * Remembers a [TrackActionsFactory] bound to [playerViewModel] and optional navigation/playlist hosts.
 */
@Composable
fun rememberTrackActionsFactory(
    playerViewModel: PlayerViewModel,
    playlistModal: TrackPlaylistModalState? = null,
    onOpenSongDetail: (String) -> Unit = {},
    onOpenArtist: (String, String) -> Unit = { _, _ -> },
    onNotInterestedTrack: ((Track) -> Unit)? = null
): TrackActionsFactory = remember(playerViewModel, playlistModal, onOpenSongDetail, onOpenArtist, onNotInterestedTrack) {
    TrackActionsFactory(
        playerViewModel = playerViewModel,
        playlistModal = playlistModal,
        onOpenSongDetail = onOpenSongDetail,
        onOpenArtist = onOpenArtist,
        onNotInterestedTrack = onNotInterestedTrack
    )
}

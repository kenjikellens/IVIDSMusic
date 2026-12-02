package com.kenjigames.ividsmusic.ui.screens.genre

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.kenjigames.ividsmusic.domain.model.Playlist
import com.kenjigames.ividsmusic.domain.model.Track
import com.kenjigames.ividsmusic.domain.port.LibraryRepository
import com.kenjigames.ividsmusic.ui.components.FramedScreenContainer
import com.kenjigames.ividsmusic.ui.components.IvidsActionBar
import com.kenjigames.ividsmusic.ui.components.IvidsActionItem
import com.kenjigames.ividsmusic.ui.components.IvidsActionRole
import com.kenjigames.ividsmusic.ui.components.IvidsLoaderStyle
import com.kenjigames.ividsmusic.ui.components.IvidsLoadingIndicator
import com.kenjigames.ividsmusic.ui.components.IvidsPrimaryButton
import com.kenjigames.ividsmusic.ui.components.ToastController
import com.kenjigames.ividsmusic.ui.components.TrackDisplayStyle
import com.kenjigames.ividsmusic.ui.components.TrackItem
import com.kenjigames.ividsmusic.ui.components.TrackItemState
import com.kenjigames.ividsmusic.ui.components.rememberTrackActionsFactory
import com.kenjigames.ividsmusic.ui.components.rememberTrackPlaylistModalState
import com.kenjigames.ividsmusic.ui.i18n.LocalStrings
import com.kenjigames.ividsmusic.ui.player.PlayerUiState
import com.kenjigames.ividsmusic.ui.player.PlayerViewModel
import com.kenjigames.ividsmusic.ui.theme.IvidsColorTokens
import com.kenjigames.ividsmusic.ui.theme.LocalLayoutMetrics

/**
 * Dedicated full-page genre screen listing top tracks for a selected genre with batch Play All
 * and Shuffle actions, progressive loading, and standard [TrackItem] row controls.
 */
@Composable
fun GenreDetailScreen(
    viewModel: GenreViewModel,
    playerState: PlayerUiState,
    playerViewModel: PlayerViewModel,
    playlists: List<Playlist>,
    likedIds: Set<String>,
    downloadedIds: Set<String>,
    libraryRepository: LibraryRepository,
    toastController: ToastController,
    onOpenArtist: (String, String) -> Unit,
    onOpenSongDetail: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val state by viewModel.uiState.collectAsState()
    val strings = LocalStrings.current
    val metrics = LocalLayoutMetrics.current
    val sidePad = metrics.screenHorizontalPadding

    val playlistModal = rememberTrackPlaylistModalState(playlists, libraryRepository, toastController)
    val trackActions = rememberTrackActionsFactory(
        playerViewModel = playerViewModel,
        playlistModal = playlistModal,
        onOpenSongDetail = onOpenSongDetail,
        onOpenArtist = onOpenArtist
    )

    FramedScreenContainer(
        modifier = modifier.fillMaxSize()
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                top = if (metrics.isCompactMobile) 14.dp else 20.dp,
                bottom = metrics.contentBottomClearance
            ),
            verticalArrangement = Arrangement.spacedBy(if (metrics.isCompactMobile) 8.dp else 10.dp)
        ) {
            item(key = "genre_header") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = sidePad),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = state.genreName,
                        style = MaterialTheme.typography.headlineMedium,
                        color = IvidsColorTokens.ChalkInk
                    )
                    if (state.tracks.isNotEmpty()) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            IvidsActionBar(
                                actions = listOf(
                                    IvidsActionItem(
                                        icon = Icons.Rounded.PlayArrow,
                                        label = strings["play_all"],
                                        role = IvidsActionRole.PRIMARY,
                                        onClick = { playerViewModel.playQueue(state.tracks, startIndex = 0) }
                                    ),
                                    IvidsActionItem(
                                        icon = Icons.Rounded.Shuffle,
                                        label = strings["shuffle"],
                                        onClick = { playerViewModel.playQueue(state.tracks, shuffled = true) }
                                    )
                                ),
                                iconOnly = metrics.isCompactMobile
                            )
                        }
                    }
                }
            }

            if (state.isLoading && state.tracks.isEmpty()) {
                item(key = "genre_loading") {
                    IvidsLoadingIndicator(
                        style = IvidsLoaderStyle.Spinner(
                            size = 36.dp,
                            color = IvidsColorTokens.PrimaryCyan
                        ),
                        label = strings["loading"],
                        modifier = Modifier.padding(horizontal = sidePad)
                    )
                }
            } else if (state.errorMessage != null && state.tracks.isEmpty()) {
                item(key = "genre_error") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = sidePad, vertical = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = state.errorMessage.orEmpty(),
                            style = MaterialTheme.typography.bodyMedium,
                            color = IvidsColorTokens.DangerCoral
                        )
                        IvidsPrimaryButton(onClick = viewModel::load) {
                            Text(strings["retry"], color = IvidsColorTokens.ObsidianStage)
                        }
                    }
                }
            } else {
                itemsIndexed(state.tracks, key = { idx, track -> "genre_${idx}_${track.id}" }) { idx, track ->
                    TrackItem(
                        state = TrackItemState(
                            track = track,
                            index = idx + 1,
                            isCurrentlyPlaying = playerState.currentTrack?.id == track.id,
                            isLiked = track.id in likedIds || track.isLiked,
                            isDownloaded = track.id in downloadedIds || track.isDownloaded
                        ),
                        style = TrackDisplayStyle.LIST,
                        actions = trackActions.forTrack(track, state.tracks),
                        modifier = Modifier.padding(horizontal = if (metrics.isCompactMobile) 0.dp else sidePad - 14.dp)
                    )
                }
            }

            item(key = "genre_bottom_spacer") {
                Spacer(modifier = Modifier.height(12.dp))
            }
        }
    }
}

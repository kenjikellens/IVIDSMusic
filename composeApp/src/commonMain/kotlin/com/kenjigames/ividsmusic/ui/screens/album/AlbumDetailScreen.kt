package com.kenjigames.ividsmusic.ui.screens.album

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kenjigames.ividsmusic.domain.model.Playlist
import com.kenjigames.ividsmusic.domain.port.LibraryRepository
import com.kenjigames.ividsmusic.ui.components.AsyncContentHost
import com.kenjigames.ividsmusic.ui.components.FramedScreenContainer
import com.kenjigames.ividsmusic.ui.components.IvidsActionBar
import com.kenjigames.ividsmusic.ui.components.IvidsActionItem
import com.kenjigames.ividsmusic.ui.components.IvidsActionRole
import com.kenjigames.ividsmusic.ui.components.LivingAlbumHero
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
import com.kenjigames.ividsmusic.ui.theme.ividsContentHorizontalPadding
import com.kenjigames.ividsmusic.ui.theme.ividsListScreenPadding

/**
 * Displays the framed Album detail page (max 1360dp) with adaptive mobile padding, disabled
 * empty-list batch guards, responsive artist header row, and save bookmark pill.
 */
@Composable
fun AlbumDetailScreen(
    viewModel: AlbumViewModel,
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
    val isCompactMobile = LocalLayoutMetrics.current.isCompactMobile
    val gutter = ividsContentHorizontalPadding()
    val coordinator = com.kenjigames.ividsmusic.ui.shell.LocalContextualSidebarCoordinator.current
    val playlistModal = rememberTrackPlaylistModalState(playlists, libraryRepository, toastController)
    val trackActions = rememberTrackActionsFactory(
        playerViewModel = playerViewModel,
        playlistModal = playlistModal,
        onOpenSongDetail = { id ->
            val albumId = state.album?.id
            if (coordinator != null && !isCompactMobile && albumId != null) {
                coordinator.openTrackInAlbumSidebar(
                    predicate = { it is com.kenjigames.ividsmusic.ui.navigation.AppRoute.AlbumDetail && it.albumId == albumId },
                    trackId = id
                )
            } else {
                onOpenSongDetail(id)
            }
        },
        onOpenArtist = onOpenArtist
    )

    LaunchedEffect(state.album?.id, state.tracks.firstOrNull()?.id, coordinator) {
        val album = state.album ?: return@LaunchedEffect
        val leadTrack = state.tracks.firstOrNull() ?: return@LaunchedEffect
        coordinator?.publishCompanionMatching(
            predicate = { it is com.kenjigames.ividsmusic.ui.navigation.AppRoute.AlbumDetail && it.albumId == album.id },
            companion = com.kenjigames.ividsmusic.ui.navigation.AppRoute.SongDetail(
                trackId = leadTrack.id,
                preferSidebarOnDesktop = true
            )
        )
    }

    LaunchedEffect(state.tracks.firstOrNull()?.id) {
        state.tracks.firstOrNull()?.let { playerViewModel.prewarmTrack(it) }
    }

    FramedScreenContainer(
        modifier = modifier.fillMaxSize()
    ) {
        AsyncContentHost(
            isLoading = state.isLoading,
            errorMessage = state.errorMessage,
            data = state.album,
            onRetry = viewModel::load,
            loadingLabel = strings["loading"],
            retryLabel = strings["retry"],
            horizontalPadding = gutter
        ) { album ->
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = ividsListScreenPadding(top = 22.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp)
            ) {
                item(key = "album_hero") {
                    Column(
                        modifier = Modifier.padding(horizontal = gutter),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        LivingAlbumHero(
                            eyebrow = strings["albums"],
                            title = album.title,
                            subtitle = "${album.artist} • ${album.releaseYear ?: "—"} • ${state.tracks.size} ${strings["songs"]}",
                            artworkUrl = album.coverUrl,
                            primaryActionLabel = strings["play_album"],
                            primaryEnabled = state.tracks.isNotEmpty(),
                            onPrimaryAction = {
                                state.tracks.firstOrNull()?.let {
                                    playerViewModel.playTrack(it, state.tracks)
                                }
                            },
                            customActionsRow = {
                                val heroActions = listOf(
                                    IvidsActionItem(
                                        icon = Icons.Rounded.PlayArrow,
                                        label = strings["play_album"],
                                        role = IvidsActionRole.PRIMARY,
                                        enabled = state.tracks.isNotEmpty(),
                                        onClick = {
                                            state.tracks.firstOrNull()?.let {
                                                playerViewModel.playTrack(it, state.tracks)
                                            }
                                        }
                                    ),
                                    IvidsActionItem(
                                        icon = Icons.Rounded.Shuffle,
                                        label = strings["shuffle"],
                                        enabled = state.tracks.isNotEmpty(),
                                        onClick = {
                                            if (state.tracks.isNotEmpty()) {
                                                playerViewModel.playQueue(state.tracks, shuffled = true)
                                            }
                                        }
                                    ),
                                    IvidsActionItem(
                                        icon = if (state.isSaved) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
                                        label = if (state.isSaved) strings["saved_albums"] else strings["save_album"],
                                        role = IvidsActionRole.POSITIVE,
                                        active = state.isSaved,
                                        onClick = viewModel::toggleSaved
                                    )
                                )
                                IvidsActionBar(actions = heroActions, iconOnly = isCompactMobile)
                            }
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.Start,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            TextButton(
                                onClick = { onOpenArtist(album.artistId, album.artist) },
                                modifier = Modifier.pointerHoverIcon(PointerIcon.Hand)
                            ) {
                                Text(
                                    text = "${strings["view_artist"]}: ${album.artist}",
                                    color = IvidsColorTokens.ChalkInk,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }

                itemsIndexed(state.tracks, key = { idx, t -> "alt_${idx}_${t.id}" }) { idx, track ->
                    TrackItem(
                        state = TrackItemState(
                            track = track,
                            index = idx + 1,
                            isCurrentlyPlaying = playerState.currentTrack?.id == track.id,
                            isLiked = track.id in likedIds || track.isLiked,
                            isDownloaded = track.id in downloadedIds || track.isDownloaded
                        ),
                        style = TrackDisplayStyle.LIST,
                        actions = trackActions.forTrack(track, state.tracks)
                    )
                }
            }
        }
    }
}

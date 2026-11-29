package com.kenjigames.ividsmusic.ui.screens.album

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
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
import com.kenjigames.ividsmusic.ui.components.FramedScreenContainer
import com.kenjigames.ividsmusic.ui.components.IvidsTonalPill
import com.kenjigames.ividsmusic.ui.components.IvidsVinylLoadingBox
import com.kenjigames.ividsmusic.ui.components.LivingAlbumHero
import com.kenjigames.ividsmusic.ui.components.ToastController
import com.kenjigames.ividsmusic.ui.components.TrackRowItem
import com.kenjigames.ividsmusic.ui.components.rememberTrackPlaylistModalState
import com.kenjigames.ividsmusic.ui.i18n.LocalStrings
import com.kenjigames.ividsmusic.ui.player.PlayerUiState
import com.kenjigames.ividsmusic.ui.player.PlayerViewModel
import com.kenjigames.ividsmusic.ui.theme.IvidsColorTokens
import com.kenjigames.ividsmusic.ui.theme.IvidsTextStyles
import com.kenjigames.ividsmusic.ui.theme.ividsContentHorizontalPadding
import com.kenjigames.ividsmusic.ui.theme.ividsListScreenPadding
import com.kenjigames.ividsmusic.ui.theme.tvFocusable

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
    val gutter = ividsContentHorizontalPadding()
    val playlistModal = rememberTrackPlaylistModalState(playlists, libraryRepository, toastController)

    LaunchedEffect(state.tracks.firstOrNull()?.id) {
        state.tracks.firstOrNull()?.let { playerViewModel.prewarmTrack(it) }
    }

    FramedScreenContainer(
        maxWidth = 1360.dp,
        modifier = modifier.fillMaxSize()
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = ividsListScreenPadding(top = 22.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            if (state.isLoading) {
                item(key = "album_loading") { IvidsVinylLoadingBox(label = strings["loading"], modifier = Modifier.padding(horizontal = gutter)) }
            } else if (state.errorMessage != null && state.album == null) {
                item(key = "album_error") {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = IvidsColorTokens.DangerCoral.copy(alpha = 0.12f),
                        modifier = Modifier.padding(horizontal = gutter)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(18.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(state.errorMessage.orEmpty(), color = IvidsColorTokens.ChalkInk)
                            Button(onClick = viewModel::load, shape = CircleShape) { Text(strings["retry"]) }
                        }
                    }
                }
            } else {
                state.album?.let { album ->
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
                                secondaryActionLabel = strings["shuffle"],
                                secondaryEnabled = state.tracks.isNotEmpty(),
                                onSecondaryAction = {
                                    if (state.tracks.isNotEmpty()) {
                                        playerViewModel.playQueue(state.tracks, shuffled = true)
                                    }
                                }
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                TextButton(
                                    onClick = { onOpenArtist(album.artistId, album.artist) },
                                    modifier = Modifier.weight(1f).pointerHoverIcon(PointerIcon.Hand)
                                ) {
                                    Text(
                                        text = "${strings["view_artist"]}: ${album.artist}",
                                        color = IvidsColorTokens.ChalkInk,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                IvidsTonalPill(
                                    onClick = viewModel::toggleSaved,
                                    baseColor = if (state.isSaved) IvidsColorTokens.ChalkInk else IvidsColorTokens.GlassSurface,
                                    hoverColor = if (state.isSaved) IvidsColorTokens.ChalkInk.copy(alpha = 0.88f) else IvidsColorTokens.GlassHover
                                ) {
                                    Icon(
                                        imageVector = if (state.isSaved) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
                                        contentDescription = null,
                                        tint = if (state.isSaved) IvidsColorTokens.ObsidianStage else IvidsColorTokens.ChalkInk,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = if (state.isSaved) strings["saved_albums"] else strings["save_album"],
                                        style = IvidsTextStyles.tabularBadge(),
                                        color = if (state.isSaved) IvidsColorTokens.ObsidianStage else IvidsColorTokens.ChalkInk,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                            }
                        }
                    }

                    itemsIndexed(state.tracks, key = { idx, t -> "alt_${idx}_${t.id}" }) { idx, track ->
                        TrackRowItem(
                            index = idx + 1,
                            track = track,
                            isCurrentlyPlaying = playerState.currentTrack?.id == track.id,
                            isLiked = track.id in likedIds || track.isLiked,
                            isDownloaded = track.id in downloadedIds || track.isDownloaded,
                            onPlay = { playerViewModel.playTrack(track, state.tracks) },
                            onToggleLike = { playerViewModel.toggleTrackLike(track) },
                            onPlayNext = { playerViewModel.enqueueNext(track) },
                            onAddToQueue = { playerViewModel.enqueueLast(track) },
                            onAddToPlaylist = { playlistModal.openPicker(track) },
                            onDownload = { playerViewModel.downloadTrack(track) },
                            onOpenArtist = { onOpenArtist(track.artistId, track.artist) },
                            onOpenSongDetail = { onOpenSongDetail(track.id) }
                        )
                    }
                }
            }
        }
    }
}

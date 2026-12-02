package com.kenjigames.ividsmusic.ui.screens.playlist

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RemoveCircleOutline
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.kenjigames.ividsmusic.domain.model.Playlist
import com.kenjigames.ividsmusic.domain.model.TrackSortOption
import com.kenjigames.ividsmusic.domain.port.LibraryRepository
import com.kenjigames.ividsmusic.ui.components.AsyncContentHost
import com.kenjigames.ividsmusic.ui.components.ConfirmationDialog
import com.kenjigames.ividsmusic.ui.components.FramedScreenContainer
import com.kenjigames.ividsmusic.ui.components.IvidsActionBar
import com.kenjigames.ividsmusic.ui.components.IvidsActionItem
import com.kenjigames.ividsmusic.ui.components.IvidsActionRole
import com.kenjigames.ividsmusic.ui.components.IvidsPrimaryButton
import com.kenjigames.ividsmusic.ui.components.LivingAlbumHero
import com.kenjigames.ividsmusic.ui.components.ToastController
import com.kenjigames.ividsmusic.ui.components.TrackDisplayStyle
import com.kenjigames.ividsmusic.ui.components.TrackItem
import com.kenjigames.ividsmusic.ui.components.TrackItemState
import com.kenjigames.ividsmusic.ui.components.TrackSortFilterRow
import com.kenjigames.ividsmusic.ui.components.TrackTableHeader
import com.kenjigames.ividsmusic.ui.components.formatPlaylistTotalDuration
import com.kenjigames.ividsmusic.ui.components.ividsSearchFieldColors
import com.kenjigames.ividsmusic.ui.components.rememberTrackActionsFactory
import com.kenjigames.ividsmusic.ui.components.rememberTrackPlaylistModalState
import com.kenjigames.ividsmusic.ui.i18n.LocalStrings
import com.kenjigames.ividsmusic.ui.player.PlayerUiState
import com.kenjigames.ividsmusic.ui.player.PlayerViewModel
import com.kenjigames.ividsmusic.ui.screens.library.sortAndFilterTracks
import com.kenjigames.ividsmusic.ui.theme.IvidsColorTokens
import com.kenjigames.ividsmusic.ui.theme.LocalLayoutMetrics
import com.kenjigames.ividsmusic.ui.theme.ividsContentHorizontalPadding
import com.kenjigames.ividsmusic.ui.theme.ividsListScreenPadding
import com.kenjigames.ividsmusic.ui.theme.tvFocusable

/**
 * Displays a framed custom playlist page (max 1360dp) with [AsyncContentHost], unified
 * [IvidsActionBar] management actions, empty-playlist Play/Shuffle guards, reordering, and removal.
 */
@Composable
fun PlaylistDetailScreen(
    viewModel: PlaylistDetailViewModel,
    playerState: PlayerUiState,
    playerViewModel: PlayerViewModel,
    allPlaylists: List<Playlist>,
    likedIds: Set<String>,
    downloadedIds: Set<String>,
    libraryRepository: LibraryRepository,
    toastController: ToastController,
    onOpenArtist: (String, String) -> Unit,
    onOpenSongDetail: (String) -> Unit,
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val state by viewModel.uiState.collectAsState()
    val strings = LocalStrings.current
    val metrics = LocalLayoutMetrics.current
    val gutter = ividsContentHorizontalPadding()
    val playlistModal = rememberTrackPlaylistModalState(allPlaylists, libraryRepository, toastController)
    val trackActions = rememberTrackActionsFactory(
        playerViewModel = playerViewModel,
        playlistModal = playlistModal,
        onOpenSongDetail = onOpenSongDetail,
        onOpenArtist = onOpenArtist
    )

    LaunchedEffect(state.isDeleted) {
        if (state.isDeleted) onNavigateBack()
    }

    LaunchedEffect(state.playlist?.tracks?.firstOrNull()?.id) {
        state.playlist?.tracks?.firstOrNull()?.let { playerViewModel.prewarmTrack(it) }
    }

    if (state.showDeleteConfirm) {
        ConfirmationDialog(
            title = strings["delete_playlist"],
            message = state.playlist?.title.orEmpty(),
            confirmLabel = strings["delete_playlist"],
            isDestructive = true,
            onConfirm = viewModel::deletePlaylist,
            onDismiss = { viewModel.setDeleteConfirmVisible(false) }
        )
    }

    val visibleTracks = remember(
        state.playlist?.tracks,
        state.searchQuery,
        state.sortOption,
        state.offlineOnly,
        downloadedIds
    ) {
        sortAndFilterTracks(
            tracks = state.playlist?.tracks.orEmpty(),
            query = state.searchQuery,
            sortOption = state.sortOption,
            offlineOnly = state.offlineOnly,
            downloadedIds = downloadedIds
        )
    }

    FramedScreenContainer(
        modifier = modifier.fillMaxSize()
    ) {
        AsyncContentHost(
            isLoading = state.playlist == null,
            errorMessage = null,
            data = state.playlist,
            onRetry = {},
            loadingLabel = strings["loading"],
            retryLabel = strings["retry"],
            horizontalPadding = gutter
        ) { playlist ->
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = ividsListScreenPadding(top = 22.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp)
            ) {
                val totalSeconds = playlist.tracks.sumOf { it.durationSeconds.coerceAtLeast(0) }
                val countLabel = if (playlist.tracks.size == 1) {
                    strings["track_singular"]
                } else {
                    strings.format("tracks_count", "count" to playlist.tracks.size.toString())
                }
                val heroSub = buildString {
                    append(playlist.description.ifBlank { strings["library_desc"] })
                    append(" • ")
                    append(countLabel)
                    if (totalSeconds > 0) {
                        append(" • ")
                        append(formatPlaylistTotalDuration(totalSeconds))
                    }
                }
                item(key = "pl_hero") {
                    Column(
                        modifier = Modifier.padding(horizontal = gutter),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        LivingAlbumHero(
                            eyebrow = strings["playlists"],
                            title = playlist.title,
                            subtitle = heroSub,
                            artworkUrl = playlist.tracks.firstOrNull()?.coverUrl,
                            primaryActionLabel = strings["play_all"],
                            primaryEnabled = playlist.tracks.isNotEmpty(),
                            onPrimaryAction = {
                                if (playlist.tracks.isNotEmpty()) playerViewModel.playQueue(playlist.tracks)
                            },
                            customActionsRow = {
                                val heroActions = listOf(
                                    IvidsActionItem(
                                        icon = Icons.Rounded.PlayArrow,
                                        label = strings["play_all"],
                                        role = IvidsActionRole.PRIMARY,
                                        enabled = playlist.tracks.isNotEmpty(),
                                        onClick = {
                                            if (playlist.tracks.isNotEmpty()) playerViewModel.playQueue(playlist.tracks)
                                        }
                                    ),
                                    IvidsActionItem(
                                        icon = Icons.Rounded.Shuffle,
                                        label = strings["shuffle"],
                                        enabled = playlist.tracks.isNotEmpty(),
                                        onClick = {
                                            if (playlist.tracks.isNotEmpty()) playerViewModel.playQueue(playlist.tracks, shuffled = true)
                                        }
                                    ),
                                    IvidsActionItem(
                                        icon = Icons.Rounded.Edit,
                                        label = strings["rename"],
                                        active = state.isEditing,
                                        onClick = { viewModel.setEditing(!state.isEditing) }
                                    ),
                                    IvidsActionItem(
                                        icon = Icons.Rounded.Delete,
                                        label = strings["delete_playlist"],
                                        role = IvidsActionRole.DESTRUCTIVE,
                                        active = true,
                                        onClick = { viewModel.setDeleteConfirmVisible(true) }
                                    )
                                )
                                IvidsActionBar(actions = heroActions, iconOnly = metrics.isCompactMobile)
                            }
                        )

                        if (state.isEditing) {
                            Surface(
                                shape = RoundedCornerShape(18.dp),
                                color = IvidsColorTokens.GlassSurface
                            ) {
                                Column(
                                    modifier = Modifier.fillMaxWidth().padding(18.dp),
                                    verticalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    OutlinedTextField(
                                        value = state.editTitle,
                                        onValueChange = viewModel::onEditTitleChanged,
                                        label = { Text(strings["playlist_name"]) },
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    OutlinedTextField(
                                        value = state.editDescription,
                                        onValueChange = viewModel::onEditDescriptionChanged,
                                        label = { Text(strings["playlist_desc"]) },
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                        IvidsPrimaryButton(onClick = viewModel::saveMetadata) {
                                            Text(strings["profile_save"], color = IvidsColorTokens.ObsidianStage)
                                        }
                                        TextButton(onClick = { viewModel.setEditing(false) }) {
                                            Text(strings["cancel"], color = IvidsColorTokens.SlateMuted)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                val allowReorder = state.sortOption == TrackSortOption.RECENT && state.searchQuery.isBlank() && !state.offlineOnly

                if (playlist.tracks.isNotEmpty()) {
                    item(key = "pl_filter_bar") {
                        Column(
                            modifier = Modifier.padding(horizontal = gutter),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedTextField(
                                value = state.searchQuery,
                                onValueChange = viewModel::onSearchQueryChanged,
                                placeholder = { Text(strings["search_library_placeholder"], color = IvidsColorTokens.SlateMuted) },
                                leadingIcon = { Icon(Icons.Rounded.Search, null, tint = IvidsColorTokens.SlateMuted) },
                                trailingIcon = {
                                    if (state.searchQuery.isNotEmpty()) {
                                        IconButton(onClick = { viewModel.onSearchQueryChanged("") }) {
                                            Icon(Icons.Rounded.Close, strings["close"], tint = IvidsColorTokens.SlateMuted)
                                        }
                                    }
                                },
                                singleLine = true,
                                shape = RoundedCornerShape(14.dp),
                                colors = ividsSearchFieldColors(),
                                modifier = Modifier.fillMaxWidth().tvFocusable(shape = RoundedCornerShape(14.dp))
                            )
                            TrackSortFilterRow(
                                selectedSort = state.sortOption,
                                offlineOnly = state.offlineOnly,
                                onSelectSort = viewModel::setSortOption,
                                onToggleOfflineOnly = viewModel::toggleOfflineOnly,
                                strings = strings
                            )
                        }
                    }
                }

                if (visibleTracks.isEmpty()) {
                    item(key = "pl_no_tracks") {
                        Text(
                            text = strings["library_empty_desc"],
                            style = MaterialTheme.typography.bodyMedium,
                            color = IvidsColorTokens.SlateMuted,
                            modifier = Modifier.padding(horizontal = gutter)
                        )
                    }
                } else {
                    if (!metrics.isCompactMobile) {
                        item(key = "pl_table_header") {
                            TrackTableHeader(
                                strings = strings,
                                trailingWidth = if (allowReorder) 174.dp else 114.dp
                            )
                        }
                    }
                    item(key = "pl_tracks_block") {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            visibleTracks.forEachIndexed { idx, track ->
                                TrackItem(
                                    state = TrackItemState(
                                        track = track,
                                        index = idx + 1,
                                        isCurrentlyPlaying = playerState.currentTrack?.id == track.id,
                                        isLiked = track.id in likedIds || track.isLiked,
                                        isDownloaded = track.id in downloadedIds || track.isDownloaded
                                    ),
                                    style = TrackDisplayStyle.LIST,
                                    actions = trackActions.forTrack(track, visibleTracks),
                                    trailingContent = {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            if (allowReorder) {
                                                IconButton(
                                                    onClick = { viewModel.moveTrack(idx, -1) },
                                                    enabled = idx > 0,
                                                    modifier = Modifier.size(30.dp)
                                                ) {
                                                    Icon(Icons.Rounded.ArrowUpward, strings["move_up"], tint = IvidsColorTokens.SlateMuted, modifier = Modifier.size(16.dp))
                                                }
                                                IconButton(
                                                    onClick = { viewModel.moveTrack(idx, 1) },
                                                    enabled = idx < visibleTracks.lastIndex,
                                                    modifier = Modifier.size(30.dp)
                                                ) {
                                                    Icon(Icons.Rounded.ArrowDownward, strings["move_down"], tint = IvidsColorTokens.SlateMuted, modifier = Modifier.size(16.dp))
                                                }
                                            }
                                            IconButton(
                                                onClick = { viewModel.removeTrack(track.id) },
                                                modifier = Modifier.size(30.dp)
                                            ) {
                                                Icon(Icons.Rounded.RemoveCircleOutline, strings["remove"], tint = IvidsColorTokens.DangerCoral, modifier = Modifier.size(16.dp))
                                            }
                                        }
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

package com.kenjigames.ividsmusic.ui.screens.artist

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.kenjigames.ividsmusic.domain.model.Playlist
import com.kenjigames.ividsmusic.domain.port.LibraryRepository
import com.kenjigames.ividsmusic.ui.components.AsyncContentHost
import com.kenjigames.ividsmusic.ui.components.FramedScreenContainer
import com.kenjigames.ividsmusic.ui.components.IvidsActionBar
import com.kenjigames.ividsmusic.ui.components.IvidsActionItem
import com.kenjigames.ividsmusic.ui.components.IvidsActionRole
import com.kenjigames.ividsmusic.ui.components.IvidsCarouselRow
import com.kenjigames.ividsmusic.ui.components.LivingAlbumHero
import com.kenjigames.ividsmusic.ui.components.MusicCard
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
import com.kenjigames.ividsmusic.ui.theme.IvidsTextStyles
import com.kenjigames.ividsmusic.ui.theme.LocalLayoutMetrics
import com.kenjigames.ividsmusic.ui.theme.ividsContentHorizontalPadding
import com.kenjigames.ividsmusic.ui.theme.ividsListScreenPadding

/**
 * Displays the framed Artist detail page (max 1360dp) with [AsyncContentHost], unified
 * [IvidsActionBar] hero actions, discography albums, and popular songs.
 */
@Composable
fun ArtistDetailScreen(
    viewModel: ArtistViewModel,
    playerState: PlayerUiState,
    playerViewModel: PlayerViewModel,
    playlists: List<Playlist>,
    likedIds: Set<String>,
    downloadedIds: Set<String>,
    libraryRepository: LibraryRepository,
    toastController: ToastController,
    onOpenAlbum: (String) -> Unit,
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
        onOpenSongDetail = onOpenSongDetail,
        onOpenArtist = onOpenArtist
    )

    LaunchedEffect(state.artist?.id, state.albums.firstOrNull()?.id, coordinator) {
        val artist = state.artist ?: return@LaunchedEffect
        val topAlbum = state.albums.firstOrNull() ?: return@LaunchedEffect
        coordinator?.publishCompanionMatching(
            predicate = { it is com.kenjigames.ividsmusic.ui.navigation.AppRoute.ArtistDetail && it.artistId == artist.id },
            companion = com.kenjigames.ividsmusic.ui.navigation.AppRoute.AlbumDetail(topAlbum.id)
        )
    }

    FramedScreenContainer(
        modifier = modifier.fillMaxSize()
    ) {
        AsyncContentHost(
            isLoading = state.isLoading,
            errorMessage = state.errorMessage,
            data = state.artist,
            onRetry = viewModel::load,
            loadingLabel = strings["loading"],
            retryLabel = strings["retry"],
            horizontalPadding = gutter
        ) { artist ->
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = ividsListScreenPadding(top = 22.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                item(key = "artist_hero") {
                    Column(
                        modifier = Modifier.padding(horizontal = gutter),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        LivingAlbumHero(
                            eyebrow = strings["view_artist"],
                            title = artist.name,
                            subtitle = "${artist.fanCount} fans • ${state.albums.size} ${strings["albums"]}",
                            artworkUrl = artist.coverUrl,
                            primaryActionLabel = strings["play_top_track"],
                            primaryEnabled = state.topTracks.isNotEmpty(),
                            onPrimaryAction = {
                                state.topTracks.firstOrNull()?.let {
                                    playerViewModel.playTrack(it, state.topTracks)
                                }
                            },
                            customActionsRow = {
                                val heroActions = listOf(
                                    IvidsActionItem(
                                        icon = Icons.Rounded.PlayArrow,
                                        label = strings["play_top_track"],
                                        role = IvidsActionRole.PRIMARY,
                                        enabled = state.topTracks.isNotEmpty(),
                                        onClick = {
                                            state.topTracks.firstOrNull()?.let {
                                                playerViewModel.playTrack(it, state.topTracks)
                                            }
                                        }
                                    ),
                                    IvidsActionItem(
                                        icon = Icons.Rounded.Shuffle,
                                        label = strings["shuffle"],
                                        enabled = state.topTracks.isNotEmpty(),
                                        onClick = {
                                            if (state.topTracks.isNotEmpty()) {
                                                playerViewModel.playQueue(state.topTracks, shuffled = true)
                                            }
                                        }
                                    ),
                                    IvidsActionItem(
                                        icon = if (state.isLikedArtist) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                                        label = strings["like"],
                                        role = IvidsActionRole.DESTRUCTIVE,
                                        active = state.isLikedArtist,
                                        onClick = viewModel::likeArtist
                                    )
                                )
                                IvidsActionBar(actions = heroActions, iconOnly = isCompactMobile)
                            }
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            if (artist.coverUrl.isNotBlank()) {
                                com.kenjigames.ividsmusic.ui.components.IvidsArtworkImage(
                                    artworkUrl = artist.coverUrl,
                                    contentDescription = artist.name,
                                    loaderSize = 20.dp,
                                    fallbackIcon = Icons.Rounded.Person,
                                    fallbackIconSize = 20.dp,
                                    modifier = Modifier.size(36.dp).clip(CircleShape)
                                )
                            }
                            Text(
                                text = "${artist.fanCount} • ${state.topTracks.size} ${strings["songs"]}",
                                style = IvidsTextStyles.tabularBadge(),
                                color = IvidsColorTokens.SlateMuted
                            )
                        }
                    }
                }

                if (state.albums.isNotEmpty()) {
                    item(key = "artist_albums") {
                        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                            Text(
                                text = strings.format("albums_from_artist", "artist" to artist.name),
                                style = MaterialTheme.typography.headlineSmall,
                                color = IvidsColorTokens.ChalkInk,
                                modifier = Modifier.padding(horizontal = gutter)
                            )
                            IvidsCarouselRow(
                                contentPadding = PaddingValues(horizontal = gutter),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                items(state.albums, key = { "aa_${it.id}" }) { album ->
                                    MusicCard(
                                        title = album.title,
                                        subtitle = album.releaseYear?.toString() ?: album.artist,
                                        artworkUrl = album.coverUrl,
                                        onClick = { onOpenAlbum(album.id) }
                                    )
                                }
                            }
                        }
                    }
                }

                if (state.topTracks.isNotEmpty()) {
                    item(key = "popular_header") {
                        Text(
                            text = strings.format("popular_songs_from_artist", "artist" to artist.name),
                            style = MaterialTheme.typography.headlineSmall,
                            color = IvidsColorTokens.ChalkInk,
                            modifier = Modifier.padding(horizontal = gutter)
                        )
                    }
                    itemsIndexed(state.topTracks, key = { idx, t -> "at_${idx}_${t.id}" }) { idx, track ->
                        TrackItem(
                            state = TrackItemState(
                                track = track,
                                index = idx + 1,
                                isCurrentlyPlaying = playerState.currentTrack?.id == track.id,
                                isLiked = track.id in likedIds || track.isLiked,
                                isDownloaded = track.id in downloadedIds || track.isDownloaded
                            ),
                            style = TrackDisplayStyle.LIST,
                            actions = trackActions.forTrack(track, state.topTracks)
                        )
                    }
                }

                if (state.relatedArtists.isNotEmpty()) {
                    item(key = "related_artists") {
                        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                            Text(
                                text = strings["top_artists"],
                                style = MaterialTheme.typography.headlineSmall,
                                color = IvidsColorTokens.ChalkInk,
                                modifier = Modifier.padding(horizontal = gutter)
                            )
                            IvidsCarouselRow(
                                contentPadding = PaddingValues(horizontal = gutter),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                items(state.relatedArtists, key = { "ra_${it.id}" }) { peer ->
                                    MusicCard(
                                        title = peer.name,
                                        subtitle = strings["artists"],
                                        artworkUrl = peer.coverUrl,
                                        isCircular = true,
                                        onClick = { onOpenArtist(peer.id, peer.name) }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

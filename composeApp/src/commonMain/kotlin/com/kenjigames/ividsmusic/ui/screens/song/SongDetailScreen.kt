package com.kenjigames.ividsmusic.ui.screens.song

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.kenjigames.ividsmusic.domain.model.Album
import com.kenjigames.ividsmusic.domain.model.Artist
import com.kenjigames.ividsmusic.domain.model.Playlist
import com.kenjigames.ividsmusic.domain.model.Track
import com.kenjigames.ividsmusic.domain.port.LibraryRepository
import com.kenjigames.ividsmusic.ui.components.ExpandableOverflowText
import com.kenjigames.ividsmusic.ui.components.FramedScreenContainer
import com.kenjigames.ividsmusic.ui.components.IvidsActionBar
import com.kenjigames.ividsmusic.ui.components.IvidsActionItem
import com.kenjigames.ividsmusic.ui.components.IvidsActionRole
import com.kenjigames.ividsmusic.ui.components.IvidsCarouselRow
import com.kenjigames.ividsmusic.ui.components.IvidsLoaderLayout
import com.kenjigames.ividsmusic.ui.components.IvidsLoaderStyle
import com.kenjigames.ividsmusic.ui.components.IvidsLoadingIndicator
import com.kenjigames.ividsmusic.ui.components.IvidsTonalPill
import com.kenjigames.ividsmusic.ui.components.LivingAlbumHero
import com.kenjigames.ividsmusic.ui.components.MusicCard
import com.kenjigames.ividsmusic.ui.components.ToastController
import com.kenjigames.ividsmusic.ui.components.TrackDisplayStyle
import com.kenjigames.ividsmusic.ui.components.TrackItem
import com.kenjigames.ividsmusic.ui.components.TrackItemState
import com.kenjigames.ividsmusic.ui.components.TrackListSection
import com.kenjigames.ividsmusic.ui.components.formatDurationSeconds
import com.kenjigames.ividsmusic.ui.components.rememberTrackActionsFactory
import com.kenjigames.ividsmusic.ui.components.rememberTrackPlaylistModalState
import com.kenjigames.ividsmusic.ui.i18n.LocalStrings
import com.kenjigames.ividsmusic.ui.player.PlayerUiState
import com.kenjigames.ividsmusic.ui.player.PlayerViewModel
import com.kenjigames.ividsmusic.ui.shell.LocalContextualSidebarCoordinator
import com.kenjigames.ividsmusic.ui.state.AsyncFieldState
import com.kenjigames.ividsmusic.ui.theme.IvidsColorTokens
import com.kenjigames.ividsmusic.ui.theme.LocalLayoutMetrics
import com.kenjigames.ividsmusic.ui.theme.ividsContentHorizontalPadding
import com.kenjigames.ividsmusic.ui.theme.ividsListScreenPadding

/**
 * Displays detailed metadata for a track inside a framed viewport (max 1360dp) alongside
 * Play/Play Next/Add to Queue hero controls, icon-only library actions, editorial description,
 * artist photo and album context cards, artist albums, and similar tracks.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SongDetailScreen(
    viewModel: SongDetailViewModel,
    playerState: PlayerUiState,
    playerViewModel: PlayerViewModel,
    playlists: List<Playlist>,
    likedIds: Set<String>,
    downloadedIds: Set<String>,
    libraryRepository: LibraryRepository,
    toastController: ToastController,
    onOpenArtist: (String, String) -> Unit,
    onOpenAlbum: (String) -> Unit,
    onOpenSongDetail: (String) -> Unit,
    onOpenGenreSearch: (String) -> Unit = {},
    onOpenLyrics: ((String) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val state by viewModel.uiState.collectAsState()
    androidx.compose.runtime.LaunchedEffect(viewModel) { viewModel.requestFullDetails() }
    val strings = LocalStrings.current
    val isCompactMobile = LocalLayoutMetrics.current.isCompactMobile
    var displayStyle by remember { mutableStateOf(TrackDisplayStyle.LIST) }
    val gutter = ividsContentHorizontalPadding()
    val coordinator = LocalContextualSidebarCoordinator.current
    val playlistModal = rememberTrackPlaylistModalState(playlists, libraryRepository, toastController)
    val trackActions = rememberTrackActionsFactory(
        playerViewModel = playerViewModel,
        playlistModal = playlistModal,
        onOpenSongDetail = onOpenSongDetail,
        onOpenArtist = onOpenArtist
    )

    androidx.compose.runtime.LaunchedEffect(state.track?.id, coordinator) {
        val track = state.track ?: return@LaunchedEffect
        if (track.id.isNotBlank()) {
            coordinator?.publishCompanionMatching(
                predicate = { it is com.kenjigames.ividsmusic.ui.navigation.AppRoute.SongDetail && it.trackId == track.id },
                companion = com.kenjigames.ividsmusic.ui.navigation.AppRoute.Lyrics(
                    trackId = track.id,
                    preferSidebarOnDesktop = true
                )
            )
        }
    }

    FramedScreenContainer(
        modifier = modifier.fillMaxSize()
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = ividsListScreenPadding(top = 22.dp),
            verticalArrangement = Arrangement.spacedBy(22.dp)
        ) {
            if (state.isLoading) {
                item(key = "song_loading") {
                    IvidsLoadingIndicator(
                        style = IvidsLoaderStyle.Spinner(
                            size = 36.dp,
                            color = IvidsColorTokens.PrimaryCyan
                        ),
                        label = strings["loading"],
                        modifier = Modifier.padding(horizontal = gutter)
                    )
                }
            } else if (state.track == null) {
                item(key = "song_empty") {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = IvidsColorTokens.GlassSurface,
                        modifier = Modifier.padding(horizontal = gutter)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(22.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(strings["song_no_track"], style = MaterialTheme.typography.titleLarge, color = IvidsColorTokens.ChalkInk)
                                Text(state.errorMessage ?: strings["song_no_track_desc"], color = IvidsColorTokens.SlateMuted)
                            }
                            Button(onClick = viewModel::load, shape = CircleShape) { Text(strings["retry"]) }
                        }
                    }
                }
            } else {
                val track = state.track!!
                val isLiked = track.id in likedIds || track.isLiked
                val isDownloaded = track.id in downloadedIds || track.isDownloaded

                item(key = "song_hero") {
                    Column(
                        modifier = Modifier.padding(horizontal = gutter),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        LivingAlbumHero(
                            eyebrow = strings["song"],
                            title = track.title,
                            subtitle = "",
                            artworkUrl = track.coverUrl,
                            primaryActionLabel = strings["play"],
                            onPrimaryAction = {
                                playerViewModel.playTrack(track, listOf(track) + state.similarTracks)
                            },
                            subtitleContent = {
                                val metaStyle = MaterialTheme.typography.bodyLarge
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    if (track.artist.isNotBlank()) {
                                        com.kenjigames.ividsmusic.ui.components.InlineTextLink(
                                            text = track.artist,
                                            style = metaStyle,
                                            color = IvidsColorTokens.ChalkInk,
                                            onClick = { onOpenArtist(track.artistId, track.artist) }
                                        )
                                    }
                                    if (track.album.isNotBlank()) {
                                        if (track.artist.isNotBlank()) {
                                            Text("•", style = metaStyle, color = IvidsColorTokens.SlateMuted)
                                        }
                                        com.kenjigames.ividsmusic.ui.components.InlineTextLink(
                                            text = track.album,
                                            style = metaStyle,
                                            color = IvidsColorTokens.ChalkInk,
                                            enabled = track.albumId.isNotBlank(),
                                            onClick = { onOpenAlbum(track.albumId) }
                                        )
                                    }
                                    Text(
                                        text = "• ${track.releaseYear ?: "—"} • ${formatDurationSeconds(track.durationSeconds)}",
                                        style = metaStyle,
                                        color = IvidsColorTokens.SlateMuted
                                    )
                                }
                            },
                            customActionsRow = {
                                val heroActions = listOf(
                                    IvidsActionItem(
                                        icon = Icons.Rounded.PlayArrow,
                                        label = strings["play"],
                                        role = IvidsActionRole.PRIMARY,
                                        onClick = { playerViewModel.playTrack(track, listOf(track) + state.similarTracks) }
                                    ),
                                    IvidsActionItem(
                                        icon = Icons.AutoMirrored.Rounded.PlaylistPlay,
                                        label = strings["play_next"],
                                        onClick = { playerViewModel.enqueueNext(track) }
                                    ),
                                    IvidsActionItem(
                                        icon = Icons.AutoMirrored.Rounded.QueueMusic,
                                        label = strings["add_to_queue"],
                                        onClick = { playerViewModel.enqueueLast(track) }
                                    ),
                                    IvidsActionItem(
                                        icon = Icons.AutoMirrored.Rounded.PlaylistAdd,
                                        label = strings["add_to_playlist"],
                                        onClick = { playlistModal.openPicker(track) }
                                    ),
                                    IvidsActionItem(
                                        icon = if (isDownloaded && !isCompactMobile) Icons.Rounded.DownloadDone else Icons.Rounded.Download,
                                        label = if (isDownloaded) strings["saved_offline"] else strings["download_track"],
                                        role = IvidsActionRole.POSITIVE,
                                        active = isDownloaded && !isCompactMobile,
                                        onClick = { playerViewModel.downloadTrack(track) }
                                    ),
                                    IvidsActionItem(
                                        icon = if (isLiked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                                        label = strings["like"],
                                        role = IvidsActionRole.DESTRUCTIVE,
                                        active = isLiked,
                                        onClick = { playerViewModel.toggleTrackLike(track) }
                                    )
                                ) + listOfNotNull(
                                    onOpenLyrics?.let { openLyrics ->
                                        IvidsActionItem(
                                            icon = Icons.Rounded.Lyrics,
                                            label = strings["lyrics"],
                                            onClick = { openLyrics(track.id) }
                                        )
                                    }
                                )
                                IvidsActionBar(actions = heroActions, iconOnly = isCompactMobile)
                            }
                        )

                        if (track.genres.isNotEmpty()) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                track.genres.forEach { genre ->
                                    IvidsTonalPill(
                                        onClick = { onOpenGenreSearch(genre) },
                                        baseColor = IvidsColorTokens.RecessedTrough,
                                        hoverColor = IvidsColorTokens.GlassHover,
                                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 7.dp)
                                    ) {
                                        Text(
                                            text = genre,
                                            style = MaterialTheme.typography.labelLarge,
                                            color = IvidsColorTokens.SlateMuted
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                if (state.descriptionState !is AsyncFieldState.Empty || track.releaseYear != null) {
                    item(key = "song_description") {
                        SongDescriptionSection(
                            track = track,
                            descriptionState = state.descriptionState,
                            isCompactMobile = isCompactMobile,
                            modifier = Modifier.padding(horizontal = gutter)
                        )
                    }
                }

                if (state.similarTracks.isNotEmpty()) {
                    item(key = "similar_section") {
                        TrackListSection(
                            tracks = state.similarTracks,
                            currentTrackId = playerState.currentTrack?.id,
                            likedIds = likedIds,
                            downloadedIds = downloadedIds,
                            trackActions = trackActions,
                            title = strings["similar_tracks"],
                            headerHorizontalPadding = gutter,
                            style = displayStyle,
                            onStyleChange = { displayStyle = it }
                        )
                    }
                }

                if (state.artistTopTracks.isNotEmpty()) {
                    item(key = "artist_tracks_section") {
                        TrackListSection(
                            tracks = state.artistTopTracks,
                            currentTrackId = playerState.currentTrack?.id,
                            likedIds = likedIds,
                            downloadedIds = downloadedIds,
                            trackActions = trackActions,
                            title = strings.format("songs_from_artist", "artist" to track.artist),
                            headerHorizontalPadding = gutter,
                            style = displayStyle,
                            onStyleChange = if (state.similarTracks.isEmpty()) { { displayStyle = it } } else null
                        )
                    }
                }

                if (state.albumTracks.size > 3) {
                    item(key = "same_album_section") {
                        TrackListSection(
                            tracks = state.albumTracks,
                            currentTrackId = playerState.currentTrack?.id,
                            likedIds = likedIds,
                            downloadedIds = downloadedIds,
                            trackActions = trackActions,
                            title = strings["tracks_from_same_album"],
                            headerHorizontalPadding = gutter,
                            style = displayStyle,
                            onStyleChange = if (state.similarTracks.isEmpty() && state.artistTopTracks.isEmpty()) {
                                { displayStyle = it }
                            } else {
                                null
                            }
                        )
                    }
                }

                if (state.artistAlbums.isNotEmpty()) {
                    item(key = "song_artist_albums") {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text(
                                text = strings.format("albums_from_artist", "artist" to track.artist),
                                style = MaterialTheme.typography.headlineSmall,
                                color = IvidsColorTokens.ChalkInk,
                                modifier = Modifier.padding(horizontal = gutter)
                            )
                            IvidsCarouselRow(
                                contentPadding = PaddingValues(horizontal = gutter),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                items(state.artistAlbums, key = { "sa_${it.id}" }) { album ->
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
            }
        }
    }
}

/**
 * Renders the track's editorial [descriptionState] (spinner while loading, expandable text when ready) and release year below the hero.
 */
@Composable
private fun SongDescriptionSection(
    track: Track,
    descriptionState: AsyncFieldState<String>,
    isCompactMobile: Boolean,
    modifier: Modifier = Modifier
) {
    val strings = LocalStrings.current
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = IvidsColorTokens.GlassSurface,
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = strings["description"],
                    style = MaterialTheme.typography.titleMedium,
                    color = IvidsColorTokens.ChalkInk
                )
                track.releaseYear?.let { year ->
                    Text(
                        text = "${strings["year"]}: $year",
                        style = MaterialTheme.typography.labelMedium,
                        color = IvidsColorTokens.SlateMuted
                    )
                }
            }
            when (descriptionState) {
                AsyncFieldState.Loading -> IvidsLoadingIndicator(
                    style = IvidsLoaderStyle.Spinner(size = 16.dp),
                    layout = IvidsLoaderLayout.INLINE_ROW,
                    label = strings["loading"]
                )
                is AsyncFieldState.Ready -> {
                    ExpandableOverflowText(
                        text = descriptionState.value,
                        style = MaterialTheme.typography.bodyMedium,
                        color = IvidsColorTokens.SlateMuted,
                        moreLabel = strings["more"],
                        collapsedMaxLines = 3,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Justify
                    )
                }
                AsyncFieldState.Empty -> Unit
            }
        }
    }
}

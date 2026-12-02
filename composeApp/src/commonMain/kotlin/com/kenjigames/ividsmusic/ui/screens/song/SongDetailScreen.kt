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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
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
    modifier: Modifier = Modifier
) {
    val state by viewModel.uiState.collectAsState()
    val strings = LocalStrings.current
    val isCompactMobile = LocalLayoutMetrics.current.isCompactMobile
    val gutter = ividsContentHorizontalPadding()
    val coordinator = LocalContextualSidebarCoordinator.current
    val playlistModal = rememberTrackPlaylistModalState(playlists, libraryRepository, toastController)
    val trackActions = rememberTrackActionsFactory(
        playerViewModel = playerViewModel,
        playlistModal = playlistModal,
        onOpenSongDetail = onOpenSongDetail,
        onOpenArtist = onOpenArtist
    )

    androidx.compose.runtime.LaunchedEffect(state.track?.id, state.artist?.id, state.artist?.name, coordinator) {
        val track = state.track ?: return@LaunchedEffect
        val artistId = state.artist?.id?.ifBlank { track.artistId } ?: track.artistId
        val artistName = state.artist?.name?.ifBlank { track.artist } ?: track.artist
        if (artistId.isNotBlank() || artistName.isNotBlank()) {
            coordinator?.publishCompanionMatching(
                predicate = { it is com.kenjigames.ividsmusic.ui.navigation.AppRoute.SongDetail && it.trackId == track.id },
                companion = com.kenjigames.ividsmusic.ui.navigation.AppRoute.ArtistDetail(artistId, artistName)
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
                            subtitle = "${track.artist} • ${track.album.ifBlank { "Single" }} • ${track.releaseYear ?: "—"} • ${formatDurationSeconds(track.durationSeconds)}",
                            artworkUrl = track.coverUrl,
                            primaryActionLabel = strings["play"],
                            onPrimaryAction = {
                                playerViewModel.playTrack(track, listOf(track) + state.similarTracks)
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
                                        icon = if (isDownloaded) Icons.Rounded.DownloadDone else Icons.Rounded.Download,
                                        label = if (isDownloaded) strings["saved_offline"] else strings["download_track"],
                                        role = IvidsActionRole.POSITIVE,
                                        active = isDownloaded,
                                        onClick = { playerViewModel.downloadTrack(track) }
                                    ),
                                    IvidsActionItem(
                                        icon = if (isLiked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                                        label = strings["like"],
                                        role = IvidsActionRole.DESTRUCTIVE,
                                        active = isLiked,
                                        onClick = { playerViewModel.toggleTrackLike(track) }
                                    )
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

                item(key = "song_context_cards") {
                    SongContextCardsSection(
                        track = track,
                        artist = state.artist,
                        album = state.album,
                        onOpenArtist = { onOpenArtist(track.artistId, track.artist) },
                        onOpenAlbum = {
                            if (track.albumId.isNotBlank()) onOpenAlbum(track.albumId)
                        },
                        modifier = Modifier.padding(horizontal = gutter)
                    )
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

                if (state.similarTracks.isNotEmpty()) {
                    item(key = "similar_header") {
                        Text(
                            text = strings["similar_tracks"],
                            style = MaterialTheme.typography.headlineSmall,
                            color = IvidsColorTokens.ChalkInk,
                            modifier = Modifier.padding(horizontal = gutter)
                        )
                    }
                    itemsIndexed(state.similarTracks, key = { idx, t -> "sim_${idx}_${t.id}" }) { idx, sim ->
                        TrackItem(
                            state = TrackItemState(
                                track = sim,
                                index = idx + 1,
                                isCurrentlyPlaying = playerState.currentTrack?.id == sim.id,
                                isLiked = sim.id in likedIds || sim.isLiked,
                                isDownloaded = sim.id in downloadedIds || sim.isDownloaded
                            ),
                            style = TrackDisplayStyle.LIST,
                            actions = trackActions.forTrack(sim, state.similarTracks)
                        )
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
                    val description = descriptionState.value
                    if (isCompactMobile) {
                        ExpandableOverflowText(
                            text = description,
                            style = MaterialTheme.typography.bodyMedium,
                            color = IvidsColorTokens.SlateMuted,
                            moreLabel = strings["more"],
                            collapsedMaxLines = 3
                        )
                    } else {
                        Text(
                            text = description,
                            style = MaterialTheme.typography.bodyMedium,
                            color = IvidsColorTokens.SlateMuted
                        )
                    }
                }
                AsyncFieldState.Empty -> Unit
            }
        }
    }
}

/**
 * Displays visual navigation cards for the track's artist (with circular photo) and album
 * (with cover artwork) directly below the song description.
 */
@Composable
private fun SongContextCardsSection(
    track: Track,
    artist: Artist?,
    album: Album?,
    onOpenArtist: () -> Unit,
    onOpenAlbum: () -> Unit,
    modifier: Modifier = Modifier
) {
    val strings = LocalStrings.current
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        SongContextCard(
            artworkUrl = artist?.coverUrl.orEmpty(),
            eyebrow = strings["artists"],
            title = artist?.name?.ifBlank { track.artist } ?: track.artist,
            subtitle = artist?.fanCount?.takeIf { it > 0L }?.let { "$it fans" } ?: strings["view_artist"],
            isCircular = true,
            onClick = onOpenArtist
        )

        if (track.album.isNotBlank() || album != null) {
            val albumTitle = album?.title?.ifBlank { track.album } ?: track.album
            val albumCover = album?.coverUrl?.ifBlank { track.coverUrl } ?: track.coverUrl
            val albumYear = album?.releaseYear ?: track.releaseYear
            SongContextCard(
                artworkUrl = albumCover,
                eyebrow = strings["albums"],
                title = albumTitle,
                subtitle = albumYear?.toString() ?: "",
                isCircular = false,
                enabled = track.albumId.isNotBlank(),
                onClick = onOpenAlbum
            )
        }
    }
}

/**
 * Renders a single borderless artist or album navigation row card inside [SongContextCardsSection].
 */
@Composable
private fun SongContextCard(
    artworkUrl: String,
    eyebrow: String,
    title: String,
    subtitle: String,
    isCircular: Boolean,
    onClick: () -> Unit,
    enabled: Boolean = true
) {
    val imageShape = if (isCircular) CircleShape else RoundedCornerShape(10.dp)
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = IvidsColorTokens.GlassSurface,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(enabled = enabled, onClick = onClick)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(52.dp)
                    .clip(imageShape)
                    .background(IvidsColorTokens.RecessedTrough),
                contentAlignment = Alignment.Center
            ) {
                com.kenjigames.ividsmusic.ui.components.IvidsArtworkImage(
                    artworkUrl = artworkUrl,
                    contentDescription = title,
                    loaderSize = 24.dp,
                    fallbackIcon = if (isCircular) Icons.Rounded.Person else Icons.Rounded.Album,
                    fallbackIconSize = 24.dp,
                    modifier = Modifier.fillMaxSize()
                )
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = eyebrow.uppercase(),
                    style = MaterialTheme.typography.labelSmall,
                    color = IvidsColorTokens.PrimaryCyan
                )
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = IvidsColorTokens.ChalkInk,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (subtitle.isNotBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = IvidsColorTokens.SlateMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

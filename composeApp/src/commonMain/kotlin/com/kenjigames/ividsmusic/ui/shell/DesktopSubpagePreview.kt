package com.kenjigames.ividsmusic.ui.shell

import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.kenjigames.ividsmusic.domain.model.Artist
import com.kenjigames.ividsmusic.domain.model.Playlist
import com.kenjigames.ividsmusic.domain.port.LibraryRepository
import com.kenjigames.ividsmusic.ui.components.IvidsActionItem
import com.kenjigames.ividsmusic.ui.components.IvidsActionRole
import com.kenjigames.ividsmusic.ui.components.ToastController
import com.kenjigames.ividsmusic.ui.components.rememberTrackPlaylistModalState
import com.kenjigames.ividsmusic.ui.i18n.LocalStrings
import com.kenjigames.ividsmusic.ui.player.PlayerViewModel
import com.kenjigames.ividsmusic.ui.screens.album.AlbumViewModel
import com.kenjigames.ividsmusic.ui.screens.artist.ArtistViewModel
import com.kenjigames.ividsmusic.ui.screens.playlist.PlaylistDetailViewModel
import com.kenjigames.ividsmusic.ui.screens.song.SongDetailViewModel
import com.kenjigames.ividsmusic.ui.state.AsyncFieldState

@Composable
internal fun QueuePreview(playerViewModel: PlayerViewModel, sidebar: SidebarActions) {
    val liveState by playerViewModel.uiState.collectAsState()
    QueueSidePreview(
        spec = QueuePreviewSpec(LocalStrings.current["queue"], liveState, sidebar.onExpand),
        playerViewModel = playerViewModel,
        onArtworkResolved = sidebar.onArtworkResolved
    )
}

@Composable
internal fun SongPreview(
    viewModel: SongDetailViewModel,
    playerViewModel: PlayerViewModel,
    libraryRepository: LibraryRepository,
    playlists: List<Playlist>,
    likedIds: Set<String>,
    toastController: ToastController,
    onOpenArtist: (String, String) -> Unit,
    onOpenAlbum: (String) -> Unit,
    onOpenLyrics: (String) -> Unit,
    sidebar: SidebarActions
) {
    val strings = LocalStrings.current
    val state by viewModel.uiState.collectAsState()
    val track = state.track
    val playlistModal = rememberTrackPlaylistModalState(playlists, libraryRepository, toastController)
    val artwork = track?.coverUrl
    LaunchedEffect(artwork) { sidebar.onArtworkResolved(artwork) }
    if (state.isLoading) return MediaPreviewSlot(PreviewLoadResult.Loading)
    val item = track ?: return MediaPreviewSlot(PreviewLoadResult.Empty(strings["song_no_track"]))

    val isLiked = item.id in likedIds || item.isLiked
    val metadataLine = buildString {
        if (item.releaseYear != null) append(item.releaseYear)
        if (item.durationSeconds > 0) {
            if (isNotEmpty()) append(" • ")
            append(formatSideDuration(item.durationSeconds))
        }
    }

    MediaPreviewSlot(PreviewLoadResult.Ready(
        MediaPreviewSpec(
            title = item.title,
            eyebrow = strings["song"],
            subtitle = item.artist,
            artworkUrl = item.coverUrl,
            albumLine = item.album,
            onAlbumClick = if (item.albumId.isNotBlank()) ({ onOpenAlbum(item.albumId) }) else null,
            metadataLine = metadataLine,
            onSubtitleClick = { onOpenArtist(item.artistId, item.artist) },
            actions = listOf(
                IvidsActionItem(
                    icon = Icons.Rounded.PlayArrow,
                    label = strings["play"],
                    role = IvidsActionRole.PRIMARY,
                    onClick = { playerViewModel.playTrack(item, listOf(item)) }
                ),
                IvidsActionItem(
                    icon = Icons.AutoMirrored.Rounded.QueueMusic,
                    label = strings["play_next"],
                    onClick = { playerViewModel.enqueueNext(item) }
                ),
                IvidsActionItem(
                    icon = if (isLiked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                    label = strings["like"],
                    role = IvidsActionRole.DESTRUCTIVE,
                    active = isLiked,
                    onClick = { playerViewModel.toggleTrackLike(item) }
                ),
                IvidsActionItem(
                    icon = Icons.AutoMirrored.Rounded.PlaylistAdd,
                    label = strings["add_to_playlist"],
                    onClick = { playlistModal.openPicker(item) }
                ),
                IvidsActionItem(
                    icon = Icons.Rounded.Download,
                    label = strings["download_track"],
                    onClick = { playerViewModel.downloadTrack(item) }
                )
            ),
            descriptionState = state.descriptionState,
            onOpenLyrics = { onOpenLyrics(item.id) },
            onExpand = sidebar.onExpand
        )
    ))
}

@Composable
internal fun AlbumPreview(
    viewModel: AlbumViewModel,
    playerViewModel: PlayerViewModel,
    onOpenArtist: (String, String) -> Unit,
    sidebar: SidebarActions
) {
    val strings = LocalStrings.current
    val state by viewModel.uiState.collectAsState()
    val album = state.album
    val tracks = state.tracks
    val isSaved = state.isSaved
    val artistProfile = state.artistProfile
    LaunchedEffect(tracks.firstOrNull()?.id) { tracks.firstOrNull()?.let(playerViewModel::prewarmTrack) }
    val artwork = album?.coverUrl
    LaunchedEffect(artwork) { sidebar.onArtworkResolved(artwork) }
    if (state.isLoading) return MediaPreviewSlot(PreviewLoadResult.Loading)
    val item = album ?: return MediaPreviewSlot(PreviewLoadResult.Empty(strings["album_no_tracks"]))

    MediaPreviewSlot(PreviewLoadResult.Ready(
        MediaPreviewSpec(
            title = item.title,
            eyebrow = strings["albums"],
            subtitle = item.artist,
            artworkUrl = item.coverUrl,
            metadataLine = item.releaseYear?.toString().orEmpty(),
            onSubtitleClick = { onOpenArtist(item.artistId, item.artist) },
            actions = listOf(
                IvidsActionItem(
                    icon = Icons.Rounded.PlayArrow,
                    label = strings["play_album"],
                    role = IvidsActionRole.PRIMARY,
                    enabled = tracks.isNotEmpty(),
                    onClick = { tracks.firstOrNull()?.let { playerViewModel.playTrack(it, tracks) } }
                ),
                IvidsActionItem(
                    icon = Icons.Rounded.Shuffle,
                    label = strings["shuffle"],
                    enabled = tracks.isNotEmpty(),
                    onClick = { if (tracks.isNotEmpty()) playerViewModel.playQueue(tracks, shuffled = true) }
                ),
                IvidsActionItem(
                    icon = if (isSaved) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
                    label = strings["save_album"],
                    role = IvidsActionRole.POSITIVE,
                    active = isSaved,
                    onClick = { viewModel.toggleSaved() }
                )
            ),
            descriptionState = state.descriptionState,
            albumTracks = tracks,
            bottomArtistCard = artistProfile ?: Artist(id = item.artistId, name = item.artist),
            onOpenArtistCard = onOpenArtist,
            onPlayTrack = { track, queue -> playerViewModel.playTrack(track, queue) },
            onExpand = sidebar.onExpand
        )
    ))
}

@Composable
internal fun ArtistPreview(
    viewModel: ArtistViewModel,
    playerViewModel: PlayerViewModel,
    onOpenAlbum: (String) -> Unit,
    sidebar: SidebarActions
) {
    val strings = LocalStrings.current
    val state by viewModel.uiState.collectAsState()
    val artist = state.artist
    val albums = state.albums
    val topTracks = state.topTracks.take(10)
    val artwork = artist?.coverUrl
    LaunchedEffect(artwork) { sidebar.onArtworkResolved(artwork) }
    if (state.isLoading) return MediaPreviewSlot(PreviewLoadResult.Loading)
    val item = artist ?: return MediaPreviewSlot(PreviewLoadResult.Empty(strings["artist_no_tracks"]))

    MediaPreviewSlot(PreviewLoadResult.Ready(
        MediaPreviewSpec(
            title = item.name,
            eyebrow = strings["view_artist"],
            subtitle = "${item.fanCount} fans • ${albums.size} ${strings["albums"]}",
            artworkUrl = item.coverUrl,
            isCircularArtwork = true,
            actions = listOf(
                IvidsActionItem(
                    icon = Icons.Rounded.PlayArrow,
                    label = strings["play_top_track"],
                    role = IvidsActionRole.PRIMARY,
                    enabled = topTracks.isNotEmpty(),
                    onClick = { topTracks.firstOrNull()?.let { playerViewModel.playTrack(it, topTracks) } }
                ),
                IvidsActionItem(
                    icon = Icons.Rounded.Shuffle,
                    label = strings["shuffle"],
                    enabled = topTracks.isNotEmpty(),
                    onClick = { if (topTracks.isNotEmpty()) playerViewModel.playQueue(topTracks, shuffled = true) }
                )
            ),
            descriptionState = state.descriptionState,
            artistAlbums = albums,
            onOpenAlbumCard = onOpenAlbum,
            artistTopTracks = topTracks,
            onPlayTrack = { track, queue -> playerViewModel.playTrack(track, queue) },
            onExpand = sidebar.onExpand
        )
    ))
}

@Composable
internal fun PlaylistPreview(
    viewModel: PlaylistDetailViewModel,
    playerViewModel: PlayerViewModel,
    sidebar: SidebarActions
) {
    val strings = LocalStrings.current
    val state by viewModel.uiState.collectAsState()
    val playlist = state.playlist
    val leadArtwork = playlist?.tracks?.firstOrNull()?.coverUrl
    val artwork = leadArtwork
    LaunchedEffect(artwork) { sidebar.onArtworkResolved(artwork) }
    val item = playlist ?: return MediaPreviewSlot(PreviewLoadResult.Loading)

    MediaPreviewSlot(PreviewLoadResult.Ready(
        MediaPreviewSpec(
            title = item.title,
            eyebrow = strings["playlists"],
            subtitle = strings.format("tracks_count", "count" to item.tracks.size.toString()),
            artworkUrl = leadArtwork,
            actions = listOf(
                IvidsActionItem(
                    icon = Icons.Rounded.PlayArrow,
                    label = strings["play_all"],
                    role = IvidsActionRole.PRIMARY,
                    enabled = item.tracks.isNotEmpty(),
                    onClick = { if (item.tracks.isNotEmpty()) playerViewModel.playQueue(item.tracks) }
                ),
                IvidsActionItem(
                    icon = Icons.Rounded.Shuffle,
                    label = strings["shuffle"],
                    enabled = item.tracks.isNotEmpty(),
                    onClick = { if (item.tracks.isNotEmpty()) playerViewModel.playQueue(item.tracks, shuffled = true) }
                )
            ),
            descriptionState = item.description.takeIf { it.isNotBlank() }?.let { AsyncFieldState.Ready(it) } ?: AsyncFieldState.Empty,
            onExpand = sidebar.onExpand
        )
    ))
}

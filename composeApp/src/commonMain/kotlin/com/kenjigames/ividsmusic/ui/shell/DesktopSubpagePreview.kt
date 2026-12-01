package com.kenjigames.ividsmusic.ui.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.kenjigames.ividsmusic.domain.model.Album
import com.kenjigames.ividsmusic.domain.model.Artist
import com.kenjigames.ividsmusic.domain.model.MetadataEntityType
import com.kenjigames.ividsmusic.domain.model.Playlist
import com.kenjigames.ividsmusic.domain.model.Track
import com.kenjigames.ividsmusic.domain.model.TrackLyrics
import com.kenjigames.ividsmusic.domain.model.getOrNull
import com.kenjigames.ividsmusic.domain.port.LibraryRepository
import com.kenjigames.ividsmusic.domain.port.MusicDiscoveryRepository
import com.kenjigames.ividsmusic.domain.port.RichMetadataRepository
import com.kenjigames.ividsmusic.ui.components.BlurredArtworkBackdrop
import com.kenjigames.ividsmusic.ui.components.IvidsIconButton
import com.kenjigames.ividsmusic.ui.components.IvidsPrimaryButton
import com.kenjigames.ividsmusic.ui.components.IvidsTonalPill
import com.kenjigames.ividsmusic.ui.components.IvidsVinylLoadingBox
import com.kenjigames.ividsmusic.ui.components.ToastController
import com.kenjigames.ividsmusic.ui.components.rememberTrackPlaylistModalState
import com.kenjigames.ividsmusic.ui.i18n.LocalStrings
import com.kenjigames.ividsmusic.ui.navigation.AppRoute
import com.kenjigames.ividsmusic.ui.player.PlayerViewModel
import com.kenjigames.ividsmusic.ui.screens.settings.SettingsDetailScreen
import com.kenjigames.ividsmusic.ui.screens.settings.SettingsViewModel
import com.kenjigames.ividsmusic.ui.theme.IvidsColorTokens
import com.kenjigames.ividsmusic.ui.theme.IvidsLayoutMetrics
import com.kenjigames.ividsmusic.ui.theme.IvidsTextStyles
import com.kenjigames.ividsmusic.ui.theme.LocalLayoutMetrics
import kotlinx.coroutines.async
import kotlinx.coroutines.launch

/**
 * Floating rounded Hero-style right sidebar card displayed on Desktop/TV for contextual subpages,
 * wrapping [BlurredArtworkBackdrop] across the entire container with 16dp edge margins and 24dp corners.
 */
@Composable
internal fun DesktopFloatingSubpageCard(
    sheetWidth: Dp,
    artworkUrl: String?,
    onBack: () -> Unit,
    onExpand: () -> Unit,
    onClose: () -> Unit,
    content: @Composable () -> Unit
) {
    val strings = LocalStrings.current
    val sideCardMetrics = remember {
        IvidsLayoutMetrics(
            isCompactMobile = true,
            screenHorizontalPadding = 22.dp,
            contentBottomClearance = 44.dp,
            cardWidth = 148.dp,
            showTouchPlayFab = false
        )
    }

    Box(
        modifier = Modifier
            .fillMaxHeight()
            .width(sheetWidth)
            .padding(top = 16.dp, end = 16.dp, bottom = 16.dp)
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = IvidsColorTokens.VinylSurface,
            modifier = Modifier
                .fillMaxSize()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {}
                )
        ) {
            Box(modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(24.dp))) {
                BlurredArtworkBackdrop(
                    artworkUrl = artworkUrl,
                    tintColor = null,
                    scrimAlpha = 0.72f,
                    fallbackColor = IvidsColorTokens.VinylSurface,
                    modifier = Modifier.matchParentSize()
                )
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    Color.Black.copy(alpha = 0.16f),
                                    Color.Black.copy(alpha = 0.68f)
                                )
                            )
                        )
                )

                Column(modifier = Modifier.fillMaxSize()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(60.dp)
                            .padding(start = 16.dp, end = 16.dp, top = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IvidsIconButton(onClick = onBack, size = 40.dp) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = strings["back"],
                                tint = IvidsColorTokens.ChalkInk,
                                modifier = Modifier.size(21.dp)
                            )
                        }
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IvidsIconButton(onClick = onExpand, size = 40.dp) {
                                IvidsExpandChevronsIcon(
                                    expanded = false,
                                    tint = IvidsColorTokens.ChalkInk,
                                    contentDescription = strings["expand"],
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            IvidsIconButton(onClick = onClose, size = 40.dp) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = strings["close"],
                                    tint = IvidsColorTokens.ChalkInk,
                                    modifier = Modifier.size(21.dp)
                                )
                            }
                        }
                    }

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .fadingEdges(top = 16.dp, bottom = 40.dp, horizontal = 12.dp)
                    ) {
                        CompositionLocalProvider(LocalLayoutMetrics provides sideCardMetrics) {
                            content()
                        }
                    }
                }
            }
        }
    }
}

/**
 * Coordinates focused preview loading (title, album/artist context, verified description, and lyrics)
 * inside [DesktopFloatingSubpageCard] for the active Desktop subpage [route].
 */
@Composable
internal fun DesktopSubpagePreviewHost(
    route: AppRoute,
    sheetWidth: Dp,
    discoveryRepository: MusicDiscoveryRepository,
    libraryRepository: LibraryRepository,
    richMetadataRepository: RichMetadataRepository,
    playerViewModel: PlayerViewModel,
    settingsViewModel: SettingsViewModel,
    playlists: List<Playlist>,
    likedIds: Set<String>,
    toastController: ToastController,
    onOpenArtist: (String, String) -> Unit,
    onOpenAlbum: (String) -> Unit,
    onBack: () -> Unit,
    onExpand: () -> Unit,
    onClose: () -> Unit
) {
    val strings = LocalStrings.current
    val languageCode = strings.language.code
    var resolvedArtworkUrl by remember(route) { mutableStateOf<String?>(null) }

    DesktopFloatingSubpageCard(
        sheetWidth = sheetWidth,
        artworkUrl = resolvedArtworkUrl,
        onBack = onBack,
        onExpand = onExpand,
        onClose = onClose
    ) {
        when (route) {
            is AppRoute.SongDetail -> SongSidePreview(
                trackId = route.trackId,
                languageCode = languageCode,
                discoveryRepository = discoveryRepository,
                libraryRepository = libraryRepository,
                richMetadataRepository = richMetadataRepository,
                playerViewModel = playerViewModel,
                playlists = playlists,
                likedIds = likedIds,
                toastController = toastController,
                onArtworkResolved = { resolvedArtworkUrl = it },
                onOpenArtist = onOpenArtist,
                onOpenAlbum = onOpenAlbum,
                onExpand = onExpand
            )

            is AppRoute.AlbumDetail -> AlbumSidePreview(
                albumId = route.albumId,
                languageCode = languageCode,
                discoveryRepository = discoveryRepository,
                libraryRepository = libraryRepository,
                richMetadataRepository = richMetadataRepository,
                playerViewModel = playerViewModel,
                onArtworkResolved = { resolvedArtworkUrl = it },
                onOpenArtist = onOpenArtist,
                onExpand = onExpand
            )

            is AppRoute.ArtistDetail -> ArtistSidePreview(
                artistId = route.artistId,
                artistName = route.artistName,
                languageCode = languageCode,
                discoveryRepository = discoveryRepository,
                richMetadataRepository = richMetadataRepository,
                playerViewModel = playerViewModel,
                onArtworkResolved = { resolvedArtworkUrl = it },
                onExpand = onExpand
            )

            is AppRoute.PlaylistDetail -> PlaylistSidePreview(
                playlistId = route.playlistId,
                libraryRepository = libraryRepository,
                playerViewModel = playerViewModel,
                onArtworkResolved = { resolvedArtworkUrl = it },
                onExpand = onExpand
            )

            is AppRoute.SettingsDetail -> {
                LaunchedEffect(route) { resolvedArtworkUrl = null }
                SettingsDetailScreen(
                    section = route.section,
                    viewModel = settingsViewModel,
                    onNavigateBack = onBack
                )
            }

            else -> Unit
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SongSidePreview(
    trackId: String,
    languageCode: String,
    discoveryRepository: MusicDiscoveryRepository,
    libraryRepository: LibraryRepository,
    richMetadataRepository: RichMetadataRepository,
    playerViewModel: PlayerViewModel,
    playlists: List<Playlist>,
    likedIds: Set<String>,
    toastController: ToastController,
    onArtworkResolved: (String?) -> Unit,
    onOpenArtist: (String, String) -> Unit,
    onOpenAlbum: (String) -> Unit,
    onExpand: () -> Unit
) {
    val strings = LocalStrings.current
    val playlistModal = rememberTrackPlaylistModalState(playlists, libraryRepository, toastController)
    var track by remember(trackId) { mutableStateOf<Track?>(null) }
    var description by remember(trackId) { mutableStateOf<String?>(null) }
    var lyrics by remember(trackId) { mutableStateOf<TrackLyrics?>(null) }
    var isLoadingTrack by remember(trackId) { mutableStateOf(true) }
    var isLoadingLyrics by remember(trackId) { mutableStateOf(true) }

    LaunchedEffect(trackId, languageCode) {
        isLoadingTrack = true
        isLoadingLyrics = true
        onArtworkResolved(null)

        val local = libraryRepository.getTrack(trackId)
        val remote = discoveryRepository.getTrackDetails(trackId).getOrNull()
        val resolved = remote ?: local
        track = resolved
        onArtworkResolved(resolved?.coverUrl)
        isLoadingTrack = false

        if (resolved == null) {
            isLoadingLyrics = false
            return@LaunchedEffect
        }

        val lyricsDeferred = async { richMetadataRepository.getLyrics(resolved).getOrNull() }
        val descDeferred = async {
            richMetadataRepository.getDescription(
                title = resolved.title,
                artistHint = resolved.artist,
                entityType = MetadataEntityType.SONG,
                languageCode = languageCode
            ).getOrNull()
        }
        lyrics = lyricsDeferred.await()
        isLoadingLyrics = false
        description = descDeferred.await()
    }

    if (isLoadingTrack) {
        IvidsVinylLoadingBox(label = strings["loading"])
        return
    }
    val item = track
    if (item == null) {
        Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
            Text(strings["song_no_track"], color = IvidsColorTokens.SlateMuted)
        }
        return
    }

    val isLiked = item.id in likedIds || item.isLiked

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(start = 24.dp, end = 24.dp, top = 16.dp, bottom = 44.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        PreviewArtworkHeader(
            artworkUrl = item.coverUrl,
            eyebrow = strings["song"],
            title = item.title,
            primarySubtitle = item.artist,
            onPrimarySubtitleClick = { onOpenArtist(item.artistId, item.artist) },
            secondaryLine = buildString {
                if (item.album.isNotBlank()) append(item.album)
                if (item.releaseYear != null) {
                    if (isNotEmpty()) append(" • ")
                    append(item.releaseYear)
                }
                if (item.durationSeconds > 0) {
                    if (isNotEmpty()) append(" • ")
                    append(formatSideDuration(item.durationSeconds))
                }
            },
            onSecondaryClick = if (item.albumId.isNotBlank()) ({ onOpenAlbum(item.albumId) }) else null
        )

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            IvidsPrimaryButton(
                onClick = { playerViewModel.playTrack(item, listOf(item)) },
                contentPadding = PaddingValues(horizontal = 18.dp, vertical = 10.dp)
            ) {
                Icon(Icons.Rounded.PlayArrow, null, tint = IvidsColorTokens.ObsidianStage, modifier = Modifier.size(18.dp))
                Text(strings["play"], style = MaterialTheme.typography.labelLarge, color = IvidsColorTokens.ObsidianStage)
            }
            IvidsTonalPill(
                onClick = { playerViewModel.enqueueNext(item) },
                baseColor = Color(0x28FFFFFF)
            ) {
                Icon(Icons.AutoMirrored.Rounded.QueueMusic, null, tint = IvidsColorTokens.ChalkInk, modifier = Modifier.size(16.dp))
                Text(strings["play_next"], style = MaterialTheme.typography.labelLarge, color = IvidsColorTokens.ChalkInk)
            }
            IvidsIconButton(
                onClick = { playerViewModel.toggleTrackLike(item) },
                size = 38.dp
            ) {
                Icon(
                    imageVector = if (isLiked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                    contentDescription = strings["like"],
                    tint = if (isLiked) IvidsColorTokens.DangerCoral else IvidsColorTokens.ChalkInk,
                    modifier = Modifier.size(18.dp)
                )
            }
            IvidsIconButton(
                onClick = { playlistModal.openPicker(item) },
                size = 38.dp
            ) {
                Icon(Icons.AutoMirrored.Rounded.PlaylistAdd, strings["add_to_playlist"], tint = IvidsColorTokens.ChalkInk, modifier = Modifier.size(18.dp))
            }
            IvidsIconButton(
                onClick = { playerViewModel.downloadTrack(item) },
                size = 38.dp
            ) {
                Icon(Icons.Rounded.Download, strings["download_track"], tint = IvidsColorTokens.ChalkInk, modifier = Modifier.size(18.dp))
            }
        }

        if (!description.isNullOrBlank()) {
            PreviewTextSection(
                title = strings["description"],
                body = description.orEmpty()
            )
        }

        LyricsPreviewSection(
            trackId = item.id,
            lyrics = lyrics,
            isLoading = isLoadingLyrics,
            playerViewModel = playerViewModel
        )

        OpenFullPageFooterButton(onExpand = onExpand)
    }
}

@Composable
private fun AlbumSidePreview(
    albumId: String,
    languageCode: String,
    discoveryRepository: MusicDiscoveryRepository,
    libraryRepository: LibraryRepository,
    richMetadataRepository: RichMetadataRepository,
    playerViewModel: PlayerViewModel,
    onArtworkResolved: (String?) -> Unit,
    onOpenArtist: (String, String) -> Unit,
    onExpand: () -> Unit
) {
    val strings = LocalStrings.current
    val scope = rememberCoroutineScope()
    var album by remember(albumId) { mutableStateOf<Album?>(null) }
    var tracks by remember(albumId) { mutableStateOf<List<Track>>(emptyList()) }
    var description by remember(albumId) { mutableStateOf<String?>(null) }
    var isLoading by remember(albumId) { mutableStateOf(true) }
    val savedAlbums by libraryRepository.observeSavedAlbums().collectAsState(initial = emptyList())
    val isSaved = savedAlbums.any { it.id == albumId }

    LaunchedEffect(albumId, languageCode) {
        isLoading = true
        onArtworkResolved(null)
        val details = discoveryRepository.getAlbumDetails(albumId).getOrNull()
        album = details?.album
        tracks = details?.tracks.orEmpty()
        onArtworkResolved(details?.album?.coverUrl)
        tracks.firstOrNull()?.let { playerViewModel.prewarmTrack(it) }
        isLoading = false

        val loadedAlbum = details?.album ?: return@LaunchedEffect
        description = richMetadataRepository.getDescription(
            title = loadedAlbum.title,
            artistHint = loadedAlbum.artist,
            entityType = MetadataEntityType.ALBUM,
            languageCode = languageCode
        ).getOrNull()
    }

    if (isLoading) {
        IvidsVinylLoadingBox(label = strings["loading"])
        return
    }
    val item = album ?: return

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(start = 24.dp, end = 24.dp, top = 16.dp, bottom = 44.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        PreviewArtworkHeader(
            artworkUrl = item.coverUrl,
            eyebrow = strings["albums"],
            title = item.title,
            primarySubtitle = item.artist,
            onPrimarySubtitleClick = { onOpenArtist(item.artistId, item.artist) },
            secondaryLine = "${item.releaseYear ?: "—"} • ${tracks.size} ${strings["songs"]}"
        )

        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IvidsPrimaryButton(
                onClick = { tracks.firstOrNull()?.let { playerViewModel.playTrack(it, tracks) } },
                enabled = tracks.isNotEmpty(),
                contentPadding = PaddingValues(horizontal = 18.dp, vertical = 10.dp)
            ) {
                Icon(Icons.Rounded.PlayArrow, null, tint = IvidsColorTokens.ObsidianStage, modifier = Modifier.size(18.dp))
                Text(strings["play_album"], style = MaterialTheme.typography.labelLarge, color = IvidsColorTokens.ObsidianStage)
            }
            IvidsTonalPill(
                onClick = { if (tracks.isNotEmpty()) playerViewModel.playQueue(tracks, shuffled = true) },
                enabled = tracks.isNotEmpty(),
                baseColor = Color(0x28FFFFFF)
            ) {
                Icon(Icons.Rounded.Shuffle, null, tint = IvidsColorTokens.ChalkInk, modifier = Modifier.size(16.dp))
                Text(strings["shuffle"], style = MaterialTheme.typography.labelLarge, color = IvidsColorTokens.ChalkInk)
            }
            IvidsIconButton(
                onClick = { scope.launch { libraryRepository.setAlbumSaved(item, !isSaved) } },
                size = 38.dp
            ) {
                Icon(
                    imageVector = if (isSaved) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
                    contentDescription = strings["save_album"],
                    tint = if (isSaved) IvidsColorTokens.PrimaryCyan else IvidsColorTokens.ChalkInk,
                    modifier = Modifier.size(18.dp)
                )
            }
        }

        if (!description.isNullOrBlank()) {
            PreviewTextSection(
                title = strings["description"],
                body = description.orEmpty()
            )
        }

        OpenFullPageFooterButton(onExpand = onExpand)
    }
}

@Composable
private fun ArtistSidePreview(
    artistId: String,
    artistName: String,
    languageCode: String,
    discoveryRepository: MusicDiscoveryRepository,
    richMetadataRepository: RichMetadataRepository,
    playerViewModel: PlayerViewModel,
    onArtworkResolved: (String?) -> Unit,
    onExpand: () -> Unit
) {
    val strings = LocalStrings.current
    var artist by remember(artistId, artistName) { mutableStateOf<Artist?>(null) }
    var topTracks by remember(artistId, artistName) { mutableStateOf<List<Track>>(emptyList()) }
    var albumCount by remember(artistId, artistName) { mutableStateOf(0) }
    var description by remember(artistId, artistName) { mutableStateOf<String?>(null) }
    var isLoading by remember(artistId, artistName) { mutableStateOf(true) }

    LaunchedEffect(artistId, artistName, languageCode) {
        isLoading = true
        onArtworkResolved(null)
        val details = discoveryRepository.getArtistDetails(artistId, artistName).getOrNull()
        artist = details?.artist
        topTracks = details?.topTracks.orEmpty()
        albumCount = details?.albums?.size ?: 0
        onArtworkResolved(details?.artist?.coverUrl)
        isLoading = false

        val queryName = details?.artist?.name?.ifBlank { artistName } ?: artistName
        description = richMetadataRepository.getDescription(
            title = queryName,
            entityType = MetadataEntityType.ARTIST,
            languageCode = languageCode
        ).getOrNull()
    }

    if (isLoading) {
        IvidsVinylLoadingBox(label = strings["loading"])
        return
    }
    val item = artist ?: return

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(start = 24.dp, end = 24.dp, top = 16.dp, bottom = 44.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        PreviewArtworkHeader(
            artworkUrl = item.coverUrl,
            eyebrow = strings["view_artist"],
            title = item.name,
            primarySubtitle = "${item.fanCount} fans • $albumCount ${strings["albums"]}",
            isCircularArtwork = true
        )

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            IvidsPrimaryButton(
                onClick = { topTracks.firstOrNull()?.let { playerViewModel.playTrack(it, topTracks) } },
                enabled = topTracks.isNotEmpty(),
                contentPadding = PaddingValues(horizontal = 18.dp, vertical = 10.dp)
            ) {
                Icon(Icons.Rounded.PlayArrow, null, tint = IvidsColorTokens.ObsidianStage, modifier = Modifier.size(18.dp))
                Text(strings["play_top_track"], style = MaterialTheme.typography.labelLarge, color = IvidsColorTokens.ObsidianStage)
            }
            IvidsTonalPill(
                onClick = { if (topTracks.isNotEmpty()) playerViewModel.playQueue(topTracks, shuffled = true) },
                enabled = topTracks.isNotEmpty(),
                baseColor = Color(0x28FFFFFF)
            ) {
                Icon(Icons.Rounded.Shuffle, null, tint = IvidsColorTokens.ChalkInk, modifier = Modifier.size(16.dp))
                Text(strings["shuffle"], style = MaterialTheme.typography.labelLarge, color = IvidsColorTokens.ChalkInk)
            }
        }

        if (!description.isNullOrBlank()) {
            PreviewTextSection(
                title = strings["description"],
                body = description.orEmpty()
            )
        }

        OpenFullPageFooterButton(onExpand = onExpand)
    }
}

@Composable
private fun PlaylistSidePreview(
    playlistId: Long,
    libraryRepository: LibraryRepository,
    playerViewModel: PlayerViewModel,
    onArtworkResolved: (String?) -> Unit,
    onExpand: () -> Unit
) {
    val strings = LocalStrings.current
    val playlist by libraryRepository.observePlaylist(playlistId).collectAsState(initial = null)
    val leadArtwork = playlist?.tracks?.firstOrNull()?.coverUrl

    LaunchedEffect(leadArtwork) {
        onArtworkResolved(leadArtwork)
    }

    val item = playlist
    if (item == null) {
        IvidsVinylLoadingBox(label = strings["loading"])
        return
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(start = 24.dp, end = 24.dp, top = 16.dp, bottom = 44.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        PreviewArtworkHeader(
            artworkUrl = leadArtwork,
            eyebrow = strings["playlists"],
            title = item.title,
            primarySubtitle = strings.format("tracks_count", "count" to item.tracks.size.toString())
        )

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            IvidsPrimaryButton(
                onClick = { if (item.tracks.isNotEmpty()) playerViewModel.playQueue(item.tracks) },
                enabled = item.tracks.isNotEmpty(),
                contentPadding = PaddingValues(horizontal = 18.dp, vertical = 10.dp)
            ) {
                Icon(Icons.Rounded.PlayArrow, null, tint = IvidsColorTokens.ObsidianStage, modifier = Modifier.size(18.dp))
                Text(strings["play_all"], style = MaterialTheme.typography.labelLarge, color = IvidsColorTokens.ObsidianStage)
            }
            IvidsTonalPill(
                onClick = { if (item.tracks.isNotEmpty()) playerViewModel.playQueue(item.tracks, shuffled = true) },
                enabled = item.tracks.isNotEmpty(),
                baseColor = Color(0x28FFFFFF)
            ) {
                Icon(Icons.Rounded.Shuffle, null, tint = IvidsColorTokens.ChalkInk, modifier = Modifier.size(16.dp))
                Text(strings["shuffle"], style = MaterialTheme.typography.labelLarge, color = IvidsColorTokens.ChalkInk)
            }
        }

        if (item.description.isNotBlank()) {
            PreviewTextSection(
                title = strings["description"],
                body = item.description
            )
        }

        OpenFullPageFooterButton(onExpand = onExpand)
    }
}

/**
 * Renders the centered artwork, eyebrow tag, title, and clickable artist/album links at the top of a preview card.
 */
@Composable
private fun PreviewArtworkHeader(
    artworkUrl: String?,
    eyebrow: String,
    title: String,
    primarySubtitle: String,
    onPrimarySubtitleClick: (() -> Unit)? = null,
    secondaryLine: String = "",
    onSecondaryClick: (() -> Unit)? = null,
    isCircularArtwork: Boolean = false
) {
    val shape = if (isCircularArtwork) CircleShape else RoundedCornerShape(16.dp)
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(
            modifier = Modifier
                .size(156.dp)
                .clip(shape)
                .background(IvidsColorTokens.RecessedTrough),
            contentAlignment = Alignment.Center
        ) {
            if (!artworkUrl.isNullOrBlank()) {
                AsyncImage(
                    model = artworkUrl,
                    contentDescription = title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Icon(
                    imageVector = if (isCircularArtwork) Icons.Rounded.Person else Icons.Rounded.MusicNote,
                    contentDescription = null,
                    tint = IvidsColorTokens.SlateMuted,
                    modifier = Modifier.size(44.dp)
                )
            }
        }
        if (eyebrow.isNotBlank()) {
            Text(
                text = eyebrow.uppercase(),
                style = MaterialTheme.typography.labelSmall,
                color = IvidsColorTokens.PrimaryCyan
            )
        }
        Text(
            text = title,
            style = MaterialTheme.typography.headlineSmall,
            color = IvidsColorTokens.ChalkInk,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        if (primarySubtitle.isNotBlank()) {
            Text(
                text = primarySubtitle,
                style = MaterialTheme.typography.titleSmall,
                color = IvidsColorTokens.SlateMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = if (onPrimarySubtitleClick != null) {
                    Modifier.pointerHoverIcon(PointerIcon.Hand).clickable(onClick = onPrimarySubtitleClick)
                } else {
                    Modifier
                }
            )
        }
        if (secondaryLine.isNotBlank()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = if (onSecondaryClick != null) {
                    Modifier.pointerHoverIcon(PointerIcon.Hand).clickable(onClick = onSecondaryClick)
                } else {
                    Modifier
                }
            ) {
                if (onSecondaryClick != null) {
                    Icon(Icons.Rounded.Album, null, tint = IvidsColorTokens.SlateMuted, modifier = Modifier.size(14.dp))
                }
                Text(
                    text = secondaryLine,
                    style = IvidsTextStyles.tabularBadge(),
                    color = IvidsColorTokens.SlateMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/**
 * Renders a concise editorial description section inside the floating side card.
 */
@Composable
private fun PreviewTextSection(title: String, body: String) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            color = IvidsColorTokens.ChalkInk
        )
        Text(
            text = body,
            style = MaterialTheme.typography.bodyMedium,
            color = IvidsColorTokens.SlateMuted
        )
    }
}

/**
 * Renders plain or time-synced lyrics inside the Song side card with live active-line highlighting.
 */
@Composable
private fun LyricsPreviewSection(
    trackId: String,
    lyrics: TrackLyrics?,
    isLoading: Boolean,
    playerViewModel: PlayerViewModel
) {
    val strings = LocalStrings.current
    val livePlayer by playerViewModel.uiState.collectAsState()
    val isActivelyPlaying = livePlayer.currentTrack?.id == trackId
    val positionMs = livePlayer.positionMs
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(Icons.Rounded.Lyrics, null, tint = IvidsColorTokens.PrimaryCyan, modifier = Modifier.size(16.dp))
            Text(
                text = strings["lyrics"],
                style = MaterialTheme.typography.titleSmall,
                color = IvidsColorTokens.ChalkInk
            )
        }

        when {
            isLoading -> Text(
                text = strings["lyrics_loading"],
                style = MaterialTheme.typography.bodyMedium,
                color = IvidsColorTokens.SlateMuted
            )
            lyrics == null -> Text(
                text = strings["lyrics_unavailable"],
                style = MaterialTheme.typography.bodyMedium,
                color = IvidsColorTokens.SlateSubtle
            )
            lyrics.isInstrumental -> Text(
                text = strings["lyrics_instrumental"],
                style = MaterialTheme.typography.bodyMedium,
                color = IvidsColorTokens.SlateMuted
            )
            lyrics.syncedLines.isNotEmpty() -> {
                val activeIdx = if (isActivelyPlaying) {
                    lyrics.syncedLines.indexOfLast { it.timeMs <= positionMs }
                } else {
                    -1
                }
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    lyrics.syncedLines.forEachIndexed { idx, line ->
                        val isActive = idx == activeIdx
                        Text(
                            text = line.text,
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Normal
                            ),
                            color = if (isActive) IvidsColorTokens.PrimaryCyan else IvidsColorTokens.ChalkInk.copy(alpha = 0.85f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(6.dp))
                                .then(
                                    if (isActivelyPlaying) {
                                        Modifier.pointerHoverIcon(PointerIcon.Hand).clickable { playerViewModel.seekTo(line.timeMs) }
                                    } else {
                                        Modifier
                                    }
                                )
                                .padding(vertical = 2.dp)
                        )
                    }
                }
            }
            else -> Text(
                text = lyrics.plainText,
                style = MaterialTheme.typography.bodyMedium,
                color = IvidsColorTokens.ChalkInk.copy(alpha = 0.88f)
            )
        }
    }
}

/**
 * Action footer inside the floating side card letting the user expand to the full detail page.
 */
@Composable
private fun OpenFullPageFooterButton(onExpand: () -> Unit) {
    val strings = LocalStrings.current
    Spacer(modifier = Modifier.height(4.dp))
    IvidsTonalPill(
        onClick = onExpand,
        baseColor = Color(0x24FFFFFF),
        modifier = Modifier.fillMaxWidth()
    ) {
        IvidsExpandChevronsIcon(
            expanded = false,
            tint = IvidsColorTokens.ChalkInk,
            contentDescription = strings["open_full_page"],
            modifier = Modifier.size(16.dp)
        )
        Text(
            text = strings["open_full_page"],
            style = MaterialTheme.typography.labelLarge,
            color = IvidsColorTokens.ChalkInk
        )
    }
    Spacer(modifier = Modifier.height(8.dp))
}

/**
 * Applies smooth alpha-masked fade zones around all four edges of the viewport using
 * [BlendMode.DstIn] so scrolled text dissolves cleanly into the backdrop layer underneath.
 */
private fun Modifier.fadingEdges(
    top: Dp = 16.dp,
    bottom: Dp = 40.dp,
    horizontal: Dp = 12.dp
): Modifier = this
    .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
    .drawWithContent {
        drawContent()
        if (size.width <= 0f || size.height <= 0f) return@drawWithContent

        val topFraction = (top.toPx() / size.height).coerceIn(0f, 0.35f)
        val bottomFraction = (bottom.toPx() / size.height).coerceIn(0f, 0.35f)
        if (topFraction > 0f || bottomFraction > 0f) {
            drawRect(
                brush = Brush.verticalGradient(
                    0f to Color.Transparent,
                    topFraction to Color.Black,
                    (1f - bottomFraction) to Color.Black,
                    1f to Color.Transparent
                ),
                blendMode = BlendMode.DstIn
            )
        }

        val sideFraction = (horizontal.toPx() / size.width).coerceIn(0f, 0.2f)
        if (sideFraction > 0f) {
            drawRect(
                brush = Brush.horizontalGradient(
                    0f to Color.Transparent,
                    sideFraction to Color.Black,
                    (1f - sideFraction) to Color.Black,
                    1f to Color.Transparent
                ),
                blendMode = BlendMode.DstIn
            )
        }
    }

/**
 * Formats integer seconds into `m:ss` for side-card track duration badges.
 */
private fun formatSideDuration(seconds: Int): String {
    val mins = (seconds / 60).coerceAtLeast(0)
    val secs = (seconds % 60).coerceAtLeast(0)
    return "$mins:${secs.toString().padStart(2, '0')}"
}

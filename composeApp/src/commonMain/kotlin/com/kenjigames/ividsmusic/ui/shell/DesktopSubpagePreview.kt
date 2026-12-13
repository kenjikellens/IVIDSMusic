package com.kenjigames.ividsmusic.ui.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import com.kenjigames.ividsmusic.ui.theme.tvFocusGroup
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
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
import com.kenjigames.ividsmusic.ui.components.IvidsActionBar
import com.kenjigames.ividsmusic.ui.components.IvidsActionItem
import com.kenjigames.ividsmusic.ui.components.IvidsActionRole
import com.kenjigames.ividsmusic.ui.components.IvidsExpandChevronsIcon
import com.kenjigames.ividsmusic.ui.components.IvidsIconButton
import com.kenjigames.ividsmusic.ui.components.IvidsLoaderLayout
import com.kenjigames.ividsmusic.ui.components.IvidsLoaderStyle
import com.kenjigames.ividsmusic.ui.components.IvidsLoadingIndicator
import com.kenjigames.ividsmusic.ui.components.IvidsTonalPill
import com.kenjigames.ividsmusic.ui.components.IvidsArtworkImage
import com.kenjigames.ividsmusic.ui.components.ToastController
import com.kenjigames.ividsmusic.ui.components.rememberTrackPlaylistModalState
import com.kenjigames.ividsmusic.ui.i18n.LocalStrings
import com.kenjigames.ividsmusic.ui.navigation.AppRoute
import com.kenjigames.ividsmusic.ui.player.PlayerUiState
import com.kenjigames.ividsmusic.ui.player.PlayerViewModel
import com.kenjigames.ividsmusic.ui.screens.queue.QueueContentPanel
import com.kenjigames.ividsmusic.ui.screens.settings.SettingsDetailScreen
import com.kenjigames.ividsmusic.ui.screens.settings.SettingsViewModel
import com.kenjigames.ividsmusic.ui.state.AsyncFieldLoader
import com.kenjigames.ividsmusic.ui.state.AsyncFieldState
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
@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun DesktopFloatingSubpageCard(
    sheetWidth: Dp,
    artworkUrl: String?,
    onBack: () -> Unit,
    onExpand: () -> Unit,
    onClose: () -> Unit,
    content: @Composable () -> Unit
) {
    val cardFocusRequester = remember { FocusRequester() }
    val hostIsTv = LocalLayoutMetrics.current.isTvMode
    LaunchedEffect(Unit) {
        runCatching { cardFocusRequester.requestFocus() }
    }
    val sideCardMetrics = remember(hostIsTv) {
        IvidsLayoutMetrics(
            isCompactMobile = true,
            isTvMode = hostIsTv,
            screenHorizontalPadding = 22.dp,
            contentBottomClearance = 44.dp,
            cardWidth = if (hostIsTv) 164.dp else 148.dp,
            showTouchPlayFab = false,
            useDesktopPointerStyle = !hostIsTv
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
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(RoundedCornerShape(24.dp))
                    .focusRequester(cardFocusRequester)
                    .tvFocusGroup(isTvMode = hostIsTv)
            ) {
                BlurredArtworkBackdrop(
                    artworkUrl = artworkUrl,
                    tintColor = null,
                    scrimAlpha = 0.62f,
                    fallbackColor = IvidsColorTokens.VinylSurface,
                    modifier = Modifier.matchParentSize()
                )
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    Color.White.copy(alpha = 0.05f),
                                    Color.Transparent
                                )
                            )
                        )
                )

                Column(modifier = Modifier.fillMaxSize()) {
                    DesktopSubpageHeaderBar(
                        onBack = onBack,
                        onExpand = onExpand,
                        onClose = onClose,
                        horizontalPadding = 16.dp,
                        topPadding = 6.dp
                    )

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
    playerState: PlayerUiState,
    playerViewModel: PlayerViewModel,
    settingsViewModel: SettingsViewModel,
    tasteQuizViewModel: com.kenjigames.ividsmusic.ui.screens.recommended.TasteQuizViewModel? = null,
    onTasteQuizCompleted: (Int) -> Unit = {},
    playlists: List<Playlist>,
    likedIds: Set<String>,
    toastController: ToastController,
    onOpenArtist: (String, String) -> Unit,
    onOpenAlbum: (String) -> Unit,
    onOpenLyrics: (String, Boolean) -> Unit = { _, _ -> },
    onBack: () -> Unit,
    onExpand: () -> Unit,
    onClose: () -> Unit
) {
    val strings = LocalStrings.current
    val languageCode = strings.language.code
    val livePlayerState by playerViewModel.uiState.collectAsState()
    var resolvedArtworkUrl by remember(route) { mutableStateOf<String?>(null) }

    DesktopFloatingSubpageCard(
        sheetWidth = sheetWidth,
        artworkUrl = resolvedArtworkUrl,
        onBack = onBack,
        onExpand = onExpand,
        onClose = onClose
    ) {
        when (route) {
            is AppRoute.SongDetail -> MediaPreviewSlot(
                result = rememberSongPreviewSpec(
                    trackId = route.trackId,
                    languageCode = languageCode,
                    discoveryRepository = discoveryRepository,
                    libraryRepository = libraryRepository,
                    richMetadataRepository = richMetadataRepository,
                    playerState = livePlayerState,
                    playerViewModel = playerViewModel,
                    playlists = playlists,
                    likedIds = likedIds,
                    toastController = toastController,
                    onArtworkResolved = { resolvedArtworkUrl = it },
                    onOpenArtist = onOpenArtist,
                    onOpenAlbum = onOpenAlbum,
                    onOpenLyrics = { id -> onOpenLyrics(id, true) },
                    onExpand = onExpand
                )
            )

            is AppRoute.AlbumDetail -> MediaPreviewSlot(
                result = rememberAlbumPreviewSpec(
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
            )

            is AppRoute.ArtistDetail -> MediaPreviewSlot(
                result = rememberArtistPreviewSpec(
                    artistId = route.artistId,
                    artistName = route.artistName,
                    languageCode = languageCode,
                    discoveryRepository = discoveryRepository,
                    richMetadataRepository = richMetadataRepository,
                    playerViewModel = playerViewModel,
                    onArtworkResolved = { resolvedArtworkUrl = it },
                    onOpenArtist = onOpenArtist,
                    onOpenAlbum = onOpenAlbum,
                    onExpand = onExpand
                )
            )

            is AppRoute.PlaylistDetail -> MediaPreviewSlot(
                result = rememberPlaylistPreviewSpec(
                    playlistId = route.playlistId,
                    libraryRepository = libraryRepository,
                    playerViewModel = playerViewModel,
                    onArtworkResolved = { resolvedArtworkUrl = it },
                    onExpand = onExpand
                )
            )

            is AppRoute.SettingsDetail -> {
                LaunchedEffect(route) { resolvedArtworkUrl = null }
                SettingsDetailScreen(
                    section = route.section,
                    viewModel = settingsViewModel,
                    onNavigateBack = onBack
                )
            }

            is AppRoute.Queue -> QueueSidePreview(
                spec = QueuePreviewSpec(
                    title = strings["queue"],
                    playerState = livePlayerState,
                    onExpand = onExpand
                ),
                playerViewModel = playerViewModel,
                onArtworkResolved = { resolvedArtworkUrl = it }
            )

            is AppRoute.TasteQuiz -> {
                if (tasteQuizViewModel != null) {
                    val quizPage = remember(tasteQuizViewModel, playerViewModel, onTasteQuizCompleted) {
                        com.kenjigames.ividsmusic.ui.screens.recommended.TasteQuizPage(
                            viewModel = tasteQuizViewModel,
                            playerViewModel = playerViewModel,
                            onArtworkResolved = { resolvedArtworkUrl = it },
                            onCompleted = onTasteQuizCompleted
                        )
                    }
                    quizPage.Render(isSidebar = true, modifier = Modifier)
                }
            }

            is AppRoute.Lyrics -> {
                val lyricsPage = remember(route.trackId, playerViewModel) {
                    com.kenjigames.ividsmusic.ui.screens.lyrics.LyricsPage(
                        trackId = route.trackId,
                        discoveryRepository = discoveryRepository,
                        libraryRepository = libraryRepository,
                        richMetadataRepository = richMetadataRepository,
                        playerViewModel = playerViewModel,
                        onArtworkResolved = { resolvedArtworkUrl = it }
                    )
                }
                lyricsPage.Render(isSidebar = true, modifier = Modifier)
            }

            else -> Unit
        }
    }
}

/**
 * Contract for contextual subpage preview models rendered inside [DesktopFloatingSubpageCard].
 */
private sealed interface SubpagePreviewSpec {
    val title: String

    /**
     * Returns whether this preview can expand into a full-screen detail route.
     */
    fun supportsExpand(): Boolean
}

/**
 * Immutable UI specification for a media entity preview (song, album, artist, or playlist)
 * rendered by [MediaSidePreview].
 */
@Immutable
private data class MediaPreviewSpec(
    override val title: String,
    val eyebrow: String = "",
    val subtitle: String = "",
    val artworkUrl: String? = null,
    val isCircularArtwork: Boolean = false,
    val albumLine: String = "",
    val onAlbumClick: (() -> Unit)? = null,
    val metadataLine: String = "",
    val onSubtitleClick: (() -> Unit)? = null,
    val onMetadataClick: (() -> Unit)? = null,
    val actions: List<IvidsActionItem> = emptyList(),
    val descriptionState: AsyncFieldState<String> = AsyncFieldState.Empty,
    val onOpenLyrics: (() -> Unit)? = null,
    val albumTracks: List<Track> = emptyList(),
    val bottomArtistCard: Artist? = null,
    val onOpenArtistCard: ((String, String) -> Unit)? = null,
    val artistAlbums: List<Album> = emptyList(),
    val onOpenAlbumCard: ((String) -> Unit)? = null,
    val artistTopTracks: List<Track> = emptyList(),
    val onPlayTrack: ((Track, List<Track>) -> Unit)? = null,
    val onExpand: () -> Unit
) : SubpagePreviewSpec {
    /**
     * Media previews always support expanding into their full-screen detail route.
     */
    override fun supportsExpand(): Boolean = true
}

/**
 * Immutable UI specification for the live playback queue preview rendered by [QueueSidePreview].
 */
@Immutable
private data class QueuePreviewSpec(
    override val title: String,
    val playerState: PlayerUiState,
    val onExpand: () -> Unit
) : SubpagePreviewSpec {
    /**
     * Queue previews always support expanding into the full-screen [QueueScreen].
     */
    override fun supportsExpand(): Boolean = true
}

/**
 * Represents the asynchronous loading state of a [MediaPreviewSpec] builder helper.
 */
private sealed interface PreviewLoadResult {
    /**
     * Indicates that entity metadata is still loading.
     */
    data object Loading : PreviewLoadResult

    /**
     * Indicates that no entity could be resolved, displaying [message].
     */
    data class Empty(val message: String) : PreviewLoadResult

    /**
     * Indicates that [spec] is ready to render via [MediaSidePreview].
     */
    data class Ready(val spec: MediaPreviewSpec) : PreviewLoadResult
}

/**
 * Renders loading, empty, or [MediaSidePreview] states for a [PreviewLoadResult].
 */
@Composable
private fun MediaPreviewSlot(result: PreviewLoadResult) {
    val strings = LocalStrings.current
    when (result) {
        PreviewLoadResult.Loading -> IvidsLoadingIndicator(
            style = IvidsLoaderStyle.Spinner(
                size = 36.dp,
                color = IvidsColorTokens.PrimaryCyan
            ),
            label = strings["loading"]
        )
        is PreviewLoadResult.Empty -> {
            Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                Text(result.message, color = IvidsColorTokens.SlateMuted)
            }
        }
        is PreviewLoadResult.Ready -> MediaSidePreview(spec = result.spec)
    }
}

/**
 * Loads track metadata, description, and lyrics for [trackId] and returns a [PreviewLoadResult]
 * containing a [MediaPreviewSpec] when ready.
 */
@Composable
private fun rememberSongPreviewSpec(
    trackId: String,
    languageCode: String,
    discoveryRepository: MusicDiscoveryRepository,
    libraryRepository: LibraryRepository,
    richMetadataRepository: RichMetadataRepository,
    playerState: PlayerUiState,
    playerViewModel: PlayerViewModel,
    playlists: List<Playlist>,
    likedIds: Set<String>,
    toastController: ToastController,
    onArtworkResolved: (String?) -> Unit,
    onOpenArtist: (String, String) -> Unit,
    onOpenAlbum: (String) -> Unit,
    onOpenLyrics: (String) -> Unit,
    onExpand: () -> Unit
): PreviewLoadResult {
    val strings = LocalStrings.current
    val playlistModal = rememberTrackPlaylistModalState(playlists, libraryRepository, toastController)
    val initialSeed = remember(trackId, playerState.currentTrack?.id, playerState.queue.size) {
        playerState.currentTrack?.takeIf { it.id == trackId }
            ?: playerState.queue.firstOrNull { it.id == trackId }
            ?: discoveryRepository.findCachedTrack(trackId)
    }
    var track by remember(trackId) { mutableStateOf<Track?>(initialSeed) }
    var descriptionState by remember(trackId) { mutableStateOf<AsyncFieldState<String>>(AsyncFieldState.Empty) }
    var isLoadingTrack by remember(trackId) { mutableStateOf(initialSeed == null) }

    LaunchedEffect(trackId, languageCode) {
        val currentSeed = initialSeed ?: libraryRepository.getTrack(trackId)
        if (currentSeed != null) {
            track = currentSeed
            onArtworkResolved(currentSeed.coverUrl)
            isLoadingTrack = false
            descriptionState = AsyncFieldState.Loading
            coroutineScope {
                launch {
                    descriptionState = AsyncFieldLoader.loadText {
                        richMetadataRepository.getDescription(
                            title = currentSeed.title,
                            artistHint = currentSeed.artist,
                            entityType = MetadataEntityType.SONG,
                            languageCode = languageCode
                        ).getOrNull()
                    }
                }
                launch {
                    val remote = discoveryRepository.getTrackDetails(trackId).getOrNull()
                    if (remote != null) {
                        track = remote
                        onArtworkResolved(remote.coverUrl)
                    }
                }
            }
            return@LaunchedEffect
        }

        isLoadingTrack = true
        descriptionState = AsyncFieldState.Loading
        onArtworkResolved(null)

        val resolved = discoveryRepository.getTrackDetails(trackId).getOrNull()
        track = resolved
        onArtworkResolved(resolved?.coverUrl)
        isLoadingTrack = false

        if (resolved == null) {
            descriptionState = AsyncFieldState.Empty
            return@LaunchedEffect
        }

        descriptionState = AsyncFieldLoader.loadText {
            richMetadataRepository.getDescription(
                title = resolved.title,
                artistHint = resolved.artist,
                entityType = MetadataEntityType.SONG,
                languageCode = languageCode
            ).getOrNull()
        }
    }

    if (isLoadingTrack) return PreviewLoadResult.Loading
    val item = track ?: return PreviewLoadResult.Empty(strings["song_no_track"])

    val isLiked = item.id in likedIds || item.isLiked
    val isActivelyPlaying = playerState.currentTrack?.id == item.id
    val metadataLine = buildString {
        if (item.releaseYear != null) append(item.releaseYear)
        if (item.durationSeconds > 0) {
            if (isNotEmpty()) append(" • ")
            append(formatSideDuration(item.durationSeconds))
        }
    }

    return PreviewLoadResult.Ready(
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
            descriptionState = descriptionState,
            onOpenLyrics = { onOpenLyrics(item.id) },
            onExpand = onExpand
        )
    )
}

/**
 * Loads album metadata, track list, and editorial description for [albumId] and returns a
 * [PreviewLoadResult] containing a [MediaPreviewSpec] when ready.
 */
@Composable
private fun rememberAlbumPreviewSpec(
    albumId: String,
    languageCode: String,
    discoveryRepository: MusicDiscoveryRepository,
    libraryRepository: LibraryRepository,
    richMetadataRepository: RichMetadataRepository,
    playerViewModel: PlayerViewModel,
    onArtworkResolved: (String?) -> Unit,
    onOpenArtist: (String, String) -> Unit,
    onExpand: () -> Unit
): PreviewLoadResult {
    val strings = LocalStrings.current
    val scope = rememberCoroutineScope()
    var album by remember(albumId) { mutableStateOf<Album?>(null) }
    var tracks by remember(albumId) { mutableStateOf<List<Track>>(emptyList()) }
    var artistProfile by remember(albumId) { mutableStateOf<Artist?>(null) }
    var descriptionState by remember(albumId) { mutableStateOf<AsyncFieldState<String>>(AsyncFieldState.Empty) }
    var isLoading by remember(albumId) { mutableStateOf(true) }
    val savedAlbums by libraryRepository.observeSavedAlbums().collectAsState(initial = emptyList())
    val isSaved = savedAlbums.any { it.id == albumId }

    LaunchedEffect(albumId, languageCode) {
        isLoading = true
        descriptionState = AsyncFieldState.Loading
        onArtworkResolved(null)
        val details = discoveryRepository.getAlbumDetails(albumId).getOrNull()
        album = details?.album
        tracks = details?.tracks.orEmpty()
        onArtworkResolved(details?.album?.coverUrl)
        tracks.firstOrNull()?.let { playerViewModel.prewarmTrack(it) }
        isLoading = false

        val loadedAlbum = details?.album ?: run {
            descriptionState = AsyncFieldState.Empty
            return@LaunchedEffect
        }
        if (loadedAlbum.artistId.isNotBlank() || loadedAlbum.artist.isNotBlank()) {
            artistProfile = discoveryRepository.getArtistDetails(loadedAlbum.artistId, loadedAlbum.artist)
                .getOrNull()?.artist
        }
        descriptionState = AsyncFieldLoader.loadText {
            richMetadataRepository.getDescription(
                title = loadedAlbum.title,
                artistHint = loadedAlbum.artist,
                entityType = MetadataEntityType.ALBUM,
                languageCode = languageCode
            ).getOrNull()
        }
    }

    if (isLoading) return PreviewLoadResult.Loading
    val item = album ?: return PreviewLoadResult.Empty(strings["album_no_tracks"])

    return PreviewLoadResult.Ready(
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
                    onClick = { scope.launch { libraryRepository.setAlbumSaved(item, !isSaved) } }
                )
            ),
            descriptionState = descriptionState,
            albumTracks = tracks,
            bottomArtistCard = artistProfile ?: Artist(id = item.artistId, name = item.artist),
            onOpenArtistCard = onOpenArtist,
            onPlayTrack = { track, queue -> playerViewModel.playTrack(track, queue) },
            onExpand = onExpand
        )
    )
}

/**
 * Loads artist metadata, top tracks, albums, and biography for [artistId] and returns a
 * [PreviewLoadResult] containing a [MediaPreviewSpec] when ready.
 */
@Composable
private fun rememberArtistPreviewSpec(
    artistId: String,
    artistName: String,
    languageCode: String,
    discoveryRepository: MusicDiscoveryRepository,
    richMetadataRepository: RichMetadataRepository,
    playerViewModel: PlayerViewModel,
    onArtworkResolved: (String?) -> Unit,
    onOpenArtist: (String, String) -> Unit,
    onOpenAlbum: (String) -> Unit,
    onExpand: () -> Unit
): PreviewLoadResult {
    val strings = LocalStrings.current
    var artist by remember(artistId, artistName) { mutableStateOf<Artist?>(null) }
    var topTracks by remember(artistId, artistName) { mutableStateOf<List<Track>>(emptyList()) }
    var albums by remember(artistId, artistName) { mutableStateOf<List<Album>>(emptyList()) }
    var descriptionState by remember(artistId, artistName) { mutableStateOf<AsyncFieldState<String>>(AsyncFieldState.Empty) }
    var isLoading by remember(artistId, artistName) { mutableStateOf(true) }

    LaunchedEffect(artistId, artistName, languageCode) {
        isLoading = true
        descriptionState = AsyncFieldState.Loading
        onArtworkResolved(null)
        val details = discoveryRepository.getArtistDetails(artistId, artistName).getOrNull()
        artist = details?.artist
        topTracks = details?.topTracks.orEmpty().take(10)
        albums = details?.albums.orEmpty()
        onArtworkResolved(details?.artist?.coverUrl)
        isLoading = false

        val queryName = details?.artist?.name?.ifBlank { artistName } ?: artistName
        descriptionState = AsyncFieldLoader.loadText {
            richMetadataRepository.getDescription(
                title = queryName,
                entityType = MetadataEntityType.ARTIST,
                languageCode = languageCode
            ).getOrNull()
        }
    }

    if (isLoading) return PreviewLoadResult.Loading
    val item = artist ?: return PreviewLoadResult.Empty(strings["artist_no_tracks"])

    return PreviewLoadResult.Ready(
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
            descriptionState = descriptionState,
            artistAlbums = albums,
            onOpenAlbumCard = onOpenAlbum,
            artistTopTracks = topTracks,
            onPlayTrack = { track, queue -> playerViewModel.playTrack(track, queue) },
            onExpand = onExpand
        )
    )
}

/**
 * Observes [playlistId] from [libraryRepository] and returns a [PreviewLoadResult] containing a
 * [MediaPreviewSpec] when available.
 */
@Composable
private fun rememberPlaylistPreviewSpec(
    playlistId: Long,
    libraryRepository: LibraryRepository,
    playerViewModel: PlayerViewModel,
    onArtworkResolved: (String?) -> Unit,
    onExpand: () -> Unit
): PreviewLoadResult {
    val strings = LocalStrings.current
    val playlist by libraryRepository.observePlaylist(playlistId).collectAsState(initial = null)
    val leadArtwork = playlist?.tracks?.firstOrNull()?.coverUrl

    LaunchedEffect(leadArtwork) {
        onArtworkResolved(leadArtwork)
    }

    val item = playlist ?: return PreviewLoadResult.Loading

    return PreviewLoadResult.Ready(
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
            onExpand = onExpand
        )
    )
}

/**
 * Renders any [MediaPreviewSpec] (song, album, artist, or playlist) inside [DesktopFloatingSubpageCard]
 * using [PreviewArtworkHeader], [IvidsActionBar], [PreviewTextSection], optional [LyricsPreviewSection],
 * and [OpenFullPageFooterButton].
 */
@Composable
private fun MediaSidePreview(spec: MediaPreviewSpec) {
    val strings = LocalStrings.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(start = 24.dp, end = 24.dp, top = 16.dp, bottom = 44.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        PreviewArtworkHeader(
            artworkUrl = spec.artworkUrl,
            eyebrow = spec.eyebrow,
            title = spec.title,
            primarySubtitle = spec.subtitle,
            onPrimarySubtitleClick = spec.onSubtitleClick,
            albumLine = spec.albumLine,
            onAlbumClick = spec.onAlbumClick,
            secondaryLine = spec.metadataLine,
            onSecondaryClick = spec.onMetadataClick,
            isCircularArtwork = spec.isCircularArtwork
        )

        if (spec.actions.isNotEmpty()) {
            IvidsActionBar(
                actions = spec.actions,
                iconOnly = false
            )
        }

        if (spec.onOpenLyrics != null) {
            IvidsTonalPill(
                onClick = spec.onOpenLyrics,
                baseColor = Color(0x1EFFFFFF),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = strings["lyrics"],
                    style = MaterialTheme.typography.labelLarge,
                    color = IvidsColorTokens.ChalkInk
                )
            }
        }

        if (spec.descriptionState !is AsyncFieldState.Empty) {
            PreviewTextSection(
                title = strings["description"],
                descriptionState = spec.descriptionState
            )
        }

        if (spec.albumTracks.isNotEmpty()) {
            SidebarOrderedTracksSection(
                tracks = spec.albumTracks,
                onPlayTrack = { track -> spec.onPlayTrack?.invoke(track, spec.albumTracks) }
            )
        }

        if (spec.bottomArtistCard != null && spec.onOpenArtistCard != null) {
            SidebarArtistCard(
                artist = spec.bottomArtistCard,
                onClick = { spec.onOpenArtistCard.invoke(spec.bottomArtistCard.id, spec.bottomArtistCard.name) }
            )
        }

        if (spec.artistAlbums.isNotEmpty() && spec.onOpenAlbumCard != null) {
            SidebarAlbumsListSection(
                title = strings["albums"],
                albums = spec.artistAlbums,
                onOpenAlbum = spec.onOpenAlbumCard
            )
        }

        if (spec.artistTopTracks.isNotEmpty()) {
            SidebarOrderedTracksSection(
                title = strings.format("songs_from_artist", "artist" to spec.title),
                tracks = spec.artistTopTracks,
                onPlayTrack = { track -> spec.onPlayTrack?.invoke(track, spec.artistTopTracks) }
            )
        }

        if (spec.supportsExpand()) {
            OpenFullPageFooterButton(onExpand = spec.onExpand)
        }
    }
}

/**
 * Renders the playback queue described by [spec] inside [DesktopFloatingSubpageCard] with blurred
 * active artwork and an [OpenFullPageFooterButton] to expand into [QueueScreen].
 */
@Composable
private fun QueueSidePreview(
    spec: QueuePreviewSpec,
    playerViewModel: PlayerViewModel,
    onArtworkResolved: (String?) -> Unit
) {
    val coverUrl = spec.playerState.currentTrack?.coverUrl
    LaunchedEffect(coverUrl) {
        onArtworkResolved(coverUrl)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(start = 24.dp, end = 24.dp, top = 8.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        QueueContentPanel(
            playerState = spec.playerState,
            onJumpTo = playerViewModel::jumpToQueueIndex,
            onMoveTrack = playerViewModel::moveQueueTrack,
            onRemove = playerViewModel::removeFromQueue,
            onClear = playerViewModel::clearQueue,
            onToggleAutoplay = playerViewModel::toggleAutoplay,
            modifier = Modifier.weight(1f).fillMaxWidth()
        )
        if (spec.supportsExpand()) {
            OpenFullPageFooterButton(onExpand = spec.onExpand)
        }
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
    albumLine: String = "",
    onAlbumClick: (() -> Unit)? = null,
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
            IvidsArtworkImage(
                artworkUrl = artworkUrl,
                contentDescription = title,
                loaderSize = 44.dp,
                fallbackIcon = if (isCircularArtwork) Icons.Rounded.Person else Icons.Rounded.MusicNote,
                fallbackIconSize = 44.dp,
                modifier = Modifier.fillMaxSize()
            )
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
        if (albumLine.isNotBlank()) {
            com.kenjigames.ividsmusic.ui.components.InlineTextLink(
                text = albumLine,
                style = IvidsTextStyles.tabularBadge(),
                color = IvidsColorTokens.ChalkInk,
                enabled = onAlbumClick != null,
                onClick = { onAlbumClick?.invoke() }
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
 * Renders an editorial description section inside the floating side card using [descriptionState].
 */
@Composable
private fun PreviewTextSection(title: String, descriptionState: AsyncFieldState<String>) {
    val strings = LocalStrings.current
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            color = IvidsColorTokens.ChalkInk
        )
        when (descriptionState) {
            AsyncFieldState.Loading -> IvidsLoadingIndicator(
                style = IvidsLoaderStyle.Spinner(size = 15.dp),
                layout = IvidsLoaderLayout.INLINE_ROW,
                label = strings["loading"]
            )
            is AsyncFieldState.Ready -> com.kenjigames.ividsmusic.ui.components.ExpandableOverflowText(
                text = descriptionState.value,
                style = MaterialTheme.typography.bodyMedium,
                color = IvidsColorTokens.SlateMuted,
                moreLabel = strings["more"],
                collapsedMaxLines = 3,
                textAlign = TextAlign.Justify
            )
            AsyncFieldState.Empty -> Unit
        }
    }
}

/**
 * Renders numbered track rows in compact list style inside the Album or Artist floating sidebar.
 */
@Composable
private fun SidebarOrderedTracksSection(
    tracks: List<Track>,
    onPlayTrack: (Track) -> Unit,
    title: String? = null
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        if (!title.isNullOrBlank()) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = IvidsColorTokens.ChalkInk,
                modifier = Modifier.padding(bottom = 6.dp)
            )
        }
        tracks.forEachIndexed { idx, track ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .pointerHoverIcon(PointerIcon.Hand)
                    .clickable { onPlayTrack(track) }
                    .padding(horizontal = 8.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "${idx + 1}",
                    style = IvidsTextStyles.tabularBadge(),
                    color = IvidsColorTokens.SlateMuted,
                    modifier = Modifier.width(20.dp)
                )
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                    Text(
                        text = track.title,
                        style = MaterialTheme.typography.bodyMedium,
                        color = IvidsColorTokens.ChalkInk,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (track.artist.isNotBlank()) {
                        Text(
                            text = track.artist,
                            style = MaterialTheme.typography.bodySmall,
                            color = IvidsColorTokens.SlateMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                if (track.durationSeconds > 0) {
                    Text(
                        text = formatSideDuration(track.durationSeconds),
                        style = IvidsTextStyles.tabularBadge(),
                        color = IvidsColorTokens.SlateMuted
                    )
                }
            }
        }
    }
}

/**
 * Renders the artist navigation card with circular portrait photo at the bottom of the Album sidebar.
 */
@Composable
private fun SidebarArtistCard(
    artist: Artist,
    onClick: () -> Unit
) {
    val strings = LocalStrings.current
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = IvidsColorTokens.GlassSurface,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .pointerHoverIcon(PointerIcon.Hand)
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(IvidsColorTokens.RecessedTrough),
                contentAlignment = Alignment.Center
            ) {
                IvidsArtworkImage(
                    artworkUrl = artist.coverUrl,
                    contentDescription = artist.name,
                    loaderSize = 20.dp,
                    fallbackIcon = Icons.Rounded.Person,
                    fallbackIconSize = 22.dp,
                    modifier = Modifier.fillMaxSize()
                )
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = strings["artists"].uppercase(),
                    style = MaterialTheme.typography.labelSmall,
                    color = IvidsColorTokens.PrimaryCyan
                )
                Text(
                    text = artist.name,
                    style = MaterialTheme.typography.titleSmall,
                    color = IvidsColorTokens.ChalkInk,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/**
 * Renders an artist's discography albums in compact list view inside the Artist floating sidebar.
 */
@Composable
private fun SidebarAlbumsListSection(
    title: String,
    albums: List<Album>,
    onOpenAlbum: (String) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            color = IvidsColorTokens.ChalkInk,
            modifier = Modifier.padding(bottom = 4.dp)
        )
        albums.forEach { album ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .pointerHoverIcon(PointerIcon.Hand)
                    .clickable { onOpenAlbum(album.id) }
                    .padding(horizontal = 6.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(IvidsColorTokens.RecessedTrough),
                    contentAlignment = Alignment.Center
                ) {
                    IvidsArtworkImage(
                        artworkUrl = album.coverUrl,
                        contentDescription = album.title,
                        loaderSize = 18.dp,
                        fallbackIcon = Icons.Rounded.Album,
                        fallbackIconSize = 20.dp,
                        modifier = Modifier.fillMaxSize()
                    )
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                    Text(
                        text = album.title,
                        style = MaterialTheme.typography.bodyMedium,
                        color = IvidsColorTokens.ChalkInk,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    album.releaseYear?.let { year ->
                        Text(
                            text = year.toString(),
                            style = IvidsTextStyles.tabularBadge(),
                            color = IvidsColorTokens.SlateMuted
                        )
                    }
                }
            }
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

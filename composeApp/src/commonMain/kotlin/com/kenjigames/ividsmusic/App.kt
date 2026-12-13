package com.kenjigames.ividsmusic

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.InterceptPlatformTextInput
import androidx.compose.ui.unit.LayoutDirection
import com.kenjigames.ividsmusic.ui.input.TextInputShortcutGuard
import com.kenjigames.ividsmusic.domain.model.AppResult
import com.kenjigames.ividsmusic.domain.model.UserPreferences
import com.kenjigames.ividsmusic.domain.port.LibraryRepository
import com.kenjigames.ividsmusic.domain.port.MusicDiscoveryRepository
import com.kenjigames.ividsmusic.domain.port.OfflineDownloadManager
import com.kenjigames.ividsmusic.domain.port.PreferencesRepository
import com.kenjigames.ividsmusic.domain.port.RichMetadataRepository
import com.kenjigames.ividsmusic.platform.PlatformBridge
import com.kenjigames.ividsmusic.ui.components.ConfirmationDialog
import com.kenjigames.ividsmusic.ui.components.CreatePlaylistDialog
import com.kenjigames.ividsmusic.ui.components.IvidsSplashOverlay
import com.kenjigames.ividsmusic.ui.components.SplashState
import com.kenjigames.ividsmusic.ui.components.ToastController
import com.kenjigames.ividsmusic.ui.components.ToastHost
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import com.kenjigames.ividsmusic.ui.i18n.LocalStrings
import com.kenjigames.ividsmusic.ui.i18n.LocalizationManager
import com.kenjigames.ividsmusic.ui.navigation.AppNavigator
import com.kenjigames.ividsmusic.ui.navigation.AppRoute
import com.kenjigames.ividsmusic.ui.player.PlayerUiState
import com.kenjigames.ividsmusic.ui.player.PlayerViewModel
import com.kenjigames.ividsmusic.ui.theme.IvidsColorTokens
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import com.kenjigames.ividsmusic.ui.screens.album.AlbumDetailScreen
import com.kenjigames.ividsmusic.ui.screens.album.AlbumViewModel
import com.kenjigames.ividsmusic.ui.screens.artist.ArtistDetailScreen
import com.kenjigames.ividsmusic.ui.screens.artist.ArtistViewModel
import com.kenjigames.ividsmusic.ui.screens.downloader.DownloaderScreen
import com.kenjigames.ividsmusic.ui.screens.downloader.DownloaderViewModel
import com.kenjigames.ividsmusic.ui.screens.genre.GenreDetailScreen
import com.kenjigames.ividsmusic.ui.screens.genre.GenreViewModel
import com.kenjigames.ividsmusic.ui.screens.home.HomeScreen
import com.kenjigames.ividsmusic.ui.screens.home.HomeViewModel
import com.kenjigames.ividsmusic.ui.screens.library.LibraryScreen
import com.kenjigames.ividsmusic.ui.screens.library.LibraryViewModel
import com.kenjigames.ividsmusic.ui.screens.playlist.PlaylistDetailScreen
import com.kenjigames.ividsmusic.ui.screens.playlist.PlaylistDetailViewModel
import com.kenjigames.ividsmusic.ui.screens.profile.ProfileScreen
import com.kenjigames.ividsmusic.ui.screens.profile.ProfileViewModel
import com.kenjigames.ividsmusic.ui.screens.queue.QueueScreen
import com.kenjigames.ividsmusic.ui.screens.recommended.RecommendedScreen
import com.kenjigames.ividsmusic.ui.screens.recommended.RecommendedViewModel
import com.kenjigames.ividsmusic.ui.screens.search.SearchScreen
import com.kenjigames.ividsmusic.ui.screens.search.SearchViewModel
import com.kenjigames.ividsmusic.ui.screens.settings.SettingsDetailScreen
import com.kenjigames.ividsmusic.ui.screens.settings.SettingsScreen
import com.kenjigames.ividsmusic.ui.screens.settings.SettingsViewModel
import com.kenjigames.ividsmusic.ui.screens.song.SongDetailScreen
import com.kenjigames.ividsmusic.ui.screens.song.SongDetailViewModel
import com.kenjigames.ividsmusic.ui.shell.AdaptiveAppShell
import com.kenjigames.ividsmusic.ui.shell.DesktopSubpagePreviewHost
import com.kenjigames.ividsmusic.ui.shell.ShellMode
import com.kenjigames.ividsmusic.ui.shell.resolveShellMode
import com.kenjigames.ividsmusic.ui.theme.IvidsTheme
import kotlinx.coroutines.launch
import org.koin.compose.getKoin
import org.koin.core.parameter.parametersOf

/**
 * Root Compose Multiplatform entrypoint wiring [IvidsTheme], [LocalizationManager],
 * [AdaptiveAppShell], optional hoisted Now Playing sheet visibility, and all 11 screens.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun IvidsApp(
    searchFocusTrigger: Int = 0,
    nowPlayingExpanded: Boolean? = null,
    onNowPlayingExpandedChange: ((Boolean) -> Unit)? = null,
    onToggleMiniPlayer: (() -> Unit)? = null
) {
    val koin = getKoin()
    val preferencesRepository = remember { koin.get<PreferencesRepository>() }
    val libraryRepository = remember { koin.get<LibraryRepository>() }
    val discoveryRepository = remember { koin.get<MusicDiscoveryRepository>() }
    val richMetadataRepository = remember { koin.get<RichMetadataRepository>() }
    val offlineDownloadManager = remember { koin.get<OfflineDownloadManager>() }
    val connectivityMonitor = remember { koin.getOrNull<com.kenjigames.ividsmusic.domain.port.ConnectivityMonitor>() }
    val localizationManager = remember { koin.get<LocalizationManager>() }
    val navigator = remember { koin.get<AppNavigator>() }
    val toastController = remember { koin.get<ToastController>() }
    val platformBridge = remember { koin.get<PlatformBridge>() }
    val updateChecker = remember { koin.get<com.kenjigames.ividsmusic.platform.AppUpdateChecker>() }
    val playerViewModel = remember { koin.get<PlayerViewModel>() }

    val homeViewModel = remember { koin.get<HomeViewModel>() }
    val recommendedViewModel by remember { lazy { koin.get<RecommendedViewModel>() } }
    val tasteQuizViewModel = remember { koin.get<com.kenjigames.ividsmusic.ui.screens.recommended.TasteQuizViewModel>() }
    val searchViewModel by remember { lazy { koin.get<SearchViewModel>() } }

    val preferences by preferencesRepository.preferences.collectAsState(initial = UserPreferences())
    val strings by localizationManager.strings.collectAsState()
    val backStack by navigator.backStack.collectAsState()
    val playlists by libraryRepository.observePlaylists().collectAsState(initial = emptyList())
    val likedTracks by libraryRepository.observeLikedTracks().collectAsState(initial = emptyList())
    val downloadedTracks by libraryRepository.observeDownloadedTracks().collectAsState(initial = emptyList())
    val activeDownloadCount by remember(offlineDownloadManager) {
        offlineDownloadManager.downloads.map { list ->
            list.count { it.state is com.kenjigames.ividsmusic.domain.model.DownloadState.Downloading || it.state is com.kenjigames.ividsmusic.domain.model.DownloadState.Queued }
        }.distinctUntilChanged()
    }.collectAsState(initial = 0)
    val isOnline by connectivityMonitor?.isOnline?.collectAsState() ?: remember { mutableStateOf(true) }
    val dynamicAccent by remember(playerViewModel) {
        playerViewModel.uiState.map { it.dynamicAccent }.distinctUntilChanged()
    }.collectAsState(initial = IvidsColorTokens.ChalkInk)
    // Isolate screen-relevant track flags from 250ms positionMs updates to prevent root recomposition storms.
    val playerState by remember(playerViewModel) {
        playerViewModel.uiState.map {
            PlayerUiState(
                currentTrack = it.currentTrack,
                activeQuality = it.activeQuality,
                isCurrentLiked = it.isCurrentLiked,
                isCurrentDownloaded = it.isCurrentDownloaded,
                dynamicAccent = it.dynamicAccent
            )
        }.distinctUntilChanged()
    }.collectAsState(initial = PlayerUiState())

    val likedIds = remember(likedTracks) { likedTracks.map { it.id }.toSet() }
    val downloadedIds = remember(downloadedTracks) { downloadedTracks.map { it.id }.toSet() }
    val scope = rememberCoroutineScope()
    var showCreatePlaylistModal by remember { mutableStateOf(false) }
    var startupUpdateChecked by remember { mutableStateOf(false) }
    var dismissedUpdateVersion by remember { mutableStateOf<String?>(null) }
    var splashState by remember { mutableStateOf<SplashState>(SplashState.Visible) }
    val updateState by updateChecker.state.collectAsState()

    LaunchedEffect(Unit) {
        offlineDownloadManager.scanSavedDirectory()
        connectivityMonitor?.recheck()
    }

    LaunchedEffect(preferencesRepository) {
        withTimeoutOrNull(450L) {
            preferencesRepository.preferences.first()
        }
        delay(450L)
        splashState = SplashState.Dismissed
    }

    LaunchedEffect(preferences.updateMode) {
        if (!startupUpdateChecked &&
            (preferences.updateMode == com.kenjigames.ividsmusic.domain.model.UpdateMode.AUTO ||
                preferences.updateMode == com.kenjigames.ividsmusic.domain.model.UpdateMode.DEVELOPER)
        ) {
            startupUpdateChecked = true
            updateChecker.checkForUpdates(preferences.updateMode)
        }
    }

    LaunchedEffect(preferencesRepository, localizationManager) {
        preferencesRepository.preferences
            .map { it.languageCode }
            .distinctUntilChanged()
            .collect { languageCode ->
                localizationManager.initialize(languageCode)
            }
    }

    // Measure unscaled viewport width before IvidsTheme applies uiScale density so scaling to 150%
    // never flips Desktop/Tablet layouts down to Mobile mode.
    var desktopBoundsSettled by remember { mutableStateOf(false) }
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        if (platformBridge.isDesktop && maxWidth.value >= 600f && maxHeight.value.let { it >= 500f }) {
            desktopBoundsSettled = true
        }
        val shellMode = resolveShellMode(
            layoutMode = preferences.layoutMode,
            isTvDevice = platformBridge.isTvDevice,
            widthDp = maxWidth,
            heightDp = maxHeight,
            isDesktopPlatform = platformBridge.isDesktop,
            allowCompactOnDesktop = desktopBoundsSettled
        )
        val layoutDirection = if (strings.language.isRtl) LayoutDirection.Rtl else LayoutDirection.Ltr

        IvidsTheme(
            uiScale = preferences.uiScale,
            dynamicAccent = dynamicAccent,
            dynamicTintEnabled = preferences.dynamicTintEnabled,
            isTvMode = shellMode == ShellMode.TV,
            layoutDirection = layoutDirection
        ) {
            CompositionLocalProvider(LocalStrings provides strings) {
                InterceptPlatformTextInput(
                    interceptor = { request, nextHandler ->
                        TextInputShortcutGuard.onSessionStarted()
                        try {
                            nextHandler.startInputMethod(request)
                        } finally {
                            TextInputShortcutGuard.onSessionEnded()
                        }
                    }
                ) {
                    val availableUpdate = updateState as? com.kenjigames.ividsmusic.platform.AppUpdateState.Available
                    if (availableUpdate != null && dismissedUpdateVersion != availableUpdate.version) {
                        val dialogTitle = if (availableUpdate.isDeveloperBuild) {
                            "${strings["update_main_available"]}: ${availableUpdate.version}"
                        } else {
                            "${strings["update_available"]}: v${availableUpdate.version.removePrefix("v")}"
                        }
                        val dialogMessage = if (availableUpdate.isDeveloperBuild) {
                            val shortSha = availableUpdate.version.removePrefix("main (").removeSuffix(")")
                            val summary = strings.format(
                                "update_main_desc",
                                "sha" to shortSha,
                                "release" to availableUpdate.releaseReference.ifBlank { "-" }
                            )
                            if (availableUpdate.changelog.isBlank()) {
                                summary
                            } else {
                                "$summary\n\n${availableUpdate.changelog}"
                            }
                        } else {
                            availableUpdate.changelog.ifBlank { strings["check_updates_desc"] }
                        }
                        ConfirmationDialog(
                            title = dialogTitle,
                            message = dialogMessage,
                            confirmLabel = strings["update_install"],
                            onConfirm = {
                                dismissedUpdateVersion = availableUpdate.version
                                scope.launch { updateChecker.downloadAndInstallUpdate() }
                            },
                            onDismiss = { dismissedUpdateVersion = availableUpdate.version }
                        )
                    }

                    if (showCreatePlaylistModal) {
                    CreatePlaylistDialog(
                        onDismiss = { showCreatePlaylistModal = false },
                        onCreate = { title, desc ->
                            showCreatePlaylistModal = false
                            scope.launch {
                                when (val res = libraryRepository.createPlaylist(title, desc)) {
                                    is AppResult.Success -> {
                                        playerState.currentTrack?.let { current ->
                                            libraryRepository.addTrackToPlaylist(res.data.id, current)
                                        }
                                        toastController.show("Created ${res.data.title}")
                                    }
                                    is AppResult.Failure -> toastController.show(res.error.message, isError = true)
                                }
                            }
                        }
                    )
                }

                Box(modifier = Modifier.fillMaxSize()) {
                    val currentRoute = backStack.lastOrNull() ?: AppRoute.Home
                    val searchUiState by searchViewModel.uiState.collectAsState()

                    AdaptiveAppShell(
                        shellMode = shellMode,
                        currentRoute = currentRoute,
                        canNavigateBack = backStack.size > 1,
                        navigator = navigator,
                        playerState = playerState,
                        playerViewModel = playerViewModel,
                        playlists = playlists,
                        searchFocusTrigger = searchFocusTrigger,
                        headerSearchQuery = searchUiState.query,
                        onHeaderSearchQueryChange = { q ->
                            searchViewModel.onQueryChanged(q)
                            if (currentRoute !is AppRoute.Search && q.isNotBlank()) {
                                navigator.switchRootTab(AppRoute.Search())
                            }
                        },
                        activeDownloadCount = activeDownloadCount,
                        likedCount = likedTracks.size,
                        isOnline = isOnline,
                        onOpenOfflineLibrary = {
                            koin.get<com.kenjigames.ividsmusic.ui.screens.library.LibraryViewModel>().setOfflineOnly(true)
                            navigator.switchRootTab(AppRoute.Library)
                        },
                        onToggleMiniPlayer = onToggleMiniPlayer,
                        nowPlayingExpanded = nowPlayingExpanded,
                        onNowPlayingExpandedChange = onNowPlayingExpandedChange,
                        onHeaderSearchSubmit = { q ->
                            searchViewModel.submitQuery(q)
                            navigator.switchRootTab(AppRoute.Search(q))
                        },
                        onCreatePlaylist = { showCreatePlaylistModal = true },
                        richMetadataRepository = richMetadataRepository,
                        subpagePreviewContent = { route, sheetWidth, onBack, onExpand, onClose ->
                            DesktopSubpagePreviewHost(
                                route = route,
                                sheetWidth = sheetWidth,
                                discoveryRepository = discoveryRepository,
                                libraryRepository = libraryRepository,
                                richMetadataRepository = richMetadataRepository,
                                playerState = playerState,
                                playerViewModel = playerViewModel,
                                settingsViewModel = remember { koin.get<SettingsViewModel>() },
                                tasteQuizViewModel = tasteQuizViewModel,
                                onTasteQuizCompleted = { appliedCount ->
                                    recommendedViewModel.refresh()
                                    toastController.show(
                                        strings.format("taste_quiz_saved_toast", "count" to appliedCount.toString())
                                    )
                                    navigator.closeSubpages()
                                },
                                playlists = playlists,
                                likedIds = likedIds,
                                toastController = toastController,
                                onOpenArtist = { id, name -> navigator.navigateTo(AppRoute.ArtistDetail(id, name)) },
                                onOpenAlbum = { id -> navigator.navigateTo(AppRoute.AlbumDetail(id)) },
                                onOpenLyrics = { trackId, expanded ->
                                    navigator.navigateTo(AppRoute.Lyrics(trackId, preferSidebarOnDesktop = !expanded))
                                },
                                onBack = onBack,
                                onExpand = onExpand,
                                onClose = onClose
                            )
                        }
                    ) { activeRoute, activeShellMode ->
                        when (activeRoute) {
                            is AppRoute.Home -> HomeScreen(
                                viewModel = homeViewModel,
                                onPlayTrack = { track, queue -> playerViewModel.playTrack(track, queue) },
                                onOpenTrack = { track -> navigator.navigateTo(AppRoute.SongDetail(track.id)) },
                                onOpenArtist = { id, name -> navigator.navigateTo(AppRoute.ArtistDetail(id, name)) },
                                onOpenAlbum = { id -> navigator.navigateTo(AppRoute.AlbumDetail(id)) },
                                onExploreTrends = {
                                    searchViewModel.submitQuery("Top Hits")
                                    navigator.navigateTo(AppRoute.Search("Top Hits"))
                                },
                                playlists = playlists,
                                likedTracks = likedTracks,
                                playerViewModel = playerViewModel,
                                libraryRepository = libraryRepository,
                                toastController = toastController,
                                onOpenPlaylist = { id -> navigator.navigateTo(AppRoute.PlaylistDetail(id)) },
                                onOpenLikedSongs = { navigator.switchRootTab(AppRoute.Library) },
                                onOpenGenre = { genre -> navigator.navigateTo(AppRoute.GenreDetail(genre)) }
                            )

                            is AppRoute.Search -> SearchScreen(
                                initialQuery = activeRoute.initialQuery,
                                viewModel = searchViewModel,
                                playerState = playerState,
                                playerViewModel = playerViewModel,
                                playlists = playlists,
                                likedIds = likedIds,
                                downloadedIds = downloadedIds,
                                libraryRepository = libraryRepository,
                                toastController = toastController,
                                onOpenArtist = { id, name -> navigator.navigateTo(AppRoute.ArtistDetail(id, name)) },
                                onOpenAlbum = { id -> navigator.navigateTo(AppRoute.AlbumDetail(id)) },
                                onOpenSongDetail = { id -> navigator.navigateTo(AppRoute.SongDetail(id)) }
                            )

                            is AppRoute.ArtistDetail -> {
                                val vm = remember(activeRoute.artistId, activeRoute.artistName) {
                                    koin.get<ArtistViewModel> {
                                        parametersOf(activeRoute.artistId, activeRoute.artistName)
                                    }
                                }
                                DisposableEffect(vm) { onDispose { vm.dispose() } }
                                ArtistDetailScreen(
                                    viewModel = vm,
                                    playerState = playerState,
                                    playerViewModel = playerViewModel,
                                    playlists = playlists,
                                    likedIds = likedIds,
                                    downloadedIds = downloadedIds,
                                    libraryRepository = libraryRepository,
                                    toastController = toastController,
                                    onOpenAlbum = { id -> navigator.navigateTo(AppRoute.AlbumDetail(id)) },
                                    onOpenArtist = { id, name -> navigator.navigateTo(AppRoute.ArtistDetail(id, name)) },
                                    onOpenSongDetail = { id -> navigator.navigateTo(AppRoute.SongDetail(id)) }
                                )
                            }

                            is AppRoute.AlbumDetail -> {
                                val vm = remember(activeRoute.albumId) {
                                    koin.get<AlbumViewModel> { parametersOf(activeRoute.albumId) }
                                }
                                DisposableEffect(vm) { onDispose { vm.dispose() } }
                                AlbumDetailScreen(
                                    viewModel = vm,
                                    playerState = playerState,
                                    playerViewModel = playerViewModel,
                                    playlists = playlists,
                                    likedIds = likedIds,
                                    downloadedIds = downloadedIds,
                                    libraryRepository = libraryRepository,
                                    toastController = toastController,
                                    onOpenArtist = { id, name -> navigator.navigateTo(AppRoute.ArtistDetail(id, name)) },
                                    onOpenAlbum = { id -> navigator.navigateTo(AppRoute.AlbumDetail(id)) },
                                    onOpenSongDetail = { id -> navigator.navigateTo(AppRoute.SongDetail(id)) }
                                )
                            }

                            is AppRoute.SongDetail -> {
                                val vm = remember(activeRoute.trackId) {
                                    koin.get<SongDetailViewModel> { parametersOf(activeRoute.trackId) }
                                }
                                DisposableEffect(vm) { onDispose { vm.dispose() } }
                                SongDetailScreen(
                                    viewModel = vm,
                                    playerState = playerState,
                                    playerViewModel = playerViewModel,
                                    playlists = playlists,
                                    likedIds = likedIds,
                                    downloadedIds = downloadedIds,
                                    libraryRepository = libraryRepository,
                                    toastController = toastController,
                                    onOpenArtist = { id, name -> navigator.navigateTo(AppRoute.ArtistDetail(id, name)) },
                                    onOpenAlbum = { id -> navigator.navigateTo(AppRoute.AlbumDetail(id)) },
                                    onOpenSongDetail = { id -> navigator.navigateTo(AppRoute.SongDetail(id)) },
                                    onOpenGenreSearch = { genre ->
                                        searchViewModel.submitQuery(genre)
                                        navigator.navigateTo(AppRoute.Search(genre))
                                    },
                                    onOpenLyrics = { id ->
                                        navigator.navigateTo(AppRoute.Lyrics(id, preferSidebarOnDesktop = false))
                                    }
                                )
                            }

                            is AppRoute.Lyrics -> {
                                val lyricsPage = remember(activeRoute.trackId, playerViewModel) {
                                    com.kenjigames.ividsmusic.ui.screens.lyrics.LyricsPage(
                                        trackId = activeRoute.trackId,
                                        discoveryRepository = discoveryRepository,
                                        libraryRepository = libraryRepository,
                                        richMetadataRepository = richMetadataRepository,
                                        playerViewModel = playerViewModel
                                    )
                                }
                                lyricsPage.Render(isSidebar = false, modifier = Modifier)
                            }

                            is AppRoute.Library -> LibraryScreen(
                                viewModel = remember { koin.get<LibraryViewModel>() },
                                playerState = playerState,
                                playerViewModel = playerViewModel,
                                likedIds = likedIds,
                                downloadedIds = downloadedIds,
                                libraryRepository = libraryRepository,
                                toastController = toastController,
                                onOpenAlbum = { id -> navigator.navigateTo(AppRoute.AlbumDetail(id)) },
                                onOpenArtist = { id, name -> navigator.navigateTo(AppRoute.ArtistDetail(id, name)) },
                                onOpenSongDetail = { id -> navigator.navigateTo(AppRoute.SongDetail(id)) },
                                onOpenPlaylist = { id -> navigator.navigateTo(AppRoute.PlaylistDetail(id)) },
                                onExploreMusic = { navigator.switchRootTab(AppRoute.Home) }
                            )

                            is AppRoute.PlaylistDetail -> {
                                val vm = remember(activeRoute.playlistId) {
                                    koin.get<PlaylistDetailViewModel> { parametersOf(activeRoute.playlistId) }
                                }
                                DisposableEffect(vm) { onDispose { vm.dispose() } }
                                PlaylistDetailScreen(
                                    viewModel = vm,
                                    playerState = playerState,
                                    playerViewModel = playerViewModel,
                                    allPlaylists = playlists,
                                    likedIds = likedIds,
                                    downloadedIds = downloadedIds,
                                    libraryRepository = libraryRepository,
                                    toastController = toastController,
                                    onOpenArtist = { id, name -> navigator.navigateTo(AppRoute.ArtistDetail(id, name)) },
                                    onOpenSongDetail = { id -> navigator.navigateTo(AppRoute.SongDetail(id)) },
                                    onNavigateBack = { navigator.navigateBack() }
                                )
                            }

                            is AppRoute.GenreDetail -> {
                                val vm = remember(activeRoute.genreName) {
                                    koin.get<GenreViewModel> { parametersOf(activeRoute.genreName) }
                                }
                                DisposableEffect(vm) { onDispose { vm.dispose() } }
                                GenreDetailScreen(
                                    viewModel = vm,
                                    playerState = playerState,
                                    playerViewModel = playerViewModel,
                                    playlists = playlists,
                                    likedIds = likedIds,
                                    downloadedIds = downloadedIds,
                                    libraryRepository = libraryRepository,
                                    toastController = toastController,
                                    onOpenArtist = { id, name -> navigator.navigateTo(AppRoute.ArtistDetail(id, name)) },
                                    onOpenSongDetail = { id -> navigator.navigateTo(AppRoute.SongDetail(id)) }
                                )
                            }

                            is AppRoute.Queue -> {
                                val liveQueuePlayerState by playerViewModel.uiState.collectAsState()
                                QueueScreen(
                                    playerState = liveQueuePlayerState,
                                    playerViewModel = playerViewModel,
                                    onOpenSongDetail = { id -> navigator.navigateTo(AppRoute.SongDetail(id)) },
                                    onOpenArtist = { id, name -> navigator.navigateTo(AppRoute.ArtistDetail(id, name)) }
                                )
                            }

                            is AppRoute.Downloader -> DownloaderScreen(
                                viewModel = remember { koin.get<DownloaderViewModel>() },
                                playerState = playerState,
                                playerViewModel = playerViewModel,
                                playlists = playlists,
                                likedIds = likedIds,
                                libraryRepository = libraryRepository,
                                toastController = toastController,
                                isDesktopPlatform = platformBridge.isDesktop,
                                onOpenArtist = { id, name -> navigator.navigateTo(AppRoute.ArtistDetail(id, name)) },
                                onOpenSongDetail = { id -> navigator.navigateTo(AppRoute.SongDetail(id)) }
                            )

                            is AppRoute.Profile -> ProfileScreen(
                                viewModel = remember { koin.get<ProfileViewModel>() },
                                playerViewModel = playerViewModel,
                                onOpenSongDetail = { id -> navigator.navigateTo(AppRoute.SongDetail(id)) },
                                onOpenArtist = { id, name -> navigator.navigateTo(AppRoute.ArtistDetail(id, name)) },
                                onOpenAlbum = { id, _ -> navigator.navigateTo(AppRoute.AlbumDetail(id)) },
                                onPickAvatarImage = { onPicked -> platformBridge.pickImageFile(onPicked) },
                                playlists = playlists,
                                libraryRepository = libraryRepository,
                                toastController = toastController,
                                onOpenSettings = { navigator.navigateTo(AppRoute.Settings) }
                            )

                            is AppRoute.Recommended -> RecommendedScreen(
                                viewModel = recommendedViewModel,
                                playerViewModel = playerViewModel,
                                onOpenSongDetail = { id -> navigator.navigateTo(AppRoute.SongDetail(id)) },
                                onOpenArtist = { id, name -> navigator.navigateTo(AppRoute.ArtistDetail(id, name)) },
                                onSearchTopic = { topic ->
                                    searchViewModel.submitQuery(topic)
                                    navigator.navigateTo(AppRoute.Search(topic))
                                },
                                onExploreMusic = { navigator.switchRootTab(AppRoute.Home) },
                                playlists = playlists,
                                libraryRepository = libraryRepository,
                                toastController = toastController,
                                onOpenTasteQuiz = {
                                    tasteQuizViewModel.startFreshSession()
                                    navigator.navigateTo(AppRoute.TasteQuiz)
                                }
                            )

                            is AppRoute.TasteQuiz -> {
                                val quizPage = remember(tasteQuizViewModel, playerViewModel, recommendedViewModel) {
                                    com.kenjigames.ividsmusic.ui.screens.recommended.TasteQuizPage(
                                        viewModel = tasteQuizViewModel,
                                        playerViewModel = playerViewModel,
                                        onCompleted = { appliedCount ->
                                            recommendedViewModel.refresh()
                                            toastController.show(
                                                strings.format("taste_quiz_saved_toast", "count" to appliedCount.toString())
                                            )
                                            navigator.navigateBack()
                                        }
                                    )
                                }
                                quizPage.Render(isSidebar = false, modifier = Modifier)
                            }

                            is AppRoute.Settings -> SettingsScreen(
                                viewModel = remember { koin.get<SettingsViewModel>() },
                                onOpenSection = { section -> navigator.navigateTo(AppRoute.SettingsDetail(section)) }
                            )

                            is AppRoute.SettingsDetail -> SettingsDetailScreen(
                                section = activeRoute.section,
                                viewModel = remember { koin.get<SettingsViewModel>() },
                                onNavigateBack = { navigator.navigateBack() }
                            )
                        }
                    }

                    ToastHost(controller = toastController)
                    IvidsSplashOverlay(
                        state = splashState,
                        isTv = shellMode == ShellMode.TV
                    )
                }
                }
            }
        }
    }
}

package com.kenjigames.ividsmusic

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.InterceptPlatformTextInput
import androidx.compose.ui.unit.LayoutDirection
import com.kenjigames.ividsmusic.domain.model.UserPreferences
import com.kenjigames.ividsmusic.domain.port.LibraryRepository
import com.kenjigames.ividsmusic.domain.port.OfflineDownloadManager
import com.kenjigames.ividsmusic.domain.port.PreferencesRepository
import com.kenjigames.ividsmusic.domain.port.RichMetadataRepository
import com.kenjigames.ividsmusic.platform.PlatformBridge
import com.kenjigames.ividsmusic.ui.components.IvidsSplashOverlay
import com.kenjigames.ividsmusic.ui.components.SplashState
import com.kenjigames.ividsmusic.ui.components.ToastController
import com.kenjigames.ividsmusic.ui.components.ToastHost
import com.kenjigames.ividsmusic.ui.i18n.LocalStrings
import com.kenjigames.ividsmusic.ui.i18n.LocalizationManager
import com.kenjigames.ividsmusic.ui.input.TextInputShortcutGuard
import com.kenjigames.ividsmusic.ui.navigation.AppNavigator
import com.kenjigames.ividsmusic.ui.navigation.AppRoute
import com.kenjigames.ividsmusic.ui.player.PlayerUiState
import com.kenjigames.ividsmusic.ui.player.PlayerViewModel
import com.kenjigames.ividsmusic.ui.screens.library.LibraryViewModel
import com.kenjigames.ividsmusic.ui.screens.search.SearchViewModel
import com.kenjigames.ividsmusic.ui.shell.AdaptiveAppShell
import com.kenjigames.ividsmusic.ui.shell.DesktopSubpagePreviewHost
import com.kenjigames.ividsmusic.ui.shell.ShellMode
import com.kenjigames.ividsmusic.ui.shell.resolveShellMode
import com.kenjigames.ividsmusic.ui.theme.IvidsColorTokens
import com.kenjigames.ividsmusic.ui.theme.IvidsTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withTimeoutOrNull
import org.koin.compose.getKoin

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
    val richMetadataRepository = remember { koin.get<RichMetadataRepository>() }
    val offlineDownloadManager = remember { koin.get<OfflineDownloadManager>() }
    val connectivityMonitor = remember { koin.getOrNull<com.kenjigames.ividsmusic.domain.port.ConnectivityMonitor>() }
    val localizationManager = remember { koin.get<LocalizationManager>() }
    val navigator = remember { koin.get<AppNavigator>() }
    val toastController = remember { koin.get<ToastController>() }
    val platformBridge = remember { koin.get<PlatformBridge>() }
    val playerViewModel = remember { koin.get<PlayerViewModel>() }

    val searchViewModel by remember { lazy { koin.get<SearchViewModel>() } }

    val preferences by preferencesRepository.preferences.collectAsState(initial = UserPreferences())
    val strings by localizationManager.strings.collectAsState()
    val backStack by navigator.backStack.collectAsState()
    val pages = rememberRouteStore(navigator, backStack, strings.language)
    val playlists by remember(libraryRepository) { libraryRepository.observePlaylists() }.collectAsState(initial = emptyList())
    val likedTracks by remember(libraryRepository) { libraryRepository.observeLikedTracks() }.collectAsState(initial = emptyList())
    val downloadedTracks by remember(libraryRepository) { libraryRepository.observeDownloadedTracks() }.collectAsState(initial = emptyList())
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
    val modals = remember { GlobalModalCoordinator() }
    var splashState by remember { mutableStateOf<SplashState>(SplashState.Visible) }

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
                    modals.Render(preferences, playerState)

                    Box(modifier = Modifier.fillMaxSize()) {
                        val currentRoute = backStack.lastOrNull() ?: AppRoute.Home
                        val searchUiState by searchViewModel.uiState.collectAsState()

                        val routes = remember(koin, pages, playerState, playlists, likedTracks, downloadedIds) {
                            AppRouteHost(koin, pages, playerState, playlists, likedTracks, likedIds, downloadedIds)
                        }
                        val currentPage = routes.subpage(currentRoute)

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
                            onCreatePlaylist = modals::openCreatePlaylist,
                            richMetadataRepository = richMetadataRepository,
                            subpagePreviewContent = { route, sheetWidth, onBack, onExpand, onClose ->
                                val page = if (route == currentRoute) currentPage else routes.subpage(route)
                                if (page != null) {
                                    DesktopSubpagePreviewHost(route, sheetWidth, page, onBack, onExpand, onClose)
                                }
                            }
                        ) { route, _ ->
                            val page = if (route == currentRoute) currentPage else routes.subpage(route)
                            routes.Render(route, page)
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

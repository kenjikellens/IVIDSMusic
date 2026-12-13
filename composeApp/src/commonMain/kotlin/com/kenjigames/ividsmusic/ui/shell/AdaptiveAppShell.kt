package com.kenjigames.ividsmusic.ui.shell

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import com.kenjigames.ividsmusic.ui.theme.tvFocusGroup
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kenjigames.ividsmusic.domain.model.LayoutMode
import com.kenjigames.ividsmusic.domain.model.Playlist
import com.kenjigames.ividsmusic.ui.components.IvidsTonalPill
import com.kenjigames.ividsmusic.ui.components.LocalExpandedSubpageCollapse
import com.kenjigames.ividsmusic.ui.i18n.LocalStrings
import com.kenjigames.ividsmusic.ui.navigation.AppNavigator
import com.kenjigames.ividsmusic.ui.navigation.AppRoute
import com.kenjigames.ividsmusic.ui.navigation.NavTransitionType
import com.kenjigames.ividsmusic.ui.navigation.isSubpage
import com.kenjigames.ividsmusic.ui.player.NowPlayingSheet
import com.kenjigames.ividsmusic.ui.player.PlayerUiState
import com.kenjigames.ividsmusic.ui.player.PlayerViewModel
import com.kenjigames.ividsmusic.ui.theme.IvidsColorTokens
import com.kenjigames.ividsmusic.ui.theme.IvidsLayoutMetrics
import com.kenjigames.ividsmusic.ui.theme.LocalLayoutMetrics

/** Outcome of evaluating a horizontal drag gesture on MiniPlayerBar or cover artwork. */
internal enum class HorizontalSwipeAction { NONE, SKIP_NEXT, SKIP_PREVIOUS }

/**
 * Resolves the responsive [IvidsLayoutMetrics] for [shellMode], preserving Desktop/TV geometry
 * while tightening paddings, card widths, and touch affordances on compact phones.
 */
internal fun resolveLayoutMetrics(shellMode: ShellMode): IvidsLayoutMetrics =
    when (shellMode) {
        ShellMode.MOBILE -> IvidsLayoutMetrics(
            isCompactMobile = true,
            screenHorizontalPadding = 16.dp,
            contentBottomClearance = 136.dp,
            cardWidth = 148.dp,
            showTouchPlayFab = true,
            useDesktopPointerStyle = false
        )
        ShellMode.TV -> IvidsLayoutMetrics(
            isCompactMobile = false,
            isTvMode = true,
            screenHorizontalPadding = 28.dp,
            contentBottomClearance = 36.dp,
            cardWidth = 172.dp,
            tvOverscanHorizontal = 18.dp,
            tvOverscanVertical = 10.dp,
            showTouchPlayFab = false,
            useDesktopPointerStyle = false
        )
        ShellMode.DESKTOP -> IvidsLayoutMetrics()
    }

/**
 * Evaluates whether a horizontal drag distance [offsetDp] exceeds [thresholdDp] toward an available
 * next or previous track target.
 */
internal fun resolveHorizontalSwipeAction(
    offsetDp: Float,
    thresholdDp: Float,
    canSkipPrevious: Boolean,
    canSkipNext: Boolean
): HorizontalSwipeAction = when {
    offsetDp <= -thresholdDp && canSkipNext -> HorizontalSwipeAction.SKIP_NEXT
    offsetDp >= thresholdDp && canSkipPrevious -> HorizontalSwipeAction.SKIP_PREVIOUS
    else -> HorizontalSwipeAction.NONE
}

/**
 * Returns true when a downward vertical swipe distance [offsetDp] meets the [thresholdDp] to
 * dismiss the expanded Now Playing sheet.
 */
internal fun shouldDismissVerticalSwipe(offsetDp: Float, thresholdDp: Float = 110f): Boolean =
    offsetDp >= thresholdDp

/**
 * Adaptive form-factor shell modes governing navigation chrome, player dock, and D-pad rings.
 */
enum class ShellMode {
    MOBILE,
    DESKTOP,
    TV
}

/**
 * Resolves the active [ShellMode] from user [layoutMode] preference, device Leanback status, [isDesktopPlatform],
 * [allowCompactOnDesktop], and unscaled viewport [widthDp] / [heightDp], keeping Desktop in [ShellMode.DESKTOP]
 * until initial maximized window bounds settle.
 */
fun resolveShellMode(
    layoutMode: LayoutMode,
    isTvDevice: Boolean,
    widthDp: Dp,
    heightDp: Dp = 900.dp,
    isDesktopPlatform: Boolean = false,
    allowCompactOnDesktop: Boolean = true
): ShellMode =
    when (layoutMode) {
        LayoutMode.MOBILE -> ShellMode.MOBILE
        LayoutMode.DESKTOP -> ShellMode.DESKTOP
        LayoutMode.TV -> ShellMode.TV
        LayoutMode.AUTO -> when {
            isTvDevice -> ShellMode.TV
            isDesktopPlatform && !allowCompactOnDesktop -> ShellMode.DESKTOP
            isDesktopPlatform && (widthDp <= 0.dp || heightDp <= 0.dp) -> ShellMode.DESKTOP
            widthDp < 600.dp || heightDp < 500.dp -> ShellMode.MOBILE
            else -> ShellMode.DESKTOP
        }
    }

/** Describes a primary sidebar or bottom navigation tab paired with its route matcher. */
internal data class NavEntry(
    val route: AppRoute,
    val labelKey: String,
    val icon: ImageVector,
    val matcher: (AppRoute) -> Boolean
)

/**
 * Adaptive root layout container providing [LocalLayoutMetrics] and rendering Desktop AbyssRail +
 * PlayerDeck, Mobile BottomBar + swipeable MiniPlayerBar, or TV navigation drawer.
 */
@Composable
fun AdaptiveAppShell(
    shellMode: ShellMode,
    currentRoute: AppRoute,
    canNavigateBack: Boolean,
    navigator: AppNavigator,
    playerState: PlayerUiState,
    playerViewModel: PlayerViewModel,
    playlists: List<Playlist>,
    searchFocusTrigger: Int,
    onHeaderSearchSubmit: (String) -> Unit,
    onCreatePlaylist: () -> Unit,
    modifier: Modifier = Modifier,
    headerSearchQuery: String = "",
    onHeaderSearchQueryChange: (String) -> Unit = {},
    activeDownloadCount: Int = 0,
    likedCount: Int = 0,
    isOnline: Boolean = true,
    onOpenOfflineLibrary: () -> Unit = { navigator.switchRootTab(AppRoute.Library) },
    onToggleMiniPlayer: (() -> Unit)? = null,
    nowPlayingExpanded: Boolean? = null,
    onNowPlayingExpandedChange: ((Boolean) -> Unit)? = null,
    onOpenLikedSongs: () -> Unit = { navigator.switchRootTab(AppRoute.Library) },
    onOpenPlaylist: (Long) -> Unit = { navigator.navigateTo(AppRoute.PlaylistDetail(it)) },
    richMetadataRepository: com.kenjigames.ividsmusic.domain.port.RichMetadataRepository? = null,
    subpagePreviewContent: (@Composable (route: AppRoute, sheetWidth: Dp, onBack: () -> Unit, onExpand: () -> Unit, onClose: () -> Unit) -> Unit)? = null,
    content: @Composable (AppRoute, ShellMode) -> Unit
) {
    var internalNowPlayingExpanded by remember { mutableStateOf(false) }
    val isNowPlayingExpanded = nowPlayingExpanded ?: internalNowPlayingExpanded
    val setNowPlayingExpanded: (Boolean) -> Unit = { expanded ->
        internalNowPlayingExpanded = expanded
        onNowPlayingExpandedChange?.invoke(expanded)
    }
    val layoutMetrics = remember(shellMode) { resolveLayoutMetrics(shellMode) }
    val transitionType by navigator.transitionType.collectAsState()

    CompositionLocalProvider(LocalLayoutMetrics provides layoutMetrics) {
        Box(modifier = modifier.fillMaxSize().background(IvidsColorTokens.ObsidianStage)) {
            when (shellMode) {
                ShellMode.MOBILE -> {
                    val density = LocalDensity.current
                    val imeBottomPx = WindowInsets.ime.getBottom(density)
                    val navBottomPx = WindowInsets.navigationBars.getBottom(density)
                    val imeVisible = imeBottomPx > navBottomPx
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .statusBarsPadding()
                            .displayCutoutPadding()
                            .then(if (imeVisible) Modifier.imePadding() else Modifier)
                    ) {
                        if (canNavigateBack) {
                            MobileTopHeader(
                                currentRoute = currentRoute,
                                onBack = { navigator.navigateBack() }
                            )
                        }
                        if (!isOnline) {
                            OfflineStatusStrip(onOpenOfflineLibrary = onOpenOfflineLibrary)
                        }
                        Box(modifier = Modifier.weight(1f).fillMaxWidth().clipToBounds()) {
                            AnimatedContent(
                                targetState = currentRoute,
                                contentKey = { it },
                                transitionSpec = {
                                    when (transitionType) {
                                        NavTransitionType.PUSH -> (
                                            slideInHorizontally(tween(260, easing = FastOutSlowInEasing)) { it } +
                                                fadeIn(tween(220))
                                            ) togetherWith (
                                            slideOutHorizontally(tween(260, easing = FastOutSlowInEasing)) { -it / 4 } +
                                                fadeOut(tween(180))
                                            )
                                        NavTransitionType.POP -> (
                                            slideInHorizontally(tween(240, easing = FastOutSlowInEasing)) { -it / 4 } +
                                                fadeIn(tween(200))
                                            ) togetherWith (
                                            slideOutHorizontally(tween(240, easing = FastOutSlowInEasing)) { it } +
                                                fadeOut(tween(180))
                                            )
                                        NavTransitionType.TAB, NavTransitionType.NONE ->
                                            fadeIn(tween(160)) togetherWith fadeOut(tween(120))
                                    }.using(SizeTransform(clip = false))
                                },
                                label = "MobileRouteTransition",
                                modifier = Modifier.fillMaxSize()
                            ) { animatedRoute ->
                                content(animatedRoute, shellMode)
                            }
                            if (!imeVisible) {
                                MiniPlayerHost(
                                    playerViewModel = playerViewModel,
                                    onExpand = { setNowPlayingExpanded(true) },
                                    modifier = Modifier
                                        .align(Alignment.BottomCenter)
                                        .padding(horizontal = 12.dp, vertical = 10.dp)
                                )
                            }
                        }
                        if (!imeVisible) {
                            MobileBottomBar(
                                currentRoute = currentRoute,
                                onSelectRoute = { navigator.switchRootTab(it) }
                            )
                        }
                    }
                }

                ShellMode.TV -> {
                    TvShellHost(
                        currentRoute = currentRoute,
                        canNavigateBack = canNavigateBack,
                        navigator = navigator,
                        playerViewModel = playerViewModel,
                        playlists = playlists,
                        likedCount = likedCount,
                        isOnline = isOnline,
                        onOpenOfflineLibrary = onOpenOfflineLibrary,
                        onOpenLikedSongs = onOpenLikedSongs,
                        onOpenPlaylist = onOpenPlaylist,
                        onCreatePlaylist = onCreatePlaylist,
                        onExpandNowPlaying = { setNowPlayingExpanded(true) },
                        subpagePreviewContent = subpagePreviewContent,
                        content = content
                    )
                }

                ShellMode.DESKTOP -> {
                    val backStack by navigator.backStack.collectAsState()
                    val navigationSeq by navigator.navigationSeq.collectAsState()
                    val activeSubpage = currentRoute.takeIf { it.isSubpage }
                    val baseRoute = backStack.lastOrNull { !it.isSubpage } ?: AppRoute.Home
                    val companionCoordinator = remember { ContextualSidebarCoordinator() }
                    SideEffect { companionCoordinator.syncOwnerRoute(currentRoute) }
                    val companionTarget by companionCoordinator.companionTarget.collectAsState()
                    var userCollapsedSeq by remember { mutableStateOf<Long?>(null) }
                    var userExpandedSeq by remember { mutableStateOf<Long?>(null) }
                    val railFocusRequester = remember { FocusRequester() }
                    val contentFocusRequester = remember { FocusRequester() }
                    val deckFocusRequester = remember { FocusRequester() }
                    val subpageExpanded = when {
                        activeSubpage == null -> false
                        userExpandedSeq == navigationSeq -> true
                        userCollapsedSeq == navigationSeq -> false
                        else -> (activeSubpage is AppRoute.SongDetail && !activeSubpage.preferSidebarOnDesktop) ||
                            (activeSubpage is AppRoute.Lyrics && !activeSubpage.preferSidebarOnDesktop)
                    }

                    BoxWithConstraints(
                        modifier = Modifier
                            .fillMaxSize()
                            .statusBarsPadding()
                            .navigationBarsPadding()
                            .displayCutoutPadding()
                            .imePadding()
                    ) {
                        val isExpandedRail = maxWidth >= 880.dp
                        val subpageSheetWidth = (maxWidth * 0.38f).coerceIn(360.dp, 460.dp)
                        val showDockedSubpage = activeSubpage != null && !subpageExpanded
                        val showLoopCompanion = activeSubpage != null &&
                            subpageExpanded &&
                            maxWidth >= 1000.dp &&
                            companionTarget != null &&
                            subpagePreviewContent != null

                        Column(modifier = Modifier.fillMaxSize()) {
                            Row(modifier = Modifier.weight(1f).fillMaxWidth()) {
                                @OptIn(ExperimentalComposeUiApi::class)
                                SidebarNavigationRail(
                                    currentRoute = currentRoute,
                                    expanded = isExpandedRail,
                                    isTv = false,
                                    onSelectRoute = { navigator.switchRootTab(it) },
                                    playlists = playlists,
                                    likedCount = likedCount,
                                    onOpenLikedSongs = onOpenLikedSongs,
                                    onOpenPlaylist = onOpenPlaylist,
                                    onCreatePlaylist = onCreatePlaylist,
                                    modifier = Modifier
                                        .focusRequester(railFocusRequester)
                                        .focusProperties {
                                            right = contentFocusRequester
                                            down = deckFocusRequester
                                        }
                                )
                                VerticalDivider(
                                    thickness = 1.dp,
                                    color = IvidsColorTokens.HairlineSubtle
                                )

                                Box(modifier = Modifier.weight(1f).fillMaxHeight().clipToBounds()) {
                                    Column(modifier = Modifier.fillMaxSize()) {
                                        DesktopTopBar(
                                            canNavigateBack = if (showDockedSubpage) {
                                                backStack.count { !it.isSubpage } > 1
                                            } else {
                                                canNavigateBack
                                            },
                                            isTv = false,
                                            searchFocusTrigger = searchFocusTrigger,
                                            syncedQuery = headerSearchQuery,
                                            onSearchQueryChange = onHeaderSearchQueryChange,
                                            onBack = { navigator.navigateBack() },
                                            onSearchSubmit = onHeaderSearchSubmit
                                        )
                                        if (!isOnline) {
                                            OfflineStatusStrip(onOpenOfflineLibrary = onOpenOfflineLibrary)
                                        }
                                        @OptIn(ExperimentalComposeUiApi::class)
                                        Box(
                                            modifier = Modifier
                                                .weight(1f)
                                                .fillMaxWidth()
                                                .clipToBounds()
                                                .focusRequester(contentFocusRequester)
                                                .focusProperties {
                                                    left = railFocusRequester
                                                    down = deckFocusRequester
                                                }
                                                .tvFocusGroup(isTvMode = false)
                                        ) {
                                            if (activeSubpage != null && subpageExpanded) {
                                                CompositionLocalProvider(
                                                    LocalExpandedSubpageCollapse provides {
                                                        userCollapsedSeq = navigationSeq
                                                        userExpandedSeq = null
                                                    },
                                                    LocalContextualSidebarCoordinator provides companionCoordinator
                                                ) {
                                                    if (showLoopCompanion) {
                                                        Row(modifier = Modifier.fillMaxSize()) {
                                                            Box(modifier = Modifier.weight(1f).fillMaxHeight().clipToBounds()) {
                                                                content(activeSubpage, shellMode)
                                                            }
                                                            companionTarget?.let { target ->
                                                                subpagePreviewContent?.invoke(
                                                                    target.route,
                                                                    subpageSheetWidth,
                                                                    { navigator.navigateBack() },
                                                                    {
                                                                        val nextRoute = when (val r = target.route) {
                                                                            is AppRoute.SongDetail -> r.copy(preferSidebarOnDesktop = false)
                                                                            is AppRoute.Lyrics -> r.copy(preferSidebarOnDesktop = false)
                                                                            else -> r
                                                                        }
                                                                        userCollapsedSeq = null
                                                                        userExpandedSeq = navigationSeq + 1L
                                                                        navigator.navigateTo(nextRoute)
                                                                    },
                                                                    { companionCoordinator.dismiss() }
                                                                )
                                                            }
                                                        }
                                                    } else {
                                                        content(activeSubpage, shellMode)
                                                    }
                                                }
                                            } else {
                                                val previousRoute = backStack.getOrNull(backStack.lastIndex - 1)
                                                val backdropRoute = if (
                                                    activeSubpage is AppRoute.Lyrics &&
                                                    previousRoute != null &&
                                                    previousRoute.isSubpage &&
                                                    previousRoute !is AppRoute.Lyrics
                                                ) {
                                                    previousRoute
                                                } else {
                                                    baseRoute
                                                }
                                                content(backdropRoute, shellMode)
                                            }
                                        }
                                    }

                                    androidx.compose.animation.AnimatedVisibility(
                                        visible = showDockedSubpage,
                                        enter = slideInHorizontally(tween(200, easing = FastOutSlowInEasing)) { it } + fadeIn(tween(160)),
                                        exit = slideOutHorizontally(tween(180, easing = FastOutSlowInEasing)) { it } + fadeOut(tween(140)),
                                        modifier = Modifier.align(Alignment.CenterEnd)
                                    ) {
                                        activeSubpage?.let { route ->
                                            if (subpagePreviewContent != null) {
                                                subpagePreviewContent(
                                                    route,
                                                    subpageSheetWidth,
                                                    { navigator.navigateBack() },
                                                    {
                                                        userExpandedSeq = navigationSeq
                                                        userCollapsedSeq = null
                                                    },
                                                    {
                                                        val previousRoute = backStack.getOrNull(backStack.lastIndex - 1)
                                                        if (route is AppRoute.Lyrics && previousRoute is AppRoute.SongDetail) {
                                                            userExpandedSeq = null
                                                            userCollapsedSeq = null
                                                            navigator.navigateBack()
                                                        } else {
                                                            navigator.closeSubpages()
                                                        }
                                                    }
                                                )
                                            } else {
                                                DesktopSubpageSideSheet(
                                                    sheetWidth = subpageSheetWidth,
                                                    onBack = { navigator.navigateBack() },
                                                    onExpand = {
                                                        userExpandedSeq = navigationSeq
                                                        userCollapsedSeq = null
                                                    },
                                                    onClose = { navigator.closeSubpages() }
                                                ) {
                                                    content(route, shellMode)
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            HorizontalDivider(
                                thickness = 1.dp,
                                color = IvidsColorTokens.HairlineSubtle
                            )
                            DesktopPlayerHost(
                                playerViewModel = playerViewModel,
                                queueOpen = currentRoute is AppRoute.Queue,
                                lyricsOpen = currentRoute is AppRoute.Lyrics,
                                onToggleMiniPlayer = onToggleMiniPlayer,
                                onOpenNowPlayingStage = null,
                                modifier = Modifier
                                    .focusRequester(deckFocusRequester)
                                    .focusProperties { up = contentFocusRequester },
                                onToggleQueue = {
                                    if (currentRoute is AppRoute.Queue) {
                                        navigator.closeSubpages()
                                    } else {
                                        navigator.navigateTo(AppRoute.Queue)
                                    }
                                },
                                onOpenArtist = { id, name ->
                                    navigator.navigateTo(AppRoute.ArtistDetail(id, name))
                                },
                                onOpenSongDetail = { id ->
                                    if (activeSubpage is AppRoute.SongDetail && activeSubpage.trackId == id) {
                                        return@DesktopPlayerHost
                                    }
                                    if (activeSubpage != null && subpageExpanded) {
                                        companionCoordinator.openInCompanionSidebar(
                                            AppRoute.SongDetail(id, preferSidebarOnDesktop = true)
                                        )
                                        return@DesktopPlayerHost
                                    }
                                    userCollapsedSeq = null
                                    userExpandedSeq = null
                                    navigator.navigateTo(AppRoute.SongDetail(id, preferSidebarOnDesktop = true))
                                },
                                onOpenLyrics = { id ->
                                    if (activeSubpage is AppRoute.Lyrics && activeSubpage.trackId == id) {
                                        navigator.navigateBack()
                                        return@DesktopPlayerHost
                                    }
                                    if (activeSubpage != null && subpageExpanded) {
                                        companionCoordinator.openInCompanionSidebar(
                                            AppRoute.Lyrics(id, preferSidebarOnDesktop = true)
                                        )
                                        return@DesktopPlayerHost
                                    }
                                    userCollapsedSeq = null
                                    userExpandedSeq = null
                                    navigator.navigateTo(AppRoute.Lyrics(id, preferSidebarOnDesktop = true))
                                }
                            )
                        }
                    }
                }
            }

            AnimatedVisibility(
                visible = (shellMode == ShellMode.MOBILE || shellMode == ShellMode.TV) && isNowPlayingExpanded,
                enter = slideInVertically { it } + fadeIn(),
                exit = slideOutVertically { it } + fadeOut()
            ) {
                NowPlayingSheetHost(
                    playerViewModel = playerViewModel,
                    playlists = playlists,
                    richMetadataRepository = richMetadataRepository,
                    onCreatePlaylist = onCreatePlaylist,
                    onOpenArtist = { id, name -> navigator.navigateTo(AppRoute.ArtistDetail(id, name)) },
                    onOpenSongDetail = { id ->
                        setNowPlayingExpanded(false)
                        navigator.navigateTo(AppRoute.SongDetail(id))
                    },
                    onDismiss = { setNowPlayingExpanded(false) }
                )
            }
        }
    }
}

/**
 * Dedicated 10-foot Android TV shell hosting a focus-expanding [TvNavigationRail] overlay,
 * immersive full-height browsing stage without desktop bottom player chrome, floating top-right
 * [TvNowPlayingPill], and automatic full-screen [TvNowPlayingStage] expansion when playback starts.
 */
@Composable
private fun TvShellHost(
    currentRoute: AppRoute,
    canNavigateBack: Boolean,
    navigator: AppNavigator,
    playerViewModel: PlayerViewModel,
    playlists: List<Playlist>,
    likedCount: Int,
    isOnline: Boolean,
    onOpenOfflineLibrary: () -> Unit,
    onOpenLikedSongs: () -> Unit,
    onOpenPlaylist: (Long) -> Unit,
    onCreatePlaylist: () -> Unit,
    onExpandNowPlaying: () -> Unit,
    subpagePreviewContent: (@Composable (route: AppRoute, sheetWidth: Dp, onBack: () -> Unit, onExpand: () -> Unit, onClose: () -> Unit) -> Unit)?,
    content: @Composable (AppRoute, ShellMode) -> Unit
) {
    val metrics = LocalLayoutMetrics.current
    val backStack by navigator.backStack.collectAsState()
    val navigationSeq by navigator.navigationSeq.collectAsState()
    val activeSubpage = currentRoute.takeIf { it.isSubpage }
    val baseRoute = backStack.lastOrNull { !it.isSubpage } ?: AppRoute.Home
    var userCollapsedSeq by remember { mutableStateOf<Long?>(null) }
    var userExpandedSeq by remember { mutableStateOf<Long?>(null) }
    val railFocusRequester = remember { FocusRequester() }
    val contentFocusRequester = remember { FocusRequester() }
    val subpageExpanded = when {
        activeSubpage == null -> false
        userExpandedSeq == navigationSeq -> true
        userCollapsedSeq == navigationSeq -> false
        else -> (activeSubpage is AppRoute.SongDetail && !activeSubpage.preferSidebarOnDesktop) ||
            (activeSubpage is AppRoute.Lyrics && !activeSubpage.preferSidebarOnDesktop)
    }

    val livePlayerState by playerViewModel.uiState.collectAsState()
    val tvStatusState = remember(
        livePlayerState.currentTrack,
        livePlayerState.isPlaying,
        livePlayerState.isBuffering,
        livePlayerState.isResolving
    ) {
        PlayerUiState(
            currentTrack = livePlayerState.currentTrack,
            isPlaying = livePlayerState.isPlaying,
            isBuffering = livePlayerState.isBuffering,
            isResolving = livePlayerState.isResolving
        )
    }

    LaunchedEffect(playerViewModel) {
        playerViewModel.playbackStartedEvents.collect {
            onExpandNowPlaying()
        }
    }

    LaunchedEffect(Unit) {
        runCatching { contentFocusRequester.requestFocus() }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .displayCutoutPadding()
            .imePadding()
    ) {
        val showDockedSubpage = activeSubpage != null && !subpageExpanded
        val subpageSheetWidth = (maxWidth * 0.40f).coerceIn(360.dp, 460.dp)
        val effectiveBack = if (showDockedSubpage) {
            backStack.count { !it.isSubpage } > 1
        } else {
            canNavigateBack
        }
        val renderedRoute = when {
            activeSubpage != null && subpageExpanded -> activeSubpage
            activeSubpage == null -> currentRoute
            else -> {
                val previousRoute = backStack.getOrNull(backStack.lastIndex - 1)
                if (activeSubpage is AppRoute.Lyrics &&
                    previousRoute != null &&
                    previousRoute.isSubpage &&
                    previousRoute !is AppRoute.Lyrics
                ) {
                    previousRoute
                } else {
                    baseRoute
                }
            }
        }
        val isHomeBackdrop = renderedRoute is AppRoute.Home

        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(start = TV_COLLAPSED_RAIL_WIDTH + metrics.tvOverscanHorizontal)
                .clipToBounds()
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                if (!isOnline) {
                    OfflineStatusStrip(onOpenOfflineLibrary = onOpenOfflineLibrary)
                }
                if (!isHomeBackdrop) {
                    TvTopOverlayBar(
                        canNavigateBack = effectiveBack,
                        playerState = tvStatusState,
                        onBack = { navigator.navigateBack() },
                        onOpenNowPlaying = onExpandNowPlaying
                    )
                }
                @OptIn(ExperimentalComposeUiApi::class)
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .clipToBounds()
                        .focusRequester(contentFocusRequester)
                        .focusProperties { left = railFocusRequester }
                        .tvFocusGroup(isTvMode = true)
                ) {
                    if (activeSubpage != null && subpageExpanded) {
                        CompositionLocalProvider(
                            LocalExpandedSubpageCollapse provides {
                                userCollapsedSeq = navigationSeq
                                userExpandedSeq = null
                            }
                        ) {
                            content(activeSubpage, ShellMode.TV)
                        }
                    } else {
                        content(renderedRoute, ShellMode.TV)
                    }
                }
            }

            if (isHomeBackdrop) {
                TvTopOverlayBar(
                    canNavigateBack = effectiveBack,
                    playerState = tvStatusState,
                    onBack = { navigator.navigateBack() },
                    onOpenNowPlaying = onExpandNowPlaying,
                    modifier = Modifier.align(Alignment.TopCenter)
                )
            }

            AnimatedVisibility(
                visible = showDockedSubpage,
                enter = slideInHorizontally(tween(200, easing = FastOutSlowInEasing)) { it } + fadeIn(tween(160)),
                exit = slideOutHorizontally(tween(180, easing = FastOutSlowInEasing)) { it } + fadeOut(tween(140)),
                modifier = Modifier.align(Alignment.CenterEnd)
            ) {
                activeSubpage?.let { route ->
                    if (subpagePreviewContent != null) {
                        subpagePreviewContent(
                            route,
                            subpageSheetWidth,
                            { navigator.navigateBack() },
                            {
                                userExpandedSeq = navigationSeq
                                userCollapsedSeq = null
                            },
                            {
                                val previousRoute = backStack.getOrNull(backStack.lastIndex - 1)
                                if (route is AppRoute.Lyrics && previousRoute is AppRoute.SongDetail) {
                                    userExpandedSeq = null
                                    userCollapsedSeq = null
                                    navigator.navigateBack()
                                } else {
                                    navigator.closeSubpages()
                                }
                            }
                        )
                    } else {
                        DesktopSubpageSideSheet(
                            sheetWidth = subpageSheetWidth,
                            onBack = { navigator.navigateBack() },
                            onExpand = {
                                userExpandedSeq = navigationSeq
                                userCollapsedSeq = null
                            },
                            onClose = { navigator.closeSubpages() }
                        ) {
                            content(route, ShellMode.TV)
                        }
                    }
                }
            }
        }

        TvNavigationRail(
            currentRoute = currentRoute,
            playerState = tvStatusState,
            onSelectRoute = { navigator.switchRootTab(it) },
            onOpenNowPlaying = onExpandNowPlaying,
            playlists = playlists,
            likedCount = likedCount,
            onOpenLikedSongs = onOpenLikedSongs,
            onOpenPlaylist = onOpenPlaylist,
            onCreatePlaylist = onCreatePlaylist,
            selectedItemFocusRequester = railFocusRequester,
            modifier = Modifier
                .align(Alignment.CenterStart)
                .focusProperties { right = contentFocusRequester }
        )
    }
}

/**
 * Isolates live 250ms playback state collection for [MiniPlayerBar] so screens underneath do
 * not recompose on progress ticks.
 */
@Composable
private fun MiniPlayerHost(
    playerViewModel: PlayerViewModel,
    onExpand: () -> Unit,
    modifier: Modifier = Modifier
) {
    val liveState by playerViewModel.uiState.collectAsState()
    if (liveState.currentTrack != null) {
        MiniPlayerBar(
            playerState = liveState,
            onExpand = onExpand,
            onTogglePlayPause = playerViewModel::togglePlayPause,
            onToggleLike = playerViewModel::toggleLikeCurrent,
            onRetry = playerViewModel::retryCurrent,
            onSkipPrevious = playerViewModel::previous,
            onSkipNext = playerViewModel::next,
            modifier = modifier
        )
    }
}

/**
 * Isolates live 250ms playback state collection for [DesktopPlayerDeck] so desktop rail and
 * active discovery screens never recompose on scrubber position ticks.
 */
@Composable
private fun DesktopPlayerHost(
    playerViewModel: PlayerViewModel,
    queueOpen: Boolean,
    lyricsOpen: Boolean,
    onToggleQueue: () -> Unit,
    onOpenArtist: (artistId: String, artistName: String) -> Unit,
    onOpenSongDetail: (trackId: String) -> Unit,
    onOpenLyrics: (trackId: String) -> Unit,
    onToggleMiniPlayer: (() -> Unit)? = null,
    onOpenNowPlayingStage: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val liveState by playerViewModel.uiState.collectAsState()
    DesktopPlayerDeck(
        playerState = liveState,
        queueOpen = queueOpen,
        lyricsOpen = lyricsOpen,
        onToggleQueue = onToggleQueue,
        onOpenArtist = onOpenArtist,
        onOpenSongDetail = onOpenSongDetail,
        onOpenLyrics = onOpenLyrics,
        onToggleMiniPlayer = onToggleMiniPlayer,
        onOpenNowPlayingStage = onOpenNowPlayingStage,
        playerViewModel = playerViewModel,
        modifier = modifier
    )
}

/**
 * Displays a compact offline-mode indicator strip with a quick button to jump to downloaded tracks.
 */
@Composable
private fun OfflineStatusStrip(
    onOpenOfflineLibrary: () -> Unit
) {
    val strings = LocalStrings.current
    Surface(
        color = IvidsColorTokens.RecessedTrough,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 7.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.CloudOff,
                    contentDescription = null,
                    tint = IvidsColorTokens.WarningAmber,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = strings["offline_mode_banner"],
                    style = MaterialTheme.typography.labelMedium,
                    color = IvidsColorTokens.ChalkInk
                )
            }
            IvidsTonalPill(
                onClick = onOpenOfflineLibrary,
                baseColor = IvidsColorTokens.GlassSurface,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
            ) {
                Text(
                    text = strings["offline_only"],
                    style = MaterialTheme.typography.labelSmall,
                    color = IvidsColorTokens.PrimaryCyan
                )
            }
        }
    }
}

/**
 * Isolates live 250ms playback telemetry for the expandable [NowPlayingSheet] overlay.
 */
@Composable
private fun NowPlayingSheetHost(
    playerViewModel: PlayerViewModel,
    playlists: List<Playlist>,
    richMetadataRepository: com.kenjigames.ividsmusic.domain.port.RichMetadataRepository? = null,
    onCreatePlaylist: () -> Unit,
    onOpenArtist: (artistId: String, artistName: String) -> Unit,
    onOpenSongDetail: (trackId: String) -> Unit,
    onDismiss: () -> Unit
) {
    val liveState by playerViewModel.uiState.collectAsState()
    NowPlayingSheet(
        playerState = liveState,
        playlists = playlists,
        playerViewModel = playerViewModel,
        richMetadataRepository = richMetadataRepository,
        onCreatePlaylist = onCreatePlaylist,
        onOpenArtist = onOpenArtist,
        onOpenSongDetail = onOpenSongDetail,
        onDismiss = onDismiss
    )
}

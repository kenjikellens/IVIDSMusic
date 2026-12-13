package com.kenjigames.ividsmusic

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.LocalWindowExceptionHandlerFactory
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowExceptionHandler
import androidx.compose.ui.window.WindowExceptionHandlerFactory
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import com.kenjigames.ividsmusic.data.local.AppStorageDirectories
import com.kenjigames.ividsmusic.data.stream.DesktopNativeToolsManager
import com.kenjigames.ividsmusic.data.stream.NewPipeStreamResolver
import com.kenjigames.ividsmusic.data.stream.YtDlpDesktopResolver
import com.kenjigames.ividsmusic.di.initKoin
import com.kenjigames.ividsmusic.domain.port.AudioEngine
import com.kenjigames.ividsmusic.domain.port.PreferencesRepository
import com.kenjigames.ividsmusic.platform.DesktopLifecycleCoordinator
import com.kenjigames.ividsmusic.player.desktop.DesktopAudioPrefetcher
import com.kenjigames.ividsmusic.resources.Res
import com.kenjigames.ividsmusic.resources.ic_ivids_brand
import com.kenjigames.ividsmusic.ui.i18n.LocalizationManager
import com.kenjigames.ividsmusic.ui.input.TextInputShortcutGuard
import com.kenjigames.ividsmusic.ui.navigation.AppNavigator
import com.kenjigames.ividsmusic.ui.navigation.AppRoute
import com.kenjigames.ividsmusic.ui.player.PlayerViewModel
import com.kenjigames.ividsmusic.ui.shell.DesktopMiniPlayerWindow
import com.kenjigames.ividsmusic.ui.shell.applyWindowsDarkTitleBar
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.jetbrains.compose.resources.painterResource
import org.koin.compose.KoinContext
import java.io.File
import kotlin.system.exitProcess

/**
 * Configures JVM, Skiko, and Swing `#090909` surface defaults before AWT initializes so Windows
 * fractional HiDPI displays render crisply without an initial white flash.
 */
private fun configureDesktopRenderingHints() {
    System.setProperty("sun.java2d.dpiaware", "true")
    System.setProperty("sun.java2d.uiScale.enabled", "true")
    System.setProperty("awt.useSystemAAFontSettings", "lcd")
    System.setProperty("swing.aatext", "true")
    System.setProperty("skiko.vsync.enabled", "true")
    val obsidian = java.awt.Color(9, 9, 9)
    javax.swing.UIManager.put("control", obsidian)
    javax.swing.UIManager.put("window", obsidian)
    javax.swing.UIManager.put("background", obsidian)
    javax.swing.UIManager.put("Panel.background", obsidian)
    javax.swing.UIManager.put("RootPane.background", obsidian)
    javax.swing.UIManager.put("Viewport.background", obsidian)
}

/**
 * Windows Desktop JVM entrypoint bootstrapping [DesktopLifecycleCoordinator], Koin DI, locale
 * pre-loading, native tool warm-up, Compose Desktop Window, Mini-Player, and keyboard shortcuts.
 */
fun main() {
    configureDesktopRenderingHints()
    val directories = resolveDesktopDirectories()
    val lifecycle = DesktopLifecycleCoordinator(File(directories.filesDir))
    if (!lifecycle.tryAcquireSingleInstance()) return

    val koin = initKoin(directories).koin
    val preferencesRepository = koin.get<PreferencesRepository>()
    val localizationManager = koin.get<LocalizationManager>()
    runBlocking {
        withTimeoutOrNull(1_500L) {
            localizationManager.initialize(preferencesRepository.preferences.first().languageCode)
        }
    }

    val playerViewModel = koin.get<PlayerViewModel>()
    val navigator = koin.get<AppNavigator>()
    val audioEngine = koin.get<AudioEngine>()
    val toolsManager = koin.get<DesktopNativeToolsManager>()
    val ytDlpResolver = koin.get<YtDlpDesktopResolver>()
    val newPipeResolver = koin.getOrNull<NewPipeStreamResolver>()
    val backgroundScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    backgroundScope.launch {
        runCatching { DesktopAudioPrefetcher.warmUpRuntime() }
        runCatching { newPipeResolver?.warmUp() }
        toolsManager.ensureToolsReady(
            ytDlpCurrentPath = ytDlpResolver.findYtDlpExecutable(),
            ffmpegCurrentPath = DesktopAudioPrefetcher.findAvailableFfmpegPath()
        )
    }

    val initialBounds = lifecycle.boundsStore.load()

    application {
        var searchFocusTrigger by remember { mutableIntStateOf(0) }
        var nowPlayingExpanded by remember { mutableStateOf(false) }
        var windowVisible by remember { mutableStateOf(false) }
        var miniPlayerOpen by remember { mutableStateOf(false) }
        val windowState = rememberWindowState(
            placement = WindowPlacement.Maximized,
            width = initialBounds.widthDp.dp,
            height = initialBounds.heightDp.dp,
            position = if (initialBounds.xDp != null && initialBounds.yDp != null) {
                WindowPosition.Absolute(initialBounds.xDp.dp, initialBounds.yDp.dp)
            } else {
                WindowPosition.Aligned(Alignment.Center)
            }
        )

        /** Restores and focuses the main Desktop window from system tray or duplicate launch signals. */
        fun showMainWindow(): Boolean {
            windowVisible = true
            miniPlayerOpen = false
            return lifecycle.restoreSwingWindow()
        }

        /** Performs clean persistence and teardown across all Desktop services and exits. */
        fun performShutdown() {
            lifecycle.shutdown(
                placement = windowState.placement,
                widthDp = windowState.size.width,
                heightDp = windowState.size.height,
                position = windowState.position,
                playerViewModel = playerViewModel,
                audioEngine = audioEngine,
                backgroundScope = backgroundScope
            )
            exitApplication()
            exitProcess(0)
        }

        LaunchedEffect(Unit) {
            Thread.setDefaultUncaughtExceptionHandler { _, throwable ->
                throwable.printStackTrace()
                lifecycle.handleFatalUiError(throwable)
            }
            lifecycle.startDesktopServices(
                strings = localizationManager.strings.value,
                playerViewModel = playerViewModel,
                onShowWindow = ::showMainWindow,
                onQuitRequested = ::performShutdown
            )
        }

        @OptIn(ExperimentalComposeUiApi::class)
        val exceptionHandlerFactory = remember {
            WindowExceptionHandlerFactory { window ->
                WindowExceptionHandler { throwable ->
                    throwable.printStackTrace()
                    lifecycle.handleFatalUiError(throwable)
                    runCatching { window.dispose() }
                    javax.swing.JOptionPane.showMessageDialog(
                        null,
                        throwable.localizedMessage ?: throwable::class.simpleName ?: "Unexpected UI error",
                        "IVIDS Music Error",
                        javax.swing.JOptionPane.ERROR_MESSAGE
                    )
                    runCatching { audioEngine.release() }
                    exitProcess(1)
                }
            }
        }

        LaunchedEffect(preferencesRepository) {
            preferencesRepository.preferences.collectLatest { prefs ->
                val live = playerViewModel.uiState.value
                lifecycle.syncPreferences(
                    minimizeToTray = prefs.minimizeToTrayOnClose,
                    discordEnabled = prefs.discordRichPresenceEnabled,
                    activeTrack = live.currentTrack,
                    isPlaying = live.isPlaying
                )
            }
        }

        LaunchedEffect(playerViewModel) {
            playerViewModel.uiState.collectLatest { state ->
                lifecycle.syncPlaybackState(
                    track = state.currentTrack,
                    isPlaying = state.isPlaying,
                    strings = localizationManager.strings.value
                )
            }
        }

        @OptIn(ExperimentalComposeUiApi::class)
        CompositionLocalProvider(LocalWindowExceptionHandlerFactory provides exceptionHandlerFactory) {
            if (miniPlayerOpen) {
                KoinContext(context = koin) {
                    DesktopMiniPlayerWindow(
                        playerViewModel = playerViewModel,
                        onRestoreMainWindow = { showMainWindow() },
                        onCloseMiniPlayer = { miniPlayerOpen = false }
                    )
                }
            }

            Window(
            onCloseRequest = {
                val shouldExit = lifecycle.shouldExitOnClose(
                    placement = windowState.placement,
                    widthDp = windowState.size.width,
                    heightDp = windowState.size.height,
                    position = windowState.position,
                    playerViewModel = playerViewModel
                )
                if (shouldExit) performShutdown() else windowVisible = false
            },
            visible = windowVisible,
            title = "IVIDS Music",
            state = windowState,
            icon = painterResource(Res.drawable.ic_ivids_brand),
            onPreviewKeyEvent = { event ->
                if (event.type != KeyEventType.KeyDown) return@Window false
                when {
                    event.isCtrlPressed && event.key == Key.K -> {
                        searchFocusTrigger += 1
                        if (navigator.currentRoute !is AppRoute.Search) navigator.navigateTo(AppRoute.Search())
                        true
                    }
                    event.key == Key.Escape && nowPlayingExpanded -> {
                        nowPlayingExpanded = false
                        true
                    }
                    event.key == Key.MediaPlayPause -> { playerViewModel.togglePlayPause(); true }
                    event.key == Key.MediaPlay -> { if (!playerViewModel.uiState.value.isPlaying) playerViewModel.togglePlayPause(); true }
                    event.key == Key.MediaPause || event.key == Key.MediaStop -> { if (playerViewModel.uiState.value.isPlaying) playerViewModel.togglePlayPause(); true }
                    event.key == Key.MediaNext -> { playerViewModel.next(); true }
                    event.key == Key.MediaPrevious -> { playerViewModel.previous(); true }
                    event.key == Key.VolumeMute -> { playerViewModel.toggleMute(); true }
                    else -> false
                }
            },
            onKeyEvent = { event ->
                if (event.type != KeyEventType.KeyDown ||
                    TextInputShortcutGuard.isTyping() ||
                    event.isCtrlPressed || event.isAltPressed || event.isMetaPressed
                ) {
                    return@Window false
                }
                when (event.key) {
                    Key.Spacebar -> { playerViewModel.togglePlayPause(); true }
                    Key.M -> { playerViewModel.toggleMute(); true }
                    Key.S -> { playerViewModel.toggleShuffle(); true }
                    Key.R -> { playerViewModel.cycleRepeatMode(); true }
                    Key.L -> { playerViewModel.toggleLikeCurrent(); true }
                    Key.DirectionLeft -> {
                        if (event.isShiftPressed) playerViewModel.previous() else playerViewModel.seekRelative(-5_000L)
                        true
                    }
                    Key.DirectionRight -> {
                        if (event.isShiftPressed) playerViewModel.next() else playerViewModel.seekRelative(5_000L)
                        true
                    }
                    else -> false
                }
            }
        ) {
            SideEffect {
                val obsidianAwt = java.awt.Color(9, 9, 9)
                if (window.background != obsidianAwt) window.background = obsidianAwt
                if (window.contentPane.background != obsidianAwt) window.contentPane.background = obsidianAwt
                window.rootPane?.let { if (it.background != obsidianAwt) it.background = obsidianAwt }
                window.layeredPane?.let { if (it.background != obsidianAwt) it.background = obsidianAwt }
            }
            LaunchedEffect(window) {
                lifecycle.attachWindow(window)
                applyWindowsDarkTitleBar(window)
                windowVisible = true
            }
            KoinContext(context = koin) {
                IvidsApp(
                    searchFocusTrigger = searchFocusTrigger,
                    nowPlayingExpanded = nowPlayingExpanded,
                    onNowPlayingExpandedChange = { nowPlayingExpanded = it },
                    onToggleMiniPlayer = { miniPlayerOpen = !miniPlayerOpen }
                )
            }
        }
        }
    }
}

/** Resolves Windows/JVM user-local cache, database, saved offline tracks, and bundled tools directories. */
private fun resolveDesktopDirectories(): AppStorageDirectories {
    val appDataRoot = System.getenv("LOCALAPPDATA")?.takeIf { it.isNotBlank() }
        ?: System.getProperty("user.home")
    val baseDir = File(appDataRoot, "IVIDSMusic").apply { mkdirs() }
    val cacheDir = File(baseDir, "cache").apply { mkdirs() }
    val filesDir = File(baseDir, "data").apply { mkdirs() }
    val savedDir = File(baseDir, "saved").apply { mkdirs() }
    val composeResourcesDir = System.getProperty("compose.application.resources.dir")?.takeIf { it.isNotBlank() }
    val devResourcesDir = File("composeApp/resources/windows").takeIf { it.exists() }?.absolutePath
    return AppStorageDirectories(
        cacheDir = cacheDir.absolutePath,
        filesDir = filesDir.absolutePath,
        savedDir = savedDir.absolutePath,
        bundledToolsDir = composeResourcesDir ?: devResourcesDir
    )
}

package com.kenjigames.ividsmusic.platform

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.WindowPosition
import com.kenjigames.ividsmusic.domain.model.AudioEngineCommand
import com.kenjigames.ividsmusic.domain.model.Track
import com.kenjigames.ividsmusic.domain.port.AudioEngine
import com.kenjigames.ividsmusic.ui.i18n.AppStrings
import com.kenjigames.ividsmusic.ui.player.PlayerViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.koin.core.context.stopKoin
import java.awt.Frame
import java.awt.Window
import java.io.File
import javax.swing.SwingUtilities

/**
 * Coordinates the Windows Desktop application lifecycle across [DesktopSingleInstanceGuard],
 * [DesktopTrayCoordinator], [WindowsSmtcBridge], [DiscordRichPresenceService], and [DesktopWindowBoundsStore]
 * so `Main.kt` stays a clean declarative shell entrypoint.
 */
class DesktopLifecycleCoordinator(
    private val dataDir: File
) {
    private val singleInstanceGuard = DesktopSingleInstanceGuard(dataDir)
    private val trayCoordinator = DesktopTrayCoordinator()
    private val smtcBridge = WindowsSmtcBridge()
    private val discordRpc = DiscordRichPresenceService()
    val boundsStore = DesktopWindowBoundsStore(File(dataDir, "window_bounds.json"))

    @Volatile
    private var swingWindow: Window? = null
    @Volatile
    private var minimizeToTrayOnClose: Boolean = true
    private var onShowCallback: (() -> Boolean)? = null

    /**
     * Claims the single-instance lock or signals an existing window to restore and return `false`.
     */
    fun tryAcquireSingleInstance(): Boolean =
        singleInstanceGuard.acquireOrSignalExisting { onShowCallback?.invoke() ?: false }

    /**
     * Binds the active AWT/Compose [window] reference for foreground restoration from tray or duplicate launches.
     */
    fun attachWindow(window: Window) {
        swingWindow = window
    }

    /**
     * Installs system tray menu actions and Windows global hardware media hotkeys.
     */
    fun startDesktopServices(
        strings: AppStrings,
        playerViewModel: PlayerViewModel,
        onShowWindow: () -> Boolean,
        onQuitRequested: () -> Unit
    ) {
        onShowCallback = onShowWindow
        trayCoordinator.install(
            openLabel = strings["tray_open"],
            playPauseLabel = strings["play"],
            nextLabel = strings["next"],
            previousLabel = strings["previous"],
            quitLabel = strings["tray_quit"],
            onShowWindow = { onShowWindow() },
            onTogglePlayPause = playerViewModel::togglePlayPause,
            onNext = playerViewModel::next,
            onPrevious = playerViewModel::previous,
            onQuit = onQuitRequested
        )
        smtcBridge.start { command ->
            when (command) {
                AudioEngineCommand.TOGGLE_PLAY_PAUSE -> playerViewModel.togglePlayPause()
                AudioEngineCommand.NEXT -> playerViewModel.next()
                AudioEngineCommand.PREVIOUS -> playerViewModel.previous()
                AudioEngineCommand.PAUSE -> if (playerViewModel.uiState.value.isPlaying) {
                    playerViewModel.togglePlayPause()
                }
            }
        }
    }

    /**
     * Restores and brings the attached [Window] to the foreground on the Swing EDT; returns `false`
     * when the underlying window has already been disposed.
     */
    fun restoreSwingWindow(): Boolean {
        val win = swingWindow ?: return false
        if (!win.isDisplayable) return false
        SwingUtilities.invokeLater {
            if (win is Frame && (win.extendedState and Frame.ICONIFIED) != 0) {
                win.extendedState = win.extendedState and Frame.ICONIFIED.inv()
            }
            win.isVisible = true
            win.toFront()
            win.requestFocus()
        }
        return true
    }

    /**
     * Writes diagnostic crash details for [throwable] into `last_crash.log` and immediately releases
     * tray, global hotkeys, and the single-instance lock so future launches are never deadlocked.
     */
    fun handleFatalUiError(throwable: Throwable) {
        runCatching {
            dataDir.mkdirs()
            val timestamp = java.time.Instant.now().toString()
            File(dataDir, "last_crash.log").writeText("[$timestamp]\n${throwable.stackTraceToString()}")
        }
        runCatching { smtcBridge.stop() }
        runCatching { trayCoordinator.dispose() }
        runCatching { singleInstanceGuard.release() }
    }

    /**
     * Updates system tray close preference and Discord Rich Presence enablement.
     */
    suspend fun syncPreferences(
        minimizeToTray: Boolean,
        discordEnabled: Boolean,
        activeTrack: Track?,
        isPlaying: Boolean
    ) {
        minimizeToTrayOnClose = minimizeToTray
        discordRpc.setEnabled(discordEnabled, activeTrack, isPlaying)
    }

    /**
     * Synchronizes system tray tooltip and Discord Rich Presence with active playback metadata.
     */
    suspend fun syncPlaybackState(
        track: Track?,
        isPlaying: Boolean,
        strings: AppStrings
    ) {
        trayCoordinator.updatePlaybackState(
            title = track?.title,
            artist = track?.artist,
            isPlaying = isPlaying,
            playLabel = strings["play"],
            pauseLabel = strings["pause"]
        )
        discordRpc.updatePresence(track, isPlaying)
    }

    /**
     * Persists window bounds and playback session on close (`X`); hides to system tray when enabled,
     * or returns `true` when the caller should run full application shutdown.
     */
    fun shouldExitOnClose(
        placement: WindowPlacement,
        widthDp: Dp,
        heightDp: Dp,
        position: WindowPosition,
        playerViewModel: PlayerViewModel
    ): Boolean {
        if (placement == WindowPlacement.Floating) {
            boundsStore.save(widthDp, heightDp, position)
        }
        runCatching { runBlocking { playerViewModel.saveSessionNow() } }
        return !(minimizeToTrayOnClose && trayCoordinator.isInstalled)
    }

    /**
     * Deterministically saves bounds/session and releases tray, hotkeys, IPC, audio engine, and Koin.
     */
    fun shutdown(
        placement: WindowPlacement,
        widthDp: Dp,
        heightDp: Dp,
        position: WindowPosition,
        playerViewModel: PlayerViewModel,
        audioEngine: AudioEngine,
        backgroundScope: CoroutineScope
    ) {
        if (placement == WindowPlacement.Floating) {
            boundsStore.save(widthDp, heightDp, position)
        }
        runCatching { runBlocking { playerViewModel.saveSessionNow() } }
        runCatching { runBlocking { discordRpc.clearAndDisconnect() } }
        runCatching { smtcBridge.stop() }
        runCatching { trayCoordinator.dispose() }
        runCatching { singleInstanceGuard.release() }
        runCatching { backgroundScope.cancel() }
        runCatching { audioEngine.release() }
        runCatching { stopKoin() }
    }
}

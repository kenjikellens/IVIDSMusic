package com.kenjigames.ividsmusic.platform

import java.awt.Color
import java.awt.Graphics2D
import java.awt.Image
import java.awt.MenuItem
import java.awt.PopupMenu
import java.awt.RenderingHints
import java.awt.SystemTray
import java.awt.TrayIcon
import java.awt.image.BufferedImage
import javax.imageio.ImageIO
import javax.swing.SwingUtilities

/**
 * Manages the Windows Desktop system tray icon, live playback tooltip, and AWT context menu
 * so closing the main window can keep audio playing silently in the background.
 */
class DesktopTrayCoordinator {
    private var trayIcon: TrayIcon? = null
    private var playPauseItem: MenuItem? = null

    /** Returns `true` when the system tray icon is currently installed and active. */
    val isInstalled: Boolean
        get() = trayIcon != null

    /**
     * Installs the system tray icon with localized [labels] and playback/window callbacks.
     * Safe no-op on environments where [SystemTray.isSupported] is `false`.
     */
    fun install(
        openLabel: String,
        playPauseLabel: String,
        nextLabel: String,
        previousLabel: String,
        quitLabel: String,
        onShowWindow: () -> Unit,
        onTogglePlayPause: () -> Unit,
        onNext: () -> Unit,
        onPrevious: () -> Unit,
        onQuit: () -> Unit
    ) {
        if (!SystemTray.isSupported() || trayIcon != null) return
        SwingUtilities.invokeLater {
            runCatching {
                val popup = PopupMenu()
                val openItem = MenuItem(openLabel).apply { addActionListener { onShowWindow() } }
                val toggleItem = MenuItem(playPauseLabel).apply { addActionListener { onTogglePlayPause() } }
                val prevItem = MenuItem(previousLabel).apply { addActionListener { onPrevious() } }
                val nextItem = MenuItem(nextLabel).apply { addActionListener { onNext() } }
                val quitItem = MenuItem(quitLabel).apply { addActionListener { onQuit() } }

                popup.add(openItem)
                popup.addSeparator()
                popup.add(toggleItem)
                popup.add(prevItem)
                popup.add(nextItem)
                popup.addSeparator()
                popup.add(quitItem)

                val icon = TrayIcon(loadTrayImage(), "IVIDS Music", popup).apply {
                    isImageAutoSize = true
                    addActionListener { onShowWindow() }
                }
                SystemTray.getSystemTray().add(icon)
                trayIcon = icon
                playPauseItem = toggleItem
            }
        }
    }

    /**
     * Updates the tray tooltip and Play/Pause menu label to reflect the active track and playback state.
     */
    fun updatePlaybackState(
        title: String?,
        artist: String?,
        isPlaying: Boolean,
        playLabel: String,
        pauseLabel: String
    ) {
        val icon = trayIcon ?: return
        SwingUtilities.invokeLater {
            val summary = if (!title.isNullOrBlank()) {
                listOf(title, artist.orEmpty()).filter { it.isNotBlank() }.joinToString(" • ")
            } else {
                "IVIDS Music"
            }
            icon.toolTip = "IVIDS Music — $summary"
            playPauseItem?.label = if (isPlaying) pauseLabel else playLabel
        }
    }

    /**
     * Removes the tray icon cleanly on application shutdown.
     */
    fun dispose() {
        val icon = trayIcon ?: return
        trayIcon = null
        playPauseItem = null
        SwingUtilities.invokeLater {
            runCatching {
                if (SystemTray.isSupported()) {
                    SystemTray.getSystemTray().remove(icon)
                }
            }
        }
    }

    /** Loads the bundled PNG icon from classpath resources or synthesizes a dark/cyan fallback badge. */
    private fun loadTrayImage(): Image {
        val loaded = runCatching {
            val stream = javaClass.classLoader.getResourceAsStream("icon.png")
                ?: javaClass.classLoader.getResourceAsStream("composeResources/com.kenjigames.ividsmusic.resources/drawable/ic_ivids_brand.png")
            stream?.use { ImageIO.read(it) }
        }.getOrNull()
        if (loaded != null) return loaded

        val img = BufferedImage(32, 32, BufferedImage.TYPE_INT_ARGB)
        val g = img.createGraphics() as Graphics2D
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
        g.color = Color(9, 9, 9)
        g.fillOval(0, 0, 32, 32)
        g.color = Color(77, 208, 225)
        g.fillOval(6, 6, 20, 20)
        g.color = Color(9, 9, 9)
        g.fillOval(13, 13, 6, 6)
        g.dispose()
        return img
    }
}

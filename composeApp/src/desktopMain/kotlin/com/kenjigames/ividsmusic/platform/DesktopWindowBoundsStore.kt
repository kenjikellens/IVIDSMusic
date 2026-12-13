package com.kenjigames.ividsmusic.platform

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.window.WindowPosition
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.awt.GraphicsEnvironment
import java.io.File

/**
 * Persists and validates Windows Desktop floating window dimensions and coordinates across restarts
 * while clamping sizes and ensuring coordinates fall within an active monitor's bounds.
 */
class DesktopWindowBoundsStore(
    private val boundsFile: File,
    private val json: Json = Json { ignoreUnknownKeys = true }
) {
    /** Serializable snapshot of desktop floating window bounds in density-independent pixels. */
    @Serializable
    data class WindowBounds(
        val widthDp: Float = 1280f,
        val heightDp: Float = 820f,
        val xDp: Float? = null,
        val yDp: Float? = null
    )

    /**
     * Reads saved window bounds from [boundsFile], returning safe defaults if missing, corrupt, or off-screen.
     */
    fun load(): WindowBounds {
        val raw = runCatching { boundsFile.takeIf { it.isFile && it.length() <= MAX_BOUNDS_BYTES }?.readText() }
            .getOrNull() ?: return WindowBounds()
        val parsed = runCatching { json.decodeFromString<WindowBounds>(raw) }.getOrNull()
            ?: return WindowBounds()
        val safeW = parsed.widthDp.coerceIn(720f, 3840f)
        val safeH = parsed.heightDp.coerceIn(520f, 2160f)
        val x = parsed.xDp
        val y = parsed.yDp
        val visible = if (x != null && y != null) isVisibleOnAnyMonitor(x, y) else false
        return if (visible) WindowBounds(safeW, safeH, x, y) else WindowBounds(safeW, safeH, null, null)
    }

    /**
     * Saves current floating window [widthDp], [heightDp], and [position] to [boundsFile] safely.
     */
    fun save(widthDp: Dp, heightDp: Dp, position: WindowPosition) {
        val x = (position as? WindowPosition.Absolute)?.x?.value
        val y = (position as? WindowPosition.Absolute)?.y?.value
        val payload = WindowBounds(
            widthDp = widthDp.value.coerceAtLeast(720f),
            heightDp = heightDp.value.coerceAtLeast(520f),
            xDp = x,
            yDp = y
        )
        runCatching {
            boundsFile.parentFile?.mkdirs()
            boundsFile.writeText(json.encodeToString(payload))
        }
    }

    /** Checks whether coordinate ([x], [y]) falls inside at least one connected display's usable bounds. */
    private fun isVisibleOnAnyMonitor(x: Float, y: Float): Boolean = runCatching {
        GraphicsEnvironment.getLocalGraphicsEnvironment().screenDevices.any { device ->
            val b = device.defaultConfiguration.bounds
            x >= b.x - 100 && x <= b.x + b.width - 120 && y >= b.y - 40 && y <= b.y + b.height - 120
        }
    }.getOrDefault(false)

    private companion object {
        const val MAX_BOUNDS_BYTES = 16_384L
    }
}

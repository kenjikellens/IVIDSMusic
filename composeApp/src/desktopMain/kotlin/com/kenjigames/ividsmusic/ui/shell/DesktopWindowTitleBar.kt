package com.kenjigames.ividsmusic.ui.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.window.WindowDraggableArea
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CropSquare
import androidx.compose.material.icons.rounded.FilterNone
import androidx.compose.material.icons.rounded.Minimize
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.WindowScope
import androidx.compose.ui.window.WindowState
import com.kenjigames.ividsmusic.ui.components.IvidsHoverStyle
import com.kenjigames.ividsmusic.ui.components.IvidsIconButton
import com.kenjigames.ividsmusic.ui.theme.IvidsColorTokens
import java.awt.Cursor
import java.awt.MouseInfo

/**
 * Immutable state for [DesktopWindowTitleBar] reflecting the current window placement.
 */
@Immutable
data class DesktopWindowControlsState(
    val isMaximized: Boolean
)

/**
 * Callback bundle for minimize, maximize/restore, and close actions in [DesktopWindowTitleBar].
 */
@Immutable
data class DesktopWindowControlsActions(
    val onMinimize: () -> Unit,
    val onToggleMaximize: () -> Unit,
    val onClose: () -> Unit
)

/**
 * Custom 36dp frameless `#090909` Windows title bar supporting drag-to-move, double-click
 * maximize/restore, subtle `IVIDS` wordmark branding, and minimize/maximize/close controls.
 */
@Composable
fun WindowScope.DesktopWindowTitleBar(
    state: DesktopWindowControlsState,
    actions: DesktopWindowControlsActions
) {
    WindowDraggableArea(
        modifier = Modifier
            .fillMaxWidth()
            .height(36.dp)
            .background(IvidsColorTokens.ObsidianStage)
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    detectTapGestures(onDoubleTap = { actions.onToggleMaximize() })
                }
                .padding(start = 14.dp, end = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Text(
                    text = "IVIDS",
                    color = IvidsColorTokens.PrimaryCyan,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.6.sp
                )
                Text(
                    text = "MUSIC",
                    color = IvidsColorTokens.SlateMuted,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    letterSpacing = 1.2.sp
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                IvidsIconButton(
                    onClick = actions.onMinimize,
                    size = 28.dp,
                    hoverStyle = IvidsHoverStyle.NEUTRAL
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Minimize,
                        contentDescription = "Minimize",
                        tint = IvidsColorTokens.SlateMuted,
                        modifier = Modifier.size(16.dp)
                    )
                }
                IvidsIconButton(
                    onClick = actions.onToggleMaximize,
                    size = 28.dp,
                    hoverStyle = IvidsHoverStyle.NEUTRAL
                ) {
                    Icon(
                        imageVector = if (state.isMaximized) {
                            Icons.Rounded.FilterNone
                        } else {
                            Icons.Rounded.CropSquare
                        },
                        contentDescription = if (state.isMaximized) "Restore" else "Maximize",
                        tint = IvidsColorTokens.SlateMuted,
                        modifier = Modifier.size(14.dp)
                    )
                }
                IvidsIconButton(
                    onClick = actions.onClose,
                    size = 28.dp,
                    hoverStyle = IvidsHoverStyle.DESTRUCTIVE
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Close",
                        tint = IvidsColorTokens.SlateMuted,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }
    }
}

/**
 * Edge/corner orientation used by [DesktopWindowResizeFrame] to compute bounds deltas and cursors.
 */
private enum class ResizeEdge(
    val left: Boolean = false,
    val right: Boolean = false,
    val top: Boolean = false,
    val bottom: Boolean = false,
    val awtCursor: Int
) {
    LEFT(left = true, awtCursor = Cursor.W_RESIZE_CURSOR),
    RIGHT(right = true, awtCursor = Cursor.E_RESIZE_CURSOR),
    TOP(top = true, awtCursor = Cursor.N_RESIZE_CURSOR),
    BOTTOM(bottom = true, awtCursor = Cursor.S_RESIZE_CURSOR),
    TOP_LEFT(left = true, top = true, awtCursor = Cursor.NW_RESIZE_CURSOR),
    TOP_RIGHT(right = true, top = true, awtCursor = Cursor.NE_RESIZE_CURSOR),
    BOTTOM_LEFT(left = true, bottom = true, awtCursor = Cursor.SW_RESIZE_CURSOR),
    BOTTOM_RIGHT(right = true, bottom = true, awtCursor = Cursor.SE_RESIZE_CURSOR)
}

/**
 * Wraps [content] with 6dp edge and corner pointer resize handles when the undecorated desktop
 * window is not maximized, updating [windowState] bounds smoothly in screen coordinates.
 */
@Composable
fun WindowScope.DesktopWindowResizeFrame(
    isMaximized: Boolean,
    windowState: WindowState,
    content: @Composable () -> Unit
) {
    if (isMaximized) {
        content()
        return
    }

    val handleSize = 6.dp
    Box(modifier = Modifier.fillMaxSize()) {
        content()

        ResizeHandle(
            edge = ResizeEdge.LEFT,
            windowState = windowState,
            modifier = Modifier.align(Alignment.CenterStart).width(handleSize).fillMaxHeight()
        )
        ResizeHandle(
            edge = ResizeEdge.RIGHT,
            windowState = windowState,
            modifier = Modifier.align(Alignment.CenterEnd).width(handleSize).fillMaxHeight()
        )
        ResizeHandle(
            edge = ResizeEdge.TOP,
            windowState = windowState,
            modifier = Modifier.align(Alignment.TopCenter).fillMaxWidth().height(handleSize)
        )
        ResizeHandle(
            edge = ResizeEdge.BOTTOM,
            windowState = windowState,
            modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(handleSize)
        )
        ResizeHandle(
            edge = ResizeEdge.TOP_LEFT,
            windowState = windowState,
            modifier = Modifier.align(Alignment.TopStart).size(handleSize)
        )
        ResizeHandle(
            edge = ResizeEdge.TOP_RIGHT,
            windowState = windowState,
            modifier = Modifier.align(Alignment.TopEnd).size(handleSize)
        )
        ResizeHandle(
            edge = ResizeEdge.BOTTOM_LEFT,
            windowState = windowState,
            modifier = Modifier.align(Alignment.BottomStart).size(handleSize)
        )
        ResizeHandle(
            edge = ResizeEdge.BOTTOM_RIGHT,
            windowState = windowState,
            modifier = Modifier.align(Alignment.BottomEnd).size(handleSize)
        )
    }
}

/**
 * Interactive pointer drag handle for a single [edge] that resizes [windowState] while clamping to
 * minimum desktop dimensions (`720.dp` x `520.dp`).
 */
@Composable
private fun BoxScope.ResizeHandle(
    edge: ResizeEdge,
    windowState: WindowState,
    modifier: Modifier
) {
    val density = LocalDensity.current.density.coerceAtLeast(1f)
    Box(
        modifier = modifier
            .pointerHoverIcon(PointerIcon(Cursor.getPredefinedCursor(edge.awtCursor)))
            .pointerInput(edge, density) {
                var startMouseX = 0
                var startMouseY = 0
                var startX = 0f
                var startY = 0f
                var startW = 0f
                var startH = 0f

                detectDragGestures(
                    onDragStart = {
                        val pointer = MouseInfo.getPointerInfo()?.location ?: return@detectDragGestures
                        startMouseX = pointer.x
                        startMouseY = pointer.y
                        val pos = windowState.position
                        startX = (pos as? WindowPosition.Absolute)?.x?.value ?: 0f
                        startY = (pos as? WindowPosition.Absolute)?.y?.value ?: 0f
                        startW = windowState.size.width.value
                        startH = windowState.size.height.value
                    },
                    onDrag = { change, _ ->
                        change.consume()
                        val pointer = MouseInfo.getPointerInfo()?.location ?: return@detectDragGestures
                        val dxDp = (pointer.x - startMouseX) / density
                        val dyDp = (pointer.y - startMouseY) / density

                        val minW = 720f
                        val minH = 520f

                        var nextX = startX
                        var nextY = startY
                        var nextW = startW
                        var nextH = startH

                        if (edge.right) {
                            nextW = (startW + dxDp).coerceAtLeast(minW)
                        }
                        if (edge.left) {
                            val clampedW = (startW - dxDp).coerceAtLeast(minW)
                            nextX = startX + (startW - clampedW)
                            nextW = clampedW
                        }
                        if (edge.bottom) {
                            nextH = (startH + dyDp).coerceAtLeast(minH)
                        }
                        if (edge.top) {
                            val clampedH = (startH - dyDp).coerceAtLeast(minH)
                            nextY = startY + (startH - clampedH)
                            nextH = clampedH
                        }

                        windowState.size = DpSize(nextW.dp, nextH.dp)
                        if (edge.left || edge.top) {
                            windowState.position = WindowPosition.Absolute(nextX.dp, nextY.dp)
                        }
                    }
                )
            }
    )
}

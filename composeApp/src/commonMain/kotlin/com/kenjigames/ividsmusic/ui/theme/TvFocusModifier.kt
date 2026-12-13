package com.kenjigames.ividsmusic.ui.theme

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Adds D-pad / keyboard focus handling drawing an inset-aligned crisp PrimaryCyan border inside
 * [shape] bounds without scaling up past parent clip edges, preserving clean focus rings everywhere.
 *
 * By default [addFocusableNode] is false because callers pair this modifier with `clickable` or
 * `Surface(onClick = ...)` which already own the underlying focus target.
 */
fun Modifier.tvFocusable(
    enabled: Boolean = true,
    shape: Shape = RoundedCornerShape(14.dp),
    borderWidth: Dp = 2.dp,
    @Suppress("UNUSED_PARAMETER") scaleOnFocus: Float = 1f,
    addFocusableNode: Boolean = false,
    onFocused: (() -> Unit)? = null
): Modifier = composed {
    if (!enabled) return@composed this
    val isTv = LocalIsTvMode.current
    val isKeyboardInput = LocalInputModeManager.current.inputMode == InputMode.Keyboard
    val showFocusRing = isTv || isKeyboardInput
    val resolvedBorderWidth = if (isTv && borderWidth == 2.dp) 2.dp else borderWidth

    var isFocused by remember { mutableStateOf(false) }
    val showFocusedState = showFocusRing && isFocused

    val focusTint by animateColorAsState(
        targetValue = if (showFocusedState) Color(0x16FFFFFF) else Color.Transparent,
        animationSpec = tween(durationMillis = 140),
        label = "TvFocusTint"
    )
    val borderColor by animateColorAsState(
        targetValue = if (showFocusedState) IvidsColorTokens.PrimaryCyan else Color.Transparent,
        animationSpec = tween(durationMillis = 140),
        label = "TvFocusBorder"
    )

    this
        .drawWithContent {
            drawContent()
            if (focusTint.alpha > 0.005f) {
                val fillOutline = shape.createOutline(size, layoutDirection, this)
                drawOutline(outline = fillOutline, color = focusTint)
            }
            if (borderColor.alpha > 0.005f) {
                val strokePx = resolvedBorderWidth.toPx().coerceAtLeast(1f)
                val inset = strokePx / 2f
                val innerSize = Size(
                    width = (size.width - strokePx).coerceAtLeast(1f),
                    height = (size.height - strokePx).coerceAtLeast(1f)
                )
                val strokeOutline = shape.createOutline(innerSize, layoutDirection, this)
                translate(left = inset, top = inset) {
                    drawOutline(
                        outline = strokeOutline,
                        color = borderColor,
                        style = Stroke(width = strokePx)
                    )
                }
            }
        }
        .onFocusChanged { focusState ->
            isFocused = focusState.isFocused
            if (focusState.isFocused) {
                onFocused?.invoke()
            }
        }
        .then(if (addFocusableNode) Modifier.focusable(enabled = true) else Modifier)
}

/**
 * Groups focusable descendants for keyboard or D-Pad navigation and enables `focusRestorer()`
 * strictly on TV hardware so Desktop lazy lists never hit lazy-item pin-release race conditions.
 */
@OptIn(ExperimentalComposeUiApi::class)
fun Modifier.tvFocusGroup(isTvMode: Boolean? = null): Modifier = composed {
    if (isTvMode ?: LocalIsTvMode.current) {
        this.focusGroup().focusRestorer()
    } else {
        this.focusGroup()
    }
}

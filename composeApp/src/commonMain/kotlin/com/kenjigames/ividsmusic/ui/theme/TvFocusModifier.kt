package com.kenjigames.ividsmusic.ui.theme

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.border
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Adds D-pad / keyboard focus handling with a crisp 2dp PrimaryCyan focus border, subtle
 * OceanAccent elevation glow, and gentle focus scale when running in TV mode or keyboard nav.
 *
 * By default [addFocusableNode] is false because callers pair this modifier with `clickable` or
 * `Surface(onClick = ...)` which already own the underlying focus target.
 */
fun Modifier.tvFocusable(
    enabled: Boolean = true,
    shape: Shape = RoundedCornerShape(14.dp),
    borderWidth: Dp = 2.dp,
    scaleOnFocus: Float = 1.03f,
    addFocusableNode: Boolean = false,
    onFocused: (() -> Unit)? = null
): Modifier = composed {
    if (!enabled) return@composed this
    val isTv = LocalIsTvMode.current
    val isKeyboardInput = LocalInputModeManager.current.inputMode == InputMode.Keyboard
    val showFocusRing = isTv || isKeyboardInput
    val resolvedScale = if (isTv && scaleOnFocus == 1.03f) 1.04f else scaleOnFocus
    val resolvedBorderWidth = if (isTv && borderWidth == 2.dp) 2.5.dp else borderWidth

    var isFocused by remember { mutableStateOf(false) }
    val showFocusedState = showFocusRing && isFocused

    val scale by animateFloatAsState(
        targetValue = if (showFocusedState) resolvedScale else 1f,
        animationSpec = tween(durationMillis = 150),
        label = "TvFocusScale"
    )
    val borderColor = if (showFocusedState) IvidsColorTokens.PrimaryCyan else Color.Transparent

    this
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .then(
            if (showFocusedState) {
                Modifier.shadow(
                    elevation = 14.dp,
                    shape = shape,
                    ambientColor = IvidsColorTokens.OceanAccent,
                    spotColor = IvidsColorTokens.PrimaryCyan
                )
            } else {
                Modifier
            }
        )
        .border(width = resolvedBorderWidth, color = borderColor, shape = shape)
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

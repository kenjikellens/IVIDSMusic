package com.kenjigames.ividsmusic.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kenjigames.ividsmusic.ui.i18n.LocalStrings
import com.kenjigames.ividsmusic.ui.theme.IvidsColorTokens
import com.kenjigames.ividsmusic.ui.theme.LocalLayoutMetrics
import com.kenjigames.ividsmusic.ui.theme.tvFocusable

/**
 * Tonal pill button pairing a base fill with semantic [hoverStyle] (or explicit [hoverColor]) and
 * the shared `75% -> 100%` [ividsHoverZoom] animation plus hand cursor and TV focus handling.
 */
@Composable
fun IvidsTonalPill(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    baseColor: Color = Color(0x1AFFFFFF),
    hoverColor: Color = IvidsColorTokens.GlassHover,
    hoverStyle: IvidsHoverStyle = IvidsHoverStyle.NEUTRAL,
    contentPadding: PaddingValues = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
    content: @Composable RowScope.() -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isHovered by interactionSource.collectIsHoveredAsState()
    val delayedClick = rememberDelayedOnClick(delayMs = 80L, onClick = onClick)

    val resolvedBase = if (baseColor == IvidsColorTokens.RecessedTrough || baseColor == IvidsColorTokens.GlassSurface) {
        Color(0x1AFFFFFF)
    } else {
        baseColor
    }
    val customOverlay = hoverColor.takeUnless {
        it == IvidsColorTokens.GlassHover || it == Color(0xFF282830)
    }

    Surface(
        shape = CircleShape,
        color = resolvedBase,
        modifier = modifier
            .clip(CircleShape)
            .ividsTouchFeedback(interactionSource = interactionSource, enabled = enabled)
            .graphicsLayer { alpha = if (enabled) 1f else 0.42f }
            .then(if (enabled) Modifier.pointerHoverIcon(PointerIcon.Hand) else Modifier)
            .hoverable(interactionSource, enabled = enabled)
            .tvFocusable(enabled = enabled, shape = CircleShape)
            .clickable(
                enabled = enabled,
                interactionSource = interactionSource,
                indication = ividsPressRipple(hoverStyle),
                onClick = delayedClick
            )
    ) {
        Row(
            modifier = Modifier
                .ividsHoverZoom(
                    hovered = isHovered,
                    shape = CircleShape,
                    style = hoverStyle,
                    hoverColor = customOverlay,
                    enabled = enabled
                )
                .padding(contentPadding),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            content = content
        )
    }
}

/**
 * High-contrast primary pill button (e.g. Start Listening) delegating directly to [IvidsTonalPill]
 * with darker [IvidsHoverStyle.ON_LIGHT] hover zoom on white surfaces.
 */
@Composable
fun IvidsPrimaryButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    isDestructive: Boolean = false,
    contentPadding: PaddingValues = PaddingValues(horizontal = 20.dp, vertical = 11.dp),
    content: @Composable RowScope.() -> Unit
) {
    val bg = if (isDestructive) IvidsColorTokens.DangerCoral else IvidsColorTokens.ChalkInk
    val fg = if (isDestructive) IvidsColorTokens.ChalkInk else IvidsColorTokens.ObsidianStage
    IvidsTonalPill(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        baseColor = bg,
        hoverStyle = IvidsHoverStyle.ON_LIGHT,
        contentPadding = contentPadding
    ) {
        CompositionLocalProvider(LocalContentColor provides fg) {
            content()
        }
    }
}

/**
 * Unified circular white Play/Pause button used across MiniPlayerBar, DesktopPlayerDeck, and
 * NowPlayingSheet with darker `0% -> 100%` hover zoom, dark ripple, and [IvidsVinylLoader] buffering.
 */
@Composable
fun IvidsPlayCircleButton(
    isPlaying: Boolean,
    isBuffering: Boolean,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 42.dp,
    iconSize: Dp = 24.dp,
    enabled: Boolean = true,
    tooltip: String? = null
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isHovered by interactionSource.collectIsHoveredAsState()

    IvidsTooltipHost(tooltip = tooltip) {
        Surface(
        shape = CircleShape,
        color = IvidsColorTokens.ChalkInk,
        shadowElevation = 6.dp,
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .ividsTouchFeedback(interactionSource = interactionSource, enabled = enabled, pressedScale = 0.92f)
            .graphicsLayer { alpha = if (enabled) 1f else 0.42f }
            .then(if (enabled) Modifier.pointerHoverIcon(PointerIcon.Hand) else Modifier)
            .hoverable(interactionSource, enabled = enabled)
            .tvFocusable(enabled = enabled, shape = CircleShape)
            .clickable(
                enabled = enabled,
                interactionSource = interactionSource,
                indication = ividsPressRipple(IvidsHoverStyle.ON_LIGHT),
                onClick = onClick
            )
    ) {
        Box(
            modifier = Modifier.ividsHoverZoom(
                hovered = isHovered,
                shape = CircleShape,
                style = IvidsHoverStyle.ON_LIGHT,
                enabled = enabled
            ),
            contentAlignment = Alignment.Center
        ) {
            if (isBuffering) {
                IvidsVinylLoader(
                    size = (size * 0.52f).coerceAtLeast(18.dp),
                    centerLabelColor = IvidsColorTokens.ObsidianStage,
                    discColor = IvidsColorTokens.RecessedTrough
                )
            } else {
                Icon(
                    imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = contentDescription,
                    tint = IvidsColorTokens.ObsidianStage,
                    modifier = Modifier.size(iconSize)
                )
            }
        }
    }
    }
}

/**
 * Circular borderless icon button reusing [ividsHoverZoom] and [ividsTouchFeedback] with
 * configurable [hoverStyle] and optional desktop hover [tooltip].
 */
@Composable
fun IvidsIconButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 40.dp,
    enabled: Boolean = true,
    hoverStyle: IvidsHoverStyle = IvidsHoverStyle.NEUTRAL,
    tooltip: String? = null,
    content: @Composable BoxScope.() -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isHovered by interactionSource.collectIsHoveredAsState()
    val delayedClick = rememberDelayedOnClick(delayMs = 80L, onClick = onClick)

    IvidsTooltipHost(tooltip = tooltip) {
        Box(
            modifier = modifier
                .size(size)
                .clip(CircleShape)
                .ividsHoverZoom(hovered = isHovered, shape = CircleShape, style = hoverStyle, enabled = enabled)
                .ividsTouchFeedback(interactionSource = interactionSource, enabled = enabled, pressedScale = 0.92f)
                .graphicsLayer { alpha = if (enabled) 1f else 0.42f }
                .then(if (enabled) Modifier.pointerHoverIcon(PointerIcon.Hand) else Modifier)
                .hoverable(interactionSource, enabled = enabled)
                .tvFocusable(enabled = enabled, shape = CircleShape)
                .clickable(
                    enabled = enabled,
                    interactionSource = interactionSource,
                    indication = ividsPressRipple(hoverStyle),
                    onClick = delayedClick
                ),
            contentAlignment = Alignment.Center,
            content = content
        )
    }
}

/**
 * Wraps [content] in a desktop-only Material 3 [PlainTooltip] when [tooltip] is non-blank.
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun IvidsTooltipHost(
    tooltip: String?,
    content: @Composable () -> Unit
) {
    val useDesktop = LocalLayoutMetrics.current.useDesktopPointerStyle
    if (tooltip.isNullOrBlank() || !useDesktop) {
        content()
        return
    }
    androidx.compose.material3.TooltipBox(
        positionProvider = androidx.compose.material3.TooltipDefaults.rememberPlainTooltipPositionProvider(),
        tooltip = {
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = IvidsColorTokens.GlassSurface,
                shadowElevation = 6.dp
            ) {
                Text(
                    text = tooltip,
                    style = MaterialTheme.typography.labelMedium,
                    color = IvidsColorTokens.ChalkInk,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                )
            }
        },
        state = androidx.compose.material3.rememberTooltipState(),
        content = content
    )
}

/**
 * Draws a crisp list-with-clock vector icon representing the upcoming playback queue.
 */
@Composable
fun IvidsQueueClockIcon(
    tint: Color,
    contentDescription: String?,
    modifier: Modifier = Modifier
) {
    androidx.compose.foundation.Canvas(
        modifier = modifier
            .size(20.dp)
            .then(
                if (contentDescription != null) {
                    Modifier.semantics { this.contentDescription = contentDescription }
                } else {
                    Modifier
                }
            )
    ) {
        val w = size.width
        val h = size.height
        val stroke = androidx.compose.ui.graphics.drawscope.Stroke(
            width = w * 0.095f,
            cap = androidx.compose.ui.graphics.StrokeCap.Round,
            join = androidx.compose.ui.graphics.StrokeJoin.Round
        )
        // Three list lines on the left/top
        drawLine(tint, androidx.compose.ui.geometry.Offset(w * 0.12f, h * 0.24f), androidx.compose.ui.geometry.Offset(w * 0.78f, h * 0.24f), strokeWidth = stroke.width, cap = stroke.cap)
        drawLine(tint, androidx.compose.ui.geometry.Offset(w * 0.12f, h * 0.48f), androidx.compose.ui.geometry.Offset(w * 0.56f, h * 0.48f), strokeWidth = stroke.width, cap = stroke.cap)
        drawLine(tint, androidx.compose.ui.geometry.Offset(w * 0.12f, h * 0.72f), androidx.compose.ui.geometry.Offset(w * 0.44f, h * 0.72f), strokeWidth = stroke.width, cap = stroke.cap)
        // Clock circle & hands at bottom-right
        val cx = w * 0.74f
        val cy = h * 0.70f
        val r = w * 0.20f
        drawCircle(color = tint, radius = r, center = androidx.compose.ui.geometry.Offset(cx, cy), style = stroke)
        drawLine(tint, androidx.compose.ui.geometry.Offset(cx, cy), androidx.compose.ui.geometry.Offset(cx, cy - r * 0.55f), strokeWidth = stroke.width * 0.85f, cap = stroke.cap)
        drawLine(tint, androidx.compose.ui.geometry.Offset(cx, cy), androidx.compose.ui.geometry.Offset(cx + r * 0.48f, cy + r * 0.25f), strokeWidth = stroke.width * 0.85f, cap = stroke.cap)
    }
}

/**
 * Draws two pure 90-degree corner chevrons pointing outward when collapsed ([expanded] = false)
 * and inward when expanded ([expanded] = true) without relying on platform icon fonts.
 */
@Composable
fun IvidsExpandChevronsIcon(
    expanded: Boolean,
    tint: Color,
    contentDescription: String,
    modifier: Modifier = Modifier
) {
    Canvas(
        modifier = modifier.semantics {
            this.contentDescription = contentDescription
        }
    ) {
        val w = size.width
        val h = size.height
        val stroke = Stroke(
            width = (size.minDimension * 0.11f).coerceAtLeast(1.8.dp.toPx()),
            cap = StrokeCap.Round,
            join = StrokeJoin.Round
        )
        val path = Path().apply {
            if (expanded) {
                moveTo(w * 0.56f, h * 0.14f)
                lineTo(w * 0.56f, h * 0.44f)
                lineTo(w * 0.86f, h * 0.44f)
                moveTo(w * 0.14f, h * 0.56f)
                lineTo(w * 0.44f, h * 0.56f)
                lineTo(w * 0.44f, h * 0.86f)
            } else {
                moveTo(w * 0.48f, h * 0.16f)
                lineTo(w * 0.84f, h * 0.16f)
                lineTo(w * 0.84f, h * 0.52f)
                moveTo(w * 0.16f, h * 0.48f)
                lineTo(w * 0.16f, h * 0.84f)
                lineTo(w * 0.52f, h * 0.84f)
            }
        }
        drawPath(path = path, color = tint, style = stroke)
    }
}

/**
 * Renders the inline circular collapse icon button inside an expanded subpage container,
 * invoking [onCollapse] and reading localized semantics from [LocalStrings].
 */
@Composable
fun IvidsExpandedSubpageCollapseButton(
    onCollapse: () -> Unit,
    modifier: Modifier = Modifier
) {
    val strings = LocalStrings.current
    IvidsIconButton(
        onClick = onCollapse,
        size = 40.dp,
        modifier = modifier
    ) {
        IvidsExpandChevronsIcon(
            expanded = true,
            tint = IvidsColorTokens.ChalkInk.copy(alpha = 0.9f),
            contentDescription = strings["collapse"],
            modifier = Modifier.size(20.dp)
        )
    }
}

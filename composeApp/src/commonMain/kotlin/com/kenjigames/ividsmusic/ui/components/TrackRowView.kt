package com.kenjigames.ividsmusic.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kenjigames.ividsmusic.ui.i18n.LocalStrings
import com.kenjigames.ividsmusic.ui.theme.IvidsColorTokens
import com.kenjigames.ividsmusic.ui.theme.IvidsTextStyles
import com.kenjigames.ividsmusic.ui.theme.LocalLayoutMetrics
import com.kenjigames.ividsmusic.ui.theme.tvFocusable

/**
 * Renders a horizontal track row shared across `LIST` (with duration, Like, 3-dots) and `QUEUE`
 * (with active equalizer, move-up/down, and remove controls).
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun TrackRowView(
    state: TrackItemState,
    style: TrackDisplayStyle,
    actions: TrackItemActions,
    trailingContent: (@Composable () -> Unit)?,
    modifier: Modifier = Modifier
) {
    val strings = LocalStrings.current
    val metrics = LocalLayoutMetrics.current
    val track = state.track
    val isQueue = style == TrackDisplayStyle.QUEUE
    var menuExpanded by remember { mutableStateOf(false) }
    val interactionSource = remember { MutableInteractionSource() }
    val isHovered by interactionSource.collectIsHoveredAsState()
    val artistHoverSource = remember { MutableInteractionSource() }
    val isArtistHovered by artistHoverSource.collectIsHoveredAsState()

    val rowBg by animateColorAsState(
        targetValue = when {
            isQueue && state.isCurrentlyPlaying -> Color(0x1CFFFFFF)
            isQueue -> Color(0x0EFFFFFF)
            state.isCurrentlyPlaying -> Color(0xFF161616)
            else -> Color.Transparent
        },
        animationSpec = tween(140, easing = FastOutSlowInEasing),
        label = "TrackRowBg"
    )
    val effectiveHovered = isHovered && !metrics.isCompactMobile
    val playOverlayAlpha by animateFloatAsState(
        targetValue = if (!isQueue && effectiveHovered && !state.isCurrentlyPlaying) 1f else 0f,
        animationSpec = tween(140, easing = FastOutSlowInEasing),
        label = "TrackRowPlayOverlay"
    )
    val thumbSize = if (isQueue) 40.dp else if (metrics.isCompactMobile) 44.dp else 46.dp
    val iconButtonSize = if (metrics.isCompactMobile) 42.dp else 36.dp
    val rowShape: Shape = when {
        metrics.isCompactMobile -> RectangleShape
        isQueue -> RoundedCornerShape(10.dp)
        else -> RoundedCornerShape(12.dp)
    }
    val trackHoverColor = rememberArtworkHoverColor(
        artworkUrl = track.coverUrl,
        fallbackColor = if (state.isCurrentlyPlaying) Color(0x28FFFFFF) else IvidsColorTokens.HoverOverlay,
        alpha = if (state.isCurrentlyPlaying) 0.28f else 0.22f
    )
    val delayedPlay = rememberDelayedOnClick(
        delayMs = if (isQueue || metrics.isCompactMobile) 40L else 75L,
        onClick = actions.onPlay
    )

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clip(rowShape)
            .then(if (style.showsOverflowMenu()) Modifier.onSecondaryClick { menuExpanded = true } else Modifier)
            .onPreviewKeyEvent { keyEvent ->
                if (style.showsOverflowMenu() && keyEvent.type == KeyEventType.KeyDown && keyEvent.key == Key.Menu) {
                    menuExpanded = true
                    true
                } else {
                    false
                }
            }
            .ividsTouchFeedback(
                interactionSource = interactionSource,
                enabled = !metrics.isCompactMobile && !isQueue,
                pressedScale = 0.985f
            )
            .pointerHoverIcon(PointerIcon.Hand)
            .tvFocusable(shape = RoundedCornerShape(12.dp))
            .combinedClickable(
                interactionSource = interactionSource,
                indication = ividsPressRipple(IvidsHoverStyle.NEUTRAL),
                onClick = delayedPlay,
                onLongClick = if (style.showsOverflowMenu()) {
                    { menuExpanded = true }
                } else {
                    null
                }
            ),
        shape = rowShape,
        color = rowBg
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .ividsHoverZoom(hovered = effectiveHovered, shape = rowShape, hoverColor = trackHoverColor)
                .padding(
                    horizontal = if (isQueue) 10.dp else if (metrics.isCompactMobile) 16.dp else 14.dp,
                    vertical = if (isQueue) 5.dp else if (metrics.isCompactMobile) 6.dp else 6.dp
                ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(if (isQueue) 10.dp else if (metrics.isCompactMobile) 12.dp else 14.dp)
        ) {
            if (!isQueue && state.index != null) {
                Box(
                    modifier = Modifier.width(if (metrics.isCompactMobile) 22.dp else 26.dp),
                    contentAlignment = Alignment.Center
                ) {
                    when {
                        state.isCurrentlyPlaying -> Icon(
                            imageVector = Icons.Rounded.GraphicEq,
                            contentDescription = null,
                            tint = IvidsColorTokens.PrimaryCyan,
                            modifier = Modifier.size(18.dp)
                        )
                        effectiveHovered -> Icon(
                            imageVector = Icons.Rounded.PlayArrow,
                            contentDescription = strings["play"],
                            tint = IvidsColorTokens.ChalkInk,
                            modifier = Modifier.size(18.dp)
                        )
                        else -> Text(
                            text = state.index.toString(),
                            style = IvidsTextStyles.tabularBadge(),
                            color = IvidsColorTokens.SlateMuted
                        )
                    }
                }
            }

            MediaArtworkBox(
                artworkUrl = track.coverUrl,
                contentDescription = track.title,
                shape = RoundedCornerShape(if (isQueue) 8.dp else 10.dp),
                placeholderIconSize = if (isQueue) 18.dp else 22.dp,
                backgroundColor = if (isQueue) IvidsColorTokens.RecessedTrough else IvidsColorTokens.GlassSurface,
                modifier = Modifier.size(thumbSize)
            ) {
                if (playOverlayAlpha > 0.02f) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer { alpha = playOverlayAlpha }
                            .background(Color(0x99000000)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PlayArrow,
                            contentDescription = null,
                            tint = IvidsColorTokens.ChalkInk,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = track.title,
                    style = if (isQueue) MaterialTheme.typography.titleSmall else MaterialTheme.typography.titleMedium,
                    color = if (state.isCurrentlyPlaying) IvidsColorTokens.PrimaryCyan else IvidsColorTokens.ChalkInk,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val artistClick = actions.onOpenArtist
                    Text(
                        text = track.artist,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (!isQueue && ((isArtistHovered && !metrics.isCompactMobile) || effectiveHovered)) {
                            IvidsColorTokens.ChalkInk
                        } else {
                            IvidsColorTokens.SlateMuted
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .then(
                                if (artistClick != null) {
                                    Modifier
                                        .pointerHoverIcon(PointerIcon.Hand)
                                        .hoverable(artistHoverSource)
                                        .clickable(onClick = artistClick)
                                } else {
                                    Modifier
                                }
                            )
                    )
                    if (!isQueue && state.isDownloaded) {
                        Icon(
                            imageVector = Icons.Rounded.DownloadDone,
                            contentDescription = strings["saved_offline"],
                            tint = IvidsColorTokens.SuccessMint,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                    if (!isQueue && !metrics.isCompactMobile) {
                        track.bitrateKbps?.takeIf { state.isDownloaded && it > 0 }?.let { kbps ->
                            Surface(
                                color = IvidsColorTokens.RecessedTrough,
                                shape = RoundedCornerShape(6.dp)
                            ) {
                                Text(
                                    text = "$kbps kbps",
                                    style = IvidsTextStyles.tabularBadge(),
                                    color = IvidsColorTokens.SlateMuted,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                                )
                            }
                        }
                    }
                }
            }

            if (style.showsDuration() && track.durationSeconds > 0) {
                Text(
                    text = formatDurationSeconds(track.durationSeconds),
                    style = IvidsTextStyles.tabularTime(),
                    color = if (effectiveHovered) IvidsColorTokens.ChalkInk.copy(alpha = 0.85f) else IvidsColorTokens.SlateMuted
                )
            }

            if (style.showsLikeButton() && actions.onToggleLike != null) {
                IconButton(
                    onClick = actions.onToggleLike,
                    modifier = Modifier
                        .size(iconButtonSize)
                        .pointerHoverIcon(PointerIcon.Hand)
                        .tvFocusable(shape = CircleShape)
                ) {
                    Icon(
                        imageVector = if (state.isLiked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                        contentDescription = strings["like"],
                        tint = if (state.isLiked) IvidsColorTokens.DangerCoral else IvidsColorTokens.SlateMuted,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            if (style.showsQueueControls()) {
                if (state.isCurrentlyPlaying) {
                    Icon(
                        imageVector = Icons.Rounded.GraphicEq,
                        contentDescription = null,
                        tint = IvidsColorTokens.PrimaryCyan,
                        modifier = Modifier.size(18.dp)
                    )
                } else {
                    if (state.canMoveUp && actions.onMoveUp != null) {
                        IconButton(onClick = actions.onMoveUp, modifier = Modifier.size(28.dp)) {
                            Icon(Icons.Rounded.ArrowUpward, strings["move_up"], tint = IvidsColorTokens.SlateMuted, modifier = Modifier.size(15.dp))
                        }
                    }
                    if (state.canMoveDown && actions.onMoveDown != null) {
                        IconButton(onClick = actions.onMoveDown, modifier = Modifier.size(28.dp)) {
                            Icon(Icons.Rounded.ArrowDownward, strings["move_down"], tint = IvidsColorTokens.SlateMuted, modifier = Modifier.size(15.dp))
                        }
                    }
                }
                actions.onRemove?.let { onRemove ->
                    IconButton(onClick = onRemove, modifier = Modifier.size(28.dp)) {
                        Icon(Icons.Rounded.Close, strings["remove"], tint = IvidsColorTokens.SlateMuted, modifier = Modifier.size(15.dp))
                    }
                }
            }

            trailingContent?.invoke()

            if (style.showsOverflowMenu()) {
                TrackOverflowMenu(
                    style = style,
                    actions = actions,
                    expanded = menuExpanded,
                    onExpandedChange = { menuExpanded = it },
                    buttonSize = iconButtonSize,
                    iconTint = if (effectiveHovered) IvidsColorTokens.ChalkInk else IvidsColorTokens.SlateMuted
                )
            }
        }
    }
}

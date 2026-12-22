package com.kenjigames.ividsmusic.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kenjigames.ividsmusic.ui.theme.IvidsColorTokens
import com.kenjigames.ividsmusic.ui.theme.LocalIsTvMode
import com.kenjigames.ividsmusic.ui.theme.LocalLayoutMetrics
import com.kenjigames.ividsmusic.ui.theme.tvFocusable

/**
 * Renders a vertical track card with artwork, Play FAB, title/artist, and 3-dots menu (no Like).
 */
@Composable
internal fun TrackCardView(
    state: TrackItemState,
    actions: TrackItemActions,
    cardWidth: Dp,
    modifier: Modifier = Modifier
) {
    val isTvMode = LocalIsTvMode.current
    val metrics = LocalLayoutMetrics.current
    val track = state.track
    val interactionSource = remember { MutableInteractionSource() }
    val isHovered by interactionSource.collectIsHoveredAsState()
    var menuExpanded by remember { mutableStateOf(false) }

    val playFabAlpha by animateFloatAsState(
        targetValue = when {
            isHovered -> 1f
            metrics.showTouchPlayFab -> 0.92f
            else -> 0f
        },
        animationSpec = tween(150, easing = FastOutSlowInEasing),
        label = "TrackCardPlayAlpha"
    )
    val cardHoverColor = rememberArtworkHoverColor(
        artworkUrl = track.coverUrl,
        fallbackColor = IvidsColorTokens.HoverOverlay,
        alpha = 0.24f
    )
    val delayedClick = rememberDelayedOnClick(delayMs = 80L, onClick = actions.onOpenDetails)

    Box(modifier = modifier.width(cardWidth)) {
        Surface(
            onClick = delayedClick,
            interactionSource = interactionSource,
            modifier = Modifier
                .fillMaxWidth()
                .onSecondaryClick { menuExpanded = true }
                .ividsTouchFeedback(interactionSource = interactionSource, pressedScale = 0.965f)
                .pointerHoverIcon(PointerIcon.Hand)
                .tvFocusable(shape = RoundedCornerShape(14.dp)),
            shape = RoundedCornerShape(14.dp),
            color = Color.Transparent
        ) {
            Column(
                modifier = Modifier
                    .ividsHoverZoom(
                        hovered = isHovered && !metrics.isCompactMobile,
                        shape = RoundedCornerShape(14.dp),
                        hoverColor = cardHoverColor
                    )
                    .padding(if (metrics.isCompactMobile) 4.dp else 8.dp)
            ) {
                MediaArtworkBox(
                    artworkUrl = track.coverUrl,
                    contentDescription = track.title,
                    placeholderIconSize = 44.dp,
                    modifier = Modifier.fillMaxWidth().aspectRatio(1f)
                ) {
                    if (playFabAlpha > 0.02f) {
                        val fabHover = remember { MutableInteractionSource() }
                        val isFabHovered by fabHover.collectIsHoveredAsState()
                        Surface(
                            onClick = actions.onPlay,
                            interactionSource = fabHover,
                            shape = CircleShape,
                            color = IvidsColorTokens.ChalkInk,
                            shadowElevation = 8.dp,
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(10.dp)
                                .size(42.dp)
                                .ividsTouchFeedback(interactionSource = fabHover, pressedScale = 0.92f)
                                .pointerHoverIcon(PointerIcon.Hand)
                                .graphicsLayer { alpha = playFabAlpha }
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .ividsHoverZoom(
                                        hovered = isFabHovered,
                                        shape = CircleShape,
                                        style = IvidsHoverStyle.ON_LIGHT
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.PlayArrow,
                                    contentDescription = "Play ${track.title}",
                                    tint = IvidsColorTokens.ObsidianStage,
                                    modifier = Modifier.size(24.dp)
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = track.title,
                            style = MaterialTheme.typography.titleMedium,
                            color = IvidsColorTokens.ChalkInk,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (track.artist.isNotBlank()) {
                            Spacer(modifier = Modifier.height(3.dp))
                            Text(
                                text = track.artist,
                                style = MaterialTheme.typography.bodySmall,
                                color = IvidsColorTokens.SlateMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    TrackOverflowMenu(
                        style = TrackDisplayStyle.CARD,
                        actions = actions,
                        expanded = menuExpanded,
                        onExpandedChange = { menuExpanded = it },
                        buttonSize = 28.dp,
                        showAnchorButton = !metrics.isTvMode
                    )
                }
            }
        }
    }
}

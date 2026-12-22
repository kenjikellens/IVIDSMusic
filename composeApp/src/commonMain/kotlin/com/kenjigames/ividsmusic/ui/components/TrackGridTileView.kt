package com.kenjigames.ividsmusic.ui.components

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.GraphicEq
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
import com.kenjigames.ividsmusic.ui.theme.LocalLayoutMetrics
import com.kenjigames.ividsmusic.ui.theme.tvFocusable

/**
 * Renders a compact horizontal grid tile with artwork, title/artist, Play button, Like heart toggle,
 * and 3-dots overflow menu on a borderless neutral charcoal surface.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun TrackGridTileView(
    state: TrackItemState,
    actions: TrackItemActions,
    modifier: Modifier = Modifier
) {
    val strings = LocalStrings.current
    val metrics = LocalLayoutMetrics.current
    val track = state.track
    val interactionSource = remember { MutableInteractionSource() }
    val isHovered by interactionSource.collectIsHoveredAsState()
    var menuExpanded by remember { mutableStateOf(false) }

    val effectiveHovered = isHovered && !metrics.isCompactMobile
    val tileShape = RoundedCornerShape(10.dp)
    val tileHoverColor = rememberArtworkHoverColor(
        artworkUrl = track.coverUrl,
        fallbackColor = IvidsColorTokens.HoverOverlay,
        alpha = 0.24f
    )
    val delayedDetails = rememberDelayedOnClick(delayMs = 80L, onClick = actions.onOpenDetails)

    Surface(
        shape = tileShape,
        color = if (state.isCurrentlyPlaying) Color(0xFF222222) else Color(0xFF181818),
        modifier = modifier
            .fillMaxWidth()
            .height(60.dp)
            .clip(tileShape)
            .onSecondaryClick { menuExpanded = true }
            .onPreviewKeyEvent { keyEvent ->
                if (keyEvent.type == KeyEventType.KeyDown && keyEvent.key == Key.Menu) {
                    menuExpanded = true
                    true
                } else {
                    false
                }
            }
            .ividsTouchFeedback(interactionSource = interactionSource, pressedScale = 0.975f)
            .pointerHoverIcon(PointerIcon.Hand)
            .tvFocusable(shape = tileShape)
            .combinedClickable(
                interactionSource = interactionSource,
                indication = ividsPressRipple(IvidsHoverStyle.NEUTRAL),
                onClick = delayedDetails,
                onLongClick = { menuExpanded = true }
            )
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .ividsHoverZoom(
                    hovered = effectiveHovered,
                    shape = tileShape,
                    hoverColor = tileHoverColor
                ),
            verticalAlignment = Alignment.CenterVertically
        ) {
            MediaArtworkBox(
                artworkUrl = track.coverUrl,
                contentDescription = track.title,
                shape = tileShape,
                placeholderIconSize = 24.dp,
                backgroundColor = IvidsColorTokens.GlassSurface,
                modifier = Modifier.size(60.dp)
            ) {
                if (state.isCurrentlyPlaying) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color(0x88000000)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.GraphicEq,
                            contentDescription = null,
                            tint = IvidsColorTokens.PrimaryCyan,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 10.dp, end = 4.dp),
                verticalArrangement = Arrangement.Center
            ) {
                Text(
                    text = track.title,
                    style = MaterialTheme.typography.titleSmall,
                    color = if (state.isCurrentlyPlaying) IvidsColorTokens.PrimaryCyan else IvidsColorTokens.ChalkInk,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (track.artist.isNotBlank()) {
                    Text(
                        text = track.artist,
                        style = MaterialTheme.typography.bodySmall,
                        color = IvidsColorTokens.SlateMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                modifier = Modifier.padding(end = 6.dp)
            ) {
                IvidsPlayCircleButton(
                    isPlaying = false,
                    isBuffering = false,
                    contentDescription = strings["play"],
                    onClick = actions.onPlay,
                    size = 30.dp,
                    iconSize = 18.dp
                )
                if (TrackDisplayStyle.GRID.showsLikeButton() && actions.onToggleLike != null) {
                    IconButton(
                        onClick = actions.onToggleLike,
                        modifier = Modifier
                            .size(30.dp)
                            .pointerHoverIcon(PointerIcon.Hand)
                            .tvFocusable(shape = CircleShape)
                    ) {
                        Icon(
                            imageVector = if (state.isLiked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                            contentDescription = strings["like"],
                            tint = if (state.isLiked) IvidsColorTokens.DangerCoral else IvidsColorTokens.SlateMuted,
                            modifier = Modifier.size(17.dp)
                        )
                    }
                }
                TrackOverflowMenu(
                    style = TrackDisplayStyle.GRID,
                    actions = actions,
                    expanded = menuExpanded,
                    onExpandedChange = { menuExpanded = it },
                    buttonSize = 30.dp,
                    iconTint = if (effectiveHovered) IvidsColorTokens.ChalkInk else IvidsColorTokens.SlateMuted
                )
            }
        }
    }
}

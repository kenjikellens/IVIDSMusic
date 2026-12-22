package com.kenjigames.ividsmusic.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import com.kenjigames.ividsmusic.ui.theme.LocalLayoutMetrics

/**
 * Unified OOP track component dispatching cleanly between `CARD`, `GRID`, `LIST`, and `QUEUE`
 * layouts while sharing [MediaArtworkBox], hover illumination, Play, Like, and [TrackOverflowMenu].
 */
@Composable
fun TrackItem(
    state: TrackItemState,
    style: TrackDisplayStyle,
    actions: TrackItemActions,
    modifier: Modifier = Modifier,
    cardWidth: Dp = LocalLayoutMetrics.current.cardWidth,
    trailingContent: (@Composable () -> Unit)? = null
) {
    when (style) {
        TrackDisplayStyle.CARD -> TrackCardView(
            state = state,
            actions = actions,
            cardWidth = cardWidth,
            modifier = modifier
        )
        TrackDisplayStyle.GRID -> TrackGridTileView(
            state = state,
            actions = actions,
            modifier = modifier
        )
        TrackDisplayStyle.LIST, TrackDisplayStyle.QUEUE -> TrackRowView(
            state = state,
            style = style,
            actions = actions,
            trailingContent = trailingContent,
            modifier = modifier
        )
    }
}

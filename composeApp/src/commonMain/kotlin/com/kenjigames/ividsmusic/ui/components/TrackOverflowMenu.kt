package com.kenjigames.ividsmusic.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kenjigames.ividsmusic.ui.i18n.AppStrings
import com.kenjigames.ividsmusic.ui.i18n.LocalStrings
import com.kenjigames.ividsmusic.ui.theme.IvidsColorTokens
import com.kenjigames.ividsmusic.ui.theme.tvFocusable

/**
 * Renders the 3-dots (`⋮`) overflow menu for [TrackItem] when [style.showsOverflowMenu] is true,
 * ordering entries consistently for both `CARD` and `LIST` presentations. Set [showAnchorButton]
 * to `false` on TV cards so long-press and `Key.Menu` remain available without extra focus stops.
 */
@Composable
fun TrackOverflowMenu(
    style: TrackDisplayStyle,
    actions: TrackItemActions,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    buttonSize: Dp = 32.dp,
    iconTint: Color = IvidsColorTokens.SlateMuted,
    showAnchorButton: Boolean = true
) {
    if (!style.showsOverflowMenu()) return
    val strings = LocalStrings.current
    val items = remember(style, actions, strings) { resolveOverflowMenuItems(style, actions, strings) }
    if (items.isEmpty()) return

    Box {
        if (showAnchorButton) {
            IconButton(
                onClick = { onExpandedChange(true) },
                modifier = Modifier
                    .size(buttonSize)
                    .pointerHoverIcon(PointerIcon.Hand)
                    .tvFocusable(shape = CircleShape)
            ) {
                Icon(
                    imageVector = Icons.Rounded.MoreVert,
                    contentDescription = strings["more_info"],
                    tint = iconTint,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { onExpandedChange(false) },
            containerColor = IvidsColorTokens.GlassSurface
        ) {
            items.forEach { item ->
                DropdownMenuItem(
                    text = { Text(item.label, color = IvidsColorTokens.ChalkInk) },
                    onClick = {
                        onExpandedChange(false)
                        item.onClick()
                    }
                )
            }
        }
    }
}

/**
 * Resolves the ordered [CardContextMenuAction] entries for [style] and [actions].
 */
internal fun resolveOverflowMenuItems(
    style: TrackDisplayStyle,
    actions: TrackItemActions,
    strings: AppStrings
): List<CardContextMenuAction> {
    if (!style.showsOverflowMenu()) return emptyList()
    return buildList {
        add(CardContextMenuAction(strings["play_next"], actions.onPlayNext))
        add(CardContextMenuAction(strings["add_to_queue"], actions.onAddToQueue))
        actions.onAddToPlaylist?.let { add(CardContextMenuAction(strings["add_to_playlist"], it)) }
        if (style.showsExtendedOverflowActions()) {
            actions.onDownload?.let { add(CardContextMenuAction(strings["download_track"], it)) }
        }
        add(CardContextMenuAction(strings["more_info"], actions.onOpenDetails))
        if (style.showsExtendedOverflowActions()) {
            actions.onOpenArtist?.let { add(CardContextMenuAction(strings["view_artist"], it)) }
            actions.onNotInterested?.let { add(CardContextMenuAction(strings["not_interested"], it)) }
        }
    }
}

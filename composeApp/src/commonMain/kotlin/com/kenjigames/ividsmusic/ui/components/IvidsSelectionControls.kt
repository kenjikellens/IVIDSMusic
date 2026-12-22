package com.kenjigames.ividsmusic.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextFieldColors
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import com.kenjigames.ividsmusic.domain.model.TrackSortOption
import com.kenjigames.ividsmusic.ui.i18n.AppStrings
import com.kenjigames.ividsmusic.ui.theme.IvidsColorTokens
import com.kenjigames.ividsmusic.ui.theme.IvidsTextStyles
import com.kenjigames.ividsmusic.ui.theme.LocalLayoutMetrics
import com.kenjigames.ividsmusic.ui.theme.tvFocusable
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Borderless hi-fi pill toggle with crisp white checked track, neutral dark off-track,
 * and clean tonal hover brightening without outline noise.
 */
@Composable
fun IvidsSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isHovered by interactionSource.collectIsHoveredAsState()

    val trackColor by animateColorAsState(
        targetValue = when {
            checked -> IvidsColorTokens.ChalkInk
            isHovered -> Color(0xFF424242)
            else -> Color(0xFF2B2B2B)
        },
        animationSpec = tween(150, easing = FastOutSlowInEasing),
        label = "SwitchTrack"
    )
    val thumbColor by animateColorAsState(
        targetValue = when {
            checked -> IvidsColorTokens.ObsidianStage
            isHovered -> Color.White
            else -> IvidsColorTokens.SlateMuted
        },
        animationSpec = tween(150, easing = FastOutSlowInEasing),
        label = "SwitchThumb"
    )
    val thumbOffset by animateDpAsState(
        targetValue = if (checked) 20.dp else 0.dp,
        animationSpec = spring(dampingRatio = 0.75f, stiffness = Spring.StiffnessMedium),
        label = "SwitchThumbOffset"
    )

    Surface(
        modifier = modifier
            .size(width = 48.dp, height = 28.dp)
            .pointerHoverIcon(PointerIcon.Hand)
            .hoverable(interactionSource, enabled = enabled)
            .tvFocusable(shape = CircleShape)
            .clip(CircleShape)
            .clickable(enabled = enabled) { onCheckedChange(!checked) },
        shape = CircleShape,
        color = trackColor
    ) {
        Box(
            modifier = Modifier.padding(3.dp),
            contentAlignment = Alignment.CenterStart
        ) {
            Box(
                modifier = Modifier
                    .offset(x = thumbOffset)
                    .size(22.dp)
                    .shadow(elevation = 2.dp, shape = CircleShape)
                    .clip(CircleShape)
                    .background(thumbColor)
            )
        }
    }
}

/**
 * Renders a single borderless segment filter chip with white active contrast and hover zoom.
 */
@Composable
fun IvidsSegmentChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tabular: Boolean = false
) {
    val isCompactMobile = LocalLayoutMetrics.current.isCompactMobile
    val interactionSource = remember { MutableInteractionSource() }
    val isHovered by interactionSource.collectIsHoveredAsState()
    val baseBg = if (selected) IvidsColorTokens.ChalkInk else Color(0x1AFFFFFF)
    val fg by animateColorAsState(
        targetValue = if (selected) IvidsColorTokens.ObsidianStage else IvidsColorTokens.ChalkInk,
        animationSpec = tween(140, easing = FastOutSlowInEasing),
        label = "SegmentFg"
    )
    val delayedSelect = rememberDelayedOnClick(delayMs = 70L, onClick = onClick)

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(baseBg)
            .ividsHoverZoom(
                hovered = !selected && isHovered,
                shape = RoundedCornerShape(8.dp)
            )
            .ividsTouchFeedback(interactionSource = interactionSource, pressedScale = 0.95f)
            .pointerHoverIcon(PointerIcon.Hand)
            .hoverable(interactionSource)
            .tvFocusable(shape = RoundedCornerShape(8.dp))
            .clickable(
                interactionSource = interactionSource,
                indication = ividsPressRipple(if (selected) IvidsHoverStyle.ON_LIGHT else IvidsHoverStyle.NEUTRAL),
                onClick = delayedSelect
            )
            .padding(horizontal = if (isCompactMobile) 14.dp else 15.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = if (tabular) IvidsTextStyles.tabularBadge() else MaterialTheme.typography.labelLarge,
            color = fg,
            maxLines = 1,
            softWrap = false
        )
    }
}

/**
 * Compact borderless icon-only segmented button pairing [IvidsSegmentChip] selection styling and
 * `75% -> 100%` [ividsHoverZoom] with accessible [contentDescription].
 */
@Composable
fun IvidsSegmentIconChip(
    icon: ImageVector,
    contentDescription: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isHovered by interactionSource.collectIsHoveredAsState()
    val baseBg = if (selected) IvidsColorTokens.ChalkInk else Color(0x1AFFFFFF)
    val fg by animateColorAsState(
        targetValue = if (selected) IvidsColorTokens.ObsidianStage else IvidsColorTokens.ChalkInk,
        animationSpec = tween(140, easing = FastOutSlowInEasing),
        label = "SegmentIconFg"
    )
    val delayedSelect = rememberDelayedOnClick(delayMs = 70L, onClick = onClick)

    Box(
        modifier = modifier
            .size(width = 38.dp, height = 34.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(baseBg)
            .ividsHoverZoom(
                hovered = !selected && isHovered,
                shape = RoundedCornerShape(8.dp)
            )
            .ividsTouchFeedback(interactionSource = interactionSource, pressedScale = 0.94f)
            .pointerHoverIcon(PointerIcon.Hand)
            .hoverable(interactionSource)
            .tvFocusable(shape = RoundedCornerShape(8.dp))
            .clickable(
                interactionSource = interactionSource,
                indication = ividsPressRipple(if (selected) IvidsHoverStyle.ON_LIGHT else IvidsHoverStyle.NEUTRAL),
                onClick = delayedSelect
            ),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = fg,
            modifier = Modifier.size(19.dp)
        )
    }
}

/**
 * Renders a horizontal segmented filter bar using [IvidsSegmentChip]s with optional trailing chip.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun <T> IvidsSegmentedBar(
    items: List<T>,
    selected: T,
    labelProvider: (T) -> String,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    tabular: Boolean = false,
    trailingContent: (@Composable () -> Unit)? = null
) {
    val isCompactMobile = LocalLayoutMetrics.current.isCompactMobile

    if (isCompactMobile) {
        Row(
            modifier = modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            items.forEach { item ->
                IvidsSegmentChip(
                    label = labelProvider(item),
                    selected = item == selected,
                    onClick = { onSelect(item) },
                    tabular = tabular
                )
            }
            trailingContent?.invoke()
        }
    } else {
        FlowRow(
            modifier = modifier,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items.forEach { item ->
                IvidsSegmentChip(
                    label = labelProvider(item),
                    selected = item == selected,
                    onClick = { onSelect(item) },
                    tabular = tabular
                )
            }
            trailingContent?.invoke()
        }
    }
}

/**
 * Shared hover-reactive selectable list item for modal pickers (language selector and playlist
 * chooser), rendering press feedback and a brief selection flash before closing the dialog.
 */
@Composable
fun IvidsSelectableDialogItem(
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    commitDelayMs: Long = 90L,
    content: @Composable RowScope.() -> Unit
) {
    val isCompactMobile = LocalLayoutMetrics.current.isCompactMobile
    val interactionSource = remember { MutableInteractionSource() }
    val isHovered by interactionSource.collectIsHoveredAsState()
    val scope = rememberCoroutineScope()
    var pendingSelection by remember { mutableStateOf(false) }
    val visualSelected = selected || pendingSelection
    val itemShape = if (isCompactMobile) RectangleShape else RoundedCornerShape(12.dp)

    val bg by animateColorAsState(
        targetValue = if (visualSelected) Color(0xFF262626) else Color.Transparent,
        animationSpec = tween(120, easing = FastOutSlowInEasing),
        label = "DialogOptionBg"
    )

    Surface(
        onClick = {
            if (pendingSelection) return@Surface
            if (commitDelayMs > 0L) {
                pendingSelection = true
                scope.launch {
                    delay(commitDelayMs)
                    pendingSelection = false
                    onClick()
                }
            } else {
                onClick()
            }
        },
        interactionSource = interactionSource,
        shape = itemShape,
        color = bg,
        modifier = modifier
            .fillMaxWidth()
            .ividsTouchFeedback(
                interactionSource = interactionSource,
                enabled = !isCompactMobile,
                pressedScale = 0.975f
            )
            .pointerHoverIcon(PointerIcon.Hand)
            .tvFocusable(shape = RoundedCornerShape(12.dp))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .ividsHoverZoom(hovered = isHovered, shape = itemShape)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
            content = content
        )
    }
}

/**
 * Returns standard dark-theme [TextFieldColors] for search and URL input fields across screens.
 * Eliminates duplicated `OutlinedTextFieldDefaults.colors(...)` blocks while preserving focus borders.
 */
@Composable
fun ividsSearchFieldColors(
    unfocusedContainerColor: Color = IvidsColorTokens.RecessedTrough
): TextFieldColors = OutlinedTextFieldDefaults.colors(
    focusedContainerColor = IvidsColorTokens.GlassSurface,
    unfocusedContainerColor = unfocusedContainerColor,
    focusedBorderColor = IvidsColorTokens.HairlineBorder,
    unfocusedBorderColor = Color.Transparent,
    focusedTextColor = IvidsColorTokens.ChalkInk,
    unfocusedTextColor = IvidsColorTokens.ChalkInk
)

/**
 * Resolves the localized display label for a [TrackSortOption] inside sort menus and controls.
 */
private fun resolveSortLabel(option: TrackSortOption, strings: AppStrings): String = when (option) {
    TrackSortOption.RECENT -> strings["sort_recent"]
    TrackSortOption.TITLE -> strings["sort_title"]
    TrackSortOption.ARTIST -> strings["sort_artist"]
    TrackSortOption.DURATION -> strings["sort_duration"]
}

/**
 * Renders a compact single-line track control bar with a sort dropdown menu, `Offline only`
 * filter toggle, and optional trailing playback actions for [LibraryScreen] and [PlaylistDetailScreen].
 */
@Composable
fun TrackSortFilterRow(
    selectedSort: TrackSortOption,
    offlineOnly: Boolean,
    onSelectSort: (TrackSortOption) -> Unit,
    onToggleOfflineOnly: () -> Unit,
    strings: AppStrings,
    modifier: Modifier = Modifier,
    trailingContent: (@Composable RowScope.() -> Unit)? = null
) {
    var sortMenuExpanded by remember { mutableStateOf(false) }

    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box {
            IvidsTonalPill(
                onClick = { sortMenuExpanded = true },
                baseColor = IvidsColorTokens.GlassSurface,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 7.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.SwapVert,
                    contentDescription = strings["sort_by"],
                    tint = IvidsColorTokens.SlateMuted,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = resolveSortLabel(selectedSort, strings),
                    style = MaterialTheme.typography.labelMedium,
                    color = IvidsColorTokens.ChalkInk,
                    maxLines = 1,
                    softWrap = false
                )
                Icon(
                    imageVector = Icons.Rounded.KeyboardArrowDown,
                    contentDescription = null,
                    tint = IvidsColorTokens.SlateMuted,
                    modifier = Modifier.size(16.dp)
                )
            }
            DropdownMenu(
                expanded = sortMenuExpanded,
                onDismissRequest = { sortMenuExpanded = false },
                containerColor = IvidsColorTokens.GlassSurface
            ) {
                TrackSortOption.entries.forEach { opt ->
                    val isSelected = selectedSort == opt
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = resolveSortLabel(opt, strings),
                                color = if (isSelected) IvidsColorTokens.PrimaryCyan else IvidsColorTokens.ChalkInk
                            )
                        },
                        trailingIcon = if (isSelected) {
                            {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = null,
                                    tint = IvidsColorTokens.PrimaryCyan,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        } else {
                            null
                        },
                        onClick = {
                            sortMenuExpanded = false
                            onSelectSort(opt)
                        }
                    )
                }
            }
        }

        IvidsTonalPill(
            onClick = onToggleOfflineOnly,
            baseColor = if (offlineOnly) IvidsColorTokens.PrimaryCyan.copy(alpha = 0.16f) else IvidsColorTokens.GlassSurface,
            hoverStyle = if (offlineOnly) IvidsHoverStyle.PRIMARY_ACCENT else IvidsHoverStyle.NEUTRAL,
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 7.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.DownloadDone,
                contentDescription = null,
                tint = if (offlineOnly) IvidsColorTokens.PrimaryCyan else IvidsColorTokens.SlateMuted,
                modifier = Modifier.size(15.dp)
            )
            Text(
                text = strings["offline_only"],
                style = MaterialTheme.typography.labelMedium,
                color = if (offlineOnly) IvidsColorTokens.PrimaryCyan else IvidsColorTokens.ChalkInk,
                maxLines = 1,
                softWrap = false
            )
        }

        if (trailingContent != null) {
            Spacer(modifier = Modifier.weight(1f))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                content = trailingContent
            )
        }
    }
}

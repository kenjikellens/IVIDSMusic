package com.kenjigames.ividsmusic.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.zIndex
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kenjigames.ividsmusic.domain.model.Track
import com.kenjigames.ividsmusic.domain.usecase.SleepTimerOption
import com.kenjigames.ividsmusic.domain.usecase.SleepTimerState
import com.kenjigames.ividsmusic.ui.components.ConfirmationDialog
import com.kenjigames.ividsmusic.ui.components.IvidsHoverStyle
import com.kenjigames.ividsmusic.ui.components.IvidsIconButton
import com.kenjigames.ividsmusic.ui.components.IvidsTonalPill
import com.kenjigames.ividsmusic.ui.components.TrackDisplayStyle
import com.kenjigames.ividsmusic.ui.components.TrackItem
import com.kenjigames.ividsmusic.ui.components.TrackItemActions
import com.kenjigames.ividsmusic.ui.components.TrackItemState
import com.kenjigames.ividsmusic.ui.components.ividsPressRipple
import com.kenjigames.ividsmusic.ui.i18n.LocalStrings
import com.kenjigames.ividsmusic.ui.theme.IvidsColorTokens
import com.kenjigames.ividsmusic.ui.theme.LocalLayoutMetrics

private data class QueueEntry(val index: Int, val key: String)

/**
 * Renders the shared reorderable queue [LazyColumn] inside [NowPlayingSheet] for both desktop
 * split-pane and mobile Queue tab layouts.
 */
@Composable
internal fun NowPlayingQueueList(
    queue: List<Track>,
    currentIndex: Int,
    playerViewModel: PlayerViewModel,
    contentPadding: PaddingValues = PaddingValues(0.dp)
) {
    val compact = LocalLayoutMetrics.current.isCompactMobile
    val listState = rememberLazyListState()
    val dragState = remember(queue, currentIndex) { QueueDragState(listState) }
    val entries = remember(queue) {
        val occurrences = mutableMapOf<String, Int>()
        queue.mapIndexed { index, track ->
            val occurrence = occurrences.getOrElse(track.id) { 0 }
            occurrences[track.id] = occurrence + 1
            QueueEntry(index, "${track.id}_$occurrence")
        }
    }
    val order = remember(entries, dragState.from, dragState.target) {
        if (dragState.from < 0 || dragState.from == dragState.target) entries
        else entries.toMutableList().apply { add(dragState.target, removeAt(dragState.from)) }
    }
    if (dragState.from >= 0) {
        QueueEdgeScroll(dragState)
    }
    BoxWithConstraints {
        // Reserve room for the handle, remove button, artwork and 100 dp of text.
        val showArtwork = !compact || maxWidth >= 284.dp
        LazyColumn(
            state = listState,
            verticalArrangement = Arrangement.spacedBy(if (compact) 2.dp else 6.dp),
            contentPadding = contentPadding
        ) {
            itemsIndexed(order, key = { _, entry -> entry.key }) { _, entry ->
                val index = entry.index
                val dragged = index == dragState.from
                val movable = index != currentIndex && queue.size > 1
                val actions = TrackItemActions(
                    onPlay = { playerViewModel.jumpToQueueIndex(index) },
                    onMoveUp = { playerViewModel.moveQueueTrack(index, index - 1) },
                    onMoveDown = { playerViewModel.moveQueueTrack(index, index + 1) },
                    onRemove = { playerViewModel.removeFromQueue(index) }
                )
                TrackItem(
                    state = TrackItemState(
                        track = queue[index],
                        isCurrentlyPlaying = index == currentIndex,
                        canMoveUp = index > 0,
                        canMoveDown = index < queue.lastIndex,
                        showArtwork = showArtwork
                    ),
                    style = TrackDisplayStyle.QUEUE,
                    actions = actions,
                    modifier = when {
                        dragged -> Modifier.zIndex(1f).graphicsLayer {
                            translationY = dragState.translation(entry.key)
                            shadowElevation = 6.dp.toPx()
                            shape = RoundedCornerShape(12.dp)
                        }
                        compact -> Modifier.animateItem(fadeInSpec = null, fadeOutSpec = null)
                        else -> Modifier
                    },
                    trailingContent = if (compact && movable) {
                        {
                            QueueDragHandle(
                                index = index,
                                lastIndex = queue.lastIndex,
                                state = dragState,
                                onMove = playerViewModel::moveQueueTrack
                            )
                        }
                    } else null
                )
            }
        }
    }
}

/**
 * Renders the queue section header with Autoplay Radio toggle, Sleep Timer picker, and Clear Queue button.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun NowPlayingQueueHeader(
    hasItems: Boolean,
    autoplayEnabled: Boolean,
    sleepTimerState: SleepTimerState,
    onToggleAutoplay: () -> Unit,
    onSelectSleepTimer: (SleepTimerOption) -> Unit,
    onClear: () -> Unit
) {
    val strings = LocalStrings.current
    val compact = LocalLayoutMetrics.current.isCompactMobile
    var timerMenuOpen by remember { mutableStateOf(false) }
    var confirmClear by remember(hasItems) { mutableStateOf(false) }
    if (confirmClear && hasItems) {
        ConfirmationDialog(
            title = strings["clear_queue"],
            message = strings["clear_queue_desc"],
            confirmLabel = strings["confirm"],
            isDestructive = true,
            onConfirm = {
                confirmClear = false
                onClear()
            },
            onDismiss = { confirmClear = false }
        )
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (compact) Arrangement.Center else Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (compact) {
            IvidsIconButton(
                onClick = onToggleAutoplay,
                size = 48.dp,
                hoverStyle = if (autoplayEnabled) IvidsHoverStyle.PRIMARY_ACCENT else IvidsHoverStyle.NEUTRAL
            ) {
                Icon(
                    imageVector = Icons.Rounded.AutoAwesome,
                    contentDescription = strings["autoplay_radio"],
                    tint = if (autoplayEnabled) IvidsColorTokens.PrimaryCyan else IvidsColorTokens.SlateMuted
                )
            }
        } else {
            FlowRow(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = strings["next_up"],
                    style = MaterialTheme.typography.titleLarge,
                    color = IvidsColorTokens.ChalkInk
                )
                IvidsTonalPill(
                    onClick = onToggleAutoplay,
                    baseColor = if (autoplayEnabled) IvidsColorTokens.PrimaryCyan.copy(alpha = 0.16f) else IvidsColorTokens.RecessedTrough,
                    hoverStyle = if (autoplayEnabled) IvidsHoverStyle.PRIMARY_ACCENT else IvidsHoverStyle.NEUTRAL,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 5.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AutoAwesome,
                        contentDescription = null,
                        tint = if (autoplayEnabled) IvidsColorTokens.PrimaryCyan else IvidsColorTokens.SlateMuted,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = strings["autoplay_radio"],
                        style = MaterialTheme.typography.labelSmall,
                        color = if (autoplayEnabled) IvidsColorTokens.PrimaryCyan else IvidsColorTokens.SlateMuted
                    )
                }
            }
        }
        Box {
            if (compact) {
                IvidsIconButton(
                    onClick = { timerMenuOpen = true },
                    size = 48.dp,
                    hoverStyle = if (sleepTimerState.isActive) IvidsHoverStyle.PRIMARY_ACCENT else IvidsHoverStyle.NEUTRAL
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Bedtime,
                        contentDescription = strings["sleep_timer"],
                        tint = if (sleepTimerState.isActive) IvidsColorTokens.PrimaryCyan else IvidsColorTokens.SlateMuted
                    )
                }
            } else {
                val timerLabel = when {
                    sleepTimerState.option == SleepTimerOption.END_OF_TRACK -> strings["sleep_timer_track_end"]
                    sleepTimerState.remainingSeconds > 0L -> "${(sleepTimerState.remainingSeconds / 60L) + 1}m"
                    else -> strings["sleep_timer"]
                }
                IvidsTonalPill(
                    onClick = { timerMenuOpen = true },
                    baseColor = if (sleepTimerState.isActive) IvidsColorTokens.PrimaryCyan.copy(alpha = 0.16f) else IvidsColorTokens.RecessedTrough,
                    hoverStyle = if (sleepTimerState.isActive) IvidsHoverStyle.PRIMARY_ACCENT else IvidsHoverStyle.NEUTRAL,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 5.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Bedtime,
                        contentDescription = null,
                        tint = if (sleepTimerState.isActive) IvidsColorTokens.PrimaryCyan else IvidsColorTokens.SlateMuted,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = timerLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (sleepTimerState.isActive) IvidsColorTokens.PrimaryCyan else IvidsColorTokens.SlateMuted
                    )
                }
            }
            DropdownMenu(
                expanded = timerMenuOpen,
                onDismissRequest = { timerMenuOpen = false },
                containerColor = IvidsColorTokens.GlassSurface
            ) {
                SleepTimerOption.entries.forEach { option ->
                    val label = when (option) {
                        SleepTimerOption.OFF -> strings["sleep_timer_off"]
                        SleepTimerOption.MIN_15 -> "15 min"
                        SleepTimerOption.MIN_30 -> "30 min"
                        SleepTimerOption.MIN_45 -> "45 min"
                        SleepTimerOption.MIN_60 -> "60 min"
                        SleepTimerOption.END_OF_TRACK -> strings["sleep_timer_track_end"]
                    }
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = label,
                                color = if (sleepTimerState.option == option) IvidsColorTokens.PrimaryCyan else IvidsColorTokens.ChalkInk
                            )
                        },
                        onClick = {
                            timerMenuOpen = false
                            onSelectSleepTimer(option)
                        }
                    )
                }
            }
        }
        if (hasItems && compact) {
            IvidsIconButton(
                onClick = { confirmClear = true },
                size = 48.dp,
                hoverStyle = IvidsHoverStyle.DESTRUCTIVE
            ) {
                Icon(Icons.Rounded.DeleteSweep, strings["clear_queue"], tint = IvidsColorTokens.SlateMuted)
            }
        } else if (hasItems) {
            TextButton(onClick = { confirmClear = true }) {
                Icon(
                    imageVector = Icons.Rounded.DeleteSweep,
                    contentDescription = null,
                    tint = IvidsColorTokens.SlateMuted,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(strings["clear_queue"], color = IvidsColorTokens.SlateMuted)
            }
        }
    }
}

/**
 * Opens the queue from the next track preview.
 */
@Composable
internal fun MobileNextUpQueueTrigger(
    nextTrack: Track?,
    queueSize: Int,
    onOpenQueue: () -> Unit,
    modifier: Modifier = Modifier
) {
    val strings = LocalStrings.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val focused by interaction.collectIsFocusedAsState()
    val highlighted = pressed || focused
    Column(
        modifier = modifier
            .fillMaxWidth()
            .widthIn(max = 460.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(IvidsColorTokens.GlassSurface.copy(alpha = 0.78f))
            .clickable(
                interactionSource = interaction,
                indication = ividsPressRipple(IvidsHoverStyle.PRIMARY_ACCENT),
                role = Role.Button,
                onClickLabel = strings["view_queue"],
                onClick = onOpenQueue
            ),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(IvidsColorTokens.RecessedTrough),
                contentAlignment = Alignment.Center
            ) {
                com.kenjigames.ividsmusic.ui.components.IvidsArtworkImage(
                    artworkUrl = nextTrack?.coverUrl,
                    contentDescription = nextTrack?.title,
                    loaderSize = 18.dp,
                    fallbackIcon = Icons.AutoMirrored.Rounded.QueueMusic,
                    fallbackIconSize = 18.dp,
                    modifier = Modifier.fillMaxSize()
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (nextTrack != null) {
                        "${strings["next_up"]}: ${nextTrack.title}"
                    } else {
                        "${strings["tab_queue"]} ($queueSize)"
                    },
                    style = MaterialTheme.typography.titleSmall,
                    color = IvidsColorTokens.ChalkInk,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = nextTrack?.artist ?: strings["queue_empty"],
                    style = MaterialTheme.typography.bodySmall,
                    color = IvidsColorTokens.SlateMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Icon(
            imageVector = Icons.Rounded.KeyboardArrowDown,
            contentDescription = null,
            modifier = Modifier.size(24.dp),
            tint = if (highlighted) IvidsColorTokens.PrimaryCyan else IvidsColorTokens.SlateMuted
        )
    }
}

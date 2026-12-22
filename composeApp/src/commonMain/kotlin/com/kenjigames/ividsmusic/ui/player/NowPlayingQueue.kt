package com.kenjigames.ividsmusic.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kenjigames.ividsmusic.domain.model.Track
import com.kenjigames.ividsmusic.domain.usecase.SleepTimerOption
import com.kenjigames.ividsmusic.domain.usecase.SleepTimerState
import com.kenjigames.ividsmusic.ui.components.IvidsHoverStyle
import com.kenjigames.ividsmusic.ui.components.IvidsTonalPill
import com.kenjigames.ividsmusic.ui.components.TrackDisplayStyle
import com.kenjigames.ividsmusic.ui.components.TrackItem
import com.kenjigames.ividsmusic.ui.components.TrackItemActions
import com.kenjigames.ividsmusic.ui.components.TrackItemState
import com.kenjigames.ividsmusic.ui.i18n.LocalStrings
import com.kenjigames.ividsmusic.ui.theme.IvidsColorTokens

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
    LazyColumn(
        verticalArrangement = Arrangement.spacedBy(6.dp),
        contentPadding = contentPadding
    ) {
        itemsIndexed(
            items = queue,
            key = { idx, item -> "${item.id}_${queue.take(idx).count { it.id == item.id }}" }
        ) { index, item ->
            TrackItem(
                state = TrackItemState(
                    track = item,
                    isCurrentlyPlaying = index == currentIndex,
                    canMoveUp = index > 0,
                    canMoveDown = index < queue.lastIndex
                ),
                style = TrackDisplayStyle.QUEUE,
                actions = TrackItemActions(
                    onPlay = { playerViewModel.jumpToQueueIndex(index) },
                    onMoveUp = { playerViewModel.moveQueueTrack(index, index - 1) },
                    onMoveDown = { playerViewModel.moveQueueTrack(index, index + 1) },
                    onRemove = { playerViewModel.removeFromQueue(index) }
                )
            )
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
    var timerMenuOpen by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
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
            Box {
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
        }
        if (hasItems) {
            TextButton(onClick = onClear) {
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
 * Renders the bottom Next Song preview button with a `"View queue"` caption underneath so mobile
 * users can jump directly from the player view into the queue without top tab chrome.
 */
@Composable
internal fun MobileNextUpQueueTrigger(
    nextTrack: Track?,
    queueSize: Int,
    onOpenQueue: () -> Unit,
    modifier: Modifier = Modifier
) {
    val strings = LocalStrings.current
    Column(
        modifier = modifier
            .fillMaxWidth()
            .widthIn(max = 460.dp)
            .clickable(onClick = onOpenQueue),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = IvidsColorTokens.GlassSurface.copy(alpha = 0.78f),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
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
                com.kenjigames.ividsmusic.ui.components.IvidsQueueClockIcon(
                    tint = IvidsColorTokens.SlateMuted,
                    contentDescription = strings["view_queue"],
                    modifier = Modifier.size(20.dp)
                )
            }
        }
        Text(
            text = strings["view_queue"],
            style = MaterialTheme.typography.labelMedium,
            color = IvidsColorTokens.SlateMuted
        )
    }
}

package com.kenjigames.ividsmusic.ui.screens.queue

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kenjigames.ividsmusic.ui.components.FramedScreenContainer
import com.kenjigames.ividsmusic.ui.components.IvidsExpandedSubpageCollapseButton
import com.kenjigames.ividsmusic.ui.components.IvidsHoverStyle
import com.kenjigames.ividsmusic.ui.components.IvidsTonalPill
import com.kenjigames.ividsmusic.ui.components.LocalExpandedSubpageCollapse
import com.kenjigames.ividsmusic.ui.components.TrackDisplayStyle
import com.kenjigames.ividsmusic.ui.components.TrackItem
import com.kenjigames.ividsmusic.ui.components.TrackItemActions
import com.kenjigames.ividsmusic.ui.components.TrackItemState
import com.kenjigames.ividsmusic.ui.i18n.LocalStrings
import com.kenjigames.ividsmusic.ui.player.PlayerUiState
import com.kenjigames.ividsmusic.ui.player.PlayerViewModel
import com.kenjigames.ividsmusic.ui.theme.IvidsColorTokens
import com.kenjigames.ividsmusic.ui.theme.ividsContentHorizontalPadding
import com.kenjigames.ividsmusic.ui.theme.ividsListScreenPadding

/**
 * Full-page framed playback queue screen rendered when the Desktop Queue sidebar card is expanded,
 * displaying Now Playing, reorderable Next Up items, Autoplay Radio toggle, and Clear Queue.
 */
@Composable
fun QueueScreen(
    playerState: PlayerUiState,
    playerViewModel: PlayerViewModel,
    onOpenSongDetail: (String) -> Unit,
    onOpenArtist: (String, String) -> Unit,
    modifier: Modifier = Modifier
) {
    val gutter = ividsContentHorizontalPadding()
    FramedScreenContainer(
        maxWidth = 1040.dp,
        modifier = modifier.fillMaxSize()
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(ividsListScreenPadding(top = 22.dp))
                .padding(horizontal = gutter)
        ) {
            QueueContentPanel(
                playerState = playerState,
                onJumpTo = playerViewModel::jumpToQueueIndex,
                onMoveTrack = playerViewModel::moveQueueTrack,
                onRemove = playerViewModel::removeFromQueue,
                onClear = playerViewModel::clearQueue,
                onToggleAutoplay = playerViewModel::toggleAutoplay,
                onOpenSongDetail = onOpenSongDetail,
                onOpenArtist = onOpenArtist
            )
        }
    }
}

/**
 * Shared queue header, inline expanded-subpage collapse control, Autoplay Radio toggle, and
 * reorderable [TrackItem] (`QUEUE`) list reading [LocalStrings] and [LocalExpandedSubpageCollapse].
 */
@Composable
internal fun QueueContentPanel(
    playerState: PlayerUiState,
    onJumpTo: (Int) -> Unit,
    onMoveTrack: (Int, Int) -> Unit,
    onRemove: (Int) -> Unit,
    onClear: () -> Unit,
    onToggleAutoplay: () -> Unit,
    modifier: Modifier = Modifier,
    onOpenSongDetail: ((String) -> Unit)? = null,
    onOpenArtist: ((String, String) -> Unit)? = null
) {
    val strings = LocalStrings.current
    val onCollapseSubpage = LocalExpandedSubpageCollapse.current

    Column(modifier = modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = strings["queue"],
                style = MaterialTheme.typography.headlineSmall,
                color = IvidsColorTokens.ChalkInk
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (playerState.queue.isNotEmpty()) {
                    TextButton(onClick = onClear) {
                        Icon(
                            Icons.Rounded.DeleteSweep,
                            null,
                            tint = IvidsColorTokens.SlateMuted,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(strings["clear_queue"], color = IvidsColorTokens.SlateMuted)
                    }
                }
                if (onCollapseSubpage != null) {
                    IvidsExpandedSubpageCollapseButton(onCollapse = onCollapseSubpage)
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        IvidsTonalPill(
            onClick = onToggleAutoplay,
            baseColor = if (playerState.autoplayEnabled) {
                IvidsColorTokens.PrimaryCyan.copy(alpha = 0.16f)
            } else {
                IvidsColorTokens.GlassSurface
            },
            hoverStyle = if (playerState.autoplayEnabled) IvidsHoverStyle.PRIMARY_ACCENT else IvidsHoverStyle.NEUTRAL,
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(
                imageVector = Icons.Rounded.AutoAwesome,
                contentDescription = null,
                tint = if (playerState.autoplayEnabled) IvidsColorTokens.PrimaryCyan else IvidsColorTokens.SlateMuted,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = strings["autoplay_radio"],
                style = MaterialTheme.typography.labelLarge,
                color = if (playerState.autoplayEnabled) IvidsColorTokens.PrimaryCyan else IvidsColorTokens.SlateMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        HorizontalDivider(
            color = IvidsColorTokens.HairlineSubtle,
            modifier = Modifier.padding(vertical = 12.dp)
        )

        if (playerState.queue.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    strings["queue_empty"],
                    style = MaterialTheme.typography.bodyMedium,
                    color = IvidsColorTokens.SlateMuted
                )
            }
        } else {
            val activeIndex = playerState.currentIndex.coerceIn(-1, playerState.queue.lastIndex)
            val nowPlayingTrack = playerState.queue.getOrNull(activeIndex)
            val upNextEntries = playerState.queue.mapIndexed { idx, track -> idx to track }
                .filter { (idx, _) -> idx != activeIndex }

            LazyColumn(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                if (nowPlayingTrack != null) {
                    item(key = "q_hdr_now") {
                        Text(
                            text = strings["now_playing_section"],
                            style = MaterialTheme.typography.labelMedium,
                            color = IvidsColorTokens.SlateMuted,
                            modifier = Modifier.padding(bottom = 2.dp)
                        )
                    }
                    item(key = "q_now_${nowPlayingTrack.id}") {
                        TrackItem(
                            state = TrackItemState(
                                track = nowPlayingTrack,
                                isCurrentlyPlaying = true
                            ),
                            style = TrackDisplayStyle.QUEUE,
                            actions = TrackItemActions(
                                onPlay = { onJumpTo(activeIndex) },
                                onOpenDetails = { onOpenSongDetail?.invoke(nowPlayingTrack.id) },
                                onOpenArtist = onOpenArtist?.let { cb ->
                                    { cb(nowPlayingTrack.artistId, nowPlayingTrack.artist) }
                                },
                                onRemove = { onRemove(activeIndex) }
                            )
                        )
                    }
                }

                if (upNextEntries.isNotEmpty()) {
                    item(key = "q_hdr_next") {
                        Text(
                            text = strings["next_up_section"],
                            style = MaterialTheme.typography.labelMedium,
                            color = IvidsColorTokens.SlateMuted,
                            modifier = Modifier.padding(top = 8.dp, bottom = 2.dp)
                        )
                    }
                    itemsIndexed(
                        upNextEntries,
                        key = { _, pair -> "q_next_${pair.first}_${pair.second.id}" }
                    ) { _, (idx, item) ->
                        TrackItem(
                            state = TrackItemState(
                                track = item,
                                isCurrentlyPlaying = false,
                                canMoveUp = idx > 0 && idx - 1 != activeIndex,
                                canMoveDown = idx < playerState.queue.lastIndex && idx + 1 != activeIndex
                            ),
                            style = TrackDisplayStyle.QUEUE,
                            actions = TrackItemActions(
                                onPlay = { onJumpTo(idx) },
                                onOpenDetails = { onOpenSongDetail?.invoke(item.id) },
                                onOpenArtist = onOpenArtist?.let { cb ->
                                    { cb(item.artistId, item.artist) }
                                },
                                onMoveUp = { onMoveTrack(idx, idx - 1) },
                                onMoveDown = { onMoveTrack(idx, idx + 1) },
                                onRemove = { onRemove(idx) }
                            )
                        )
                    }
                }
            }
        }
    }
}

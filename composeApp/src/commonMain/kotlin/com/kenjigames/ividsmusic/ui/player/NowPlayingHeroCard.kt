package com.kenjigames.ividsmusic.ui.player

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.ThumbDownOffAlt
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.kenjigames.ividsmusic.domain.model.Track
import com.kenjigames.ividsmusic.ui.components.IvidsHoverStyle
import com.kenjigames.ividsmusic.ui.components.IvidsIconButton
import com.kenjigames.ividsmusic.ui.components.IvidsMarqueeText
import com.kenjigames.ividsmusic.ui.components.IvidsScrubber
import com.kenjigames.ividsmusic.ui.components.IvidsTonalPill
import com.kenjigames.ividsmusic.ui.i18n.LocalStrings
import com.kenjigames.ividsmusic.ui.shell.HorizontalSwipeAction
import com.kenjigames.ividsmusic.ui.shell.resolveHorizontalSwipeAction
import com.kenjigames.ividsmusic.ui.theme.IvidsColorTokens
import com.kenjigames.ividsmusic.ui.theme.IvidsTextStyles
import com.kenjigames.ividsmusic.ui.theme.LocalLayoutMetrics
import kotlin.math.roundToInt

/**
 * Renders the central artwork (supporting horizontal swipe skip), [IvidsScrubber] seek bar,
 * transport controls, quick actions, and optional software volume controls inside [NowPlayingSheet].
 */
@Composable
internal fun NowPlayingHeroCard(
    track: Track?,
    playerState: PlayerUiState,
    onOpenArtist: () -> Unit,
    onOpenPlaylistPicker: () -> Unit,
    playerViewModel: PlayerViewModel,
    showVolumeControls: Boolean = true,
    maxArtworkSize: Dp = 310.dp,
    onSwipePrevious: (() -> Unit)? = null,
    onSwipeNext: (() -> Unit)? = null
) {
    val strings = LocalStrings.current
    val density = LocalDensity.current
    var coverSwipePx by remember(track?.id) { mutableStateOf(0f) }
    val animatedCoverSwipePx by animateFloatAsState(
        targetValue = coverSwipePx,
        animationSpec = spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessMedium),
        label = "CoverSwipeOffset"
    )
    val maxSwipePx = with(density) { 96.dp.toPx() }

    Column(
        modifier = Modifier.fillMaxWidth().widthIn(max = 460.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .widthIn(max = maxArtworkSize)
                .fillMaxWidth(0.76f)
                .aspectRatio(1f)
                .offset { IntOffset(animatedCoverSwipePx.roundToInt(), 0) }
                .pointerInput(track?.id, playerState.canSkipPrevious, playerState.canSkipNext) {
                    if (onSwipeNext == null && onSwipePrevious == null) return@pointerInput
                    detectHorizontalDragGestures(
                        onHorizontalDrag = { change, dragAmount ->
                            change.consume()
                            coverSwipePx = (coverSwipePx + dragAmount).coerceIn(-maxSwipePx, maxSwipePx)
                        },
                        onDragEnd = {
                            val swipeDp = with(density) { coverSwipePx.toDp().value }
                            coverSwipePx = 0f
                            when (
                                resolveHorizontalSwipeAction(
                                    offsetDp = swipeDp,
                                    thresholdDp = 72f,
                                    canSkipPrevious = playerState.canSkipPrevious,
                                    canSkipNext = playerState.canSkipNext
                                )
                            ) {
                                HorizontalSwipeAction.SKIP_NEXT -> onSwipeNext?.invoke()
                                HorizontalSwipeAction.SKIP_PREVIOUS -> onSwipePrevious?.invoke()
                                HorizontalSwipeAction.NONE -> Unit
                            }
                        },
                        onDragCancel = { coverSwipePx = 0f }
                    )
                }
                .shadow(28.dp, RoundedCornerShape(24.dp), ambientColor = Color.Black, spotColor = Color.Black)
                .clip(RoundedCornerShape(24.dp))
                .background(IvidsColorTokens.GlassSurface),
            contentAlignment = Alignment.Center
        ) {
            com.kenjigames.ividsmusic.ui.components.IvidsArtworkImage(
                artworkUrl = track?.coverUrl,
                contentDescription = track?.title,
                loaderSize = 54.dp,
                fallbackIcon = Icons.Rounded.MusicNote,
                fallbackIconSize = 72.dp,
                modifier = Modifier.fillMaxSize()
            )
        }

        Spacer(modifier = Modifier.height(22.dp))

        if (LocalLayoutMetrics.current.isCompactMobile) {
            IvidsMarqueeText(
                text = track?.title ?: strings["song_no_track"],
                style = MaterialTheme.typography.headlineMedium,
                color = IvidsColorTokens.ChalkInk,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(4.dp))
            IvidsMarqueeText(
                text = track?.artist ?: "—",
                style = MaterialTheme.typography.titleMedium,
                color = IvidsColorTokens.SlateMuted,
                textAlign = TextAlign.Center,
                modifier = Modifier.clickable(enabled = track != null, onClick = onOpenArtist)
            )
        } else {
            Text(
                text = track?.title ?: strings["song_no_track"],
                style = MaterialTheme.typography.headlineMedium,
                color = IvidsColorTokens.ChalkInk,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = track?.artist ?: "—",
                style = MaterialTheme.typography.titleMedium,
                color = IvidsColorTokens.SlateMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.clickable(enabled = track != null, onClick = onOpenArtist)
            )
        }

        Spacer(modifier = Modifier.height(18.dp))

        PlaybackTransportControls(
            state = PlaybackTransportState(
                isPlaying = playerState.isPlaying,
                isShuffle = playerState.isShuffleEnabled,
                repeatMode = playerState.repeatMode,
                positionMs = playerState.positionMs,
                durationMs = playerState.durationMs,
                isBuffering = playerState.isBuffering,
                isSeekEnabled = track != null
            ),
            actions = PlaybackTransportActions(
                onTogglePlayPause = playerViewModel::togglePlayPause,
                onPrevious = playerViewModel::previous,
                onNext = playerViewModel::next,
                onToggleShuffle = playerViewModel::toggleShuffle,
                onCycleRepeat = playerViewModel::cycleRepeatMode,
                onSeekToFraction = { fraction ->
                    playerViewModel.seekTo((fraction * playerState.durationMs.coerceAtLeast(0L)).toLong())
                }
            ),
            style = TransportBarStyle.MOBILE_SHEET,
            modifier = Modifier.fillMaxWidth()
        )

        Spacer(modifier = Modifier.height(14.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            IvidsIconButton(onClick = playerViewModel::toggleLikeCurrent, size = 44.dp) {
                Icon(
                    imageVector = if (playerState.isCurrentLiked) {
                        Icons.Rounded.Favorite
                    } else {
                        Icons.Rounded.FavoriteBorder
                    },
                    contentDescription = strings["like"],
                    tint = if (playerState.isCurrentLiked) IvidsColorTokens.DangerCoral else IvidsColorTokens.SlateMuted
                )
            }
            IvidsIconButton(onClick = playerViewModel::dislikeCurrent, size = 44.dp) {
                Icon(
                    imageVector = Icons.Rounded.ThumbDownOffAlt,
                    contentDescription = strings["dislike"],
                    tint = IvidsColorTokens.SlateMuted
                )
            }
            IvidsIconButton(
                onClick = onOpenPlaylistPicker,
                enabled = track != null,
                size = 44.dp
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.PlaylistAdd,
                    contentDescription = strings["add_to_playlist"],
                    tint = IvidsColorTokens.ChalkInk
                )
            }
            if (LocalLayoutMetrics.current.isCompactMobile) {
                IvidsIconButton(onClick = { playerViewModel.downloadCurrent() }, size = 44.dp) {
                    Icon(
                        imageVector = Icons.Rounded.Download,
                        contentDescription = strings[if (playerState.isCurrentDownloaded) "saved_offline" else "download_track"],
                        tint = IvidsColorTokens.ChalkInk
                    )
                }
            } else {
                IvidsTonalPill(
                    onClick = { playerViewModel.downloadCurrent() },
                    baseColor = IvidsColorTokens.GlassSurface.copy(alpha = 0.85f),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 7.dp)
                ) {
                    Icon(
                        imageVector = if (playerState.isCurrentDownloaded) {
                            Icons.Rounded.DownloadDone
                        } else {
                            Icons.Rounded.Download
                        },
                        contentDescription = strings["download_track"],
                        tint = if (playerState.isCurrentDownloaded) {
                            IvidsColorTokens.SuccessMint
                        } else {
                            IvidsColorTokens.ChalkInk
                        },
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = playerState.activeQuality.label,
                        style = IvidsTextStyles.tabularBadge(),
                        color = IvidsColorTokens.ChalkInk
                    )
                }
            }
        }

        if (showVolumeControls) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                val soundActive = !playerState.isMuted
                IvidsIconButton(
                    onClick = playerViewModel::toggleMute,
                    size = 40.dp,
                    hoverStyle = if (soundActive) IvidsHoverStyle.PRIMARY_ACCENT else IvidsHoverStyle.NEUTRAL
                ) {
                    Icon(
                        imageVector = if (playerState.isMuted) {
                            Icons.AutoMirrored.Rounded.VolumeOff
                        } else {
                            Icons.AutoMirrored.Rounded.VolumeUp
                        },
                        contentDescription = strings["volume"],
                        tint = if (soundActive) IvidsColorTokens.PrimaryCyan else IvidsColorTokens.SlateMuted
                    )
                }
                IvidsScrubber(
                    value = playerState.volume,
                    onValueChange = playerViewModel::setVolume,
                    valueRange = 0f..1f,
                    alwaysShowThumb = true,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

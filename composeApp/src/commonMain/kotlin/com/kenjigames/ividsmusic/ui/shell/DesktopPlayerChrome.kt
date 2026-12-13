package com.kenjigames.ividsmusic.ui.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.input.pointer.PointerIcon
import com.kenjigames.ividsmusic.ui.theme.tvFocusGroup
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.kenjigames.ividsmusic.ui.components.BlurredArtworkBackdrop
import com.kenjigames.ividsmusic.ui.components.IvidsHoverStyle
import com.kenjigames.ividsmusic.ui.components.IvidsIconButton
import com.kenjigames.ividsmusic.ui.components.IvidsScrubber
import com.kenjigames.ividsmusic.ui.i18n.LocalStrings
import com.kenjigames.ividsmusic.ui.player.PlaybackTransportActions
import com.kenjigames.ividsmusic.ui.player.PlaybackTransportControls
import com.kenjigames.ividsmusic.ui.player.PlaybackTransportState
import com.kenjigames.ividsmusic.ui.player.PlayerUiState
import com.kenjigames.ividsmusic.ui.player.PlayerViewModel
import com.kenjigames.ividsmusic.ui.player.TransportBarStyle
import com.kenjigames.ividsmusic.ui.theme.IvidsColorTokens
import com.kenjigames.ividsmusic.ui.theme.LocalLayoutMetrics
import com.kenjigames.ividsmusic.ui.theme.tvFocusable

/**
 * Persistent 88dp hi-fi player deck across Desktop and Android TV featuring blurred cover-artwork
 * backdrop, shared [PlaybackTransportControls], and volume/queue utility controls.
 */
@Composable
internal fun DesktopPlayerDeck(
    playerState: PlayerUiState,
    queueOpen: Boolean,
    onToggleQueue: () -> Unit,
    onOpenArtist: (String, String) -> Unit,
    onOpenSongDetail: (String) -> Unit,
    playerViewModel: PlayerViewModel,
    lyricsOpen: Boolean = false,
    onOpenLyrics: (String) -> Unit = {},
    onToggleMiniPlayer: (() -> Unit)? = null,
    onOpenNowPlayingStage: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val strings = LocalStrings.current
    val metrics = LocalLayoutMetrics.current
    val isTvMode = metrics.isTvMode
    val track = playerState.currentTrack
    val hasPlayable = track != null || playerState.queue.isNotEmpty()
    val sideOverscan = if (isTvMode) metrics.tvOverscanHorizontal else 0.dp
    val bottomOverscan = if (isTvMode) metrics.tvOverscanVertical else 0.dp

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(if (isTvMode) 76.dp + bottomOverscan else 88.dp)
            .clipToBounds()
            .background(IvidsColorTokens.AbyssRail)
            .tvFocusGroup()
    ) {
        if (track != null) {
            BlurredArtworkBackdrop(
                artworkUrl = track.coverUrl,
                tintColor = null,
                scrimAlpha = 0.78f,
                fallbackColor = IvidsColorTokens.AbyssRail,
                modifier = Modifier.matchParentSize()
            )
        }

        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(
                    start = 20.dp + sideOverscan,
                    end = 20.dp + sideOverscan,
                    bottom = bottomOverscan
                ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.weight(0.29f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(52.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(IvidsColorTokens.GlassSurface)
                        .then(if (track != null) Modifier.pointerHoverIcon(PointerIcon.Hand) else Modifier)
                        .tvFocusable(shape = RoundedCornerShape(10.dp))
                        .clickable(enabled = track != null) {
                            if (isTvMode && onOpenNowPlayingStage != null) {
                                onOpenNowPlayingStage()
                            } else {
                                track?.let { onOpenSongDetail(it.id) }
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    if (track != null && track.coverUrl.isNotBlank()) {
                        com.kenjigames.ividsmusic.ui.components.IvidsArtworkImage(
                            artworkUrl = track.coverUrl,
                            contentDescription = track.title,
                            loaderSize = 24.dp,
                            fallbackIcon = Icons.Rounded.MusicNote,
                            fallbackIconSize = 22.dp,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Icon(Icons.Rounded.MusicNote, null, tint = IvidsColorTokens.SlateMuted)
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = track?.title ?: strings["song_no_track"],
                        style = MaterialTheme.typography.titleMedium,
                        color = if (track != null) IvidsColorTokens.ChalkInk else IvidsColorTokens.SlateMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .then(if (track != null) Modifier.pointerHoverIcon(PointerIcon.Hand) else Modifier)
                            .clickable(enabled = track != null) { track?.let { onOpenSongDetail(it.id) } }
                    )
                    if (track != null) {
                        val errorText = playerState.errorMessage
                        if (errorText != null) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = errorText,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = IvidsColorTokens.DangerCoral,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                                IvidsIconButton(
                                    onClick = playerViewModel::retryCurrent,
                                    size = 26.dp,
                                    hoverStyle = IvidsHoverStyle.DESTRUCTIVE
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Refresh,
                                        contentDescription = strings["retry"],
                                        tint = IvidsColorTokens.DangerCoral,
                                        modifier = Modifier.size(15.dp)
                                    )
                                }
                                IvidsIconButton(
                                    onClick = playerViewModel::dismissError,
                                    size = 26.dp
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = strings["close"],
                                        tint = IvidsColorTokens.SlateMuted,
                                        modifier = Modifier.size(15.dp)
                                    )
                                }
                            }
                        } else {
                            Text(
                                text = track.artist,
                                style = MaterialTheme.typography.bodySmall,
                                color = IvidsColorTokens.SlateMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .pointerHoverIcon(PointerIcon.Hand)
                                    .clickable { onOpenArtist(track.artistId, track.artist) }
                            )
                        }
                    }
                }
            }

            PlaybackTransportControls(
                state = PlaybackTransportState(
                    isPlaying = playerState.isPlaying,
                    isShuffle = playerState.isShuffleEnabled,
                    repeatMode = playerState.repeatMode,
                    positionMs = playerState.positionMs,
                    durationMs = playerState.durationMs,
                    isBuffering = playerState.isBuffering,
                    hasPlayable = hasPlayable,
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
                style = TransportBarStyle.DESKTOP_DECK,
                modifier = Modifier.weight(0.38f)
            )

            Row(
                modifier = Modifier
                    .weight(0.33f)
                    .padding(end = if (isTvMode) 4.dp else 18.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp, Alignment.End)
            ) {
                if (track != null) {
                    IvidsIconButton(
                        onClick = playerViewModel::toggleLikeCurrent,
                        size = 34.dp,
                        hoverStyle = if (playerState.isCurrentLiked) IvidsHoverStyle.DESTRUCTIVE else IvidsHoverStyle.NEUTRAL,
                        tooltip = strings["like"]
                    ) {
                        Icon(
                            imageVector = if (playerState.isCurrentLiked) {
                                Icons.Rounded.Favorite
                            } else {
                                Icons.Rounded.FavoriteBorder
                            },
                            contentDescription = strings["like"],
                            tint = if (playerState.isCurrentLiked) IvidsColorTokens.DangerCoral else IvidsColorTokens.SlateMuted,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    if (!isTvMode) {
                        IvidsIconButton(
                            onClick = { playerViewModel.downloadCurrent() },
                            size = 34.dp,
                            tooltip = if (playerState.isCurrentDownloaded) strings["saved_offline"] else strings["download_track"]
                        ) {
                            Icon(
                                imageVector = if (playerState.isCurrentDownloaded) {
                                    Icons.Rounded.DownloadDone
                                } else {
                                    Icons.Rounded.Download
                                },
                                contentDescription = strings["download_track"],
                                tint = if (playerState.isCurrentDownloaded) IvidsColorTokens.SuccessMint else IvidsColorTokens.SlateMuted,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        IvidsIconButton(
                            onClick = { onOpenSongDetail(track.id) },
                            size = 34.dp,
                            tooltip = strings["more_info"]
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Info,
                                contentDescription = strings["more_info"],
                                tint = IvidsColorTokens.SlateMuted,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                    IvidsIconButton(
                        onClick = { onOpenLyrics(track.id) },
                        size = 34.dp,
                        hoverStyle = if (lyricsOpen) IvidsHoverStyle.PRIMARY_ACCENT else IvidsHoverStyle.NEUTRAL,
                        tooltip = strings["lyrics"]
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Lyrics,
                            contentDescription = strings["lyrics"],
                            tint = if (lyricsOpen) IvidsColorTokens.PrimaryCyan else IvidsColorTokens.SlateMuted,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                if (onOpenNowPlayingStage != null && isTvMode) {
                    IvidsIconButton(
                        onClick = onOpenNowPlayingStage,
                        size = 36.dp,
                        enabled = track != null,
                        tooltip = strings["tv_open_stage"]
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Fullscreen,
                            contentDescription = strings["tv_open_stage"],
                            tint = IvidsColorTokens.ChalkInk,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                } else if (onToggleMiniPlayer != null && !isTvMode) {
                    IvidsIconButton(
                        onClick = onToggleMiniPlayer,
                        size = 34.dp,
                        tooltip = strings["mini_player"]
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PictureInPictureAlt,
                            contentDescription = strings["mini_player"],
                            tint = IvidsColorTokens.SlateMuted,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                IvidsIconButton(
                    onClick = onToggleQueue,
                    size = 34.dp,
                    hoverStyle = if (queueOpen) IvidsHoverStyle.PRIMARY_ACCENT else IvidsHoverStyle.NEUTRAL,
                    tooltip = strings["queue"]
                ) {
                    com.kenjigames.ividsmusic.ui.components.IvidsQueueClockIcon(
                        tint = if (queueOpen) IvidsColorTokens.PrimaryCyan else IvidsColorTokens.SlateMuted,
                        contentDescription = strings["queue"],
                        modifier = Modifier.size(20.dp)
                    )
                }
                val soundActive = !playerState.isMuted
                IvidsIconButton(
                    onClick = playerViewModel::toggleMute,
                    size = 34.dp,
                    hoverStyle = if (soundActive) IvidsHoverStyle.PRIMARY_ACCENT else IvidsHoverStyle.NEUTRAL,
                    tooltip = strings["volume"]
                ) {
                    Icon(
                        imageVector = if (playerState.isMuted) {
                            Icons.AutoMirrored.Rounded.VolumeOff
                        } else {
                            Icons.AutoMirrored.Rounded.VolumeUp
                        },
                        contentDescription = strings["volume"],
                        tint = if (soundActive) IvidsColorTokens.PrimaryCyan else IvidsColorTokens.SlateMuted,
                        modifier = Modifier.size(19.dp)
                    )
                }
                IvidsScrubber(
                    value = playerState.volume,
                    onValueChange = playerViewModel::setVolume,
                    valueRange = 0f..1f,
                    modifier = Modifier
                        .widthIn(
                            min = if (isTvMode) 68.dp else 96.dp,
                            max = if (isTvMode) 110.dp else 148.dp
                        )
                        .fillMaxWidth(0.55f)
                )
            }
        }
    }
}

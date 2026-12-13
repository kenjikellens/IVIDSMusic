package com.kenjigames.ividsmusic.ui.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.window.WindowDraggableArea
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.rememberWindowState
import com.kenjigames.ividsmusic.ui.components.IvidsArtworkImage
import com.kenjigames.ividsmusic.ui.components.IvidsHoverStyle
import com.kenjigames.ividsmusic.ui.components.IvidsIconButton
import com.kenjigames.ividsmusic.ui.components.IvidsPlayCircleButton
import com.kenjigames.ividsmusic.ui.i18n.LocalStrings
import com.kenjigames.ividsmusic.ui.player.PlayerViewModel
import com.kenjigames.ividsmusic.ui.theme.IvidsColorTokens
import com.kenjigames.ividsmusic.ui.theme.IvidsTheme

/**
 * Compact, borderless Always-on-Top floating desktop mini-player window displaying active artwork,
 * track metadata, live progress bar, transport controls, like toggle, and a restore button.
 */
@Composable
fun DesktopMiniPlayerWindow(
    playerViewModel: PlayerViewModel,
    onRestoreMainWindow: () -> Unit,
    onCloseMiniPlayer: () -> Unit
) {
    val state by playerViewModel.uiState.collectAsState()
    val strings = LocalStrings.current
    val miniState = rememberWindowState(
        width = 372.dp,
        height = 122.dp,
        position = WindowPosition.Aligned(Alignment.BottomEnd)
    )

    Window(
        onCloseRequest = onCloseMiniPlayer,
        title = "IVIDS Mini Player",
        state = miniState,
        undecorated = true,
        transparent = true,
        resizable = false,
        alwaysOnTop = true
    ) {
        IvidsTheme(dynamicTintEnabled = false) {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = IvidsColorTokens.GlassSurface,
                shadowElevation = 18.dp,
                modifier = Modifier.fillMaxSize()
            ) {
                WindowDraggableArea(modifier = Modifier.fillMaxSize()) {
                    val track = state.currentTrack
                    val progress = if (state.durationMs > 0L) {
                        (state.positionMs.toFloat() / state.durationMs.toFloat()).coerceIn(0f, 1f)
                    } else {
                        0f
                    }
                    Column(modifier = Modifier.fillMaxSize()) {
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(46.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(IvidsColorTokens.RecessedTrough),
                                    contentAlignment = Alignment.Center
                                ) {
                                    IvidsArtworkImage(
                                        artworkUrl = track?.coverUrl,
                                        contentDescription = track?.title ?: "IVIDS Music",
                                        loaderSize = 22.dp,
                                        fallbackIcon = Icons.Rounded.MusicNote,
                                        fallbackIconSize = 22.dp,
                                        modifier = Modifier.matchParentSize()
                                    )
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = track?.title ?: strings["app_name"],
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                        color = IvidsColorTokens.ChalkInk,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = track?.artist ?: strings["no_track_playing"],
                                        style = MaterialTheme.typography.bodySmall,
                                        color = IvidsColorTokens.SlateMuted,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                IvidsIconButton(
                                    onClick = onRestoreMainWindow,
                                    size = 32.dp,
                                    hoverStyle = IvidsHoverStyle.PRIMARY_ACCENT
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.OpenInFull,
                                        contentDescription = strings["expand"],
                                        tint = IvidsColorTokens.PrimaryCyan,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                                IvidsIconButton(onClick = onCloseMiniPlayer, size = 32.dp) {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = strings["close"],
                                        tint = IvidsColorTokens.SlateMuted,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                IvidsIconButton(
                                    onClick = playerViewModel::toggleLikeCurrent,
                                    size = 32.dp,
                                    enabled = track != null
                                ) {
                                    Icon(
                                        imageVector = if (state.isCurrentLiked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                                        contentDescription = strings["like"],
                                        tint = if (state.isCurrentLiked) IvidsColorTokens.DangerCoral else IvidsColorTokens.SlateMuted,
                                        modifier = Modifier.size(17.dp)
                                    )
                                }
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    IvidsIconButton(onClick = playerViewModel::previous, size = 34.dp) {
                                        Icon(
                                            imageVector = Icons.Rounded.SkipPrevious,
                                            contentDescription = strings["previous"],
                                            tint = IvidsColorTokens.ChalkInk,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                    IvidsPlayCircleButton(
                                        isPlaying = state.isPlaying,
                                        isBuffering = state.isBuffering || state.isResolving,
                                        onClick = playerViewModel::togglePlayPause,
                                        contentDescription = if (state.isPlaying) strings["pause"] else strings["play"],
                                        size = 38.dp,
                                        iconSize = 22.dp
                                    )
                                    IvidsIconButton(onClick = playerViewModel::next, size = 34.dp) {
                                        Icon(
                                            imageVector = Icons.Rounded.SkipNext,
                                            contentDescription = strings["next"],
                                            tint = IvidsColorTokens.ChalkInk,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                                Box(modifier = Modifier.size(32.dp))
                            }
                        }

                        LinearProgressIndicator(
                            progress = { progress },
                            color = IvidsColorTokens.PrimaryCyan,
                            trackColor = IvidsColorTokens.RecessedTrough,
                            modifier = Modifier.fillMaxWidth().height(2.dp)
                        )
                    }
                }
            }
        }
    }
}

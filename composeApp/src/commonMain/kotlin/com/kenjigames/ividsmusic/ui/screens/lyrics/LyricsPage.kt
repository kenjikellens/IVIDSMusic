package com.kenjigames.ividsmusic.ui.screens.lyrics

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kenjigames.ividsmusic.domain.model.Track
import com.kenjigames.ividsmusic.domain.model.TrackLyrics
import com.kenjigames.ividsmusic.domain.model.getOrNull
import com.kenjigames.ividsmusic.domain.port.LibraryRepository
import com.kenjigames.ividsmusic.domain.port.MusicDiscoveryRepository
import com.kenjigames.ividsmusic.domain.port.RichMetadataRepository
import com.kenjigames.ividsmusic.ui.components.BlurredArtworkBackdrop
import com.kenjigames.ividsmusic.ui.components.IvidsArtworkImage
import com.kenjigames.ividsmusic.ui.components.IvidsExpandChevronsIcon
import com.kenjigames.ividsmusic.ui.components.IvidsIconButton
import com.kenjigames.ividsmusic.ui.components.IvidsLoaderLayout
import com.kenjigames.ividsmusic.ui.components.IvidsLoaderStyle
import com.kenjigames.ividsmusic.ui.components.IvidsLoadingIndicator
import com.kenjigames.ividsmusic.ui.components.IvidsPlayCircleButton
import com.kenjigames.ividsmusic.ui.components.LocalExpandedSubpageCollapse
import com.kenjigames.ividsmusic.ui.i18n.LocalStrings
import com.kenjigames.ividsmusic.ui.player.PlayerViewModel
import com.kenjigames.ividsmusic.ui.screens.IvidsSubpage
import com.kenjigames.ividsmusic.ui.state.AsyncFieldLoader
import com.kenjigames.ividsmusic.ui.state.AsyncFieldState
import com.kenjigames.ividsmusic.ui.theme.IvidsColorTokens
import com.kenjigames.ividsmusic.ui.theme.ividsScreenPadding

/**
 * Object-oriented Lyrics page implementing [IvidsSubpage] for both Desktop's floating right
 * sidebar (`isSidebar = true`) and full-screen Mobile/Desktop presentation (`isSidebar = false`).
 * Supports live synced-line auto-scroll, click-to-seek, plain text, and instrumental states.
 */
class LyricsPage(
    private val trackId: String,
    private val discoveryRepository: MusicDiscoveryRepository,
    private val libraryRepository: LibraryRepository,
    private val richMetadataRepository: RichMetadataRepository,
    private val playerViewModel: PlayerViewModel,
    private val onArtworkResolved: (String?) -> Unit = {}
) : IvidsSubpage {

    /**
     * Loads the track and its lyrics asynchronously and renders the synced/plain lyrics reader
     * adapted for [isSidebar] or full-screen presentation.
     */
    @Composable
    override fun Render(isSidebar: Boolean, modifier: Modifier) {
        val strings = LocalStrings.current
        val playerState by playerViewModel.uiState.collectAsState()
        val onCollapseExpanded = LocalExpandedSubpageCollapse.current
        val initialSeed = remember(trackId, playerState.currentTrack?.id, playerState.queue.size) {
            playerState.currentTrack?.takeIf { it.id == trackId }
                ?: playerState.queue.firstOrNull { it.id == trackId }
                ?: discoveryRepository.findCachedTrack(trackId)
        }
        var track by remember(trackId) { mutableStateOf<Track?>(initialSeed) }
        var lyricsState by remember(trackId) { mutableStateOf<AsyncFieldState<TrackLyrics>>(AsyncFieldState.Loading) }

        LaunchedEffect(trackId) {
            lyricsState = AsyncFieldState.Loading
            val resolved = initialSeed
                ?: libraryRepository.getTrack(trackId)
                ?: discoveryRepository.getTrackDetails(trackId).getOrNull()
            track = resolved
            onArtworkResolved(resolved?.coverUrl)
            if (resolved == null) {
                lyricsState = AsyncFieldState.Empty
            } else {
                lyricsState = AsyncFieldLoader.loadValue { richMetadataRepository.getLyrics(resolved).getOrNull() }
            }
        }

        val activeTrack = track
        val isActivelyPlaying = activeTrack != null && playerState.currentTrack?.id == activeTrack.id
        val isPlayingNow = isActivelyPlaying && playerState.isPlaying
        val isBufferingNow = isActivelyPlaying && playerState.isBuffering

        val content: @Composable (Modifier) -> Unit = { containerModifier ->
            Column(
                modifier = containerModifier.padding(
                    horizontal = if (isSidebar) 18.dp else 28.dp,
                    vertical = if (isSidebar) 12.dp else 20.dp
                ),
                verticalArrangement = Arrangement.spacedBy(if (isSidebar) 14.dp else 20.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().widthIn(max = 760.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(if (isSidebar) 48.dp else 60.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(IvidsColorTokens.RecessedTrough),
                        contentAlignment = Alignment.Center
                    ) {
                        IvidsArtworkImage(
                            artworkUrl = activeTrack?.coverUrl,
                            contentDescription = activeTrack?.title ?: strings["lyrics"],
                            loaderSize = 22.dp,
                            fallbackIcon = Icons.Rounded.MusicNote,
                            fallbackIconSize = 24.dp,
                            modifier = Modifier.fillMaxSize()
                        )
                    }

                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = strings["lyrics"].uppercase(),
                            style = MaterialTheme.typography.labelSmall,
                            color = IvidsColorTokens.PrimaryCyan
                        )
                        Text(
                            text = activeTrack?.title ?: strings["lyrics"],
                            style = if (isSidebar) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleLarge,
                            color = IvidsColorTokens.ChalkInk,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (!activeTrack?.artist.isNullOrBlank()) {
                            Text(
                                text = activeTrack?.artist.orEmpty(),
                                style = MaterialTheme.typography.bodySmall,
                                color = IvidsColorTokens.SlateMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    if (activeTrack != null) {
                        IvidsPlayCircleButton(
                            isPlaying = isPlayingNow,
                            isBuffering = isBufferingNow,
                            onClick = {
                                if (isActivelyPlaying) playerViewModel.togglePlayPause()
                                else playerViewModel.playTrack(activeTrack, listOf(activeTrack))
                            },
                            contentDescription = if (isPlayingNow) strings["pause"] else strings["play"],
                            size = if (isSidebar) 40.dp else 46.dp,
                            iconSize = if (isSidebar) 20.dp else 24.dp
                        )
                    }

                    if (!isSidebar && onCollapseExpanded != null) {
                        IvidsIconButton(onClick = onCollapseExpanded, size = 38.dp) {
                            IvidsExpandChevronsIcon(
                                expanded = true,
                                tint = IvidsColorTokens.ChalkInk,
                                contentDescription = strings["collapse"],
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }

                when (val state = lyricsState) {
                    AsyncFieldState.Loading -> Box(
                        modifier = Modifier.fillMaxWidth().weight(1f),
                        contentAlignment = Alignment.Center
                    ) {
                        IvidsLoadingIndicator(
                            style = IvidsLoaderStyle.Spinner(size = 28.dp),
                            layout = IvidsLoaderLayout.CENTERED_BLOCK,
                            label = strings["lyrics_loading"]
                        )
                    }

                    AsyncFieldState.Empty -> Box(
                        modifier = Modifier.fillMaxWidth().weight(1f),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = strings["lyrics_unavailable"],
                            style = MaterialTheme.typography.bodyLarge,
                            color = IvidsColorTokens.SlateMuted
                        )
                    }

                    is AsyncFieldState.Ready -> {
                        val lyrics = state.value
                        when {
                            lyrics.isInstrumental -> Box(
                                modifier = Modifier.fillMaxWidth().weight(1f),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = strings["lyrics_instrumental"],
                                    style = MaterialTheme.typography.titleMedium,
                                    color = IvidsColorTokens.SlateMuted
                                )
                            }

                            lyrics.syncedLines.isNotEmpty() -> {
                                val listState = rememberLazyListState()
                                val activeIndex = if (isActivelyPlaying) {
                                    lyrics.syncedLines.indexOfLast { it.timeMs <= playerState.positionMs }
                                } else {
                                    -1
                                }
                                LaunchedEffect(activeIndex) {
                                    if (activeIndex >= 0) {
                                        listState.animateScrollToItem((activeIndex - 2).coerceAtLeast(0))
                                    }
                                }
                                LazyColumn(
                                    state = listState,
                                    modifier = Modifier.fillMaxWidth().weight(1f),
                                    contentPadding = PaddingValues(vertical = 8.dp),
                                    verticalArrangement = Arrangement.spacedBy(if (isSidebar) 10.dp else 14.dp)
                                ) {
                                    itemsIndexed(lyrics.syncedLines, key = { idx, line -> "${idx}_${line.timeMs}" }) { idx, line ->
                                        val isCurrent = idx == activeIndex
                                        val textColor by animateColorAsState(
                                            targetValue = if (isCurrent) IvidsColorTokens.ChalkInk else IvidsColorTokens.SlateMuted,
                                            animationSpec = tween(180),
                                            label = "LyricsLineColor"
                                        )
                                        Text(
                                            text = line.text,
                                            style = if (isSidebar) {
                                                MaterialTheme.typography.bodyLarge.copy(
                                                    fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium
                                                )
                                            } else {
                                                MaterialTheme.typography.headlineSmall.copy(
                                                    fontSize = if (isCurrent) 24.sp else 20.sp,
                                                    lineHeight = 32.sp,
                                                    fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium
                                                )
                                            },
                                            color = textColor,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(8.dp))
                                                .then(
                                                    if (isActivelyPlaying) {
                                                        Modifier
                                                            .pointerHoverIcon(PointerIcon.Hand)
                                                            .clickable { playerViewModel.seekTo(line.timeMs) }
                                                    } else {
                                                        Modifier
                                                    }
                                                )
                                                .padding(vertical = 4.dp, horizontal = 4.dp)
                                        )
                                    }
                                }
                            }

                            else -> Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f)
                                    .verticalScroll(rememberScrollState())
                            ) {
                                Text(
                                    text = lyrics.plainText,
                                    style = if (isSidebar) {
                                        MaterialTheme.typography.bodyLarge.copy(lineHeight = 26.sp)
                                    } else {
                                        MaterialTheme.typography.titleLarge.copy(
                                            fontSize = 21.sp,
                                            lineHeight = 32.sp,
                                            fontWeight = FontWeight.Normal
                                        )
                                    },
                                    color = IvidsColorTokens.ChalkInk
                                )
                            }
                        }
                    }
                }
            }
        }

        if (isSidebar) {
            content(modifier.fillMaxSize())
        } else {
            Box(modifier = modifier.fillMaxSize().background(IvidsColorTokens.ObsidianStage)) {
                BlurredArtworkBackdrop(
                    artworkUrl = activeTrack?.coverUrl,
                    tintColor = null,
                    scrimAlpha = 0.72f,
                    fallbackColor = IvidsColorTokens.ObsidianStage,
                    modifier = Modifier.matchParentSize()
                )
                Box(
                    modifier = Modifier.fillMaxSize().padding(ividsScreenPadding(top = 8.dp)),
                    contentAlignment = Alignment.TopCenter
                ) {
                    content(Modifier.fillMaxWidth().widthIn(max = 760.dp))
                }
            }
        }
    }
}

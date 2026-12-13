package com.kenjigames.ividsmusic.ui.player

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kenjigames.ividsmusic.domain.model.Track
import com.kenjigames.ividsmusic.domain.model.TrackLyrics
import com.kenjigames.ividsmusic.domain.model.getOrNull
import com.kenjigames.ividsmusic.domain.port.RichMetadataRepository
import com.kenjigames.ividsmusic.domain.usecase.SleepTimerOption
import com.kenjigames.ividsmusic.ui.components.BlurredArtworkBackdrop
import com.kenjigames.ividsmusic.ui.components.IvidsArtworkImage
import com.kenjigames.ividsmusic.ui.components.IvidsHoverStyle
import com.kenjigames.ividsmusic.ui.components.IvidsIconButton
import com.kenjigames.ividsmusic.ui.components.IvidsLoaderLayout
import com.kenjigames.ividsmusic.ui.components.IvidsLoaderStyle
import com.kenjigames.ividsmusic.ui.components.IvidsLoadingIndicator
import com.kenjigames.ividsmusic.ui.components.IvidsMarqueeText
import com.kenjigames.ividsmusic.ui.components.IvidsTonalPill
import com.kenjigames.ividsmusic.ui.components.TrackDisplayStyle
import com.kenjigames.ividsmusic.ui.components.TrackItem
import com.kenjigames.ividsmusic.ui.components.TrackItemActions
import com.kenjigames.ividsmusic.ui.components.TrackItemState
import com.kenjigames.ividsmusic.ui.i18n.AppStrings
import com.kenjigames.ividsmusic.ui.i18n.LocalStrings
import com.kenjigames.ividsmusic.ui.state.AsyncFieldLoader
import com.kenjigames.ividsmusic.ui.state.AsyncFieldState
import com.kenjigames.ividsmusic.ui.theme.IvidsColorTokens
import com.kenjigames.ividsmusic.ui.theme.LocalLayoutMetrics
import com.kenjigames.ividsmusic.ui.theme.tvFocusGroup
import com.kenjigames.ividsmusic.ui.theme.tvFocusable

/** Active right-hand panel displayed on [TvNowPlayingStage]. */
private enum class TvStageTab { LYRICS, QUEUE }

/**
 * Full-screen 10-foot living-room Now Playing stage rendered for `ShellMode.TV`, pairing large
 * album artwork and D-Pad transport controls on the left with synced lyrics or a live queue on the right.
 */
class TvNowPlayingStage(
    private val richMetadataRepository: RichMetadataRepository? = null
) {

    /**
     * Renders the widescreen 16:9 living-room playback stage inside TV overscan margins, managing
     * async lyrics resolution, sleep timer controls, and D-Pad focus restoration on dismiss.
     */
    @Composable
    fun Render(
        playerState: PlayerUiState,
        playerViewModel: PlayerViewModel,
        onOpenArtist: (artistId: String, artistName: String) -> Unit,
        onOpenSongDetail: (trackId: String) -> Unit,
        onOpenPlaylistPicker: () -> Unit,
        onDismiss: () -> Unit,
        modifier: Modifier = Modifier
    ) {
        val strings = LocalStrings.current
        val metrics = LocalLayoutMetrics.current
        val track = playerState.currentTrack
        var activeTab by remember { mutableStateOf(TvStageTab.LYRICS) }
        var lyricsState by remember(track?.id) {
            mutableStateOf<AsyncFieldState<TrackLyrics?>>(AsyncFieldState.Loading)
        }
        val stageFocusRequester = remember { FocusRequester() }

        LaunchedEffect(Unit) {
            runCatching { stageFocusRequester.requestFocus() }
        }

        LaunchedEffect(track?.id, richMetadataRepository) {
            if (track == null || richMetadataRepository == null) {
                lyricsState = AsyncFieldState.Ready(null)
            } else {
                lyricsState = AsyncFieldState.Loading
                lyricsState = AsyncFieldLoader.loadValue {
                    richMetadataRepository.getLyrics(track).getOrNull()
                }
            }
        }

        Surface(
            modifier = modifier
                .fillMaxSize()
                .focusRequester(stageFocusRequester)
                .tvFocusGroup(isTvMode = true),
            color = IvidsColorTokens.ObsidianStage
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                BlurredArtworkBackdrop(
                    artworkUrl = track?.coverUrl,
                    tintColor = null,
                    scrimAlpha = 0.68f,
                    fallbackColor = IvidsColorTokens.ObsidianStage,
                    modifier = Modifier.matchParentSize()
                )

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(
                            horizontal = (metrics.tvOverscanHorizontal + 20.dp).coerceAtLeast(32.dp),
                            vertical = (metrics.tvOverscanVertical + 12.dp).coerceAtLeast(20.dp)
                        ),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    StageHeaderRow(
                        track = track,
                        activeTab = activeTab,
                        onSelectTab = { activeTab = it },
                        onOpenSongDetail = {
                            if (track != null) {
                                onDismiss()
                                onOpenSongDetail(track.id)
                            }
                        },
                        onDismiss = onDismiss
                    )

                    Row(
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(36.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        LeftStageControls(
                            track = track,
                            playerState = playerState,
                            playerViewModel = playerViewModel,
                            onOpenArtist = {
                                if (track != null) {
                                    onDismiss()
                                    onOpenArtist(track.artistId, track.artist)
                                }
                            },
                            onOpenPlaylistPicker = onOpenPlaylistPicker,
                            modifier = Modifier.weight(0.44f).fillMaxHeight()
                        )

                        RightStagePanel(
                            activeTab = activeTab,
                            lyricsState = lyricsState,
                            playerState = playerState,
                            playerViewModel = playerViewModel,
                            strings = strings,
                            modifier = Modifier.weight(0.56f).fillMaxHeight()
                        )
                    }
                }
            }
        }
    }

    /** Renders top Back navigation, Lyrics/Queue switcher pills, and track details trigger. */
    @Composable
    private fun StageHeaderRow(
        track: Track?,
        activeTab: TvStageTab,
        onSelectTab: (TvStageTab) -> Unit,
        onOpenSongDetail: () -> Unit,
        onDismiss: () -> Unit
    ) {
        val strings = LocalStrings.current
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                IvidsTonalPill(
                    onClick = onDismiss,
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 9.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = strings["back"],
                        tint = IvidsColorTokens.ChalkInk,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = strings["back"],
                        style = MaterialTheme.typography.labelLarge,
                        color = IvidsColorTokens.ChalkInk
                    )
                }
                Text(
                    text = strings["now_playing"],
                    style = MaterialTheme.typography.titleLarge,
                    color = IvidsColorTokens.ChalkInk
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                StageTabPill(
                    label = strings["lyrics"],
                    icon = Icons.Rounded.Lyrics,
                    selected = activeTab == TvStageTab.LYRICS,
                    onClick = { onSelectTab(TvStageTab.LYRICS) }
                )
                StageTabPill(
                    label = strings["queue"],
                    icon = Icons.AutoMirrored.Rounded.QueueMusic,
                    selected = activeTab == TvStageTab.QUEUE,
                    onClick = { onSelectTab(TvStageTab.QUEUE) }
                )
                IvidsIconButton(
                    onClick = onOpenSongDetail,
                    enabled = track != null,
                    size = 42.dp,
                    tooltip = strings["more_info"]
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Info,
                        contentDescription = strings["more_info"],
                        tint = IvidsColorTokens.ChalkInk
                    )
                }
            }
        }
    }

    /** Renders a selectable Cyan-highlighted tab pill used in [StageHeaderRow]. */
    @Composable
    private fun StageTabPill(
        label: String,
        icon: androidx.compose.ui.graphics.vector.ImageVector,
        selected: Boolean,
        onClick: () -> Unit
    ) {
        IvidsTonalPill(
            onClick = onClick,
            baseColor = if (selected) IvidsColorTokens.PrimaryCyan.copy(alpha = 0.2f) else IvidsColorTokens.GlassSurface,
            hoverStyle = if (selected) IvidsHoverStyle.PRIMARY_ACCENT else IvidsHoverStyle.NEUTRAL,
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 9.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) IvidsColorTokens.PrimaryCyan else IvidsColorTokens.SlateMuted,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = if (selected) IvidsColorTokens.PrimaryCyan else IvidsColorTokens.ChalkInk
            )
        }
    }

    /** Renders left-hand album artwork, title/artist, D-Pad transport deck, and quick action pills. */
    @Composable
    private fun LeftStageControls(
        track: Track?,
        playerState: PlayerUiState,
        playerViewModel: PlayerViewModel,
        onOpenArtist: () -> Unit,
        onOpenPlaylistPicker: () -> Unit,
        modifier: Modifier = Modifier
    ) {
        val strings = LocalStrings.current
        var showSleepMenu by remember { mutableStateOf(false) }

        Column(
            modifier = modifier.verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Box(
                modifier = Modifier
                    .widthIn(max = 178.dp)
                    .fillMaxWidth(0.56f)
                    .aspectRatio(1f)
                    .clip(RoundedCornerShape(20.dp))
                    .background(IvidsColorTokens.GlassSurface),
                contentAlignment = Alignment.Center
            ) {
                if (track != null && track.coverUrl.isNotBlank()) {
                    IvidsArtworkImage(
                        artworkUrl = track.coverUrl,
                        contentDescription = track.title,
                        loaderSize = 42.dp,
                        fallbackIcon = Icons.Rounded.MusicNote,
                        fallbackIconSize = 56.dp,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.MusicNote,
                        contentDescription = null,
                        tint = IvidsColorTokens.SlateMuted,
                        modifier = Modifier.size(56.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            IvidsMarqueeText(
                text = track?.title ?: strings["song_no_track"],
                style = MaterialTheme.typography.headlineSmall,
                color = IvidsColorTokens.ChalkInk,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = track?.artist ?: "",
                style = MaterialTheme.typography.titleMedium,
                color = IvidsColorTokens.SlateMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .tvFocusable(enabled = track != null, shape = RoundedCornerShape(8.dp))
                    .clickable(enabled = track != null, onClick = onOpenArtist)
                    .padding(horizontal = 10.dp, vertical = 4.dp)
            )

            Spacer(modifier = Modifier.height(10.dp))

            PlaybackTransportControls(
                state = PlaybackTransportState(
                    isPlaying = playerState.isPlaying,
                    isShuffle = playerState.isShuffleEnabled,
                    repeatMode = playerState.repeatMode,
                    positionMs = playerState.positionMs,
                    durationMs = playerState.durationMs,
                    isBuffering = playerState.isBuffering,
                    hasPlayable = track != null || playerState.queue.isNotEmpty(),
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
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (track != null) {
                    IvidsIconButton(
                        onClick = playerViewModel::toggleLikeCurrent,
                        size = 44.dp,
                        hoverStyle = if (playerState.isCurrentLiked) IvidsHoverStyle.DESTRUCTIVE else IvidsHoverStyle.NEUTRAL,
                        tooltip = strings["like"]
                    ) {
                        Icon(
                            imageVector = if (playerState.isCurrentLiked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                            contentDescription = strings["like"],
                            tint = if (playerState.isCurrentLiked) IvidsColorTokens.DangerCoral else IvidsColorTokens.ChalkInk
                        )
                    }
                    IvidsIconButton(
                        onClick = onOpenPlaylistPicker,
                        size = 44.dp,
                        tooltip = strings["add_to_playlist"]
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.PlaylistAdd,
                            contentDescription = strings["add_to_playlist"],
                            tint = IvidsColorTokens.ChalkInk
                        )
                    }
                }
                IvidsIconButton(
                    onClick = playerViewModel::toggleMute,
                    size = 44.dp,
                    hoverStyle = if (!playerState.isMuted) IvidsHoverStyle.PRIMARY_ACCENT else IvidsHoverStyle.NEUTRAL,
                    tooltip = strings["volume"]
                ) {
                    Icon(
                        imageVector = if (playerState.isMuted) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp,
                        contentDescription = strings["volume"],
                        tint = if (playerState.isMuted) IvidsColorTokens.SlateMuted else IvidsColorTokens.PrimaryCyan
                    )
                }
                Box {
                    val timerActive = playerState.sleepTimerState.isActive
                    IvidsTonalPill(
                        onClick = { showSleepMenu = true },
                        baseColor = if (timerActive) IvidsColorTokens.PrimaryCyan.copy(alpha = 0.2f) else IvidsColorTokens.GlassSurface,
                        hoverStyle = if (timerActive) IvidsHoverStyle.PRIMARY_ACCENT else IvidsHoverStyle.NEUTRAL,
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 9.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Bedtime,
                            contentDescription = strings["sleep_timer"],
                            tint = if (timerActive) IvidsColorTokens.PrimaryCyan else IvidsColorTokens.ChalkInk,
                            modifier = Modifier.size(18.dp)
                        )
                        val timerLabel = when {
                            playerState.sleepTimerState.option == SleepTimerOption.END_OF_TRACK -> strings["sleep_timer_track_end"]
                            playerState.sleepTimerState.remainingSeconds > 0L -> {
                                val mins = ((playerState.sleepTimerState.remainingSeconds + 59L) / 60L)
                                "${mins}m"
                            }
                            else -> strings["sleep_timer"]
                        }
                        Text(
                            text = timerLabel,
                            style = MaterialTheme.typography.labelLarge,
                            color = if (timerActive) IvidsColorTokens.PrimaryCyan else IvidsColorTokens.ChalkInk
                        )
                    }
                    DropdownMenu(
                        expanded = showSleepMenu,
                        onDismissRequest = { showSleepMenu = false },
                        containerColor = IvidsColorTokens.VinylSurface
                    ) {
                        listOf(
                            SleepTimerOption.OFF to strings["sleep_timer_off"],
                            SleepTimerOption.MIN_15 to "15 min",
                            SleepTimerOption.MIN_30 to "30 min",
                            SleepTimerOption.MIN_60 to "60 min",
                            SleepTimerOption.END_OF_TRACK to strings["sleep_timer_track_end"]
                        ).forEach { (option, label) ->
                            DropdownMenuItem(
                                text = { Text(label, color = IvidsColorTokens.ChalkInk) },
                                onClick = {
                                    showSleepMenu = false
                                    playerViewModel.setSleepTimer(option)
                                }
                            )
                        }
                    }
                }
            }
        }
    }

    /** Renders the right-hand 10-foot Lyrics reader or live focusable Queue list. */
    @Composable
    private fun RightStagePanel(
        activeTab: TvStageTab,
        lyricsState: AsyncFieldState<TrackLyrics?>,
        playerState: PlayerUiState,
        playerViewModel: PlayerViewModel,
        strings: AppStrings,
        modifier: Modifier = Modifier
    ) {
        Surface(
            modifier = modifier,
            shape = RoundedCornerShape(22.dp),
            color = Color(0x28090909)
        ) {
            when (activeTab) {
                TvStageTab.LYRICS -> TvLyricsReader(
                    lyricsState = lyricsState,
                    positionMs = playerState.positionMs,
                    onSeekTo = playerViewModel::seekTo,
                    emptyLabel = strings["no_lyrics"]
                )
                TvStageTab.QUEUE -> TvQueueList(
                    playerState = playerState,
                    playerViewModel = playerViewModel
                )
            }
        }
    }

    /** Auto-scrolling 10-foot synchronized or plain lyrics reader sized for 3-meter viewing. */
    @Composable
    private fun TvLyricsReader(
        lyricsState: AsyncFieldState<TrackLyrics?>,
        positionMs: Long,
        onSeekTo: (Long) -> Unit,
        emptyLabel: String
    ) {
        when (lyricsState) {
            is AsyncFieldState.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                IvidsLoadingIndicator(
                    style = IvidsLoaderStyle.Spinner(size = 32.dp),
                    layout = IvidsLoaderLayout.CENTERED_BLOCK
                )
            }
            AsyncFieldState.Empty, is AsyncFieldState.Ready -> {
                val lyrics = (lyricsState as? AsyncFieldState.Ready)?.value
                when {
                    lyrics == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(emptyLabel, style = MaterialTheme.typography.titleLarge, color = IvidsColorTokens.SlateSubtle)
                    }
                    lyrics.syncedLines.isNotEmpty() -> {
                        val listState = rememberLazyListState()
                        val activeIdx = remember(lyrics.syncedLines, positionMs) {
                            lyrics.syncedLines.indexOfLast { it.timeMs <= positionMs }
                        }
                        LaunchedEffect(activeIdx) {
                            if (activeIdx >= 0) {
                                listState.animateScrollToItem((activeIdx - 2).coerceAtLeast(0))
                            }
                        }
                        LazyColumn(
                            state = listState,
                            modifier = Modifier.fillMaxSize().tvFocusGroup(isTvMode = true),
                            contentPadding = PaddingValues(horizontal = 28.dp, vertical = 32.dp),
                            verticalArrangement = Arrangement.spacedBy(18.dp)
                        ) {
                            itemsIndexed(lyrics.syncedLines, key = { idx, line -> "${idx}_${line.timeMs}" }) { idx, line ->
                                val isActive = idx == activeIdx
                                val lineColor by animateColorAsState(
                                    targetValue = if (isActive) IvidsColorTokens.ChalkInk else IvidsColorTokens.SlateSubtle,
                                    animationSpec = tween(220),
                                    label = "TvLyricLineColor"
                                )
                                Text(
                                    text = line.text,
                                    style = MaterialTheme.typography.headlineSmall.copy(
                                        fontSize = if (isActive) 25.sp else 21.sp,
                                        lineHeight = if (isActive) 33.sp else 28.sp,
                                        fontWeight = if (isActive) FontWeight.Bold else FontWeight.Medium
                                    ),
                                    color = lineColor,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .tvFocusable(shape = RoundedCornerShape(10.dp))
                                        .clickable { onSeekTo(line.timeMs) }
                                        .padding(horizontal = 10.dp, vertical = 6.dp)
                                )
                            }
                        }
                    }
                    else -> Text(
                        text = lyrics.plainText.ifBlank { emptyLabel },
                        style = MaterialTheme.typography.titleLarge.copy(lineHeight = 32.sp),
                        color = IvidsColorTokens.ChalkInk,
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(28.dp)
                    )
                }
            }
        }
    }

    /** Renders focusable live queue tracks on the right pane for instant remote track switching. */
    @Composable
    private fun TvQueueList(
        playerState: PlayerUiState,
        playerViewModel: PlayerViewModel
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize().tvFocusGroup(isTvMode = true),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 20.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            itemsIndexed(playerState.queue, key = { idx, t -> "${idx}_${t.id}" }) { idx, item ->
                TrackItem(
                    state = TrackItemState(
                        track = item,
                        index = idx + 1,
                        isCurrentlyPlaying = idx == playerState.currentIndex,
                        canMoveUp = idx > 0,
                        canMoveDown = idx < playerState.queue.lastIndex
                    ),
                    style = TrackDisplayStyle.QUEUE,
                    actions = TrackItemActions(
                        onPlay = { playerViewModel.jumpToQueueIndex(idx) },
                        onMoveUp = { playerViewModel.moveQueueTrack(idx, idx - 1) },
                        onMoveDown = { playerViewModel.moveQueueTrack(idx, idx + 1) },
                        onRemove = { playerViewModel.removeFromQueue(idx) }
                    )
                )
            }
        }
    }
}

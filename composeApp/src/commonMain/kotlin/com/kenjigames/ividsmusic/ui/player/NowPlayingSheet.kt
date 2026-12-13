package com.kenjigames.ividsmusic.ui.player

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.ThumbDownOffAlt
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.Alignment
import com.kenjigames.ividsmusic.ui.theme.tvFocusGroup
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.kenjigames.ividsmusic.domain.model.Playlist
import com.kenjigames.ividsmusic.domain.model.RepeatMode
import com.kenjigames.ividsmusic.domain.model.Track
import com.kenjigames.ividsmusic.domain.port.RichMetadataRepository
import com.kenjigames.ividsmusic.domain.usecase.SleepTimerOption
import com.kenjigames.ividsmusic.domain.usecase.SleepTimerState
import com.kenjigames.ividsmusic.ui.components.BlurredArtworkBackdrop
import com.kenjigames.ividsmusic.ui.components.IvidsHoverStyle
import com.kenjigames.ividsmusic.ui.components.IvidsIconButton
import com.kenjigames.ividsmusic.ui.components.IvidsMarqueeText
import com.kenjigames.ividsmusic.ui.components.IvidsScrubber
import com.kenjigames.ividsmusic.ui.components.IvidsTonalPill
import com.kenjigames.ividsmusic.ui.components.PlaylistPickerDialog
import com.kenjigames.ividsmusic.ui.components.TrackDisplayStyle
import com.kenjigames.ividsmusic.ui.components.TrackItem
import com.kenjigames.ividsmusic.ui.components.TrackItemActions
import com.kenjigames.ividsmusic.ui.components.TrackItemState
import com.kenjigames.ividsmusic.ui.components.ividsHoverZoom
import com.kenjigames.ividsmusic.ui.components.rememberArtworkHoverColor
import com.kenjigames.ividsmusic.ui.i18n.LocalStrings
import com.kenjigames.ividsmusic.ui.shell.HorizontalSwipeAction
import com.kenjigames.ividsmusic.ui.shell.resolveHorizontalSwipeAction
import com.kenjigames.ividsmusic.ui.shell.shouldDismissVerticalSwipe
import com.kenjigames.ividsmusic.ui.theme.IvidsColorTokens
import com.kenjigames.ividsmusic.ui.theme.IvidsTextStyles
import com.kenjigames.ividsmusic.ui.theme.LocalIsTvMode
import com.kenjigames.ividsmusic.ui.theme.LocalLayoutMetrics
import com.kenjigames.ividsmusic.ui.theme.tvFocusable
import kotlin.math.roundToInt

/** Portrait sub-tabs shown inside [NowPlayingSheet] on compact screens to separate player and queue. */
private enum class MobileSheetTab { PLAYER, QUEUE }

/**
 * Resolves the next upcoming [Track] to display in the mobile player's bottom queue trigger,
 * wrapping to the first track when [repeatMode] is [RepeatMode.ALL] and multiple items exist.
 */
internal fun resolveUpcomingPreviewTrack(
    queue: List<Track>,
    currentIndex: Int,
    repeatMode: RepeatMode
): Track? {
    if (queue.isEmpty() || currentIndex !in queue.indices) return null
    val nextIdx = currentIndex + 1
    if (nextIdx in queue.indices) return queue[nextIdx]
    return if (repeatMode == RepeatMode.ALL && queue.size > 1) queue.first() else null
}

/**
 * Full-screen expandable Now Playing sheet featuring [BlurredArtworkBackdrop], split-pane Desktop
 * layout, portrait Player/Queue tabs with vertical swipe-to-dismiss, cover swipe track skip, and
 * adaptive system navigation bar insets.
 */
@Composable
fun NowPlayingSheet(
    playerState: PlayerUiState,
    playlists: List<Playlist>,
    playerViewModel: PlayerViewModel,
    onCreatePlaylist: () -> Unit,
    onOpenArtist: (artistId: String, artistName: String) -> Unit,
    onOpenSongDetail: (trackId: String) -> Unit,
    onDismiss: () -> Unit,
    richMetadataRepository: RichMetadataRepository? = null,
    modifier: Modifier = Modifier
) {
    val strings = LocalStrings.current
    val metrics = LocalLayoutMetrics.current
    val density = LocalDensity.current
    val track = playerState.currentTrack
    var showPlaylistPicker by remember { mutableStateOf(false) }
    var activeMobileTab by remember { mutableStateOf(MobileSheetTab.PLAYER) }
    var dismissOffsetPx by remember { mutableStateOf(0f) }
    val animatedDismissOffsetPx by animateFloatAsState(
        targetValue = dismissOffsetPx,
        animationSpec = spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow),
        label = "SheetDismissOffset"
    )
    val maxDismissOffsetPx = with(density) { 260.dp.toPx() }
    val swipeDismissModifier = Modifier.pointerInput(onDismiss) {
        detectVerticalDragGestures(
            onVerticalDrag = { _, dragAmount ->
                dismissOffsetPx = (dismissOffsetPx + dragAmount).coerceIn(0f, maxDismissOffsetPx)
            },
            onDragEnd = {
                val draggedDp = with(density) { dismissOffsetPx.toDp().value }
                dismissOffsetPx = 0f
                if (shouldDismissVerticalSwipe(draggedDp)) {
                    onDismiss()
                }
            },
            onDragCancel = { dismissOffsetPx = 0f }
        )
    }

    if (showPlaylistPicker && track != null) {
        PlaylistPickerDialog(
            playlists = playlists,
            onSelectPlaylist = { playlist ->
                playerViewModel.addCurrentToPlaylist(playlist.id)
                showPlaylistPicker = false
            },
            onCreateNew = {
                showPlaylistPicker = false
                onCreatePlaylist()
            },
            onDismiss = { showPlaylistPicker = false }
        )
    }

    if (metrics.isTvMode || LocalIsTvMode.current) {
        val tvStage = remember(richMetadataRepository) { TvNowPlayingStage(richMetadataRepository) }
        tvStage.Render(
            playerState = playerState,
            playerViewModel = playerViewModel,
            onOpenArtist = onOpenArtist,
            onOpenSongDetail = onOpenSongDetail,
            onOpenPlaylistPicker = { showPlaylistPicker = true },
            onDismiss = onDismiss,
            modifier = modifier
        )
        return
    }

    val sheetFocusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        runCatching { sheetFocusRequester.requestFocus() }
    }

    Surface(
        modifier = modifier
            .fillMaxSize()
            .offset { IntOffset(0, animatedDismissOffsetPx.roundToInt()) }
            .focusRequester(sheetFocusRequester)
            .tvFocusGroup(),
        color = IvidsColorTokens.ObsidianStage.copy(
            alpha = (1f - (animatedDismissOffsetPx / maxDismissOffsetPx) * 0.35f).coerceIn(0.65f, 1f)
        )
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            BlurredArtworkBackdrop(
                artworkUrl = track?.coverUrl,
                tintColor = null,
                scrimAlpha = 0.62f,
                fallbackColor = IvidsColorTokens.ObsidianStage,
                modifier = Modifier.matchParentSize()
            )

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(horizontal = if (metrics.isCompactMobile) 16.dp else 24.dp, vertical = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // Visual drag pill + top bar gesture handle
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 1140.dp)
                        .then(swipeDismissModifier),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    if (metrics.isCompactMobile) {
                        Box(
                            modifier = Modifier
                                .padding(bottom = 8.dp)
                                .size(width = 40.dp, height = 4.dp)
                                .clip(CircleShape)
                                .background(IvidsColorTokens.ChalkInk.copy(alpha = 0.28f))
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        IvidsIconButton(onClick = onDismiss, size = 44.dp) {
                            Icon(
                                imageVector = Icons.Rounded.KeyboardArrowDown,
                                contentDescription = strings["close"],
                                tint = IvidsColorTokens.ChalkInk
                            )
                        }
                        Text(
                            text = strings["now_playing"],
                            style = MaterialTheme.typography.titleMedium,
                            color = IvidsColorTokens.ChalkInk
                        )
                        IvidsIconButton(
                            onClick = {
                                if (track != null) {
                                    onDismiss()
                                    onOpenSongDetail(track.id)
                                }
                            },
                            enabled = track != null,
                            size = 44.dp
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Info,
                                contentDescription = strings["more_info"],
                                tint = IvidsColorTokens.ChalkInk
                            )
                        }
                    }
                }

                BoxWithConstraints(
                    modifier = Modifier.weight(1f).widthIn(max = 1140.dp).fillMaxWidth()
                ) {
                    val isWideSplit = maxWidth >= 860.dp
                    val splitCoverLimit = if (maxHeight < 500.dp) 156.dp else 310.dp
                    val portraitCoverLimit = when {
                        maxHeight < 460.dp -> 136.dp
                        maxHeight < 680.dp -> 188.dp
                        else -> 276.dp
                    }

                    if (isWideSplit) {
                        Row(
                            modifier = Modifier.fillMaxSize().padding(top = 12.dp),
                            horizontalArrangement = Arrangement.spacedBy(32.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .weight(0.54f)
                                    .fillMaxHeight()
                                    .verticalScroll(rememberScrollState()),
                                contentAlignment = Alignment.Center
                            ) {
                                NowPlayingHeroCard(
                                    track = track,
                                    playerState = playerState,
                                    onOpenArtist = {
                                        if (track != null) {
                                            onDismiss()
                                            onOpenArtist(track.artistId, track.artist)
                                        }
                                    },
                                    onOpenPlaylistPicker = { showPlaylistPicker = true },
                                    playerViewModel = playerViewModel,
                                    maxArtworkSize = splitCoverLimit
                                )
                            }

                            Surface(
                                modifier = Modifier.weight(0.46f).fillMaxHeight(0.88f),
                                shape = RoundedCornerShape(22.dp),
                                color = IvidsColorTokens.GlassSurface.copy(alpha = 0.78f)
                            ) {
                                Column(modifier = Modifier.fillMaxSize().padding(20.dp)) {
                                    NowPlayingQueueHeader(
                                        hasItems = playerState.queue.isNotEmpty(),
                                        autoplayEnabled = playerState.autoplayEnabled,
                                        sleepTimerState = playerState.sleepTimerState,
                                        onToggleAutoplay = playerViewModel::toggleAutoplay,
                                        onSelectSleepTimer = playerViewModel::setSleepTimer,
                                        onClear = playerViewModel::clearQueue
                                    )
                                    HorizontalDivider(
                                        color = IvidsColorTokens.HairlineSubtle,
                                        modifier = Modifier.padding(vertical = 10.dp)
                                    )
                                    if (playerState.queue.isEmpty()) {
                                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                            Text(
                                                text = strings["queue_empty"],
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = IvidsColorTokens.SlateMuted
                                            )
                                        }
                                    } else {
                                        NowPlayingQueueList(
                                            queue = playerState.queue,
                                            currentIndex = playerState.currentIndex,
                                            playerViewModel = playerViewModel
                                        )
                                    }
                                }
                            }
                        }
                    } else {
                        AnimatedContent(
                            targetState = activeMobileTab,
                            transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(140)) },
                            label = "MobileNowPlayingView",
                            modifier = Modifier.fillMaxSize().widthIn(max = 760.dp)
                        ) { tab ->
                            when (tab) {
                                MobileSheetTab.PLAYER -> {
                                    val playerScrollState = rememberScrollState()
                                    val nextTrack = resolveUpcomingPreviewTrack(
                                        queue = playerState.queue,
                                        currentIndex = playerState.currentIndex,
                                        repeatMode = playerState.repeatMode
                                    )
                                    Column(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .then(if (playerScrollState.value == 0) swipeDismissModifier else Modifier)
                                            .verticalScroll(playerScrollState)
                                            .padding(vertical = 8.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Spacer(modifier = Modifier.height(4.dp))
                                        NowPlayingHeroCard(
                                            track = track,
                                            playerState = playerState,
                                            onOpenArtist = {
                                                if (track != null) {
                                                    onDismiss()
                                                    onOpenArtist(track.artistId, track.artist)
                                                }
                                            },
                                            onOpenPlaylistPicker = { showPlaylistPicker = true },
                                            playerViewModel = playerViewModel,
                                            showVolumeControls = !metrics.isCompactMobile,
                                            maxArtworkSize = portraitCoverLimit,
                                            onSwipePrevious = playerViewModel::previous,
                                            onSwipeNext = playerViewModel::next
                                        )
                                        MobileNextUpQueueTrigger(
                                            nextTrack = nextTrack,
                                            queueSize = playerState.queue.size,
                                            onOpenQueue = { activeMobileTab = MobileSheetTab.QUEUE },
                                            modifier = Modifier.padding(top = 12.dp, bottom = 4.dp)
                                        )
                                    }
                                }

                                MobileSheetTab.QUEUE -> {
                                    Surface(
                                        modifier = Modifier.fillMaxSize(),
                                        shape = RoundedCornerShape(20.dp),
                                        color = IvidsColorTokens.GlassSurface.copy(alpha = 0.78f)
                                    ) {
                                        Column(modifier = Modifier.fillMaxSize().padding(14.dp)) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                IvidsIconButton(
                                                    onClick = { activeMobileTab = MobileSheetTab.PLAYER },
                                                    size = 38.dp
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                                        contentDescription = strings["back"],
                                                        tint = IvidsColorTokens.ChalkInk
                                                    )
                                                }
                                                Box(modifier = Modifier.weight(1f)) {
                                                    NowPlayingQueueHeader(
                                                        hasItems = playerState.queue.isNotEmpty(),
                                                        autoplayEnabled = playerState.autoplayEnabled,
                                                        sleepTimerState = playerState.sleepTimerState,
                                                        onToggleAutoplay = playerViewModel::toggleAutoplay,
                                                        onSelectSleepTimer = playerViewModel::setSleepTimer,
                                                        onClear = playerViewModel::clearQueue
                                                    )
                                                }
                                            }
                                            HorizontalDivider(
                                                color = IvidsColorTokens.HairlineSubtle,
                                                modifier = Modifier.padding(vertical = 8.dp)
                                            )
                                            if (playerState.queue.isEmpty()) {
                                                Box(
                                                    modifier = Modifier.fillMaxSize(),
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    Text(
                                                        text = strings["queue_empty"],
                                                        style = MaterialTheme.typography.bodyMedium,
                                                        color = IvidsColorTokens.SlateMuted
                                                    )
                                                }
                                            } else {
                                                NowPlayingQueueList(
                                                    queue = playerState.queue,
                                                    currentIndex = playerState.currentIndex,
                                                    playerViewModel = playerViewModel,
                                                    contentPadding = PaddingValues(bottom = 12.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Renders the shared reorderable queue [LazyColumn] inside [NowPlayingSheet] for both desktop
 * split-pane and mobile Queue tab layouts.
 */
@Composable
private fun NowPlayingQueueList(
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
private fun NowPlayingQueueHeader(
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
 * Renders the central artwork (supporting horizontal swipe skip), [IvidsScrubber] seek bar,
 * transport controls, quick actions, and optional software volume controls inside [NowPlayingSheet].
 */
@Composable
private fun NowPlayingHeroCard(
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

/**
 * Renders the bottom Next Song preview button with a `"View queue"` caption underneath so mobile
 * users can jump directly from the player view into the queue without top tab chrome.
 */
@Composable
private fun MobileNextUpQueueTrigger(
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

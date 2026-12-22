package com.kenjigames.ividsmusic.ui.player

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.kenjigames.ividsmusic.domain.model.Playlist
import com.kenjigames.ividsmusic.domain.model.RepeatMode
import com.kenjigames.ividsmusic.domain.model.Track
import com.kenjigames.ividsmusic.domain.port.RichMetadataRepository
import com.kenjigames.ividsmusic.ui.components.BlurredArtworkBackdrop
import com.kenjigames.ividsmusic.ui.components.IvidsIconButton
import com.kenjigames.ividsmusic.ui.components.PlaylistPickerDialog
import com.kenjigames.ividsmusic.ui.i18n.LocalStrings
import com.kenjigames.ividsmusic.ui.shell.shouldDismissVerticalSwipe
import com.kenjigames.ividsmusic.ui.theme.IvidsColorTokens
import com.kenjigames.ividsmusic.ui.theme.LocalIsTvMode
import com.kenjigames.ividsmusic.ui.theme.LocalLayoutMetrics
import com.kenjigames.ividsmusic.ui.theme.tvFocusGroup
import kotlin.math.roundToInt

/** Portrait sub-tabs shown inside [NowPlayingSheet] on compact screens to separate player and queue. */
internal enum class MobileSheetTab { PLAYER, QUEUE }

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

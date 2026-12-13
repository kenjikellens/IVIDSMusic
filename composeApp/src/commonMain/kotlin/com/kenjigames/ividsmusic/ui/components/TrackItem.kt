package com.kenjigames.ividsmusic.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.automirrored.rounded.ViewList
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.ViewCarousel
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kenjigames.ividsmusic.domain.model.Track
import com.kenjigames.ividsmusic.ui.i18n.AppStrings
import com.kenjigames.ividsmusic.ui.i18n.LocalStrings
import com.kenjigames.ividsmusic.ui.theme.IvidsColorTokens
import com.kenjigames.ividsmusic.ui.theme.IvidsTextStyles
import com.kenjigames.ividsmusic.ui.theme.LocalIsTvMode
import com.kenjigames.ividsmusic.ui.theme.LocalLayoutMetrics
import com.kenjigames.ividsmusic.ui.theme.tvFocusable

/**
 * Presentation variants for [TrackItem] encapsulating per-variant UI capabilities such as Like
 * button visibility, 3-dots menu availability, queue reorder controls, duration display, and Home selector options.
 */
enum class TrackDisplayStyle {
    CARD,
    LIST,
    GRID,
    QUEUE;

    /** Returns `true` when this style renders a Like heart toggle button (`LIST` and `GRID`). */
    fun showsLikeButton(): Boolean = this == LIST || this == GRID

    /** Returns `true` when this style exposes a 3-dots overflow / context action menu. */
    fun showsOverflowMenu(): Boolean = this == CARD || this == LIST || this == GRID

    /** Returns `true` when this style renders queue move-up, move-down, and remove controls. */
    fun showsQueueControls(): Boolean = this == QUEUE

    /** Returns `true` when this style renders the track's formatted duration column. */
    fun showsDuration(): Boolean = this == LIST

    /** Returns `true` when this style downloads and navigates to artists directly from its overflow menu. */
    fun showsExtendedOverflowActions(): Boolean = this == LIST || this == GRID

    /** Returns the localization key representing this display style in view-mode switchers. */
    fun labelKey(): String = when (this) {
        CARD -> "view_card"
        GRID -> "view_grid"
        LIST -> "view_list"
        QUEUE -> "tab_queue"
    }

    /** Returns the Material Rounded [ImageVector] icon representing this display style. */
    fun icon(): ImageVector = when (this) {
        CARD -> Icons.Rounded.ViewCarousel
        GRID -> Icons.Rounded.GridView
        LIST -> Icons.AutoMirrored.Rounded.ViewList
        QUEUE -> Icons.AutoMirrored.Rounded.QueueMusic
    }

    companion object {
        /** Ordered presentation modes selectable on Home. */
        fun homeStyles(): List<TrackDisplayStyle> = listOf(CARD, GRID, LIST)
    }
}

/**
 * Immutable presentation state for a single [TrackItem] across card, list, and queue contexts.
 */
@Immutable
data class TrackItemState(
    val track: Track,
    val index: Int? = null,
    val isCurrentlyPlaying: Boolean = false,
    val isLiked: Boolean = track.isLiked,
    val isDownloaded: Boolean = track.isDownloaded,
    val canMoveUp: Boolean = false,
    val canMoveDown: Boolean = false
)

/**
 * Immutable callback bundle wired into [TrackItem] for playback, queue, library, and navigation.
 */
@Immutable
data class TrackItemActions(
    val onPlay: () -> Unit,
    val onOpenDetails: () -> Unit = {},
    val onPlayNext: () -> Unit = {},
    val onAddToQueue: () -> Unit = {},
    val onAddToPlaylist: (() -> Unit)? = null,
    val onDownload: (() -> Unit)? = null,
    val onToggleLike: (() -> Unit)? = null,
    val onNotInterested: (() -> Unit)? = null,
    val onOpenArtist: (() -> Unit)? = null,
    val onMoveUp: (() -> Unit)? = null,
    val onMoveDown: (() -> Unit)? = null,
    val onRemove: (() -> Unit)? = null
)

/**
 * Shared borderless media artwork container rendering [artworkUrl] via [IvidsArtworkImage]
 * with centered vinyl loading feedback, optional [shape], and optional overlay slot.
 */
@Composable
fun MediaArtworkBox(
    artworkUrl: String?,
    contentDescription: String,
    modifier: Modifier = Modifier,
    isCircular: Boolean = false,
    shape: Shape = if (isCircular) CircleShape else RoundedCornerShape(10.dp),
    placeholderIconSize: Dp = 24.dp,
    loaderSize: Dp = (placeholderIconSize * 1.1f).coerceIn(20.dp, 42.dp),
    backgroundColor: Color = IvidsColorTokens.GlassSurface,
    overlay: @Composable BoxScope.() -> Unit = {}
) {
    Box(
        modifier = modifier
            .clip(shape)
            .background(backgroundColor),
        contentAlignment = Alignment.Center
    ) {
        IvidsArtworkImage(
            artworkUrl = artworkUrl,
            contentDescription = contentDescription,
            loaderSize = loaderSize,
            fallbackIcon = if (isCircular) Icons.Rounded.Person else Icons.Rounded.MusicNote,
            fallbackIconSize = placeholderIconSize,
            modifier = Modifier.fillMaxSize()
        )
        overlay()
    }
}

/**
 * Renders the 3-dots (`⋮`) overflow menu for [TrackItem] when [style.showsOverflowMenu] is true,
 * ordering entries consistently for both `CARD` and `LIST` presentations. Set [showAnchorButton]
 * to `false` on TV cards so long-press and `Key.Menu` remain available without extra focus stops.
 */
@Composable
fun TrackOverflowMenu(
    style: TrackDisplayStyle,
    actions: TrackItemActions,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    buttonSize: Dp = 32.dp,
    iconTint: Color = IvidsColorTokens.SlateMuted,
    showAnchorButton: Boolean = true
) {
    if (!style.showsOverflowMenu()) return
    val strings = LocalStrings.current
    val items = remember(style, actions, strings) { resolveOverflowMenuItems(style, actions, strings) }
    if (items.isEmpty()) return

    Box {
        if (showAnchorButton) {
            IconButton(
                onClick = { onExpandedChange(true) },
                modifier = Modifier
                    .size(buttonSize)
                    .pointerHoverIcon(PointerIcon.Hand)
                    .tvFocusable(shape = CircleShape)
            ) {
                Icon(
                    imageVector = Icons.Rounded.MoreVert,
                    contentDescription = strings["more_info"],
                    tint = iconTint,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { onExpandedChange(false) },
            containerColor = IvidsColorTokens.GlassSurface
        ) {
            items.forEach { item ->
                DropdownMenuItem(
                    text = { Text(item.label, color = IvidsColorTokens.ChalkInk) },
                    onClick = {
                        onExpandedChange(false)
                        item.onClick()
                    }
                )
            }
        }
    }
}

/**
 * Resolves the ordered [CardContextMenuAction] entries for [style] and [actions].
 */
internal fun resolveOverflowMenuItems(
    style: TrackDisplayStyle,
    actions: TrackItemActions,
    strings: AppStrings
): List<CardContextMenuAction> {
    if (!style.showsOverflowMenu()) return emptyList()
    return buildList {
        add(CardContextMenuAction(strings["play_next"], actions.onPlayNext))
        add(CardContextMenuAction(strings["add_to_queue"], actions.onAddToQueue))
        actions.onAddToPlaylist?.let { add(CardContextMenuAction(strings["add_to_playlist"], it)) }
        if (style.showsExtendedOverflowActions()) {
            actions.onDownload?.let { add(CardContextMenuAction(strings["download_track"], it)) }
        }
        add(CardContextMenuAction(strings["more_info"], actions.onOpenDetails))
        if (style.showsExtendedOverflowActions()) {
            actions.onOpenArtist?.let { add(CardContextMenuAction(strings["view_artist"], it)) }
            actions.onNotInterested?.let { add(CardContextMenuAction(strings["not_interested"], it)) }
        }
    }
}

/**
 * Unified OOP track component dispatching cleanly between `CARD`, `GRID`, `LIST`, and `QUEUE`
 * layouts while sharing [MediaArtworkBox], hover illumination, Play, Like, and [TrackOverflowMenu].
 */
@Composable
fun TrackItem(
    state: TrackItemState,
    style: TrackDisplayStyle,
    actions: TrackItemActions,
    modifier: Modifier = Modifier,
    cardWidth: Dp = LocalLayoutMetrics.current.cardWidth,
    trailingContent: (@Composable () -> Unit)? = null
) {
    when (style) {
        TrackDisplayStyle.CARD -> TrackCardPresentation(
            state = state,
            actions = actions,
            cardWidth = cardWidth,
            modifier = modifier
        )
        TrackDisplayStyle.GRID -> TrackGridTilePresentation(
            state = state,
            actions = actions,
            modifier = modifier
        )
        TrackDisplayStyle.LIST, TrackDisplayStyle.QUEUE -> TrackRowPresentation(
            state = state,
            style = style,
            actions = actions,
            trailingContent = trailingContent,
            modifier = modifier
        )
    }
}

/**
 * Icon-only segmented button bar letting the user switch track sections between
 * [TrackDisplayStyle.CARD], [TrackDisplayStyle.GRID], and [TrackDisplayStyle.LIST].
 */
@Composable
fun TrackDisplayStyleBar(
    selectedStyle: TrackDisplayStyle,
    onSelectStyle: (TrackDisplayStyle) -> Unit,
    modifier: Modifier = Modifier
) {
    val strings = LocalStrings.current
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        TrackDisplayStyle.homeStyles().forEach { style ->
            IvidsSegmentIconChip(
                icon = style.icon(),
                contentDescription = strings[style.labelKey()],
                selected = style == selectedStyle,
                onClick = { onSelectStyle(style) }
            )
        }
    }
}

/**
 * Object-oriented track collection renderer supporting [TrackDisplayStyle.CARD],
 * [TrackDisplayStyle.GRID], and [TrackDisplayStyle.LIST] (with uniform `2.dp` row spacing)
 * plus an optional [TrackDisplayStyleBar] on the section header.
 */
class IvidsTrackCollection(
    private val tracks: List<Track>,
    private val title: String? = null,
    private val style: TrackDisplayStyle = TrackDisplayStyle.LIST,
    private val onStyleChange: ((TrackDisplayStyle) -> Unit)? = null,
    private val headerHorizontalPadding: Dp = 0.dp
) {
    /**
     * Renders the optional header with view-mode toggle and the track collection in [style].
     */
    @Composable
    fun Render(
        currentTrackId: String?,
        likedIds: Set<String>,
        downloadedIds: Set<String>,
        trackActions: TrackActionsFactory,
        modifier: Modifier = Modifier
    ) {
        if (tracks.isEmpty()) return
        val metrics = LocalLayoutMetrics.current
        Column(
            modifier = modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (!title.isNullOrBlank() || onStyleChange != null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = headerHorizontalPadding),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (!title.isNullOrBlank()) {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.headlineSmall,
                            color = IvidsColorTokens.ChalkInk,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                    } else {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                    if (onStyleChange != null) {
                        TrackDisplayStyleBar(
                            selectedStyle = style,
                            onSelectStyle = onStyleChange
                        )
                    }
                }
            }

            when (style) {
                TrackDisplayStyle.CARD -> {
                    IvidsCarouselRow(
                        contentPadding = PaddingValues(horizontal = headerHorizontalPadding),
                        horizontalArrangement = Arrangement.spacedBy(if (metrics.isCompactMobile) 6.dp else 8.dp)
                    ) {
                        items(tracks.size, key = { idx -> "card_${tracks[idx].id}_$idx" }) { idx ->
                            val track = tracks[idx]
                            TrackItem(
                                state = TrackItemState(
                                    track = track,
                                    isCurrentlyPlaying = currentTrackId == track.id,
                                    isLiked = track.id in likedIds || track.isLiked,
                                    isDownloaded = track.id in downloadedIds || track.isDownloaded
                                ),
                                style = TrackDisplayStyle.CARD,
                                actions = trackActions.forTrack(track, tracks)
                            )
                        }
                    }
                }

                TrackDisplayStyle.GRID -> {
                    BoxWithConstraints(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = headerHorizontalPadding)
                    ) {
                        val columns = when {
                            maxWidth >= 1040.dp -> 3
                            maxWidth >= 560.dp -> 2
                            else -> 1
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            tracks.chunked(columns).forEach { rowTracks ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    rowTracks.forEach { track ->
                                        TrackItem(
                                            state = TrackItemState(
                                                track = track,
                                                isCurrentlyPlaying = currentTrackId == track.id,
                                                isLiked = track.id in likedIds || track.isLiked,
                                                isDownloaded = track.id in downloadedIds || track.isDownloaded
                                            ),
                                            style = TrackDisplayStyle.GRID,
                                            actions = trackActions.forTrack(track, tracks),
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                    repeat(columns - rowTracks.size) {
                                        Spacer(modifier = Modifier.weight(1f))
                                    }
                                }
                            }
                        }
                    }
                }

                TrackDisplayStyle.LIST, TrackDisplayStyle.QUEUE -> {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        tracks.forEachIndexed { idx, track ->
                            TrackItem(
                                state = TrackItemState(
                                    track = track,
                                    index = idx + 1,
                                    isCurrentlyPlaying = currentTrackId == track.id,
                                    isLiked = track.id in likedIds || track.isLiked,
                                    isDownloaded = track.id in downloadedIds || track.isDownloaded
                                ),
                                style = TrackDisplayStyle.LIST,
                                actions = trackActions.forTrack(track, tracks)
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Convenience composable delegating to [IvidsTrackCollection] with optional [style] and [onStyleChange]
 * view-mode switcher.
 */
@Composable
fun TrackListSection(
    tracks: List<Track>,
    currentTrackId: String?,
    likedIds: Set<String>,
    downloadedIds: Set<String>,
    trackActions: TrackActionsFactory,
    modifier: Modifier = Modifier,
    title: String? = null,
    headerHorizontalPadding: Dp = 0.dp,
    style: TrackDisplayStyle = TrackDisplayStyle.LIST,
    onStyleChange: ((TrackDisplayStyle) -> Unit)? = null
) {
    IvidsTrackCollection(
        tracks = tracks,
        title = title,
        style = style,
        onStyleChange = onStyleChange,
        headerHorizontalPadding = headerHorizontalPadding
    ).Render(
        currentTrackId = currentTrackId,
        likedIds = likedIds,
        downloadedIds = downloadedIds,
        trackActions = trackActions,
        modifier = modifier
    )
}

/**
 * Renders a compact horizontal grid tile with artwork, title/artist, Play button, Like heart toggle,
 * and 3-dots overflow menu on a borderless neutral charcoal surface.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TrackGridTilePresentation(
    state: TrackItemState,
    actions: TrackItemActions,
    modifier: Modifier = Modifier
) {
    val strings = LocalStrings.current
    val metrics = LocalLayoutMetrics.current
    val track = state.track
    val interactionSource = remember { MutableInteractionSource() }
    val isHovered by interactionSource.collectIsHoveredAsState()
    var menuExpanded by remember { mutableStateOf(false) }

    val effectiveHovered = isHovered && !metrics.isCompactMobile
    val tileShape = RoundedCornerShape(10.dp)
    val tileHoverColor = rememberArtworkHoverColor(
        artworkUrl = track.coverUrl,
        fallbackColor = IvidsColorTokens.HoverOverlay,
        alpha = 0.24f
    )
    val delayedDetails = rememberDelayedOnClick(delayMs = 80L, onClick = actions.onOpenDetails)

    Surface(
        shape = tileShape,
        color = if (state.isCurrentlyPlaying) Color(0xFF222222) else Color(0xFF181818),
        modifier = modifier
            .fillMaxWidth()
            .height(60.dp)
            .clip(tileShape)
            .onSecondaryClick { menuExpanded = true }
            .onPreviewKeyEvent { keyEvent ->
                if (keyEvent.type == KeyEventType.KeyDown && keyEvent.key == Key.Menu) {
                    menuExpanded = true
                    true
                } else {
                    false
                }
            }
            .ividsTouchFeedback(interactionSource = interactionSource, pressedScale = 0.975f)
            .pointerHoverIcon(PointerIcon.Hand)
            .tvFocusable(shape = tileShape)
            .combinedClickable(
                interactionSource = interactionSource,
                indication = ividsPressRipple(IvidsHoverStyle.NEUTRAL),
                onClick = delayedDetails,
                onLongClick = { menuExpanded = true }
            )
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .ividsHoverZoom(
                    hovered = effectiveHovered,
                    shape = tileShape,
                    hoverColor = tileHoverColor
                ),
            verticalAlignment = Alignment.CenterVertically
        ) {
            MediaArtworkBox(
                artworkUrl = track.coverUrl,
                contentDescription = track.title,
                shape = tileShape,
                placeholderIconSize = 24.dp,
                backgroundColor = IvidsColorTokens.GlassSurface,
                modifier = Modifier.size(60.dp)
            ) {
                if (state.isCurrentlyPlaying) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color(0x88000000)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.GraphicEq,
                            contentDescription = null,
                            tint = IvidsColorTokens.PrimaryCyan,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 10.dp, end = 4.dp),
                verticalArrangement = Arrangement.Center
            ) {
                Text(
                    text = track.title,
                    style = MaterialTheme.typography.titleSmall,
                    color = if (state.isCurrentlyPlaying) IvidsColorTokens.PrimaryCyan else IvidsColorTokens.ChalkInk,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (track.artist.isNotBlank()) {
                    Text(
                        text = track.artist,
                        style = MaterialTheme.typography.bodySmall,
                        color = IvidsColorTokens.SlateMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                modifier = Modifier.padding(end = 6.dp)
            ) {
                IvidsPlayCircleButton(
                    isPlaying = false,
                    isBuffering = false,
                    contentDescription = strings["play"],
                    onClick = actions.onPlay,
                    size = 30.dp,
                    iconSize = 18.dp
                )
                if (TrackDisplayStyle.GRID.showsLikeButton() && actions.onToggleLike != null) {
                    IconButton(
                        onClick = actions.onToggleLike,
                        modifier = Modifier
                            .size(30.dp)
                            .pointerHoverIcon(PointerIcon.Hand)
                            .tvFocusable(shape = CircleShape)
                    ) {
                        Icon(
                            imageVector = if (state.isLiked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                            contentDescription = strings["like"],
                            tint = if (state.isLiked) IvidsColorTokens.DangerCoral else IvidsColorTokens.SlateMuted,
                            modifier = Modifier.size(17.dp)
                        )
                    }
                }
                TrackOverflowMenu(
                    style = TrackDisplayStyle.GRID,
                    actions = actions,
                    expanded = menuExpanded,
                    onExpandedChange = { menuExpanded = it },
                    buttonSize = 30.dp,
                    iconTint = if (effectiveHovered) IvidsColorTokens.ChalkInk else IvidsColorTokens.SlateMuted
                )
            }
        }
    }
}

/**
 * Renders a vertical track card with artwork, Play FAB, title/artist, and 3-dots menu (no Like).
 */
@Composable
private fun TrackCardPresentation(
    state: TrackItemState,
    actions: TrackItemActions,
    cardWidth: Dp,
    modifier: Modifier = Modifier
) {
    val isTvMode = LocalIsTvMode.current
    val metrics = LocalLayoutMetrics.current
    val track = state.track
    val interactionSource = remember { MutableInteractionSource() }
    val isHovered by interactionSource.collectIsHoveredAsState()
    var menuExpanded by remember { mutableStateOf(false) }

    val playFabAlpha by animateFloatAsState(
        targetValue = when {
            isHovered -> 1f
            metrics.showTouchPlayFab -> 0.92f
            else -> 0f
        },
        animationSpec = tween(150, easing = FastOutSlowInEasing),
        label = "TrackCardPlayAlpha"
    )
    val cardHoverColor = rememberArtworkHoverColor(
        artworkUrl = track.coverUrl,
        fallbackColor = IvidsColorTokens.HoverOverlay,
        alpha = 0.24f
    )
    val delayedClick = rememberDelayedOnClick(delayMs = 80L, onClick = actions.onOpenDetails)

    Box(modifier = modifier.width(cardWidth)) {
        Surface(
            onClick = delayedClick,
            interactionSource = interactionSource,
            modifier = Modifier
                .fillMaxWidth()
                .onSecondaryClick { menuExpanded = true }
                .ividsTouchFeedback(interactionSource = interactionSource, pressedScale = 0.965f)
                .pointerHoverIcon(PointerIcon.Hand)
                .tvFocusable(shape = RoundedCornerShape(14.dp)),
            shape = RoundedCornerShape(14.dp),
            color = Color.Transparent
        ) {
            Column(
                modifier = Modifier
                    .ividsHoverZoom(
                        hovered = isHovered && !metrics.isCompactMobile,
                        shape = RoundedCornerShape(14.dp),
                        hoverColor = cardHoverColor
                    )
                    .padding(if (metrics.isCompactMobile) 4.dp else 8.dp)
            ) {
                MediaArtworkBox(
                    artworkUrl = track.coverUrl,
                    contentDescription = track.title,
                    placeholderIconSize = 44.dp,
                    modifier = Modifier.fillMaxWidth().aspectRatio(1f)
                ) {
                    if (playFabAlpha > 0.02f) {
                        val fabHover = remember { MutableInteractionSource() }
                        val isFabHovered by fabHover.collectIsHoveredAsState()
                        Surface(
                            onClick = actions.onPlay,
                            interactionSource = fabHover,
                            shape = CircleShape,
                            color = IvidsColorTokens.ChalkInk,
                            shadowElevation = 8.dp,
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(10.dp)
                                .size(42.dp)
                                .ividsTouchFeedback(interactionSource = fabHover, pressedScale = 0.92f)
                                .pointerHoverIcon(PointerIcon.Hand)
                                .graphicsLayer { alpha = playFabAlpha }
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .ividsHoverZoom(
                                        hovered = isFabHovered,
                                        shape = CircleShape,
                                        style = IvidsHoverStyle.ON_LIGHT
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.PlayArrow,
                                    contentDescription = "Play ${track.title}",
                                    tint = IvidsColorTokens.ObsidianStage,
                                    modifier = Modifier.size(24.dp)
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = track.title,
                            style = MaterialTheme.typography.titleMedium,
                            color = IvidsColorTokens.ChalkInk,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (track.artist.isNotBlank()) {
                            Spacer(modifier = Modifier.height(3.dp))
                            Text(
                                text = track.artist,
                                style = MaterialTheme.typography.bodySmall,
                                color = IvidsColorTokens.SlateMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    TrackOverflowMenu(
                        style = TrackDisplayStyle.CARD,
                        actions = actions,
                        expanded = menuExpanded,
                        onExpandedChange = { menuExpanded = it },
                        buttonSize = 28.dp,
                        showAnchorButton = !metrics.isTvMode
                    )
                }
            }
        }
    }
}

/**
 * Renders a horizontal track row shared across `LIST` (with duration, Like, 3-dots) and `QUEUE`
 * (with active equalizer, move-up/down, and remove controls).
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TrackRowPresentation(
    state: TrackItemState,
    style: TrackDisplayStyle,
    actions: TrackItemActions,
    trailingContent: (@Composable () -> Unit)?,
    modifier: Modifier = Modifier
) {
    val strings = LocalStrings.current
    val metrics = LocalLayoutMetrics.current
    val track = state.track
    val isQueue = style == TrackDisplayStyle.QUEUE
    var menuExpanded by remember { mutableStateOf(false) }
    val interactionSource = remember { MutableInteractionSource() }
    val isHovered by interactionSource.collectIsHoveredAsState()
    val artistHoverSource = remember { MutableInteractionSource() }
    val isArtistHovered by artistHoverSource.collectIsHoveredAsState()

    val rowBg by animateColorAsState(
        targetValue = when {
            isQueue && state.isCurrentlyPlaying -> Color(0x1CFFFFFF)
            isQueue -> Color(0x0EFFFFFF)
            state.isCurrentlyPlaying -> Color(0xFF161616)
            else -> Color.Transparent
        },
        animationSpec = tween(140, easing = FastOutSlowInEasing),
        label = "TrackRowBg"
    )
    val effectiveHovered = isHovered && !metrics.isCompactMobile
    val playOverlayAlpha by animateFloatAsState(
        targetValue = if (!isQueue && effectiveHovered && !state.isCurrentlyPlaying) 1f else 0f,
        animationSpec = tween(140, easing = FastOutSlowInEasing),
        label = "TrackRowPlayOverlay"
    )
    val thumbSize = if (isQueue) 40.dp else if (metrics.isCompactMobile) 44.dp else 46.dp
    val iconButtonSize = if (metrics.isCompactMobile) 42.dp else 36.dp
    val rowShape: Shape = when {
        metrics.isCompactMobile -> RectangleShape
        isQueue -> RoundedCornerShape(10.dp)
        else -> RoundedCornerShape(12.dp)
    }
    val trackHoverColor = rememberArtworkHoverColor(
        artworkUrl = track.coverUrl,
        fallbackColor = if (state.isCurrentlyPlaying) Color(0x28FFFFFF) else IvidsColorTokens.HoverOverlay,
        alpha = if (state.isCurrentlyPlaying) 0.28f else 0.22f
    )
    val delayedPlay = rememberDelayedOnClick(
        delayMs = if (isQueue || metrics.isCompactMobile) 40L else 75L,
        onClick = actions.onPlay
    )

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clip(rowShape)
            .then(if (style.showsOverflowMenu()) Modifier.onSecondaryClick { menuExpanded = true } else Modifier)
            .onPreviewKeyEvent { keyEvent ->
                if (style.showsOverflowMenu() && keyEvent.type == KeyEventType.KeyDown && keyEvent.key == Key.Menu) {
                    menuExpanded = true
                    true
                } else {
                    false
                }
            }
            .ividsTouchFeedback(
                interactionSource = interactionSource,
                enabled = !metrics.isCompactMobile && !isQueue,
                pressedScale = 0.985f
            )
            .pointerHoverIcon(PointerIcon.Hand)
            .tvFocusable(shape = RoundedCornerShape(12.dp))
            .combinedClickable(
                interactionSource = interactionSource,
                indication = ividsPressRipple(IvidsHoverStyle.NEUTRAL),
                onClick = delayedPlay,
                onLongClick = if (style.showsOverflowMenu()) {
                    { menuExpanded = true }
                } else {
                    null
                }
            ),
        shape = rowShape,
        color = rowBg
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .ividsHoverZoom(hovered = effectiveHovered, shape = rowShape, hoverColor = trackHoverColor)
                .padding(
                    horizontal = if (isQueue) 10.dp else if (metrics.isCompactMobile) 16.dp else 14.dp,
                    vertical = if (isQueue) 5.dp else if (metrics.isCompactMobile) 6.dp else 6.dp
                ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(if (isQueue) 10.dp else if (metrics.isCompactMobile) 12.dp else 14.dp)
        ) {
            if (!isQueue && state.index != null) {
                Box(
                    modifier = Modifier.width(if (metrics.isCompactMobile) 22.dp else 26.dp),
                    contentAlignment = Alignment.Center
                ) {
                    when {
                        state.isCurrentlyPlaying -> Icon(
                            imageVector = Icons.Rounded.GraphicEq,
                            contentDescription = null,
                            tint = IvidsColorTokens.PrimaryCyan,
                            modifier = Modifier.size(18.dp)
                        )
                        effectiveHovered -> Icon(
                            imageVector = Icons.Rounded.PlayArrow,
                            contentDescription = strings["play"],
                            tint = IvidsColorTokens.ChalkInk,
                            modifier = Modifier.size(18.dp)
                        )
                        else -> Text(
                            text = state.index.toString(),
                            style = IvidsTextStyles.tabularBadge(),
                            color = IvidsColorTokens.SlateMuted
                        )
                    }
                }
            }

            MediaArtworkBox(
                artworkUrl = track.coverUrl,
                contentDescription = track.title,
                shape = RoundedCornerShape(if (isQueue) 8.dp else 10.dp),
                placeholderIconSize = if (isQueue) 18.dp else 22.dp,
                backgroundColor = if (isQueue) IvidsColorTokens.RecessedTrough else IvidsColorTokens.GlassSurface,
                modifier = Modifier.size(thumbSize)
            ) {
                if (playOverlayAlpha > 0.02f) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer { alpha = playOverlayAlpha }
                            .background(Color(0x99000000)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PlayArrow,
                            contentDescription = null,
                            tint = IvidsColorTokens.ChalkInk,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = track.title,
                    style = if (isQueue) MaterialTheme.typography.titleSmall else MaterialTheme.typography.titleMedium,
                    color = if (state.isCurrentlyPlaying) IvidsColorTokens.PrimaryCyan else IvidsColorTokens.ChalkInk,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val artistClick = actions.onOpenArtist
                    Text(
                        text = track.artist,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (!isQueue && ((isArtistHovered && !metrics.isCompactMobile) || effectiveHovered)) {
                            IvidsColorTokens.ChalkInk
                        } else {
                            IvidsColorTokens.SlateMuted
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .then(
                                if (artistClick != null) {
                                    Modifier
                                        .pointerHoverIcon(PointerIcon.Hand)
                                        .hoverable(artistHoverSource)
                                        .clickable(onClick = artistClick)
                                } else {
                                    Modifier
                                }
                            )
                    )
                    if (!isQueue && state.isDownloaded) {
                        Icon(
                            imageVector = Icons.Rounded.DownloadDone,
                            contentDescription = strings["saved_offline"],
                            tint = IvidsColorTokens.SuccessMint,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                    if (!isQueue && !metrics.isCompactMobile) {
                        track.bitrateKbps?.takeIf { state.isDownloaded && it > 0 }?.let { kbps ->
                            Surface(
                                color = IvidsColorTokens.RecessedTrough,
                                shape = RoundedCornerShape(6.dp)
                            ) {
                                Text(
                                    text = "$kbps kbps",
                                    style = IvidsTextStyles.tabularBadge(),
                                    color = IvidsColorTokens.SlateMuted,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                                )
                            }
                        }
                    }
                }
            }

            if (style.showsDuration() && track.durationSeconds > 0) {
                Text(
                    text = formatDurationSeconds(track.durationSeconds),
                    style = IvidsTextStyles.tabularTime(),
                    color = if (effectiveHovered) IvidsColorTokens.ChalkInk.copy(alpha = 0.85f) else IvidsColorTokens.SlateMuted
                )
            }

            if (style.showsLikeButton() && actions.onToggleLike != null) {
                IconButton(
                    onClick = actions.onToggleLike,
                    modifier = Modifier
                        .size(iconButtonSize)
                        .pointerHoverIcon(PointerIcon.Hand)
                        .tvFocusable(shape = CircleShape)
                ) {
                    Icon(
                        imageVector = if (state.isLiked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                        contentDescription = strings["like"],
                        tint = if (state.isLiked) IvidsColorTokens.DangerCoral else IvidsColorTokens.SlateMuted,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            if (style.showsQueueControls()) {
                if (state.isCurrentlyPlaying) {
                    Icon(
                        imageVector = Icons.Rounded.GraphicEq,
                        contentDescription = null,
                        tint = IvidsColorTokens.PrimaryCyan,
                        modifier = Modifier.size(18.dp)
                    )
                } else {
                    if (state.canMoveUp && actions.onMoveUp != null) {
                        IconButton(onClick = actions.onMoveUp, modifier = Modifier.size(28.dp)) {
                            Icon(Icons.Rounded.ArrowUpward, strings["move_up"], tint = IvidsColorTokens.SlateMuted, modifier = Modifier.size(15.dp))
                        }
                    }
                    if (state.canMoveDown && actions.onMoveDown != null) {
                        IconButton(onClick = actions.onMoveDown, modifier = Modifier.size(28.dp)) {
                            Icon(Icons.Rounded.ArrowDownward, strings["move_down"], tint = IvidsColorTokens.SlateMuted, modifier = Modifier.size(15.dp))
                        }
                    }
                }
                actions.onRemove?.let { onRemove ->
                    IconButton(onClick = onRemove, modifier = Modifier.size(28.dp)) {
                        Icon(Icons.Rounded.Close, strings["remove"], tint = IvidsColorTokens.SlateMuted, modifier = Modifier.size(15.dp))
                    }
                }
            }

            trailingContent?.invoke()

            if (style.showsOverflowMenu()) {
                TrackOverflowMenu(
                    style = style,
                    actions = actions,
                    expanded = menuExpanded,
                    onExpandedChange = { menuExpanded = it },
                    buttonSize = iconButtonSize,
                    iconTint = if (effectiveHovered) IvidsColorTokens.ChalkInk else IvidsColorTokens.SlateMuted
                )
            }
        }
    }
}

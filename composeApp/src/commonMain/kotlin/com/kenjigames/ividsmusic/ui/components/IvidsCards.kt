package com.kenjigames.ividsmusic.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import kotlinx.coroutines.launch
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kenjigames.ividsmusic.ui.i18n.LocalStrings
import com.kenjigames.ividsmusic.ui.theme.IvidsColorTokens
import com.kenjigames.ividsmusic.ui.theme.IvidsTextStyles
import com.kenjigames.ividsmusic.ui.theme.LocalIsTvMode
import com.kenjigames.ividsmusic.ui.theme.LocalLayoutMetrics
import com.kenjigames.ividsmusic.ui.theme.tvFocusable

/**
 * Descriptor for an individual desktop right-click context menu action on [MusicCard].
 */
data class CardContextMenuAction(
    val label: String,
    val onClick: () -> Unit
)

/**
 * Classifies the media entity represented by a [MediaCardModel] to determine artwork geometry.
 */
enum class MediaCardKind {
    ALBUM,
    ARTIST,
    PLAYLIST;

    /**
     * Returns `true` when this card kind uses circular artist avatar framing.
     */
    fun isCircularArtwork(): Boolean = this == ARTIST
}

/**
 * Immutable UI model describing a typed album, artist, or playlist card rendered by [MediaCard].
 */
@Immutable
data class MediaCardModel(
    val id: String,
    val title: String,
    val subtitle: String? = null,
    val artworkUrl: String? = null,
    val kind: MediaCardKind,
    val badgeText: String? = null,
    val contextActions: List<CardContextMenuAction> = emptyList(),
    val onClick: () -> Unit
)

/**
 * Renders a typed [MediaCardModel] by delegating to [MusicCard] with circular framing derived
 * from [MediaCardKind.isCircularArtwork].
 */
@Composable
fun MediaCard(
    model: MediaCardModel,
    modifier: Modifier = Modifier,
    width: Dp = 176.dp
) {
    MusicCard(
        title = model.title,
        subtitle = model.subtitle.orEmpty(),
        artworkUrl = model.artworkUrl,
        onClick = model.onClick,
        modifier = modifier,
        isCircular = model.kind.isCircularArtwork(),
        badgeText = model.badgeText,
        contextMenuItems = model.contextActions,
        width = width
    )
}

/**
 * Renders a borderless album, artist, or track card with smooth hover illumination, optional
 * desktop right-click context menu, and a floating Play action button.
 */
@Composable
fun MusicCard(
    title: String,
    subtitle: String,
    artworkUrl: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    isCircular: Boolean = false,
    badgeText: String? = null,
    onPlayClick: (() -> Unit)? = null,
    contextMenuItems: List<CardContextMenuAction> = emptyList(),
    width: Dp = LocalLayoutMetrics.current.cardWidth
) {
    val isTvMode = LocalIsTvMode.current
    val metrics = LocalLayoutMetrics.current
    val interactionSource = remember { MutableInteractionSource() }
    val isHovered by interactionSource.collectIsHoveredAsState()
    var menuExpanded by remember { mutableStateOf(false) }

    val playFabAlpha by animateFloatAsState(
        targetValue = when {
            isHovered || isTvMode -> 1f
            metrics.showTouchPlayFab -> 0.92f
            else -> 0f
        },
        animationSpec = tween(150, easing = FastOutSlowInEasing),
        label = "MusicCardPlayAlpha"
    )

    val cardHoverColor = rememberArtworkHoverColor(
        artworkUrl = artworkUrl,
        fallbackColor = IvidsColorTokens.HoverOverlay,
        alpha = 0.24f
    )
    val delayedClick = rememberDelayedOnClick(delayMs = 80L, onClick = onClick)
    Box(modifier = modifier.width(width)) {
        Surface(
            onClick = delayedClick,
            interactionSource = interactionSource,
            modifier = Modifier
                .fillMaxWidth()
                .onSecondaryClick(enabled = contextMenuItems.isNotEmpty()) { menuExpanded = true }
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
                artworkUrl = artworkUrl,
                contentDescription = title,
                isCircular = isCircular,
                placeholderIconSize = 44.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f)
            ) {
                if (!badgeText.isNullOrBlank()) {
                    Surface(
                        color = IvidsColorTokens.AbyssRail.copy(alpha = 0.82f),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(8.dp)
                    ) {
                        Text(
                            text = badgeText,
                            style = IvidsTextStyles.tabularBadge(),
                            color = IvidsColorTokens.ChalkInk,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                        )
                    }
                }

                if (onPlayClick != null && playFabAlpha > 0.02f) {
                    val fabHover = remember { MutableInteractionSource() }
                    val isFabHovered by fabHover.collectIsHoveredAsState()
                    Surface(
                        onClick = onPlayClick,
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
                                .ividsHoverZoom(hovered = isFabHovered, shape = CircleShape, style = IvidsHoverStyle.ON_LIGHT),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.PlayArrow,
                                contentDescription = "Play $title",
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
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        color = IvidsColorTokens.ChalkInk,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )

                    if (subtitle.isNotBlank()) {
                        Spacer(modifier = Modifier.height(3.dp))
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = IvidsColorTokens.SlateMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                if (contextMenuItems.isNotEmpty()) {
                    Box {
                        IconButton(
                            onClick = { menuExpanded = true },
                            modifier = Modifier
                                .size(28.dp)
                                .pointerHoverIcon(PointerIcon.Hand)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.MoreVert,
                                contentDescription = title,
                                tint = IvidsColorTokens.SlateMuted,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        DropdownMenu(
                            expanded = menuExpanded,
                            onDismissRequest = { menuExpanded = false },
                            containerColor = IvidsColorTokens.GlassSurface
                        ) {
                            contextMenuItems.forEach { item ->
                                DropdownMenuItem(
                                    text = { Text(item.label, color = IvidsColorTokens.ChalkInk) },
                                    onClick = {
                                        menuExpanded = false
                                        item.onClick()
                                    }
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

/**
 * Renders the adaptive Living Album Hero banner using [BlurredArtworkBackdrop], placing either an
 * optional dismiss button or an expanded-subpage collapse control from [LocalExpandedSubpageCollapse]
 * in the top-right corner of the hero container while reading [LocalLayoutMetrics] and [LocalStrings].
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LivingAlbumHero(
    eyebrow: String,
    title: String,
    subtitle: String,
    artworkUrl: String?,
    primaryActionLabel: String,
    onPrimaryAction: () -> Unit,
    modifier: Modifier = Modifier,
    secondaryActionLabel: String? = null,
    secondaryIcon: ImageVector? = null,
    onSecondaryAction: (() -> Unit)? = null,
    onDismiss: (() -> Unit)? = null,
    primaryEnabled: Boolean = true,
    secondaryEnabled: Boolean = true,
    compact: Boolean = false,
    trailingActions: (@Composable () -> Unit)? = null,
    subtitleContent: (@Composable () -> Unit)? = null,
    customActionsRow: (@Composable () -> Unit)? = null
) {
    val isCompactMobile = LocalLayoutMetrics.current.isCompactMobile
    val strings = LocalStrings.current
    val onCollapseSubpage = LocalExpandedSubpageCollapse.current
    val hasTopRightAction = onDismiss != null || onCollapseSubpage != null
    val cornerRadius = if (compact || isCompactMobile) 18.dp else 24.dp

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(cornerRadius),
        color = IvidsColorTokens.GlassSurface
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(cornerRadius))
        ) {
            BlurredArtworkBackdrop(
                artworkUrl = artworkUrl,
                tintColor = null,
                scrimAlpha = 0.68f,
                fallbackColor = IvidsColorTokens.GlassSurface,
                modifier = Modifier.matchParentSize()
            )

            @Composable
            fun HeroBodyContent(bodyModifier: Modifier = Modifier) {
                val titleStyle = if (isCompactMobile || compact) {
                    MaterialTheme.typography.headlineSmall
                } else {
                    MaterialTheme.typography.displaySmall
                }
                val titleModifier = if (hasTopRightAction && (isCompactMobile || artworkUrl.isNullOrBlank())) {
                    Modifier.padding(end = 36.dp)
                } else if (hasTopRightAction) {
                    Modifier.padding(end = 32.dp)
                } else {
                    Modifier
                }

                Column(modifier = bodyModifier) {
                    if (isCompactMobile) {
                        ExpandableOverflowText(
                            text = title,
                            style = titleStyle,
                            color = IvidsColorTokens.ChalkInk,
                            moreLabel = strings["more"],
                            collapsedMaxLines = if (compact) 1 else 2,
                            modifier = titleModifier
                        )
                    } else {
                        Text(
                            text = title,
                            style = titleStyle,
                            color = IvidsColorTokens.ChalkInk,
                            maxLines = if (compact) 1 else 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = titleModifier
                        )
                    }
                    if (subtitleContent != null) {
                        Spacer(modifier = Modifier.height(6.dp))
                        subtitleContent()
                    } else if (subtitle.isNotBlank()) {
                        Spacer(modifier = Modifier.height(if (compact || isCompactMobile) 4.dp else 8.dp))
                        val subtitleStyle = if (compact || isCompactMobile) {
                            MaterialTheme.typography.bodyMedium
                        } else {
                            MaterialTheme.typography.bodyLarge
                        }
                        if (isCompactMobile) {
                            ExpandableOverflowText(
                                text = subtitle,
                                style = subtitleStyle,
                                color = IvidsColorTokens.SlateMuted,
                                moreLabel = strings["more"],
                                collapsedMaxLines = if (compact) 1 else 2,
                                moreColor = IvidsColorTokens.ChalkInk
                            )
                        } else {
                            Text(
                                text = subtitle,
                                style = subtitleStyle,
                                color = IvidsColorTokens.SlateMuted,
                                maxLines = if (compact) 1 else 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    } else if (eyebrow.isNotBlank()) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = eyebrow,
                            style = MaterialTheme.typography.bodyMedium,
                            color = IvidsColorTokens.SlateMuted
                        )
                    }
                    Spacer(modifier = Modifier.height(if (compact) 12.dp else if (isCompactMobile) 14.dp else 18.dp))
                    if (customActionsRow != null) {
                        customActionsRow()
                    } else {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            IvidsPrimaryButton(
                                onClick = onPrimaryAction,
                                enabled = primaryEnabled,
                                contentPadding = PaddingValues(
                                    horizontal = if (compact || isCompactMobile) 16.dp else 22.dp,
                                    vertical = if (compact || isCompactMobile) 9.dp else 12.dp
                                )
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.PlayArrow,
                                    contentDescription = null,
                                    tint = IvidsColorTokens.ObsidianStage,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = primaryActionLabel,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = IvidsColorTokens.ObsidianStage,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }

                            if (!secondaryActionLabel.isNullOrBlank() && onSecondaryAction != null) {
                                IvidsTonalPill(
                                    onClick = onSecondaryAction,
                                    enabled = secondaryEnabled,
                                    baseColor = Color(0x22FFFFFF),
                                    hoverColor = Color(0x3DFFFFFF),
                                    contentPadding = PaddingValues(
                                        horizontal = if (compact || isCompactMobile) 15.dp else 20.dp,
                                        vertical = if (compact || isCompactMobile) 9.dp else 12.dp
                                    )
                                ) {
                                    if (secondaryIcon != null) {
                                        Icon(
                                            imageVector = secondaryIcon,
                                            contentDescription = null,
                                            tint = IvidsColorTokens.ChalkInk,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                    Text(
                                        text = secondaryActionLabel,
                                        style = MaterialTheme.typography.labelLarge,
                                        color = IvidsColorTokens.ChalkInk,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                            }

                            trailingActions?.invoke()
                        }
                    }
                }
            }

            if (isCompactMobile) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(if (compact) 14.dp else 18.dp),
                    verticalArrangement = Arrangement.spacedBy(if (compact) 10.dp else 14.dp)
                ) {
                    if (!artworkUrl.isNullOrBlank()) {
                        Box(modifier = Modifier.fillMaxWidth()) {
                            IvidsArtworkImage(
                                artworkUrl = artworkUrl,
                                contentDescription = title,
                                loaderSize = if (compact) 34.dp else 42.dp,
                                fallbackIcon = null,
                                modifier = Modifier
                                    .size(if (compact) 84.dp else 118.dp)
                                    .align(Alignment.CenterStart)
                                    .shadow(
                                        elevation = 16.dp,
                                        shape = RoundedCornerShape(14.dp),
                                        ambientColor = Color.Black,
                                        spotColor = Color.Black
                                    )
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(IvidsColorTokens.RecessedTrough)
                            )
                        }
                    }
                    HeroBodyContent(bodyModifier = Modifier.fillMaxWidth())
                }
            } else {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            horizontal = if (compact) 22.dp else 28.dp,
                            vertical = if (compact) 16.dp else 26.dp
                        ),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(if (compact) 18.dp else 24.dp)
                ) {
                    if (!artworkUrl.isNullOrBlank()) {
                        IvidsArtworkImage(
                            artworkUrl = artworkUrl,
                            contentDescription = title,
                            loaderSize = if (compact) 36.dp else 46.dp,
                            fallbackIcon = null,
                            modifier = Modifier
                                .size(if (compact) 104.dp else 144.dp)
                                .shadow(
                                    elevation = 18.dp,
                                    shape = RoundedCornerShape(if (compact) 14.dp else 18.dp),
                                    ambientColor = Color.Black,
                                    spotColor = Color.Black
                                )
                                .clip(RoundedCornerShape(if (compact) 14.dp else 18.dp))
                                .background(IvidsColorTokens.RecessedTrough)
                        )
                    }
                    HeroBodyContent(bodyModifier = Modifier.weight(1f))
                }
            }

            // Place top-right action last so it always stays inside the hero container above content.
            if (onDismiss != null) {
                IvidsIconButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Dismiss",
                        tint = IvidsColorTokens.ChalkInk.copy(alpha = 0.85f)
                    )
                }
            } else if (onCollapseSubpage != null) {
                IvidsExpandedSubpageCollapseButton(
                    onCollapse = onCollapseSubpage,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(8.dp)
                )
            }
        }
    }
}

/**
 * Reusable horizontal carousel wrapping [LazyRow] with hover-revealed circular left/right
 * navigation buttons on desktop so mouse users can scroll categories smoothly.
 */
@Composable
fun IvidsCarouselRow(
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    horizontalArrangement: Arrangement.Horizontal = Arrangement.spacedBy(8.dp),
    arrowSize: Dp = 40.dp,
    state: LazyListState = rememberLazyListState(),
    content: LazyListScope.() -> Unit
) {
    val metrics = LocalLayoutMetrics.current
    val scope = rememberCoroutineScope()
    var isPointerInside by remember { mutableStateOf(false) }
    val canScrollBackward by remember(state) { derivedStateOf { state.canScrollBackward } }
    val canScrollForward by remember(state) { derivedStateOf { state.canScrollForward } }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .then(
                if (metrics.useDesktopPointerStyle) {
                    Modifier.pointerInput(Unit) {
                        awaitPointerEventScope {
                            while (true) {
                                val event = awaitPointerEvent(PointerEventPass.Initial)
                                when (event.type) {
                                    PointerEventType.Enter,
                                    PointerEventType.Move -> isPointerInside = true
                                    PointerEventType.Exit -> isPointerInside = false
                                }
                            }
                        }
                    }
                } else {
                    Modifier
                }
            )
    ) {
        @OptIn(ExperimentalComposeUiApi::class)
        LazyRow(
            state = state,
            contentPadding = contentPadding,
            horizontalArrangement = horizontalArrangement,
            modifier = Modifier
                .fillMaxWidth()
                .focusGroup()
                .focusRestorer(),
            content = content
        )

        if (metrics.useDesktopPointerStyle) {
            val scrollStepPx = (state.layoutInfo.viewportSize.width * 0.72f).coerceAtLeast(320f)

            Box(modifier = Modifier.matchParentSize()) {
                AnimatedVisibility(
                    visible = isPointerInside && canScrollBackward,
                    enter = fadeIn(tween(150)),
                    exit = fadeOut(tween(150)),
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .padding(start = 10.dp)
                ) {
                    CarouselArrowButton(
                        icon = Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                        contentDescription = "Scroll left",
                        size = arrowSize,
                        onClick = { scope.launch { state.animateScrollBy(-scrollStepPx) } }
                    )
                }

                AnimatedVisibility(
                    visible = isPointerInside && canScrollForward,
                    enter = fadeIn(tween(150)),
                    exit = fadeOut(tween(150)),
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .padding(end = 10.dp)
                ) {
                    CarouselArrowButton(
                        icon = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                        contentDescription = "Scroll right",
                        size = arrowSize,
                        onClick = { scope.launch { state.animateScrollBy(scrollStepPx) } }
                    )
                }
            }
        }
    }
}

/**
 * Circular floating scroll-chevron button rendered on the edges of [IvidsCarouselRow] during
 * desktop pointer hover.
 */
@Composable
private fun CarouselArrowButton(
    icon: ImageVector,
    contentDescription: String,
    size: Dp = 40.dp,
    onClick: () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isHovered by interactionSource.collectIsHoveredAsState()
    Surface(
        onClick = onClick,
        interactionSource = interactionSource,
        shape = CircleShape,
        color = IvidsColorTokens.AbyssRail.copy(alpha = 0.92f),
        shadowElevation = 10.dp,
        modifier = Modifier
            .size(size)
            .ividsTouchFeedback(interactionSource = interactionSource, pressedScale = 0.92f)
            .pointerHoverIcon(PointerIcon.Hand)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .ividsHoverZoom(hovered = isHovered, shape = CircleShape, style = IvidsHoverStyle.NEUTRAL),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = IvidsColorTokens.ChalkInk,
                modifier = Modifier.size(size * 0.6f)
            )
        }
    }
}

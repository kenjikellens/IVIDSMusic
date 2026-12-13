package com.kenjigames.ividsmusic.ui.shell

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kenjigames.ividsmusic.domain.model.Playlist
import com.kenjigames.ividsmusic.domain.model.Track
import com.kenjigames.ividsmusic.ui.components.BlurredArtworkBackdrop
import com.kenjigames.ividsmusic.ui.components.IvidsArtworkImage
import com.kenjigames.ividsmusic.ui.components.IvidsBrandMark
import com.kenjigames.ividsmusic.ui.components.IvidsBrandSize
import com.kenjigames.ividsmusic.ui.components.IvidsHoverStyle
import com.kenjigames.ividsmusic.ui.components.IvidsIconButton
import com.kenjigames.ividsmusic.ui.components.IvidsPrimaryButton
import com.kenjigames.ividsmusic.ui.components.IvidsTonalPill
import com.kenjigames.ividsmusic.ui.components.ividsPressRipple
import com.kenjigames.ividsmusic.ui.i18n.LocalStrings
import com.kenjigames.ividsmusic.ui.navigation.AppRoute
import com.kenjigames.ividsmusic.ui.player.PlayerUiState
import com.kenjigames.ividsmusic.ui.theme.IvidsColorTokens
import com.kenjigames.ividsmusic.ui.theme.LocalLayoutMetrics
import com.kenjigames.ividsmusic.ui.theme.tvFocusGroup
import com.kenjigames.ividsmusic.ui.theme.tvFocusable

/** Width reserved horizontally on TV browse screens for the collapsed icon rail. */
internal val TV_COLLAPSED_RAIL_WIDTH = 72.dp

/** Expanded drawer width rendered cleanly over the left edge when TV rail holds D-pad focus. */
private val TV_EXPANDED_RAIL_WIDTH = 228.dp

/**
 * Focus-driven auto-expanding 10-foot TV navigation rail replacing the permanent desktop sidebar.
 * Stays slim (`72.dp + overscan`) when browsing content and glides open (`228.dp + overscan`) on
 * focus to reveal full labels, user playlists, and a quick Now Playing entry.
 */
@Composable
internal fun TvNavigationRail(
    currentRoute: AppRoute,
    playerState: PlayerUiState,
    onSelectRoute: (AppRoute) -> Unit,
    onOpenNowPlaying: () -> Unit,
    playlists: List<Playlist> = emptyList(),
    likedCount: Int = 0,
    onOpenLikedSongs: () -> Unit = {},
    onOpenPlaylist: (Long) -> Unit = {},
    onCreatePlaylist: () -> Unit = {},
    selectedItemFocusRequester: FocusRequester? = null,
    modifier: Modifier = Modifier
) {
    val strings = LocalStrings.current
    val metrics = LocalLayoutMetrics.current
    var railHasFocus by remember { mutableStateOf(false) }

    val primaryEntries = remember {
        listOf(
            NavEntry(AppRoute.Home, "home", Icons.Rounded.Home) { it is AppRoute.Home },
            NavEntry(AppRoute.Recommended, "nav_foryou", Icons.Rounded.AutoAwesome) { it is AppRoute.Recommended },
            NavEntry(AppRoute.Search(), "search", Icons.Rounded.Search) { it is AppRoute.Search },
            NavEntry(AppRoute.Library, "library", Icons.Rounded.LibraryMusic) { it is AppRoute.Library },
            NavEntry(AppRoute.Profile, "you", Icons.Rounded.Person) { it is AppRoute.Profile }
        )
    }
    val utilityEntries = remember {
        listOf(
            NavEntry(AppRoute.Downloader, "nav_downloader", Icons.Rounded.Download) { it is AppRoute.Downloader },
            NavEntry(AppRoute.Settings, "settings", Icons.Rounded.Settings) {
                it is AppRoute.Settings || it is AppRoute.SettingsDetail
            }
        )
    }

    val allStaticEntries = remember(primaryEntries, utilityEntries) { primaryEntries + utilityEntries }
    val matchedStaticKey = remember(currentRoute, allStaticEntries) {
        allStaticEntries.firstOrNull { it.matcher(currentRoute) }?.labelKey ?: primaryEntries.first().labelKey
    }

    val collapsedWidth = TV_COLLAPSED_RAIL_WIDTH + metrics.tvOverscanHorizontal
    val expandedWidth = TV_EXPANDED_RAIL_WIDTH + metrics.tvOverscanHorizontal
    val railWidth by animateDpAsState(
        targetValue = if (railHasFocus) expandedWidth else collapsedWidth,
        animationSpec = tween(durationMillis = 180, easing = FastOutSlowInEasing),
        label = "TvRailWidth"
    )

    Box(
        modifier = modifier
            .fillMaxHeight()
            .onFocusChanged { railHasFocus = it.hasFocus }
            .tvFocusGroup(isTvMode = true)
    ) {
        if (railHasFocus) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.horizontalGradient(
                            0.0f to Color.Black.copy(alpha = 0.65f),
                            0.35f to Color.Black.copy(alpha = 0.42f),
                            1.0f to Color.Transparent
                        )
                    )
            )
        }

        Row(
            modifier = Modifier
                .width(railWidth)
                .fillMaxHeight()
                .background(
                    if (railHasFocus) IvidsColorTokens.AbyssRail.copy(alpha = 0.97f)
                    else IvidsColorTokens.AbyssRail
                )
        ) {
            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
                contentPadding = PaddingValues(
                    start = 12.dp + metrics.tvOverscanHorizontal,
                    end = 12.dp,
                    top = 12.dp + metrics.tvOverscanVertical,
                    bottom = 12.dp + metrics.tvOverscanVertical
                ),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                item(key = "tv_brand_header") {
                    IvidsBrandMark(
                        size = IvidsBrandSize.COMPACT,
                        isTv = true,
                        showWordmark = railHasFocus,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                }

                items(primaryEntries, key = { "tv_primary_${it.labelKey}" }) { entry ->
                    val itemModifier = if (selectedItemFocusRequester != null && entry.labelKey == matchedStaticKey) {
                        Modifier.focusRequester(selectedItemFocusRequester)
                    } else {
                        Modifier
                    }
                    TvRailDestinationRow(
                        label = strings[entry.labelKey],
                        icon = entry.icon,
                        selected = entry.matcher(currentRoute),
                        expanded = railHasFocus,
                        onClick = { onSelectRoute(entry.route) },
                        modifier = itemModifier
                    )
                }

                item(key = "tv_divider_utility") {
                    HorizontalDivider(
                        color = IvidsColorTokens.HairlineSubtle,
                        modifier = Modifier.padding(vertical = 4.dp, horizontal = 8.dp)
                    )
                }

                items(utilityEntries, key = { "tv_utility_${it.labelKey}" }) { entry ->
                    val itemModifier = if (selectedItemFocusRequester != null && entry.labelKey == matchedStaticKey) {
                        Modifier.focusRequester(selectedItemFocusRequester)
                    } else {
                        Modifier
                    }
                    TvRailDestinationRow(
                        label = strings[entry.labelKey],
                        icon = entry.icon,
                        selected = entry.matcher(currentRoute),
                        expanded = railHasFocus,
                        onClick = { onSelectRoute(entry.route) },
                        modifier = itemModifier
                    )
                }

                playerState.currentTrack?.let { activeTrack ->
                    item(key = "tv_rail_now_playing") {
                        HorizontalDivider(
                            color = IvidsColorTokens.HairlineSubtle,
                            modifier = Modifier.padding(vertical = 4.dp, horizontal = 8.dp)
                        )
                        TvRailDestinationRow(
                            label = if (railHasFocus) activeTrack.title else strings["now_playing"],
                            icon = if (playerState.isPlaying) Icons.Rounded.GraphicEq else Icons.Rounded.MusicNote,
                            selected = false,
                            expanded = railHasFocus,
                            highlightAccent = true,
                            onClick = onOpenNowPlaying
                        )
                    }
                }

                item(key = "tv_playlists_header") {
                    HorizontalDivider(
                        color = IvidsColorTokens.HairlineSubtle,
                        modifier = Modifier.padding(vertical = 4.dp, horizontal = 8.dp)
                    )
                    if (railHasFocus) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = strings["your_playlists"],
                                style = MaterialTheme.typography.labelLarge,
                                color = IvidsColorTokens.SlateMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            IvidsIconButton(onClick = onCreatePlaylist, size = 28.dp) {
                                Icon(
                                    imageVector = Icons.Rounded.Add,
                                    contentDescription = strings["create_playlist"],
                                    tint = IvidsColorTokens.SlateMuted,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }

                item(key = "tv_liked_songs") {
                    TvRailPlaylistRow(
                        title = strings["liked_songs"],
                        subtitle = if (likedCount == 1) {
                            strings["track_singular"]
                        } else {
                            strings.format("tracks_count", "count" to likedCount.toString())
                        },
                        artworkUrl = null,
                        isLikedPin = true,
                        selected = currentRoute is AppRoute.Library,
                        expanded = railHasFocus,
                        onClick = onOpenLikedSongs
                    )
                }

                items(playlists, key = { "tv_pl_${it.id}" }) { playlist ->
                    TvRailPlaylistRow(
                        title = playlist.title,
                        subtitle = if (playlist.tracks.size == 1) {
                            strings["track_singular"]
                        } else {
                            strings.format("tracks_count", "count" to playlist.tracks.size.toString())
                        },
                        artworkUrl = playlist.tracks.firstOrNull()?.coverUrl,
                        isLikedPin = false,
                        selected = currentRoute is AppRoute.PlaylistDetail && currentRoute.playlistId == playlist.id,
                        expanded = railHasFocus,
                        onClick = { onOpenPlaylist(playlist.id) }
                    )
                }
            }

            Box(
                modifier = Modifier
                    .width(1.dp)
                    .fillMaxHeight()
                    .background(IvidsColorTokens.HairlineSubtle)
            )
        }
    }
}

/**
 * Single focusable 10-foot destination button inside [TvNavigationRail] supporting both compact
 * centered-icon state and expanded icon-plus-label state without clipping or focus scaling.
 */
@Composable
private fun TvRailDestinationRow(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    expanded: Boolean,
    highlightAccent: Boolean = false,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val bgColor = when {
        selected -> IvidsColorTokens.PrimaryCyan.copy(alpha = 0.14f)
        highlightAccent -> IvidsColorTokens.GlassSurface
        else -> Color.Transparent
    }
    val tint = when {
        selected || highlightAccent -> IvidsColorTokens.PrimaryCyan
        else -> IvidsColorTokens.SlateMuted
    }
    val labelColor = if (selected || highlightAccent) IvidsColorTokens.ChalkInk else IvidsColorTokens.SlateMuted

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .height(40.dp)
            .clip(RoundedCornerShape(12.dp))
            .tvFocusable(shape = RoundedCornerShape(12.dp))
            .clickable(onClick = onClick),
        color = bgColor,
        shape = RoundedCornerShape(12.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = if (expanded) 12.dp else 0.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = if (expanded) Arrangement.spacedBy(12.dp) else Arrangement.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = tint,
                modifier = Modifier.size(22.dp)
            )
            if (expanded) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                    color = labelColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

/**
 * Compact playlist entry inside [TvNavigationRail] rendering a centered artwork badge when collapsed
 * and full title + track count metadata when [expanded], keeping focus targets stable for focus restoration.
 */
@Composable
private fun TvRailPlaylistRow(
    title: String,
    subtitle: String,
    artworkUrl: String?,
    isLikedPin: Boolean,
    selected: Boolean,
    expanded: Boolean,
    onClick: () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val hoverStyle = if (selected) IvidsHoverStyle.PRIMARY_ACCENT else IvidsHoverStyle.NEUTRAL

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .tvFocusable(shape = RoundedCornerShape(10.dp))
            .clickable(
                interactionSource = interactionSource,
                indication = ividsPressRipple(hoverStyle),
                onClick = onClick
            ),
        color = if (selected) IvidsColorTokens.PrimaryCyan.copy(alpha = 0.14f) else Color.Transparent,
        shape = RoundedCornerShape(10.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = if (expanded) 8.dp else 0.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = if (expanded) Arrangement.spacedBy(10.dp) else Arrangement.Center
        ) {
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(
                        if (isLikedPin) IvidsColorTokens.DangerCoral.copy(alpha = 0.16f)
                        else IvidsColorTokens.GlassSurface
                    ),
                contentAlignment = Alignment.Center
            ) {
                if (isLikedPin) {
                    Icon(
                        imageVector = Icons.Rounded.Favorite,
                        contentDescription = null,
                        tint = IvidsColorTokens.DangerCoral,
                        modifier = Modifier.size(16.dp)
                    )
                } else {
                    IvidsArtworkImage(
                        artworkUrl = artworkUrl,
                        contentDescription = title,
                        loaderSize = 18.dp,
                        fallbackIconSize = 16.dp,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
            if (expanded) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall,
                        color = IvidsColorTokens.ChalkInk,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = IvidsColorTokens.SlateMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

/**
 * Minimal top overlay bar rendered on TV browse screens in place of the desktop search header and
 * bottom player deck, exposing a floating Back pill on subpages and a top-right [TvNowPlayingPill].
 */
@Composable
internal fun TvTopOverlayBar(
    canNavigateBack: Boolean,
    playerState: PlayerUiState,
    onBack: () -> Unit,
    onOpenNowPlaying: () -> Unit,
    modifier: Modifier = Modifier
) {
    val strings = LocalStrings.current
    val metrics = LocalLayoutMetrics.current
    val activeTrack = playerState.currentTrack
    if (!canNavigateBack && activeTrack == null) return

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(
                start = metrics.screenHorizontalPadding,
                end = metrics.screenHorizontalPadding + metrics.tvOverscanHorizontal,
                top = 12.dp + metrics.tvOverscanVertical,
                bottom = 6.dp
            ),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (canNavigateBack) {
            IvidsTonalPill(
                onClick = onBack,
                baseColor = IvidsColorTokens.GlassSurface.copy(alpha = 0.90f),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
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
        } else {
            Spacer(modifier = Modifier.width(1.dp))
        }

        AnimatedVisibility(
            visible = activeTrack != null,
            enter = fadeIn(tween(180)),
            exit = fadeOut(tween(140))
        ) {
            if (activeTrack != null) {
                TvNowPlayingPill(
                    track = activeTrack,
                    isPlaying = playerState.isPlaying,
                    isBuffering = playerState.isBuffering || playerState.isResolving,
                    onClick = onOpenNowPlaying
                )
            }
        }
    }
}

/**
 * Glanceable living-room Now Playing shortcut pill pinned to the top-right safe area of TV browse
 * screens, opening full-screen [TvNowPlayingStage] in one D-pad press without stealing bottom height.
 */
@Composable
internal fun TvNowPlayingPill(
    track: Track,
    isPlaying: Boolean,
    isBuffering: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val strings = LocalStrings.current
    Surface(
        modifier = modifier
            .widthIn(min = 170.dp, max = 300.dp)
            .clip(CircleShape)
            .tvFocusable(shape = CircleShape)
            .clickable(onClick = onClick),
        shape = CircleShape,
        color = IvidsColorTokens.GlassSurface.copy(alpha = 0.92f)
    ) {
        Row(
            modifier = Modifier.padding(start = 8.dp, end = 14.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(IvidsColorTokens.GlassSurface),
                contentAlignment = Alignment.Center
            ) {
                IvidsArtworkImage(
                    artworkUrl = track.coverUrl,
                    contentDescription = track.title,
                    loaderSize = 18.dp,
                    fallbackIconSize = 16.dp,
                    modifier = Modifier.fillMaxSize()
                )
            }
            Column(modifier = Modifier.weight(1f, fill = false)) {
                Text(
                    text = track.title,
                    style = MaterialTheme.typography.labelLarge,
                    color = IvidsColorTokens.ChalkInk,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (track.artist.isNotBlank()) {
                    Text(
                        text = track.artist,
                        style = MaterialTheme.typography.labelSmall,
                        color = IvidsColorTokens.SlateMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Icon(
                imageVector = when {
                    isBuffering -> Icons.Rounded.GraphicEq
                    isPlaying -> Icons.Rounded.GraphicEq
                    else -> Icons.Rounded.Pause
                },
                contentDescription = strings["now_playing"],
                tint = if (isPlaying || isBuffering) IvidsColorTokens.PrimaryCyan else IvidsColorTokens.SlateMuted,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

/**
 * Full-bleed living-room Home Hero showcase with atmospheric blurred artwork bleeding softly into the
 * Obsidian `#090909` stage, crisp album cover, generous 10-foot typography, and focused action buttons.
 */
@Composable
fun TvImmersiveHero(
    title: String,
    subtitle: String,
    artworkUrl: String?,
    primaryActionLabel: String,
    onPrimaryAction: () -> Unit,
    secondaryActionLabel: String? = null,
    onSecondaryAction: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    trailingActions: (@Composable () -> Unit)? = null
) {
    val metrics = LocalLayoutMetrics.current
    val hasArtwork = !artworkUrl.isNullOrBlank()

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(264.dp)
            .clipToBounds()
            .background(IvidsColorTokens.ObsidianStage)
    ) {
        BlurredArtworkBackdrop(
            artworkUrl = artworkUrl,
            tintColor = null,
            scrimAlpha = 0.42f,
            fallbackColor = IvidsColorTokens.ObsidianStage,
            modifier = Modifier.fillMaxSize()
        )

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0.00f to IvidsColorTokens.ObsidianStage.copy(alpha = 0.18f),
                        0.58f to IvidsColorTokens.ObsidianStage.copy(alpha = 0.62f),
                        1.00f to IvidsColorTokens.ObsidianStage
                    )
                )
        )

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.horizontalGradient(
                        0.00f to IvidsColorTokens.ObsidianStage.copy(alpha = 0.90f),
                        0.55f to IvidsColorTokens.ObsidianStage.copy(alpha = 0.56f),
                        1.00f to IvidsColorTokens.ObsidianStage.copy(alpha = 0.28f)
                    )
                )
        )

        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(
                    start = metrics.screenHorizontalPadding,
                    end = metrics.screenHorizontalPadding + metrics.tvOverscanHorizontal,
                    top = 48.dp + metrics.tvOverscanVertical,
                    bottom = 22.dp
                ),
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(28.dp)
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.headlineLarge.copy(
                        fontSize = 30.sp,
                        lineHeight = 36.sp,
                        fontWeight = FontWeight.Bold
                    ),
                    color = IvidsColorTokens.ChalkInk,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )

                if (subtitle.isNotBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodyLarge,
                        color = IvidsColorTokens.SlateMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Spacer(modifier = Modifier.height(6.dp))

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    IvidsPrimaryButton(
                        onClick = onPrimaryAction,
                        contentPadding = PaddingValues(horizontal = 24.dp, vertical = 12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PlayArrow,
                            contentDescription = null,
                            tint = IvidsColorTokens.ObsidianStage,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = primaryActionLabel,
                            style = MaterialTheme.typography.labelLarge,
                            color = IvidsColorTokens.ObsidianStage,
                            maxLines = 1
                        )
                    }

                    if (!secondaryActionLabel.isNullOrBlank() && onSecondaryAction != null) {
                        IvidsTonalPill(
                            onClick = onSecondaryAction,
                            baseColor = IvidsColorTokens.GlassSurface.copy(alpha = 0.88f),
                            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.QueueMusic,
                                contentDescription = null,
                                tint = IvidsColorTokens.ChalkInk,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = secondaryActionLabel,
                                style = MaterialTheme.typography.labelLarge,
                                color = IvidsColorTokens.ChalkInk,
                                maxLines = 1
                            )
                        }
                    }

                    trailingActions?.invoke()
                }
            }

            if (hasArtwork) {
                Box(
                    modifier = Modifier
                        .size(164.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(IvidsColorTokens.GlassSurface),
                    contentAlignment = Alignment.Center
                ) {
                    IvidsArtworkImage(
                        artworkUrl = artworkUrl,
                        contentDescription = title,
                        loaderSize = 36.dp,
                        fallbackIconSize = 48.dp,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        }
    }
}

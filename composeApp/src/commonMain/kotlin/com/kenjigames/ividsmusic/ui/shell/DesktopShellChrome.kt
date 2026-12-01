package com.kenjigames.ividsmusic.ui.shell

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.clickable
import coil3.compose.AsyncImage
import com.kenjigames.ividsmusic.domain.model.Playlist
import com.kenjigames.ividsmusic.resources.Res
import com.kenjigames.ividsmusic.resources.ic_ivids_brand
import com.kenjigames.ividsmusic.ui.components.IvidsHoverStyle
import com.kenjigames.ividsmusic.ui.components.IvidsIconButton
import com.kenjigames.ividsmusic.ui.components.ividsHoverZoom
import com.kenjigames.ividsmusic.ui.components.ividsPressRipple
import com.kenjigames.ividsmusic.ui.components.rememberDelayedOnClick
import com.kenjigames.ividsmusic.ui.i18n.LocalStrings
import com.kenjigames.ividsmusic.ui.navigation.AppRoute
import com.kenjigames.ividsmusic.ui.theme.IvidsColorTokens
import com.kenjigames.ividsmusic.ui.theme.IvidsLayoutMetrics
import com.kenjigames.ividsmusic.ui.theme.IvidsTextStyles
import com.kenjigames.ividsmusic.ui.theme.LocalLayoutMetrics
import com.kenjigames.ividsmusic.ui.theme.tvFocusable
import org.jetbrains.compose.resources.painterResource

/**
 * Pure neutral dark borderless sidebar navigation rail rendered on Desktop (`>= 600dp`) and Android TV,
 * including a scrollable Spotify-style playlists section when expanded.
 */
@Composable
internal fun SidebarNavigationRail(
    currentRoute: AppRoute,
    expanded: Boolean,
    isTv: Boolean,
    onSelectRoute: (AppRoute) -> Unit,
    playlists: List<Playlist> = emptyList(),
    likedCount: Int = 0,
    onOpenLikedSongs: () -> Unit = {},
    onOpenPlaylist: (Long) -> Unit = {},
    onCreatePlaylist: () -> Unit = {}
) {
    val strings = LocalStrings.current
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
            NavEntry(AppRoute.Settings, "settings", Icons.Rounded.Settings) { it is AppRoute.Settings || it is AppRoute.SettingsDetail }
        )
    }

    Box(
        modifier = Modifier
            .fillMaxHeight()
            .width(if (expanded) 236.dp else 78.dp)
            .clipToBounds()
            .background(IvidsColorTokens.AbyssRail)
    ) {
        Column(
            modifier = Modifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Image(
                    painter = painterResource(Res.drawable.ic_ivids_brand),
                    contentDescription = "IVIDS Music",
                    modifier = Modifier.size(32.dp).clip(RoundedCornerShape(8.dp))
                )
                if (expanded) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Text(
                            text = "IVIDS",
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.ExtraBold),
                            color = IvidsColorTokens.PrimaryCyan
                        )
                        Text(
                            text = if (isTv) "TV" else "MUSIC",
                            style = MaterialTheme.typography.titleSmall,
                            color = IvidsColorTokens.ChalkInk
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            primaryEntries.forEach { entry ->
                SidebarNavButton(
                    label = strings[entry.labelKey],
                    icon = entry.icon,
                    selected = entry.matcher(currentRoute),
                    expanded = expanded,
                    onClick = { onSelectRoute(entry.route) }
                )
            }

            HorizontalDivider(
                color = IvidsColorTokens.HairlineSubtle,
                modifier = Modifier.padding(vertical = 12.dp, horizontal = 8.dp)
            )

            utilityEntries.forEach { entry ->
                SidebarNavButton(
                    label = strings[entry.labelKey],
                    icon = entry.icon,
                    selected = entry.matcher(currentRoute),
                    expanded = expanded,
                    onClick = { onSelectRoute(entry.route) }
                )
            }

            if (expanded && !isTv) {
                HorizontalDivider(
                    color = IvidsColorTokens.HairlineSubtle,
                    modifier = Modifier.padding(vertical = 10.dp, horizontal = 8.dp)
                )
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 2.dp),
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
                LazyColumn(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    item(key = "sidebar_liked_songs") {
                        SidebarPlaylistRow(
                            title = strings["liked_songs"],
                            subtitle = if (likedCount == 1) strings["track_singular"] else strings.format("tracks_count", "count" to likedCount.toString()),
                            artworkUrl = null,
                            isLikedPin = true,
                            selected = currentRoute is AppRoute.Library,
                            onClick = onOpenLikedSongs
                        )
                    }
                    items(playlists, key = { "sidebar_pl_${it.id}" }) { pl ->
                        SidebarPlaylistRow(
                            title = pl.title,
                            subtitle = if (pl.tracks.size == 1) strings["track_singular"] else strings.format("tracks_count", "count" to pl.tracks.size.toString()),
                            artworkUrl = pl.tracks.firstOrNull()?.coverUrl,
                            isLikedPin = false,
                            selected = currentRoute is AppRoute.PlaylistDetail && currentRoute.playlistId == pl.id,
                            onClick = { onOpenPlaylist(pl.id) }
                        )
                    }
                }
            }
        }
    }
}

/**
 * Compact borderless Spotify-style playlist or Liked Songs item inside [SidebarNavigationRail].
 */
@Composable
private fun SidebarPlaylistRow(
    title: String,
    subtitle: String,
    artworkUrl: String?,
    isLikedPin: Boolean,
    selected: Boolean,
    onClick: () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isHovered by interactionSource.collectIsHoveredAsState()
    val hoverStyle = if (selected) IvidsHoverStyle.PRIMARY_ACCENT else IvidsHoverStyle.NEUTRAL
    val delayedClick = rememberDelayedOnClick(delayMs = 80L, onClick = onClick)

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .pointerHoverIcon(PointerIcon.Hand)
            .hoverable(interactionSource)
            .tvFocusable(shape = RoundedCornerShape(10.dp))
            .clickable(
                interactionSource = interactionSource,
                indication = ividsPressRipple(hoverStyle),
                onClick = delayedClick
            ),
        shape = RoundedCornerShape(10.dp),
        color = if (selected) IvidsColorTokens.PrimaryCyan.copy(alpha = 0.14f) else Color.Transparent
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .ividsHoverZoom(hovered = isHovered, shape = RoundedCornerShape(10.dp), style = hoverStyle)
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(RoundedCornerShape(7.dp))
                    .background(
                        if (isLikedPin) IvidsColorTokens.DangerCoral.copy(alpha = 0.18f) else IvidsColorTokens.GlassSurface
                    ),
                contentAlignment = Alignment.Center
            ) {
                when {
                    isLikedPin -> Icon(
                        imageVector = Icons.Rounded.Favorite,
                        contentDescription = null,
                        tint = IvidsColorTokens.DangerCoral,
                        modifier = Modifier.size(16.dp)
                    )
                    !artworkUrl.isNullOrBlank() -> AsyncImage(
                        model = artworkUrl,
                        contentDescription = title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                    else -> Icon(
                        imageVector = Icons.Rounded.MusicNote,
                        contentDescription = null,
                        tint = IvidsColorTokens.SlateMuted,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelLarge,
                    color = if (selected) IvidsColorTokens.PrimaryCyan else IvidsColorTokens.ChalkInk,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = IvidsColorTokens.SlateMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/**
 * Single borderless navigation pill inside [SidebarNavigationRail] giving only [selected] items the
 * cyan accent while hovered inactive items animate smoothly to neutral tonal fill.
 */
@Composable
private fun SidebarNavButton(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    expanded: Boolean,
    onClick: () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isHovered by interactionSource.collectIsHoveredAsState()

    val bgColor by animateColorAsState(
        targetValue = if (selected) IvidsColorTokens.PrimaryCyan.copy(alpha = 0.16f) else Color.Transparent,
        animationSpec = tween(150, easing = FastOutSlowInEasing),
        label = "NavButtonBg"
    )
    val iconColor by animateColorAsState(
        targetValue = when {
            selected -> IvidsColorTokens.PrimaryCyan
            isHovered -> IvidsColorTokens.ChalkInk
            else -> IvidsColorTokens.SlateMuted
        },
        animationSpec = tween(150, easing = FastOutSlowInEasing),
        label = "NavButtonIcon"
    )
    val textColor by animateColorAsState(
        targetValue = when {
            selected || isHovered -> IvidsColorTokens.ChalkInk
            else -> IvidsColorTokens.SlateMuted
        },
        animationSpec = tween(150, easing = FastOutSlowInEasing),
        label = "NavButtonText"
    )

    val navHoverStyle = if (selected) IvidsHoverStyle.PRIMARY_ACCENT else IvidsHoverStyle.NEUTRAL
    val delayedClick = rememberDelayedOnClick(delayMs = 80L, onClick = onClick)

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .height(44.dp)
            .clip(RoundedCornerShape(10.dp))
            .pointerHoverIcon(PointerIcon.Hand)
            .tvFocusable(shape = RoundedCornerShape(10.dp))
            .hoverable(interactionSource)
            .clickable(
                interactionSource = interactionSource,
                indication = ividsPressRipple(navHoverStyle),
                onClick = delayedClick
            ),
        shape = RoundedCornerShape(10.dp),
        color = bgColor
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .ividsHoverZoom(
                    hovered = isHovered,
                    shape = RoundedCornerShape(10.dp),
                    style = navHoverStyle
                )
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = if (expanded) Arrangement.Start else Arrangement.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = iconColor,
                modifier = Modifier.size(21.dp)
            )
            if (expanded) {
                Spacer(modifier = Modifier.width(12.dp))
                Text(
                    text = label,
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                    ),
                    color = textColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

/**
 * Frameless Desktop & TV header anchoring back navigation on the far left, keeping the 440dp
 * search pill centered, and placing the profile shortcut on the far right.
 */
@Composable
internal fun DesktopTopBar(
    canNavigateBack: Boolean,
    searchFocusTrigger: Int,
    syncedQuery: String = "",
    onSearchQueryChange: (String) -> Unit = {},
    onBack: () -> Unit,
    onSearchSubmit: (String) -> Unit,
    onOpenProfile: () -> Unit
) {
    val strings = LocalStrings.current
    var query by remember { mutableStateOf(syncedQuery) }
    var searchFocused by remember { mutableStateOf(false) }
    val searchFocusRequester = remember { FocusRequester() }

    LaunchedEffect(syncedQuery) {
        if (syncedQuery != query) {
            query = syncedQuery
        }
    }

    LaunchedEffect(searchFocusTrigger) {
        if (searchFocusTrigger > 0) {
            runCatching { searchFocusRequester.requestFocus() }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(68.dp)
            .padding(horizontal = 24.dp)
    ) {
        if (canNavigateBack) {
            IvidsIconButton(
                onClick = onBack,
                size = 38.dp,
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .background(IvidsColorTokens.RecessedTrough, CircleShape)
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = strings["back"],
                    tint = IvidsColorTokens.ChalkInk,
                    modifier = Modifier.size(20.dp)
                )
            }
        }

        Box(
            modifier = Modifier
                .align(Alignment.Center)
                .fillMaxWidth()
                .padding(horizontal = 52.dp),
            contentAlignment = Alignment.Center
        ) {
            val pillColor by animateColorAsState(
                targetValue = if (searchFocused) IvidsColorTokens.GlassSurface else IvidsColorTokens.RecessedTrough,
                animationSpec = tween(160),
                label = "SearchPillColor"
            )

            Surface(
                shape = CircleShape,
                color = pillColor,
                modifier = Modifier
                    .widthIn(min = 240.dp, max = 440.dp)
                    .fillMaxWidth()
                    .height(42.dp)
                    .tvFocusable(shape = CircleShape)
            ) {
                Row(
                    modifier = Modifier.fillMaxSize().padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = null,
                        tint = if (searchFocused) IvidsColorTokens.ChalkInk else IvidsColorTokens.SlateMuted,
                        modifier = Modifier.size(18.dp)
                    )
                    Box(
                        modifier = Modifier.weight(1f),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        if (query.isEmpty()) {
                            Text(
                                text = strings["search_placeholder"],
                                style = MaterialTheme.typography.bodyMedium,
                                color = IvidsColorTokens.SlateMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        BasicTextField(
                            value = query,
                            onValueChange = {
                                query = it
                                onSearchQueryChange(it)
                            },
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodyMedium.copy(color = IvidsColorTokens.ChalkInk),
                            cursorBrush = SolidColor(IvidsColorTokens.ChalkInk),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(onSearch = {
                                if (query.isNotBlank()) onSearchSubmit(query.trim())
                            }),
                            modifier = Modifier
                                .fillMaxWidth()
                                .focusRequester(searchFocusRequester)
                                .onFocusChanged { searchFocused = it.isFocused }
                        )
                    }
                    if (query.isNotEmpty()) {
                        IconButton(
                            onClick = {
                                query = ""
                                onSearchQueryChange("")
                            },
                            modifier = Modifier.size(24.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = strings["close"],
                                tint = IvidsColorTokens.SlateMuted,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    } else {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = Color(0x12FFFFFF)
                        ) {
                            Text(
                                text = "Ctrl+K",
                                style = IvidsTextStyles.tabularBadge(),
                                color = IvidsColorTokens.SlateMuted,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
            }
        }

        val profileHoverSource = remember { MutableInteractionSource() }
        val profileHovered by profileHoverSource.collectIsHoveredAsState()
        Surface(
            onClick = onOpenProfile,
            shape = CircleShape,
            color = IvidsColorTokens.GlassSurface,
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .size(40.dp)
                .pointerHoverIcon(PointerIcon.Hand)
                .hoverable(profileHoverSource)
                .tvFocusable(shape = CircleShape)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .ividsHoverZoom(hovered = profileHovered, shape = CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Person,
                    contentDescription = strings["you"],
                    tint = IvidsColorTokens.ChalkInk,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

/**
 * Right-hand docked drawer hosting Desktop subpages (`SettingsDetail`, `AlbumDetail`, `ArtistDetail`,
 * `SongDetail`, `PlaylistDetail`) with immediate inline Back, Expand-to-full-view, and Close buttons.
 */
@Composable
internal fun DesktopSubpageSideSheet(
    sheetWidth: androidx.compose.ui.unit.Dp,
    onBack: () -> Unit,
    onExpand: () -> Unit,
    onClose: () -> Unit,
    content: @Composable () -> Unit
) {
    val strings = LocalStrings.current
    val sideSheetMetrics = remember {
        IvidsLayoutMetrics(
            isCompactMobile = true,
            screenHorizontalPadding = 16.dp,
            contentBottomClearance = 24.dp,
            cardWidth = 148.dp,
            showTouchPlayFab = false
        )
    }

    Row(
        modifier = Modifier
            .fillMaxHeight()
            .width(sheetWidth)
            .background(IvidsColorTokens.ObsidianStage)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {}
            )
    ) {
        VerticalDivider(thickness = 1.dp, color = IvidsColorTokens.HairlineSubtle)
        Column(modifier = Modifier.weight(1f).fillMaxHeight()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(60.dp)
                    .padding(horizontal = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IvidsIconButton(onClick = onBack, size = 40.dp) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = strings["back"],
                        tint = IvidsColorTokens.ChalkInk,
                        modifier = Modifier.size(21.dp)
                    )
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IvidsIconButton(onClick = onExpand, size = 40.dp) {
                        IvidsExpandChevronsIcon(
                            expanded = false,
                            tint = IvidsColorTokens.ChalkInk,
                            contentDescription = strings["expand"],
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    IvidsIconButton(onClick = onClose, size = 40.dp) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = strings["close"],
                            tint = IvidsColorTokens.ChalkInk,
                            modifier = Modifier.size(21.dp)
                        )
                    }
                }
            }
            HorizontalDivider(thickness = 1.dp, color = IvidsColorTokens.HairlineSubtle)
            Box(modifier = Modifier.weight(1f).fillMaxWidth().clipToBounds()) {
                CompositionLocalProvider(LocalLayoutMetrics provides sideSheetMetrics) {
                    content()
                }
            }
        }
    }
}

/**
 * Floating top-right pill bar displayed when a Desktop subpage is expanded to full width,
 * allowing one-click collapse back into [DesktopSubpageSideSheet] or full dismissal.
 */
@Composable
internal fun DesktopExpandedSubpageBar(
    onCollapse: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val strings = LocalStrings.current
    Surface(
        shape = CircleShape,
        color = IvidsColorTokens.VinylSurface.copy(alpha = 0.92f),
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IvidsIconButton(onClick = onCollapse, size = 40.dp) {
                IvidsExpandChevronsIcon(
                    expanded = true,
                    tint = IvidsColorTokens.ChalkInk,
                    contentDescription = strings["collapse"],
                    modifier = Modifier.size(20.dp)
                )
            }
            IvidsIconButton(onClick = onClose, size = 40.dp) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = strings["close"],
                    tint = IvidsColorTokens.ChalkInk,
                    modifier = Modifier.size(21.dp)
                )
            }
        }
    }
}

/**
 * Draws two pure 90-degree corner chevrons pointing outward when collapsed ([expanded] = false)
 * and inward when expanded ([expanded] = true).
 */
@Composable
internal fun IvidsExpandChevronsIcon(
    expanded: Boolean,
    tint: Color,
    contentDescription: String,
    modifier: Modifier = Modifier
) {
    Canvas(
        modifier = modifier.semantics {
            this.contentDescription = contentDescription
        }
    ) {
        val w = size.width
        val h = size.height
        val stroke = Stroke(
            width = (size.minDimension * 0.11f).coerceAtLeast(1.8.dp.toPx()),
            cap = StrokeCap.Round,
            join = StrokeJoin.Round
        )
        val path = Path().apply {
            if (expanded) {
                moveTo(w * 0.56f, h * 0.14f)
                lineTo(w * 0.56f, h * 0.44f)
                lineTo(w * 0.86f, h * 0.44f)
                moveTo(w * 0.14f, h * 0.56f)
                lineTo(w * 0.44f, h * 0.56f)
                lineTo(w * 0.44f, h * 0.86f)
            } else {
                moveTo(w * 0.48f, h * 0.16f)
                lineTo(w * 0.84f, h * 0.16f)
                lineTo(w * 0.84f, h * 0.52f)
                moveTo(w * 0.16f, h * 0.48f)
                lineTo(w * 0.16f, h * 0.84f)
                lineTo(w * 0.52f, h * 0.84f)
            }
        }
        drawPath(path = path, color = tint, style = stroke)
    }
}

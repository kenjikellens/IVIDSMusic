package com.kenjigames.ividsmusic.ui.screens.search

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kenjigames.ividsmusic.domain.model.Album
import com.kenjigames.ividsmusic.domain.model.Artist
import com.kenjigames.ividsmusic.domain.model.Playlist
import com.kenjigames.ividsmusic.domain.model.SearchFilterType
import com.kenjigames.ividsmusic.domain.model.Track
import com.kenjigames.ividsmusic.domain.port.LibraryRepository
import com.kenjigames.ividsmusic.ui.components.CardContextMenuAction
import com.kenjigames.ividsmusic.ui.components.FramedScreenContainer
import com.kenjigames.ividsmusic.ui.components.IvidsHoverStyle
import com.kenjigames.ividsmusic.ui.components.IvidsPlayCircleButton
import com.kenjigames.ividsmusic.ui.components.IvidsSegmentChip
import com.kenjigames.ividsmusic.ui.components.IvidsSegmentedBar
import com.kenjigames.ividsmusic.ui.components.IvidsSwitch
import com.kenjigames.ividsmusic.ui.components.IvidsTonalPill
import com.kenjigames.ividsmusic.ui.components.IvidsVinylLoadingBox
import com.kenjigames.ividsmusic.ui.components.MediaArtworkBox
import com.kenjigames.ividsmusic.ui.components.MusicCard
import com.kenjigames.ividsmusic.ui.components.ToastController
import com.kenjigames.ividsmusic.ui.components.TrackActionsFactory
import com.kenjigames.ividsmusic.ui.components.TrackDisplayStyle
import com.kenjigames.ividsmusic.ui.components.TrackItem
import com.kenjigames.ividsmusic.ui.components.TrackItemState
import com.kenjigames.ividsmusic.ui.components.ividsHoverZoom
import com.kenjigames.ividsmusic.ui.components.ividsPressRipple
import com.kenjigames.ividsmusic.ui.components.ividsSearchFieldColors
import com.kenjigames.ividsmusic.ui.components.ividsTouchFeedback
import com.kenjigames.ividsmusic.ui.components.rememberTrackActionsFactory
import com.kenjigames.ividsmusic.ui.components.rememberTrackPlaylistModalState
import com.kenjigames.ividsmusic.ui.i18n.LocalStrings
import com.kenjigames.ividsmusic.ui.player.PlayerUiState
import com.kenjigames.ividsmusic.ui.player.PlayerViewModel
import com.kenjigames.ividsmusic.ui.theme.IvidsColorTokens
import com.kenjigames.ividsmusic.ui.theme.IvidsTextStyles
import com.kenjigames.ividsmusic.ui.theme.LocalLayoutMetrics
import com.kenjigames.ividsmusic.ui.theme.ividsContentHorizontalPadding
import com.kenjigames.ividsmusic.ui.theme.ividsListScreenPadding
import com.kenjigames.ividsmusic.ui.theme.tvFocusable

/** Best-match entity resolved for the desktop Top Result hero card. */
private sealed interface TopSearchMatch {
    data class ArtistMatch(val artist: Artist) : TopSearchMatch
    data class SongMatch(val track: Track) : TopSearchMatch
    data class AlbumMatch(val album: Album) : TopSearchMatch
}

/**
 * Renders the Search & Discovery screen with unified header search on Desktop, inline search input
 * on Mobile, consistent text filter pills, balanced genre tiles, and a Top Result hero split.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SearchScreen(
    initialQuery: String,
    viewModel: SearchViewModel,
    playerState: PlayerUiState,
    playerViewModel: PlayerViewModel,
    playlists: List<Playlist>,
    likedIds: Set<String>,
    downloadedIds: Set<String>,
    libraryRepository: LibraryRepository,
    toastController: ToastController,
    onOpenArtist: (String, String) -> Unit,
    onOpenAlbum: (String) -> Unit,
    onOpenSongDetail: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val state by viewModel.uiState.collectAsState()
    val strings = LocalStrings.current
    val metrics = LocalLayoutMetrics.current
    val gutter = ividsContentHorizontalPadding()
    var showYearPanel by remember { mutableStateOf(false) }
    val playlistModal = rememberTrackPlaylistModalState(playlists, libraryRepository, toastController)
    val trackActions = rememberTrackActionsFactory(
        playerViewModel = playerViewModel,
        playlistModal = playlistModal,
        onOpenSongDetail = onOpenSongDetail,
        onOpenArtist = onOpenArtist
    )

    LaunchedEffect(initialQuery) {
        if (initialQuery.isNotBlank() && initialQuery != state.query) {
            viewModel.submitQuery(initialQuery)
        }
    }

    LaunchedEffect(Unit) {
        viewModel.loadDiscoveryIfNeeded()
    }

    FramedScreenContainer(
        maxWidth = 1360.dp,
        modifier = modifier.fillMaxSize()
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = ividsListScreenPadding(top = if (metrics.isCompactMobile) 18.dp else 12.dp),
            verticalArrangement = Arrangement.spacedBy(22.dp)
        ) {
            item(key = "search_controls") {
                SearchControlsHeader(
                    state = state,
                    isCompactMobile = metrics.isCompactMobile,
                    showYearPanel = showYearPanel,
                    gutter = gutter,
                    onQueryChange = viewModel::onQueryChanged,
                    onSubmitQuery = viewModel::submitQuery,
                    onSelectFilter = viewModel::setFilterType,
                    onToggleYearPanel = { showYearPanel = !showYearPanel },
                    onYearFilterEnabledChange = viewModel::setYearFilterEnabled,
                    onYearRangeChange = viewModel::setYearRange
                )
            }

            if (state.query.isBlank()) {
                if (state.recentSearches.isNotEmpty()) {
                    item(key = "recent_searches") {
                        RecentSearchesSection(
                            recentSearches = state.recentSearches,
                            gutter = gutter,
                            onSelectRecent = viewModel::submitQuery,
                            onRemoveRecent = viewModel::removeRecentSearch,
                            onClearRecent = viewModel::clearRecentSearches
                        )
                    }
                }
                val discoveryEmpty = state.trendingTracks.isEmpty() &&
                    state.discoveryAlbums.isEmpty() &&
                    state.discoveryArtists.isEmpty()

                if (state.isDiscoveryLoading && discoveryEmpty) {
                    item(key = "discovery_loading") {
                        IvidsVinylLoadingBox(
                            label = strings["loading"],
                            modifier = Modifier.padding(horizontal = gutter)
                        )
                    }
                } else {
                    when (state.filterType) {
                        SearchFilterType.ALL -> {
                            if (state.discoveryAlbums.isNotEmpty()) {
                                searchAlbumsShelf(
                                    key = "discovery_albums_shelf",
                                    title = strings["top_albums_header"],
                                    albums = state.discoveryAlbums,
                                    showSeeAll = true,
                                    gutter = gutter,
                                    onSeeAll = { viewModel.setFilterType(SearchFilterType.ALBUM) },
                                    onOpenAlbum = onOpenAlbum,
                                    onOpenArtist = onOpenArtist
                                )
                            }
                            if (state.trendingTracks.isNotEmpty()) {
                                val popularTen = state.trendingTracks.take(10)
                                searchSongsListOrGrid(
                                    keyPrefix = "disc_song",
                                    title = strings["trending_now"],
                                    tracks = popularTen,
                                    queueTracks = state.trendingTracks,
                                    asGrid = state.songsViewAsGrid,
                                    isCompactMobile = metrics.isCompactMobile,
                                    playerState = playerState,
                                    likedIds = likedIds,
                                    downloadedIds = downloadedIds,
                                    trackActions = trackActions,
                                    gutter = gutter,
                                    onToggleViewMode = viewModel::setSongsViewAsGrid,
                                    showDiscoverMore = state.trendingTracks.size > 10,
                                    onDiscoverMore = { viewModel.setFilterType(SearchFilterType.SONG) }
                                )
                            }
                            if (state.discoveryArtists.isNotEmpty()) {
                                searchArtistsShelf(
                                    key = "discovery_artists_shelf",
                                    title = strings["top_artists_header"],
                                    artists = state.discoveryArtists,
                                    showSeeAll = true,
                                    gutter = gutter,
                                    onSeeAll = { viewModel.setFilterType(SearchFilterType.ARTIST) },
                                    onOpenArtist = onOpenArtist
                                )
                            }
                        }
                        SearchFilterType.ALBUM -> if (state.discoveryAlbums.isNotEmpty()) {
                            searchAlbumsGrid(
                                keyPrefix = "disc_alg",
                                title = strings["top_albums_header"],
                                albums = state.discoveryAlbums,
                                isCompactMobile = metrics.isCompactMobile,
                                gutter = gutter,
                                onOpenAlbum = onOpenAlbum,
                                onOpenArtist = onOpenArtist
                            )
                        }
                        SearchFilterType.SONG -> if (state.trendingTracks.isNotEmpty()) {
                            searchSongsListOrGrid(
                                keyPrefix = "disc_all_song",
                                title = strings["trending_now"],
                                tracks = state.trendingTracks,
                                queueTracks = state.trendingTracks,
                                asGrid = state.songsViewAsGrid,
                                isCompactMobile = metrics.isCompactMobile,
                                playerState = playerState,
                                likedIds = likedIds,
                                downloadedIds = downloadedIds,
                                trackActions = trackActions,
                                gutter = gutter,
                                onToggleViewMode = viewModel::setSongsViewAsGrid,
                                showDiscoverMore = false,
                                onDiscoverMore = {}
                            )
                        }
                        SearchFilterType.ARTIST -> if (state.discoveryArtists.isNotEmpty()) {
                            searchArtistsGrid(
                                keyPrefix = "disc_ag",
                                title = strings["top_artists_header"],
                                artists = state.discoveryArtists,
                                isCompactMobile = metrics.isCompactMobile,
                                gutter = gutter,
                                onOpenArtist = onOpenArtist
                            )
                        }
                    }
                }
            } else if (state.isLoading) {
                item(key = "search_loading") {
                    IvidsVinylLoadingBox(
                        label = strings["loading"],
                        modifier = Modifier.padding(horizontal = gutter)
                    )
                }
            } else {
                if (state.errorMessage != null) {
                    item(key = "search_error") {
                        Text(
                            text = state.errorMessage.orEmpty(),
                            color = IvidsColorTokens.DangerCoral,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(horizontal = gutter)
                        )
                    }
                } else if (state.artists.isEmpty() && state.songs.isEmpty() && state.albums.isEmpty()) {
                    item(key = "search_empty") {
                        SearchEmptyResultsCard(
                            hasActiveFilters = state.yearFilterEnabled || state.filterType != SearchFilterType.ALL,
                            gutter = gutter,
                            onClearFilters = {
                                viewModel.setFilterType(SearchFilterType.ALL)
                                viewModel.setYearFilterEnabled(false)
                            }
                        )
                    }
                }

                val showDesktopSplit = !metrics.isCompactMobile &&
                    state.filterType == SearchFilterType.ALL &&
                    (state.artists.isNotEmpty() || state.songs.isNotEmpty() || state.albums.isNotEmpty())

                if (showDesktopSplit) {
                    item(key = "desktop_top_split") {
                        SearchTopSplitSection(
                            state = state,
                            playerState = playerState,
                            playerViewModel = playerViewModel,
                            likedIds = likedIds,
                            downloadedIds = downloadedIds,
                            trackActions = trackActions,
                            gutter = gutter,
                            onOpenArtist = onOpenArtist,
                            onOpenAlbum = onOpenAlbum,
                            onSeeAllSongs = { viewModel.setFilterType(SearchFilterType.SONG) }
                        )
                    }
                }

                if (state.artists.isNotEmpty()) {
                    if (state.filterType == SearchFilterType.ARTIST) {
                        val columns = if (metrics.isCompactMobile) 2 else 5
                        item(key = "artists_grid_header") {
                            SearchSectionHeader(
                                title = strings["artists"],
                                showSeeAll = false,
                                gutter = gutter,
                                onSeeAll = {}
                            )
                        }
                        items(state.artists.chunked(columns), key = { row -> "ag_${row.first().id}" }) { rowArtists ->
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = gutter),
                                horizontalArrangement = Arrangement.spacedBy(14.dp)
                            ) {
                                rowArtists.forEach { artist ->
                                    MusicCard(
                                        title = artist.name,
                                        subtitle = strings["artists"],
                                        artworkUrl = artist.coverUrl,
                                        isCircular = true,
                                        onClick = { onOpenArtist(artist.id, artist.name) },
                                        contextMenuItems = listOf(
                                            CardContextMenuAction(strings["view_artist"]) { onOpenArtist(artist.id, artist.name) }
                                        ),
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                                repeat(columns - rowArtists.size) {
                                    Spacer(modifier = Modifier.weight(1f))
                                }
                            }
                        }
                    } else {
                        item(key = "artists_section") {
                            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                SearchSectionHeader(
                                    title = strings["artists"],
                                    showSeeAll = state.filterType == SearchFilterType.ALL,
                                    gutter = gutter,
                                    onSeeAll = { viewModel.setFilterType(SearchFilterType.ARTIST) }
                                )
                                LazyRow(
                                    contentPadding = PaddingValues(horizontal = gutter),
                                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                                ) {
                                    items(state.artists, key = { "sa_${it.id}" }) { artist ->
                                        MusicCard(
                                            title = artist.name,
                                            subtitle = strings["artists"],
                                            artworkUrl = artist.coverUrl,
                                            isCircular = true,
                                            onClick = { onOpenArtist(artist.id, artist.name) },
                                            contextMenuItems = listOf(
                                                CardContextMenuAction(strings["view_artist"]) { onOpenArtist(artist.id, artist.name) }
                                            )
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                if (state.albums.isNotEmpty()) {
                    if (state.filterType == SearchFilterType.ALBUM) {
                        val columns = if (metrics.isCompactMobile) 2 else 5
                        item(key = "albums_grid_header") {
                            SearchSectionHeader(
                                title = strings["albums"],
                                showSeeAll = false,
                                gutter = gutter,
                                onSeeAll = {}
                            )
                        }
                        items(state.albums.chunked(columns), key = { row -> "alg_${row.first().id}" }) { rowAlbums ->
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = gutter),
                                horizontalArrangement = Arrangement.spacedBy(14.dp)
                            ) {
                                rowAlbums.forEach { album ->
                                    MusicCard(
                                        title = album.title,
                                        subtitle = album.artist,
                                        artworkUrl = album.coverUrl,
                                        badgeText = album.releaseYear?.toString(),
                                        onClick = { onOpenAlbum(album.id) },
                                        contextMenuItems = listOf(
                                            CardContextMenuAction(strings["view_artist"]) { onOpenArtist(album.artistId, album.artist) }
                                        ),
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                                repeat(columns - rowAlbums.size) {
                                    Spacer(modifier = Modifier.weight(1f))
                                }
                            }
                        }
                    } else {
                        item(key = "albums_section") {
                            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                SearchSectionHeader(
                                    title = strings["albums"],
                                    showSeeAll = state.filterType == SearchFilterType.ALL,
                                    gutter = gutter,
                                    onSeeAll = { viewModel.setFilterType(SearchFilterType.ALBUM) }
                                )
                                LazyRow(
                                    contentPadding = PaddingValues(horizontal = gutter),
                                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                                ) {
                                    items(state.albums, key = { "sal_${it.id}" }) { album ->
                                        MusicCard(
                                            title = album.title,
                                            subtitle = album.artist,
                                            artworkUrl = album.coverUrl,
                                            badgeText = album.releaseYear?.toString(),
                                            onClick = { onOpenAlbum(album.id) },
                                            contextMenuItems = listOf(
                                                CardContextMenuAction(strings["view_artist"]) { onOpenArtist(album.artistId, album.artist) }
                                            )
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                val remainingSongs = if (showDesktopSplit) state.songs.drop(4) else state.songs
                if (remainingSongs.isNotEmpty()) {
                    item(key = "songs_header") {
                        SearchSectionHeader(
                            title = strings["songs"],
                            showSeeAll = state.filterType == SearchFilterType.ALL && !showDesktopSplit,
                            gutter = gutter,
                            onSeeAll = { viewModel.setFilterType(SearchFilterType.SONG) }
                        )
                    }
                    items(remainingSongs, key = { "ss_${it.id}" }) { track ->
                        TrackItem(
                            state = TrackItemState(
                                track = track,
                                isCurrentlyPlaying = playerState.currentTrack?.id == track.id,
                                isLiked = track.id in likedIds || track.isLiked,
                                isDownloaded = track.id in downloadedIds || track.isDownloaded
                            ),
                            style = TrackDisplayStyle.LIST,
                            actions = trackActions.forTrack(track, state.songs)
                        )
                    }
                }

                if (state.canLoadMore) {
                    item(key = "load_more") {
                        Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                            IvidsTonalPill(
                                onClick = { if (!state.isLoadingMore) viewModel.loadMore() },
                                baseColor = IvidsColorTokens.GlassSurface,
                                hoverColor = IvidsColorTokens.GlassHover,
                                contentPadding = PaddingValues(horizontal = 24.dp, vertical = 12.dp)
                            ) {
                                Text(
                                    text = if (state.isLoadingMore) strings["loading"] else strings["load_more"],
                                    style = MaterialTheme.typography.labelLarge,
                                    color = IvidsColorTokens.ChalkInk
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Renders the search input (on Mobile only, since Desktop uses [DesktopTopBar]), unified text
 * filter pills including the Release Year pill, and the collapsible year range panel.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SearchControlsHeader(
    state: SearchUiState,
    isCompactMobile: Boolean,
    showYearPanel: Boolean,
    gutter: androidx.compose.ui.unit.Dp,
    onQueryChange: (String) -> Unit,
    onSubmitQuery: (String) -> Unit,
    onSelectFilter: (SearchFilterType) -> Unit,
    onToggleYearPanel: () -> Unit,
    onYearFilterEnabledChange: (Boolean) -> Unit,
    onYearRangeChange: (ClosedFloatingPointRange<Float>) -> Unit
) {
    val strings = LocalStrings.current
    Column(
        modifier = Modifier.padding(horizontal = gutter),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        if (isCompactMobile) {
            OutlinedTextField(
                value = state.query,
                onValueChange = onQueryChange,
                placeholder = { Text(strings["search_placeholder"], color = IvidsColorTokens.SlateMuted) },
                leadingIcon = { Icon(Icons.Rounded.Search, null, tint = IvidsColorTokens.SlateMuted) },
                trailingIcon = {
                    if (state.query.isNotEmpty()) {
                        IconButton(
                            onClick = { onQueryChange("") },
                            modifier = Modifier.pointerHoverIcon(PointerIcon.Hand)
                        ) {
                            Icon(Icons.Rounded.Close, strings["close"], tint = IvidsColorTokens.SlateMuted)
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { onSubmitQuery(state.query) }),
                colors = ividsSearchFieldColors(),
                modifier = Modifier.fillMaxWidth().tvFocusable(shape = RoundedCornerShape(16.dp))
            )
        }

        IvidsSegmentedBar(
            items = SearchFilterType.entries,
            selected = state.filterType,
            labelProvider = { type ->
                when (type) {
                    SearchFilterType.ALL -> strings["filter_all"]
                    SearchFilterType.SONG -> strings["songs"]
                    SearchFilterType.ARTIST -> strings["artists"]
                    SearchFilterType.ALBUM -> strings["albums"]
                }
            },
            onSelect = onSelectFilter,
            trailingContent = {
                val yearPillLabel = if (state.yearFilterEnabled) {
                    "${state.yearRange.start.toInt()}–${state.yearRange.endInclusive.toInt()}"
                } else {
                    strings["year_filter_short"]
                }
                IvidsSegmentChip(
                    label = yearPillLabel,
                    selected = state.yearFilterEnabled || showYearPanel,
                    onClick = onToggleYearPanel
                )
            }
        )

        AnimatedVisibility(visible = showYearPanel) {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = IvidsColorTokens.GlassSurface
            ) {
                Column(modifier = Modifier.padding(18.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "${strings["year_filter"]}: ${
                                if (state.yearFilterEnabled) {
                                    "${state.yearRange.start.toInt()} – ${state.yearRange.endInclusive.toInt()}"
                                } else {
                                    strings["any_year"]
                                }
                            }",
                            style = IvidsTextStyles.tabularBadge(),
                            color = IvidsColorTokens.ChalkInk
                        )
                        IvidsSwitch(
                            checked = state.yearFilterEnabled,
                            onCheckedChange = onYearFilterEnabledChange
                        )
                    }
                    RangeSlider(
                        value = state.yearRange,
                        onValueChange = onYearRangeChange,
                        valueRange = 1950f..2026f,
                        colors = SliderDefaults.colors(
                            thumbColor = IvidsColorTokens.ChalkInk,
                            activeTrackColor = IvidsColorTokens.ChalkInk,
                            inactiveTrackColor = IvidsColorTokens.RecessedTrough
                        )
                    )
                }
            }
        }
    }
}

/**
 * Renders persisted recent search queries as removable tonal pills with a Clear action.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RecentSearchesSection(
    recentSearches: List<String>,
    gutter: androidx.compose.ui.unit.Dp,
    onSelectRecent: (String) -> Unit,
    onRemoveRecent: (String) -> Unit,
    onClearRecent: () -> Unit
) {
    val strings = LocalStrings.current
    Column(
        modifier = Modifier.padding(horizontal = gutter),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = strings["recent_searches"],
                style = MaterialTheme.typography.titleMedium,
                color = IvidsColorTokens.ChalkInk
            )
            TextButton(onClick = onClearRecent) {
                Text(strings["clear_recent"], color = IvidsColorTokens.SlateMuted)
            }
        }
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            recentSearches.forEach { recent ->
                IvidsTonalPill(
                    onClick = { onSelectRecent(recent) },
                    baseColor = IvidsColorTokens.GlassSurface,
                    hoverColor = IvidsColorTokens.GlassHover,
                    contentPadding = PaddingValues(start = 12.dp, end = 8.dp, top = 7.dp, bottom = 7.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.History,
                        contentDescription = null,
                        tint = IvidsColorTokens.SlateMuted,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = recent,
                        style = MaterialTheme.typography.labelLarge,
                        color = IvidsColorTokens.ChalkInk,
                        maxLines = 1
                    )
                    IconButton(
                        onClick = { onRemoveRecent(recent) },
                        modifier = Modifier.size(20.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = strings["remove"],
                            tint = IvidsColorTokens.SlateMuted,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
            }
        }
    }
}

/**
 * Emits a horizontal carousel of albums onto a [LazyListScope] with an optional See all action.
 */
private fun LazyListScope.searchAlbumsShelf(
    key: String,
    title: String,
    albums: List<Album>,
    showSeeAll: Boolean,
    gutter: androidx.compose.ui.unit.Dp,
    onSeeAll: () -> Unit,
    onOpenAlbum: (String) -> Unit,
    onOpenArtist: (String, String) -> Unit
) {
    item(key = key) {
        val strings = LocalStrings.current
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            SearchSectionHeader(title = title, showSeeAll = showSeeAll, gutter = gutter, onSeeAll = onSeeAll)
            LazyRow(
                contentPadding = PaddingValues(horizontal = gutter),
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                items(albums, key = { "${key}_${it.id}" }) { album ->
                    MusicCard(
                        title = album.title,
                        subtitle = album.artist,
                        artworkUrl = album.coverUrl,
                        badgeText = album.releaseYear?.toString(),
                        onClick = { onOpenAlbum(album.id) },
                        contextMenuItems = listOf(
                            CardContextMenuAction(strings["view_artist"]) { onOpenArtist(album.artistId, album.artist) }
                        )
                    )
                }
            }
        }
    }
}

/**
 * Emits a responsive multi-column grid of albums onto a [LazyListScope].
 */
private fun LazyListScope.searchAlbumsGrid(
    keyPrefix: String,
    title: String,
    albums: List<Album>,
    isCompactMobile: Boolean,
    gutter: androidx.compose.ui.unit.Dp,
    onOpenAlbum: (String) -> Unit,
    onOpenArtist: (String, String) -> Unit
) {
    val columns = if (isCompactMobile) 2 else 5
    item(key = "${keyPrefix}_header") {
        SearchSectionHeader(title = title, showSeeAll = false, gutter = gutter, onSeeAll = {})
    }
    items(albums.chunked(columns), key = { row -> "${keyPrefix}_${row.first().id}" }) { rowAlbums ->
        val strings = LocalStrings.current
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = gutter),
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            rowAlbums.forEach { album ->
                MusicCard(
                    title = album.title,
                    subtitle = album.artist,
                    artworkUrl = album.coverUrl,
                    badgeText = album.releaseYear?.toString(),
                    onClick = { onOpenAlbum(album.id) },
                    contextMenuItems = listOf(
                        CardContextMenuAction(strings["view_artist"]) { onOpenArtist(album.artistId, album.artist) }
                    ),
                    modifier = Modifier.weight(1f)
                )
            }
            repeat(columns - rowAlbums.size) {
                Spacer(modifier = Modifier.weight(1f))
            }
        }
    }
}

/**
 * Emits a horizontal carousel of circular artist cards onto a [LazyListScope].
 */
private fun LazyListScope.searchArtistsShelf(
    key: String,
    title: String,
    artists: List<Artist>,
    showSeeAll: Boolean,
    gutter: androidx.compose.ui.unit.Dp,
    onSeeAll: () -> Unit,
    onOpenArtist: (String, String) -> Unit
) {
    item(key = key) {
        val strings = LocalStrings.current
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            SearchSectionHeader(title = title, showSeeAll = showSeeAll, gutter = gutter, onSeeAll = onSeeAll)
            LazyRow(
                contentPadding = PaddingValues(horizontal = gutter),
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                items(artists, key = { "${key}_${it.id}" }) { artist ->
                    MusicCard(
                        title = artist.name,
                        subtitle = strings["artists"],
                        artworkUrl = artist.coverUrl,
                        isCircular = true,
                        onClick = { onOpenArtist(artist.id, artist.name) },
                        contextMenuItems = listOf(
                            CardContextMenuAction(strings["view_artist"]) { onOpenArtist(artist.id, artist.name) }
                        )
                    )
                }
            }
        }
    }
}

/**
 * Emits a responsive multi-column grid of circular artist cards onto a [LazyListScope].
 */
private fun LazyListScope.searchArtistsGrid(
    keyPrefix: String,
    title: String,
    artists: List<Artist>,
    isCompactMobile: Boolean,
    gutter: androidx.compose.ui.unit.Dp,
    onOpenArtist: (String, String) -> Unit
) {
    val columns = if (isCompactMobile) 2 else 5
    item(key = "${keyPrefix}_header") {
        SearchSectionHeader(title = title, showSeeAll = false, gutter = gutter, onSeeAll = {})
    }
    items(artists.chunked(columns), key = { row -> "${keyPrefix}_${row.first().id}" }) { rowArtists ->
        val strings = LocalStrings.current
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = gutter),
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            rowArtists.forEach { artist ->
                MusicCard(
                    title = artist.name,
                    subtitle = strings["artists"],
                    artworkUrl = artist.coverUrl,
                    isCircular = true,
                    onClick = { onOpenArtist(artist.id, artist.name) },
                    contextMenuItems = listOf(
                        CardContextMenuAction(strings["view_artist"]) { onOpenArtist(artist.id, artist.name) }
                    ),
                    modifier = Modifier.weight(1f)
                )
            }
            repeat(columns - rowArtists.size) {
                Spacer(modifier = Modifier.weight(1f))
            }
        }
    }
}

/**
 * Emits a track section with List/Grid view mode toggle and optional Discover More footer pill.
 */
private fun LazyListScope.searchSongsListOrGrid(
    keyPrefix: String,
    title: String,
    tracks: List<Track>,
    queueTracks: List<Track>,
    asGrid: Boolean,
    isCompactMobile: Boolean,
    playerState: PlayerUiState,
    likedIds: Set<String>,
    downloadedIds: Set<String>,
    trackActions: TrackActionsFactory,
    gutter: androidx.compose.ui.unit.Dp,
    onToggleViewMode: (Boolean) -> Unit,
    showDiscoverMore: Boolean,
    onDiscoverMore: () -> Unit
) {
    item(key = "${keyPrefix}_header") {
        val strings = LocalStrings.current
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = gutter),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(title, style = MaterialTheme.typography.headlineSmall, color = IvidsColorTokens.ChalkInk)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                IvidsSegmentChip(
                    label = strings["view_list"],
                    selected = !asGrid,
                    onClick = { onToggleViewMode(false) }
                )
                IvidsSegmentChip(
                    label = strings["view_grid"],
                    selected = asGrid,
                    onClick = { onToggleViewMode(true) }
                )
            }
        }
    }

    if (asGrid) {
        val columns = if (isCompactMobile) 2 else 5
        items(tracks.chunked(columns), key = { row -> "${keyPrefix}_grid_${row.first().id}" }) { rowTracks ->
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = gutter),
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                rowTracks.forEach { track ->
                    TrackItem(
                        state = TrackItemState(
                            track = track,
                            isCurrentlyPlaying = playerState.currentTrack?.id == track.id,
                            isLiked = track.id in likedIds || track.isLiked,
                            isDownloaded = track.id in downloadedIds || track.isDownloaded
                        ),
                        style = TrackDisplayStyle.CARD,
                        actions = trackActions.forTrack(track, queueTracks),
                        modifier = Modifier.weight(1f)
                    )
                }
                repeat(columns - rowTracks.size) {
                    Spacer(modifier = Modifier.weight(1f))
                }
            }
        }
    } else {
        items(tracks, key = { "${keyPrefix}_list_${it.id}" }) { track ->
            TrackItem(
                state = TrackItemState(
                    track = track,
                    isCurrentlyPlaying = playerState.currentTrack?.id == track.id,
                    isLiked = track.id in likedIds || track.isLiked,
                    isDownloaded = track.id in downloadedIds || track.isDownloaded
                ),
                style = TrackDisplayStyle.LIST,
                actions = trackActions.forTrack(track, queueTracks)
            )
        }
    }

    if (showDiscoverMore) {
        item(key = "${keyPrefix}_discover_more") {
            val strings = LocalStrings.current
            Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                IvidsTonalPill(
                    onClick = onDiscoverMore,
                    baseColor = IvidsColorTokens.GlassSurface,
                    hoverColor = IvidsColorTokens.GlassHover,
                    contentPadding = PaddingValues(horizontal = 22.dp, vertical = 10.dp)
                ) {
                    Text(
                        text = strings["discover_more"],
                        style = MaterialTheme.typography.labelLarge,
                        color = IvidsColorTokens.ChalkInk
                    )
                }
            }
        }
    }
}

/**
 * Renders the Desktop 2-column Top Result hero card alongside the top 4 matching songs.
 */
@Composable
private fun SearchTopSplitSection(
    state: SearchUiState,
    playerState: PlayerUiState,
    playerViewModel: PlayerViewModel,
    likedIds: Set<String>,
    downloadedIds: Set<String>,
    trackActions: TrackActionsFactory,
    gutter: androidx.compose.ui.unit.Dp,
    onOpenArtist: (String, String) -> Unit,
    onOpenAlbum: (String) -> Unit,
    onSeeAllSongs: () -> Unit
) {
    val strings = LocalStrings.current
    val topMatch = remember(state.query, state.artists, state.songs, state.albums) {
        resolveTopSearchMatch(state.query, state.artists, state.songs, state.albums)
    } ?: return

    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = gutter),
        horizontalArrangement = Arrangement.spacedBy(24.dp),
        verticalAlignment = Alignment.Top
    ) {
        Column(
            modifier = Modifier.weight(0.38f),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = strings["top_result"],
                style = MaterialTheme.typography.headlineSmall,
                color = IvidsColorTokens.ChalkInk
            )
            TopResultHeroCard(
                match = topMatch,
                playerState = playerState,
                onPlayTrack = { track -> playerViewModel.playTrack(track, state.songs) },
                onTogglePlayPause = { playerViewModel.togglePlayPause() },
                onOpenArtist = onOpenArtist,
                onOpenAlbum = onOpenAlbum
            )
        }

        if (state.songs.isNotEmpty()) {
            Column(
                modifier = Modifier.weight(0.62f),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = strings["songs"],
                        style = MaterialTheme.typography.headlineSmall,
                        color = IvidsColorTokens.ChalkInk
                    )
                    if (state.songs.size > 4) {
                        TextButton(onClick = onSeeAllSongs) {
                            Text(strings["see_all"], color = IvidsColorTokens.SlateMuted)
                        }
                    }
                }
                state.songs.take(4).forEach { track ->
                    TrackItem(
                        state = TrackItemState(
                            track = track,
                            isCurrentlyPlaying = playerState.currentTrack?.id == track.id,
                            isLiked = track.id in likedIds || track.isLiked,
                            isDownloaded = track.id in downloadedIds || track.isDownloaded
                        ),
                        style = TrackDisplayStyle.LIST,
                        actions = trackActions.forTrack(track, state.songs)
                    )
                }
            }
        }
    }
}

/**
 * Picks the strongest top result entity from [artists], [songs], and [albums] for [query].
 */
private fun resolveTopSearchMatch(
    query: String,
    artists: List<Artist>,
    songs: List<Track>,
    albums: List<Album>
): TopSearchMatch? {
    val normalized = query.trim().lowercase()
    val firstArtist = artists.firstOrNull()
    if (firstArtist != null && firstArtist.name.lowercase().startsWith(normalized)) {
        return TopSearchMatch.ArtistMatch(firstArtist)
    }
    return songs.firstOrNull()?.let { TopSearchMatch.SongMatch(it) }
        ?: firstArtist?.let { TopSearchMatch.ArtistMatch(it) }
        ?: albums.firstOrNull()?.let { TopSearchMatch.AlbumMatch(it) }
}

/**
 * Renders the Desktop Top Result hero card with artwork, entity badge, hover zoom, and play button.
 */
@Composable
private fun TopResultHeroCard(
    match: TopSearchMatch,
    playerState: PlayerUiState,
    onPlayTrack: (Track) -> Unit,
    onTogglePlayPause: () -> Unit,
    onOpenArtist: (String, String) -> Unit,
    onOpenAlbum: (String) -> Unit
) {
    val strings = LocalStrings.current
    val interactionSource = remember { MutableInteractionSource() }
    val isHovered by interactionSource.collectIsHoveredAsState()
    val cardShape = RoundedCornerShape(20.dp)

    val title = when (match) {
        is TopSearchMatch.ArtistMatch -> match.artist.name
        is TopSearchMatch.SongMatch -> match.track.title
        is TopSearchMatch.AlbumMatch -> match.album.title
    }
    val subtitle = when (match) {
        is TopSearchMatch.ArtistMatch -> strings["artists"]
        is TopSearchMatch.SongMatch -> match.track.artist
        is TopSearchMatch.AlbumMatch -> match.album.artist
    }
    val typeLabel = when (match) {
        is TopSearchMatch.ArtistMatch -> strings["artists"]
        is TopSearchMatch.SongMatch -> strings["songs"]
        is TopSearchMatch.AlbumMatch -> strings["albums"]
    }
    val artworkUrl = when (match) {
        is TopSearchMatch.ArtistMatch -> match.artist.coverUrl
        is TopSearchMatch.SongMatch -> match.track.coverUrl
        is TopSearchMatch.AlbumMatch -> match.album.coverUrl
    }
    val onCardClick: () -> Unit = when (match) {
        is TopSearchMatch.ArtistMatch -> ({ onOpenArtist(match.artist.id, match.artist.name) })
        is TopSearchMatch.SongMatch -> ({ onPlayTrack(match.track) })
        is TopSearchMatch.AlbumMatch -> ({ onOpenAlbum(match.album.id) })
    }

    Surface(
        shape = cardShape,
        color = IvidsColorTokens.GlassSurface,
        modifier = Modifier
            .fillMaxWidth()
            .clip(cardShape)
            .ividsTouchFeedback(interactionSource = interactionSource, pressedScale = 0.98f)
            .pointerHoverIcon(PointerIcon.Hand)
            .hoverable(interactionSource)
            .tvFocusable(shape = cardShape)
            .clickable(
                interactionSource = interactionSource,
                indication = ividsPressRipple(IvidsHoverStyle.NEUTRAL),
                onClick = onCardClick
            )
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .ividsHoverZoom(
                    hovered = isHovered,
                    shape = cardShape,
                    hoverColor = IvidsColorTokens.GlassHover
                )
                .padding(20.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                MediaArtworkBox(
                    artworkUrl = artworkUrl,
                    contentDescription = title,
                    isCircular = match is TopSearchMatch.ArtistMatch,
                    placeholderIconSize = 40.dp,
                    modifier = Modifier.size(88.dp)
                )
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = IvidsColorTokens.ChalkInk,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (match !is TopSearchMatch.ArtistMatch) {
                            Text(
                                text = subtitle,
                                style = MaterialTheme.typography.bodyMedium,
                                color = IvidsColorTokens.SlateMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Surface(
                            shape = CircleShape,
                            color = IvidsColorTokens.RecessedTrough
                        ) {
                            Text(
                                text = typeLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = IvidsColorTokens.ChalkInk,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
            }

            if (match is TopSearchMatch.SongMatch) {
                val isCurrentTrack = playerState.currentTrack?.id == match.track.id
                IvidsPlayCircleButton(
                    isPlaying = isCurrentTrack && playerState.isPlaying,
                    isBuffering = isCurrentTrack && playerState.isBuffering,
                    contentDescription = strings["play"],
                    onClick = {
                        if (isCurrentTrack) onTogglePlayPause() else onPlayTrack(match.track)
                    },
                    size = 44.dp,
                    iconSize = 24.dp,
                    modifier = Modifier.align(Alignment.BottomEnd)
                )
            }
        }
    }
}

/**
 * Renders a section title with an optional aligned "See all" action button.
 */
@Composable
private fun SearchSectionHeader(
    title: String,
    showSeeAll: Boolean,
    gutter: androidx.compose.ui.unit.Dp,
    onSeeAll: () -> Unit
) {
    val strings = LocalStrings.current
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = gutter),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(title, style = MaterialTheme.typography.headlineSmall, color = IvidsColorTokens.ChalkInk)
        if (showSeeAll) {
            TextButton(onClick = onSeeAll) {
                Text(strings["see_all"], color = IvidsColorTokens.SlateMuted)
            }
        }
    }
}

/**
 * Renders a centered empty-results notice with an optional button to reset active filters.
 */
@Composable
private fun SearchEmptyResultsCard(
    hasActiveFilters: Boolean,
    gutter: androidx.compose.ui.unit.Dp,
    onClearFilters: () -> Unit
) {
    val strings = LocalStrings.current
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = IvidsColorTokens.GlassSurface,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = gutter)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.SearchOff,
                contentDescription = null,
                tint = IvidsColorTokens.SlateMuted,
                modifier = Modifier.size(36.dp)
            )
            Text(
                text = strings["no_results"],
                style = MaterialTheme.typography.titleMedium,
                color = IvidsColorTokens.ChalkInk
            )
            Text(
                text = strings["no_results_hint"],
                style = MaterialTheme.typography.bodyMedium,
                color = IvidsColorTokens.SlateMuted
            )
            if (hasActiveFilters) {
                Spacer(modifier = Modifier.height(4.dp))
                IvidsTonalPill(
                    onClick = onClearFilters,
                    baseColor = IvidsColorTokens.RecessedTrough,
                    hoverColor = IvidsColorTokens.GlassHover,
                    contentPadding = PaddingValues(horizontal = 18.dp, vertical = 9.dp)
                ) {
                    Text(
                        text = strings["clear_filters"],
                        style = MaterialTheme.typography.labelLarge,
                        color = IvidsColorTokens.ChalkInk
                    )
                }
            }
        }
    }
}

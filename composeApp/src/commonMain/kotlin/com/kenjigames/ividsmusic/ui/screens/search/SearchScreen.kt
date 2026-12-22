package com.kenjigames.ividsmusic.ui.screens.search

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.rounded.Search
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
import androidx.compose.ui.unit.dp
import com.kenjigames.ividsmusic.domain.model.Playlist
import com.kenjigames.ividsmusic.domain.model.SearchFilterType
import com.kenjigames.ividsmusic.domain.port.LibraryRepository
import com.kenjigames.ividsmusic.ui.components.FramedScreenContainer
import com.kenjigames.ividsmusic.ui.components.IvidsLoaderLayout
import com.kenjigames.ividsmusic.ui.components.IvidsLoaderStyle
import com.kenjigames.ividsmusic.ui.components.IvidsLoadingIndicator
import com.kenjigames.ividsmusic.ui.components.IvidsTonalPill
import com.kenjigames.ividsmusic.ui.components.ToastController
import com.kenjigames.ividsmusic.ui.components.TrackDisplayStyle
import com.kenjigames.ividsmusic.ui.components.TrackItem
import com.kenjigames.ividsmusic.ui.components.TrackItemState
import com.kenjigames.ividsmusic.ui.components.rememberTrackActionsFactory
import com.kenjigames.ividsmusic.ui.components.rememberTrackPlaylistModalState
import com.kenjigames.ividsmusic.ui.i18n.LocalStrings
import com.kenjigames.ividsmusic.ui.player.PlayerUiState
import com.kenjigames.ividsmusic.ui.player.PlayerViewModel
import com.kenjigames.ividsmusic.ui.theme.IvidsColorTokens
import com.kenjigames.ividsmusic.ui.theme.LocalLayoutMetrics
import com.kenjigames.ividsmusic.ui.theme.ividsContentHorizontalPadding
import com.kenjigames.ividsmusic.ui.theme.ividsListScreenPadding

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
        modifier = modifier.fillMaxSize()
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val gridColumns = remember(metrics.isCompactMobile, maxWidth) {
                resolveSearchGridColumns(metrics.isCompactMobile, maxWidth)
            }
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = ividsListScreenPadding(top = if (metrics.isCompactMobile) 18.dp else 12.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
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
                        IvidsLoadingIndicator(
                            style = IvidsLoaderStyle.Spinner(
                                size = 36.dp,
                                color = IvidsColorTokens.PrimaryCyan
                            ),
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
                                    columns = gridColumns,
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
                                columns = gridColumns,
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
                                columns = gridColumns,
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
                                columns = gridColumns,
                                gutter = gutter,
                                onOpenArtist = onOpenArtist
                            )
                        }
                    }
                }
            } else if (state.isLoading) {
                item(key = "search_loading") {
                    IvidsLoadingIndicator(
                        style = IvidsLoaderStyle.Spinner(
                            size = 36.dp,
                            color = IvidsColorTokens.PrimaryCyan
                        ),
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
                        searchArtistsGrid(
                            keyPrefix = "ag",
                            title = strings["artists"],
                            artists = state.artists,
                            columns = gridColumns,
                            gutter = gutter,
                            onOpenArtist = onOpenArtist
                        )
                    } else {
                        searchArtistsShelf(
                            key = "artists_section",
                            title = strings["artists"],
                            artists = state.artists,
                            showSeeAll = state.filterType == SearchFilterType.ALL,
                            gutter = gutter,
                            onSeeAll = { viewModel.setFilterType(SearchFilterType.ARTIST) },
                            onOpenArtist = onOpenArtist
                        )
                    }
                }

                if (state.albums.isNotEmpty()) {
                    if (state.filterType == SearchFilterType.ALBUM) {
                        searchAlbumsGrid(
                            keyPrefix = "alg",
                            title = strings["albums"],
                            albums = state.albums,
                            columns = gridColumns,
                            gutter = gutter,
                            onOpenAlbum = onOpenAlbum,
                            onOpenArtist = onOpenArtist
                        )
                    } else {
                        searchAlbumsShelf(
                            key = "albums_section",
                            title = strings["albums"],
                            albums = state.albums,
                            showSeeAll = state.filterType == SearchFilterType.ALL,
                            gutter = gutter,
                            onSeeAll = { viewModel.setFilterType(SearchFilterType.ALBUM) },
                            onOpenAlbum = onOpenAlbum,
                            onOpenArtist = onOpenArtist
                        )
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
                    item(key = "songs_list_group") {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            remainingSongs.forEach { track ->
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

                if (state.canLoadMore) {
                    item(key = "load_more") {
                        Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                            IvidsTonalPill(
                                onClick = { if (!state.isLoadingMore) viewModel.loadMore() },
                                baseColor = IvidsColorTokens.GlassSurface,
                                hoverColor = IvidsColorTokens.GlassHover,
                                contentPadding = PaddingValues(horizontal = 24.dp, vertical = 12.dp)
                            ) {
                                if (state.isLoadingMore) {
                                    IvidsLoadingIndicator(
                                        style = IvidsLoaderStyle.Spinner(size = 15.dp),
                                        layout = IvidsLoaderLayout.INLINE_ROW,
                                        label = strings["loading"],
                                        labelColor = IvidsColorTokens.ChalkInk
                                    )
                                } else {
                                    Text(
                                        text = strings["load_more"],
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
    }
}

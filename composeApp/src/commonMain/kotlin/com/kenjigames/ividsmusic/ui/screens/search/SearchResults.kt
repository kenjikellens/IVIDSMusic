package com.kenjigames.ividsmusic.ui.screens.search

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kenjigames.ividsmusic.domain.model.Album
import com.kenjigames.ividsmusic.domain.model.Artist
import com.kenjigames.ividsmusic.domain.model.Track
import com.kenjigames.ividsmusic.ui.components.CardContextMenuAction
import com.kenjigames.ividsmusic.ui.components.IvidsCarouselRow
import com.kenjigames.ividsmusic.ui.components.IvidsSegmentChip
import com.kenjigames.ividsmusic.ui.components.IvidsTonalPill
import com.kenjigames.ividsmusic.ui.components.MusicCard
import com.kenjigames.ividsmusic.ui.components.TrackActionsFactory
import com.kenjigames.ividsmusic.ui.components.TrackDisplayStyle
import com.kenjigames.ividsmusic.ui.components.TrackItem
import com.kenjigames.ividsmusic.ui.components.TrackItemState
import com.kenjigames.ividsmusic.ui.i18n.LocalStrings
import com.kenjigames.ividsmusic.ui.player.PlayerUiState
import com.kenjigames.ividsmusic.ui.theme.IvidsColorTokens
import com.kenjigames.ividsmusic.ui.theme.LocalLayoutMetrics

/**
 * Emits a horizontal carousel of albums onto a [LazyListScope] with an optional See all action.
 */
internal fun LazyListScope.searchAlbumsShelf(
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
            IvidsCarouselRow(
                contentPadding = PaddingValues(horizontal = gutter),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(albums, key = { "${key}_${it.id}" }) { album ->
                    MusicCard(
                        title = album.title,
                        subtitle = album.artist,
                        artworkUrl = album.coverUrl,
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
 * Computes responsive grid columns: 2 on portrait mobile, 4-5 on landscape mobile, and 5-7 on desktop.
 */
internal fun resolveSearchGridColumns(isCompactMobile: Boolean, maxWidth: Dp): Int = when {
    !isCompactMobile -> (maxWidth / 172.dp).toInt().coerceIn(5, 7)
    maxWidth >= 520.dp -> (maxWidth / 145.dp).toInt().coerceIn(4, 5)
    else -> 2
}

/**
 * Emits a responsive multi-column grid of albums onto a [LazyListScope].
 */
internal fun LazyListScope.searchAlbumsGrid(
    keyPrefix: String,
    title: String,
    albums: List<Album>,
    columns: Int,
    gutter: Dp,
    onOpenAlbum: (String) -> Unit,
    onOpenArtist: (String, String) -> Unit
) {
    item(key = "${keyPrefix}_header") {
        SearchSectionHeader(title = title, showSeeAll = false, gutter = gutter, onSeeAll = {})
    }
    items(albums.chunked(columns), key = { row -> "${keyPrefix}_${row.first().id}" }) { rowAlbums ->
        val strings = LocalStrings.current
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = gutter),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            rowAlbums.forEach { album ->
                MusicCard(
                    title = album.title,
                    subtitle = album.artist,
                    artworkUrl = album.coverUrl,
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
internal fun LazyListScope.searchArtistsShelf(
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
            IvidsCarouselRow(
                contentPadding = PaddingValues(horizontal = gutter),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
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
internal fun LazyListScope.searchArtistsGrid(
    keyPrefix: String,
    title: String,
    artists: List<Artist>,
    columns: Int,
    gutter: Dp,
    onOpenArtist: (String, String) -> Unit
) {
    item(key = "${keyPrefix}_header") {
        SearchSectionHeader(title = title, showSeeAll = false, gutter = gutter, onSeeAll = {})
    }
    items(artists.chunked(columns), key = { row -> "${keyPrefix}_${row.first().id}" }) { rowArtists ->
        val strings = LocalStrings.current
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = gutter),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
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
internal fun LazyListScope.searchSongsListOrGrid(
    keyPrefix: String,
    title: String,
    tracks: List<Track>,
    queueTracks: List<Track>,
    asGrid: Boolean,
    columns: Int,
    playerState: PlayerUiState,
    likedIds: Set<String>,
    downloadedIds: Set<String>,
    trackActions: TrackActionsFactory,
    gutter: Dp,
    onToggleViewMode: (Boolean) -> Unit,
    showDiscoverMore: Boolean,
    onDiscoverMore: () -> Unit
) {
    item(key = "${keyPrefix}_header") {
        val strings = LocalStrings.current
        val showViewToggle = !LocalLayoutMetrics.current.isTvMode
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = gutter),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(title, style = MaterialTheme.typography.headlineSmall, color = IvidsColorTokens.ChalkInk)
            if (showViewToggle) {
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
    }

    if (asGrid) {
        items(tracks.chunked(columns), key = { row -> "${keyPrefix}_grid_${row.first().id}" }) { rowTracks ->
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = gutter),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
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
        item(key = "${keyPrefix}_list_group") {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                tracks.forEach { track ->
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
 * Renders a section title with an optional aligned "See all" action button.
 */
@Composable
internal fun SearchSectionHeader(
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
internal fun SearchEmptyResultsCard(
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

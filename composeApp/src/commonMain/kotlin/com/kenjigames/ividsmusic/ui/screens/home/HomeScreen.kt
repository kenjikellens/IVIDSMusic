package com.kenjigames.ividsmusic.ui.screens.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kenjigames.ividsmusic.domain.model.Album
import com.kenjigames.ividsmusic.domain.model.Artist
import com.kenjigames.ividsmusic.domain.model.CategoryRow
import com.kenjigames.ividsmusic.domain.model.Genre
import com.kenjigames.ividsmusic.domain.model.Playlist
import com.kenjigames.ividsmusic.domain.model.Track
import com.kenjigames.ividsmusic.domain.port.LibraryRepository
import com.kenjigames.ividsmusic.ui.components.FramedScreenContainer
import com.kenjigames.ividsmusic.ui.components.IvidsCarouselRow
import com.kenjigames.ividsmusic.ui.components.IvidsIconButton
import com.kenjigames.ividsmusic.ui.components.IvidsLoaderStyle
import com.kenjigames.ividsmusic.ui.components.IvidsLoadingIndicator
import com.kenjigames.ividsmusic.ui.components.IvidsPrimaryButton
import com.kenjigames.ividsmusic.ui.components.IvidsSegmentIconChip
import com.kenjigames.ividsmusic.ui.components.IvidsTonalPill
import com.kenjigames.ividsmusic.ui.components.LivingAlbumHero
import com.kenjigames.ividsmusic.ui.components.MusicCard
import com.kenjigames.ividsmusic.ui.components.ToastController
import com.kenjigames.ividsmusic.ui.components.TrackDisplayStyle
import com.kenjigames.ividsmusic.ui.components.TrackItem
import com.kenjigames.ividsmusic.ui.components.TrackItemActions
import com.kenjigames.ividsmusic.ui.components.TrackItemState
import com.kenjigames.ividsmusic.ui.components.formatDurationSeconds
import com.kenjigames.ividsmusic.ui.components.rememberTrackActionsFactory
import com.kenjigames.ividsmusic.ui.components.rememberTrackPlaylistModalState
import com.kenjigames.ividsmusic.ui.i18n.LocalStrings
import com.kenjigames.ividsmusic.ui.player.PlayerViewModel
import com.kenjigames.ividsmusic.ui.shell.TvImmersiveHero
import com.kenjigames.ividsmusic.ui.theme.IvidsColorTokens
import com.kenjigames.ividsmusic.ui.theme.LocalLayoutMetrics

/**
 * Returns a case-folded `(title, artist)` key for matching tracks across history and live charts.
 */
private fun Track.normalizedTrackKey(): Pair<String, String> =
    title.trim().lowercase() to artist.trim().lowercase()

/**
 * Heals missing or stale `coverUrl` values in [recent] history entries using live [genreSections]
 * charts first and [fallbackTracks] second, returning a fresh display list without mutating state.
 */
fun healRecentTrackCovers(
    recent: List<Track>,
    genreSections: List<CategoryRow>,
    fallbackTracks: List<Track> = emptyList()
): List<Track> {
    if (recent.isEmpty()) return emptyList()
    val chartCoverById = HashMap<String, String>()
    val chartCoverByKey = HashMap<Pair<String, String>, String>()
    genreSections.asSequence().flatMap { it.tracks.asSequence() }.forEach { track ->
        if (track.coverUrl.isNotBlank()) {
            chartCoverById.putIfAbsent(track.id, track.coverUrl)
            chartCoverByKey.putIfAbsent(track.normalizedTrackKey(), track.coverUrl)
        }
    }
    val fallbackCoverById = HashMap<String, String>()
    val fallbackCoverByKey = HashMap<Pair<String, String>, String>()
    fallbackTracks.forEach { track ->
        if (track.coverUrl.isNotBlank()) {
            fallbackCoverById.putIfAbsent(track.id, track.coverUrl)
            fallbackCoverByKey.putIfAbsent(track.normalizedTrackKey(), track.coverUrl)
        }
    }
    return recent.map { track ->
        val freshCover = chartCoverById[track.id]
            ?: chartCoverByKey[track.normalizedTrackKey()]
            ?: track.coverUrl.ifBlank { null }
            ?: fallbackCoverById[track.id]
            ?: fallbackCoverByKey[track.normalizedTrackKey()]
            ?: ""
        if (freshCover != track.coverUrl) track.copy(coverUrl = freshCover) else track
    }
}

/**
 * Formats real metadata for the featured Home [track] hero subtitle (`Artist • Album • Year • Duration`),
 * falling back to the primary genre when album metadata is absent.
 */
fun formatHeroTrackSubtitle(track: Track): String {
    val albumOrGenre = track.album.ifBlank { track.genres.firstOrNull().orEmpty() }
    val yearLabel = track.releaseYear?.takeIf { it > 1900 }?.toString().orEmpty()
    val durationLabel = if (track.durationSeconds > 0) formatDurationSeconds(track.durationSeconds) else ""
    return listOf(track.artist, albumOrGenre, yearLabel, durationLabel)
        .filter { it.isNotBlank() }
        .joinToString(" • ")
}

/**
 * Renders the Home discovery feed inside a framed viewport (max 1360dp) with a featured hero
 * banner and adaptive carousels for recent listening, genre charts, artists, and albums.
 */
@Composable
fun HomeScreen(
    viewModel: HomeViewModel,
    onPlayTrack: (Track, List<Track>) -> Unit,
    onOpenTrack: (Track) -> Unit,
    onOpenArtist: (artistId: String, artistName: String) -> Unit,
    onOpenAlbum: (albumId: String) -> Unit,
    onExploreTrends: () -> Unit,
    modifier: Modifier = Modifier,
    playlists: List<Playlist> = emptyList(),
    likedTracks: List<Track> = emptyList(),
    playerViewModel: PlayerViewModel? = null,
    libraryRepository: LibraryRepository? = null,
    toastController: ToastController? = null,
    onOpenPlaylist: (Long) -> Unit = {},
    onOpenLikedSongs: () -> Unit = {},
    onOpenGenre: (String) -> Unit = {}
) {
    val state by viewModel.uiState.collectAsState()
    val currentTrackId = playerViewModel?.uiState?.collectAsState()?.value?.currentTrack?.id
    val strings = LocalStrings.current
    val metrics = LocalLayoutMetrics.current
    val sidePad = metrics.screenHorizontalPadding
    val likedIds = remember(likedTracks) { likedTracks.map { it.id }.toSet() }
    val recentTracks = remember(state.continueListening, state.genreSections, playlists, likedTracks) {
        healRecentTrackCovers(
            recent = state.continueListening,
            genreSections = state.genreSections,
            fallbackTracks = likedTracks + playlists.flatMap { it.tracks }
        )
    }
    val playlistModal = if (libraryRepository != null && toastController != null) {
        rememberTrackPlaylistModalState(playlists, libraryRepository, toastController)
    } else {
        null
    }

    val trackActionsFactory = playerViewModel?.let { pv ->
        rememberTrackActionsFactory(
            playerViewModel = pv,
            playlistModal = playlistModal,
            onOpenSongDetail = { id ->
                val resolved = (recentTracks + state.personalizedMix + state.offlineDownloads + state.genreSections.flatMap { it.tracks })
                    .firstOrNull { it.id == id }
                    ?: Track(id = id, title = "", artist = "")
                onOpenTrack(resolved)
            },
            onOpenArtist = onOpenArtist,
            onNotInterestedTrack = { track -> viewModel.hideTrack(track.id) }
        )
    }

    val effectiveTrackStyle = if (metrics.isTvMode) TrackDisplayStyle.CARD else state.trackDisplayStyle

    FramedScreenContainer(
        modifier = modifier.fillMaxSize()
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                top = when {
                    metrics.isTvMode && !state.isHeroDismissed -> 0.dp
                    metrics.isTvMode -> 52.dp + metrics.tvOverscanVertical
                    metrics.isCompactMobile -> 14.dp
                    else -> 18.dp
                },
                bottom = metrics.contentBottomClearance
            ),
            verticalArrangement = Arrangement.spacedBy(if (metrics.isCompactMobile) 18.dp else 22.dp)
        ) {
            if (!state.isHeroDismissed) {
                item(key = "hero") {
                    val hero = state.heroTrack
                    val heroSubtitle = if (hero != null) {
                        formatHeroTrackSubtitle(hero).ifBlank { strings["trending_header"] }
                    } else {
                        strings["welcome_desc"]
                    }
                    val primaryLabel = if (hero != null) strings["play"] else strings["start_listening"]
                    val onPrimary: () -> Unit = {
                        if (hero != null) {
                            val heroQueue = state.personalizedMix.ifEmpty {
                                state.genreSections.firstOrNull()?.tracks ?: listOf(hero)
                            }
                            onPlayTrack(hero, heroQueue)
                        } else {
                            onExploreTrends()
                        }
                    }
                    val secondaryLabel = if (hero != null && playerViewModel != null) {
                        strings["add_to_queue"]
                    } else if (!metrics.isTvMode) {
                        strings["explore_trends"]
                    } else {
                        null
                    }
                    val onSecondary: (() -> Unit)? = if (hero != null && playerViewModel != null) {
                        { playerViewModel.enqueueLast(hero) }
                    } else if (!metrics.isTvMode) {
                        onExploreTrends
                    } else {
                        null
                    }
                    val heroTrailing: (@Composable () -> Unit)? = if (hero != null && playerViewModel != null) {
                        {
                            val isLiked = hero.id in likedIds || hero.isLiked
                            IvidsIconButton(
                                onClick = { playerViewModel.toggleTrackLike(hero) },
                                size = if (metrics.isTvMode) 44.dp else 38.dp
                            ) {
                                Icon(
                                    imageVector = if (isLiked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                                    contentDescription = strings["like"],
                                    tint = if (isLiked) IvidsColorTokens.DangerCoral else IvidsColorTokens.ChalkInk,
                                    modifier = Modifier.size(if (metrics.isTvMode) 22.dp else 20.dp)
                                )
                            }
                        }
                    } else {
                        null
                    }

                    if (metrics.isTvMode) {
                        TvImmersiveHero(
                            title = hero?.title ?: strings["welcome_title"],
                            subtitle = heroSubtitle,
                            artworkUrl = hero?.coverUrl,
                            primaryActionLabel = primaryLabel,
                            onPrimaryAction = onPrimary,
                            secondaryActionLabel = secondaryLabel,
                            onSecondaryAction = onSecondary,
                            trailingActions = heroTrailing
                        )
                    } else {
                        LivingAlbumHero(
                            eyebrow = if (state.isPersonalizedHero) strings["picked_for_you"] else strings["trending_header"],
                            title = hero?.title ?: strings["welcome_title"],
                            subtitle = heroSubtitle,
                            artworkUrl = hero?.coverUrl,
                            primaryActionLabel = primaryLabel,
                            onPrimaryAction = onPrimary,
                            secondaryActionLabel = secondaryLabel,
                            onSecondaryAction = onSecondary,
                            onDismiss = viewModel::dismissHero,
                            compact = true,
                            trailingActions = heroTrailing,
                            modifier = Modifier.padding(horizontal = sidePad)
                        )
                    }
                }
            }

            if (!metrics.isTvMode || state.genres.isNotEmpty()) {
                item(key = "home_controls") {
                    HomeTopControlsBar(
                        genres = state.genres,
                        isLoading = state.isLoading,
                        selectedStyle = state.trackDisplayStyle,
                        showStyleSwitcher = !metrics.isTvMode,
                        sidePad = sidePad,
                        onOpenGenre = onOpenGenre,
                        onSelectStyle = viewModel::setTrackDisplayStyle
                    )
                }
            }

            if (state.errorMessage != null && state.genreSections.isEmpty()) {
                item(key = "error") {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = IvidsColorTokens.DangerCoral.copy(alpha = 0.12f),
                        modifier = Modifier.fillMaxWidth().padding(horizontal = sidePad)
                    ) {
                        Row(
                            modifier = Modifier.padding(18.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = state.errorMessage.orEmpty(),
                                style = MaterialTheme.typography.bodyMedium,
                                color = IvidsColorTokens.ChalkInk,
                                modifier = Modifier.weight(1f)
                            )
                            IvidsPrimaryButton(onClick = viewModel::refresh) {
                                Text(strings["retry"], color = IvidsColorTokens.ObsidianStage)
                            }
                        }
                    }
                }
            }

            val itemSpacing = if (metrics.isCompactMobile) 8.dp else 10.dp
            val buildTrackActions: (Track, List<Track>) -> TrackItemActions = { track, queueTracks ->
                trackActionsFactory?.forTrack(track, queueTracks)
                    ?: TrackItemActions(
                        onPlay = { onPlayTrack(track, queueTracks) },
                        onOpenDetails = { onOpenTrack(track) },
                        onToggleLike = playerViewModel?.let { pv -> { pv.toggleTrackLike(track) } },
                        onOpenArtist = { onOpenArtist(track.artistId, track.artist) }
                    )
            }

            if (recentTracks.isNotEmpty()) {
                item(key = "recent_history") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = strings["recently_listened"],
                            style = MaterialTheme.typography.headlineSmall,
                            color = IvidsColorTokens.ChalkInk,
                            modifier = Modifier.padding(horizontal = sidePad)
                        )
                        HomeTrackCollection(
                            sectionId = "recent",
                            tracks = recentTracks,
                            style = effectiveTrackStyle,
                            sidePad = sidePad,
                            itemSpacing = if (metrics.isCompactMobile) 6.dp else 8.dp,
                            likedIds = likedIds,
                            currentTrackId = currentTrackId,
                            buildActions = buildTrackActions
                        )
                    }
                }
            }

            if (state.personalizedMix.isNotEmpty()) {
                item(key = "personalized_mix") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = strings["picked_for_you"],
                            style = MaterialTheme.typography.headlineSmall,
                            color = IvidsColorTokens.ChalkInk,
                            modifier = Modifier.padding(horizontal = sidePad)
                        )
                        HomeTrackCollection(
                            sectionId = "picked_for_you",
                            tracks = state.personalizedMix,
                            style = effectiveTrackStyle,
                            sidePad = sidePad,
                            itemSpacing = if (metrics.isCompactMobile) 6.dp else 8.dp,
                            likedIds = likedIds,
                            currentTrackId = currentTrackId,
                            buildActions = buildTrackActions
                        )
                    }
                }
            }

            if (state.genreSections.isEmpty() && state.offlineDownloads.isNotEmpty()) {
                item(key = "offline_fallback") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = strings["offline_only"],
                            style = MaterialTheme.typography.headlineSmall,
                            color = IvidsColorTokens.ChalkInk,
                            modifier = Modifier.padding(horizontal = sidePad)
                        )
                        HomeTrackCollection(
                            sectionId = "offline_home",
                            tracks = state.offlineDownloads,
                            style = effectiveTrackStyle,
                            sidePad = sidePad,
                            itemSpacing = if (metrics.isCompactMobile) 6.dp else 8.dp,
                            likedIds = likedIds,
                            currentTrackId = currentTrackId,
                            buildActions = buildTrackActions
                        )
                    }
                }
            }

            val hasAnyDiscoveryContent = state.genreSections.isNotEmpty() ||
                state.topArtists.isNotEmpty() ||
                state.topAlbums.isNotEmpty()
            if (state.isLoading && !hasAnyDiscoveryContent) {
                item(key = "home_loading") {
                    IvidsLoadingIndicator(
                        style = IvidsLoaderStyle.Spinner(
                            size = 36.dp,
                            color = IvidsColorTokens.PrimaryCyan
                        ),
                        label = strings["loading"],
                        modifier = Modifier.padding(horizontal = sidePad)
                    )
                }
            } else {
                if (state.genreSections.isEmpty()) {
                    if (state.topArtists.isNotEmpty()) {
                        topArtistsShelf(state.topArtists, sidePad, itemSpacing, onOpenArtist)
                    }
                    if (state.topAlbums.isNotEmpty()) {
                        topAlbumsShelf(state.topAlbums, sidePad, itemSpacing, onOpenAlbum)
                    }
                } else {
                    state.genreSections.forEachIndexed { index, section ->
                        item(key = "genre_${section.id}") {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = sidePad),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = section.title,
                                        style = MaterialTheme.typography.headlineSmall,
                                        color = IvidsColorTokens.ChalkInk
                                    )
                                    TextButton(onClick = { onOpenGenre(section.title) }) {
                                        Text(
                                            text = strings["more"].replaceFirstChar { it.uppercase() },
                                            style = MaterialTheme.typography.labelLarge,
                                            color = IvidsColorTokens.SlateMuted
                                        )
                                    }
                                }
                                HomeTrackCollection(
                                    sectionId = section.id,
                                    tracks = section.tracks,
                                    style = effectiveTrackStyle,
                                    sidePad = sidePad,
                                    itemSpacing = itemSpacing,
                                    likedIds = likedIds,
                                    currentTrackId = currentTrackId,
                                    buildActions = buildTrackActions
                                )
                            }
                        }
                        if (index == 0 && state.topArtists.isNotEmpty()) {
                            topArtistsShelf(state.topArtists, sidePad, itemSpacing, onOpenArtist)
                        }
                        if (index == 1 && state.topAlbums.isNotEmpty()) {
                            topAlbumsShelf(state.topAlbums, sidePad, itemSpacing, onOpenAlbum)
                        }
                    }
                    if (state.genreSections.size == 1 && state.topAlbums.isNotEmpty()) {
                        topAlbumsShelf(state.topAlbums, sidePad, itemSpacing, onOpenAlbum)
                    }
                }
            }

            item(key = "bottom_spacer") { Spacer(modifier = Modifier.height(12.dp)) }
        }
    }
}

/**
 * Top Home controls stacking the full-width [GenrePillCarousel] above the icon-only
 * `Card / Grid / List` [TrackDisplayStyle] switcher on Desktop/Mobile (hidden on 10-foot TV).
 */
@Composable
private fun HomeTopControlsBar(
    genres: List<Genre>,
    isLoading: Boolean,
    selectedStyle: TrackDisplayStyle,
    showStyleSwitcher: Boolean,
    sidePad: Dp,
    onOpenGenre: (String) -> Unit,
    onSelectStyle: (TrackDisplayStyle) -> Unit
) {
    val strings = LocalStrings.current
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (genres.isNotEmpty()) {
            GenrePillCarousel(
                genres = genres,
                sidePad = sidePad,
                onOpenGenre = onOpenGenre
            )
        }
        if (showStyleSwitcher) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = sidePad),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                com.kenjigames.ividsmusic.ui.components.TrackDisplayStyleBar(
                    selectedStyle = selectedStyle,
                    onSelectStyle = onSelectStyle
                )
            }
        }
    }
}

/**
 * Renders a horizontal pill bar of all dynamically fetched API [genres], navigating directly to
 * [GenreDetailScreen] on click with compact scroll chevrons that never alter vertical height.
 */
@Composable
private fun GenrePillCarousel(
    genres: List<Genre>,
    sidePad: Dp,
    onOpenGenre: (String) -> Unit
) {
    IvidsCarouselRow(
        contentPadding = PaddingValues(horizontal = sidePad),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        arrowSize = 30.dp
    ) {
        items(genres, key = { "genre_pill_${it.id}" }) { genre ->
            IvidsTonalPill(
                onClick = { onOpenGenre(genre.name) },
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)
            ) {
                Text(
                    text = genre.name,
                    style = MaterialTheme.typography.labelLarge,
                    color = IvidsColorTokens.ChalkInk,
                    maxLines = 1
                )
            }
        }
    }
}

/**
 * Renders [tracks] for a Home section using [TrackItem] in the user-selected [TrackDisplayStyle]
 * (`CARD` horizontal carousel, responsive 1/2/3-column `GRID`, or `LIST` rows).
 */
@Composable
private fun HomeTrackCollection(
    sectionId: String,
    tracks: List<Track>,
    style: TrackDisplayStyle,
    sidePad: Dp,
    itemSpacing: Dp,
    likedIds: Set<String>,
    currentTrackId: String?,
    buildActions: (Track, List<Track>) -> TrackItemActions
) {
    val metrics = LocalLayoutMetrics.current
    when (style) {
        TrackDisplayStyle.CARD -> {
            IvidsCarouselRow(
                contentPadding = PaddingValues(horizontal = sidePad),
                horizontalArrangement = Arrangement.spacedBy(itemSpacing)
            ) {
                items(tracks, key = { "${sectionId}_${it.id}" }) { track ->
                    TrackItem(
                        state = TrackItemState(
                            track = track,
                            isCurrentlyPlaying = currentTrackId == track.id,
                            isLiked = track.id in likedIds || track.isLiked,
                            isDownloaded = track.isDownloaded
                        ),
                        style = TrackDisplayStyle.CARD,
                        actions = buildActions(track, tracks)
                    )
                }
            }
        }
        TrackDisplayStyle.GRID -> {
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = sidePad)
            ) {
                val columns = when {
                    maxWidth >= 1040.dp -> 3
                    maxWidth >= 560.dp -> 2
                    else -> 1
                }
                val visibleTracks = tracks.take(if (columns == 1) 4 else 6)
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    visibleTracks.chunked(columns).forEach { rowTracks ->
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
                                        isDownloaded = track.isDownloaded
                                    ),
                                    style = TrackDisplayStyle.GRID,
                                    actions = buildActions(track, tracks),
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
            val listHorizontalPad = if (metrics.isCompactMobile) {
                0.dp
            } else {
                (sidePad - 14.dp).coerceAtLeast(0.dp)
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = listHorizontalPad),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                tracks.take(5).forEachIndexed { idx, track ->
                    TrackItem(
                        state = TrackItemState(
                            track = track,
                            index = idx + 1,
                            isCurrentlyPlaying = currentTrackId == track.id,
                            isLiked = track.id in likedIds || track.isLiked,
                            isDownloaded = track.isDownloaded
                        ),
                        style = TrackDisplayStyle.LIST,
                        actions = buildActions(track, tracks)
                    )
                }
            }
        }
    }
}

/**
 * Emits a horizontal carousel of featured chart artists onto a [LazyListScope].
 */
private fun LazyListScope.topArtistsShelf(
    artists: List<Artist>,
    sidePad: Dp,
    itemSpacing: Dp,
    onOpenArtist: (String, String) -> Unit
) {
    item(key = "top_artists") {
        val strings = LocalStrings.current
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text(
                text = strings["top_artists_header"],
                style = MaterialTheme.typography.headlineSmall,
                color = IvidsColorTokens.ChalkInk,
                modifier = Modifier.padding(horizontal = sidePad)
            )
            IvidsCarouselRow(
                contentPadding = PaddingValues(horizontal = sidePad),
                horizontalArrangement = Arrangement.spacedBy(itemSpacing)
            ) {
                items(artists, key = { "artist_${it.id}" }) { artist ->
                    MusicCard(
                        title = artist.name,
                        subtitle = artist.genre.ifBlank { strings["artists"] },
                        artworkUrl = artist.coverUrl,
                        isCircular = true,
                        onClick = { onOpenArtist(artist.id, artist.name) }
                    )
                }
            }
        }
    }
}

/**
 * Emits a horizontal carousel of featured chart albums onto a [LazyListScope].
 */
private fun LazyListScope.topAlbumsShelf(
    albums: List<Album>,
    sidePad: Dp,
    itemSpacing: Dp,
    onOpenAlbum: (String) -> Unit
) {
    item(key = "top_albums") {
        val strings = LocalStrings.current
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text(
                text = strings["top_albums_header"],
                style = MaterialTheme.typography.headlineSmall,
                color = IvidsColorTokens.ChalkInk,
                modifier = Modifier.padding(horizontal = sidePad)
            )
            IvidsCarouselRow(
                contentPadding = PaddingValues(horizontal = sidePad),
                horizontalArrangement = Arrangement.spacedBy(itemSpacing)
            ) {
                items(albums, key = { "album_${it.id}" }) { album ->
                    MusicCard(
                        title = album.title,
                        subtitle = album.artist,
                        artworkUrl = album.coverUrl,
                        onClick = { onOpenAlbum(album.id) }
                    )
                }
            }
        }
    }
}

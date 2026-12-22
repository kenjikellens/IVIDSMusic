package com.kenjigames.ividsmusic.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.key
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kenjigames.ividsmusic.domain.model.Track
import com.kenjigames.ividsmusic.ui.i18n.LocalStrings
import com.kenjigames.ividsmusic.ui.theme.IvidsColorTokens
import com.kenjigames.ividsmusic.ui.theme.LocalLayoutMetrics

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

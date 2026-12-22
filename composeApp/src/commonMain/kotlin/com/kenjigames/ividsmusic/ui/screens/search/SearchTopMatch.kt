package com.kenjigames.ividsmusic.ui.screens.search

import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kenjigames.ividsmusic.domain.model.Album
import com.kenjigames.ividsmusic.domain.model.Artist
import com.kenjigames.ividsmusic.domain.model.Track
import com.kenjigames.ividsmusic.ui.components.IvidsHoverStyle
import com.kenjigames.ividsmusic.ui.components.IvidsPlayCircleButton
import com.kenjigames.ividsmusic.ui.components.MediaArtworkBox
import com.kenjigames.ividsmusic.ui.components.TrackActionsFactory
import com.kenjigames.ividsmusic.ui.components.TrackDisplayStyle
import com.kenjigames.ividsmusic.ui.components.TrackItem
import com.kenjigames.ividsmusic.ui.components.TrackItemState
import com.kenjigames.ividsmusic.ui.components.ividsHoverZoom
import com.kenjigames.ividsmusic.ui.components.ividsPressRipple
import com.kenjigames.ividsmusic.ui.components.ividsTouchFeedback
import com.kenjigames.ividsmusic.ui.i18n.LocalStrings
import com.kenjigames.ividsmusic.ui.player.PlayerUiState
import com.kenjigames.ividsmusic.ui.player.PlayerViewModel
import com.kenjigames.ividsmusic.ui.theme.IvidsColorTokens
import com.kenjigames.ividsmusic.ui.theme.tvFocusable

/** Best-match entity resolved for the desktop Top Result hero card. */
internal sealed interface TopSearchMatch {
    data class ArtistMatch(val artist: Artist) : TopSearchMatch
    data class SongMatch(val track: Track) : TopSearchMatch
    data class AlbumMatch(val album: Album) : TopSearchMatch
}

/**
 * Renders the Desktop 2-column Top Result hero card alongside the top 4 matching songs.
 */
@Composable
internal fun SearchTopSplitSection(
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
internal fun resolveTopSearchMatch(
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
internal fun TopResultHeroCard(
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

package com.kenjigames.ividsmusic.ui.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kenjigames.ividsmusic.domain.model.Album
import com.kenjigames.ividsmusic.domain.model.Artist
import com.kenjigames.ividsmusic.domain.model.Track
import com.kenjigames.ividsmusic.ui.components.IvidsActionBar
import com.kenjigames.ividsmusic.ui.components.IvidsActionItem
import com.kenjigames.ividsmusic.ui.components.IvidsArtworkImage
import com.kenjigames.ividsmusic.ui.components.IvidsExpandChevronsIcon
import com.kenjigames.ividsmusic.ui.components.IvidsLoaderLayout
import com.kenjigames.ividsmusic.ui.components.IvidsLoaderStyle
import com.kenjigames.ividsmusic.ui.components.IvidsLoadingIndicator
import com.kenjigames.ividsmusic.ui.components.IvidsTonalPill
import com.kenjigames.ividsmusic.ui.i18n.LocalStrings
import com.kenjigames.ividsmusic.ui.player.PlayerUiState
import com.kenjigames.ividsmusic.ui.player.PlayerViewModel
import com.kenjigames.ividsmusic.ui.screens.queue.QueueContentPanel
import com.kenjigames.ividsmusic.ui.state.AsyncFieldState
import com.kenjigames.ividsmusic.ui.theme.IvidsColorTokens
import com.kenjigames.ividsmusic.ui.theme.IvidsTextStyles

/**
 * Contract for contextual subpage preview models rendered inside [DesktopFloatingSubpageCard].
 */
internal sealed interface SubpagePreviewSpec {
    val title: String

    /**
     * Returns whether this preview can expand into a full-screen detail route.
     */
    fun supportsExpand(): Boolean
}

/**
 * Immutable UI specification for a media entity preview (song, album, artist, or playlist)
 * rendered by [MediaSidePreview].
 */
@Immutable
internal data class MediaPreviewSpec(
    override val title: String,
    val eyebrow: String = "",
    val subtitle: String = "",
    val artworkUrl: String? = null,
    val isCircularArtwork: Boolean = false,
    val albumLine: String = "",
    val onAlbumClick: (() -> Unit)? = null,
    val metadataLine: String = "",
    val onSubtitleClick: (() -> Unit)? = null,
    val onMetadataClick: (() -> Unit)? = null,
    val actions: List<IvidsActionItem> = emptyList(),
    val descriptionState: AsyncFieldState<String> = AsyncFieldState.Empty,
    val onOpenLyrics: (() -> Unit)? = null,
    val albumTracks: List<Track> = emptyList(),
    val bottomArtistCard: Artist? = null,
    val onOpenArtistCard: ((String, String) -> Unit)? = null,
    val artistAlbums: List<Album> = emptyList(),
    val onOpenAlbumCard: ((String) -> Unit)? = null,
    val artistTopTracks: List<Track> = emptyList(),
    val onPlayTrack: ((Track, List<Track>) -> Unit)? = null,
    val onExpand: () -> Unit
) : SubpagePreviewSpec {
    /**
     * Media previews always support expanding into their full-screen detail route.
     */
    override fun supportsExpand(): Boolean = true
}

/**
 * Immutable UI specification for the live playback queue preview rendered by [QueueSidePreview].
 */
@Immutable
internal data class QueuePreviewSpec(
    override val title: String,
    val playerState: PlayerUiState,
    val onExpand: () -> Unit
) : SubpagePreviewSpec {
    /**
     * Queue previews always support expanding into the full-screen [QueueScreen].
     */
    override fun supportsExpand(): Boolean = true
}

/**
 * Represents the asynchronous loading state of a [MediaPreviewSpec] builder helper.
 */
internal sealed interface PreviewLoadResult {
    /**
     * Indicates that entity metadata is still loading.
     */
    data object Loading : PreviewLoadResult

    /**
     * Indicates that no entity could be resolved, displaying [message].
     */
    data class Empty(val message: String) : PreviewLoadResult

    /**
     * Indicates that [spec] is ready to render via [MediaSidePreview].
     */
    data class Ready(val spec: MediaPreviewSpec) : PreviewLoadResult
}

/**
 * Renders loading, empty, or [MediaSidePreview] states for a [PreviewLoadResult].
 */
@Composable
internal fun MediaPreviewSlot(result: PreviewLoadResult) {
    val strings = LocalStrings.current
    when (result) {
        PreviewLoadResult.Loading -> IvidsLoadingIndicator(
            style = IvidsLoaderStyle.Spinner(
                size = 36.dp,
                color = IvidsColorTokens.PrimaryCyan
            ),
            label = strings["loading"]
        )
        is PreviewLoadResult.Empty -> {
            Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                Text(result.message, color = IvidsColorTokens.SlateMuted)
            }
        }
        is PreviewLoadResult.Ready -> MediaSidePreview(spec = result.spec)
    }
}

/**
 * Renders any [MediaPreviewSpec] (song, album, artist, or playlist) inside [DesktopFloatingSubpageCard]
 * using [PreviewArtworkHeader], [IvidsActionBar], [PreviewTextSection], optional [LyricsPreviewSection],
 * and [OpenFullPageFooterButton].
 */
@Composable
private fun MediaSidePreview(spec: MediaPreviewSpec) {
    val strings = LocalStrings.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(start = 24.dp, end = 24.dp, top = 16.dp, bottom = 44.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        PreviewArtworkHeader(
            artworkUrl = spec.artworkUrl,
            eyebrow = spec.eyebrow,
            title = spec.title,
            primarySubtitle = spec.subtitle,
            onPrimarySubtitleClick = spec.onSubtitleClick,
            albumLine = spec.albumLine,
            onAlbumClick = spec.onAlbumClick,
            secondaryLine = spec.metadataLine,
            onSecondaryClick = spec.onMetadataClick,
            isCircularArtwork = spec.isCircularArtwork
        )

        if (spec.actions.isNotEmpty()) {
            IvidsActionBar(
                actions = spec.actions,
                iconOnly = false
            )
        }

        if (spec.onOpenLyrics != null) {
            IvidsTonalPill(
                onClick = spec.onOpenLyrics,
                baseColor = Color(0x1EFFFFFF),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = strings["lyrics"],
                    style = MaterialTheme.typography.labelLarge,
                    color = IvidsColorTokens.ChalkInk
                )
            }
        }

        if (spec.descriptionState !is AsyncFieldState.Empty) {
            PreviewTextSection(
                title = strings["description"],
                descriptionState = spec.descriptionState
            )
        }

        if (spec.albumTracks.isNotEmpty()) {
            SidebarOrderedTracksSection(
                tracks = spec.albumTracks,
                onPlayTrack = { track -> spec.onPlayTrack?.invoke(track, spec.albumTracks) }
            )
        }

        if (spec.bottomArtistCard != null && spec.onOpenArtistCard != null) {
            SidebarArtistCard(
                artist = spec.bottomArtistCard,
                onClick = { spec.onOpenArtistCard.invoke(spec.bottomArtistCard.id, spec.bottomArtistCard.name) }
            )
        }

        if (spec.artistAlbums.isNotEmpty() && spec.onOpenAlbumCard != null) {
            SidebarAlbumsListSection(
                title = strings["albums"],
                albums = spec.artistAlbums,
                onOpenAlbum = spec.onOpenAlbumCard
            )
        }

        if (spec.artistTopTracks.isNotEmpty()) {
            SidebarOrderedTracksSection(
                title = strings.format("songs_from_artist", "artist" to spec.title),
                tracks = spec.artistTopTracks,
                onPlayTrack = { track -> spec.onPlayTrack?.invoke(track, spec.artistTopTracks) }
            )
        }

        if (spec.supportsExpand()) {
            OpenFullPageFooterButton(onExpand = spec.onExpand)
        }
    }
}

/**
 * Renders the playback queue described by [spec] inside [DesktopFloatingSubpageCard] with blurred
 * active artwork and an [OpenFullPageFooterButton] to expand into [QueueScreen].
 */
@Composable
internal fun QueueSidePreview(
    spec: QueuePreviewSpec,
    playerViewModel: PlayerViewModel,
    onArtworkResolved: (String?) -> Unit
) {
    val coverUrl = spec.playerState.currentTrack?.coverUrl
    LaunchedEffect(coverUrl) {
        onArtworkResolved(coverUrl)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(start = 24.dp, end = 24.dp, top = 8.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        QueueContentPanel(
            playerState = spec.playerState,
            onJumpTo = playerViewModel::jumpToQueueIndex,
            onMoveTrack = playerViewModel::moveQueueTrack,
            onRemove = playerViewModel::removeFromQueue,
            onClear = playerViewModel::clearQueue,
            onToggleAutoplay = playerViewModel::toggleAutoplay,
            modifier = Modifier.weight(1f).fillMaxWidth()
        )
        if (spec.supportsExpand()) {
            OpenFullPageFooterButton(onExpand = spec.onExpand)
        }
    }
}

/**
 * Renders the centered artwork, eyebrow tag, title, and clickable artist/album links at the top of a preview card.
 */
@Composable
private fun PreviewArtworkHeader(
    artworkUrl: String?,
    eyebrow: String,
    title: String,
    primarySubtitle: String,
    onPrimarySubtitleClick: (() -> Unit)? = null,
    albumLine: String = "",
    onAlbumClick: (() -> Unit)? = null,
    secondaryLine: String = "",
    onSecondaryClick: (() -> Unit)? = null,
    isCircularArtwork: Boolean = false
) {
    val shape = if (isCircularArtwork) CircleShape else RoundedCornerShape(16.dp)
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(
            modifier = Modifier
                .size(156.dp)
                .clip(shape)
                .background(IvidsColorTokens.RecessedTrough),
            contentAlignment = Alignment.Center
        ) {
            IvidsArtworkImage(
                artworkUrl = artworkUrl,
                contentDescription = title,
                loaderSize = 44.dp,
                fallbackIcon = if (isCircularArtwork) Icons.Rounded.Person else Icons.Rounded.MusicNote,
                fallbackIconSize = 44.dp,
                modifier = Modifier.fillMaxSize()
            )
        }
        if (eyebrow.isNotBlank()) {
            Text(
                text = eyebrow.uppercase(),
                style = MaterialTheme.typography.labelSmall,
                color = IvidsColorTokens.PrimaryCyan
            )
        }
        Text(
            text = title,
            style = MaterialTheme.typography.headlineSmall,
            color = IvidsColorTokens.ChalkInk,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        if (primarySubtitle.isNotBlank()) {
            Text(
                text = primarySubtitle,
                style = MaterialTheme.typography.titleSmall,
                color = IvidsColorTokens.SlateMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = if (onPrimarySubtitleClick != null) {
                    Modifier.pointerHoverIcon(PointerIcon.Hand).clickable(onClick = onPrimarySubtitleClick)
                } else {
                    Modifier
                }
            )
        }
        if (albumLine.isNotBlank()) {
            com.kenjigames.ividsmusic.ui.components.InlineTextLink(
                text = albumLine,
                style = IvidsTextStyles.tabularBadge(),
                color = IvidsColorTokens.ChalkInk,
                enabled = onAlbumClick != null,
                onClick = { onAlbumClick?.invoke() }
            )
        }
        if (secondaryLine.isNotBlank()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = if (onSecondaryClick != null) {
                    Modifier.pointerHoverIcon(PointerIcon.Hand).clickable(onClick = onSecondaryClick)
                } else {
                    Modifier
                }
            ) {
                if (onSecondaryClick != null) {
                    Icon(Icons.Rounded.Album, null, tint = IvidsColorTokens.SlateMuted, modifier = Modifier.size(14.dp))
                }
                Text(
                    text = secondaryLine,
                    style = IvidsTextStyles.tabularBadge(),
                    color = IvidsColorTokens.SlateMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/**
 * Renders an editorial description section inside the floating side card using [descriptionState].
 */
@Composable
private fun PreviewTextSection(title: String, descriptionState: AsyncFieldState<String>) {
    val strings = LocalStrings.current
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            color = IvidsColorTokens.ChalkInk
        )
        when (descriptionState) {
            AsyncFieldState.Loading -> IvidsLoadingIndicator(
                style = IvidsLoaderStyle.Spinner(size = 15.dp),
                layout = IvidsLoaderLayout.INLINE_ROW,
                label = strings["loading"]
            )
            is AsyncFieldState.Ready -> com.kenjigames.ividsmusic.ui.components.ExpandableOverflowText(
                text = descriptionState.value,
                style = MaterialTheme.typography.bodyMedium,
                color = IvidsColorTokens.SlateMuted,
                moreLabel = strings["more"],
                collapsedMaxLines = 3,
                textAlign = TextAlign.Justify
            )
            AsyncFieldState.Empty -> Unit
        }
    }
}

/**
 * Renders numbered track rows in compact list style inside the Album or Artist floating sidebar.
 */
@Composable
private fun SidebarOrderedTracksSection(
    tracks: List<Track>,
    onPlayTrack: (Track) -> Unit,
    title: String? = null
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        if (!title.isNullOrBlank()) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = IvidsColorTokens.ChalkInk,
                modifier = Modifier.padding(bottom = 6.dp)
            )
        }
        tracks.forEachIndexed { idx, track ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .pointerHoverIcon(PointerIcon.Hand)
                    .clickable { onPlayTrack(track) }
                    .padding(horizontal = 8.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "${idx + 1}",
                    style = IvidsTextStyles.tabularBadge(),
                    color = IvidsColorTokens.SlateMuted,
                    modifier = Modifier.width(20.dp)
                )
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                    Text(
                        text = track.title,
                        style = MaterialTheme.typography.bodyMedium,
                        color = IvidsColorTokens.ChalkInk,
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
                if (track.durationSeconds > 0) {
                    Text(
                        text = formatSideDuration(track.durationSeconds),
                        style = IvidsTextStyles.tabularBadge(),
                        color = IvidsColorTokens.SlateMuted
                    )
                }
            }
        }
    }
}

/**
 * Renders the artist navigation card with circular portrait photo at the bottom of the Album sidebar.
 */
@Composable
private fun SidebarArtistCard(
    artist: Artist,
    onClick: () -> Unit
) {
    val strings = LocalStrings.current
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = IvidsColorTokens.GlassSurface,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .pointerHoverIcon(PointerIcon.Hand)
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(IvidsColorTokens.RecessedTrough),
                contentAlignment = Alignment.Center
            ) {
                IvidsArtworkImage(
                    artworkUrl = artist.coverUrl,
                    contentDescription = artist.name,
                    loaderSize = 20.dp,
                    fallbackIcon = Icons.Rounded.Person,
                    fallbackIconSize = 22.dp,
                    modifier = Modifier.fillMaxSize()
                )
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = strings["artists"].uppercase(),
                    style = MaterialTheme.typography.labelSmall,
                    color = IvidsColorTokens.PrimaryCyan
                )
                Text(
                    text = artist.name,
                    style = MaterialTheme.typography.titleSmall,
                    color = IvidsColorTokens.ChalkInk,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/**
 * Renders an artist's discography albums in compact list view inside the Artist floating sidebar.
 */
@Composable
private fun SidebarAlbumsListSection(
    title: String,
    albums: List<Album>,
    onOpenAlbum: (String) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            color = IvidsColorTokens.ChalkInk,
            modifier = Modifier.padding(bottom = 4.dp)
        )
        albums.forEach { album ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .pointerHoverIcon(PointerIcon.Hand)
                    .clickable { onOpenAlbum(album.id) }
                    .padding(horizontal = 6.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(IvidsColorTokens.RecessedTrough),
                    contentAlignment = Alignment.Center
                ) {
                    IvidsArtworkImage(
                        artworkUrl = album.coverUrl,
                        contentDescription = album.title,
                        loaderSize = 18.dp,
                        fallbackIcon = Icons.Rounded.Album,
                        fallbackIconSize = 20.dp,
                        modifier = Modifier.fillMaxSize()
                    )
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                    Text(
                        text = album.title,
                        style = MaterialTheme.typography.bodyMedium,
                        color = IvidsColorTokens.ChalkInk,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    album.releaseYear?.let { year ->
                        Text(
                            text = year.toString(),
                            style = IvidsTextStyles.tabularBadge(),
                            color = IvidsColorTokens.SlateMuted
                        )
                    }
                }
            }
        }
    }
}

/**
 * Action footer inside the floating side card letting the user expand to the full detail page.
 */
@Composable
private fun OpenFullPageFooterButton(onExpand: () -> Unit) {
    val strings = LocalStrings.current
    Spacer(modifier = Modifier.height(4.dp))
    IvidsTonalPill(
        onClick = onExpand,
        baseColor = Color(0x24FFFFFF),
        modifier = Modifier.fillMaxWidth()
    ) {
        IvidsExpandChevronsIcon(
            expanded = false,
            tint = IvidsColorTokens.ChalkInk,
            contentDescription = strings["open_full_page"],
            modifier = Modifier.size(16.dp)
        )
        Text(
            text = strings["open_full_page"],
            style = MaterialTheme.typography.labelLarge,
            color = IvidsColorTokens.ChalkInk
        )
    }
    Spacer(modifier = Modifier.height(8.dp))
}

/**
 * Applies smooth alpha-masked fade zones around all four edges of the viewport using
 * [BlendMode.DstIn] so scrolled text dissolves cleanly into the backdrop layer underneath.
 */
internal fun Modifier.fadingEdges(
    top: Dp = 16.dp,
    bottom: Dp = 40.dp,
    horizontal: Dp = 12.dp
): Modifier = this
    .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
    .drawWithContent {
        drawContent()
        if (size.width <= 0f || size.height <= 0f) return@drawWithContent

        val topFraction = (top.toPx() / size.height).coerceIn(0f, 0.35f)
        val bottomFraction = (bottom.toPx() / size.height).coerceIn(0f, 0.35f)
        if (topFraction > 0f || bottomFraction > 0f) {
            drawRect(
                brush = Brush.verticalGradient(
                    0f to Color.Transparent,
                    topFraction to Color.Black,
                    (1f - bottomFraction) to Color.Black,
                    1f to Color.Transparent
                ),
                blendMode = BlendMode.DstIn
            )
        }

        val sideFraction = (horizontal.toPx() / size.width).coerceIn(0f, 0.2f)
        if (sideFraction > 0f) {
            drawRect(
                brush = Brush.horizontalGradient(
                    0f to Color.Transparent,
                    sideFraction to Color.Black,
                    (1f - sideFraction) to Color.Black,
                    1f to Color.Transparent
                ),
                blendMode = BlendMode.DstIn
            )
        }
    }

/**
 * Formats integer seconds into `m:ss` for side-card track duration badges.
 */
internal fun formatSideDuration(seconds: Int): String {
    val mins = (seconds / 60).coerceAtLeast(0)
    val secs = (seconds % 60).coerceAtLeast(0)
    return "$mins:${secs.toString().padStart(2, '0')}"
}

package com.kenjigames.ividsmusic.ui.screens.profile

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.kenjigames.ividsmusic.domain.model.Playlist
import com.kenjigames.ividsmusic.domain.model.Track
import com.kenjigames.ividsmusic.domain.port.LibraryRepository
import com.kenjigames.ividsmusic.ui.components.BlurredArtworkBackdrop
import com.kenjigames.ividsmusic.ui.components.FramedScreenContainer
import com.kenjigames.ividsmusic.ui.components.IvidsCarouselRow
import com.kenjigames.ividsmusic.ui.components.IvidsHoverStyle
import com.kenjigames.ividsmusic.ui.components.IvidsPrimaryButton
import com.kenjigames.ividsmusic.ui.components.IvidsIconButton
import com.kenjigames.ividsmusic.ui.components.IvidsTonalPill
import com.kenjigames.ividsmusic.ui.components.MusicCard
import com.kenjigames.ividsmusic.ui.components.ToastController
import com.kenjigames.ividsmusic.ui.components.TrackActionsFactory
import com.kenjigames.ividsmusic.ui.components.TrackDisplayStyle
import com.kenjigames.ividsmusic.ui.components.TrackItem
import com.kenjigames.ividsmusic.ui.components.TrackItemState
import com.kenjigames.ividsmusic.ui.components.ividsSearchFieldColors
import com.kenjigames.ividsmusic.ui.components.rememberTrackActionsFactory
import com.kenjigames.ividsmusic.ui.components.rememberTrackPlaylistModalState
import com.kenjigames.ividsmusic.ui.i18n.LocalStrings
import com.kenjigames.ividsmusic.ui.player.PlayerViewModel
import com.kenjigames.ividsmusic.ui.theme.IvidsColorTokens
import com.kenjigames.ividsmusic.ui.theme.LocalLayoutMetrics
import com.kenjigames.ividsmusic.ui.theme.ividsScreenPadding

/**
 * Displays the framed listener profile page (max 900dp) with an avatar header, compact stat
 * tiles, and stacked carousels for recently played, top tracks, top artists, and top albums.
 */
@Composable
fun ProfileScreen(
    viewModel: ProfileViewModel,
    playerViewModel: PlayerViewModel,
    onOpenSongDetail: (String) -> Unit,
    onOpenArtist: (String, String) -> Unit,
    onOpenAlbum: (String, String) -> Unit,
    onPickAvatarImage: ((String?) -> Unit) -> Unit = { it(null) },
    modifier: Modifier = Modifier,
    playlists: List<Playlist> = emptyList(),
    libraryRepository: LibraryRepository? = null,
    toastController: ToastController? = null,
    onOpenSettings: (() -> Unit)? = null
) {
    val state by viewModel.uiState.collectAsState()
    val strings = LocalStrings.current
    val metrics = LocalLayoutMetrics.current
    val playlistModal = if (libraryRepository != null && toastController != null) {
        rememberTrackPlaylistModalState(playlists, libraryRepository, toastController)
    } else {
        null
    }
    val trackActions = rememberTrackActionsFactory(
        playerViewModel = playerViewModel,
        playlistModal = playlistModal,
        onOpenSongDetail = onOpenSongDetail,
        onOpenArtist = onOpenArtist
    )
    val displayName = state.profile.displayName.ifBlank { strings["listener"] }
    val avatarInitial = displayName.firstOrNull()?.uppercaseChar()?.toString() ?: "I"
    val avatarUri = state.profile.avatarUri

    if (state.isEditModalOpen) {
        AlertDialog(
            onDismissRequest = { viewModel.setEditModalOpen(false) },
            containerColor = IvidsColorTokens.GlassSurface,
            title = { Text(strings["profile_edit_title"], color = IvidsColorTokens.ChalkInk) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        ProfileAvatarBox(
                            avatarUrl = state.editAvatarUri,
                            initial = avatarInitial,
                            displayName = displayName,
                            size = 56.dp,
                            onClick = { onPickAvatarImage { uri -> if (!uri.isNullOrBlank()) viewModel.onEditAvatarChanged(uri) } }
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IvidsTonalPill(
                                onClick = {
                                    onPickAvatarImage { uri ->
                                        if (!uri.isNullOrBlank()) viewModel.onEditAvatarChanged(uri)
                                    }
                                },
                                baseColor = IvidsColorTokens.RecessedTrough,
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 7.dp)
                            ) {
                                Text(
                                    text = strings["profile_change_photo"],
                                    style = MaterialTheme.typography.labelLarge,
                                    color = IvidsColorTokens.ChalkInk,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                            if (state.editAvatarUri.isNotBlank()) {
                                IvidsTonalPill(
                                    onClick = { viewModel.onEditAvatarChanged("") },
                                    baseColor = IvidsColorTokens.RecessedTrough,
                                    hoverStyle = IvidsHoverStyle.DESTRUCTIVE,
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 7.dp)
                                ) {
                                    Text(
                                        text = strings["profile_remove_photo"],
                                        style = MaterialTheme.typography.labelLarge,
                                        color = IvidsColorTokens.SlateMuted,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                            }
                        }
                    }
                    OutlinedTextField(
                        value = state.editName,
                        onValueChange = viewModel::onEditNameChanged,
                        label = { Text(strings["profile_name_label"]) },
                        placeholder = { Text(strings["profile_name_placeholder"]) },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        colors = ividsSearchFieldColors(),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = state.editBio,
                        onValueChange = viewModel::onEditBioChanged,
                        label = { Text(strings["profile_bio_label"]) },
                        placeholder = { Text(strings["profile_bio_placeholder"]) },
                        maxLines = 3,
                        shape = RoundedCornerShape(14.dp),
                        colors = ividsSearchFieldColors(),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    TextButton(
                        onClick = { viewModel.setEditModalOpen(false) },
                        modifier = Modifier.height(40.dp),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp)
                    ) {
                        Text(strings["close"], color = IvidsColorTokens.SlateMuted)
                    }
                    IvidsPrimaryButton(
                        onClick = viewModel::saveProfile,
                        modifier = Modifier.height(40.dp),
                        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 0.dp)
                    ) {
                        Text(strings["profile_save"], color = IvidsColorTokens.ObsidianStage)
                    }
                }
            }
        )
    }

    FramedScreenContainer(
        maxWidth = 900.dp,
        modifier = modifier.fillMaxSize()
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = ividsScreenPadding(top = if (metrics.isCompactMobile) 10.dp else 24.dp),
            verticalArrangement = Arrangement.spacedBy(if (metrics.isCompactMobile) 14.dp else 22.dp)
        ) {
            if (metrics.isCompactMobile && onOpenSettings != null) {
                item(key = "mobile_profile_top_bar") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = strings["nav_you"],
                            style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                            color = IvidsColorTokens.ChalkInk
                        )
                        IvidsIconButton(
                            onClick = onOpenSettings,
                            size = 40.dp
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Settings,
                                contentDescription = strings["settings"],
                                tint = IvidsColorTokens.ChalkInk
                            )
                        }
                    }
                }
            }

            item(key = "profile_header") {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(if (metrics.isCompactMobile) 18.dp else 22.dp),
                    color = IvidsColorTokens.GlassSurface
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(if (metrics.isCompactMobile) 18.dp else 22.dp))
                    ) {
                        if (avatarUri.isNotBlank()) {
                            BlurredArtworkBackdrop(
                                artworkUrl = avatarUri,
                                tintColor = null,
                                scrimAlpha = 0.74f,
                                fallbackColor = IvidsColorTokens.GlassSurface,
                                modifier = Modifier.matchParentSize()
                            )
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(if (metrics.isCompactMobile) 16.dp else 22.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(if (metrics.isCompactMobile) 14.dp else 18.dp)
                        ) {
                            ProfileAvatarBox(
                                avatarUrl = avatarUri,
                                initial = avatarInitial,
                                displayName = displayName,
                                size = if (metrics.isCompactMobile) 56.dp else 68.dp,
                                onClick = { viewModel.setEditModalOpen(true) }
                            )
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = displayName,
                                    style = if (metrics.isCompactMobile) {
                                        MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)
                                    } else {
                                        MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold)
                                    },
                                    color = IvidsColorTokens.ChalkInk,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (state.profile.bio.isNotBlank()) {
                                    Text(
                                        text = state.profile.bio,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = IvidsColorTokens.SlateMuted,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Row(
                                    modifier = Modifier.padding(top = 6.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    IvidsPrimaryButton(
                                        onClick = { viewModel.setEditModalOpen(true) },
                                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Edit,
                                            contentDescription = null,
                                            tint = IvidsColorTokens.ObsidianStage,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Text(
                                            text = strings["edit_profile"],
                                            style = MaterialTheme.typography.labelLarge,
                                            color = IvidsColorTokens.ObsidianStage,
                                            maxLines = 1,
                                            softWrap = false
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            item(key = "profile_stats") {
                Row(
                    modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Max),
                    horizontalArrangement = Arrangement.spacedBy(if (metrics.isCompactMobile) 10.dp else 14.dp)
                ) {
                    ProfileStatCard(
                        value = state.likedCount.toString(),
                        label = strings["liked_songs"],
                        isCompact = metrics.isCompactMobile,
                        modifier = Modifier.weight(1f).fillMaxHeight()
                    )
                    ProfileStatCard(
                        value = state.playlistCount.toString(),
                        label = strings["playlists"],
                        isCompact = metrics.isCompactMobile,
                        modifier = Modifier.weight(1f).fillMaxHeight()
                    )
                    ProfileStatCard(
                        value = state.minutesPlayed.toString(),
                        label = strings["minutes_played"],
                        isCompact = metrics.isCompactMobile,
                        modifier = Modifier.weight(1f).fillMaxHeight()
                    )
                }
            }

            val hasListeningHistory = state.recentlyPlayed.isNotEmpty() ||
                state.mostPlayedTracks.isNotEmpty() ||
                state.topArtists.isNotEmpty() ||
                state.topAlbums.isNotEmpty()
            if (!hasListeningHistory) {
                item(key = "profile_empty") {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = IvidsColorTokens.GlassSurface,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = strings["no_history"],
                            style = MaterialTheme.typography.bodyMedium,
                            color = IvidsColorTokens.SlateMuted,
                            modifier = Modifier.padding(20.dp)
                        )
                    }
                }
            } else {
                if (state.recentlyPlayed.isNotEmpty()) {
                    item(key = "profile_recent") {
                        val tracks: List<Track> = state.recentlyPlayed.map { it.track }
                        ProfileTrackCarousel(
                            title = strings["recently_played"],
                            keyPrefix = "pr",
                            tracks = tracks,
                            trackActions = trackActions
                        )
                    }
                }

                if (state.mostPlayedTracks.isNotEmpty()) {
                    item(key = "profile_top_tracks") {
                        ProfileTrackCarousel(
                            title = strings["top_tracks_header"],
                            keyPrefix = "pt",
                            tracks = state.mostPlayedTracks,
                            trackActions = trackActions
                        )
                    }
                }

                if (state.topArtists.isNotEmpty()) {
                    item(key = "profile_top_artists") {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text(
                                text = strings["top_artists_header"],
                                style = MaterialTheme.typography.titleLarge,
                                color = IvidsColorTokens.ChalkInk
                            )
                            IvidsCarouselRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(state.topArtists, key = { "pa_${it.id}_${it.name}" }) { artist ->
                                    MusicCard(
                                        title = artist.name,
                                        subtitle = strings["artists"],
                                        artworkUrl = artist.coverUrl,
                                        isCircular = true,
                                        onClick = { onOpenArtist(artist.id.ifBlank { artist.name }, artist.name) }
                                    )
                                }
                            }
                        }
                    }
                }

                if (state.topAlbums.isNotEmpty()) {
                    item(key = "profile_top_albums") {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text(
                                text = strings["top_albums_header"],
                                style = MaterialTheme.typography.titleLarge,
                                color = IvidsColorTokens.ChalkInk
                            )
                            IvidsCarouselRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(state.topAlbums, key = { "pal_${it.id}_${it.title}" }) { album ->
                                    MusicCard(
                                        title = album.title,
                                        subtitle = album.artist,
                                        artworkUrl = album.coverUrl,
                                        onClick = {
                                            if (album.id.isNotBlank()) {
                                                onOpenAlbum(album.id, album.title)
                                            } else {
                                                onOpenSongDetail(album.leadTrack.id)
                                            }
                                        },
                                        onPlayClick = { playerViewModel.playTrack(album.leadTrack, listOf(album.leadTrack)) }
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
 * Renders the circular listener avatar using [avatarUrl] or falls back to [initial], opening
 * avatar selection or profile editing on click.
 */
@Composable
private fun ProfileAvatarBox(
    avatarUrl: String,
    initial: String,
    displayName: String,
    size: Dp,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .background(IvidsColorTokens.PrimaryCyan.copy(alpha = 0.16f))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        if (avatarUrl.isNotBlank()) {
            com.kenjigames.ividsmusic.ui.components.IvidsArtworkImage(
                artworkUrl = avatarUrl,
                contentDescription = displayName,
                loaderSize = (size * 0.42f).coerceIn(18.dp, 40.dp),
                fallbackIcon = null,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Text(
                text = initial,
                style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                color = IvidsColorTokens.PrimaryCyan
            )
        }
    }
}

/**
 * Renders a titled horizontal carousel of playable [TrackItem] cards inside [ProfileScreen].
 */
@Composable
private fun ProfileTrackCarousel(
    title: String,
    keyPrefix: String,
    tracks: List<Track>,
    trackActions: TrackActionsFactory
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            color = IvidsColorTokens.ChalkInk
        )
        IvidsCarouselRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(tracks, key = { "${keyPrefix}_${it.id}" }) { track ->
                TrackItem(
                    state = TrackItemState(track = track),
                    style = TrackDisplayStyle.CARD,
                    actions = trackActions.forTrack(track, tracks)
                )
            }
        }
    }
}

/**
 * Renders a borderless tabular numeric metric tile inside [ProfileScreen]'s stats grid with
 * centered labels and uniform row height.
 */
@Composable
private fun ProfileStatCard(
    value: String,
    label: String,
    isCompact: Boolean = false,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        color = IvidsColorTokens.GlassSurface
    ) {
        Column(
            modifier = Modifier.fillMaxSize().padding(if (isCompact) 12.dp else 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically)
        ) {
            Text(
                text = value,
                style = (if (isCompact) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.headlineMedium)
                    .copy(fontFeatureSettings = "tnum", fontWeight = FontWeight.Bold),
                color = IvidsColorTokens.PrimaryCyan
            )
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall,
                color = IvidsColorTokens.SlateMuted,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

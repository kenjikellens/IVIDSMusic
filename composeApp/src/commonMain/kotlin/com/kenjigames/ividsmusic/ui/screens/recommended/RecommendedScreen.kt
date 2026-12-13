package com.kenjigames.ividsmusic.ui.screens.recommended

import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.kenjigames.ividsmusic.domain.model.Playlist
import com.kenjigames.ividsmusic.domain.model.RecommendationEraFilter
import com.kenjigames.ividsmusic.domain.model.ScoreEntityType
import com.kenjigames.ividsmusic.domain.model.Track
import com.kenjigames.ividsmusic.domain.port.LibraryRepository
import com.kenjigames.ividsmusic.ui.components.FramedScreenContainer
import com.kenjigames.ividsmusic.ui.components.IvidsCarouselRow
import com.kenjigames.ividsmusic.ui.components.IvidsLoaderStyle
import com.kenjigames.ividsmusic.ui.components.IvidsLoadingIndicator
import com.kenjigames.ividsmusic.ui.components.IvidsPrimaryButton
import com.kenjigames.ividsmusic.ui.components.IvidsTonalPill
import com.kenjigames.ividsmusic.ui.components.LivingAlbumHero
import com.kenjigames.ividsmusic.ui.components.ToastController
import com.kenjigames.ividsmusic.ui.components.TrackDisplayStyle
import com.kenjigames.ividsmusic.ui.components.TrackItem
import com.kenjigames.ividsmusic.ui.components.TrackItemState
import com.kenjigames.ividsmusic.ui.components.rememberTrackActionsFactory
import com.kenjigames.ividsmusic.ui.components.rememberTrackPlaylistModalState
import com.kenjigames.ividsmusic.ui.i18n.LocalStrings
import com.kenjigames.ividsmusic.ui.player.PlayerViewModel
import com.kenjigames.ividsmusic.ui.theme.IvidsColorTokens
import com.kenjigames.ividsmusic.ui.theme.LocalLayoutMetrics
import com.kenjigames.ividsmusic.ui.theme.ividsScreenPadding
import com.kenjigames.ividsmusic.ui.theme.tvFocusable

/**
 * Displays the personalized For You feed inside a framed viewport (max 1360dp) using adaptive
 * mobile gutters, clickable interest pills, Discovery Mix, Genre Fusion, and Taste Match shelves.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RecommendedScreen(
    viewModel: RecommendedViewModel,
    playerViewModel: PlayerViewModel,
    onOpenSongDetail: (String) -> Unit,
    onOpenArtist: (String, String) -> Unit,
    onSearchTopic: (String) -> Unit,
    onExploreMusic: () -> Unit,
    modifier: Modifier = Modifier,
    playlists: List<Playlist> = emptyList(),
    libraryRepository: LibraryRepository? = null,
    toastController: ToastController? = null,
    onOpenTasteQuiz: (() -> Unit)? = null
) {
    val state by viewModel.uiState.collectAsState()
    val playerState by playerViewModel.uiState.collectAsState()
    val strings = LocalStrings.current
    val metrics = LocalLayoutMetrics.current
    var displayStyle by remember { mutableStateOf(TrackDisplayStyle.CARD) }
    val playlistModal = if (libraryRepository != null && toastController != null) {
        rememberTrackPlaylistModalState(playlists, libraryRepository, toastController)
    } else {
        null
    }
    val trackActions = rememberTrackActionsFactory(
        playerViewModel = playerViewModel,
        playlistModal = playlistModal,
        onOpenSongDetail = onOpenSongDetail,
        onOpenArtist = onOpenArtist,
        onNotInterestedTrack = { track -> viewModel.hideTrack(track.id) }
    )

    FramedScreenContainer(
        modifier = modifier.fillMaxSize()
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = ividsScreenPadding(top = 22.dp),
            verticalArrangement = Arrangement.spacedBy(24.dp)
        ) {
            item(key = "rec_hero") {
                LivingAlbumHero(
                    eyebrow = strings["nav_foryou"],
                    title = strings["nav_foryou"],
                    subtitle = strings["foryou_desc"],
                    artworkUrl = state.feed.discoveryMix.firstOrNull()?.coverUrl,
                    primaryActionLabel = strings["refresh_taste"],
                    onPrimaryAction = viewModel::refresh,
                    secondaryActionLabel = if (onOpenTasteQuiz != null) strings["taste_quiz_cta"] else null,
                    onSecondaryAction = onOpenTasteQuiz
                )
            }

            if (state.topInterests.isNotEmpty()) {
                item(key = "rec_interests") {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        state.topInterests.forEach { score ->
                            IvidsTonalPill(
                                onClick = {
                                    if (score.entityType == ScoreEntityType.ARTIST) {
                                        onOpenArtist(score.entityId, score.displayName)
                                    } else {
                                        onSearchTopic(score.displayName)
                                    }
                                },
                                baseColor = IvidsColorTokens.GlassSurface,
                                hoverColor = IvidsColorTokens.GlassHover,
                                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 9.dp)
                            ) {
                                Text(
                                    text = "${score.displayName} (${score.score})",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = IvidsColorTokens.ChalkInk
                                )
                            }
                        }
                    }
                }
            }

            item(key = "rec_era_filters") {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    RecommendationEraFilter.entries.forEach { filter ->
                        val selected = state.selectedEraFilter == filter
                        val labelKey = when (filter) {
                            RecommendationEraFilter.ALL -> "era_filter_all"
                            RecommendationEraFilter.RECENT -> "era_filter_recent"
                            RecommendationEraFilter.MODERN_2010S -> "era_filter_modern"
                            RecommendationEraFilter.CLASSIC_PRE_2005 -> "era_filter_classic"
                        }
                        IvidsTonalPill(
                            onClick = { viewModel.selectEraFilter(filter) },
                            baseColor = if (selected) IvidsColorTokens.PrimaryCyan.copy(alpha = 0.18f) else IvidsColorTokens.RecessedTrough,
                            hoverColor = if (selected) IvidsColorTokens.PrimaryCyan.copy(alpha = 0.28f) else IvidsColorTokens.GlassHover,
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 7.dp)
                        ) {
                            Text(
                                text = strings[labelKey],
                                style = MaterialTheme.typography.labelMedium,
                                color = if (selected) IvidsColorTokens.PrimaryCyan else IvidsColorTokens.ChalkInk
                            )
                        }
                    }
                }
            }

            if (state.isLoading) {
                item(key = "rec_loading") {
                    IvidsLoadingIndicator(
                        style = IvidsLoaderStyle.Spinner(
                            size = 36.dp,
                            color = IvidsColorTokens.PrimaryCyan
                        ),
                        label = strings["loading_recommendations"]
                    )
                }
            } else if (!state.feed.hasHistory) {
                item(key = "rec_empty") {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = IvidsColorTokens.GlassSurface,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(32.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(Icons.Rounded.AutoAwesome, null, tint = IvidsColorTokens.ChalkInk, modifier = Modifier.size(46.dp))
                            Text(strings["foryou_empty_title"], style = MaterialTheme.typography.titleLarge, color = IvidsColorTokens.ChalkInk)
                            Text(strings["foryou_empty_desc"], style = MaterialTheme.typography.bodyMedium, color = IvidsColorTokens.SlateMuted)
                            Spacer(modifier = Modifier.height(4.dp))
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                if (onOpenTasteQuiz != null) {
                                    IvidsPrimaryButton(onClick = onOpenTasteQuiz) {
                                        Icon(
                                            imageVector = Icons.Rounded.AutoAwesome,
                                            contentDescription = null,
                                            tint = IvidsColorTokens.ObsidianStage,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Text(strings["taste_quiz_cta"], color = IvidsColorTokens.ObsidianStage)
                                    }
                                }
                                IvidsTonalPill(
                                    onClick = onExploreMusic,
                                    baseColor = IvidsColorTokens.RecessedTrough,
                                    hoverColor = IvidsColorTokens.GlassHover,
                                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp)
                                ) {
                                    Text(strings["explore_music"], color = IvidsColorTokens.ChalkInk)
                                }
                            }
                        }
                    }
                }
            } else {
                val sections = buildList<Pair<String, List<Track>>> {
                    if (state.feed.discoveryMix.isNotEmpty()) {
                        add(strings["discovery_mix"] to state.feed.discoveryMix)
                    }
                    val gfNames = state.feed.genreFusionNames
                    val gfTitle = when {
                        gfNames.size >= 2 -> strings.format("genre_fusion_pair", "genre1" to gfNames[0], "genre2" to gfNames[1])
                        gfNames.size == 1 -> strings.format("genre_fusion_single", "genre" to gfNames[0])
                        else -> state.feed.genreFusionTitle
                    }
                    if (!gfTitle.isNullOrBlank() && state.feed.genreFusionTracks.isNotEmpty()) {
                        add(gfTitle to state.feed.genreFusionTracks)
                    }
                    val tmArtists = state.feed.tasteMatchArtists
                    val tmTitle = when {
                        tmArtists.size > 2 -> strings.format("best_of_artists_more", "artist1" to tmArtists[0], "artist2" to tmArtists[1])
                        tmArtists.size == 2 -> strings.format("best_of_artists", "artist1" to tmArtists[0], "artist2" to tmArtists[1])
                        tmArtists.size == 1 -> strings.format("more_from_artist", "artist" to tmArtists[0])
                        else -> state.feed.tasteMatchTitle
                    }
                    if (!tmTitle.isNullOrBlank() && state.feed.tasteMatchTracks.isNotEmpty()) {
                        add(tmTitle to state.feed.tasteMatchTracks)
                    }
                }
                itemsIndexed(sections, key = { _, (title, _) -> "rec_$title" }) { idx, (title, tracks) ->
                    com.kenjigames.ividsmusic.ui.components.TrackListSection(
                        tracks = tracks,
                        currentTrackId = playerState.currentTrack?.id,
                        likedIds = state.likedIds,
                        downloadedIds = state.downloadedIds,
                        trackActions = trackActions,
                        title = title,
                        style = displayStyle,
                        onStyleChange = if (idx == 0) { { displayStyle = it } } else null
                    )
                }
            }
        }
    }
}

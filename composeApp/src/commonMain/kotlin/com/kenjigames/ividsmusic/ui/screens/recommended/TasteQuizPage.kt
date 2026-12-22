package com.kenjigames.ividsmusic.ui.screens.recommended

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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material.icons.rounded.ThumbDown
import androidx.compose.material.icons.rounded.ThumbUp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kenjigames.ividsmusic.domain.model.Artist
import com.kenjigames.ividsmusic.domain.model.TasteQuizAnswer
import com.kenjigames.ividsmusic.domain.model.TasteQuizQuestion
import com.kenjigames.ividsmusic.domain.model.TasteSentiment
import com.kenjigames.ividsmusic.domain.model.Track
import com.kenjigames.ividsmusic.ui.components.FramedScreenContainer
import com.kenjigames.ividsmusic.ui.components.IvidsArtworkImage
import com.kenjigames.ividsmusic.ui.components.IvidsExpandChevronsIcon
import com.kenjigames.ividsmusic.ui.components.IvidsHoverStyle
import com.kenjigames.ividsmusic.ui.components.IvidsIconButton
import com.kenjigames.ividsmusic.ui.components.IvidsLoaderLayout
import com.kenjigames.ividsmusic.ui.components.IvidsLoaderStyle
import com.kenjigames.ividsmusic.ui.components.IvidsLoadingIndicator
import com.kenjigames.ividsmusic.ui.components.IvidsPlayCircleButton
import com.kenjigames.ividsmusic.ui.components.IvidsPrimaryButton
import com.kenjigames.ividsmusic.ui.components.IvidsTonalPill
import com.kenjigames.ividsmusic.ui.components.LocalExpandedSubpageCollapse
import com.kenjigames.ividsmusic.ui.components.ividsSearchFieldColors
import com.kenjigames.ividsmusic.ui.i18n.LocalStrings
import com.kenjigames.ividsmusic.ui.player.PlayerUiState
import com.kenjigames.ividsmusic.ui.player.PlayerViewModel
import com.kenjigames.ividsmusic.ui.screens.IvidsSubpage
import com.kenjigames.ividsmusic.ui.theme.IvidsColorTokens
import com.kenjigames.ividsmusic.ui.theme.ividsScreenPadding

/**
 * Object-oriented Interest Test page implementing [IvidsSubpage] for both Desktop's floating right
 * sidebar (`isSidebar = true`) and full-screen Mobile/Desktop presentation (`isSidebar = false`).
 * Provides icon-only Like/Dislike/Skip controls, clear play/pause track preview, 1..5 star ratings,
 * and early Save & Upgrade persistence.
 */
class TasteQuizPage(
    private val viewModel: TasteQuizViewModel,
    private val playerViewModel: PlayerViewModel,
    private val onArtworkResolved: (String?) -> Unit = {},
    private val onCompleted: (appliedCount: Int) -> Unit
) : IvidsSubpage {

    /**
     * Renders the active calibration question, progress bar, icon-only controls, and Save & Upgrade footer
     * adapted cleanly for sidebar or full-screen mode.
     */
    @Composable
    override fun Render(isSidebar: Boolean, modifier: Modifier) {
        val state by viewModel.uiState.collectAsState()
        val playerState by playerViewModel.transportState.collectAsState(initial = playerViewModel.uiState.value)
        val strings = LocalStrings.current
        val onCollapseExpanded = LocalExpandedSubpageCollapse.current

        LaunchedEffect(viewModel) {
            viewModel.ensureLoaded()
        }

        val activeArtwork = when (val q = state.currentQuestion) {
            is TasteQuizQuestion.GenreQuestion -> q.artworkUrl
            is TasteQuizQuestion.ArtistQuestion -> q.artist.coverUrl
            is TasteQuizQuestion.TrackRatingQuestion -> q.track.coverUrl
            null -> null
        }
        LaunchedEffect(activeArtwork) {
            onArtworkResolved(activeArtwork)
        }

        val bodyContent: @Composable (Modifier) -> Unit = { containerModifier ->
            Column(
                modifier = containerModifier
                    .verticalScroll(rememberScrollState())
                    .padding(
                        horizontal = if (isSidebar) 22.dp else 24.dp,
                        vertical = if (isSidebar) 14.dp else 24.dp
                    ),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(if (isSidebar) 18.dp else 24.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().widthIn(max = 560.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AutoAwesome,
                            contentDescription = null,
                            tint = IvidsColorTokens.PrimaryCyan,
                            modifier = Modifier.size(22.dp)
                        )
                        Column {
                            Text(
                                text = strings["taste_quiz_title"],
                                style = MaterialTheme.typography.titleLarge,
                                color = IvidsColorTokens.ChalkInk
                            )
                            if (state.questions.isNotEmpty()) {
                                Text(
                                    text = strings.format(
                                        "taste_quiz_question_number",
                                        "current" to (state.currentIndex + 1).toString()
                                    ),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = IvidsColorTokens.SlateMuted
                                )
                            }
                        }
                    }
                    if (!isSidebar && onCollapseExpanded != null) {
                        IvidsIconButton(onClick = onCollapseExpanded, size = 38.dp) {
                            IvidsExpandChevronsIcon(
                                expanded = true,
                                tint = IvidsColorTokens.ChalkInk,
                                contentDescription = strings["collapse"],
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }

                RenderArtistSeedSearchSection(
                    query = state.artistSearchQuery,
                    results = state.artistSearchResults,
                    isSearching = state.isSearchingArtists,
                    addedSeeds = state.addedSeedArtists,
                    onQueryChange = viewModel::updateArtistSearchQuery,
                    onClearQuery = viewModel::clearArtistSearch,
                    onAddSeed = viewModel::addSeedArtist,
                    onRemoveSeed = viewModel::removeSeedArtist
                )

                when {
                    state.isLoading -> IvidsLoadingIndicator(
                        style = IvidsLoaderStyle.Spinner(
                            size = 34.dp,
                            color = IvidsColorTokens.PrimaryCyan
                        ),
                        label = strings["loading"]
                    )

                    state.errorMessage != null && state.questions.isEmpty() -> Column(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = state.errorMessage.orEmpty(),
                            style = MaterialTheme.typography.bodyMedium,
                            color = IvidsColorTokens.DangerCoral,
                            textAlign = TextAlign.Center
                        )
                        IvidsPrimaryButton(onClick = viewModel::startFreshSession) {
                            Text(strings["retry"], color = IvidsColorTokens.ObsidianStage)
                        }
                    }

                    state.currentQuestion != null -> RenderQuestionCard(
                        question = state.currentQuestion!!,
                        existingAnswer = state.answers[state.currentQuestion!!.id],
                        playerState = playerState,
                        isSidebar = isSidebar
                    )
                }

                Spacer(modifier = Modifier.height(4.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (state.currentIndex > 0) {
                        IvidsIconButton(
                            onClick = viewModel::previousQuestion,
                            size = 44.dp
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = strings["back"],
                                tint = IvidsColorTokens.ChalkInk,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                    if (state.currentQuestion != null) {
                        IvidsTonalPill(
                            onClick = viewModel::skipCurrent,
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.SkipNext,
                                contentDescription = null,
                                tint = IvidsColorTokens.ChalkInk,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = strings["taste_quiz_skip"],
                                style = MaterialTheme.typography.labelLarge,
                                color = IvidsColorTokens.ChalkInk
                            )
                        }
                    }

                    IvidsPrimaryButton(
                        onClick = { viewModel.saveAndFinish(onCompleted) },
                        enabled = state.canSave,
                        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp)
                    ) {
                        if (state.isSaving) {
                            IvidsLoadingIndicator(
                                style = IvidsLoaderStyle.Spinner(
                                    size = 15.dp,
                                    color = IvidsColorTokens.ObsidianStage,
                                    trackColor = IvidsColorTokens.ObsidianStage.copy(alpha = 0.25f)
                                ),
                                layout = IvidsLoaderLayout.INLINE_ROW,
                                label = strings["loading"],
                                labelColor = IvidsColorTokens.ObsidianStage
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = null,
                                tint = IvidsColorTokens.ObsidianStage,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = strings["taste_quiz_save_finish"],
                                style = MaterialTheme.typography.labelLarge,
                                color = IvidsColorTokens.ObsidianStage
                            )
                        }
                    }
                }
            }
        }

        if (isSidebar) {
            bodyContent(modifier.fillMaxSize())
        } else {
            FramedScreenContainer(modifier = modifier.fillMaxSize()) {
                Box(
                    modifier = Modifier.fillMaxSize().padding(ividsScreenPadding(top = 8.dp)),
                    contentAlignment = Alignment.TopCenter
                ) {
                    bodyContent(Modifier.fillMaxWidth().widthIn(max = 620.dp))
                }
            }
        }
    }

    /**
     * Renders the polymorphic [TasteQuizQuestion] visual card (`Genre`, `Artist`, or `Track` with overlaid
     * Play/Pause preview button and 1..5 star selector).
     */
    @Composable
    private fun RenderQuestionCard(
        question: TasteQuizQuestion,
        existingAnswer: TasteQuizAnswer?,
        playerState: PlayerUiState,
        isSidebar: Boolean
    ) {
        val strings = LocalStrings.current
        val artworkSize = if (isSidebar) 144.dp else 176.dp

        Column(
            modifier = Modifier.fillMaxWidth().widthIn(max = 560.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            when (question) {
                is TasteQuizQuestion.GenreQuestion -> {
                    Box(
                        modifier = Modifier
                            .size(artworkSize)
                            .clip(RoundedCornerShape(22.dp))
                            .background(IvidsColorTokens.RecessedTrough),
                        contentAlignment = Alignment.Center
                    ) {
                        IvidsArtworkImage(
                            artworkUrl = question.artworkUrl,
                            contentDescription = question.genreName,
                            loaderSize = 42.dp,
                            fallbackIcon = Icons.Rounded.MusicNote,
                            fallbackIconSize = 48.dp,
                            modifier = Modifier.matchParentSize()
                        )
                    }
                    Text(
                        text = strings["taste_quiz_q_genre"],
                        style = MaterialTheme.typography.bodyMedium,
                        color = IvidsColorTokens.SlateMuted
                    )
                    Text(
                        text = question.genreName,
                        style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                        color = IvidsColorTokens.ChalkInk,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    val selected = (existingAnswer as? TasteQuizAnswer.GenreAnswer)?.sentiment
                    RenderBinarySentimentRow(
                        selected = selected,
                        onSelect = { sentiment ->
                            viewModel.submitAnswer(
                                TasteQuizAnswer.GenreAnswer(
                                    questionId = question.id,
                                    genreName = question.genreName,
                                    sentiment = sentiment
                                )
                            )
                        },
                        onDontKnow = viewModel::skipCurrent
                    )
                }

                is TasteQuizQuestion.ArtistQuestion -> {
                    Box(
                        modifier = Modifier
                            .size(artworkSize)
                            .clip(CircleShape)
                            .background(IvidsColorTokens.RecessedTrough),
                        contentAlignment = Alignment.Center
                    ) {
                        IvidsArtworkImage(
                            artworkUrl = question.artist.coverUrl,
                            contentDescription = question.artist.name,
                            loaderSize = 42.dp,
                            fallbackIcon = Icons.Rounded.Person,
                            fallbackIconSize = 52.dp,
                            modifier = Modifier.matchParentSize()
                        )
                    }
                    Text(
                        text = strings["taste_quiz_q_artist"],
                        style = MaterialTheme.typography.bodyMedium,
                        color = IvidsColorTokens.SlateMuted
                    )
                    Text(
                        text = question.artist.name,
                        style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                        color = IvidsColorTokens.ChalkInk,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    val selected = (existingAnswer as? TasteQuizAnswer.ArtistAnswer)?.sentiment
                    RenderBinarySentimentRow(
                        selected = selected,
                        onSelect = { sentiment ->
                            viewModel.submitAnswer(
                                TasteQuizAnswer.ArtistAnswer(
                                    questionId = question.id,
                                    artist = question.artist,
                                    sentiment = sentiment
                                )
                            )
                        },
                        onDontKnow = viewModel::skipCurrent
                    )
                }

                is TasteQuizQuestion.TrackRatingQuestion -> {
                    val track = question.track
                    val isCurrent = playerState.currentTrack?.id == track.id
                    val isPlayingTrack = isCurrent && playerState.isPlaying
                    val isBufferingTrack = isCurrent && playerState.isBuffering

                    Box(
                        modifier = Modifier.size(artworkSize),
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .clip(RoundedCornerShape(22.dp))
                                .background(IvidsColorTokens.RecessedTrough),
                            contentAlignment = Alignment.Center
                        ) {
                            IvidsArtworkImage(
                                artworkUrl = track.coverUrl,
                                contentDescription = track.title,
                                loaderSize = 42.dp,
                                fallbackIcon = Icons.Rounded.MusicNote,
                                fallbackIconSize = 52.dp,
                                modifier = Modifier.matchParentSize()
                            )
                        }
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(10.dp)
                        ) {
                            IvidsPlayCircleButton(
                                isPlaying = isPlayingTrack,
                                isBuffering = isBufferingTrack,
                                onClick = { toggleTrackPreview(track, isCurrent) },
                                contentDescription = strings["taste_quiz_preview"],
                                size = 50.dp,
                                iconSize = 26.dp
                            )
                        }
                    }

                    Text(
                        text = strings["taste_quiz_q_track"],
                        style = MaterialTheme.typography.bodyMedium,
                        color = IvidsColorTokens.SlateMuted
                    )
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = track.title,
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                            color = IvidsColorTokens.ChalkInk,
                            textAlign = TextAlign.Center,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = track.artist,
                            style = MaterialTheme.typography.bodyMedium,
                            color = IvidsColorTokens.SlateMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    val selectedStars = (existingAnswer as? TasteQuizAnswer.TrackStarAnswer)?.clampedStars() ?: 0
                    val hoveredFlags = remember(question.id) { mutableStateListOf(false, false, false, false, false) }
                    val hoveredStar = hoveredFlags.indexOfLast { it } + 1
                    val highlightedStars = if (hoveredStar > 0) hoveredStar else selectedStars
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        (1..5).forEach { star ->
                            val starInteraction = remember(question.id, star) { MutableInteractionSource() }
                            val isStarHovered by starInteraction.collectIsHoveredAsState()
                            LaunchedEffect(isStarHovered) {
                                hoveredFlags[star - 1] = isStarHovered
                            }
                            val active = star <= highlightedStars
                            IvidsIconButton(
                                onClick = {
                                    viewModel.submitAnswer(
                                        TasteQuizAnswer.TrackStarAnswer(
                                            questionId = question.id,
                                            track = track,
                                            stars = star
                                        )
                                    )
                                },
                                size = 46.dp,
                                hoverStyle = IvidsHoverStyle.PRIMARY_ACCENT,
                                modifier = Modifier.hoverable(starInteraction)
                            ) {
                                Icon(
                                    imageVector = if (active) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                                    contentDescription = "$star / 5",
                                    tint = if (active) IvidsColorTokens.PrimaryCyan else IvidsColorTokens.SlateMuted,
                                    modifier = Modifier.size(32.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    /**
     * Renders the inline artist search bar, borderless live search dropdown, and pinned seed artist chips
     * so listeners can immediately steer the adaptive calibration deck toward artists they love.
     */
    @OptIn(ExperimentalLayoutApi::class)
    @Composable
    private fun RenderArtistSeedSearchSection(
        query: String,
        results: List<Artist>,
        isSearching: Boolean,
        addedSeeds: List<Artist>,
        onQueryChange: (String) -> Unit,
        onClearQuery: () -> Unit,
        onAddSeed: (Artist) -> Unit,
        onRemoveSeed: (String) -> Unit
    ) {
        val strings = LocalStrings.current
        Column(
            modifier = Modifier.fillMaxWidth().widthIn(max = 560.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OutlinedTextField(
                value = query,
                onValueChange = onQueryChange,
                placeholder = {
                    Text(
                        text = strings["taste_quiz_search_artists_hint"],
                        style = MaterialTheme.typography.bodyMedium,
                        color = IvidsColorTokens.SlateMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = null,
                        tint = IvidsColorTokens.SlateMuted,
                        modifier = Modifier.size(20.dp)
                    )
                },
                trailingIcon = {
                    if (isSearching) {
                        IvidsLoadingIndicator(
                            style = IvidsLoaderStyle.Spinner(size = 16.dp, color = IvidsColorTokens.PrimaryCyan),
                            layout = IvidsLoaderLayout.INLINE_ROW
                        )
                    } else if (query.isNotEmpty()) {
                        IvidsIconButton(onClick = onClearQuery, size = 32.dp) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = strings["close"],
                                tint = IvidsColorTokens.SlateMuted,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                colors = ividsSearchFieldColors(),
                modifier = Modifier.fillMaxWidth()
            )

            if (query.trim().length >= 2 && !isSearching) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = IvidsColorTokens.GlassSurface,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if (results.isEmpty()) {
                        Text(
                            text = strings["taste_quiz_no_artists_found"],
                            style = MaterialTheme.typography.bodySmall,
                            color = IvidsColorTokens.SlateMuted,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
                        )
                    } else {
                        Column(modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                            results.forEach { artist ->
                                val rowInteraction = remember(artist.id) { MutableInteractionSource() }
                                val rowHovered by rowInteraction.collectIsHoveredAsState()
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .hoverable(rowInteraction)
                                        .background(if (rowHovered) IvidsColorTokens.GlassHover else androidx.compose.ui.graphics.Color.Transparent)
                                        .clickable { onAddSeed(artist) }
                                        .pointerHoverIcon(PointerIcon.Hand)
                                        .padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(36.dp)
                                            .clip(CircleShape)
                                            .background(IvidsColorTokens.RecessedTrough),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        IvidsArtworkImage(
                                            artworkUrl = artist.coverUrl,
                                            contentDescription = artist.name,
                                            loaderSize = 18.dp,
                                            fallbackIcon = Icons.Rounded.Person,
                                            fallbackIconSize = 20.dp,
                                            modifier = Modifier.matchParentSize()
                                        )
                                    }
                                    Text(
                                        text = artist.name,
                                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                        color = IvidsColorTokens.ChalkInk,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Icon(
                                        imageVector = Icons.Rounded.Add,
                                        contentDescription = strings["taste_quiz_like"],
                                        tint = IvidsColorTokens.PrimaryCyan,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (addedSeeds.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = strings["taste_quiz_seed_artists_label"],
                        style = MaterialTheme.typography.labelMedium,
                        color = IvidsColorTokens.SlateMuted
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        addedSeeds.forEach { artist ->
                            IvidsTonalPill(
                                onClick = { onRemoveSeed(artist.id) },
                                baseColor = IvidsColorTokens.PrimaryCyan.copy(alpha = 0.16f),
                                hoverColor = IvidsColorTokens.PrimaryCyan.copy(alpha = 0.26f),
                                hoverStyle = IvidsHoverStyle.PRIMARY_ACCENT,
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                            ) {
                                Text(
                                    text = artist.name,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = IvidsColorTokens.PrimaryCyan,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = strings["taste_quiz_remove_seed"],
                                    tint = IvidsColorTokens.PrimaryCyan,
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    /**
     * Toggles playback of [track] when already loaded in [playerViewModel], or starts it as a single-item preview.
     */
    private fun toggleTrackPreview(track: Track, isCurrent: Boolean) {
        if (isCurrent) {
            playerViewModel.togglePlayPause()
        } else {
            playerViewModel.playTrack(track, listOf(track))
        }
    }

    /**
     * Renders icon-only binary Dislike / Like circular action buttons with a "Don't know" pill underneath
     * for Genre and Artist questions.
     */
    @Composable
    private fun RenderBinarySentimentRow(
        selected: TasteSentiment?,
        onSelect: (TasteSentiment) -> Unit,
        onDontKnow: () -> Unit
    ) {
        val strings = LocalStrings.current
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(24.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = CircleShape,
                    color = if (selected == TasteSentiment.DISLIKE) {
                        IvidsColorTokens.DangerCoral.copy(alpha = 0.24f)
                    } else {
                        IvidsColorTokens.RecessedTrough
                    }
                ) {
                    IvidsIconButton(
                        onClick = { onSelect(TasteSentiment.DISLIKE) },
                        size = 58.dp,
                        hoverStyle = IvidsHoverStyle.DESTRUCTIVE
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ThumbDown,
                            contentDescription = strings["taste_quiz_dislike"],
                            tint = if (selected == TasteSentiment.DISLIKE) IvidsColorTokens.DangerCoral else IvidsColorTokens.ChalkInk,
                            modifier = Modifier.size(26.dp)
                        )
                    }
                }
                Surface(
                    shape = CircleShape,
                    color = if (selected == TasteSentiment.LIKE) {
                        IvidsColorTokens.PrimaryCyan.copy(alpha = 0.24f)
                    } else {
                        IvidsColorTokens.RecessedTrough
                    }
                ) {
                    IvidsIconButton(
                        onClick = { onSelect(TasteSentiment.LIKE) },
                        size = 58.dp,
                        hoverStyle = IvidsHoverStyle.PRIMARY_ACCENT
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ThumbUp,
                            contentDescription = strings["taste_quiz_like"],
                            tint = if (selected == TasteSentiment.LIKE) IvidsColorTokens.PrimaryCyan else IvidsColorTokens.ChalkInk,
                            modifier = Modifier.size(26.dp)
                        )
                    }
                }
            }
            IvidsTonalPill(
                onClick = onDontKnow,
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)
            ) {
                Text(
                    text = strings["taste_quiz_dont_know"],
                    style = MaterialTheme.typography.labelLarge,
                    color = IvidsColorTokens.SlateMuted
                )
            }
        }
    }
}

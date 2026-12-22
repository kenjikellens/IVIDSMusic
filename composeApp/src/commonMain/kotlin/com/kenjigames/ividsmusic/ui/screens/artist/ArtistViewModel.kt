package com.kenjigames.ividsmusic.ui.screens.artist

import androidx.compose.runtime.Immutable
import com.kenjigames.ividsmusic.domain.model.Album
import com.kenjigames.ividsmusic.domain.model.AppResult
import com.kenjigames.ividsmusic.domain.model.Artist
import com.kenjigames.ividsmusic.domain.model.MetadataEntityType
import com.kenjigames.ividsmusic.domain.model.Track
import com.kenjigames.ividsmusic.domain.model.getOrNull
import com.kenjigames.ividsmusic.domain.port.MusicDiscoveryRepository
import com.kenjigames.ividsmusic.domain.port.RichMetadataRepository
import com.kenjigames.ividsmusic.domain.usecase.RecommendationEngine
import com.kenjigames.ividsmusic.ui.BaseViewModel
import com.kenjigames.ividsmusic.ui.i18n.LocalizationManager
import com.kenjigames.ividsmusic.ui.state.AsyncFieldLoader
import com.kenjigames.ividsmusic.ui.state.AsyncFieldState
import kotlinx.coroutines.launch

/**
 * Immutable UI state for [ArtistDetailScreen] holding artist profile, top tracks, albums,
 * and related artists.
 */
@Immutable
data class ArtistUiState(
    val artist: Artist? = null,
    val topTracks: List<Track> = emptyList(),
    val albums: List<Album> = emptyList(),
    val relatedArtists: List<Artist> = emptyList(),
    val descriptionState: AsyncFieldState<String> = AsyncFieldState.Empty,
    val isLoading: Boolean = true,
    val isLikedArtist: Boolean = false,
    val errorMessage: String? = null
)

/**
 * Loads artist profile metadata, popular songs, discography albums, and related peers for
 * [ArtistDetailScreen] while recording artist discovery affinity in [RecommendationEngine].
 */
class ArtistViewModel(
    private val artistId: String,
    private val artistNameHint: String,
    private val discoveryRepository: MusicDiscoveryRepository,
    private val recommendationEngine: RecommendationEngine,
    private val richMetadataRepository: RichMetadataRepository? = null,
    private val localizationManager: LocalizationManager? = null
) : BaseViewModel<ArtistUiState>(ArtistUiState()) {

    fun recordFullPageVisit(artist: Artist) {
        scope.launch { recommendationEngine.recordArtistClick(artist.id, artist.name) }
    }

    init {
        load()
    }

    /**
     * Fetches metadata for both preview and full page. Only a full visit affects affinity.
     */
    fun load() {
        scope.launch {
            updateState { it.copy(isLoading = true, errorMessage = null) }
            when (val res = discoveryRepository.getArtistDetails(artistId, artistNameHint)) {
                is AppResult.Success -> {
                    val details = res.data
                    updateState {
                        it.copy(
                            artist = details.artist,
                            topTracks = details.topTracks,
                            albums = details.albums,
                            relatedArtists = details.relatedArtists,
                            isLoading = false,
                            errorMessage = null
                        )
                    }
                    val repo = richMetadataRepository
                    if (repo != null) {
                        val lang = localizationManager?.strings?.value?.language?.code ?: "en"
                        scope.launch {
                            updateState { it.copy(descriptionState = AsyncFieldState.Loading) }
                            val resolved = AsyncFieldLoader.loadText {
                                repo.getDescription(
                                    title = details.artist.name,
                                    artistHint = "",
                                    entityType = MetadataEntityType.ARTIST,
                                    languageCode = lang
                                ).getOrNull()
                            }
                            updateState { it.copy(descriptionState = resolved) }
                        }
                    }
                }
                is AppResult.Failure -> {
                    updateState { it.copy(isLoading = false, errorMessage = res.error.message) }
                }
            }
        }
    }

    /**
     * Records a +3 local interest score for the artist when the user likes them.
     */
    fun likeArtist() {
        val artist = uiState.value.artist ?: return
        updateState { it.copy(isLikedArtist = true) }
        scope.launch {
            recommendationEngine.recordLikeArtist(artist)
        }
    }
}

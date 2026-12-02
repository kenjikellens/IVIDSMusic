package com.kenjigames.ividsmusic.ui.screens.song

import androidx.compose.runtime.Immutable
import com.kenjigames.ividsmusic.domain.model.Album
import com.kenjigames.ividsmusic.domain.model.AppResult
import com.kenjigames.ividsmusic.domain.model.Artist
import com.kenjigames.ividsmusic.domain.model.MetadataEntityType
import com.kenjigames.ividsmusic.domain.model.Track
import com.kenjigames.ividsmusic.domain.model.getOrNull
import com.kenjigames.ividsmusic.domain.port.LibraryRepository
import com.kenjigames.ividsmusic.domain.port.MusicDiscoveryRepository
import com.kenjigames.ividsmusic.domain.port.RichMetadataRepository
import com.kenjigames.ividsmusic.ui.i18n.LocalizationManager
import com.kenjigames.ividsmusic.ui.state.AsyncFieldLoader
import com.kenjigames.ividsmusic.ui.state.AsyncFieldState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Immutable UI state for [SongDetailScreen] holding detailed track metadata, artist profile,
 * album context, editorial description, related tracks, and artist discography shelves.
 */
@Immutable
data class SongDetailUiState(
    val track: Track? = null,
    val artist: Artist? = null,
    val album: Album? = null,
    val descriptionState: AsyncFieldState<String> = AsyncFieldState.Empty,
    val artistAlbums: List<Album> = emptyList(),
    val similarTracks: List<Track> = emptyList(),
    val isLoading: Boolean = true,
    val errorMessage: String? = null
)

/**
 * Loads enriched track details, artist profile, album context, editorial description, similar
 * tracks, and artist discography for [SongDetailScreen].
 */
class SongDetailViewModel(
    private val trackId: String,
    private val discoveryRepository: MusicDiscoveryRepository,
    private val libraryRepository: LibraryRepository,
    private val richMetadataRepository: RichMetadataRepository? = null,
    private val localizationManager: LocalizationManager? = null
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val _uiState = MutableStateFlow(SongDetailUiState())

    /** Observable track detail state rendered by [SongDetailScreen]. */
    val uiState: StateFlow<SongDetailUiState> = _uiState.asStateFlow()

    init {
        load()
    }

    /**
     * Fetches track details from local SQLite first and remote API next, then loads artist profile,
     * album metadata, editorial description, and related tracks progressively as each completes.
     */
    fun load() {
        scope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            val localTrack = libraryRepository.getTrack(trackId)
            if (localTrack != null) {
                _uiState.update {
                    it.copy(
                        track = localTrack,
                        isLoading = false,
                        errorMessage = null
                    )
                }
            }

            val remoteRes = discoveryRepository.getTrackDetails(trackId)
            val resolvedTrack = remoteRes.getOrNull() ?: localTrack

            if (resolvedTrack == null) {
                val msg = (remoteRes as? AppResult.Failure)?.error?.message ?: "Track unavailable"
                _uiState.update { it.copy(isLoading = false, errorMessage = msg) }
                return@launch
            }

            _uiState.update {
                it.copy(
                    track = resolvedTrack,
                    isLoading = false,
                    errorMessage = null
                )
            }

            val languageCode = localizationManager?.strings?.value?.language?.code ?: "en"
            launch {
                val related = discoveryRepository.getRelatedTracks(resolvedTrack.id).getOrNull().orEmpty()
                _uiState.update { it.copy(similarTracks = related) }
            }
            launch {
                val artistDetails = if (resolvedTrack.artistId.isNotBlank() || resolvedTrack.artist.isNotBlank()) {
                    discoveryRepository.getArtistDetails(resolvedTrack.artistId, resolvedTrack.artist).getOrNull()
                } else {
                    null
                }
                val artistAlbums = artistDetails?.albums.orEmpty()
                val matchedAlbum = artistAlbums.firstOrNull { it.id == resolvedTrack.albumId }
                    ?: if (resolvedTrack.albumId.isNotBlank()) {
                        discoveryRepository.getAlbumDetails(resolvedTrack.albumId).getOrNull()?.album
                    } else {
                        null
                    }
                _uiState.update {
                    it.copy(
                        artist = artistDetails?.artist,
                        album = matchedAlbum,
                        artistAlbums = artistAlbums
                    )
                }
            }
            launch {
                val repo = richMetadataRepository ?: return@launch
                _uiState.update { it.copy(descriptionState = AsyncFieldState.Loading) }
                val resolvedState = AsyncFieldLoader.loadText {
                    repo.getDescription(
                        title = resolvedTrack.title,
                        artistHint = resolvedTrack.artist,
                        entityType = MetadataEntityType.SONG,
                        languageCode = languageCode
                    ).getOrNull()
                }
                _uiState.update { it.copy(descriptionState = resolvedState) }
            }
        }
    }

    /**
     * Cancels active coroutines when leaving the route.
     */
    fun dispose() {
        scope.cancel()
    }
}

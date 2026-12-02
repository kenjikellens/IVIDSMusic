package com.kenjigames.ividsmusic.ui.screens.album

import androidx.compose.runtime.Immutable
import com.kenjigames.ividsmusic.domain.model.Album
import com.kenjigames.ividsmusic.domain.model.AppResult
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
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Immutable UI state for [AlbumDetailScreen] containing album header metadata, ordered tracklist,
 * saved status, and contextual artist/related shelves.
 */
@Immutable
data class AlbumUiState(
    val album: Album? = null,
    val tracks: List<Track> = emptyList(),
    val descriptionState: AsyncFieldState<String> = AsyncFieldState.Empty,
    val otherArtistAlbums: List<Album> = emptyList(),
    val otherArtistTracks: List<Track> = emptyList(),
    val relatedTracks: List<Track> = emptyList(),
    val similarAlbums: List<Album> = emptyList(),
    val isSaved: Boolean = false,
    val isLoading: Boolean = true,
    val errorMessage: String? = null
)

/**
 * Loads album metadata and ordered tracks from [MusicDiscoveryRepository] and manages saved album
 * persistence via [LibraryRepository].
 */
class AlbumViewModel(
    private val albumId: String,
    private val discoveryRepository: MusicDiscoveryRepository,
    private val libraryRepository: LibraryRepository,
    private val richMetadataRepository: RichMetadataRepository? = null,
    private val localizationManager: LocalizationManager? = null
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val _uiState = MutableStateFlow(AlbumUiState())

    /** Observable album details and tracklist state. */
    val uiState: StateFlow<AlbumUiState> = _uiState.asStateFlow()

    init {
        observeSavedStatus()
        load()
    }

    /**
     * Fetches album metadata and tracks from [MusicDiscoveryRepository].
     */
    fun load() {
        scope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            when (val res = discoveryRepository.getAlbumDetails(albumId)) {
                is AppResult.Success -> {
                    val details = res.data
                    _uiState.update {
                        it.copy(
                            album = details.album,
                            tracks = details.tracks,
                            isLoading = false,
                            errorMessage = null
                        )
                    }
                    enrichAlbumContext(details.album, details.tracks)
                }
                is AppResult.Failure -> _uiState.update {
                    it.copy(isLoading = false, errorMessage = res.error.message)
                }
            }
        }
    }

    /**
     * Sequentially loads other albums/tracks by the album's artist, non-artist related tracks, and
     * similar albums with search fallback to avoid catalog API rate-limit drops.
     */
    private fun enrichAlbumContext(album: Album, albumTracks: List<Track>) {
        val repo = richMetadataRepository
        if (repo != null) {
            val lang = localizationManager?.strings?.value?.language?.code ?: "en"
            scope.launch {
                _uiState.update { it.copy(descriptionState = AsyncFieldState.Loading) }
                val resolved = AsyncFieldLoader.loadText {
                    repo.getDescription(
                        title = album.title,
                        artistHint = album.artist,
                        entityType = MetadataEntityType.ALBUM,
                        languageCode = lang
                    ).getOrNull()
                }
                _uiState.update { it.copy(descriptionState = resolved) }
            }
        }
        scope.launch {
            val albumTrackIds = albumTracks.map { it.id }.toSet()
            val artistDetails = if (album.artistId.isNotBlank() || album.artist.isNotBlank()) {
                discoveryRepository.getArtistDetails(album.artistId, album.artist).getOrNull()
            } else {
                null
            }
            val otherAlbums = (artistDetails?.albums.orEmpty().ifEmpty {
                if (album.artist.isNotBlank()) {
                    discoveryRepository.searchAlbums(album.artist, limit = 12).getOrNull().orEmpty()
                        .filter { it.artist.equals(album.artist, ignoreCase = true) }
                } else emptyList()
            }).filter { it.id != album.id }

            val otherTracks = (artistDetails?.topTracks.orEmpty().ifEmpty {
                if (album.artist.isNotBlank()) {
                    discoveryRepository.searchTracks(album.artist, limit = 12).getOrNull().orEmpty()
                        .filter { it.artist.equals(album.artist, ignoreCase = true) }
                } else emptyList()
            }).filter { it.id !in albumTrackIds }

            _uiState.update {
                it.copy(
                    otherArtistAlbums = otherAlbums,
                    otherArtistTracks = otherTracks
                )
            }

            val relatedRaw = albumTracks.firstOrNull()?.id?.let {
                discoveryRepository.getRelatedTracks(it, limit = 16).getOrNull()
            }.orEmpty()
            _uiState.update { state ->
                state.copy(
                    relatedTracks = relatedRaw.filter { t ->
                        t.artistId != album.artistId && !t.artist.equals(album.artist, ignoreCase = true)
                    }
                )
            }

            val peerAlbums = mutableListOf<Album>()
            val peers = artistDetails?.relatedArtists.orEmpty()
                .filter { it.id.isNotBlank() && it.id != album.artistId }
                .take(3)
            for (peer in peers) {
                val albums = discoveryRepository.getArtistDetails(peer.id, peer.name).getOrNull()?.albums.orEmpty()
                peerAlbums += albums
            }
            _uiState.update { state ->
                state.copy(
                    similarAlbums = peerAlbums
                        .distinctBy { it.id }
                        .filter { it.id != album.id && it.artistId != album.artistId }
                        .take(12)
                )
            }
        }
    }

    /**
     * Toggles whether the active album is saved in local SQLite storage.
     */
    fun toggleSaved() {
        val album = _uiState.value.album ?: return
        val nextSaved = !_uiState.value.isSaved
        scope.launch {
            libraryRepository.setAlbumSaved(album, nextSaved)
        }
    }

    /**
     * Cancels active coroutines when leaving the route.
     */
    fun dispose() {
        scope.cancel()
    }

    /**
     * Observes saved album IDs to keep [AlbumUiState.isSaved] synchronized reactively.
     */
    private fun observeSavedStatus() {
        scope.launch {
            libraryRepository.observeSavedAlbums().collectLatest { saved ->
                _uiState.update { it.copy(isSaved = saved.any { a -> a.id == albumId }) }
            }
        }
    }
}

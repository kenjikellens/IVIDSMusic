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
import com.kenjigames.ividsmusic.ui.MediaDetailViewModel
import com.kenjigames.ividsmusic.ui.i18n.LocalizationManager
import com.kenjigames.ividsmusic.ui.player.PlayerViewModel
import com.kenjigames.ividsmusic.ui.state.AsyncFieldLoader
import com.kenjigames.ividsmusic.ui.state.AsyncFieldState
import kotlinx.coroutines.CoroutineScope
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
    val artistTopTracks: List<Track> = emptyList(),
    val albumTracks: List<Track> = emptyList(),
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
    private val localizationManager: LocalizationManager? = null,
    private val playerViewModel: PlayerViewModel? = null,
    deferFullDetails: Boolean = false
) : MediaDetailViewModel<SongDetailUiState>(SongDetailUiState(), deferFullDetails) {
    init {
        load()
    }

    /**
     * Seeds track details immediately from player state, in-memory discovery cache, or local
     * SQLite, then refreshes remote track metadata and loads description, similar tracks, artist
     * discography, and album tracks concurrently so sections appear progressively.
     */
    fun load() {
        val memorySeed = resolveImmediateTrackSeed()
        if (memorySeed != null) {
            updateState { it.copy(track = memorySeed, isLoading = false, errorMessage = null) }
        } else {
            updateState { it.copy(isLoading = true, errorMessage = null) }
        }

        scope.launch {
            val localTrack = if (memorySeed == null) libraryRepository.getTrack(trackId) else null
            val seedTrack = memorySeed ?: localTrack
            if (localTrack != null) {
                updateState { it.copy(track = localTrack, isLoading = false, errorMessage = null) }
            }

            if (seedTrack != null) {
                launchEnrichment(seedTrack)
                val remoteTrack = discoveryRepository.getTrackDetails(trackId).getOrNull()
                if (remoteTrack != null) {
                    updateState { it.copy(track = remoteTrack, isLoading = false, errorMessage = null) }
                    if (seedTrack.albumId.isBlank() && remoteTrack.albumId.isNotBlank()) {
                        launchAlbumDetails(remoteTrack.albumId)
                    }
                }
                return@launch
            }

            val remoteRes = discoveryRepository.getTrackDetails(trackId)
            val resolvedTrack = remoteRes.getOrNull()
            if (resolvedTrack == null) {
                val msg = (remoteRes as? AppResult.Failure)?.error?.message ?: "Track unavailable"
                updateState { it.copy(isLoading = false, errorMessage = msg) }
                return@launch
            }

            updateState { it.copy(track = resolvedTrack, isLoading = false, errorMessage = null) }
            launchEnrichment(resolvedTrack)
        }
    }

    /**
     * Resolves an immediate [Track] snapshot for [trackId] from active player state or the
     * discovery repository's in-memory track seed cache without performing any I/O.
     */
    private fun resolveImmediateTrackSeed(): Track? {
        val playerTrack = playerViewModel?.uiState?.value?.let { ps ->
            ps.currentTrack?.takeIf { it.id == trackId }
                ?: ps.queue.firstOrNull { it.id == trackId }
        }
        return playerTrack ?: discoveryRepository.findCachedTrack(trackId)
    }

    /**
     * Launches editorial description, similar tracks, artist profile/discography, and album
     * tracklist fetches concurrently so each section renders as soon as its response arrives.
     */
    private fun kotlinx.coroutines.CoroutineScope.launchEnrichment(track: Track) {
        val languageCode = localizationManager?.strings?.value?.language?.code ?: "en"
        launch {
            val repo = richMetadataRepository ?: return@launch
            updateState { it.copy(descriptionState = AsyncFieldState.Loading) }
            val resolvedState = AsyncFieldLoader.loadText {
                repo.getDescription(
                    title = track.title,
                    artistHint = track.artist,
                    entityType = MetadataEntityType.SONG,
                    languageCode = languageCode
                ).getOrNull()
            }
            updateState { it.copy(descriptionState = resolvedState) }
        }

        launch {
            awaitFullDetails()
            val related = discoveryRepository.getRelatedTracks(track.id).getOrNull().orEmpty()
            updateState { it.copy(similarTracks = related) }
        }

        launch {
            awaitFullDetails()
            val artistDetails = if (track.artistId.isNotBlank() || track.artist.isNotBlank()) {
                discoveryRepository.getArtistDetails(track.artistId, track.artist).getOrNull()
            } else {
                null
            }
            val fallbackArtistTracks = if (artistDetails?.topTracks.isNullOrEmpty() && track.artist.isNotBlank()) {
                discoveryRepository.searchTracks(track.artist, limit = 12).getOrNull().orEmpty()
                    .filter { t -> t.artist.equals(track.artist, ignoreCase = true) }
            } else {
                artistDetails?.topTracks.orEmpty()
            }
            val fallbackArtistAlbums = if (artistDetails?.albums.isNullOrEmpty() && track.artist.isNotBlank()) {
                discoveryRepository.searchAlbums(track.artist, limit = 12).getOrNull().orEmpty()
                    .filter { a -> a.artist.equals(track.artist, ignoreCase = true) }
            } else {
                artistDetails?.albums.orEmpty()
            }
            updateState { state ->
                state.copy(
                    artist = artistDetails?.artist,
                    artistTopTracks = fallbackArtistTracks.filter { t -> t.id != track.id },
                    artistAlbums = fallbackArtistAlbums,
                    album = state.album ?: fallbackArtistAlbums.firstOrNull { a -> a.id == track.albumId }
                )
            }
        }

        if (track.albumId.isNotBlank()) {
            launchAlbumDetails(track.albumId)
        }
    }

    /**
     * Fetches album metadata and tracklist for [albumId] and updates [SongDetailUiState].
     */
    private fun kotlinx.coroutines.CoroutineScope.launchAlbumDetails(albumId: String) {
        launch {
            awaitFullDetails()
            val albumDetails = discoveryRepository.getAlbumDetails(albumId).getOrNull() ?: return@launch
            updateState {
                it.copy(
                    album = albumDetails.album,
                    albumTracks = albumDetails.tracks
                )
            }
        }
    }
}

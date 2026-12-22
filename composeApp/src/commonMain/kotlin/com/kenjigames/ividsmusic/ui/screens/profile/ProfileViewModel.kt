package com.kenjigames.ividsmusic.ui.screens.profile

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import com.kenjigames.ividsmusic.domain.model.AppResult
import com.kenjigames.ividsmusic.domain.model.HistoryEntry
import com.kenjigames.ividsmusic.domain.model.ScoreEntityType
import com.kenjigames.ividsmusic.domain.model.Track
import com.kenjigames.ividsmusic.domain.model.UserProfile
import com.kenjigames.ividsmusic.domain.port.LibraryRepository
import com.kenjigames.ividsmusic.domain.port.PreferencesRepository
import com.kenjigames.ividsmusic.domain.port.ScoreRepository
import com.kenjigames.ividsmusic.ui.BaseViewModel
import com.kenjigames.ividsmusic.ui.components.ToastController
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/**
 * Summarizes a frequently played artist for [ProfileScreen] with cover art and fallback search metadata.
 */
@Immutable
data class ProfileArtistSummary(
    val id: String,
    val name: String,
    val coverUrl: String
)

/**
 * Summarizes a frequently played album for [ProfileScreen] along with its lead playable [Track].
 */
@Immutable
data class ProfileAlbumSummary(
    val id: String,
    val title: String,
    val artist: String,
    val coverUrl: String,
    val leadTrack: Track
)

/**
 * Immutable UI state for [ProfileScreen] combining listener metadata, collection counts,
 * minutes played, recently played history, and top played tracks, artists, and albums.
 */
@Immutable
data class ProfileUiState(
    val profile: UserProfile = UserProfile(),
    val likedCount: Int = 0,
    val playlistCount: Int = 0,
    val minutesPlayed: Long = 0L,
    val recentlyPlayed: List<HistoryEntry> = emptyList(),
    val mostPlayedTracks: List<Track> = emptyList(),
    val topArtists: List<ProfileArtistSummary> = emptyList(),
    val topAlbums: List<ProfileAlbumSummary> = emptyList(),
    val isEditModalOpen: Boolean = false,
    val editName: String = "",
    val editBio: String = "",
    val editAvatarUri: String = ""
)

/**
 * Aggregates local listener stats, 20-track listening history, top genre weights, and local
 * profile editing via [PreferencesRepository], [LibraryRepository], and [ScoreRepository].
 */
@Stable
class ProfileViewModel(
    private val preferencesRepository: PreferencesRepository,
    private val libraryRepository: LibraryRepository,
    private val scoreRepository: ScoreRepository,
    private val toastController: ToastController
) : BaseViewModel<ProfileUiState>(ProfileUiState()) {

    init {
        observeProfileData()
    }

    /**
     * Opens or closes the local Edit Profile dialog pre-filled with the saved name, bio, and avatar.
     */
    fun setEditModalOpen(open: Boolean) {
        val current = uiState.value.profile
        updateState {
            it.copy(
                isEditModalOpen = open,
                editName = current.displayName,
                editBio = current.bio,
                editAvatarUri = current.avatarUri
            )
        }
    }

    /**
     * Updates the draft listener display name inside the Edit Profile dialog.
     */
    fun onEditNameChanged(name: String) {
        updateState { it.copy(editName = name.take(30)) }
    }

    /**
     * Updates the draft listener bio inside the Edit Profile dialog.
     */
    fun onEditBioChanged(bio: String) {
        updateState { it.copy(editBio = bio.take(120)) }
    }

    /**
     * Updates the draft listener avatar image URI inside the Edit Profile dialog.
     */
    fun onEditAvatarChanged(avatarUri: String) {
        updateState { it.copy(editAvatarUri = avatarUri.trim()) }
    }

    /**
     * Persists updated display name, bio, and avatar URI locally in DataStore via [PreferencesRepository].
     */
    fun saveProfile() {
        val name = uiState.value.editName.trim().ifEmpty { "Listener" }
        val bio = uiState.value.editBio.trim()
        val avatar = uiState.value.editAvatarUri.trim()
        updateState { it.copy(isEditModalOpen = false) }
        scope.launch {
            when (val res = preferencesRepository.updateProfile(name, bio, avatar)) {
                is AppResult.Success -> toastController.showLocalized("toast_profile")
                is AppResult.Failure -> toastController.show(res.error.message, isError = true)
            }
        }
    }

    /**
     * Combines profile, collection counts, history, and scores into top played tracks, artists, and albums.
     */
    private fun observeProfileData() {
        scope.launch {
            combine(
                preferencesRepository.profile,
                libraryRepository.observeLikedTracks(),
                libraryRepository.observePlaylists(),
                libraryRepository.observeHistory(),
                scoreRepository.observeAllScores()
            ) { profile, liked, playlists, history, scores ->
                val trackScores = scores.filter { it.entityType == ScoreEntityType.TRACK }.associate { it.entityId to it.score }
                val artistScores = scores.filter { it.entityType == ScoreEntityType.ARTIST }.associate { it.entityId to it.score }

                val trackCounts = history.groupingBy { it.track.id }.eachCount()
                val mostPlayedTracks = history
                    .map { it.track }
                    .distinctBy { it.id }
                    .sortedByDescending { track -> (trackCounts[track.id] ?: 0) * 10 + (trackScores[track.id] ?: 0) }
                    .take(12)

                val topArtists = history
                    .map { it.track }
                    .filter { it.artist.isNotBlank() }
                    .groupBy { it.artistId.ifBlank { it.artist } }
                    .map { (key, tracks) ->
                        val lead = tracks.first()
                        val score = tracks.size * 10 + (artistScores[lead.artistId] ?: 0)
                        score to ProfileArtistSummary(
                            id = lead.artistId,
                            name = lead.artist,
                            coverUrl = tracks.firstOrNull { it.coverUrl.isNotBlank() }?.coverUrl.orEmpty()
                        )
                    }
                    .sortedByDescending { it.first }
                    .map { it.second }
                    .take(12)

                val topAlbums = history
                    .map { it.track }
                    .filter { it.album.isNotBlank() }
                    .groupBy { it.albumId.ifBlank { it.album } }
                    .map { (_, tracks) ->
                        val lead = tracks.first()
                        tracks.size to ProfileAlbumSummary(
                            id = lead.albumId,
                            title = lead.album,
                            artist = lead.artist,
                            coverUrl = tracks.firstOrNull { it.coverUrl.isNotBlank() }?.coverUrl.orEmpty(),
                            leadTrack = lead
                        )
                    }
                    .sortedByDescending { it.first }
                    .map { it.second }
                    .take(12)

                ProfileUiState(
                    profile = profile,
                    likedCount = liked.size,
                    playlistCount = playlists.size,
                    minutesPlayed = profile.totalListeningSeconds / 60L,
                    recentlyPlayed = history.take(20),
                    mostPlayedTracks = mostPlayedTracks,
                    topArtists = topArtists,
                    topAlbums = topAlbums,
                    isEditModalOpen = uiState.value.isEditModalOpen,
                    editName = uiState.value.editName,
                    editBio = uiState.value.editBio,
                    editAvatarUri = uiState.value.editAvatarUri
                )
            }.collectLatest { nextState ->
                updateState { nextState }
            }
        }
    }
}

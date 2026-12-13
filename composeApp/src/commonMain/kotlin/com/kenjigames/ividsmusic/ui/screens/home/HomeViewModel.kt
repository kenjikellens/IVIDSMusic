package com.kenjigames.ividsmusic.ui.screens.home

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import com.kenjigames.ividsmusic.domain.model.Album
import com.kenjigames.ividsmusic.domain.model.AppResult
import com.kenjigames.ividsmusic.domain.model.Artist
import com.kenjigames.ividsmusic.domain.model.CategoryRow
import com.kenjigames.ividsmusic.domain.model.Genre
import com.kenjigames.ividsmusic.domain.model.Track
import com.kenjigames.ividsmusic.domain.model.getOrNull
import com.kenjigames.ividsmusic.domain.port.LibraryRepository
import com.kenjigames.ividsmusic.domain.port.MusicDiscoveryRepository
import com.kenjigames.ividsmusic.domain.usecase.RecommendationEngine
import com.kenjigames.ividsmusic.ui.components.TrackDisplayStyle
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Immutable UI state for the Home discovery screen covering featured hero, listening history,
 * genre charts, top artists, and top albums.
 */
@Immutable
data class HomeUiState(
    val heroTrack: Track? = null,
    val isPersonalizedHero: Boolean = false,
    val genres: List<Genre> = emptyList(),
    val continueListening: List<Track> = emptyList(),
    val personalizedMix: List<Track> = emptyList(),
    val offlineDownloads: List<Track> = emptyList(),
    val genreSections: List<CategoryRow> = emptyList(),
    val topArtists: List<Artist> = emptyList(),
    val topAlbums: List<Album> = emptyList(),
    val trackDisplayStyle: TrackDisplayStyle = TrackDisplayStyle.CARD,
    val isLoading: Boolean = true,
    val isHeroDismissed: Boolean = false,
    val errorMessage: String? = null
)

/**
 * Loads curated genre shelves, personalized recommendations, top artists, top albums, and local
 * listening/offline library state for [HomeScreen].
 */
@Stable
class HomeViewModel(
    private val discoveryRepository: MusicDiscoveryRepository,
    private val libraryRepository: LibraryRepository,
    private val recommendationEngine: RecommendationEngine? = null
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val _uiState = MutableStateFlow(HomeUiState())
    private var refreshJob: Job? = null

    /** Observable Home discovery state consumed by [HomeScreen]. */
    val uiState: StateFlow<HomeUiState> = _uiState.asStateFlow()

    init {
        observeHistory()
        observeDownloads()
        refresh()
    }

    /**
     * Fetches primary chart tracks, artists, albums, and genre shelves concurrently first so Home items
     * render immediately without Deezer quota contention, then hydrates personalized recommendations.
     */
    fun refresh() {
        refreshJob?.cancel()
        refreshJob = scope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }

            var latestChartTracks: List<Track> = emptyList()
            var chartsErrorMessage: String? = null

            val genresJob = launch {
                val genres = discoveryRepository.getGenres().getOrNull().orEmpty()
                if (genres.isNotEmpty()) {
                    _uiState.update { state -> state.copy(genres = genres) }
                }
            }

            val chartTracksJob = launch {
                val tracks = discoveryRepository.getChartTracks(limit = 30).getOrNull().orEmpty()
                latestChartTracks = tracks
                if (tracks.isNotEmpty()) {
                    _uiState.update { state ->
                        state.copy(
                            heroTrack = state.heroTrack ?: tracks.firstOrNull(),
                            topArtists = state.topArtists.ifEmpty { extractTopArtists(tracks) },
                            topAlbums = state.topAlbums.ifEmpty { extractTopAlbums(tracks) },
                            isLoading = false,
                            errorMessage = null
                        )
                    }
                }
            }

            val chartArtistsJob = launch {
                val artists = discoveryRepository.getChartArtists(limit = 12).getOrNull().orEmpty()
                if (artists.isNotEmpty()) {
                    _uiState.update { state ->
                        state.copy(
                            topArtists = artists,
                            errorMessage = null
                        )
                    }
                }
            }

            val chartAlbumsJob = launch {
                val chartAlbums = discoveryRepository.getChartAlbums(limit = 12).getOrNull().orEmpty()
                val resolvedAlbums = chartAlbums.ifEmpty {
                    discoveryRepository.searchAlbums("Hits", limit = 12).getOrNull().orEmpty()
                }
                if (resolvedAlbums.isNotEmpty()) {
                    _uiState.update { state ->
                        state.copy(
                            topAlbums = resolvedAlbums,
                            errorMessage = null
                        )
                    }
                }
            }

            val chartsJob = launch {
                when (val chartsResult = discoveryRepository.getGenreCharts()) {
                    is AppResult.Success -> {
                        val rows = chartsResult.data.filter { it.tracks.isNotEmpty() }
                        val rowTracks = rows.flatMap { it.tracks }
                        _uiState.update { state ->
                            state.copy(
                                heroTrack = state.heroTrack ?: rowTracks.firstOrNull(),
                                genreSections = rows,
                                topArtists = state.topArtists.ifEmpty { extractTopArtists(rowTracks) },
                                topAlbums = state.topAlbums.ifEmpty { extractTopAlbums(rowTracks) },
                                isLoading = false,
                                errorMessage = null
                            )
                        }
                    }
                    is AppResult.Failure -> {
                        chartsErrorMessage = chartsResult.error.message
                    }
                }
            }

            val discoveryJobs = listOf(genresJob, chartTracksJob, chartArtistsJob, chartAlbumsJob, chartsJob)
            val completedWithinBudget = withTimeoutOrNull(DISCOVERY_TIMEOUT_MS) {
                discoveryJobs.forEach { it.join() }
                true
            } ?: false
            if (!completedWithinBudget) {
                discoveryJobs.forEach { it.cancel() }
            }

            _uiState.update { state ->
                val hasContent = state.genreSections.isNotEmpty() ||
                    state.personalizedMix.isNotEmpty() ||
                    state.topArtists.isNotEmpty() ||
                    state.topAlbums.isNotEmpty() ||
                    latestChartTracks.isNotEmpty()
                state.copy(
                    isLoading = false,
                    errorMessage = if (!hasContent) {
                        chartsErrorMessage ?: if (!completedWithinBudget) "Discovery request timed out" else null
                    } else {
                        null
                    }
                )
            }

            val engine = recommendationEngine ?: return@launch
            val downloadedIds = libraryRepository.observeDownloadedTracks().first().map { it.id }.toSet()
            val liked = libraryRepository.observeLikedTracks().first()
            val history = libraryRepository.observeHistory().first().map { it.track }
            val rec = engine.generateRecommendations(
                savedTrackIds = downloadedIds,
                recentPlayedTrackIds = history.map { it.id }.toSet(),
                seedMetadataTracks = (liked + history).distinctBy { it.id }
            )
            if (rec is AppResult.Success && rec.data.discoveryMix.isNotEmpty()) {
                _uiState.update { state ->
                    state.copy(
                        personalizedMix = rec.data.discoveryMix,
                        heroTrack = rec.data.discoveryMix.firstOrNull() ?: state.heroTrack,
                        isPersonalizedHero = true,
                        isLoading = false,
                        errorMessage = null
                    )
                }
            }
        }
    }

    /**
     * Extracts deduplicated featured artists with real artwork from chart and genre [tracks].
     */
    private fun extractTopArtists(tracks: List<Track>, limit: Int = 12): List<Artist> =
        tracks
            .asSequence()
            .filter { it.artistId.isNotBlank() && it.artist.isNotBlank() }
            .distinctBy { it.artistId }
            .take(limit)
            .map { track ->
                Artist(
                    id = track.artistId,
                    name = track.artist,
                    coverUrl = track.coverUrl.orEmpty()
                )
            }
            .toList()

    /**
     * Extracts deduplicated featured albums with real artwork from chart and genre [tracks].
     */
    private fun extractTopAlbums(tracks: List<Track>, limit: Int = 12): List<Album> =
        tracks
            .asSequence()
            .filter { it.albumId.isNotBlank() && it.album.isNotBlank() }
            .distinctBy { it.albumId }
            .take(limit)
            .map { track ->
                Album(
                    id = track.albumId,
                    title = track.album,
                    artist = track.artist,
                    artistId = track.artistId,
                    coverUrl = track.coverUrl.orEmpty(),
                    releaseYear = track.releaseYear
                )
            }
            .toList()

    /**
     * Dismisses the featured hero banner for the active session without affecting genre rows.
     */
    fun dismissHero() {
        _uiState.update { it.copy(isHeroDismissed = true) }
    }

    /**
     * Removes a track marked Not Interested from visible Home discovery shelves immediately.
     */
    fun hideTrack(trackId: String) {
        _uiState.update { state ->
            state.copy(
                personalizedMix = state.personalizedMix.filterNot { it.id == trackId },
                genreSections = state.genreSections.map { row ->
                    row.copy(tracks = row.tracks.filterNot { it.id == trackId })
                },
                heroTrack = if (state.heroTrack?.id == trackId) {
                    state.personalizedMix.firstOrNull { it.id != trackId }
                } else {
                    state.heroTrack
                }
            )
        }
    }

    /**
     * Switches the active Home track layout between [TrackDisplayStyle.CARD],
     * [TrackDisplayStyle.GRID], and [TrackDisplayStyle.LIST].
     */
    fun setTrackDisplayStyle(style: TrackDisplayStyle) {
        if (style == TrackDisplayStyle.QUEUE) return
        _uiState.update { it.copy(trackDisplayStyle = style) }
    }

    /**
     * Cancels active coroutines when the view model scope is disposed.
     */
    fun dispose() {
        scope.cancel()
    }

    /**
     * Keeps the Continue Listening row synchronized with local 20-item history persistence.
     */
    private fun observeHistory() {
        scope.launch {
            libraryRepository.observeHistory().collectLatest { entries ->
                _uiState.update { it.copy(continueListening = entries.map { entry -> entry.track }) }
            }
        }
    }

    /**
     * Keeps locally downloaded offline tracks synchronized so Home remains playable when offline.
     */
    private fun observeDownloads() {
        scope.launch {
            libraryRepository.observeDownloadedTracks().collectLatest { tracks ->
                _uiState.update { it.copy(offlineDownloads = tracks) }
            }
        }
    }

    private companion object {
        const val DISCOVERY_TIMEOUT_MS = 18_000L
    }
}

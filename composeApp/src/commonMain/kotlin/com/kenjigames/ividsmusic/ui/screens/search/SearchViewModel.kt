package com.kenjigames.ividsmusic.ui.screens.search

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import com.kenjigames.ividsmusic.domain.model.Album
import com.kenjigames.ividsmusic.domain.model.AppResult
import com.kenjigames.ividsmusic.domain.model.Artist
import com.kenjigames.ividsmusic.domain.model.SearchFilterType
import com.kenjigames.ividsmusic.domain.model.Track
import com.kenjigames.ividsmusic.domain.model.getOrNull
import com.kenjigames.ividsmusic.domain.port.MusicDiscoveryRepository
import com.kenjigames.ividsmusic.domain.port.PreferencesRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Immutable UI state for [SearchScreen] supporting debounced queries, [SearchFilterType] tabs,
 * persisted recent searches, release-year range filtering, and offset pagination.
 */
@Immutable
data class SearchUiState(
    val query: String = "",
    val filterType: SearchFilterType = SearchFilterType.ALL,
    val yearFilterEnabled: Boolean = false,
    val yearRange: ClosedFloatingPointRange<Float> = 1970f..2026f,
    val recentSearches: List<String> = emptyList(),
    val trendingTracks: List<Track> = emptyList(),
    val discoveryAlbums: List<Album> = emptyList(),
    val discoveryArtists: List<Artist> = emptyList(),
    val songsViewAsGrid: Boolean = false,
    val isDiscoveryLoading: Boolean = false,
    val artists: List<Artist> = emptyList(),
    val songs: List<Track> = emptyList(),
    val albums: List<Album> = emptyList(),
    val isLoading: Boolean = false,
    val isLoadingMore: Boolean = false,
    val canLoadMore: Boolean = false,
    val errorMessage: String? = null
)

/**
 * Coordinates debounced Deezer/iTunes searches, recent search history, category tabs, year filtering,
 * and pagination for [SearchScreen].
 */
@Stable
class SearchViewModel(
    private val discoveryRepository: MusicDiscoveryRepository,
    private val preferencesRepository: PreferencesRepository? = null
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val _uiState = MutableStateFlow(SearchUiState())

    /** Observable search query, active filters, and result lists. */
    val uiState: StateFlow<SearchUiState> = _uiState.asStateFlow()

    private var debounceJob: Job? = null
    private var currentOffset = 0

    init {
        observeRecentSearches()
        loadDiscoveryIfNeeded()
    }

    /**
     * Clears cached discovery lists and reloads fresh chart tracks, albums, and artists.
     */
    fun refreshDiscovery() {
        _uiState.update {
            it.copy(
                trendingTracks = emptyList(),
                discoveryAlbums = emptyList(),
                discoveryArtists = emptyList(),
                isDiscoveryLoading = false
            )
        }
        loadDiscoveryIfNeeded()
    }

    /**
     * Loads chart trending tracks, chart albums, and chart artists concurrently, updating [uiState]
     * progressively as each shelf arrives so items appear immediately without blocking on slower calls.
     */
    fun loadDiscoveryIfNeeded() {
        val current = _uiState.value
        if (current.isDiscoveryLoading || (current.trendingTracks.isNotEmpty() && current.discoveryAlbums.isNotEmpty() && current.discoveryArtists.isNotEmpty())) {
            return
        }
        scope.launch {
            _uiState.update { it.copy(isDiscoveryLoading = true) }
            var chartTracks: List<Track> = emptyList()

            val tracksJob = launch {
                chartTracks = discoveryRepository.getChartTracks(limit = 40).getOrNull().orEmpty()
                if (chartTracks.isNotEmpty()) {
                    _uiState.update { state ->
                        state.copy(
                            trendingTracks = chartTracks.take(40),
                            discoveryAlbums = state.discoveryAlbums.ifEmpty { deriveAlbumsFromTracks(chartTracks) },
                            discoveryArtists = state.discoveryArtists.ifEmpty { deriveArtistsFromTracks(chartTracks) },
                            isDiscoveryLoading = false
                        )
                    }
                }
            }

            val albumsJob = launch {
                val chartAlbums = discoveryRepository.getChartAlbums(limit = 30).getOrNull().orEmpty()
                if (chartAlbums.isNotEmpty()) {
                    _uiState.update { state ->
                        state.copy(
                            discoveryAlbums = chartAlbums,
                            isDiscoveryLoading = false
                        )
                    }
                }
            }

            val artistsJob = launch {
                val chartArtists = discoveryRepository.getChartArtists(limit = 30).getOrNull().orEmpty()
                if (chartArtists.isNotEmpty()) {
                    _uiState.update { state ->
                        state.copy(
                            discoveryArtists = chartArtists,
                            isDiscoveryLoading = false
                        )
                    }
                }
            }

            listOf(tracksJob, albumsJob, artistsJob).forEach { it.join() }

            _uiState.update { state ->
                state.copy(
                    discoveryAlbums = state.discoveryAlbums.ifEmpty { deriveAlbumsFromTracks(chartTracks) },
                    discoveryArtists = state.discoveryArtists.ifEmpty { deriveArtistsFromTracks(chartTracks) },
                    isDiscoveryLoading = false
                )
            }
        }
    }

    /**
     * Derives fallback discovery [Album] cards from chart [tracks] when the album chart is empty.
     */
    private fun deriveAlbumsFromTracks(tracks: List<Track>): List<Album> =
        tracks.asSequence()
            .filter { it.albumId.isNotBlank() && it.album.isNotBlank() }
            .distinctBy { it.albumId }
            .take(30)
            .map { t ->
                Album(
                    id = t.albumId,
                    title = t.album,
                    artist = t.artist,
                    artistId = t.artistId,
                    coverUrl = t.coverUrl.orEmpty(),
                    releaseYear = t.releaseYear
                )
            }
            .toList()

    /**
     * Derives fallback discovery [Artist] cards from chart [tracks] when the artist chart is empty.
     */
    private fun deriveArtistsFromTracks(tracks: List<Track>): List<Artist> =
        tracks.asSequence()
            .filter { it.artistId.isNotBlank() && it.artist.isNotBlank() }
            .distinctBy { it.artistId }
            .take(30)
            .map { t ->
                Artist(
                    id = t.artistId,
                    name = t.artist,
                    coverUrl = t.coverUrl.orEmpty()
                )
            }
            .toList()

    /**
     * Switches the Popular Songs and Song Search results layout between List and Grid cards.
     */
    fun setSongsViewAsGrid(asGrid: Boolean) {
        _uiState.update { it.copy(songsViewAsGrid = asGrid) }
    }

    /**
     * Updates the query string and triggers a debounced search after 350ms (or resets when blank).
     */
    fun onQueryChanged(newQuery: String) {
        _uiState.update { it.copy(query = newQuery) }
        debounceJob?.cancel()
        if (newQuery.isBlank()) {
            _uiState.update {
                it.copy(
                    artists = emptyList(),
                    songs = emptyList(),
                    albums = emptyList(),
                    isLoading = false,
                    canLoadMore = false,
                    errorMessage = null
                )
            }
            return
        }
        debounceJob = scope.launch {
            delay(350L)
            executeSearch(append = false)
        }
    }

    /**
     * Applies an explicit [query] immediately without debounce (e.g. from category cards or Ctrl+K).
     */
    fun submitQuery(query: String) {
        debounceJob?.cancel()
        _uiState.update { it.copy(query = query) }
        if (query.isNotBlank()) {
            scope.launch {
                preferencesRepository?.addRecentSearch(query)
                executeSearch(append = false)
            }
        }
    }

    /**
     * Removes a single [query] entry from persisted recent search history.
     */
    fun removeRecentSearch(query: String) {
        scope.launch {
            preferencesRepository?.removeRecentSearch(query)
        }
    }

    /**
     * Clears all persisted recent search queries.
     */
    fun clearRecentSearches() {
        scope.launch {
            preferencesRepository?.clearRecentSearches()
        }
    }

    /**
     * Observes persisted recent search queries from [PreferencesRepository].
     */
    private fun observeRecentSearches() {
        val repo = preferencesRepository ?: return
        scope.launch {
            repo.preferences.collectLatest { prefs ->
                _uiState.update { it.copy(recentSearches = prefs.recentSearches) }
            }
        }
    }

    /**
     * Switches the active [SearchFilterType] chip and refreshes search results.
     */
    fun setFilterType(type: SearchFilterType) {
        if (_uiState.value.filterType == type) return
        _uiState.update { it.copy(filterType = type) }
        if (_uiState.value.query.isNotBlank()) {
            scope.launch { executeSearch(append = false) }
        }
    }

    /**
     * Toggles release-year range filtering and re-runs the active search when a query exists.
     */
    fun setYearFilterEnabled(enabled: Boolean) {
        _uiState.update { it.copy(yearFilterEnabled = enabled) }
        if (_uiState.value.query.isNotBlank()) {
            scope.launch { executeSearch(append = false) }
        }
    }

    /**
     * Updates the dual-thumb release year [range] (`1950f..2026f`) and triggers search refresh.
     */
    fun setYearRange(range: ClosedFloatingPointRange<Float>) {
        _uiState.update { it.copy(yearRange = range, yearFilterEnabled = true) }
        debounceJob?.cancel()
        if (_uiState.value.query.isNotBlank()) {
            debounceJob = scope.launch {
                delay(280L)
                executeSearch(append = false)
            }
        }
    }

    /**
     * Loads the next paginated batch for single-category filtered search views.
     */
    fun loadMore() {
        val state = _uiState.value
        if (state.isLoading || state.isLoadingMore || !state.canLoadMore || state.query.isBlank()) return
        scope.launch { executeSearch(append = true) }
    }

    /**
     * Cancels active search jobs on disposal.
     */
    fun dispose() {
        debounceJob?.cancel()
        scope.cancel()
    }

    /**
     * Executes overview or category-paginated search queries via [MusicDiscoveryRepository].
     */
    private suspend fun executeSearch(append: Boolean) {
        val state = _uiState.value
        val trimmed = state.query.trim()
        if (trimmed.isEmpty()) return

        val yearRange = if (state.yearFilterEnabled) {
            state.yearRange.start.toInt()..state.yearRange.endInclusive.toInt()
        } else {
            null
        }

        if (!append) {
            currentOffset = 0
            _uiState.update {
                it.copy(
                    artists = emptyList(),
                    songs = emptyList(),
                    albums = emptyList(),
                    isLoading = true,
                    errorMessage = null
                )
            }
        } else {
            _uiState.update { it.copy(isLoadingMore = true, errorMessage = null) }
        }

        when (state.filterType) {
            SearchFilterType.ALL -> {
                coroutineScope {
                    var firstError: String? = null
                    val artistsJob = launch {
                        when (val res = discoveryRepository.searchArtists(trimmed, limit = 12, offset = 0)) {
                            is AppResult.Success -> _uiState.update { s ->
                                s.copy(
                                    artists = res.data,
                                    isLoading = if (res.data.isNotEmpty()) false else s.isLoading
                                )
                            }
                            is AppResult.Failure -> if (firstError == null) firstError = res.error.message
                        }
                    }
                    val songsJob = launch {
                        when (val res = discoveryRepository.searchTracks(trimmed, limit = 12, offset = 0, yearRange = yearRange)) {
                            is AppResult.Success -> _uiState.update { s ->
                                s.copy(
                                    songs = res.data,
                                    isLoading = if (res.data.isNotEmpty()) false else s.isLoading
                                )
                            }
                            is AppResult.Failure -> if (firstError == null) firstError = res.error.message
                        }
                    }
                    val albumsJob = launch {
                        when (val res = discoveryRepository.searchAlbums(trimmed, limit = 12, offset = 0, yearRange = yearRange)) {
                            is AppResult.Success -> _uiState.update { s ->
                                s.copy(
                                    albums = res.data,
                                    isLoading = if (res.data.isNotEmpty()) false else s.isLoading
                                )
                            }
                            is AppResult.Failure -> if (firstError == null) firstError = res.error.message
                        }
                    }

                    listOf(artistsJob, songsJob, albumsJob).forEach { it.join() }

                    val finalState = _uiState.value
                    val hasResults = finalState.artists.isNotEmpty() ||
                        finalState.songs.isNotEmpty() ||
                        finalState.albums.isNotEmpty()
                    if (hasResults) {
                        preferencesRepository?.addRecentSearch(trimmed)
                    }
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            isLoadingMore = false,
                            canLoadMore = false,
                            errorMessage = if (!hasResults) firstError else null
                        )
                    }
                }
            }
            SearchFilterType.SONG -> {
                val nextOffset = if (append) currentOffset + PAGE_SIZE else 0
                when (val res = discoveryRepository.searchTracks(trimmed, limit = PAGE_SIZE, offset = nextOffset, yearRange = yearRange)) {
                    is AppResult.Success -> {
                        currentOffset = nextOffset
                        _uiState.update {
                            val merged = if (append) (it.songs + res.data).distinctBy { t -> t.id } else res.data
                            it.copy(
                                songs = merged,
                                artists = emptyList(),
                                albums = emptyList(),
                                isLoading = false,
                                isLoadingMore = false,
                                canLoadMore = res.data.size >= PAGE_SIZE
                            )
                        }
                    }
                    is AppResult.Failure -> _uiState.update {
                        it.copy(isLoading = false, isLoadingMore = false, errorMessage = res.error.message)
                    }
                }
            }
            SearchFilterType.ARTIST -> {
                val nextOffset = if (append) currentOffset + PAGE_SIZE else 0
                when (val res = discoveryRepository.searchArtists(trimmed, limit = PAGE_SIZE, offset = nextOffset)) {
                    is AppResult.Success -> {
                        currentOffset = nextOffset
                        _uiState.update {
                            val merged = if (append) (it.artists + res.data).distinctBy { a -> a.id } else res.data
                            it.copy(
                                artists = merged,
                                songs = emptyList(),
                                albums = emptyList(),
                                isLoading = false,
                                isLoadingMore = false,
                                canLoadMore = res.data.size >= PAGE_SIZE
                            )
                        }
                    }
                    is AppResult.Failure -> _uiState.update {
                        it.copy(isLoading = false, isLoadingMore = false, errorMessage = res.error.message)
                    }
                }
            }
            SearchFilterType.ALBUM -> {
                val nextOffset = if (append) currentOffset + PAGE_SIZE else 0
                when (val res = discoveryRepository.searchAlbums(trimmed, limit = PAGE_SIZE, offset = nextOffset, yearRange = yearRange)) {
                    is AppResult.Success -> {
                        currentOffset = nextOffset
                        _uiState.update {
                            val merged = if (append) (it.albums + res.data).distinctBy { a -> a.id } else res.data
                            it.copy(
                                albums = merged,
                                songs = emptyList(),
                                artists = emptyList(),
                                isLoading = false,
                                isLoadingMore = false,
                                canLoadMore = res.data.size >= PAGE_SIZE
                            )
                        }
                    }
                    is AppResult.Failure -> _uiState.update {
                        it.copy(isLoading = false, isLoadingMore = false, errorMessage = res.error.message)
                    }
                }
            }
        }
    }

    private companion object {
        const val PAGE_SIZE = 24
    }
}

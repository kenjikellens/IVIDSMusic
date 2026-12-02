package com.kenjigames.ividsmusic

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Density
import com.kenjigames.ividsmusic.domain.model.Album
import com.kenjigames.ividsmusic.domain.model.AlbumDetails
import com.kenjigames.ividsmusic.domain.model.AppResult
import com.kenjigames.ividsmusic.domain.model.Artist
import com.kenjigames.ividsmusic.domain.model.ArtistDetails
import com.kenjigames.ividsmusic.domain.model.AudioEngineCommand
import com.kenjigames.ividsmusic.domain.model.AudioQuality
import com.kenjigames.ividsmusic.domain.model.CategoryRow
import com.kenjigames.ividsmusic.domain.model.DomainError
import com.kenjigames.ividsmusic.domain.model.DownloadItem
import com.kenjigames.ividsmusic.domain.model.EngineSnapshot
import com.kenjigames.ividsmusic.domain.model.HistoryEntry
import com.kenjigames.ividsmusic.domain.model.InterestScore
import com.kenjigames.ividsmusic.domain.model.LayoutMode
import com.kenjigames.ividsmusic.domain.model.Playlist
import com.kenjigames.ividsmusic.domain.model.SearchOverview
import com.kenjigames.ividsmusic.domain.model.StreamSource
import com.kenjigames.ividsmusic.domain.model.Track
import com.kenjigames.ividsmusic.domain.model.UpdateMode
import com.kenjigames.ividsmusic.domain.model.UserPreferences
import com.kenjigames.ividsmusic.domain.model.UserProfile
import com.kenjigames.ividsmusic.domain.port.AudioEngine
import com.kenjigames.ividsmusic.domain.port.LibraryRepository
import com.kenjigames.ividsmusic.domain.port.MusicDiscoveryRepository
import com.kenjigames.ividsmusic.domain.port.OfflineDownloadManager
import com.kenjigames.ividsmusic.domain.port.PreferencesRepository
import com.kenjigames.ividsmusic.domain.port.ScoreRepository
import com.kenjigames.ividsmusic.domain.port.StreamResolver
import com.kenjigames.ividsmusic.domain.usecase.PlaybackQueueController
import com.kenjigames.ividsmusic.domain.usecase.RecommendationEngine
import com.kenjigames.ividsmusic.domain.usecase.ResolveTrackStreamUseCase
import com.kenjigames.ividsmusic.ui.components.IvidsBrandMark
import com.kenjigames.ividsmusic.ui.components.IvidsBrandSize
import com.kenjigames.ividsmusic.ui.components.IvidsLoaderLayout
import com.kenjigames.ividsmusic.ui.components.IvidsLoaderStyle
import com.kenjigames.ividsmusic.ui.components.IvidsLoadingIndicator
import com.kenjigames.ividsmusic.ui.components.IvidsSplashOverlay
import com.kenjigames.ividsmusic.ui.components.SplashState
import com.kenjigames.ividsmusic.ui.components.ToastController
import com.kenjigames.ividsmusic.ui.i18n.AppStrings
import com.kenjigames.ividsmusic.ui.i18n.LocalStrings
import com.kenjigames.ividsmusic.ui.i18n.LocalizationManager
import com.kenjigames.ividsmusic.ui.i18n.SupportedLanguage
import com.kenjigames.ividsmusic.ui.navigation.AppNavigator
import com.kenjigames.ividsmusic.ui.navigation.AppRoute
import com.kenjigames.ividsmusic.ui.player.PlaybackTransportActions
import com.kenjigames.ividsmusic.ui.player.PlaybackTransportControls
import com.kenjigames.ividsmusic.ui.player.PlaybackTransportState
import com.kenjigames.ividsmusic.ui.player.PlayerViewModel
import com.kenjigames.ividsmusic.ui.player.TransportBarStyle
import com.kenjigames.ividsmusic.ui.screens.song.SongDetailScreen
import com.kenjigames.ividsmusic.ui.screens.song.SongDetailViewModel
import com.kenjigames.ividsmusic.ui.shell.AdaptiveAppShell
import com.kenjigames.ividsmusic.ui.shell.ContextualSidebarCoordinator
import com.kenjigames.ividsmusic.ui.shell.ShellMode
import com.kenjigames.ividsmusic.ui.shell.resolveShellMode
import com.kenjigames.ividsmusic.ui.state.AsyncFieldLoader
import com.kenjigames.ividsmusic.ui.state.AsyncFieldState
import com.kenjigames.ividsmusic.ui.theme.IvidsColorTokens
import com.kenjigames.ividsmusic.ui.theme.IvidsTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.yield
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Verifies desktop navigation to [SongDetailScreen] inside [AdaptiveAppShell] and startup
 * localization resilience across [LocalizationManager] and [AppStrings].
 */
@OptIn(ExperimentalCoroutinesApi::class)
class DesktopUiBehaviorTest {

    /**
     * Ensures [AppStrings] defaults resolve primary navigation keys such as `"you"` cleanly and
     * cancelling [LocalizationManager.initialize] never caches empty fallback dictionaries.
     */
    @Test
    fun startupLocalizationHandlesDefaultsAndCancellationCleanly() = runBlocking {
        assertEquals("You", AppStrings()["you"])

        val manager = LocalizationManager()
        val firstJob = launch(Dispatchers.Default) {
            manager.initialize("en")
        }
        yield()
        firstJob.cancelAndJoin()

        manager.initialize("nl")
        val nlStrings = manager.strings.value
        assertEquals(SupportedLanguage.NL, nlStrings.language)
        assertEquals("Jij", nlStrings["you"])
    }

    /**
     * Renders [AdaptiveAppShell] on Desktop with an active [AppRoute.SongDetail] subpage and
     * confirms [SongDetailScreen] renders cleanly without layout or composition exceptions.
     */
    @Test
    fun desktopShellRendersSongDetailSubpageCleanly() {
        System.setProperty("skiko.renderApi", "SOFTWARE")
        Dispatchers.setMain(UnconfinedTestDispatcher())
        try {
            val track = Track(
                id = "t1",
                title = "Midnight City",
                artist = "M83",
                artistId = "a1",
                album = "Hurry Up, We're Dreaming",
                albumId = "al1",
                durationSeconds = 243
            )
            val discoveryRepo = FakeDiscoveryRepo(track)
            val libraryRepo = FakeLibraryRepo(track)
            val prefsRepo = FakePrefsRepo()
            val scoreRepo = FakeScoreRepo()
            val downloadMgr = FakeDownloadMgr()
            val toast = ToastController()
            val playerVm = PlayerViewModel(
                audioEngine = FakeAudioEngineImpl(),
                queueController = PlaybackQueueController(),
                resolveStream = ResolveTrackStreamUseCase(libraryRepo, FakeStreamResolverImpl()),
                libraryRepository = libraryRepo,
                recommendationEngine = RecommendationEngine(scoreRepo, discoveryRepo) { 1_000L },
                preferencesRepository = prefsRepo,
                offlineDownloadManager = downloadMgr,
                toastController = toast
            )
            val navigator = AppNavigator(AppRoute.Home).apply {
                navigateTo(AppRoute.SongDetail(track.id))
            }
            val songVm = SongDetailViewModel(
                trackId = track.id,
                discoveryRepository = discoveryRepo,
                libraryRepository = libraryRepo
            )
            val scene = ImageComposeScene(
                width = 1280,
                height = 820,
                density = Density(1f),
                content = {
                    IvidsTheme(dynamicTintEnabled = false) {
                        CompositionLocalProvider(LocalStrings provides AppStrings()) {
                            Box(modifier = Modifier.fillMaxSize().background(IvidsColorTokens.ObsidianStage)) {
                                AdaptiveAppShell(
                                    shellMode = ShellMode.DESKTOP,
                                    currentRoute = navigator.currentRoute,
                                    canNavigateBack = true,
                                    navigator = navigator,
                                    playerState = playerVm.uiState.value,
                                    playerViewModel = playerVm,
                                    playlists = emptyList(),
                                    searchFocusTrigger = 0,
                                    onHeaderSearchSubmit = {},
                                    onCreatePlaylist = {}
                                ) { route, _ ->
                                    if (route is AppRoute.SongDetail) {
                                        SongDetailScreen(
                                            viewModel = songVm,
                                            playerState = playerVm.uiState.value,
                                            playerViewModel = playerVm,
                                            playlists = emptyList(),
                                            likedIds = emptySet(),
                                            downloadedIds = emptySet(),
                                            libraryRepository = libraryRepo,
                                            toastController = toast,
                                            onOpenArtist = { _, _ -> },
                                            onOpenAlbum = {},
                                            onOpenSongDetail = {}
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            )
            try {
                scene.render(nanoTime = 1_000_000_000L)
                scene.render(nanoTime = 2_000_000_000L)
                val img = scene.render(nanoTime = 3_000_000_000L)
                assertTrue(img.width == 1280 && img.height == 820)
            } finally {
                scene.close()
                songVm.dispose()
                playerVm.dispose()
            }
        } finally {
            Dispatchers.resetMain()
        }
    }

    /**
     * Verifies [AppNavigator.navigationSeq] increments on repeat single-top detail navigation and
     * [PlaybackTransportControls] renders cleanly when duration is zero.
     */
    @Test
    fun singleTopSongNavigationSeqAndZeroDurationScrubberWorkCleanly() {
        System.setProperty("skiko.renderApi", "SOFTWARE")
        val navigator = AppNavigator(AppRoute.Home)
        assertEquals(0L, navigator.navigationSeq.value)
        navigator.navigateTo(AppRoute.SongDetail("t1"))
        assertEquals(1L, navigator.navigationSeq.value)
        navigator.navigateTo(AppRoute.SongDetail("t1"), singleTop = true)
        assertEquals(2L, navigator.navigationSeq.value)

        val scene = ImageComposeScene(
            width = 600,
            height = 120,
            density = Density(1f),
            content = {
                IvidsTheme(dynamicTintEnabled = false) {
                    CompositionLocalProvider(LocalStrings provides AppStrings()) {
                        Box(modifier = Modifier.fillMaxSize().background(IvidsColorTokens.AbyssRail)) {
                            PlaybackTransportControls(
                                state = PlaybackTransportState(
                                    isPlaying = true,
                                    isShuffle = false,
                                    repeatMode = com.kenjigames.ividsmusic.domain.model.RepeatMode.OFF,
                                    positionMs = 5_000L,
                                    durationMs = 0L,
                                    isBuffering = false,
                                    hasPlayable = true,
                                    isSeekEnabled = false
                                ),
                                actions = PlaybackTransportActions(
                                    onTogglePlayPause = {},
                                    onPrevious = {},
                                    onNext = {},
                                    onToggleShuffle = {},
                                    onCycleRepeat = {},
                                    onSeekToFraction = {}
                                ),
                                style = TransportBarStyle.DESKTOP_DECK
                            )
                        }
                    }
                }
            }
        )
        try {
            val img = scene.render(nanoTime = 1_000_000_000L)
            assertTrue(img.width == 600 && img.height == 120)
        } finally {
            scene.close()
        }
    }

    /**
     * Verifies [AsyncFieldLoader] transitions and confirms both [IvidsLoaderStyle.Vinyl] and
     * [IvidsLoaderStyle.Spinner] render cleanly across centered and inline [IvidsLoadingIndicator] layouts.
     */
    @Test
    fun dualLoadersAndAsyncFieldStateWorkCleanly() = runBlocking {
        System.setProperty("skiko.renderApi", "SOFTWARE")
        val ready = AsyncFieldLoader.loadText { "  Album notes  " }
        assertTrue(ready is AsyncFieldState.Ready && ready.value == "Album notes")
        val blank = AsyncFieldLoader.loadText { "   " }
        assertTrue(blank is AsyncFieldState.Empty)
        val failed = AsyncFieldLoader.loadText { error("network timeout") }
        assertTrue(failed is AsyncFieldState.Empty)

        val scene = ImageComposeScene(
            width = 480,
            height = 320,
            density = Density(1f),
            content = {
                IvidsTheme(dynamicTintEnabled = false) {
                    androidx.compose.foundation.layout.Column(
                        modifier = Modifier.fillMaxSize().background(IvidsColorTokens.ObsidianStage)
                    ) {
                        IvidsLoadingIndicator(
                            style = IvidsLoaderStyle.Spinner(),
                            layout = IvidsLoaderLayout.CENTERED_BLOCK,
                            label = "Loading"
                        )
                        IvidsLoadingIndicator(
                            style = IvidsLoaderStyle.Vinyl(),
                            layout = IvidsLoaderLayout.INLINE_ROW,
                            label = "Buffering"
                        )
                    }
                }
            }
        )
        try {
            val img = scene.render(nanoTime = 1_000_000_000L)
            assertTrue(img.width == 480 && img.height == 320)
        } finally {
            scene.close()
        }
    }

    /**
     * Verifies Desktop Frame-0 [resolveShellMode], the [ContextualSidebarCoordinator] Song -> Artist -> Album -> Song
     * loop transitions, and clean rendering of [IvidsBrandMark] and [IvidsSplashOverlay].
     */
    @Test
    fun desktopStartupShellSplashWordmarkAndSidebarLoopWorkCleanly() {
        System.setProperty("skiko.renderApi", "SOFTWARE")
        assertEquals(
            ShellMode.DESKTOP,
            resolveShellMode(
                layoutMode = LayoutMode.AUTO,
                isTvDevice = false,
                widthDp = androidx.compose.ui.unit.Dp(320f),
                heightDp = androidx.compose.ui.unit.Dp(400f),
                isDesktopPlatform = true,
                allowCompactOnDesktop = false
            )
        )
        assertEquals(
            ShellMode.MOBILE,
            resolveShellMode(
                layoutMode = LayoutMode.AUTO,
                isTvDevice = false,
                widthDp = androidx.compose.ui.unit.Dp(320f),
                heightDp = androidx.compose.ui.unit.Dp(400f),
                isDesktopPlatform = true,
                allowCompactOnDesktop = true
            )
        )

        val coordinator = ContextualSidebarCoordinator()
        val songRoute = AppRoute.SongDetail("t1")
        coordinator.syncOwnerRoute(songRoute)
        coordinator.publishCompanionMatching(
            predicate = { it is AppRoute.SongDetail && it.trackId == "t1" },
            companion = AppRoute.ArtistDetail("a1", "M83")
        )
        assertEquals(AppRoute.ArtistDetail("a1", "M83"), coordinator.companionTarget.value?.route)

        val artistRoute = AppRoute.ArtistDetail("a1", "M83")
        coordinator.syncOwnerRoute(artistRoute)
        coordinator.publishCompanionMatching(
            predicate = { it is AppRoute.ArtistDetail && it.artistId == "a1" },
            companion = AppRoute.AlbumDetail("al1")
        )
        assertEquals(AppRoute.AlbumDetail("al1"), coordinator.companionTarget.value?.route)

        val albumRoute = AppRoute.AlbumDetail("al1")
        coordinator.syncOwnerRoute(albumRoute)
        coordinator.openTrackInAlbumSidebar(
            predicate = { it is AppRoute.AlbumDetail && it.albumId == "al1" },
            trackId = "t2"
        )
        assertEquals(AppRoute.SongDetail("t2", preferSidebarOnDesktop = true), coordinator.companionTarget.value?.route)

        val scene = ImageComposeScene(
            width = 800,
            height = 600,
            density = Density(1f),
            content = {
                IvidsTheme(dynamicTintEnabled = false) {
                    Box(modifier = Modifier.fillMaxSize().background(IvidsColorTokens.ObsidianStage)) {
                        IvidsBrandMark(size = IvidsBrandSize.COMPACT)
                        IvidsSplashOverlay(state = SplashState.Visible)
                    }
                }
            }
        )
        try {
            val img = scene.render(nanoTime = 1_000_000_000L)
            assertTrue(img.width == 800 && img.height == 600)
        } finally {
            scene.close()
        }
    }

    private class FakeAudioEngineImpl : AudioEngine {
        override val snapshot = MutableStateFlow(EngineSnapshot())
        override val externalCommands: Flow<AudioEngineCommand> = MutableSharedFlow()
        override suspend fun play(source: StreamSource, track: Track) = AppResult.Success(Unit)
        override suspend fun pause() {}
        override suspend fun resume() {}
        override suspend fun seekTo(positionMs: Long) {}
        override suspend fun setVolume(volume: Float) {}
        override suspend fun stop() {}
        override fun release() {}
    }

    private class FakeStreamResolverImpl : StreamResolver {
        override suspend fun resolve(track: Track, preferredQuality: AudioQuality) =
            AppResult.Failure(DomainError.StreamNotFound("none"))
        override suspend fun resolveUrl(videoUrlOrId: String, preferredQuality: AudioQuality) =
            AppResult.Failure(DomainError.StreamNotFound("none"))
        override fun invalidate(trackId: String) {}
    }

    private class FakePrefsRepo : PreferencesRepository {
        private val flow = MutableStateFlow(UserPreferences())
        override val preferences: Flow<UserPreferences> = flow
        override val profile: Flow<UserProfile> = MutableStateFlow(UserProfile())
        override suspend fun setDownloadQuality(quality: AudioQuality) = AppResult.Success(Unit)
        override suspend fun setUiScale(scale: Float) = AppResult.Success(Unit)
        override suspend fun setLanguageCode(code: String) = AppResult.Success(Unit)
        override suspend fun setDynamicTintEnabled(enabled: Boolean) = AppResult.Success(Unit)
        override suspend fun setAutoUpdateEnabled(enabled: Boolean) = AppResult.Success(Unit)
        override suspend fun setUpdateMode(mode: UpdateMode) = AppResult.Success(Unit)
        override suspend fun setLayoutMode(mode: LayoutMode) = AppResult.Success(Unit)
        override suspend fun setVolumeState(volume: Float, isMuted: Boolean) = AppResult.Success(Unit)
        override suspend fun updateProfile(displayName: String, bio: String, avatarUri: String?) = AppResult.Success(Unit)
        override suspend fun addListeningSeconds(seconds: Long) = AppResult.Success(Unit)
        override suspend fun addRecentSearch(query: String) = AppResult.Success(Unit)
        override suspend fun removeRecentSearch(query: String) = AppResult.Success(Unit)
        override suspend fun clearRecentSearches() = AppResult.Success(Unit)
        override suspend fun setAutoplayEnabled(enabled: Boolean) = AppResult.Success(Unit)
    }

    private class FakeScoreRepo : ScoreRepository {
        override fun observeAllScores(): Flow<List<InterestScore>> = emptyFlow()
        override suspend fun getAllScores(): List<InterestScore> = emptyList()
        override suspend fun getScore(entityKey: String): InterestScore? = null
        override suspend fun upsertScore(score: InterestScore) = AppResult.Success(Unit)
        override suspend fun clearAllScores() = AppResult.Success(Unit)
    }

    private class FakeDiscoveryRepo(private val track: Track) : MusicDiscoveryRepository {
        override suspend fun searchTracks(query: String, limit: Int, offset: Int, yearRange: IntRange?) =
            AppResult.Success(emptyList<Track>())
        override suspend fun searchArtists(query: String, limit: Int, offset: Int) =
            AppResult.Success(emptyList<Artist>())
        override suspend fun searchAlbums(query: String, limit: Int, offset: Int, yearRange: IntRange?) =
            AppResult.Success(emptyList<Album>())
        override suspend fun searchOverview(query: String, limitPerSection: Int, yearRange: IntRange?) =
            AppResult.Success(SearchOverview(artists = emptyList(), songs = emptyList(), albums = emptyList()))
        override suspend fun getGenreCharts(genres: List<String>) = AppResult.Success(emptyList<CategoryRow>())
        override suspend fun getChartTracks(limit: Int) = AppResult.Success(listOf(track))
        override suspend fun getTrackDetails(trackId: String) = AppResult.Success(track)
        override suspend fun getArtistDetails(artistId: String, artistNameHint: String) =
            AppResult.Success(ArtistDetails(Artist(artistId, "M83"), emptyList(), emptyList(), emptyList()))
        override suspend fun getAlbumDetails(albumId: String) =
            AppResult.Success(AlbumDetails(Album(albumId, "Album", "M83"), listOf(track)))
        override suspend fun getRelatedTracks(trackId: String, limit: Int) = AppResult.Success(emptyList<Track>())
        override suspend fun getGenreTracks(genreName: String, limit: Int) = AppResult.Success(emptyList<Track>())
    }

    private class FakeLibraryRepo(private val track: Track) : LibraryRepository {
        override fun observeLikedTracks() = MutableStateFlow(emptyList<Track>())
        override fun observeDownloadedTracks() = MutableStateFlow(emptyList<Track>())
        override fun observeSavedAlbums() = MutableStateFlow(emptyList<Album>())
        override fun observePlaylists() = MutableStateFlow(emptyList<Playlist>())
        override fun observePlaylist(playlistId: Long) = MutableStateFlow<Playlist?>(null)
        override fun observeHistory() = MutableStateFlow(emptyList<HistoryEntry>())
        override suspend fun getTrack(trackId: String) = track
        override suspend fun upsertTrack(track: Track) = AppResult.Success(Unit)
        override suspend fun setTrackLiked(track: Track, liked: Boolean) = AppResult.Success(Unit)
        override suspend fun setAlbumSaved(album: Album, saved: Boolean) = AppResult.Success(Unit)
        override suspend fun markTrackDownloaded(track: Track, filePath: String, quality: AudioQuality) = AppResult.Success(Unit)
        override suspend fun removeDownloadedTrack(trackId: String) = AppResult.Success(Unit)
        override suspend fun recordHistory(track: Track, playedTimestampMs: Long) = AppResult.Success(Unit)
        override suspend fun clearHistory() = AppResult.Success(Unit)
        override suspend fun createPlaylist(title: String, description: String) = AppResult.Success(Playlist(1L, title, description))
        override suspend fun renamePlaylist(playlistId: Long, newTitle: String, newDescription: String?) = AppResult.Success(Unit)
        override suspend fun deletePlaylist(playlistId: Long) = AppResult.Success(Unit)
        override suspend fun addTrackToPlaylist(playlistId: Long, track: Track) = AppResult.Success(Unit)
        override suspend fun removeTrackFromPlaylist(playlistId: Long, trackId: String) = AppResult.Success(Unit)
        override suspend fun reorderPlaylistTracks(playlistId: Long, orderedTrackIds: List<String>) = AppResult.Success(Unit)
    }

    private class FakeDownloadMgr : OfflineDownloadManager {
        override val downloads: StateFlow<List<DownloadItem>> = MutableStateFlow(emptyList())
        override val downloadDirectoryPath: StateFlow<String> = MutableStateFlow("")
        override suspend fun previewUrl(youtubeUrl: String) = AppResult.Success(emptyList<Track>())
        override suspend fun enqueue(track: Track, quality: AudioQuality) = AppResult.Success("id")
        override suspend fun enqueueUrl(youtubeUrl: String, quality: AudioQuality, customTitle: String?) = AppResult.Success("id")
        override suspend fun cancel(downloadId: String) {}
        override suspend fun deleteOfflineFile(trackId: String) = AppResult.Success(Unit)
        override suspend fun scanSavedDirectory() = AppResult.Success(emptyList<Track>())
        override suspend fun getSavedStorageBytes() = 0L
        override suspend fun setCustomSaveDirectory(path: String) = AppResult.Success(Unit)
        override suspend fun clearAudioCache() = AppResult.Success(Unit)
        override suspend fun getAudioCacheBytes() = 0L
        override fun getSavedDirectoryPath() = ""
    }
}

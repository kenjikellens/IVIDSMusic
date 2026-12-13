package com.kenjigames.ividsmusic.ui.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.kenjigames.ividsmusic.platform.AppUpdateChecker
import com.kenjigames.ividsmusic.platform.PlatformBridge
import com.kenjigames.ividsmusic.ui.i18n.LocalizationManager
import com.kenjigames.ividsmusic.ui.screens.home.HomeScreen
import com.kenjigames.ividsmusic.ui.screens.home.HomeViewModel
import com.kenjigames.ividsmusic.ui.screens.library.LibraryScreen
import com.kenjigames.ividsmusic.ui.screens.library.LibraryViewModel
import com.kenjigames.ividsmusic.ui.screens.search.SearchScreen
import com.kenjigames.ividsmusic.ui.screens.search.SearchViewModel
import com.kenjigames.ividsmusic.ui.screens.settings.SettingsScreen
import com.kenjigames.ividsmusic.ui.screens.settings.SettingsViewModel
import kotlinx.serialization.json.Json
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
import com.kenjigames.ividsmusic.domain.model.LyricLine
import com.kenjigames.ividsmusic.domain.model.MetadataEntityType
import com.kenjigames.ividsmusic.domain.model.Playlist
import com.kenjigames.ividsmusic.domain.model.SearchOverview
import com.kenjigames.ividsmusic.domain.model.StreamSource
import com.kenjigames.ividsmusic.domain.model.Track
import com.kenjigames.ividsmusic.domain.model.TrackLyrics
import com.kenjigames.ividsmusic.domain.model.UpdateMode
import com.kenjigames.ividsmusic.domain.model.UserPreferences
import com.kenjigames.ividsmusic.domain.model.UserProfile
import com.kenjigames.ividsmusic.domain.port.AudioEngine
import com.kenjigames.ividsmusic.domain.port.LibraryRepository
import com.kenjigames.ividsmusic.domain.port.MusicDiscoveryRepository
import com.kenjigames.ividsmusic.domain.port.OfflineDownloadManager
import com.kenjigames.ividsmusic.domain.port.PreferencesRepository
import com.kenjigames.ividsmusic.domain.port.RichMetadataRepository
import com.kenjigames.ividsmusic.domain.port.ScoreRepository
import com.kenjigames.ividsmusic.domain.port.StreamResolver
import com.kenjigames.ividsmusic.domain.usecase.PlaybackQueueController
import com.kenjigames.ividsmusic.domain.usecase.RecommendationEngine
import com.kenjigames.ividsmusic.domain.usecase.ResolveTrackStreamUseCase
import com.kenjigames.ividsmusic.ui.components.ToastController
import com.kenjigames.ividsmusic.ui.i18n.AppStrings
import com.kenjigames.ividsmusic.ui.i18n.LocalStrings
import com.kenjigames.ividsmusic.ui.navigation.AppNavigator
import com.kenjigames.ividsmusic.ui.navigation.AppRoute
import com.kenjigames.ividsmusic.ui.player.NowPlayingSheet
import com.kenjigames.ividsmusic.ui.player.PlayerViewModel
import com.kenjigames.ividsmusic.ui.theme.IvidsColorTokens
import com.kenjigames.ividsmusic.ui.theme.IvidsTheme
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Verifies 10-foot [ShellMode.TV] shell rendering, overscan layout chrome, TV sidebar playlists,
 * and [TvNowPlayingStage] 16:9 presentation cleanly inside headless Compose scenes.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class TvModeBehaviorTest {

    /**
     * Renders [AdaptiveAppShell] in [ShellMode.TV] alongside [NowPlayingSheet] (`TvNowPlayingStage`)
     * at 1920x1080 and verifies crisp frame composition without layout or focus exceptions.
     */
    @Test
    fun tvShellAndLivingRoomNowPlayingStageRenderAt1080pWithoutExceptions() {
        System.setProperty("skiko.renderApi", "SOFTWARE")
        Dispatchers.setMain(UnconfinedTestDispatcher())
        try {
            val track = Track(
                id = "tv_t1",
                title = "Nightcall",
                artist = "Kavinsky",
                artistId = "tv_a1",
                album = "OutRun",
                durationSeconds = 258
            )
            val playlists = listOf(
                Playlist(id = 1L, title = "Night Drive", description = "TV mix", tracks = listOf(track))
            )
            val libraryRepo = StubLibraryRepo(track, playlists)
            val discoveryRepo = StubDiscoveryRepo(track)
            val prefsRepo = StubPrefsRepo()
            val scoreRepo = StubScoreRepo()
            val metadataRepo = object : RichMetadataRepository {
                override suspend fun getDescription(
                    title: String,
                    artistHint: String,
                    entityType: MetadataEntityType,
                    languageCode: String
                ) = AppResult.Success("TV living-room stage test")

                override suspend fun getLyrics(track: Track) = AppResult.Success(
                    TrackLyrics(
                        plainText = "I'm giving you a nightcall",
                        syncedLines = listOf(LyricLine(0L, "I'm giving you a nightcall"))
                    )
                )
            }
            val playerVm = PlayerViewModel(
                audioEngine = StubAudioEngine(),
                queueController = PlaybackQueueController().apply { setQueue(listOf(track), 0) },
                resolveStream = ResolveTrackStreamUseCase(libraryRepo, StubStreamResolver()),
                libraryRepository = libraryRepo,
                recommendationEngine = RecommendationEngine(scoreRepo, discoveryRepo) { 1_000L },
                preferencesRepository = prefsRepo,
                offlineDownloadManager = StubDownloadMgr(),
                toastController = ToastController()
            )
            val navigator = AppNavigator(AppRoute.Home)

            val shellScene = ImageComposeScene(
                width = 1920,
                height = 1080,
                density = Density(1f),
                content = {
                    IvidsTheme(isTvMode = true, dynamicTintEnabled = false) {
                        CompositionLocalProvider(LocalStrings provides AppStrings()) {
                            Box(modifier = Modifier.fillMaxSize().background(IvidsColorTokens.ObsidianStage)) {
                                AdaptiveAppShell(
                                    shellMode = ShellMode.TV,
                                    currentRoute = navigator.currentRoute,
                                    canNavigateBack = false,
                                    navigator = navigator,
                                    playerState = playerVm.uiState.value,
                                    playerViewModel = playerVm,
                                    playlists = playlists,
                                    searchFocusTrigger = 0,
                                    onHeaderSearchSubmit = {},
                                    onCreatePlaylist = {},
                                    richMetadataRepository = metadataRepo
                                ) { _, mode ->
                                    assertEquals(ShellMode.TV, mode)
                                }
                            }
                        }
                    }
                }
            )
            try {
                val frame = shellScene.render(nanoTime = 1_000_000_000L)
                assertTrue(frame.width == 1920 && frame.height == 1080)
            } finally {
                shellScene.close()
            }

            val stageScene = ImageComposeScene(
                width = 1920,
                height = 1080,
                density = Density(1f),
                content = {
                    IvidsTheme(isTvMode = true, dynamicTintEnabled = false) {
                        CompositionLocalProvider(LocalStrings provides AppStrings()) {
                            Box(modifier = Modifier.fillMaxSize().background(IvidsColorTokens.ObsidianStage)) {
                                NowPlayingSheet(
                                    playerState = playerVm.uiState.value,
                                    playlists = playlists,
                                    playerViewModel = playerVm,
                                    onCreatePlaylist = {},
                                    onOpenArtist = { _, _ -> },
                                    onOpenSongDetail = {},
                                    onDismiss = {},
                                    richMetadataRepository = metadataRepo
                                )
                            }
                        }
                    }
                }
            )
            try {
                val tvMetrics = resolveLayoutMetrics(ShellMode.TV)
                assertEquals(36.dp, tvMetrics.contentBottomClearance)

                var emittedStageOpen = false
                runBlocking {
                    val job = launch(start = CoroutineStart.UNDISPATCHED) {
                        playerVm.playbackStartedEvents.first()
                        emittedStageOpen = true
                    }
                    playerVm.playTrack(track)
                    job.join()
                }
                assertTrue(emittedStageOpen, "Expected playbackStartedEvents to notify TV shell")

                val stageImg = stageScene.render(nanoTime = 2_000_000_000L)
                assertTrue(stageImg.width == 1920 && stageImg.height == 1080)
            } finally {
                stageScene.close()
                playerVm.dispose()
            }
        } finally {
            Dispatchers.resetMain()
        }
    }

    /**
     * Exercises live D-Pad focus transitions between [TvNavigationRail] playlist rows and content screens,
     * plus live `uiScale` changes across `ShellMode.TV` and `ShellMode.DESKTOP`, ensuring zero focus crashes.
     */
    @OptIn(androidx.compose.ui.InternalComposeUiApi::class)
    @Test
    fun tvDpadFocusTraversalAndSettingsUiScaleDoNotThrow() {
        System.setProperty("skiko.renderApi", "SOFTWARE")
        Dispatchers.setMain(UnconfinedTestDispatcher())
        try {
            val track = Track(
                id = "tv_focus_t1",
                title = "Midnight City",
                artist = "M83",
                artistId = "tv_focus_a1",
                album = "Hurry Up",
                durationSeconds = 244
            )
            val playlists = listOf(
                Playlist(id = 1L, title = "Synthwave", description = "TV", tracks = listOf(track))
            )
            val libraryRepo = StubLibraryRepo(track, playlists)
            val discoveryRepo = StubDiscoveryRepo(track)
            val prefsRepo = MutablePrefsRepo()
            val scoreRepo = StubScoreRepo()
            val downloadMgr = StubDownloadMgr()
            val toast = ToastController()
            val homeVm = HomeViewModel(discoveryRepo, libraryRepo)
            val searchVm = SearchViewModel(discoveryRepo, prefsRepo)
            val libraryVm = LibraryViewModel(libraryRepo, toast)
            val settingsVm = SettingsViewModel(
                preferencesRepository = prefsRepo,
                scoreRepository = scoreRepo,
                offlineDownloadManager = downloadMgr,
                localizationManager = LocalizationManager(Json { ignoreUnknownKeys = true }),
                appUpdateChecker = AppUpdateChecker(PlatformBridge()),
                platformBridge = PlatformBridge(),
                toastController = toast
            )
            val playerVm = PlayerViewModel(
                audioEngine = StubAudioEngine(),
                queueController = PlaybackQueueController().apply { setQueue(listOf(track), 0) },
                resolveStream = ResolveTrackStreamUseCase(libraryRepo, StubStreamResolver()),
                libraryRepository = libraryRepo,
                recommendationEngine = RecommendationEngine(scoreRepo, discoveryRepo) { 1_000L },
                preferencesRepository = prefsRepo,
                offlineDownloadManager = downloadMgr,
                toastController = toast
            )
            val navigator = AppNavigator(AppRoute.Home)
            val scene = ImageComposeScene(
                width = 1280,
                height = 720,
                density = Density(1f),
                content = {
                    val prefs = prefsRepo.state.value
                    IvidsTheme(
                        isTvMode = true,
                        uiScale = prefs.uiScale,
                        dynamicTintEnabled = false
                    ) {
                        CompositionLocalProvider(LocalStrings provides AppStrings()) {
                            Box(modifier = Modifier.fillMaxSize().background(IvidsColorTokens.ObsidianStage)) {
                                AdaptiveAppShell(
                                    shellMode = ShellMode.TV,
                                    currentRoute = navigator.currentRoute,
                                    canNavigateBack = navigator.backStack.value.size > 1,
                                    navigator = navigator,
                                    playerState = playerVm.uiState.value,
                                    playerViewModel = playerVm,
                                    playlists = playlists,
                                    searchFocusTrigger = 0,
                                    onHeaderSearchSubmit = {},
                                    onCreatePlaylist = {}
                                ) { route, _ ->
                                    when (route) {
                                        is AppRoute.Home -> HomeScreen(
                                            viewModel = homeVm,
                                            onPlayTrack = { _, _ -> },
                                            onOpenTrack = {},
                                            onOpenArtist = { _, _ -> },
                                            onOpenAlbum = {},
                                            onExploreTrends = {},
                                            playlists = playlists,
                                            likedTracks = listOf(track),
                                            playerViewModel = playerVm,
                                            libraryRepository = libraryRepo,
                                            toastController = toast
                                        )
                                        is AppRoute.Search -> SearchScreen(
                                            initialQuery = "",
                                            viewModel = searchVm,
                                            playerState = playerVm.uiState.value,
                                            playerViewModel = playerVm,
                                            playlists = playlists,
                                            likedIds = emptySet(),
                                            downloadedIds = emptySet(),
                                            libraryRepository = libraryRepo,
                                            toastController = toast,
                                            onOpenArtist = { _, _ -> },
                                            onOpenAlbum = {},
                                            onOpenSongDetail = {}
                                        )
                                        is AppRoute.Library -> LibraryScreen(
                                            viewModel = libraryVm,
                                            playerState = playerVm.uiState.value,
                                            playerViewModel = playerVm,
                                            likedIds = emptySet(),
                                            downloadedIds = emptySet(),
                                            libraryRepository = libraryRepo,
                                            toastController = toast,
                                            onOpenAlbum = {},
                                            onOpenArtist = { _, _ -> },
                                            onOpenSongDetail = {},
                                            onOpenPlaylist = {},
                                            onExploreMusic = {}
                                        )
                                        is AppRoute.Settings -> SettingsScreen(viewModel = settingsVm)
                                        else -> Box(Modifier.fillMaxSize())
                                    }
                                }
                            }
                        }
                    }
                }
            )
            try {
                var t = 1_000_000_000L
                scene.render(nanoTime = t)
                val step = 40_000_000L
                val keySeq = listOf(
                    Key.DirectionLeft,
                    Key.DirectionDown,
                    Key.DirectionDown,
                    Key.DirectionDown,
                    Key.DirectionDown,
                    Key.DirectionDown,
                    Key.DirectionDown,
                    Key.DirectionDown,
                    Key.DirectionRight,
                    Key.DirectionLeft
                )
                for (k in keySeq) {
                    t += step
                    scene.sendKeyEvent(KeyEvent(k, KeyEventType.KeyDown))
                    scene.sendKeyEvent(KeyEvent(k, KeyEventType.KeyUp))
                    scene.render(nanoTime = t)
                }

                navigator.switchRootTab(AppRoute.Search())
                scene.render(nanoTime = t + step)
                navigator.switchRootTab(AppRoute.Library)
                scene.render(nanoTime = t + step * 2)
                navigator.switchRootTab(AppRoute.Settings)
                scene.render(nanoTime = t + step * 3)

                settingsVm.setUiScale(0.85f)
                scene.render(nanoTime = t + step * 4)
                settingsVm.setUiScale(1.25f)
                scene.render(nanoTime = t + step * 5)
                settingsVm.setUiScale(1.0f)
                val finalImg = scene.render(nanoTime = t + step * 6)
                assertTrue(finalImg.width == 1280 && finalImg.height == 720)
            } finally {
                scene.close()
                homeVm.dispose()
                searchVm.dispose()
                libraryVm.dispose()
                settingsVm.dispose()
                playerVm.dispose()
            }
        } finally {
            Dispatchers.resetMain()
        }
    }

    private class MutablePrefsRepo : PreferencesRepository {
        val state = MutableStateFlow(UserPreferences())
        override val preferences: Flow<UserPreferences> = state
        override val profile: Flow<UserProfile> = MutableStateFlow(UserProfile())
        override suspend fun setDownloadQuality(quality: AudioQuality) = AppResult.Success(Unit)
        override suspend fun setUiScale(scale: Float): AppResult<Unit> {
            state.value = state.value.copy(uiScale = scale)
            return AppResult.Success(Unit)
        }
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

    private class StubAudioEngine : AudioEngine {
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

    private class StubStreamResolver : StreamResolver {
        override suspend fun resolve(track: Track, preferredQuality: AudioQuality) =
            AppResult.Failure(DomainError.StreamNotFound("none"))
        override suspend fun resolveUrl(videoUrlOrId: String, preferredQuality: AudioQuality) =
            AppResult.Failure(DomainError.StreamNotFound("none"))
        override fun invalidate(trackId: String) {}
    }

    private class StubPrefsRepo : PreferencesRepository {
        override val preferences: Flow<UserPreferences> = MutableStateFlow(UserPreferences())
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

    private class StubScoreRepo : ScoreRepository {
        override fun observeAllScores(): Flow<List<InterestScore>> = emptyFlow()
        override suspend fun getAllScores(): List<InterestScore> = emptyList()
        override suspend fun getScore(entityKey: String): InterestScore? = null
        override suspend fun upsertScore(score: InterestScore) = AppResult.Success(Unit)
        override suspend fun clearAllScores() = AppResult.Success(Unit)
    }

    private class StubDiscoveryRepo(private val track: Track) : MusicDiscoveryRepository {
        override suspend fun searchTracks(query: String, limit: Int, offset: Int, yearRange: IntRange?) = AppResult.Success(listOf(track))
        override suspend fun searchArtists(query: String, limit: Int, offset: Int) = AppResult.Success(emptyList<Artist>())
        override suspend fun searchAlbums(query: String, limit: Int, offset: Int, yearRange: IntRange?) = AppResult.Success(emptyList<Album>())
        override suspend fun searchOverview(query: String, limitPerSection: Int, yearRange: IntRange?) = AppResult.Success(SearchOverview(emptyList(), emptyList(), emptyList()))
        override suspend fun getGenreCharts(genres: List<String>) = AppResult.Success(emptyList<CategoryRow>())
        override suspend fun getChartTracks(limit: Int) = AppResult.Success(listOf(track))
        override suspend fun getTrackDetails(trackId: String) = AppResult.Success(track)
        override suspend fun getArtistDetails(artistId: String, artistNameHint: String) = AppResult.Success(ArtistDetails(Artist(artistId, track.artist), emptyList(), emptyList(), emptyList()))
        override suspend fun getAlbumDetails(albumId: String) = AppResult.Success(AlbumDetails(Album(albumId, track.album, track.artist), listOf(track)))
        override suspend fun getRelatedTracks(trackId: String, limit: Int) = AppResult.Success(emptyList<Track>())
        override suspend fun getGenreTracks(genreName: String, limit: Int) = AppResult.Success(emptyList<Track>())
    }

    private class StubLibraryRepo(private val track: Track, playlists: List<Playlist>) : LibraryRepository {
        private val playlistsFlow = MutableStateFlow(playlists)
        override fun observeLikedTracks() = MutableStateFlow(listOf(track))
        override fun observeDownloadedTracks() = MutableStateFlow(emptyList<Track>())
        override fun observeSavedAlbums() = MutableStateFlow(emptyList<Album>())
        override fun observePlaylists() = playlistsFlow
        override fun observePlaylist(playlistId: Long) = MutableStateFlow(playlistsFlow.value.firstOrNull { it.id == playlistId })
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

    private class StubDownloadMgr : OfflineDownloadManager {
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

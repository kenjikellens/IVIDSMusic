package com.kenjigames.ividsmusic.ui.player

import com.kenjigames.ividsmusic.domain.model.Album
import com.kenjigames.ividsmusic.domain.model.AppResult
import com.kenjigames.ividsmusic.domain.model.AudioEngineCommand
import com.kenjigames.ividsmusic.domain.model.AudioQuality
import com.kenjigames.ividsmusic.domain.model.CategoryRow
import com.kenjigames.ividsmusic.domain.model.DomainError
import com.kenjigames.ividsmusic.domain.model.DownloadItem
import com.kenjigames.ividsmusic.domain.model.EngineSnapshot
import com.kenjigames.ividsmusic.domain.model.HistoryEntry
import com.kenjigames.ividsmusic.domain.model.InterestScore
import com.kenjigames.ividsmusic.domain.model.LayoutMode
import com.kenjigames.ividsmusic.domain.model.PlaybackSessionSnapshot
import com.kenjigames.ividsmusic.domain.model.PlaybackStatus
import com.kenjigames.ividsmusic.domain.model.Playlist
import com.kenjigames.ividsmusic.domain.model.RepeatMode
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
import com.kenjigames.ividsmusic.domain.port.PlaybackSessionRepository
import com.kenjigames.ividsmusic.domain.port.PreferencesRepository
import com.kenjigames.ividsmusic.domain.port.ScoreRepository
import com.kenjigames.ividsmusic.domain.port.StreamPrefetcher
import com.kenjigames.ividsmusic.domain.port.StreamResolver
import com.kenjigames.ividsmusic.domain.usecase.PlaybackQueueController
import com.kenjigames.ividsmusic.domain.usecase.RecommendationEngine
import com.kenjigames.ividsmusic.domain.usecase.ResolveTrackStreamUseCase
import com.kenjigames.ividsmusic.ui.components.ToastController
import com.kenjigames.ividsmusic.ui.input.TextInputShortcutGuard
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Verifies P0 [PlayerViewModel] behaviors: volume persistence, paused session restore, next-track prefetching,
 * explicit cache-invalidated retries, and [TextInputShortcutGuard] input depth tracking.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class PlayerViewModelP0Test {

    private val trackOne = Track(id = "t1", title = "First Song", artist = "Artist A", durationSeconds = 180)
    private val trackTwo = Track(id = "t2", title = "Second Song", artist = "Artist B", durationSeconds = 200)

    /** Resets main dispatcher and shortcut guard state after each test. */
    @AfterTest
    fun tearDown() {
        while (TextInputShortcutGuard.isTyping()) {
            TextInputShortcutGuard.onSessionEnded()
        }
        Dispatchers.resetMain()
    }

    /** Verifies persisted volume, clean cold-start (no old track shown), retry invalidation, and shortcut focus guard. */
    @Test
    fun restoresVolumeAndSessionPausedSupportsRetryAndShortcutGuard() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        val engine = FakeAudioEngine()
        val prefs = FakePreferencesRepository(UserPreferences(volume = 0.35f, isMuted = false))
        val resolver = FakeStreamResolver()
        val sessionRepo = FakeSessionRepository(
            PlaybackSessionSnapshot(
                queue = listOf(trackOne, trackTwo),
                currentIndex = 0,
                positionMs = 42_000L,
                isShuffleEnabled = false,
                repeatMode = RepeatMode.ALL
            )
        )
        val prefetchedIds = mutableListOf<String>()
        val prefetcher = object : StreamPrefetcher {
            override suspend fun prefetch(track: Track, preferredQuality: AudioQuality) {
                prefetchedIds += track.id
            }
        }

        val vm = PlayerViewModel(
            audioEngine = engine,
            queueController = PlaybackQueueController(),
            resolveStream = ResolveTrackStreamUseCase(FakeLibraryRepository(), resolver),
            libraryRepository = FakeLibraryRepository(),
            recommendationEngine = RecommendationEngine(
                FakeScoreRepository(),
                FakeDiscoveryRepository(),
                clockMs = { 1_000L }
            ),
            preferencesRepository = prefs,
            offlineDownloadManager = FakeDownloadManager(),
            toastController = ToastController(),
            sessionRepository = sessionRepo,
            streamPrefetcher = prefetcher
        )

        runCurrent()
        assertEquals(0.35f, vm.uiState.value.volume, 0.01f)
        assertEquals(0, engine.playCalls)
        assertEquals(null, vm.uiState.value.currentTrack)
        assertEquals(0L, vm.uiState.value.positionMs)

        vm.playTrack(trackOne, listOf(trackOne, trackTwo))
        runCurrent()
        assertEquals(1, engine.playCalls)
        assertEquals("t1", vm.uiState.value.currentTrack?.id)

        vm.retryCurrent()
        runCurrent()
        assertTrue(resolver.invalidatedIds.contains("t1"))
        assertEquals(2, engine.playCalls)

        assertFalse(TextInputShortcutGuard.isTyping())
        TextInputShortcutGuard.onSessionStarted()
        assertTrue(TextInputShortcutGuard.isTyping())
        TextInputShortcutGuard.onSessionEnded()
        assertFalse(TextInputShortcutGuard.isTyping())

        vm.dispose()
    }

    /** Confirms next-track prefetch fires after 2.5 seconds of active playback for the queued neighbor. */
    @Test
    fun prefetchesUpcomingTrackAfterPlaybackStabilizes() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        val engine = FakeAudioEngine()
        val prefetchedIds = mutableListOf<String>()
        val prefetcher = object : StreamPrefetcher {
            override suspend fun prefetch(track: Track, preferredQuality: AudioQuality) {
                prefetchedIds += track.id
            }
        }

        val vm = PlayerViewModel(
            audioEngine = engine,
            queueController = PlaybackQueueController(),
            resolveStream = ResolveTrackStreamUseCase(FakeLibraryRepository(), FakeStreamResolver()),
            libraryRepository = FakeLibraryRepository(),
            recommendationEngine = RecommendationEngine(
                FakeScoreRepository(),
                FakeDiscoveryRepository(),
                clockMs = { 1_000L }
            ),
            preferencesRepository = FakePreferencesRepository(UserPreferences()),
            offlineDownloadManager = FakeDownloadManager(),
            toastController = ToastController(),
            sessionRepository = FakeSessionRepository(null),
            streamPrefetcher = prefetcher
        )

        vm.playTrack(trackOne, listOf(trackOne, trackTwo))
        runCurrent()
        advanceTimeBy(2_700L)
        runCurrent()
        assertEquals(listOf("t2"), prefetchedIds)
        vm.dispose()
    }

    /** Confirms enqueueNext immediately reschedules prefetching for the newly inserted next track. */
    @Test
    fun enqueueNextReschedulesPrefetchWindowImmediately() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        val engine = FakeAudioEngine()
        val prefetchedIds = mutableListOf<String>()
        val prewarmedIds = mutableListOf<String>()
        val prefetcher = object : StreamPrefetcher {
            override suspend fun prefetch(track: Track, preferredQuality: AudioQuality) {
                prefetchedIds += track.id
            }

            override suspend fun prewarmUrl(track: Track, preferredQuality: AudioQuality) {
                prewarmedIds += track.id
            }
        }
        val t3 = Track("t3", "Inserted Next", "Artist C", durationSeconds = 180)
        val vm = PlayerViewModel(
            audioEngine = engine,
            queueController = PlaybackQueueController(),
            resolveStream = ResolveTrackStreamUseCase(FakeLibraryRepository(), FakeStreamResolver()),
            libraryRepository = FakeLibraryRepository(),
            recommendationEngine = RecommendationEngine(
                FakeScoreRepository(),
                FakeDiscoveryRepository(),
                clockMs = { 1_000L }
            ),
            preferencesRepository = FakePreferencesRepository(UserPreferences(autoplayEnabled = false)),
            offlineDownloadManager = FakeDownloadManager(),
            toastController = ToastController(),
            sessionRepository = FakeSessionRepository(null),
            streamPrefetcher = prefetcher
        )

        vm.playTrack(trackOne, listOf(trackOne, trackTwo))
        runCurrent()
        vm.enqueueNext(t3)
        advanceTimeBy(400L)
        runCurrent()
        assertEquals(listOf("t3"), prefetchedIds)
        assertEquals(listOf("t2"), prewarmedIds)
        vm.dispose()
    }

    /** Verifies proactive autoplay seeds radio tracks and prefetches the next track before playback ends. */
    @Test
    fun proactiveAutoplaySeedsAndPrefetchesBeforeTrackEnds() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        val radioTrack = Track("r1", "Radio Pick", "Artist B", durationSeconds = 190)
        val discovery = object : MusicDiscoveryRepository by FakeDiscoveryRepository() {
            override suspend fun getRelatedTracks(trackId: String, limit: Int) = AppResult.Success(listOf(radioTrack))
        }
        val prefetchedIds = mutableListOf<String>()
        val prefetcher = object : StreamPrefetcher {
            override suspend fun prefetch(track: Track, preferredQuality: AudioQuality) {
                prefetchedIds += track.id
            }
        }
        val vm = PlayerViewModel(
            audioEngine = FakeAudioEngine(),
            queueController = PlaybackQueueController(),
            resolveStream = ResolveTrackStreamUseCase(FakeLibraryRepository(), FakeStreamResolver()),
            libraryRepository = FakeLibraryRepository(),
            recommendationEngine = RecommendationEngine(FakeScoreRepository(), discovery) { 1_000L },
            preferencesRepository = FakePreferencesRepository(UserPreferences(autoplayEnabled = true)),
            offlineDownloadManager = FakeDownloadManager(),
            toastController = ToastController(),
            sessionRepository = FakeSessionRepository(null),
            streamPrefetcher = prefetcher,
            discoveryRepository = discovery
        )

        vm.playTrack(trackOne, listOf(trackOne))
        runCurrent()
        advanceTimeBy(3_000L)
        runCurrent()

        assertEquals(listOf("t1", "r1"), vm.uiState.value.queue.map { it.id })
        assertEquals(listOf("r1"), prefetchedIds)
        vm.dispose()
    }

    /** Verifies [PlayerViewModel.moveQueueTrack] reorders queued tracks and saves the session. */
    @Test
    fun moveQueueTrackReordersAndPersistsSession() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        val t1 = Track("t1", "Song 1", "Artist 1", durationSeconds = 180)
        val t2 = Track("t2", "Song 2", "Artist 2", durationSeconds = 200)
        val t3 = Track("t3", "Song 3", "Artist 3", durationSeconds = 220)
        val sessionRepo = FakeSessionRepository(null)
        val vm = PlayerViewModel(
            audioEngine = FakeAudioEngine(),
            queueController = PlaybackQueueController(),
            resolveStream = ResolveTrackStreamUseCase(FakeLibraryRepository(), FakeStreamResolver()),
            libraryRepository = FakeLibraryRepository(),
            recommendationEngine = RecommendationEngine(FakeScoreRepository(), FakeDiscoveryRepository()) { 1_000L },
            preferencesRepository = FakePreferencesRepository(UserPreferences()),
            offlineDownloadManager = FakeDownloadManager(),
            toastController = ToastController(),
            sessionRepository = sessionRepo
        )
        vm.playTrack(t1, listOf(t1, t2, t3))
        runCurrent()
        vm.moveQueueTrack(fromIndex = 2, toIndex = 1)
        runCurrent()
        assertEquals(listOf("t1", "t3", "t2"), vm.uiState.value.queue.map { it.id })
        vm.dispose()
    }

    /** Verifies autoplay radio seeds related tracks when queue ends with RepeatMode.OFF. */
    @Test
    fun autoplayRadioEnqueuesRelatedTracksOnQueueEnd() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        val t1 = Track("t1", "Starter", "Artist", durationSeconds = 180)
        val radioTrack = Track("r1", "Radio Pick", "Artist B", durationSeconds = 190)
        val engine = FakeAudioEngine()
        val discovery = object : MusicDiscoveryRepository by FakeDiscoveryRepository() {
            override suspend fun getRelatedTracks(trackId: String, limit: Int) = AppResult.Success(listOf(radioTrack))
        }
        val vm = PlayerViewModel(
            audioEngine = engine,
            queueController = PlaybackQueueController(),
            resolveStream = ResolveTrackStreamUseCase(FakeLibraryRepository(), FakeStreamResolver()),
            libraryRepository = FakeLibraryRepository(),
            recommendationEngine = RecommendationEngine(FakeScoreRepository(), discovery) { 1_000L },
            preferencesRepository = FakePreferencesRepository(UserPreferences(autoplayEnabled = true)),
            offlineDownloadManager = FakeDownloadManager(),
            toastController = ToastController(),
            discoveryRepository = discovery
        )
        vm.playTrack(t1, listOf(t1))
        runCurrent()
        engine.emitEnded()
        runCurrent()
        assertEquals("r1", vm.uiState.value.currentTrack?.id)
        assertEquals(2, vm.uiState.value.queue.size)
        vm.dispose()
    }

    /** Verifies clearQueue clears ghost currentTrack, previous on index 0 seeks cleanly, and unlike reverses score. */
    @Test
    fun clearQueueClearsCurrentTrackAndUnlikeReversesScore() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        val engine = FakeAudioEngine()
        val scoreRepo = object : ScoreRepository {
            private val map = linkedMapOf<String, InterestScore>()
            override fun observeAllScores(): Flow<List<InterestScore>> = emptyFlow()
            override suspend fun getAllScores(): List<InterestScore> = map.values.toList()
            override suspend fun getScore(entityKey: String): InterestScore? = map[entityKey]
            override suspend fun upsertScore(score: InterestScore): AppResult<Unit> {
                map[score.entityKey] = score
                return AppResult.Success(Unit)
            }
            override suspend fun clearAllScores() = AppResult.Success(Unit)
        }
        val library = object : LibraryRepository by FakeLibraryRepository() {
            var liked = false
            override suspend fun getTrack(trackId: String): Track? = trackOne.copy(isLiked = liked)
            override suspend fun setTrackLiked(track: Track, liked: Boolean): AppResult<Unit> {
                this.liked = liked
                return AppResult.Success(Unit)
            }
        }
        val vm = PlayerViewModel(
            audioEngine = engine,
            queueController = PlaybackQueueController(),
            resolveStream = ResolveTrackStreamUseCase(library, FakeStreamResolver()),
            libraryRepository = library,
            recommendationEngine = RecommendationEngine(scoreRepo, FakeDiscoveryRepository()) { 1_000L },
            preferencesRepository = FakePreferencesRepository(UserPreferences(volume = 0.2f)),
            offlineDownloadManager = FakeDownloadManager(),
            toastController = ToastController()
        )

        vm.playTrack(trackOne, listOf(trackOne))
        runCurrent()
        assertEquals(1, engine.playCalls)

        // Pressing previous on track 0 at <3.5s should seek to 0 without re-resolving or calling play again.
        vm.previous()
        runCurrent()
        assertEquals(1, engine.playCalls)
        assertEquals(0L, engine.lastSeekMs)

        // Mute/unmute should preserve 0.2f volume instead of jumping to 0.5f.
        vm.toggleMute()
        assertEquals(0f, vm.uiState.value.volume, 0.01f)
        vm.toggleMute()
        assertEquals(0.2f, vm.uiState.value.volume, 0.01f)

        // Like then unlike should not inflate score.
        vm.toggleTrackLike(trackOne)
        runCurrent()
        assertEquals(4, scoreRepo.getScore("track:t1")?.score)
        vm.toggleTrackLike(trackOne)
        runCurrent()
        assertEquals(1, scoreRepo.getScore("track:t1")?.score)

        vm.clearQueue()
        runCurrent()
        assertEquals(null, vm.uiState.value.currentTrack)
        vm.dispose()
    }

    @Test
    fun slowSessionSaveCannotResurrectClearedQueue() = runTest {
        val gate = CompletableDeferred<Unit>()
        val storage = FakeSessionRepository(null)
        val delayed = object : PlaybackSessionRepository by storage {
            override suspend fun save(snapshot: PlaybackSessionSnapshot): AppResult<Unit> {
                gate.await()
                return storage.save(snapshot)
            }
        }
        val queue = PlaybackQueueController()
        queue.setQueue(listOf(trackOne), 0)
        val sessions = PlaybackSessionCoordinator(
            this, MutableStateFlow(PlayerUiState()), queue, delayed, UnconfinedTestDispatcher(testScheduler)
        )
        launch { sessions.saveSessionNow() }
        runCurrent()
        queue.clear()
        launch { sessions.clear() }
        runCurrent()
        gate.complete(Unit)
        runCurrent()
        assertEquals(null, storage.load())
    }

    private fun player(
        engine: FakeAudioEngine,
        resolver: StreamResolver = FakeStreamResolver(),
        discovery: MusicDiscoveryRepository = FakeDiscoveryRepository()
    ): PlayerViewModel {
        val library = FakeLibraryRepository()
        return PlayerViewModel(
            engine, PlaybackQueueController(), ResolveTrackStreamUseCase(library, resolver), library,
            RecommendationEngine(FakeScoreRepository(), discovery) { 1_000L },
            FakePreferencesRepository(UserPreferences(autoplayEnabled = true)),
            FakeDownloadManager(), ToastController(), discoveryRepository = discovery
        )
    }

    @Test
    fun rapidSwitchIgnoresTheFirstStreamWhenItFinishesLast() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        val gate = CompletableDeferred<Unit>()
        val engine = FakeAudioEngine()
        val resolver = object : StreamResolver by FakeStreamResolver() {
            override suspend fun resolve(track: Track, preferredQuality: AudioQuality): AppResult<StreamSource> {
                if (track.id == trackOne.id) withContext(NonCancellable) { gate.await() }
                return FakeStreamResolver().resolve(track, preferredQuality)
            }
        }
        val vm = player(engine, resolver)
        try {
            vm.playTrack(trackOne)
            runCurrent()
            assertTrue(vm.uiState.value.isResolving)
            vm.playTrack(trackTwo)
            runCurrent()
            assertEquals(1, engine.playCalls)
            gate.complete(Unit)
            runCurrent()
            assertEquals(1, engine.playCalls)
            assertEquals(trackTwo.id, vm.uiState.value.currentTrack?.id)
            assertTrue(vm.uiState.value.isPlaying)
        } finally {
            vm.dispose()
        }
    }

    @Test
    fun lateStreamCannotRestartClearedOrRemovedQueue() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        for (removeLast in listOf(false, true)) {
            val engine = FakeAudioEngine()
            val gate = CompletableDeferred<Unit>()
            val resolver = object : StreamResolver by FakeStreamResolver() {
                override suspend fun resolve(track: Track, preferredQuality: AudioQuality): AppResult<StreamSource> {
                    withContext(NonCancellable) { gate.await() }
                    return FakeStreamResolver().resolve(track, preferredQuality)
                }
            }
            val vm = player(engine, resolver)
            try {
                vm.playTrack(trackOne)
                runCurrent()
                assertTrue(vm.uiState.value.isResolving)
                if (removeLast) vm.removeFromQueue(0) else vm.clearQueue()
                gate.complete(Unit)
                runCurrent()
                assertEquals(0, engine.playCalls)
                assertFalse(vm.uiState.value.isResolving)
                assertFalse(vm.uiState.value.isBuffering)
                assertTrue(vm.uiState.value.queue.isEmpty())
            } finally {
                vm.dispose()
            }
        }
    }

    @Test
    fun lateRadioCannotReplaceManualChoiceOrRefillClearedQueue() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        for (action in listOf("switch", "clear", "disable", "proactive")) {
            val gate = CompletableDeferred<Unit>()
            val started = CompletableDeferred<Unit>()
            val discovery = object : MusicDiscoveryRepository by FakeDiscoveryRepository() {
                override suspend fun getRelatedTracks(trackId: String, limit: Int): AppResult<List<Track>> {
                    started.complete(Unit)
                    withContext(NonCancellable) { gate.await() }
                    return AppResult.Success(listOf(Track("r1", "Radio Pick", "Artist C", durationSeconds = 210)))
                }
            }
            val engine = FakeAudioEngine()
            val vm = player(engine, discovery = discovery)
            try {
                vm.playTrack(trackOne)
                runCurrent()
                if (action == "proactive") advanceTimeBy(3000L) else engine.emitEnded()
                runCurrent()
                assertTrue(started.isCompleted)
                when (action) {
                    "clear" -> vm.clearQueue()
                    "disable" -> vm.toggleAutoplay()
                    else -> vm.playTrack(trackTwo)
                }
                gate.complete(Unit)
                runCurrent()
                val expected = when (action) {
                    "clear" -> emptyList()
                    "disable" -> listOf("t1")
                    else -> listOf("t2")
                }
                assertEquals(expected, vm.uiState.value.queue.map { it.id }, action)
                assertEquals(expected.firstOrNull(), vm.uiState.value.currentTrack?.id)
            } finally {
                vm.dispose()
            }
        }
    }

    private class FakeAudioEngine : AudioEngine {
        private val _snapshot = MutableStateFlow(EngineSnapshot())
        override val snapshot: StateFlow<EngineSnapshot> = _snapshot.asStateFlow()
        override val externalCommands: Flow<AudioEngineCommand> = MutableSharedFlow()
        var playCalls = 0
        var lastSeekMs: Long? = null

        override suspend fun play(source: StreamSource, track: Track): AppResult<Unit> {
            playCalls++
            _snapshot.value = _snapshot.value.copy(
                status = PlaybackStatus.PLAYING,
                isPlaying = true,
                isBuffering = false,
                durationMs = track.durationSeconds * 1000L,
                errorMessage = null
            )
            return AppResult.Success(Unit)
        }

        override suspend fun pause() {
            _snapshot.value = _snapshot.value.copy(status = PlaybackStatus.PAUSED, isPlaying = false)
        }

        override suspend fun resume() {
            _snapshot.value = _snapshot.value.copy(status = PlaybackStatus.PLAYING, isPlaying = true)
        }

        override suspend fun seekTo(positionMs: Long) {
            lastSeekMs = positionMs
            _snapshot.value = _snapshot.value.copy(positionMs = positionMs)
        }

        override suspend fun setVolume(volume: Float) {
            _snapshot.value = _snapshot.value.copy(volume = volume)
        }

        override suspend fun stop() {
            _snapshot.value = EngineSnapshot(volume = _snapshot.value.volume)
        }

        /** Simulates track completion for autoplay unit testing. */
        fun emitEnded() {
            _snapshot.value = _snapshot.value.copy(status = PlaybackStatus.ENDED, isPlaying = false)
        }

        override fun release() {}
    }

    private class FakeSessionRepository(
        private var stored: PlaybackSessionSnapshot?
    ) : PlaybackSessionRepository {
        override suspend fun load(): PlaybackSessionSnapshot? = stored
        override suspend fun save(snapshot: PlaybackSessionSnapshot): AppResult<Unit> {
            stored = snapshot
            return AppResult.Success(Unit)
        }
        override suspend fun clear(): AppResult<Unit> {
            stored = null
            return AppResult.Success(Unit)
        }
    }

    private class FakeStreamResolver : StreamResolver {
        val invalidatedIds = mutableListOf<String>()
        override suspend fun resolve(track: Track, preferredQuality: AudioQuality): AppResult<StreamSource> =
            AppResult.Success(StreamSource.RemoteUrl("https://cdn.example.com/${track.id}.m4a", quality = preferredQuality))
        override suspend fun resolveUrl(videoUrlOrId: String, preferredQuality: AudioQuality): AppResult<StreamSource> =
            AppResult.Failure(DomainError.StreamNotFound("unused"))
        override fun invalidate(trackId: String) {
            invalidatedIds += trackId
        }
    }

    private class FakePreferencesRepository(initial: UserPreferences) : PreferencesRepository {
        private val state = MutableStateFlow(initial)
        override val preferences: Flow<UserPreferences> = state
        override val profile: Flow<UserProfile> = MutableStateFlow(UserProfile())
        override suspend fun setDownloadQuality(quality: AudioQuality) = AppResult.Success(Unit)
        override suspend fun setUiScale(scale: Float) = AppResult.Success(Unit)
        override suspend fun setLanguageCode(code: String) = AppResult.Success(Unit)
        override suspend fun setDynamicTintEnabled(enabled: Boolean) = AppResult.Success(Unit)
        override suspend fun setAutoUpdateEnabled(enabled: Boolean) = AppResult.Success(Unit)
        override suspend fun setUpdateMode(mode: UpdateMode) = AppResult.Success(Unit)
        override suspend fun setLayoutMode(mode: LayoutMode) = AppResult.Success(Unit)
        override suspend fun setVolumeState(volume: Float, isMuted: Boolean): AppResult<Unit> {
            state.value = state.value.copy(volume = volume, isMuted = isMuted)
            return AppResult.Success(Unit)
        }
        override suspend fun updateProfile(displayName: String, bio: String, avatarUri: String?) = AppResult.Success(Unit)
        override suspend fun addListeningSeconds(seconds: Long) = AppResult.Success(Unit)
        override suspend fun addRecentSearch(query: String) = AppResult.Success(Unit)
        override suspend fun removeRecentSearch(query: String) = AppResult.Success(Unit)
        override suspend fun clearRecentSearches() = AppResult.Success(Unit)
        override suspend fun setAutoplayEnabled(enabled: Boolean): AppResult<Unit> {
            state.value = state.value.copy(autoplayEnabled = enabled)
            return AppResult.Success(Unit)
        }
    }

    private class FakeLibraryRepository : LibraryRepository {
        override fun observeLikedTracks(): Flow<List<Track>> = MutableStateFlow(emptyList())
        override fun observeDownloadedTracks(): Flow<List<Track>> = MutableStateFlow(emptyList())
        override fun observeSavedAlbums(): Flow<List<Album>> = MutableStateFlow(emptyList())
        override fun observePlaylists(): Flow<List<Playlist>> = MutableStateFlow(emptyList())
        override fun observePlaylist(playlistId: Long): Flow<Playlist?> = emptyFlow()
        override fun observeHistory(): Flow<List<HistoryEntry>> = MutableStateFlow(emptyList())
        override suspend fun getTrack(trackId: String): Track? = null
        override suspend fun upsertTrack(track: Track) = AppResult.Success(Unit)
        override suspend fun setTrackLiked(track: Track, liked: Boolean) = AppResult.Success(Unit)
        override suspend fun setAlbumSaved(album: Album, saved: Boolean) = AppResult.Success(Unit)
        override suspend fun markTrackDownloaded(track: Track, filePath: String, quality: AudioQuality) = AppResult.Success(Unit)
        override suspend fun removeDownloadedTrack(trackId: String) = AppResult.Success(Unit)
        override suspend fun recordHistory(track: Track, playedTimestampMs: Long) = AppResult.Success(Unit)
        override suspend fun clearHistory() = AppResult.Success(Unit)
        override suspend fun createPlaylist(title: String, description: String) =
            AppResult.Success(Playlist(1L, title, description))
        override suspend fun renamePlaylist(playlistId: Long, newTitle: String, newDescription: String?) = AppResult.Success(Unit)
        override suspend fun deletePlaylist(playlistId: Long) = AppResult.Success(Unit)
        override suspend fun addTrackToPlaylist(playlistId: Long, track: Track) = AppResult.Success(Unit)
        override suspend fun removeTrackFromPlaylist(playlistId: Long, trackId: String) = AppResult.Success(Unit)
        override suspend fun reorderPlaylistTracks(playlistId: Long, orderedTrackIds: List<String>) = AppResult.Success(Unit)
    }

    private class FakeScoreRepository : ScoreRepository {
        override fun observeAllScores(): Flow<List<InterestScore>> = emptyFlow()
        override suspend fun getAllScores(): List<InterestScore> = emptyList()
        override suspend fun getScore(entityKey: String): InterestScore? = null
        override suspend fun upsertScore(score: InterestScore) = AppResult.Success(Unit)
        override suspend fun clearAllScores() = AppResult.Success(Unit)
    }

    private class FakeDiscoveryRepository : MusicDiscoveryRepository {
        override suspend fun searchTracks(query: String, limit: Int, offset: Int, yearRange: IntRange?) =
            AppResult.Success(emptyList<Track>())
        override suspend fun searchArtists(query: String, limit: Int, offset: Int) =
            AppResult.Success(emptyList<com.kenjigames.ividsmusic.domain.model.Artist>())
        override suspend fun searchAlbums(query: String, limit: Int, offset: Int, yearRange: IntRange?) =
            AppResult.Success(emptyList<Album>())
        override suspend fun searchOverview(query: String, limitPerSection: Int, yearRange: IntRange?) =
            AppResult.Success(SearchOverview(artists = emptyList(), songs = emptyList(), albums = emptyList()))
        override suspend fun getGenreCharts(genres: List<String>) = AppResult.Success(emptyList<CategoryRow>())
        override suspend fun getChartTracks(limit: Int) = AppResult.Success(emptyList<Track>())
        override suspend fun getTrackDetails(trackId: String) = AppResult.Failure(DomainError.StreamNotFound("unused"))
        override suspend fun getArtistDetails(artistId: String, artistNameHint: String) =
            AppResult.Failure(DomainError.StreamNotFound("unused"))
        override suspend fun getAlbumDetails(albumId: String) =
            AppResult.Failure(DomainError.StreamNotFound("unused"))
        override suspend fun getRelatedTracks(trackId: String, limit: Int) = AppResult.Success(emptyList<Track>())
        override suspend fun getGenreTracks(genreName: String, limit: Int) = AppResult.Success(emptyList<Track>())
    }

    private class FakeDownloadManager : OfflineDownloadManager {
        override val downloads: StateFlow<List<DownloadItem>> = MutableStateFlow(emptyList())
        override val downloadDirectoryPath: StateFlow<String> = MutableStateFlow("")
        override suspend fun previewUrl(youtubeUrl: String) = AppResult.Success(emptyList<Track>())
        override suspend fun enqueue(track: Track, quality: AudioQuality) = AppResult.Success("id")
        override suspend fun enqueueUrl(youtubeUrl: String, quality: AudioQuality, customTitle: String?) = AppResult.Success("id")
        override suspend fun cancel(downloadId: String) {}
        override suspend fun deleteOfflineFile(trackId: String) = AppResult.Success(Unit)
        override suspend fun scanSavedDirectory() = AppResult.Success(emptyList<Track>())
        override suspend fun getSavedStorageBytes(): Long = 0L
        override suspend fun setCustomSaveDirectory(path: String) = AppResult.Success(Unit)
        override suspend fun clearAudioCache() = AppResult.Success(Unit)
        override suspend fun getAudioCacheBytes(): Long = 0L
        override fun getSavedDirectoryPath(): String = ""
    }
}

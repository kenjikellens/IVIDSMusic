package com.kenjigames.ividsmusic.ui.player

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.ui.graphics.Color
import com.kenjigames.ividsmusic.domain.model.AppResult
import com.kenjigames.ividsmusic.domain.model.AudioEngineCommand
import com.kenjigames.ividsmusic.domain.model.AudioQuality
import com.kenjigames.ividsmusic.domain.model.PlaybackStatus
import com.kenjigames.ividsmusic.domain.model.PlaybackSessionSnapshot
import com.kenjigames.ividsmusic.domain.model.RepeatMode
import com.kenjigames.ividsmusic.domain.model.Track
import com.kenjigames.ividsmusic.domain.port.AudioEngine
import com.kenjigames.ividsmusic.domain.port.LibraryRepository
import com.kenjigames.ividsmusic.domain.port.MusicDiscoveryRepository
import com.kenjigames.ividsmusic.domain.port.OfflineDownloadManager
import com.kenjigames.ividsmusic.domain.port.PlaybackSessionRepository
import com.kenjigames.ividsmusic.domain.port.PreferencesRepository
import com.kenjigames.ividsmusic.domain.port.StreamPrefetcher
import com.kenjigames.ividsmusic.domain.usecase.PlaybackQueueController
import com.kenjigames.ividsmusic.domain.usecase.RecommendationEngine
import com.kenjigames.ividsmusic.domain.usecase.ResolveTrackStreamUseCase
import com.kenjigames.ividsmusic.domain.usecase.SleepTimerController
import com.kenjigames.ividsmusic.domain.usecase.SleepTimerOption
import com.kenjigames.ividsmusic.domain.usecase.SleepTimerState
import com.kenjigames.ividsmusic.ui.components.AppErrorLog
import com.kenjigames.ividsmusic.ui.components.ToastController
import com.kenjigames.ividsmusic.ui.theme.ColorExtractor
import com.kenjigames.ividsmusic.ui.theme.IvidsColorTokens
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Immutable presentation projection combining active queue metadata, AudioEngine telemetry,
 * liked/offline flags, and the album-derived dynamic accent color.
 */
@Immutable
data class PlayerUiState(
    val currentTrack: Track? = null,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val isResolving: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val volume: Float = 1.0f,
    val isMuted: Boolean = false,
    val isShuffleEnabled: Boolean = false,
    val repeatMode: RepeatMode = RepeatMode.OFF,
    val queue: List<Track> = emptyList(),
    val currentIndex: Int = -1,
    val isCurrentLiked: Boolean = false,
    val isCurrentDownloaded: Boolean = false,
    val autoplayEnabled: Boolean = true,
    val activeQuality: AudioQuality = AudioQuality.Q196,
    val sleepTimerState: SleepTimerState = SleepTimerState(),
    val dynamicAccent: Color = IvidsColorTokens.ChalkInk,
    val errorMessage: String? = null
) {
    /** Returns true when swiping/pressing previous can jump back or restart the active track. */
    val canSkipPrevious: Boolean
        get() = currentTrack != null && (currentIndex > 0 || repeatMode == RepeatMode.ALL || positionMs > 3_000L)

    /** Returns true when skipping forward to a queued track is currently available. */
    val canSkipNext: Boolean
        get() = queue.isNotEmpty() && (currentIndex < queue.lastIndex || repeatMode == RepeatMode.ALL || isShuffleEnabled)
}

/**
 * Application-wide playback coordinator connecting Compose UI controls to [AudioEngine],
 * [PlaybackQueueController], [ResolveTrackStreamUseCase], [RecommendationEngine], and [ColorExtractor].
 */
@Stable
class PlayerViewModel(
    private val audioEngine: AudioEngine,
    private val queueController: PlaybackQueueController,
    private val resolveStream: ResolveTrackStreamUseCase,
    private val libraryRepository: LibraryRepository,
    private val recommendationEngine: RecommendationEngine,
    private val preferencesRepository: PreferencesRepository,
    private val offlineDownloadManager: OfflineDownloadManager,
    private val toastController: ToastController,
    private val sessionRepository: PlaybackSessionRepository? = null,
    private val streamPrefetcher: StreamPrefetcher? = null,
    private val discoveryRepository: MusicDiscoveryRepository? = null
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val _uiState = MutableStateFlow(PlayerUiState())
    private val _playbackStartedEvents = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    /** Reactive playback UI state consumed by MiniPlayerBar, DesktopPlayerDeck, and NowPlayingSheet. */
    val uiState: StateFlow<PlayerUiState> = _uiState.asStateFlow()

    /** One-shot events emitted when user-initiated playback starts, used by TV shell to open Now Playing Stage. */
    val playbackStartedEvents: SharedFlow<Unit> = _playbackStartedEvents.asSharedFlow()

    private var activePlaybackJob: Job? = null
    private var completionJob: Job? = null
    private var accentJob: Job? = null
    private var autoplaySeedJob: Job? = null
    private var volumePersistJob: Job? = null
    private var playbackSessionSeq: Long = 0L
    private var handledEndedSessionSeq: Long = -1L
    private var completionRecordedSessionSeq: Long = -1L
    private var wasPlayingActiveSession: Boolean = false
    private var preMuteVolume: Float = 1.0f
    private var initialVolumeRestored: Boolean = false
    private var pendingRestorePositionMs: Long = 0L
    private var pendingSeekOnReadyMs: Long = 0L
    private var lastPrefetchedForTrackId: String? = null
    private var lastAutoplaySeededTrackId: String? = null
    private var lastSessionSaveMs: Long = 0L
    private var lastEngineError: String? = null
    private var lastVolumeAdjustMs: Long = 0L
    private val sleepTimer = SleepTimerController(scope)
    private val prefetchCoordinator = SmartPrefetchCoordinator(streamPrefetcher, scope)

    init {
        observeEngineAndQueue()
        observeExternalCommands()
        observeLibraryAndPreferences()
        observeSleepTimer()
    }

    /**
     * Starts playing [track] within [contextQueue], recording any early skip on the outgoing track
     * and extracting dynamic accent colors from the new track's cover artwork.
     */
    fun playTrack(track: Track, contextQueue: List<Track> = listOf(track)) {
        val safeQueue = if (contextQueue.isEmpty()) listOf(track) else contextQueue
        val startIndex = safeQueue.indexOfFirst { it.id == track.id }.let { if (it >= 0) it else 0 }
        recordOutgoingEarlySkip()
        val chosen = queueController.setQueue(safeQueue, startIndex) ?: track
        launchTrackPlayback(chosen)
    }

    /**
     * Replaces the active queue with [tracks] starting at [startIndex], optionally enabling shuffle.
     */
    fun playQueue(tracks: List<Track>, startIndex: Int = 0, shuffled: Boolean = false) {
        if (tracks.isEmpty()) return
        recordOutgoingEarlySkip()
        val queueState = queueController.state.value
        if (shuffled != queueState.isShuffleEnabled) {
            queueController.toggleShuffle()
        }
        val chosen = queueController.setQueue(tracks, startIndex) ?: return
        launchTrackPlayback(chosen)
    }

    /**
     * Inserts [track] immediately after the currently playing item, or begins playback if idle.
     */
    fun enqueueNext(track: Track) {
        val wasEmpty = queueController.state.value.currentTrack == null
        queueController.playNext(track)
        if (wasEmpty) {
            launchTrackPlayback(track)
        } else {
            refreshPrefetchWindow(immediate = true)
            toastController.show("Playing next: ${track.title}")
        }
    }

    /**
     * Appends [track] to the tail of the active queue, or starts playback if the queue is empty.
     */
    fun enqueueLast(track: Track) {
        val wasEmpty = queueController.state.value.currentTrack == null
        queueController.addToQueue(track)
        if (wasEmpty) {
            launchTrackPlayback(track)
        } else {
            refreshPrefetchWindow(immediate = true)
            toastController.show("Added to queue: ${track.title}")
        }
    }

    /**
     * Toggles between playing and paused states, or starts/resumes the restored track if idle or ended.
     */
    fun togglePlayPause() {
        val state = _uiState.value
        val track = state.currentTrack ?: return
        scope.launch {
            val status = audioEngine.snapshot.value.status
            when {
                state.isPlaying -> {
                    audioEngine.pause()
                    saveSessionNow()
                }
                status == PlaybackStatus.ENDED || status == PlaybackStatus.IDLE || status == PlaybackStatus.ERROR -> {
                    val seekTarget = if (status == PlaybackStatus.IDLE) pendingRestorePositionMs else 0L
                    pendingRestorePositionMs = 0L
                    launchTrackPlayback(track, initialPositionMs = seekTarget)
                }
                else -> audioEngine.resume()
            }
        }
    }

    /**
     * Clears stream cache for the active track and retries playback from the last visible position.
     */
    fun retryCurrent() {
        val track = _uiState.value.currentTrack ?: return
        val resumePos = _uiState.value.positionMs.coerceAtLeast(pendingRestorePositionMs)
        pendingRestorePositionMs = 0L
        resolveStream.invalidate(track.id)
        launchTrackPlayback(track, initialPositionMs = resumePos)
    }

    /**
     * Skips to the next track in [PlaybackQueueController], recording early skip penalties when `< 20s`.
     */
    fun next() {
        recordOutgoingEarlySkip()
        val nextTrack = queueController.next(respectRepeatOne = false)
        if (nextTrack != null) {
            launchTrackPlayback(nextTrack, userInitiated = false)
        } else {
            scope.launch { audioEngine.stop() }
        }
    }

    /**
     * Rewinds to the start of the active track if past 3.5 seconds or at index `0` with repeat off;
     * otherwise moves to the previous queued item after recording any early-skip signal.
     */
    fun previous() {
        if (_uiState.value.positionMs > 3_500L || !queueController.canMoveToPreviousTrack()) {
            seekTo(0L)
            return
        }
        recordOutgoingEarlySkip()
        val prevTrack = queueController.previous() ?: return
        launchTrackPlayback(prevTrack, userInitiated = false)
    }

    /**
     * Seeks playback to [positionMs] inside [AudioEngine] safely clamped within track duration.
     */
    fun seekTo(positionMs: Long) {
        scope.launch {
            audioEngine.seekTo(positionMs.coerceAtLeast(0L))
        }
    }

    /**
     * Shifts current playback position by [deltaMs] milliseconds for keyboard shortcut seeking.
     */
    fun seekRelative(deltaMs: Long) {
        val state = _uiState.value
        val maxDur = state.durationMs.takeIf { it > 0L } ?: Long.MAX_VALUE
        val target = (state.positionMs + deltaMs).coerceIn(0L, maxDur)
        seekTo(target)
    }

    /**
     * Updates normalized audio output volume (`0.0f..1.0f`), clears mute when positive, and debounces DataStore persistence.
     */
    fun setVolume(volume: Float) {
        val clamped = volume.coerceIn(0f, 1f)
        if (clamped > 0f) preMuteVolume = clamped
        val muted = clamped <= 0.001f
        lastVolumeAdjustMs = System.currentTimeMillis()
        _uiState.update { it.copy(volume = clamped, isMuted = muted) }
        scope.launch {
            audioEngine.setVolume(clamped)
        }
        persistVolumeDebounced(volume = if (muted) preMuteVolume else clamped, isMuted = muted)
    }

    /**
     * Mutes or restores audio output volume cleanly while preserving pre-mute gain across launches.
     */
    fun toggleMute() {
        val currentlyMuted = _uiState.value.isMuted || _uiState.value.volume <= 0.001f
        if (currentlyMuted) {
            val restored = preMuteVolume.takeIf { it > 0.001f } ?: 0.5f
            _uiState.update { it.copy(volume = restored, isMuted = false) }
            scope.launch { audioEngine.setVolume(restored) }
            persistVolumeDebounced(volume = restored, isMuted = false)
        } else {
            preMuteVolume = _uiState.value.volume.takeIf { it > 0.001f } ?: preMuteVolume
            _uiState.update { it.copy(volume = 0f, isMuted = true) }
            scope.launch { audioEngine.setVolume(0f) }
            persistVolumeDebounced(volume = preMuteVolume, isMuted = true)
        }
    }

    /**
     * Toggles queue shuffle while keeping the currently playing track pinned at the head.
     */
    fun toggleShuffle() {
        queueController.toggleShuffle()
        refreshPrefetchWindow(immediate = true)
        scope.launch { saveSessionNow() }
    }

    /**
     * Cycles repeat progression through `OFF -> ALL -> ONE -> OFF`.
     */
    fun cycleRepeatMode() {
        queueController.cycleRepeatMode()
        refreshPrefetchWindow(immediate = true)
        scope.launch { saveSessionNow() }
    }

    /**
     * Jumps directly to queue entry [index] and begins playback.
     */
    fun jumpToQueueIndex(index: Int) {
        recordOutgoingEarlySkip()
        val target = queueController.jumpTo(index) ?: return
        launchTrackPlayback(target)
    }

    /**
     * Moves a queued track from [fromIndex] to [toIndex] and persists the updated session order.
     */
    fun moveQueueTrack(fromIndex: Int, toIndex: Int) {
        queueController.moveTrack(fromIndex, toIndex)
        refreshPrefetchWindow(immediate = true)
        scope.launch { saveSessionNow() }
    }

    /**
     * Toggles infinite recommendation radio autoplay when the active queue reaches its end.
     */
    fun toggleAutoplay() {
        val nextEnabled = !_uiState.value.autoplayEnabled
        _uiState.update { it.copy(autoplayEnabled = nextEnabled) }
        if (!nextEnabled) {
            autoplaySeedJob?.cancel()
        } else {
            _uiState.value.currentTrack?.let { maybeSeedAutoplayProactively(it) }
        }
        scope.launch {
            preferencesRepository.setAutoplayEnabled(nextEnabled)
        }
    }

    /**
     * Removes queue item at [index]; stops playback if the queue becomes empty.
     */
    fun removeFromQueue(index: Int) {
        val wasCurrent = index == queueController.state.value.currentIndex
        queueController.removeAt(index)
        val nextCurrent = queueController.state.value.currentTrack
        if (nextCurrent == null) {
            scope.launch {
                audioEngine.stop()
                sessionRepository?.clear()
            }
        } else if (wasCurrent) {
            launchTrackPlayback(nextCurrent, userInitiated = false)
        } else {
            refreshPrefetchWindow(immediate = true)
            scope.launch { saveSessionNow() }
        }
    }

    /**
     * Clears the playback queue, removes persisted session state, and stops active audio playback cleanly.
     */
    fun clearQueue() {
        queueController.clear()
        prefetchCoordinator.cancelAll()
        autoplaySeedJob?.cancel()
        lastPrefetchedForTrackId = null
        lastAutoplaySeededTrackId = null
        scope.launch {
            audioEngine.stop()
            sessionRepository?.clear()
        }
    }

    /**
     * Toggles the like state of the active track in [LibraryRepository] and [RecommendationEngine].
     */
    fun toggleLikeCurrent() {
        val track = _uiState.value.currentTrack ?: return
        toggleTrackLike(track)
    }

    /**
     * Toggles the persisted like flag for any [track] and records affinity inside [RecommendationEngine].
     */
    fun toggleTrackLike(track: Track) {
        scope.launch {
            val persisted = libraryRepository.getTrack(track.id)
            val currentlyLiked = persisted?.isLiked ?: track.isLiked
            val newLiked = !currentlyLiked
            libraryRepository.setTrackLiked(track, newLiked)
            if (newLiked) {
                recommendationEngine.recordLikeTrack(track)
            } else {
                recommendationEngine.recordUnlikeTrack(track)
            }
        }
    }

    /**
     * Records a dislike penalty for the active track via [RecommendationEngine] and skips forward.
     */
    fun dislikeCurrent() {
        val track = _uiState.value.currentTrack ?: return
        scope.launch {
            libraryRepository.setTrackLiked(track, false)
            recommendationEngine.recordDislikeTrack(track)
            toastController.show("Reduced recommendations like ${track.title}")
        }
        next()
    }

    /**
     * Arms or cancels the playback sleep timer via [SleepTimerController].
     */
    fun setSleepTimer(option: SleepTimerOption) {
        sleepTimer.start(option) {
            scope.launch {
                audioEngine.pause()
                toastController.show("Sleep timer paused playback")
            }
        }
    }

    /**
     * Persists a permanent Not Interested dismissal for [track] via [RecommendationEngine].
     */
    fun markNotInterested(track: Track) {
        scope.launch {
            libraryRepository.setTrackLiked(track, false)
            recommendationEngine.recordNotInterested(track)
            toastController.show("Hidden ${track.title}")
        }
    }

    /**
     * Enqueues the active track for offline download using [qualityOverride] or saved default quality.
     */
    fun downloadCurrent(qualityOverride: AudioQuality? = null) {
        val track = _uiState.value.currentTrack ?: return
        downloadTrack(track, qualityOverride)
    }

    /**
     * Enqueues any [track] for offline download using [qualityOverride] or persisted preferred bitrate.
     */
    fun downloadTrack(track: Track, qualityOverride: AudioQuality? = null) {
        val quality = qualityOverride ?: _uiState.value.activeQuality
        scope.launch {
            when (val res = offlineDownloadManager.enqueue(track, quality)) {
                is AppResult.Success -> toastController.show("Downloading (${quality.label}): ${track.title}")
                is AppResult.Failure -> toastController.show(res.error.message, isError = true)
            }
        }
    }

    /**
     * Adds the active track into custom playlist [playlistId] via [LibraryRepository].
     */
    fun addCurrentToPlaylist(playlistId: Long) {
        val track = _uiState.value.currentTrack ?: return
        scope.launch {
            when (val res = libraryRepository.addTrackToPlaylist(playlistId, track)) {
                is AppResult.Success -> toastController.show("Added to playlist")
                is AppResult.Failure -> toastController.show(res.error.message, isError = true)
            }
        }
    }

    /**
     * Clears any transient playback error message displayed in the player bar.
     */
    fun dismissError() {
        _uiState.update { it.copy(errorMessage = null) }
    }

    /**
     * Persists the active queue and playback cursor immediately into [PlaybackSessionRepository].
     * Called on pause, track switches, and window shutdown.
     */
    suspend fun saveSessionNow() {
        val repo = sessionRepository ?: return
        val q = queueController.state.value
        val state = _uiState.value
        if (q.queue.isEmpty()) {
            repo.clear()
            return
        }
        repo.save(
            PlaybackSessionSnapshot(
                queue = q.queue,
                currentIndex = q.currentIndex,
                positionMs = state.positionMs.coerceAtLeast(0L),
                isShuffleEnabled = q.isShuffleEnabled,
                repeatMode = q.repeatMode,
                updatedAtMs = System.currentTimeMillis(),
                originalQueue = queueController.snapshotOriginalQueue()
            )
        )
    }

    /**
     * Pre-warms only the remote stream URL for [track] when opening an album or playlist screen.
     */
    fun prewarmTrack(track: Track) {
        prefetchCoordinator.prewarmEntryTrack(track, _uiState.value.activeQuality)
    }

    /**
     * Cancels active playback, prefetch, and persistence coroutines when the app terminates.
     */
    fun dispose() {
        activePlaybackJob?.cancel()
        accentJob?.cancel()
        autoplaySeedJob?.cancel()
        prefetchCoordinator.cancelAll()
        volumePersistJob?.cancel()
        scope.cancel()
    }

    /**
     * Resolves [track]'s audio stream, invokes [AudioEngine.play] (with one cache-invalidated retry on failure),
     * seeks to [initialPositionMs] once playing, records history, and optionally emits [playbackStartedEvents].
     */
    private fun launchTrackPlayback(
        track: Track,
        initialPositionMs: Long = 0L,
        userInitiated: Boolean = true
    ) {
        if (userInitiated) {
            _playbackStartedEvents.tryEmit(Unit)
        }
        activePlaybackJob?.cancel()
        autoplaySeedJob?.cancel()
        prefetchCoordinator.cancelAll()
        pendingRestorePositionMs = 0L
        pendingSeekOnReadyMs = initialPositionMs.coerceAtLeast(0L)
        lastPrefetchedForTrackId = null
        wasPlayingActiveSession = false
        val sessionId = ++playbackSessionSeq
        _uiState.update {
            it.copy(
                currentTrack = track,
                isPlaying = false,
                isResolving = true,
                isBuffering = true,
                positionMs = initialPositionMs.coerceAtLeast(0L),
                durationMs = track.durationSeconds * 1000L,
                errorMessage = null
            )
        }
        extractAccentForTrack(track)
        scope.launch(Dispatchers.IO) { runCatching { saveSessionNow() } }

        activePlaybackJob = scope.launch {
            try {
                val quality = _uiState.value.activeQuality
                var resolved = resolveStream(track, quality)
                if (sessionId != playbackSessionSeq) return@launch

                if (resolved is AppResult.Success) {
                    var playResult = audioEngine.play(resolved.data, track)
                    if (sessionId != playbackSessionSeq) return@launch
                    if (playResult is AppResult.Failure) {
                        resolveStream.invalidate(track.id)
                        resolved = resolveStream(track, quality)
                        if (sessionId != playbackSessionSeq) return@launch
                        if (resolved is AppResult.Success) {
                            playResult = audioEngine.play(resolved.data, track)
                            if (sessionId != playbackSessionSeq) return@launch
                        }
                    }
                    when (playResult) {
                        is AppResult.Failure -> {
                            _uiState.update {
                                it.copy(
                                    isResolving = false,
                                    isBuffering = false,
                                    errorMessage = playResult.error.message
                                )
                            }
                            toastController.show(playResult.error.message, isError = true)
                        }
                        is AppResult.Success -> {
                            _uiState.update { it.copy(isResolving = false, errorMessage = null) }
                            scope.launch {
                                runCatching { libraryRepository.recordHistory(track, System.currentTimeMillis()) }
                                runCatching { recommendationEngine.recordTrackClick(track) }
                            }
                        }
                    }
                } else if (resolved is AppResult.Failure) {
                    _uiState.update {
                        it.copy(
                            isResolving = false,
                            isBuffering = false,
                            isPlaying = false,
                            errorMessage = resolved.error.message
                        )
                    }
                    toastController.show(resolved.error.message, isError = true)
                }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (error: Exception) {
                if (sessionId == playbackSessionSeq) {
                    val msg = error.message ?: "Playback error"
                    AppErrorLog.record(msg)
                    _uiState.update {
                        it.copy(
                            isResolving = false,
                            isBuffering = false,
                            errorMessage = msg
                        )
                    }
                }
            }
        }
    }

    /**
     * Subscribes to [AudioEngine.snapshot] and [PlaybackQueueController.state] to synchronize UI
     * telemetry and handle track-completion auto-advance once per playback session.
     */
    private fun observeEngineAndQueue() {
        scope.launch {
            combine(audioEngine.snapshot, queueController.state) { snap, queueState ->
                snap to queueState
            }.collectLatest { (snap, queueState) ->
                val currentTrack = queueState.currentTrack
                val restoredPos = pendingRestorePositionMs
                val displayPositionMs = if (snap.status == PlaybackStatus.IDLE && restoredPos > 0L) {
                    restoredPos
                } else {
                    snap.positionMs
                }
                val incomingError = snap.errorMessage
                val hasNewEngineError = incomingError != null && incomingError != lastEngineError
                if (incomingError == null) {
                    lastEngineError = null
                } else if (hasNewEngineError) {
                    lastEngineError = incomingError
                    AppErrorLog.record(incomingError)
                }
                val ignoreStaleVolume = System.currentTimeMillis() - lastVolumeAdjustMs < 400L

                _uiState.update { prev ->
                    val effectiveVolume = if (ignoreStaleVolume) prev.volume else snap.volume
                    prev.copy(
                        currentTrack = currentTrack,
                        queue = queueState.queue,
                        currentIndex = queueState.currentIndex,
                        isShuffleEnabled = queueState.isShuffleEnabled,
                        repeatMode = queueState.repeatMode,
                        isPlaying = snap.isPlaying,
                        isBuffering = snap.isBuffering || prev.isResolving,
                        positionMs = displayPositionMs,
                        durationMs = snap.durationMs.takeIf { it > 0L }
                            ?: ((currentTrack?.durationSeconds ?: 0) * 1000L),
                        volume = effectiveVolume,
                        isMuted = effectiveVolume <= 0.001f,
                        errorMessage = if (hasNewEngineError) incomingError else prev.errorMessage
                    )
                }

                if (snap.isPlaying) {
                    wasPlayingActiveSession = true
                }

                if (snap.isPlaying && pendingSeekOnReadyMs > 1_000L) {
                    val seekTarget = pendingSeekOnReadyMs
                    pendingSeekOnReadyMs = 0L
                    scope.launch { audioEngine.seekTo(seekTarget) }
                }

                val activeDurationMs = snap.durationMs.takeIf { it > 0L }
                    ?: ((currentTrack?.durationSeconds ?: 0) * 1000L)
                if (snap.isPlaying &&
                    currentTrack != null &&
                    playbackSessionSeq > 0L &&
                    completionRecordedSessionSeq != playbackSessionSeq &&
                    activeDurationMs >= 30_000L &&
                    displayPositionMs >= (activeDurationMs * 9L) / 10L
                ) {
                    completionRecordedSessionSeq = playbackSessionSeq
                    scope.launch { recommendationEngine.recordTrackCompletion(currentTrack) }
                }

                if (snap.isPlaying && currentTrack != null && lastPrefetchedForTrackId != currentTrack.id) {
                    lastPrefetchedForTrackId = currentTrack.id
                    refreshPrefetchWindow(immediate = false)
                    maybeSeedAutoplayProactively(currentTrack)
                }

                if (snap.isPlaying && currentTrack != null) {
                    val now = System.currentTimeMillis()
                    if (now - lastSessionSaveMs >= SESSION_AUTOSAVE_INTERVAL_MS) {
                        lastSessionSaveMs = now
                        scope.launch { saveSessionNow() }
                    }
                }

                if (snap.status == PlaybackStatus.ENDED &&
                    currentTrack != null &&
                    !_uiState.value.isResolving &&
                    playbackSessionSeq > 0L &&
                    handledEndedSessionSeq != playbackSessionSeq
                ) {
                    handledEndedSessionSeq = playbackSessionSeq
                    completionJob?.cancel()
                    completionJob = scope.launch { handleTrackCompleted(currentTrack) }
                }
            }
        }
    }

    /**
     * Awards completion score (if not already awarded at 90%), increments listening seconds, advances
     * to the next queued track, or seeds ranked radio tracks when autoplay is enabled and repeat is off.
     */
    private suspend fun handleTrackCompleted(completedTrack: Track) {
        autoplaySeedJob?.cancel()
        if (completionRecordedSessionSeq != playbackSessionSeq) {
            completionRecordedSessionSeq = playbackSessionSeq
            recommendationEngine.recordTrackCompletion(completedTrack)
        }
        if (completedTrack.durationSeconds > 0) {
            preferencesRepository.addListeningSeconds(completedTrack.durationSeconds.toLong())
        }
        if (sleepTimer.onTrackCompleted()) {
            return
        }
        val nextTrack = queueController.next(respectRepeatOne = true)
        if (nextTrack != null) {
            launchTrackPlayback(nextTrack, userInitiated = false)
            return
        }
        if (queueController.state.value.repeatMode == RepeatMode.OFF && _uiState.value.autoplayEnabled) {
            val candidates = seedAutoplayTracks(seedTrack = completedTrack, maxCount = 8)
            if (candidates.isNotEmpty()) {
                candidates.forEach { queueController.addToQueue(it) }
                val radioNext = queueController.next(respectRepeatOne = false)
                if (radioNext != null) {
                    launchTrackPlayback(radioNext, userInitiated = false)
                }
            }
        }
    }

    /**
     * Collects lockscreen/notification media key events emitted by [AudioEngine.externalCommands].
     */
    private fun observeExternalCommands() {
        scope.launch {
            audioEngine.externalCommands.collect { command ->
                when (command) {
                    AudioEngineCommand.NEXT -> next()
                    AudioEngineCommand.PREVIOUS -> previous()
                    AudioEngineCommand.TOGGLE_PLAY_PAUSE -> togglePlayPause()
                    AudioEngineCommand.PAUSE -> audioEngine.pause()
                }
            }
        }
    }

    /**
     * Synchronizes [SleepTimerController.state] into [PlayerUiState.sleepTimerState].
     */
    private fun observeSleepTimer() {
        scope.launch {
            sleepTimer.state.collectLatest { timer ->
                _uiState.update { it.copy(sleepTimerState = timer) }
            }
        }
    }

    /**
     * Keeps liked, downloaded, volume, and preferred quality flags synchronized with active track state.
     */
    private fun observeLibraryAndPreferences() {
        scope.launch {
            combine(
                preferencesRepository.preferences,
                libraryRepository.observeLikedTracks(),
                libraryRepository.observeDownloadedTracks()
            ) { prefs, liked, downloaded ->
                Triple(prefs, liked.mapTo(HashSet(liked.size)) { it.id }, downloaded.mapTo(HashSet(downloaded.size)) { it.id })
            }.collectLatest { (prefs, likedIds, downloadedIds) ->
                if (!initialVolumeRestored) {
                    initialVolumeRestored = true
                    preMuteVolume = prefs.volume.coerceIn(0f, 1f).takeIf { it > 0.001f } ?: 0.5f
                    val targetGain = if (prefs.isMuted) 0f else prefs.volume.coerceIn(0f, 1f)
                    _uiState.update { it.copy(volume = targetGain, isMuted = prefs.isMuted || targetGain <= 0.001f) }
                    audioEngine.setVolume(targetGain)
                }
                audioEngine.applyEqualizerPreset(prefs.equalizerPreset)
                audioEngine.setCrossfadeSeconds(prefs.crossfadeSeconds)
                _uiState.update { state ->
                    val id = state.currentTrack?.id
                    state.copy(
                        activeQuality = prefs.downloadQuality,
                        autoplayEnabled = prefs.autoplayEnabled,
                        isCurrentLiked = id != null && id in likedIds,
                        isCurrentDownloaded = id != null && id in downloadedIds
                    )
                }
            }
        }
    }

    /**
     * Refreshes the sliding-window prefetch (`N+1` audio cache + `N+2` URL prewarm) for the active queue.
     */
    private fun refreshPrefetchWindow(immediate: Boolean = false) {
        val activeTrack = queueController.state.value.currentTrack ?: return
        val upcoming = queueController.peekUpcoming(2)
        val delayMs = if (immediate) QUEUE_MUTATION_PREFETCH_DELAY_MS else PREFETCH_STABILITY_DELAY_MS
        prefetchCoordinator.scheduleWindow(
            activeTrackId = activeTrack.id,
            upcoming = upcoming,
            quality = _uiState.value.activeQuality,
            delayMs = delayMs,
        )
    }

    /**
     * Proactively seeds radio tracks into the queue while playback is running whenever `<= 1` track remains
     * with autoplay enabled and repeat off, then triggers immediate prefetching of the next radio track.
     */
    private fun maybeSeedAutoplayProactively(activeTrack: Track) {
        if (!_uiState.value.autoplayEnabled) return
        if (queueController.state.value.repeatMode != RepeatMode.OFF) return
        if (queueController.remainingCountAfterCurrent() > 1) return
        if (lastAutoplaySeededTrackId == activeTrack.id && autoplaySeedJob?.isActive == true) return

        lastAutoplaySeededTrackId = activeTrack.id
        autoplaySeedJob?.cancel()
        autoplaySeedJob = scope.launch {
            delay(PREFETCH_STABILITY_DELAY_MS)
            if (!_uiState.value.autoplayEnabled) return@launch
            if (queueController.state.value.repeatMode != RepeatMode.OFF) return@launch
            if (queueController.remainingCountAfterCurrent() > 1) return@launch

            val candidates = seedAutoplayTracks(seedTrack = activeTrack, maxCount = 6)
            if (candidates.isNotEmpty()) {
                candidates.forEach { queueController.addToQueue(it) }
                refreshPrefetchWindow(immediate = true)
            }
        }
    }

    /**
     * Collects related tracks and taste-profile fallback candidates, ranking and diversifying them via
     * [RecommendationEngine.rankAutoplayCandidates] while excluding active queue items and disliked tracks.
     */
    private suspend fun seedAutoplayTracks(seedTrack: Track, maxCount: Int): List<Track> {
        val currentQueue = queueController.state.value.queue
        val existingIds = currentQueue.map { it.id }.toSet()
        val existingMatchKeys = currentQueue.map {
            "${it.title.trim().lowercase()}|${it.artist.trim().lowercase()}"
        }.toSet()
        val related = (discoveryRepository?.getRelatedTracks(seedTrack.id, limit = 12) as? AppResult.Success)
            ?.data
            .orEmpty()
        val fallbackMix = if (related.size < maxCount) {
            (recommendationEngine.generateRecommendations(savedTrackIds = existingIds) as? AppResult.Success)
                ?.data
                ?.discoveryMix
                .orEmpty()
        } else {
            emptyList()
        }
        return recommendationEngine.rankAutoplayCandidates(
            seedTrack = seedTrack,
            rawRelated = related + fallbackMix,
            excludedIds = existingIds,
            excludedMatchKeys = existingMatchKeys,
            limit = maxCount
        )
    }

    /**
     * Debounces volume/mute writes to [PreferencesRepository] so slider drags avoid excessive disk I/O.
     */
    private fun persistVolumeDebounced(volume: Float, isMuted: Boolean) {
        volumePersistJob?.cancel()
        volumePersistJob = scope.launch {
            delay(VOLUME_PERSIST_DEBOUNCE_MS)
            preferencesRepository.setVolumeState(volume.coerceIn(0f, 1f), isMuted)
        }
    }

    private companion object {
        const val PREFETCH_STABILITY_DELAY_MS = 2_500L
        const val QUEUE_MUTATION_PREFETCH_DELAY_MS = 300L
        const val VOLUME_PERSIST_DEBOUNCE_MS = 250L
        const val SESSION_AUTOSAVE_INTERVAL_MS = 15_000L
    }

    /**
     * Records an early-skip recommendation penalty when leaving a track that actually began playing within
     * its first 20 seconds, without penalizing tracks that failed stream resolution or playback.
     */
    private fun recordOutgoingEarlySkip() {
        val state = _uiState.value
        val current = state.currentTrack ?: return
        if (state.isResolving || state.errorMessage != null || audioEngine.snapshot.value.status == PlaybackStatus.ERROR) {
            return
        }
        val pos = state.positionMs
        val startedPlaying = wasPlayingActiveSession || pos > 0L
        if (startedPlaying && pos >= 0L) {
            val totalDuration = state.durationMs
            scope.launch {
                recommendationEngine.recordListenMilestone(current, pos, totalDuration)
            }
        }
    }

    /**
     * Launches asynchronous album-art color sampling via [ColorExtractor] for smooth 450ms tinting.
     */
    private fun extractAccentForTrack(track: Track) {
        accentJob?.cancel()
        accentJob = scope.launch {
            val extracted = ColorExtractor.extractDominantColor(
                imageUrl = track.coverUrl,
                fallback = IvidsColorTokens.ChalkInk
            )
            _uiState.update { it.copy(dynamicAccent = extracted) }
        }
    }
}

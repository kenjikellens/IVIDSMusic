package com.kenjigames.ividsmusic.ui.player

import androidx.compose.runtime.Stable
import com.kenjigames.ividsmusic.domain.model.AppResult
import com.kenjigames.ividsmusic.domain.model.AudioEngineCommand
import com.kenjigames.ividsmusic.domain.model.AudioQuality
import com.kenjigames.ividsmusic.domain.model.PlaybackStatus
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
import com.kenjigames.ividsmusic.ui.BaseViewModel
import com.kenjigames.ividsmusic.ui.components.ToastController
import com.kenjigames.ividsmusic.ui.theme.ColorExtractor
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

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
    recommendationEngine: RecommendationEngine,
    preferencesRepository: PreferencesRepository,
    private val offlineDownloadManager: OfflineDownloadManager,
    private val toastController: ToastController,
    sessionRepository: PlaybackSessionRepository? = null,
    streamPrefetcher: StreamPrefetcher? = null,
    discoveryRepository: MusicDiscoveryRepository? = null
) : BaseViewModel<PlayerUiState>(PlayerUiState()) {
    private val playerState = PlayerStateEditor(uiState, ::updateState)
    private val sleepTimer = SleepTimerController(scope)
    private val notify: (PlayerNotice) -> Unit = toastController::showNotice
    private val volumeControl = VolumeControlCoordinator(scope, playerState, audioEngine, preferencesRepository)
    private val feedback = PlaybackFeedbackCoordinator(
        scope, uiState, audioEngine, libraryRepository, recommendationEngine, notify, ::next
    )
    private val pipeline = PlaybackPipeline(
        scope, playerState, audioEngine, queueController, resolveStream, libraryRepository,
        recommendationEngine, preferencesRepository, toastController, sessionRepository,
        streamPrefetcher, discoveryRepository, sleepTimer, feedback, volumeControl
    )
    /** Screens that only need transport flags need not recompose on every position tick. */
    internal val transportState = uiState.map {
        PlayerUiState(
            currentTrack = it.currentTrack, isPlaying = it.isPlaying,
            isBuffering = it.isBuffering, isResolving = it.isResolving
        )
    }.distinctUntilChanged()

    val playbackStartedEvents = pipeline.playbackStartedEvents

    init {
        pipeline.start()
        observeExternalCommands()
        observeSleepTimer()
    }

    /**
     * Starts playing [track] within [contextQueue], recording any early skip on the outgoing track
     * and extracting dynamic accent colors from the new track's cover artwork.
     */
    fun playTrack(track: Track, contextQueue: List<Track> = listOf(track)) {
        val safeQueue = if (contextQueue.isEmpty()) listOf(track) else contextQueue
        val startIndex = safeQueue.indexOfFirst { it.id == track.id }.let { if (it >= 0) it else 0 }
        feedback.recordOutgoingEarlySkip()
        val chosen = queueController.setQueue(safeQueue, startIndex) ?: track
        pipeline.launchTrackPlayback(chosen)
    }

    fun playPreservingQueue(track: Track) {
        val current = queueController.state.value
        val index = current.queue.indexOfFirst { it.id == track.id }
        if (index >= 0) {
            jumpToQueueIndex(index)
        } else {
            queueController.playNext(track)
            jumpToQueueIndex(current.currentIndex + 1)
        }
    }

    /**
     * Replaces the active queue with [tracks] starting at [startIndex], optionally enabling shuffle.
     */
    fun playQueue(tracks: List<Track>, startIndex: Int = 0, shuffled: Boolean = false) {
        if (tracks.isEmpty()) return
        feedback.recordOutgoingEarlySkip()
        val queueState = queueController.state.value
        if (shuffled != queueState.isShuffleEnabled) {
            queueController.toggleShuffle()
        }
        val chosen = queueController.setQueue(tracks, startIndex) ?: return
        pipeline.launchTrackPlayback(chosen)
    }

    /**
     * Inserts [track] immediately after the currently playing item, or begins playback if idle.
     */
    fun enqueueNext(track: Track) {
        val wasEmpty = queueController.state.value.currentTrack == null
        queueController.playNext(track)
        if (wasEmpty) {
            pipeline.launchTrackPlayback(track)
        } else {
            pipeline.refreshPrefetchWindow(immediate = true)
            notify(PlayerNotice.PlayingNext(track.title))
        }
    }

    /**
     * Appends [track] to the tail of the active queue, or starts playback if the queue is empty.
     */
    fun enqueueLast(track: Track) {
        val wasEmpty = queueController.state.value.currentTrack == null
        queueController.addToQueue(track)
        if (wasEmpty) {
            pipeline.launchTrackPlayback(track)
        } else {
            pipeline.refreshPrefetchWindow(immediate = true)
            notify(PlayerNotice.AddedToQueue(track.title))
        }
    }

    /**
     * Toggles between playing and paused states, or starts/resumes the restored track if idle or ended.
     */
    fun togglePlayPause() {
        val state = uiState.value
        val track = state.currentTrack ?: return
        scope.launch {
            val status = audioEngine.snapshot.value.status
            when {
                state.isPlaying -> {
                    audioEngine.pause()
                    saveSessionNow()
                }
                status == PlaybackStatus.ENDED || status == PlaybackStatus.IDLE || status == PlaybackStatus.ERROR -> {
                    pipeline.launchTrackPlayback(track)
                }
                else -> audioEngine.resume()
            }
        }
    }

    /**
     * Clears stream cache for the active track and retries playback from the last visible position.
     */
    fun retryCurrent() {
        val track = uiState.value.currentTrack ?: return
        val resumePos = uiState.value.positionMs
        resolveStream.invalidate(track.id)
        pipeline.launchTrackPlayback(track, initialPositionMs = resumePos)
    }

    /**
     * Skips to the next track in [PlaybackQueueController], recording early skip penalties when `< 20s`.
     */
    fun next() {
        feedback.recordOutgoingEarlySkip()
        val nextTrack = queueController.next(respectRepeatOne = false)
        if (nextTrack != null) {
            pipeline.launchTrackPlayback(nextTrack, userInitiated = false)
        } else {
            pipeline.stop(clearSession = false)
        }
    }

    /**
     * Rewinds to the start of the active track if past 3.5 seconds or at index `0` with repeat off;
     * otherwise moves to the previous queued item after recording any early-skip signal.
     */
    fun previous() {
        if (uiState.value.positionMs > 3_500L || !queueController.canMoveToPreviousTrack()) {
            seekTo(0L)
            return
        }
        feedback.recordOutgoingEarlySkip()
        val prevTrack = queueController.previous() ?: return
        pipeline.launchTrackPlayback(prevTrack, userInitiated = false)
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
        val state = uiState.value
        val maxDur = state.durationMs.takeIf { it > 0L } ?: Long.MAX_VALUE
        val target = (state.positionMs + deltaMs).coerceIn(0L, maxDur)
        seekTo(target)
    }

    fun setVolume(volume: Float) = volumeControl.setVolume(volume)
    fun toggleMute() = volumeControl.toggleMute()
    fun toggleAutoplay() = pipeline.radio.toggleAutoplay()
    fun toggleLikeCurrent() = feedback.toggleLikeCurrent()
    fun toggleTrackLike(track: Track) = feedback.toggleTrackLike(track)
    fun dislikeCurrent() = feedback.dislikeCurrent()
    fun markNotInterested(track: Track) = feedback.markNotInterested(track)
    suspend fun saveSessionNow() = pipeline.sessions.saveSessionNow()

    /**
     * Toggles queue shuffle while keeping the currently playing track pinned at the head.
     */
    fun toggleShuffle() {
        queueController.toggleShuffle()
        pipeline.refreshPrefetchWindow(immediate = true)
        scope.launch { saveSessionNow() }
    }

    /**
     * Cycles repeat progression through `OFF -> ALL -> ONE -> OFF`.
     */
    fun cycleRepeatMode() {
        queueController.cycleRepeatMode()
        pipeline.refreshPrefetchWindow(immediate = true)
        scope.launch { saveSessionNow() }
    }

    /**
     * Jumps directly to queue entry [index] and begins playback.
     */
    fun jumpToQueueIndex(index: Int) {
        feedback.recordOutgoingEarlySkip()
        val target = queueController.jumpTo(index) ?: return
        pipeline.launchTrackPlayback(target)
    }

    /**
     * Moves a queued track from [fromIndex] to [toIndex] and persists the updated session order.
     */
    fun moveQueueTrack(fromIndex: Int, toIndex: Int) {
        queueController.moveTrack(fromIndex, toIndex)
        pipeline.refreshPrefetchWindow(immediate = true)
        scope.launch { saveSessionNow() }
    }

    /**
     * Removes queue item at [index]; stops playback if the queue becomes empty.
     */
    fun removeFromQueue(index: Int) {
        val wasCurrent = index == queueController.state.value.currentIndex
        queueController.removeAt(index)
        val nextCurrent = queueController.state.value.currentTrack
        if (nextCurrent == null) {
            pipeline.stop(clearSession = true)
        } else if (wasCurrent) {
            pipeline.launchTrackPlayback(nextCurrent, userInitiated = false)
        } else {
            pipeline.refreshPrefetchWindow(immediate = true)
            scope.launch { saveSessionNow() }
        }
    }

    /**
     * Clears the playback queue, removes persisted session state, and stops active audio playback cleanly.
     */
    fun clearQueue() {
        queueController.clear()
        pipeline.stop(clearSession = true)
    }

    /**
     * Arms or cancels the playback sleep timer via [SleepTimerController].
     */
    fun setSleepTimer(option: SleepTimerOption) {
        sleepTimer.start(option) {
            scope.launch {
                audioEngine.pause()
                notify(PlayerNotice.SleepPaused)
            }
        }
    }

    /**
     * Enqueues the active track for offline download using [qualityOverride] or saved default quality.
     */
    fun downloadCurrent(qualityOverride: AudioQuality? = null) {
        val track = uiState.value.currentTrack ?: return
        downloadTrack(track, qualityOverride)
    }

    /**
     * Enqueues any [track] for offline download using [qualityOverride] or persisted preferred bitrate.
     */
    fun downloadTrack(track: Track, qualityOverride: AudioQuality? = null) {
        val quality = qualityOverride ?: uiState.value.activeQuality
        scope.launch {
            when (val res = offlineDownloadManager.enqueue(track, quality)) {
                is AppResult.Success -> notify(PlayerNotice.Downloading(track.title, quality.label))
                is AppResult.Failure -> toastController.show(res.error.message, isError = true)
            }
        }
    }

    /**
     * Adds the active track into custom playlist [playlistId] via [LibraryRepository].
     */
    fun addCurrentToPlaylist(playlistId: Long) {
        val track = uiState.value.currentTrack ?: return
        scope.launch {
            when (val res = libraryRepository.addTrackToPlaylist(playlistId, track)) {
                is AppResult.Success -> notify(PlayerNotice.AddedToPlaylist)
                is AppResult.Failure -> toastController.show(res.error.message, isError = true)
            }
        }
    }

    /**
     * Clears any transient playback error message displayed in the player bar.
     */
    fun dismissError() {
        updateState { it.copy(errorMessage = null) }
    }

    /**
     * Pre-warms only the remote stream URL for [track] when opening an album or playlist screen.
     */
    fun prewarmTrack(track: Track) {
        pipeline.prefetchCoordinator.prewarmEntryTrack(track, uiState.value.activeQuality)
    }

    /**
     * Cancels active playback, prefetch, and persistence coroutines when the app terminates.
     */
    override fun dispose() {
        pipeline.prefetchCoordinator.cancelAll()
        super.dispose()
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
                updateState { it.copy(sleepTimerState = timer) }
            }
        }
    }
}

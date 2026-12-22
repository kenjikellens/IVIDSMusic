package com.kenjigames.ividsmusic.ui.player

import com.kenjigames.ividsmusic.domain.model.PlaybackStatus
import com.kenjigames.ividsmusic.domain.model.Track
import com.kenjigames.ividsmusic.domain.port.AudioEngine
import com.kenjigames.ividsmusic.domain.usecase.PlaybackQueueController
import com.kenjigames.ividsmusic.ui.components.AppErrorLog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/** Only apply engine progress to a track once its own play call has succeeded. */
internal class PlaybackObserver(
    private val scope: CoroutineScope,
    private val audioEngine: AudioEngine,
    private val queueController: PlaybackQueueController,
    private val playerState: PlayerStateEditor,
    private val volumeControl: VolumeControlCoordinator,
    private val sessions: PlaybackSessionCoordinator,
    private val feedback: PlaybackFeedbackCoordinator,
    private val completion: PlaybackCompletionCoordinator,
    private val onPlaying: (Track) -> Unit
) {
    private val activeSession = MutableStateFlow<Long?>(null)
    private var lastEngineError: String? = null
    private var seek: Job? = null

    fun attach(session: Long?) {
        seek?.cancel()
        activeSession.value = session
    }

    fun start() {
        scope.launch {
            combine(audioEngine.snapshot, queueController.state, activeSession) { snap, queue, session ->
                Triple(snap, queue, session)
            }.collect { (snap, queue, session) ->
                if (session != activeSession.value || queue != queueController.state.value ||
                    snap != audioEngine.snapshot.value
                ) return@collect
                val track = queue.currentTrack
                val connected = session != null && track != null && track.id == playerState.value.currentTrack?.id
                val error = snap.errorMessage?.takeIf { connected }
                val newError = error?.takeIf { it != lastEngineError }
                lastEngineError = error
                if (newError != null) AppErrorLog.record(newError)
                val ignoreVolume = volumeControl.ignoreStaleVolume()
                val duration = snap.durationMs.takeIf { it > 0L } ?: ((track?.durationSeconds ?: 0) * 1000L)
                playerState.update { previous ->
                    val volume = if (ignoreVolume) previous.volume else snap.volume
                    previous.copy(
                        currentTrack = track,
                        queue = queue.queue,
                        currentIndex = queue.currentIndex,
                        isShuffleEnabled = queue.isShuffleEnabled,
                        repeatMode = queue.repeatMode,
                        isPlaying = connected && snap.isPlaying,
                        isBuffering = previous.isResolving || (connected && snap.isBuffering),
                        positionMs = if (connected) snap.positionMs else previous.positionMs,
                        durationMs = if (connected) duration else previous.durationMs,
                        volume = volume,
                        isMuted = volume <= 0.001f,
                        errorMessage = newError ?: previous.errorMessage
                    )
                }
                if (!connected) return@collect
                if (snap.isPlaying) {
                    sessions.consumeSeekOnReady()?.let { target ->
                        seek = scope.launch { audioEngine.seekTo(target) }
                    }
                    feedback.onPlaying(track, session, snap.positionMs, duration)
                    onPlaying(track)
                    sessions.autosaveIfDue()
                }
                if (snap.status == PlaybackStatus.ENDED) completion.onEnded(track, session)
            }
        }
    }
}

package com.kenjigames.ividsmusic.ui.player

import com.kenjigames.ividsmusic.domain.model.RepeatMode
import com.kenjigames.ividsmusic.domain.model.Track
import com.kenjigames.ividsmusic.domain.port.PreferencesRepository
import com.kenjigames.ividsmusic.domain.usecase.PlaybackQueueController
import com.kenjigames.ividsmusic.domain.usecase.SleepTimerController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch

internal class PlaybackCompletionCoordinator(
    private val scope: CoroutineScope,
    private val feedback: PlaybackFeedbackCoordinator,
    private val preferencesRepository: PreferencesRepository,
    private val sleepTimer: SleepTimerController,
    private val queueController: PlaybackQueueController,
    private val radio: AutoplayRadioCoordinator,
    private val playNext: (Track) -> Unit
) {
    private var job: Job? = null
    private var handledSession = -1L

    fun cancel() {
        job?.cancel()
        job = null
    }

    fun onEnded(track: Track, session: Long) {
        if (session <= 0L || handledSession == session) return
        handledSession = session
        cancel()
        // Assign before starting because a synchronous completion may immediately start a new track.
        val completion = scope.launch(start = CoroutineStart.LAZY) { handleTrackCompleted(track, session) }
        job = completion
        completion.start()
    }

    /**
     * Awards completion score (if not already awarded at 90%), increments listening seconds, advances
     * to the next queued track, or seeds ranked radio tracks when autoplay is enabled and repeat is off.
     */
    private suspend fun handleTrackCompleted(completedTrack: Track, playbackSessionSeq: Long) {
        radio.cancel()
        feedback.onEnded(completedTrack, playbackSessionSeq)
        if (completedTrack.durationSeconds > 0) {
            preferencesRepository.addListeningSeconds(completedTrack.durationSeconds.toLong())
        }
        currentCoroutineContext().ensureActive()
        if (queueController.state.value.currentTrack?.id != completedTrack.id) return
        if (sleepTimer.onTrackCompleted()) {
            return
        }
        val nextTrack = queueController.next(respectRepeatOne = true)
        if (nextTrack != null) {
            playNext(nextTrack)
            return
        }
        if (queueController.state.value.repeatMode == RepeatMode.OFF) {
            val candidates = radio.seedAutoplayTracks(seedTrack = completedTrack, maxCount = 8)
            if (candidates.isNotEmpty()) {
                candidates.forEach { queueController.addToQueue(it) }
                val radioNext = queueController.next(respectRepeatOne = false)
                if (radioNext != null) {
                    playNext(radioNext)
                }
            }
        }
    }
}

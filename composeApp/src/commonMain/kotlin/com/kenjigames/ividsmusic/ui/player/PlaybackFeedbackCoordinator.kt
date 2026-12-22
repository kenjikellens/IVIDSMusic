package com.kenjigames.ividsmusic.ui.player

import com.kenjigames.ividsmusic.domain.model.PlaybackStatus
import com.kenjigames.ividsmusic.domain.model.Track
import com.kenjigames.ividsmusic.domain.port.AudioEngine
import com.kenjigames.ividsmusic.domain.port.LibraryRepository
import com.kenjigames.ividsmusic.domain.usecase.RecommendationEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

internal class PlaybackFeedbackCoordinator(
    private val scope: CoroutineScope,
    private val playerState: StateFlow<PlayerUiState>,
    private val audioEngine: AudioEngine,
    private val libraryRepository: LibraryRepository,
    private val recommendationEngine: RecommendationEngine,
    private val notify: (PlayerNotice) -> Unit,
    private val next: () -> Unit
) {
    private var completionRecordedSessionSeq: Long = -1L
    private var wasPlayingActiveSession: Boolean = false

    fun beginTrack() {
        wasPlayingActiveSession = false
    }

    fun onPlaying(currentTrack: Track, playbackSessionSeq: Long, displayPositionMs: Long, activeDurationMs: Long) {
        wasPlayingActiveSession = true
        if (playbackSessionSeq > 0L &&
            completionRecordedSessionSeq != playbackSessionSeq &&
            activeDurationMs >= 30_000L &&
            displayPositionMs >= (activeDurationMs * 9L) / 10L
        ) {
            completionRecordedSessionSeq = playbackSessionSeq
            scope.launch { recommendationEngine.recordTrackCompletion(currentTrack) }
        }
    }

    suspend fun onEnded(completedTrack: Track, playbackSessionSeq: Long) {
        if (completionRecordedSessionSeq != playbackSessionSeq) {
            completionRecordedSessionSeq = playbackSessionSeq
            recommendationEngine.recordTrackCompletion(completedTrack)
        }
    }

    /**
     * Toggles the like state of the active track in [LibraryRepository] and [RecommendationEngine].
     */
    fun toggleLikeCurrent() {
        val track = playerState.value.currentTrack ?: return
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
        val track = playerState.value.currentTrack ?: return
        scope.launch {
            libraryRepository.setTrackLiked(track, false)
            recommendationEngine.recordDislikeTrack(track)
            notify(PlayerNotice.Reduced(track.title))
        }
        next()
    }

    /**
     * Persists a permanent Not Interested dismissal for [track] via [RecommendationEngine].
     */
    fun markNotInterested(track: Track) {
        scope.launch {
            libraryRepository.setTrackLiked(track, false)
            recommendationEngine.recordNotInterested(track)
            notify(PlayerNotice.Hidden(track.title))
        }
    }

    /**
     * Records an early-skip recommendation penalty when leaving a track that actually began playing within
     * its first 20 seconds, without penalizing tracks that failed stream resolution or playback.
     */
    fun recordOutgoingEarlySkip() {
        val state = playerState.value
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
}

package com.kenjigames.ividsmusic.ui.player

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import com.kenjigames.ividsmusic.domain.model.AudioQuality
import com.kenjigames.ividsmusic.domain.model.RepeatMode
import com.kenjigames.ividsmusic.domain.model.Track
import com.kenjigames.ividsmusic.domain.port.AudioEngine
import com.kenjigames.ividsmusic.domain.usecase.SleepTimerState
import com.kenjigames.ividsmusic.ui.theme.IvidsColorTokens
import kotlinx.coroutines.flow.StateFlow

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

/** Coordinators can atomically transform the current state without replacing its backing flow. */
internal class PlayerStateEditor(
    val state: StateFlow<PlayerUiState>,
    val update: ((PlayerUiState) -> PlayerUiState) -> Unit
) {
    val value get() = state.value
}

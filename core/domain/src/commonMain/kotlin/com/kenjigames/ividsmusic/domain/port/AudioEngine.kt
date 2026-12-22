package com.kenjigames.ividsmusic.domain.port

import com.kenjigames.ividsmusic.domain.model.AppResult
import com.kenjigames.ividsmusic.domain.model.AudioEngineCommand
import com.kenjigames.ividsmusic.domain.model.EngineSnapshot
import com.kenjigames.ividsmusic.domain.model.EqualizerPreset
import com.kenjigames.ividsmusic.domain.model.StreamSource
import com.kenjigames.ividsmusic.domain.model.Track
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

/**
 * Platform audio playback engine abstraction implemented by Media3 ExoPlayer on Android and JavaFX on Desktop.
 * Exposes reactive [snapshot] state and system media [externalCommands] without leaking platform player classes.
 */
interface AudioEngine {
    /** Observable real-time playback status, position, duration, buffering, and error telemetry. */
    val snapshot: StateFlow<EngineSnapshot>

    /** Asynchronous transport commands originating from OS lockscreen, notification, or media key events. */
    val externalCommands: Flow<AudioEngineCommand>

    /** Loads and begins playing [source] accompanied by [track] metadata for media notifications. */
    suspend fun play(source: StreamSource, track: Track): AppResult<Unit>

    /** Pauses active audio playback while retaining current media item and position. */
    suspend fun pause()

    /** Resumes paused audio playback from the current position. */
    suspend fun resume()

    /** Seeks playback to [positionMs] clamped within the active media duration. */
    suspend fun seekTo(positionMs: Long)

    /** Sets output gain in the normalized range `0.0f..1.0f`. */
    suspend fun setVolume(volume: Float)

    /** Stops active playback and clears the engine's current media source. */
    suspend fun stop()

    /** Releases native player threads, audio focus, and platform handles deterministically. */
    fun release()

    /** Applies a 5-band [EqualizerPreset] curve to active playback when supported by the backend. */
    suspend fun applyEqualizerPreset(preset: EqualizerPreset) {}

    /** Configures smooth track-to-track crossfade duration in seconds (`0` disables crossfade). */
    suspend fun setCrossfadeSeconds(seconds: Int) {}
}

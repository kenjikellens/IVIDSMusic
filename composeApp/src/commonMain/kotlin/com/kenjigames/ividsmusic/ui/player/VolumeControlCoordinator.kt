package com.kenjigames.ividsmusic.ui.player

import com.kenjigames.ividsmusic.domain.port.AudioEngine
import com.kenjigames.ividsmusic.domain.port.PreferencesRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

internal class VolumeControlCoordinator(
    private val scope: CoroutineScope,
    private val playerState: PlayerStateEditor,
    private val audioEngine: AudioEngine,
    private val preferencesRepository: PreferencesRepository
) {
    private var volumePersistJob: Job? = null
    private var preMuteVolume: Float = 1.0f
    private var initialVolumeRestored: Boolean = false
    private var lastVolumeAdjustMs: Long = 0L

    fun ignoreStaleVolume() = System.currentTimeMillis() - lastVolumeAdjustMs < 400L

    suspend fun restoreOnce(prefs: com.kenjigames.ividsmusic.domain.model.UserPreferences) {
        if (!initialVolumeRestored) {
            initialVolumeRestored = true
            preMuteVolume = prefs.volume.coerceIn(0f, 1f).takeIf { it > 0.001f } ?: 0.5f
            val targetGain = if (prefs.isMuted) 0f else prefs.volume.coerceIn(0f, 1f)
            playerState.update { it.copy(volume = targetGain, isMuted = prefs.isMuted || targetGain <= 0.001f) }
            audioEngine.setVolume(targetGain)
        }
    }

    /**
     * Updates normalized audio output volume (`0.0f..1.0f`), clears mute when positive, and debounces DataStore persistence.
     */
    fun setVolume(volume: Float) {
        val clamped = volume.coerceIn(0f, 1f)
        if (clamped > 0f) preMuteVolume = clamped
        val muted = clamped <= 0.001f
        lastVolumeAdjustMs = System.currentTimeMillis()
        playerState.update { it.copy(volume = clamped, isMuted = muted) }
        scope.launch {
            audioEngine.setVolume(clamped)
        }
        persistVolumeDebounced(volume = if (muted) preMuteVolume else clamped, isMuted = muted)
    }

    /**
     * Mutes or restores audio output volume cleanly while preserving pre-mute gain across launches.
     */
    fun toggleMute() {
        val currentlyMuted = playerState.value.isMuted || playerState.value.volume <= 0.001f
        if (currentlyMuted) {
            val restored = preMuteVolume.takeIf { it > 0.001f } ?: 0.5f
            playerState.update { it.copy(volume = restored, isMuted = false) }
            scope.launch { audioEngine.setVolume(restored) }
            persistVolumeDebounced(volume = restored, isMuted = false)
        } else {
            preMuteVolume = playerState.value.volume.takeIf { it > 0.001f } ?: preMuteVolume
            playerState.update { it.copy(volume = 0f, isMuted = true) }
            scope.launch { audioEngine.setVolume(0f) }
            persistVolumeDebounced(volume = preMuteVolume, isMuted = true)
        }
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
        const val VOLUME_PERSIST_DEBOUNCE_MS = 250L
    }
}

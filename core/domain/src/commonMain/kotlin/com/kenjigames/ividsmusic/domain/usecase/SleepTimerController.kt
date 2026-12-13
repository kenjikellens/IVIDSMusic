package com.kenjigames.ividsmusic.domain.usecase

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Available sleep timer durations including an end-of-track cutoff mode.
 */
enum class SleepTimerOption(val minutes: Int?) {
    OFF(null),
    MIN_15(15),
    MIN_30(30),
    MIN_45(45),
    MIN_60(60),
    END_OF_TRACK(0)
}

/**
 * Immutable sleep timer countdown state observed by player and queue UI controls.
 */
data class SleepTimerState(
    val option: SleepTimerOption = SleepTimerOption.OFF,
    val remainingSeconds: Long = 0L
) {
    /** Returns `true` when any sleep timer mode is currently armed. */
    val isActive: Boolean
        get() = option != SleepTimerOption.OFF
}

/**
 * Pure Kotlin OOP coordinator managing playback sleep countdowns and end-of-track stop hooks.
 */
class SleepTimerController(
    private val scope: CoroutineScope
) {
    private val _state = MutableStateFlow(SleepTimerState())
    private var timerJob: Job? = null
    private var expireCallback: (() -> Unit)? = null

    /** Observable [SleepTimerState] consumed by Queue and Now Playing sheets. */
    val state: StateFlow<SleepTimerState> = _state.asStateFlow()

    /**
     * Arms [option] and invokes [onExpired] when the countdown finishes or the active track ends.
     */
    fun start(option: SleepTimerOption, onExpired: () -> Unit) {
        timerJob?.cancel()
        if (option == SleepTimerOption.OFF) {
            expireCallback = null
            _state.value = SleepTimerState()
            return
        }
        expireCallback = onExpired
        if (option == SleepTimerOption.END_OF_TRACK) {
            _state.value = SleepTimerState(option = option, remainingSeconds = 0L)
            return
        }
        val totalSeconds = (option.minutes ?: 0) * 60L
        _state.value = SleepTimerState(option = option, remainingSeconds = totalSeconds)
        timerJob = scope.launch {
            var remaining = totalSeconds
            while (isActive && remaining > 0L) {
                delay(1_000L)
                remaining -= 1L
                _state.value = SleepTimerState(option = option, remainingSeconds = remaining)
            }
            if (isActive && remaining <= 0L) {
                val callback = expireCallback
                expireCallback = null
                _state.value = SleepTimerState()
                callback?.invoke()
            }
        }
    }

    /**
     * Triggers expiration immediately when [SleepTimerOption.END_OF_TRACK] is active and playback finishes.
     * Returns `true` when the sleep timer consumed the track-end transition.
     */
    fun onTrackCompleted(): Boolean {
        if (_state.value.option != SleepTimerOption.END_OF_TRACK) return false
        val callback = expireCallback
        cancel()
        callback?.invoke()
        return true
    }

    /**
     * Cancels any active countdown and resets [state] back to [SleepTimerOption.OFF].
     */
    fun cancel() {
        timerJob?.cancel()
        timerJob = null
        expireCallback = null
        _state.value = SleepTimerState()
    }
}

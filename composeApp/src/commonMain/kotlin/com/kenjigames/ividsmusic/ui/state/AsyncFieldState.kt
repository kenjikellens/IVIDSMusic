package com.kenjigames.ividsmusic.ui.state

import androidx.compose.runtime.Immutable
import kotlinx.coroutines.CancellationException

/**
 * Typed state machine representing an asynchronously loaded optional UI field (`Loading`, `Ready`, or `Empty`).
 * Replaces paired nullable value + boolean loading flags across ViewModels and desktop preview specs.
 */
@Immutable
sealed interface AsyncFieldState<out T> {

    /** Returns `true` when the field is actively fetching remote or cached metadata. */
    val isLoading: Boolean
        get() = this is Loading

    /** Returns the resolved payload when in [Ready] state, or `null` while loading or empty. */
    fun valueOrNull(): T? = (this as? Ready<T>)?.value

    /** Active fetch in progress for this field. */
    data object Loading : AsyncFieldState<Nothing>

    /** Successfully resolved non-empty [value] ready for display. */
    data class Ready<out T>(val value: T) : AsyncFieldState<T>

    /** No data available after completion or initial idle state. */
    data object Empty : AsyncFieldState<Nothing>
}

/**
 * Encapsulates exception-safe loading transitions into [AsyncFieldState] for metadata ViewModels and preview builders.
 * Rethrows [CancellationException] while mapping transient failures or blank payloads cleanly to [AsyncFieldState.Empty].
 */
object AsyncFieldLoader {

    /**
     * Executes [fetcher], returning [AsyncFieldState.Ready] for non-blank strings or [AsyncFieldState.Empty] otherwise.
     * Preserves structured concurrency by rethrowing [CancellationException] before returning [AsyncFieldState.Empty].
     */
    suspend fun loadText(fetcher: suspend () -> String?): AsyncFieldState<String> = try {
        val text = fetcher()?.trim()?.takeIf { it.isNotEmpty() }
        if (text != null) AsyncFieldState.Ready(text) else AsyncFieldState.Empty
    } catch (cancel: CancellationException) {
        throw cancel
    } catch (_: Exception) {
        AsyncFieldState.Empty
    }

    /**
     * Executes [fetcher], returning [AsyncFieldState.Ready] when non-null or [AsyncFieldState.Empty] on null/failure.
     * Preserves structured concurrency by rethrowing [CancellationException] without swallowing cancellations.
     */
    suspend fun <T : Any> loadValue(fetcher: suspend () -> T?): AsyncFieldState<T> = try {
        val value = fetcher()
        if (value != null) AsyncFieldState.Ready(value) else AsyncFieldState.Empty
    } catch (cancel: CancellationException) {
        throw cancel
    } catch (_: Exception) {
        AsyncFieldState.Empty
    }
}

package com.kenjigames.ividsmusic.ui.components

import androidx.compose.runtime.Immutable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Immutable recorded diagnostic error entry displayed in Settings Error Log for user inspection and copying.
 */
@Immutable
data class ErrorLogEntry(
    val id: Long,
    val message: String
)

/**
 * Thread-safe bounded diagnostic log capturing full playback, download, and update errors silently
 * so users can inspect and copy complete diagnostics from Settings instead of fleeting popups.
 */
object AppErrorLog {

    private const val MAX_ENTRIES = 80
    private val lock = Any()
    private val _entries = MutableStateFlow<List<ErrorLogEntry>>(emptyList())
    private var nextId = 0L

    /** Observable chronologically newest-first list of logged application errors. */
    val entries: StateFlow<List<ErrorLogEntry>> = _entries.asStateFlow()

    /**
     * Appends [message] to the diagnostic log while ignoring blank input and immediate duplicate head entries.
     */
    fun record(message: String) {
        val clean = message.trim()
        if (clean.isEmpty()) return
        synchronized(lock) {
            val current = _entries.value
            if (current.firstOrNull()?.message == clean) {
                return
            }
            nextId += 1L
            val updated = buildList(capacity = minOf(current.size + 1, MAX_ENTRIES)) {
                add(ErrorLogEntry(id = nextId, message = clean))
                for (item in current) {
                    if (size >= MAX_ENTRIES) break
                    add(item)
                }
            }
            _entries.value = updated
        }
    }

    /**
     * Clears all stored diagnostic error entries cleanly.
     */
    fun clear() {
        synchronized(lock) {
            _entries.value = emptyList()
        }
    }

    /**
     * Formats [entries] into a single plain-text clipboard block for one-tap copying.
     */
    fun formatAll(entries: List<ErrorLogEntry>): String =
        entries.joinToString(separator = "\n\n") { entry -> "#${entry.id}: ${entry.message}" }
}

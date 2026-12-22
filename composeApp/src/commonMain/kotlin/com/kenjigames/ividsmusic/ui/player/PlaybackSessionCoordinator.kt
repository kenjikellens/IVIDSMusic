package com.kenjigames.ividsmusic.ui.player

import com.kenjigames.ividsmusic.domain.model.PlaybackSessionSnapshot
import com.kenjigames.ividsmusic.domain.port.PlaybackSessionRepository
import com.kenjigames.ividsmusic.domain.usecase.PlaybackQueueController
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.updateAndGet
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

internal class PlaybackSessionCoordinator(
    private val scope: CoroutineScope,
    private val playerState: StateFlow<PlayerUiState>,
    private val queueController: PlaybackQueueController,
    private val sessionRepository: PlaybackSessionRepository?,
    private val persistenceDispatcher: CoroutineDispatcher = Dispatchers.IO
) {
    private val writes = Mutex()
    private val revision = MutableStateFlow(0L)
    private var pendingSeekOnReadyMs: Long = 0L
    private var lastSessionSaveMs: Long = 0L

    fun prepareSeek(positionMs: Long) {
        pendingSeekOnReadyMs = positionMs.coerceAtLeast(0L)
    }

    fun consumeSeekOnReady(): Long? {
        val target = pendingSeekOnReadyMs.takeIf { it > 1_000L } ?: return null
        pendingSeekOnReadyMs = 0L
        return target
    }

    suspend fun clear() {
        persist(null)
    }

    fun autosaveIfDue() {
        val now = System.currentTimeMillis()
        if (now - lastSessionSaveMs >= SESSION_AUTOSAVE_INTERVAL_MS) {
            lastSessionSaveMs = now
            scope.launch { saveSessionNow() }
        }
    }

    /**
     * Persists the active queue and playback cursor immediately into [PlaybackSessionRepository].
     * Called on pause, track switches, and window shutdown.
     */
    suspend fun saveSessionNow() {
        if (sessionRepository == null) return
        val q = queueController.state.value
        val state = playerState.value
        if (q.queue.isEmpty()) {
            clear()
            return
        }
        persist(
            PlaybackSessionSnapshot(
                queue = q.queue,
                currentIndex = q.currentIndex,
                positionMs = state.positionMs.coerceAtLeast(0L),
                isShuffleEnabled = q.isShuffleEnabled,
                repeatMode = q.repeatMode,
                updatedAtMs = System.currentTimeMillis(),
                originalQueue = queueController.snapshotOriginalQueue()
            )
        )
    }

    // Capture on the caller before dispatch. A late write must never resurrect a cleared queue.
    private suspend fun persist(snapshot: PlaybackSessionSnapshot?) {
        val repo = sessionRepository ?: return
        val ticket = revision.updateAndGet { it + 1 }
        withContext(persistenceDispatcher) {
            writes.withLock {
                if (ticket != revision.value) return@withLock
                if (snapshot == null) repo.clear() else repo.save(snapshot)
            }
        }
    }

    private companion object {
        const val SESSION_AUTOSAVE_INTERVAL_MS = 15_000L
    }
}

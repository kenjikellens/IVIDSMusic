package com.kenjigames.ividsmusic.ui.player

import com.kenjigames.ividsmusic.domain.model.AudioQuality
import com.kenjigames.ividsmusic.domain.model.Track
import com.kenjigames.ividsmusic.domain.port.StreamPrefetcher
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Coordinates sliding-window background prefetching (`N+1` audio cache + `N+2` URL prewarm)
 * and debounced screen-entry URL pre-warming for [PlayerViewModel].
 */
class SmartPrefetchCoordinator(
    private val streamPrefetcher: StreamPrefetcher?,
    private val scope: CoroutineScope,
) {
    private var windowJob: Job? = null
    private var prewarmJob: Job? = null
    private var lastWindowSignature: String? = null
    private var activePrefetchTrackId: String? = null

    /**
     * Schedules background prefetching for [upcoming] tracks after [delayMs] of stable playback.
     * Cancels stale `N+1` jobs immediately when the active track or upcoming queue order changes.
     */
    fun scheduleWindow(
        activeTrackId: String,
        upcoming: List<Track>,
        quality: AudioQuality,
        delayMs: Long = DEFAULT_STABILITY_DELAY_MS,
    ) {
        val prefetcher = streamPrefetcher ?: return
        val primary = upcoming.getOrNull(0)
        val secondary = upcoming.getOrNull(1)
        val signature = "$activeTrackId|${primary?.id.orEmpty()}|${secondary?.id.orEmpty()}|${quality.kbps}"
        if (signature == lastWindowSignature && windowJob?.isActive == true) return

        val previousPrimary = activePrefetchTrackId
        if (previousPrimary != null && previousPrimary != primary?.id) {
            prefetcher.cancelPrefetch(previousPrimary)
        }

        lastWindowSignature = signature
        activePrefetchTrackId = primary?.id
        windowJob?.cancel()
        if (primary == null) return

        windowJob = scope.launch {
            if (delayMs > 0L) delay(delayMs)
            if (primary.id != activeTrackId) {
                try {
                    prefetcher.prefetch(primary, quality)
                } catch (cancel: CancellationException) {
                    throw cancel
                } catch (_: Exception) {
                    // Best-effort prefetch; playback resolves live if prefetch fails.
                }
            }
            if (secondary != null && secondary.id != activeTrackId && secondary.id != primary.id) {
                try {
                    prefetcher.prewarmUrl(secondary, quality)
                } catch (cancel: CancellationException) {
                    throw cancel
                } catch (_: Exception) {
                    // Best-effort URL prewarm.
                }
            }
        }
    }

    /**
     * Debounces (300ms) a URL-only prewarm for [track] when opening an album or playlist screen.
     * Downloads zero audio bytes so rapid browsing never wastes bandwidth.
     */
    fun prewarmEntryTrack(track: Track, quality: AudioQuality) {
        val prefetcher = streamPrefetcher ?: return
        prewarmJob?.cancel()
        prewarmJob = scope.launch {
            delay(ENTRY_PREWARM_DEBOUNCE_MS)
            try {
                prefetcher.prewarmUrl(track, quality)
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                // Best-effort URL prewarm.
            }
        }
    }

    /**
     * Cancels all active window prefetch and screen-entry prewarm coroutines cleanly.
     * Invoked on queue clear and [PlayerViewModel.dispose].
     */
    fun cancelAll() {
        windowJob?.cancel()
        windowJob = null
        prewarmJob?.cancel()
        prewarmJob = null
        activePrefetchTrackId?.let { streamPrefetcher?.cancelPrefetch(it) }
        activePrefetchTrackId = null
        lastWindowSignature = null
    }

    private companion object {
        const val DEFAULT_STABILITY_DELAY_MS = 2_500L
        const val ENTRY_PREWARM_DEBOUNCE_MS = 300L
    }
}

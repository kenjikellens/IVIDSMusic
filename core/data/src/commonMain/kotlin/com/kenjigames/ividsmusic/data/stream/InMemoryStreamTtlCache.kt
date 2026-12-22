package com.kenjigames.ividsmusic.data.stream

import com.kenjigames.ividsmusic.domain.model.StreamSource
import io.ktor.client.request.get
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Thread-safe bounded 30-minute TTL in-memory cache for resolved remote audio stream URLs.
 * Queues non-blocking invalidations reliably even when [mutex] is held so retries never serve stale URLs.
 */
class InMemoryStreamTtlCache(
    private val clockMs: () -> Long = { System.currentTimeMillis() },
    private val ttlMs: Long = DEFAULT_TTL_MS
) {
    private val mutex = Mutex()
    private val pendingInvalidationLock = Mutex()
    private val pendingInvalidatedTrackIds = LinkedHashSet<String>()
    private val entries = object : LinkedHashMap<String, CachedStream>(MAX_ENTRIES + 1, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CachedStream>?): Boolean =
            size > MAX_ENTRIES
    }

    /** Returns a non-expired [StreamSource.RemoteUrl] for [cacheKey], flushing any queued invalidations first. */
    suspend fun get(cacheKey: String): StreamSource.RemoteUrl? {
        val now = clockMs()
        return mutex.withLock {
            flushPendingInvalidationsLocked()
            val cached = entries[cacheKey] ?: return@withLock null
            if (now - cached.cachedAtMs >= ttlMs) {
                entries.remove(cacheKey)
                null
            } else {
                cached.source
            }
        }
    }

    /** Stores [source] under [cacheKey] tagged with [trackId] and the current clock timestamp. */
    suspend fun put(cacheKey: String, trackId: String, source: StreamSource.RemoteUrl) {
        val now = clockMs()
        mutex.withLock {
            flushPendingInvalidationsLocked()
            entries[cacheKey] = CachedStream(
                trackId = trackId,
                source = source,
                cachedAtMs = now
            )
        }
    }

    /** Removes all cached stream entries associated with [trackId]. */
    suspend fun invalidateTrack(trackId: String) {
        if (trackId.isBlank()) return
        mutex.withLock {
            evictTrackLocked(trackId)
        }
    }

    /**
     * Removes entries keyed to [trackId] immediately if unlocked, or records [trackId] in [pendingInvalidatedTrackIds]
     * so the next [get] or [put] evicts it deterministically instead of silently dropping the invalidation.
     */
    fun invalidateTrackNonBlocking(trackId: String) {
        if (trackId.isBlank()) return
        if (mutex.tryLock()) {
            try {
                evictTrackLocked(trackId)
            } finally {
                mutex.unlock()
            }
            return
        }
        if (pendingInvalidationLock.tryLock()) {
            try {
                pendingInvalidatedTrackIds.add(trackId)
            } finally {
                pendingInvalidationLock.unlock()
            }
        }
    }

    /** Clears every cached stream entry, typically invoked when the user clears audio cache. */
    suspend fun clear() {
        mutex.withLock {
            entries.clear()
        }
    }

    private fun flushPendingInvalidationsLocked() {
        if (!pendingInvalidationLock.tryLock()) return
        try {
            if (pendingInvalidatedTrackIds.isEmpty()) return
            for (trackId in pendingInvalidatedTrackIds) {
                evictTrackLocked(trackId)
            }
            pendingInvalidatedTrackIds.clear()
        } finally {
            pendingInvalidationLock.unlock()
        }
    }

    private fun evictTrackLocked(trackId: String) {
        val iterator = entries.entries.iterator()
        while (iterator.hasNext()) {
            val entry = iterator.next()
            if (entry.value.trackId == trackId || entry.key.startsWith("track:$trackId:")) {
                iterator.remove()
            }
        }
    }

    private data class CachedStream(
        val trackId: String,
        val source: StreamSource.RemoteUrl,
        val cachedAtMs: Long
    )

    companion object {
        const val DEFAULT_TTL_MS = 30 * 60 * 1000L
        private const val MAX_ENTRIES = 200
    }
}

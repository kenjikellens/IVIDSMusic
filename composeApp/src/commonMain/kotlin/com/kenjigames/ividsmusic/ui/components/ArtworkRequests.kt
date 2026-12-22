package com.kenjigames.ividsmusic.ui.components

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Share concurrent blur and tint requests. The existing platform caches own the decoded results. */
internal object ArtworkRequests {
    private val lock = Mutex()
    private val pending = mutableMapOf<Pair<String, Int>, CompletableDeferred<ByteArray?>>()

    suspend fun fetch(url: String, limit: Int, download: suspend () -> ByteArray?): ByteArray? {
        val key = url to limit
        val owner = CompletableDeferred<ByteArray?>()
        val request = lock.withLock { pending.getOrPut(key) { owner } }
        if (request !== owner) return request.await()
        try {
            return download().also { owner.complete(it) }
        } catch (failure: Throwable) {
            owner.completeExceptionally(failure)
            throw failure
        } finally {
            withContext(NonCancellable) {
                lock.withLock { pending.remove(key) }
            }
        }
    }
}

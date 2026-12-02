package com.kenjigames.ividsmusic.player.android

import android.content.Context
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.CacheWriter
import androidx.media3.datasource.okhttp.OkHttpDataSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Pre-warms Media3's 500 MB [AudioCacheProvider] `SimpleCache` with the leading bytes of upcoming tracks.
 * Cancels in-flight [CacheWriter] transfers immediately when the user skips or changes the queue.
 */
@OptIn(UnstableApi::class)
object AndroidAudioPrefetcher {

    private const val DEFAULT_PREFETCH_BYTES: Long = 3L * 1024L * 1024L

    private val sharedOkHttpClient: OkHttpClient by lazy {
        AndroidNetworkGuard.buildSafeStreamingClient(readTimeoutSeconds = 20L)
    }

    /**
     * Downloads up to [maxBytes] (default 3 MB) of [mediaUri] into Media3's [SimpleCache] on [Dispatchers.IO].
     * Enforces SSRF URL validation and cancels the underlying [CacheWriter] immediately upon coroutine cancellation.
     */
    suspend fun prefetchToSimpleCache(
        context: Context,
        mediaUri: String,
        headers: Map<String, String>,
        maxBytes: Long = DEFAULT_PREFETCH_BYTES,
    ) {
        val safeUri = AndroidNetworkGuard.validatePublicHttpUri(mediaUri)?.toString() ?: return

        val cache = AudioCacheProvider.getCache(context.applicationContext)
        val resolvingFactory = ResolvingDataSource.Factory(
            OkHttpDataSource.Factory(sharedOkHttpClient),
        ) { spec ->
            if (headers.isEmpty()) spec else spec.withAdditionalHeaders(headers)
        }
        val cacheDataSource = CacheDataSource.Factory()
            .setCache(cache)
            .setUpstreamDataSourceFactory(resolvingFactory)
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
            .createDataSource()

        val dataSpec = DataSpec.Builder()
            .setUri(Uri.parse(safeUri))
            .setPosition(0L)
            .setLength(maxBytes)
            .build()

        val writer = CacheWriter(cacheDataSource, dataSpec, null, null)
        withContext(Dispatchers.IO) {
            try {
                suspendCancellableCoroutine { continuation ->
                    continuation.invokeOnCancellation { writer.cancel() }
                    try {
                        writer.cache()
                        if (continuation.isActive) continuation.resume(Unit)
                    } catch (t: Throwable) {
                        if (continuation.isActive) continuation.resumeWithException(t)
                    }
                }
            } catch (cancel: CancellationException) {
                writer.cancel()
                throw cancel
            } catch (_: Exception) {
                // Best-effort prefetch; playback will fall back to live streaming if prefetch fails.
            }
        }
    }
}

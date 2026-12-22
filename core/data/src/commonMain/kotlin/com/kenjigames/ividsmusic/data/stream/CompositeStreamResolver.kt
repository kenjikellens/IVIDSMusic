package com.kenjigames.ividsmusic.data.stream

import com.kenjigames.ividsmusic.domain.model.AppResult
import com.kenjigames.ividsmusic.domain.model.AudioQuality
import com.kenjigames.ividsmusic.domain.model.DomainError
import com.kenjigames.ividsmusic.domain.model.StreamSource
import com.kenjigames.ividsmusic.domain.model.Track
import com.kenjigames.ividsmusic.domain.port.StreamResolver
import io.ktor.client.request.get
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Reliable 4-tier [StreamResolver]:
 * 1) Existing local offline file in `saved/`,
 * 2) 30-minute in-memory TTL cache,
 * 3) Pure-JVM NewPipeExtractor (`audio/mp4` M4A within <= 15s duration tolerance),
 * 4) Parallel 3.5s Invidious race followed by Desktop `yt-dlp.exe` or Android Piped fallback.
 */
class CompositeStreamResolver(
    private val localAudioLocator: LocalAudioLocator,
    private val savedDirectoryProvider: () -> String,
    private val streamTtlCache: InMemoryStreamTtlCache,
    private val primaryExtractor: StreamTierResolver,
    private val invidiousFallback: StreamTierResolver,
    private val platformFallback: PlatformStreamFallback
) : StreamResolver {

    private val inFlightMutex = Mutex()
    private val inFlightResolves = LinkedHashMap<String, CompletableDeferred<AppResult<StreamSource>>>()

    /** Resolves a local or remote audio stream for [track] across all 4 ordered tiers with singleflight deduplication. */
    override suspend fun resolve(
        track: Track,
        preferredQuality: AudioQuality
    ): AppResult<StreamSource> = resolveInternal(
        track = track,
        preferredQuality = preferredQuality,
        allowLocalFile = true
    )

    /** Resolves a remote audio stream for [track] bypassing local offline file shortcuts so quality re-downloads use remote tiers. */
    override suspend fun resolveRemoteOnly(
        track: Track,
        preferredQuality: AudioQuality
    ): AppResult<StreamSource> = resolveInternal(
        track = track,
        preferredQuality = preferredQuality,
        allowLocalFile = false
    )

    private suspend fun resolveInternal(
        track: Track,
        preferredQuality: AudioQuality,
        allowLocalFile: Boolean
    ): AppResult<StreamSource> {
        if (track.title.isBlank() && track.videoId.isNullOrBlank() && track.localFilePath.isNullOrBlank()) {
            return AppResult.Failure(DomainError.Validation("Track lacks title, videoId, and local file path"))
        }

        if (allowLocalFile) {
            val localPath = localAudioLocator.findLocalAudioPath(track, savedDirectoryProvider())
            if (localPath != null) {
                val localQuality = AudioQuality.fromKbps(track.bitrateKbps ?: preferredQuality.kbps)
                return AppResult.Success(StreamSource.LocalFile(filePath = localPath, quality = localQuality))
            }
        }

        val cacheKey = "track:${track.id}:${preferredQuality.kbps}"
        streamTtlCache.get(cacheKey)?.let { cached ->
            return AppResult.Success(cached)
        }

        return singleflight(cacheKey) {
            resolveRemoteTiers(cacheKey, track, preferredQuality)
        }
    }

    /** Executes remote extraction tiers 3, 4a, and 4b in order and populates [streamTtlCache] on success. */
    private suspend fun resolveRemoteTiers(
        cacheKey: String,
        track: Track,
        preferredQuality: AudioQuality
    ): AppResult<StreamSource> {
        val tier3 = primaryExtractor.resolveTrack(track, preferredQuality)
        if (tier3 is AppResult.Success) {
            streamTtlCache.put(cacheKey, track.id, tier3.data)
            return tier3
        }

        val tier4a = invidiousFallback.resolveTrack(track, preferredQuality)
        if (tier4a is AppResult.Success) {
            streamTtlCache.put(cacheKey, track.id, tier4a.data)
            return tier4a
        }

        val tier4b = platformFallback.resolveTrack(track, preferredQuality)
        if (tier4b is AppResult.Success) {
            streamTtlCache.put(cacheKey, track.id, tier4b.data)
            return tier4b
        }

        val failureMessage = buildString {
            append("Stream resolution failed for '${track.artist} - ${track.title}'. ")
            append("NewPipe: ${(tier3 as AppResult.Failure).error.message}; ")
            append("Invidious: ${(tier4a as AppResult.Failure).error.message}; ")
            append("Platform: ${(tier4b as AppResult.Failure).error.message}")
        }
        return AppResult.Failure(DomainError.StreamNotFound(failureMessage))
    }

    /** Resolves a direct YouTube watch URL or video ID with singleflight deduplication across TTL cache and remote tiers. */
    override suspend fun resolveUrl(
        videoUrlOrId: String,
        preferredQuality: AudioQuality
    ): AppResult<StreamSource> {
        val videoId = extractYouTubeVideoId(videoUrlOrId)
            ?: return AppResult.Failure(DomainError.Validation("Invalid YouTube URL or video ID: $videoUrlOrId"))

        val cacheKey = "url:$videoId:${preferredQuality.kbps}"
        streamTtlCache.get(cacheKey)?.let { cached ->
            return AppResult.Success(cached)
        }

        return singleflight(cacheKey) {
            val tier3 = primaryExtractor.resolveDirectUrl(videoId, preferredQuality)
            if (tier3 is AppResult.Success) {
                streamTtlCache.put(cacheKey, videoId, tier3.data)
                return@singleflight tier3
            }

            val tier4a = invidiousFallback.resolveDirectUrl(videoId, preferredQuality)
            if (tier4a is AppResult.Success) {
                streamTtlCache.put(cacheKey, videoId, tier4a.data)
                return@singleflight tier4a
            }

            val tier4b = platformFallback.resolveDirectUrl(videoId, preferredQuality)
            if (tier4b is AppResult.Success) {
                streamTtlCache.put(cacheKey, videoId, tier4b.data)
                return@singleflight tier4b
            }

            AppResult.Failure(
                DomainError.StreamNotFound(
                    "Could not resolve URL '$videoUrlOrId': ${(tier4b as AppResult.Failure).error.message}"
                )
            )
        }
    }

    /** Invalidates cached and in-flight stream resolutions for [trackId] so retries fetch fresh URLs. */
    override fun invalidate(trackId: String) {
        streamTtlCache.invalidateTrackNonBlocking(trackId)
        if (inFlightMutex.tryLock()) {
            try {
                val prefix = "track:$trackId:"
                val iterator = inFlightResolves.entries.iterator()
                while (iterator.hasNext()) {
                    val entry = iterator.next()
                    if (entry.key.startsWith(prefix)) {
                        entry.value.cancel(CancellationException("Stream invalidated for $trackId"))
                        iterator.remove()
                    }
                }
            } finally {
                inFlightMutex.unlock()
            }
        }
    }

    private suspend inline fun singleflight(
        cacheKey: String,
        crossinline block: suspend () -> AppResult<StreamSource>
    ): AppResult<StreamSource> {
        var isOwner = false
        val deferred = inFlightMutex.withLock {
            inFlightResolves[cacheKey] ?: CompletableDeferred<AppResult<StreamSource>>().also { created ->
                inFlightResolves[cacheKey] = created
                isOwner = true
            }
        }

        if (!isOwner) {
            return deferred.await()
        }

        try {
            val outcome = block()
            deferred.complete(outcome)
            return outcome
        } catch (cancel: CancellationException) {
            deferred.cancel(cancel)
            throw cancel
        } catch (error: Exception) {
            val failure = AppResult.Failure(
                DomainError.StreamNotFound(error.message ?: "Stream resolution failed")
            )
            deferred.complete(failure)
            return failure
        } finally {
            inFlightMutex.withLock {
                if (inFlightResolves[cacheKey] === deferred) {
                    inFlightResolves.remove(cacheKey)
                }
            }
        }
    }
}

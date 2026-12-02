package com.kenjigames.ividsmusic.data.stream

import com.kenjigames.ividsmusic.data.remote.dto.InvidiousAdaptiveFormatDto
import com.kenjigames.ividsmusic.data.remote.dto.InvidiousSearchVideoDto
import com.kenjigames.ividsmusic.data.remote.dto.InvidiousVideoDetailsDto
import com.kenjigames.ividsmusic.domain.model.AppResult
import com.kenjigames.ividsmusic.domain.model.AudioQuality
import com.kenjigames.ividsmusic.domain.model.DomainError
import com.kenjigames.ividsmusic.domain.model.StreamSource
import com.kenjigames.ividsmusic.domain.model.Track
import com.kenjigames.ividsmusic.domain.port.StreamResolver
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.contentLength
import io.ktor.http.isSuccess
import io.ktor.utils.io.readAvailable
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlin.coroutines.cancellation.CancellationException
import kotlin.math.abs

/**
 * Platform-specific HTTP(S) URL validator blocking private, loopback, userinfo-bearing, and control-char URLs.
 */
internal expect fun validateExternalStreamUrl(rawUrl: String): String?

/**
 * Reads an HTTP response body up to [maxBytes] UTF-8 bytes so oversized or malicious responses cannot exhaust heap.
 */
internal suspend fun readBoundedResponseText(response: HttpResponse, maxBytes: Int = MAX_JSON_RESPONSE_BYTES): String {
    val declared = response.contentLength()
    if (declared != null && declared > maxBytes) {
        throw IllegalStateException("Response payload exceeds $maxBytes bytes ($declared)")
    }
    val channel = response.bodyAsChannel()
    val chunks = ArrayList<ByteArray>()
    var total = 0
    val buffer = ByteArray(16_384)
    while (!channel.isClosedForRead) {
        val read = channel.readAvailable(buffer, 0, buffer.size)
        if (read < 0) break
        if (read == 0) continue
        total += read
        if (total > maxBytes) {
            throw IllegalStateException("Response payload exceeds $maxBytes bytes")
        }
        chunks += buffer.copyOf(read)
    }
    val combined = ByteArray(total)
    var offset = 0
    for (chunk in chunks) {
        chunk.copyInto(combined, offset)
        offset += chunk.size
    }
    return combined.decodeToString()
}

private const val MAX_JSON_RESPONSE_BYTES = 4 * 1024 * 1024

/**
 * Abstraction for an individual remote audio stream extraction strategy such as NewPipe, Invidious, or yt-dlp.
 * Invoked sequentially or in races by [CompositeStreamResolver].
 */
interface StreamTierResolver {
    /** Resolves a remote [StreamSource.RemoteUrl] matching [track] and [preferredQuality]. */
    suspend fun resolveTrack(
        track: Track,
        preferredQuality: AudioQuality
    ): AppResult<StreamSource.RemoteUrl>

    /** Resolves a remote [StreamSource.RemoteUrl] directly from a YouTube watch URL or video ID. */
    suspend fun resolveDirectUrl(
        videoUrlOrId: String,
        preferredQuality: AudioQuality
    ): AppResult<StreamSource.RemoteUrl>
}

/**
 * Platform-specific final fallback resolver used after NewPipe and Invidious fail (desktop `yt-dlp.exe`, Android Piped).
 */
interface PlatformStreamFallback : StreamTierResolver

/**
 * Abstraction for extracting preview track metadata from a YouTube video or playlist URL prior to downloading.
 */
interface YouTubeMetadataPreviewer {
    /** Fetches one or more candidate [Track] records described by [youtubeUrl]. */
    suspend fun previewUrl(youtubeUrl: String): AppResult<List<Track>>
}

/**
 * Locates valid pre-downloaded `.m4a` or `.mp3` files on disk before performing any remote stream lookups.
 */
interface LocalAudioLocator {
    /** Checks [track.localFilePath] and matching filenames inside [savedDirPath], returning a readable file path or `null`. */
    fun findLocalAudioPath(track: Track, savedDirPath: String): String?

    /** Returns `true` only when [filePath] points to a non-empty existing regular file. */
    fun isValidLocalFile(filePath: String?): Boolean
}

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

/**
 * Tier-4a [StreamTierResolver] racing public Invidious instances in parallel with a 3.5-second timeout.
 * Validates video IDs and outbound stream URLs against SSRF and enforces bounded JSON reads.
 */
class InvidiousFallbackResolver(
    private val httpClient: HttpClient,
    private val json: Json,
    private val clockMs: () -> Long = { System.currentTimeMillis() },
    private val instances: List<String> = DEFAULT_INSTANCES,
    private val raceTimeoutMs: Long = RACE_TIMEOUT_MS
) : StreamTierResolver {

    /** Searches and extracts an audio stream for [track] by racing configured Invidious instances in parallel. */
    override suspend fun resolveTrack(
        track: Track,
        preferredQuality: AudioQuality
    ): AppResult<StreamSource.RemoteUrl> {
        val knownVideoId = sanitizeSafeVideoId(track.videoId)
        if (knownVideoId != null) {
            return resolveVideoIdAcrossMirrors(knownVideoId, preferredQuality)
        }
        val searchQuery = buildYouTubeSearchQuery(track)
        if (searchQuery.isBlank()) {
            return AppResult.Failure(DomainError.Validation("Track query cannot be blank"))
        }
        return raceMirrors { instance ->
            val videoId = searchVideoIdOnMirror(instance, searchQuery, track.durationSeconds)
                ?.let(::sanitizeSafeVideoId)
                ?: return@raceMirrors AppResult.Failure(
                    DomainError.StreamNotFound("No Invidious video match within tolerance on $instance")
                )
            fetchAudioStreamFromMirror(instance, videoId, preferredQuality)
        }
    }

    /** Extracts a playable stream directly for a YouTube URL or 11-character video ID across Invidious mirrors. */
    override suspend fun resolveDirectUrl(
        videoUrlOrId: String,
        preferredQuality: AudioQuality
    ): AppResult<StreamSource.RemoteUrl> {
        val videoId = extractYouTubeVideoId(videoUrlOrId)
            ?: return AppResult.Failure(DomainError.Validation("Invalid YouTube video URL or ID: $videoUrlOrId"))
        return resolveVideoIdAcrossMirrors(videoId, preferredQuality)
    }

    private suspend fun resolveVideoIdAcrossMirrors(
        videoId: String,
        preferredQuality: AudioQuality
    ): AppResult<StreamSource.RemoteUrl> = raceMirrors { instance ->
        fetchAudioStreamFromMirror(instance, videoId, preferredQuality)
    }

    private suspend fun raceMirrors(
        attempt: suspend (instance: String) -> AppResult<StreamSource.RemoteUrl>
    ): AppResult<StreamSource.RemoteUrl> {
        if (instances.isEmpty()) {
            return AppResult.Failure(DomainError.StreamNotFound("No Invidious instances configured"))
        }
        return coroutineScope {
            val channel = Channel<AppResult<StreamSource.RemoteUrl>>(capacity = instances.size)
            val jobs = instances.map { instance ->
                launch {
                    val result = try {
                        attempt(instance.trimEnd('/'))
                    } catch (cancel: CancellationException) {
                        throw cancel
                    } catch (error: Exception) {
                        AppResult.Failure(DomainError.Network(error.message ?: "Invidious error on $instance"))
                    }
                    channel.trySend(result)
                }
            }

            var lastFailure: DomainError = DomainError.StreamNotFound("Invidious race timed out after ${raceTimeoutMs}ms")
            val winner = withTimeoutOrNull(raceTimeoutMs) {
                repeat(instances.size) {
                    val outcome = channel.receive()
                    if (outcome is AppResult.Success) {
                        return@withTimeoutOrNull outcome
                    }
                    if (outcome is AppResult.Failure) {
                        lastFailure = outcome.error
                    }
                }
                null
            }

            jobs.forEach { it.cancel() }
            channel.close()
            winner ?: AppResult.Failure(lastFailure)
        }
    }

    private suspend fun searchVideoIdOnMirror(
        instance: String,
        query: String,
        expectedDurationSeconds: Int
    ): String? {
        val response = httpClient.get("$instance/api/v1/search") {
            parameter("q", query)
            parameter("type", "video")
        }
        if (!response.status.isSuccess()) return null
        val items = json.decodeFromString<List<InvidiousSearchVideoDto>>(readBoundedResponseText(response))
        val validCandidates = items.filter { sanitizeSafeVideoId(it.videoId) != null && it.lengthSeconds > 0 }
        if (validCandidates.isEmpty()) return items.firstOrNull { sanitizeSafeVideoId(it.videoId) != null }?.videoId

        return validCandidates.firstOrNull {
            isDurationWithinTolerance(it.lengthSeconds, expectedDurationSeconds)
        }?.videoId ?: validCandidates.firstOrNull()?.videoId
    }

    private suspend fun fetchAudioStreamFromMirror(
        instance: String,
        videoId: String,
        preferredQuality: AudioQuality
    ): AppResult<StreamSource.RemoteUrl> {
        val safeVideoId = sanitizeSafeVideoId(videoId)
            ?: return AppResult.Failure(DomainError.Validation("Invalid YouTube video ID"))
        val response = httpClient.get("$instance/api/v1/videos/$safeVideoId")
        if (!response.status.isSuccess()) {
            return AppResult.Failure(
                DomainError.Network("Invidious HTTP ${response.status.value} from $instance", response.status.value)
            )
        }
        val details = json.decodeFromString<InvidiousVideoDetailsDto>(readBoundedResponseText(response))
        val selected = selectBestAdaptiveFormat(details.adaptiveFormats, preferredQuality)
            ?: return AppResult.Failure(DomainError.StreamNotFound("No audio stream in Invidious response on $instance"))

        val streamUrl = validateExternalStreamUrl(selected.url.orEmpty())
            ?: return AppResult.Failure(DomainError.StreamNotFound("Blocked unsafe stream URL from Invidious on $instance"))

        val parsedKbps = parseInvidiousBitrateKbps(selected.bitrate) ?: preferredQuality.kbps
        val mime = selected.type?.substringBefore(';')?.trim()?.ifEmpty { "audio/mp4" } ?: "audio/mp4"
        return AppResult.Success(
            StreamSource.RemoteUrl(
                url = streamUrl,
                mimeType = mime,
                videoId = safeVideoId,
                quality = AudioQuality.fromKbps(parsedKbps),
                resolvedAtMs = clockMs()
            )
        )
    }

    private fun selectBestAdaptiveFormat(
        formats: List<InvidiousAdaptiveFormatDto>,
        preferredQuality: AudioQuality
    ): InvidiousAdaptiveFormatDto? {
        val audioOnly = formats.filter { fmt ->
            !fmt.url.isNullOrBlank() && (fmt.type?.contains("audio/", ignoreCase = true) == true)
        }
        if (audioOnly.isEmpty()) return null

        val m4aPool = audioOnly.filter { fmt ->
            fmt.type?.contains("audio/mp4", ignoreCase = true) == true ||
                fmt.container.equals("m4a", ignoreCase = true)
        }
        val pool = m4aPool.ifEmpty { audioOnly }
        return pool.minByOrNull { fmt ->
            val kbps = parseInvidiousBitrateKbps(fmt.bitrate) ?: AudioQuality.Q128.kbps
            abs(kbps - preferredQuality.kbps)
        }
    }

    private fun parseInvidiousBitrateKbps(rawBitrate: String?): Int? {
        val numeric = rawBitrate?.toIntOrNull() ?: return null
        return if (numeric > 1_000) numeric / 1_000 else numeric
    }

    companion object {
        const val RACE_TIMEOUT_MS = 3_500L
        val DEFAULT_INSTANCES = listOf(
            "https://invidious.flokinet.to",
            "https://iv.melmac.space",
            "https://invidious.drgns.space",
            "https://invidious.perennialte.chs.org",
            "https://yt.artemislena.eu"
        )
    }
}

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

/**
 * Formats a clean YouTube search query from [track] artist and title metadata without mutating state.
 */
internal fun buildYouTubeSearchQuery(track: Track): String {
    val cleanArtist = track.artist.trim()
    val cleanTitle = track.title.trim()
    return when {
        cleanArtist.isNotEmpty() && cleanTitle.isNotEmpty() -> "$cleanArtist - $cleanTitle audio"
        cleanTitle.isNotEmpty() -> "$cleanTitle audio"
        else -> cleanArtist
    }
}

/**
 * Verifies whether [candidateSeconds] lies within 15 seconds of [expectedSeconds], allowing any match when unknown (`<= 0`).
 */
internal fun isDurationWithinTolerance(candidateSeconds: Int, expectedSeconds: Int): Boolean {
    if (expectedSeconds <= 0 || candidateSeconds <= 0) return true
    return abs(candidateSeconds - expectedSeconds) <= DURATION_TOLERANCE_SECONDS
}

/**
 * Normalizes bitrates reported in either kbps (`4..512`) or bps (`4_000..512_000`) into integer kbps.
 */
internal fun normalizeBitrateKbps(rawBitrate: Int): Int {
    if (rawBitrate <= 0) return 0
    return if (rawBitrate > 1_000) rawBitrate / 1_000 else rawBitrate
}

/**
 * Extracts an 11-character YouTube video ID from standard watch, short `youtu.be`, `shorts`, or raw ID inputs.
 */
internal fun extractYouTubeVideoId(raw: String): String? {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return null
    if (VIDEO_ID_REGEX.matches(trimmed)) return trimmed

    val watchMatch = WATCH_V_REGEX.find(trimmed)?.groupValues?.getOrNull(1)
    if (watchMatch != null) return watchMatch

    val shortMatch = SHORT_OR_SHORTS_REGEX.find(trimmed)?.groupValues?.getOrNull(1)
    if (shortMatch != null) return shortMatch

    return null
}

/**
 * Validates that [rawId] is an alphanumeric/underscore/hyphen video identifier (`3..32` chars) free of
 * path, query, fragment, or CLI flag injection characters.
 */
internal fun sanitizeSafeVideoId(rawId: String?): String? {
    val trimmed = rawId?.trim()?.takeIf { SAFE_VIDEO_ID_REGEX.matches(it) } ?: return null
    return trimmed
}

private const val DURATION_TOLERANCE_SECONDS = 15
private val VIDEO_ID_REGEX = Regex("^[A-Za-z0-9_-]{11}$")
private val SAFE_VIDEO_ID_REGEX = Regex("^[A-Za-z0-9_-]{3,32}$")
private val WATCH_V_REGEX = Regex("[?&]v=([A-Za-z0-9_-]{11})")
private val SHORT_OR_SHORTS_REGEX = Regex("(?:youtu\\.be/|/shorts/|/embed/)([A-Za-z0-9_-]{11})")

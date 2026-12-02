package com.kenjigames.ividsmusic.player.desktop

import java.io.BufferedOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI

/**
 * Shared HTTP connection, validated redirect traversal, and ranged chunk streaming utility for Desktop playback.
 * Unifies upstream transfer logic across [DesktopAudioCacheTranscoder] and [LocalHeaderProxy] with [DesktopNetworkGuard] protections.
 */
internal object DesktopUpstreamHttp {

    internal const val DEFAULT_CONNECT_TIMEOUT_MS = 15_000
    internal const val DEFAULT_READ_TIMEOUT_MS = 30_000
    private const val STREAM_BUFFER_BYTES = 16_384
    private const val DEFAULT_CHUNK_BYTES = 524_288L
    private const val DEFAULT_MAX_ATTEMPTS = 3
    private const val MAX_REDIRECTS = 5
    private const val DEFAULT_USER_AGENT =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/141.0.0.0 Safari/537.36"
    private val REDIRECT_CODES = setOf(301, 302, 303, 307, 308)

    /**
     * Validates [startUrl] via [DesktopNetworkGuard], sends sanitized [headers], [rangeHeader], and [ifRangeHeader], and follows up to 5 hops.
     * Drops credential/hop-by-hop headers cross-origin and returns the open connected [HttpURLConnection], or `null` if blocked.
     */
    internal fun openWithRedirects(
        startUrl: String,
        headers: Map<String, String>,
        rangeHeader: String? = null,
        ifRangeHeader: String? = null,
        allowPrivateHosts: Boolean = false,
    ): HttpURLConnection? {
        var currentUri = DesktopNetworkGuard.validateHttpUri(startUrl, allowPrivateHosts = allowPrivateHosts) ?: return null
        val initialHost = currentUri.host?.lowercase().orEmpty()
        repeat(MAX_REDIRECTS + 1) { hop ->
            val currentUrl = currentUri.toString()
            val sameOrigin = currentUri.host?.lowercase().orEmpty() == initialHost
            val conn = (URI(currentUrl).toURL().openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                instanceFollowRedirects = false
                connectTimeout = DEFAULT_CONNECT_TIMEOUT_MS
                readTimeout = DEFAULT_READ_TIMEOUT_MS
                setRequestProperty("User-Agent", DEFAULT_USER_AGENT)
                for ((name, value) in headers) {
                    val cleanName = DesktopNetworkGuard.sanitizeHeaderName(name)
                    if (cleanName.isNotEmpty() && (sameOrigin || !DesktopNetworkGuard.isSensitiveCrossOriginHeader(cleanName))) {
                        setRequestProperty(cleanName, DesktopNetworkGuard.sanitizeHeaderValue(value))
                    }
                }
                if (!rangeHeader.isNullOrBlank()) {
                    setRequestProperty("Range", DesktopNetworkGuard.sanitizeHeaderValue(rangeHeader))
                }
                if (!ifRangeHeader.isNullOrBlank()) {
                    setRequestProperty("If-Range", DesktopNetworkGuard.sanitizeHeaderValue(ifRangeHeader))
                }
            }
            val status = try {
                conn.responseCode
            } catch (error: Exception) {
                conn.disconnect()
                throw error
            }
            if (status in REDIRECT_CODES && hop < MAX_REDIRECTS) {
                val location = conn.getHeaderField("Location")
                conn.disconnect()
                if (location.isNullOrBlank()) return null
                currentUri = DesktopNetworkGuard.validateRedirectTarget(currentUrl, location) ?: return null
                return@repeat
            }
            return conn
        }
        return null
    }

    /**
     * Parses total byte count from an HTTP `Content-Range: bytes start-end/total` response header.
     * Returns `null` when the header is missing or declares unknown `*` total length.
     */
    internal fun parseTotalFromContentRange(contentRange: String?): Long? {
        if (contentRange.isNullOrBlank()) return null
        return contentRange.substringAfter('/', "")
            .trim()
            .takeIf { it.isNotEmpty() && it.all(Char::isDigit) }
            ?.toLongOrNull()
    }

    /**
     * Streams remote HTTP byte ranges from [mediaUri] into [sink] in sequential chunks up to [maxBytes], retrying transient errors.
     * Invokes [checkActive] before and during transfers so both coroutine cancellation and proxy abort flags terminate immediately.
     */
    internal fun streamChunksToSink(
        mediaUri: String,
        headers: Map<String, String>,
        sink: BufferedOutputStream,
        chunkSizeBytes: Long = DEFAULT_CHUNK_BYTES,
        maxBytes: Long = Long.MAX_VALUE,
        allowPrivateHosts: Boolean = false,
        maxAttempts: Int = DEFAULT_MAX_ATTEMPTS,
        checkActive: () -> Unit,
    ) {
        var cursor = 0L
        var totalBytes = -1L

        while (cursor < maxBytes && (totalBytes < 0L || cursor < totalBytes)) {
            checkActive()
            val stepSize = minOf(chunkSizeBytes, maxBytes - cursor)
            val endByte = if (totalBytes > 0L) {
                minOf(totalBytes - 1L, cursor + stepSize - 1L)
            } else {
                cursor + stepSize - 1L
            }
            val result = fetchChunkWithRetry(
                mediaUri = mediaUri,
                headers = headers,
                cursor = cursor,
                endByte = endByte,
                sink = sink,
                allowPrivateHosts = allowPrivateHosts,
                maxAttempts = maxAttempts,
                checkActive = checkActive,
            )
            if (totalBytes < 0L && result.discoveredTotalBytes > 0L) {
                totalBytes = result.discoveredTotalBytes
            }
            if (result.bytesWritten <= 0L) break
            cursor += result.bytesWritten
            if (result.isFullResponse && (totalBytes < 0L || cursor >= totalBytes)) break
        }
    }

    /**
     * Downloads a single byte-range chunk (`cursor..endByte`) into [sink], resuming mid-chunk after transient IO errors.
     * Falls back to an un-ranged `GET` at byte 0 when a server rejects `Range` with `403` or `416`.
     */
    private fun fetchChunkWithRetry(
        mediaUri: String,
        headers: Map<String, String>,
        cursor: Long,
        endByte: Long,
        sink: BufferedOutputStream,
        allowPrivateHosts: Boolean,
        maxAttempts: Int,
        checkActive: () -> Unit,
    ): ChunkResult {
        val buffer = ByteArray(STREAM_BUFFER_BYTES)
        var lastError: Exception? = null
        var resumeCursor = cursor
        var totalWrittenForChunk = 0L
        var discoveredTotalBytes = -1L

        repeat(maxAttempts) { attempt ->
            checkActive()
            var conn: HttpURLConnection? = null
            var bytesWrittenThisAttempt = 0L
            try {
                conn = openWithRedirects(
                    startUrl = mediaUri,
                    headers = headers,
                    rangeHeader = "bytes=$resumeCursor-$endByte",
                    allowPrivateHosts = allowPrivateHosts,
                ) ?: throw IOException("Too many or unsafe redirects fetching $mediaUri")
                var code = conn.responseCode
                if (resumeCursor == 0L && (code == 403 || code == 416)) {
                    conn.disconnect()
                    conn = openWithRedirects(
                        startUrl = mediaUri,
                        headers = headers,
                        rangeHeader = null,
                        allowPrivateHosts = allowPrivateHosts,
                    ) ?: throw IOException("Too many or unsafe redirects fetching $mediaUri")
                    code = conn.responseCode
                }
                if (code !in 200..299) {
                    throw IOException("HTTP $code streaming $mediaUri")
                }
                val isFull = (code == 200)
                if (discoveredTotalBytes < 0L) {
                    discoveredTotalBytes = parseTotalFromContentRange(conn.getHeaderField("Content-Range"))
                        ?: conn.getHeaderField("Content-Length")?.trim()?.toLongOrNull()
                        ?: -1L
                }
                conn.inputStream.use { input ->
                    while (true) {
                        checkActive()
                        val read = input.read(buffer)
                        if (read < 0) break
                        sink.write(buffer, 0, read)
                        bytesWrittenThisAttempt += read
                        totalWrittenForChunk += read
                    }
                }
                return ChunkResult(
                    bytesWritten = totalWrittenForChunk,
                    discoveredTotalBytes = discoveredTotalBytes,
                    isFullResponse = isFull,
                )
            } catch (ex: Exception) {
                lastError = ex
                checkActive()
                resumeCursor += bytesWrittenThisAttempt
                if (attempt == maxAttempts - 1 || resumeCursor > endByte) {
                    throw ex
                }
            } finally {
                conn?.disconnect()
            }
        }
        throw lastError ?: IOException("Chunk transfer failed")
    }

    private data class ChunkResult(
        val bytesWritten: Long,
        val discoveredTotalBytes: Long,
        val isFullResponse: Boolean,
    )
}

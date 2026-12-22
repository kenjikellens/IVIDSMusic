package com.kenjigames.ividsmusic.data.download

import com.kenjigames.ividsmusic.data.stream.NetworkSecurityGuard
import com.kenjigames.ividsmusic.domain.model.DownloadState
import com.kenjigames.ividsmusic.domain.model.StreamSource
import java.io.File
import java.io.FileOutputStream
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.OkHttpClient
import okhttp3.Request

internal class DownloadHttpException(val statusCode: Int, message: String) : Exception(message)

internal class DownloadFileWriter(
    private val okHttpClient: OkHttpClient,
    private val ioDispatcher: CoroutineDispatcher,
    private val clockMs: () -> Long,
    private val allowPrivateStreamHosts: Boolean,
    private val activeCalls: ConcurrentHashMap<String, Call>,
    private val updateItemState: (String, DownloadState) -> Unit
) {
    /**
     * Executes [startUrl] with manual SSRF-safe redirect validation up to [MAX_REDIRECTS] hops
     * using a non-auto-redirecting OkHttp client, updating [activeCalls] for cancellation.
     */
    private fun executeWithValidatedRedirects(
        downloadId: String,
        startUrl: String,
        headers: Map<String, String>,
        extraHeaders: Map<String, String> = emptyMap()
    ): okhttp3.Response {
        val noRedirectClient = okHttpClient.newBuilder()
            .followRedirects(false)
            .followSslRedirects(false)
            .build()
        var currentUri = NetworkSecurityGuard.validateHttpUri(startUrl, allowPrivateHosts = allowPrivateStreamHosts)
            ?: throw IllegalArgumentException("Invalid download URL scheme or host")
        val initialHost = currentUri.host?.lowercase().orEmpty()
        repeat(MAX_REDIRECTS + 1) { hop ->
            val currentUrl = currentUri.toString()
            val sameOrigin = currentUri.host?.lowercase().orEmpty() == initialHost
            val reqBuilder = Request.Builder().url(currentUrl)
            for ((k, v) in headers) {
                val cleanName = NetworkSecurityGuard.sanitizeHeaderName(k)
                if (cleanName.isNotEmpty() && (sameOrigin || !NetworkSecurityGuard.isSensitiveCrossOriginHeader(cleanName))) {
                    reqBuilder.addHeader(cleanName, NetworkSecurityGuard.sanitizeHeaderValue(v))
                }
            }
            for ((k, v) in extraHeaders) {
                val cleanName = NetworkSecurityGuard.sanitizeHeaderName(k)
                if (cleanName.isNotEmpty()) {
                    reqBuilder.header(cleanName, NetworkSecurityGuard.sanitizeHeaderValue(v))
                }
            }
            val call = noRedirectClient.newCall(reqBuilder.build())
            activeCalls[downloadId] = call
            val response = call.execute()
            if (response.code in REDIRECT_CODES && hop < MAX_REDIRECTS) {
                val location = response.header("Location")
                response.close()
                if (location.isNullOrBlank()) {
                    throw DownloadHttpException(response.code, "Redirect missing Location header")
                }
                val nextUri = NetworkSecurityGuard.validateRedirectTarget(currentUrl, location)
                    ?: throw IllegalArgumentException("Blocked unsafe download redirect target")
                currentUri = nextUri
                return@repeat
            }
            return response
        }
        throw DownloadHttpException(310, "Too many redirects downloading audio stream")
    }

    /**
     * Streams [source] into [partFile] after validating its HTTP(S) URL and sanitizing headers,
     * automatically switching to bounded 512 KB range chunks for YouTube `googlevideo.com` URLs.
     */
    suspend fun streamToPartFile(
        downloadId: String,
        source: StreamSource.RemoteUrl,
        partFile: File
    ) = withContext(ioDispatcher) {
        val validatedUri = NetworkSecurityGuard.validateHttpUri(source.url, allowPrivateHosts = allowPrivateStreamHosts)
            ?: throw IllegalArgumentException("Invalid download stream URL scheme or host")
        val safeUrl = validatedUri.toString()
        if (safeUrl.contains("googlevideo.com", ignoreCase = true)) {
            streamChunkedRangesToPartFile(downloadId, source.copy(url = safeUrl), partFile)
            return@withContext
        }

        var fallbackToChunked = false
        executeWithValidatedRedirects(downloadId, safeUrl, source.headers).use { response ->
            if (response.code == 403) {
                fallbackToChunked = true
                return@use
            }
            if (!response.isSuccessful) {
                throw DownloadHttpException(response.code, "HTTP ${response.code} downloading audio stream")
            }
            val body = response.body ?: throw IllegalStateException("Empty HTTP body")
            val totalBytes = body.contentLength().takeIf { it > 0L }
            var downloadedBytes = 0L
            var windowBytes = 0L
            var windowStartMs = clockMs()
            var lastEmitMs = 0L
            val buffer = ByteArray(DEFAULT_BUFFER_BYTES)

            body.byteStream().use { input ->
                FileOutputStream(partFile, false).use { output ->
                    while (true) {
                        ensureActive()
                        val read = input.read(buffer)
                        if (read == -1) break
                        output.write(buffer, 0, read)
                        downloadedBytes += read
                        windowBytes += read

                        val now = clockMs()
                        val elapsedWindowMs = (now - windowStartMs).coerceAtLeast(1L)
                        if (now - lastEmitMs >= PROGRESS_EMIT_INTERVAL_MS || (totalBytes != null && downloadedBytes >= totalBytes)) {
                            val bytesPerSec = (windowBytes * 1_000L) / elapsedWindowMs
                            val progress = if (totalBytes != null) {
                                (downloadedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
                            } else {
                                0f
                            }
                            updateItemState(
                                downloadId,
                                DownloadState.Downloading(
                                    progress = progress,
                                    bytesPerSec = bytesPerSec,
                                    downloadedBytes = downloadedBytes,
                                    totalBytes = totalBytes
                                )
                            )
                            lastEmitMs = now
                            if (elapsedWindowMs >= SPEED_WINDOW_RESET_MS) {
                                windowBytes = 0L
                                windowStartMs = now
                            }
                        }
                    }
                    output.flush()
                }
            }

            if (!partFile.exists() || partFile.length() <= 0L) {
                throw IllegalStateException("Downloaded audio file is empty")
            }
        }
        if (fallbackToChunked) {
            streamChunkedRangesToPartFile(downloadId, source.copy(url = safeUrl), partFile)
        }
    }

    /**
     * Downloads [source] in sequential 512 KB bounded `Range` chunks so YouTube `rqh=1` CDNs never reject with HTTP 403.
     */
    private suspend fun streamChunkedRangesToPartFile(
        downloadId: String,
        source: StreamSource.RemoteUrl,
        partFile: File
    ) = withContext(ioDispatcher) {
        var cursor = 0L
        var totalBytes: Long? = null
        var windowBytes = 0L
        var windowStartMs = clockMs()
        var lastEmitMs = 0L
        val buffer = ByteArray(DEFAULT_BUFFER_BYTES)

        FileOutputStream(partFile, false).use { output ->
            while (totalBytes == null || cursor < totalBytes) {
                ensureActive()
                val chunkEnd = totalBytes?.let { minOf(it - 1L, cursor + RANGE_CHUNK_BYTES - 1L) }
                    ?: (cursor + RANGE_CHUNK_BYTES - 1L)
                val rangeHeaders = mapOf(
                    "User-Agent" to DEFAULT_DOWNLOAD_USER_AGENT,
                    "Range" to "bytes=$cursor-$chunkEnd"
                )
                var chunkReadBytes = 0L
                var isFullResponse = false
                executeWithValidatedRedirects(downloadId, source.url, source.headers, rangeHeaders).use { response ->
                    if (!response.isSuccessful) {
                        throw DownloadHttpException(response.code, "HTTP ${response.code} downloading audio chunk")
                    }
                    isFullResponse = (response.code == 200)
                    if (totalBytes == null) {
                        val contentRange = response.header("Content-Range")
                        val parsedTotal = contentRange
                            ?.substringAfter('/', "")
                            ?.trim()
                            ?.takeIf { it.isNotEmpty() && it.all(Char::isDigit) }
                            ?.toLongOrNull()
                        totalBytes = parsedTotal ?: if (isFullResponse) {
                            response.body?.contentLength()?.takeIf { it > 0L }
                        } else {
                            null
                        }
                    }
                    val body = response.body ?: throw IllegalStateException("Empty HTTP chunk body")
                    body.byteStream().use { input ->
                        while (true) {
                            ensureActive()
                            val read = input.read(buffer)
                            if (read == -1) break
                            output.write(buffer, 0, read)
                            chunkReadBytes += read
                            cursor += read
                            windowBytes += read

                            val now = clockMs()
                            val elapsedWindowMs = (now - windowStartMs).coerceAtLeast(1L)
                            val knownTotal = totalBytes
                            if (now - lastEmitMs >= PROGRESS_EMIT_INTERVAL_MS || (knownTotal != null && cursor >= knownTotal)) {
                                val bytesPerSec = (windowBytes * 1_000L) / elapsedWindowMs
                                val progress = if (knownTotal != null && knownTotal > 0L) {
                                    (cursor.toFloat() / knownTotal.toFloat()).coerceIn(0f, 1f)
                                } else {
                                    0f
                                }
                                updateItemState(
                                    downloadId,
                                    DownloadState.Downloading(
                                        progress = progress,
                                        bytesPerSec = bytesPerSec,
                                        downloadedBytes = cursor,
                                        totalBytes = knownTotal
                                    )
                                )
                                lastEmitMs = now
                                if (elapsedWindowMs >= SPEED_WINDOW_RESET_MS) {
                                    windowBytes = 0L
                                    windowStartMs = now
                                }
                            }
                        }
                    }
                }
                if (chunkReadBytes <= 0L || isFullResponse) break
                if (totalBytes == null && chunkReadBytes < RANGE_CHUNK_BYTES) break
            }
            output.flush()
        }

        if (!partFile.exists() || partFile.length() <= 0L) {
            throw IllegalStateException("Downloaded audio file is empty")
        }
    }

    fun moveAtomically(source: File, target: File) {
        val sourcePath = source.toPath()
        val targetPath = target.toPath()
        try {
            Files.move(
                sourcePath,
                targetPath,
                StandardCopyOption.REPLACE_EXISTING,
                StandardCopyOption.ATOMIC_MOVE
            )
        } catch (_: AtomicMoveNotSupportedException) {
            Files.move(sourcePath, targetPath, StandardCopyOption.REPLACE_EXISTING)
        }
    }

    companion object {
        private const val MAX_REDIRECTS = 5
        private val REDIRECT_CODES = setOf(301, 302, 303, 307, 308)
        private const val DEFAULT_BUFFER_BYTES = 16 * 1024
        private const val RANGE_CHUNK_BYTES = 524_288L
        private const val PROGRESS_EMIT_INTERVAL_MS = 120L
        private const val SPEED_WINDOW_RESET_MS = 1_000L
        private const val DEFAULT_DOWNLOAD_USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/141.0.0.0 Safari/537.36"
    }
}

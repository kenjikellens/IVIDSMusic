package com.kenjigames.ividsmusic.player.desktop

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.BufferedOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URI
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.TimeUnit

/**
 * Prepares Windows-compatible cached `.mp3` audio files for OpenJFX `MediaPlayer` via `ffmpeg`.
 * Eliminates `CGstAVPlaybackPipeline` silent hangs on audio-only `.m4a` and YouTube DASH streams.
 */
internal object DesktopAudioCacheTranscoder {

    private const val CONNECT_TIMEOUT_MS = 15_000
    private const val READ_TIMEOUT_MS = 30_000
    private const val STREAM_BUFFER_BYTES = 16_384
    private const val RANGE_CHUNK_BYTES = 524_288L
    private const val FAST_START_CHUNK_BYTES = 262_144L
    private const val FAST_START_MAX_BYTES = 262_144L
    private const val FAST_START_HEAD_SECONDS = 10
    private const val CHUNK_MAX_ATTEMPTS = 3
    private const val FFMPEG_TIMEOUT_SECONDS = 90L
    private const val PROCESS_EXIT_WAIT_SECONDS = 2L
    private const val MAX_REDIRECTS = 5
    private const val MIN_VALID_MP3_BYTES = 1_024L
    private const val DEFAULT_CACHE_LIMIT = 80
    private const val DEFAULT_USER_AGENT =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/141.0.0.0 Safari/537.36"
    private val REDIRECT_CODES = setOf(301, 302, 303, 307, 308)
    private val keyStripes = Array(64) { Mutex() }

    /** Locates `ffmpeg.exe` across managed user tools, packaged app resources, dev resources, WinGet, and `PATH` (no bare CWD probing). */
    internal fun findFfmpegExecutable(): String? {
        val candidates = mutableListOf<File>()
        System.getenv("LOCALAPPDATA")?.takeIf { it.isNotBlank() }?.let { localAppData ->
            candidates.add(File(localAppData, "IVIDSMusic/tools/ffmpeg.exe"))
        }
        System.getProperty("compose.application.resources.dir")?.takeIf { it.isNotBlank() }?.let { dir ->
            candidates.add(File(dir, "ffmpeg.exe"))
            candidates.add(File(dir, "ffmpeg"))
        }
        System.getProperty("user.dir")?.takeIf { it.isNotBlank() }?.let { userDir ->
            val current = File(userDir)
            candidates.add(File(current, "resources/windows/ffmpeg.exe"))
            candidates.add(File(current, "composeApp/resources/windows/ffmpeg.exe"))
            current.parentFile?.let { parent ->
                candidates.add(File(parent, "composeApp/resources/windows/ffmpeg.exe"))
            }
        }
        System.getenv("LOCALAPPDATA")?.takeIf { it.isNotBlank() }?.let { localAppData ->
            candidates.add(File(localAppData, "Microsoft/WinGet/Links/ffmpeg.exe"))
        }
        candidates.firstOrNull { it.exists() && it.isFile }?.let { return it.absolutePath }

        val pathEnv = System.getenv("PATH").orEmpty()
        for (dir in pathEnv.split(File.pathSeparatorChar)) {
            val trimmed = dir.trim()
            if (trimmed.isEmpty()) continue
            File(trimmed, "ffmpeg.exe").takeIf { it.exists() && it.isFile }?.let { return it.absolutePath }
            File(trimmed, "ffmpeg").takeIf { it.exists() && it.isFile }?.let { return it.absolutePath }
        }
        return null
    }

    /**
     * Resolves and ensures existence of the desktop audio transcode cache directory (`fx_audio_cache`).
     * Uses [overrideDir] when provided for isolated tests, otherwise `%LOCALAPPDATA%\IVIDSMusic\cache\fx_audio_cache`.
     */
    internal fun resolveCacheDirectory(overrideDir: File? = null): File {
        val dir = overrideDir ?: run {
            val localAppData = System.getenv("LOCALAPPDATA")?.takeIf { it.isNotBlank() }
            if (localAppData != null) {
                File(localAppData, "IVIDSMusic/cache/fx_audio_cache")
            } else {
                File(System.getProperty("user.home"), ".ividsmusic/cache/fx_audio_cache")
            }
        }
        if (!dir.exists()) {
            dir.mkdirs()
        }
        return dir
    }

    /**
     * Derives a stable 24-hex-char SHA-256 cache key for [mediaUri] using [cacheKeyHint] when available.
     * Falls back to `file:` metadata or YouTube `(id, itag)` query parameters so replays hit disk cache cleanly.
     */
    internal fun buildCacheKey(mediaUri: String, cacheKeyHint: String? = null): String {
        val cleanHint = cacheKeyHint?.trim()?.takeIf { it.isNotEmpty() }
        val descriptor = when {
            mediaUri.startsWith("file:", ignoreCase = true) -> {
                val file = resolveLocalFile(mediaUri)
                if (file != null && file.exists()) {
                    "file:${file.absolutePath}|${file.length()}|${file.lastModified()}"
                } else {
                    mediaUri
                }
            }
            cleanHint != null -> "hint:$cleanHint"
            else -> extractYouTubeStreamIdentity(mediaUri) ?: mediaUri
        }
        val digest = MessageDigest.getInstance("SHA-256").digest(descriptor.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }.take(24)
    }

    /**
     * Checks whether [mediaUri] is already a local `.mp3` or `.wav` file that JavaFX `Media` plays natively.
     * Avoids redundant `ffmpeg` transcoding for already-compatible local audio files.
     */
    internal fun isDirectlyPlayableByJavaFx(mediaUri: String): Boolean {
        if (!mediaUri.startsWith("file:", ignoreCase = true)) return false
        val path = runCatching { URI(mediaUri).path }.getOrNull() ?: mediaUri
        val clean = path.substringBefore('?').lowercase()
        return clean.endsWith(".mp3") || clean.endsWith(".wav")
    }

    /**
     * Checks whether a valid transcoded `.mp3` file already exists on disk for [mediaUri] / [cacheKeyHint].
     * Touches `lastModified` on hit and returns its `file:` URI string, or `null` when not cached.
     */
    internal fun findCachedFileUri(
        mediaUri: String,
        cacheKeyHint: String? = null,
        cacheDirOverride: File? = null,
    ): String? {
        val cacheDir = resolveCacheDirectory(cacheDirOverride)
        val key = buildCacheKey(mediaUri, cacheKeyHint)
        val targetFile = File(cacheDir, "$key.mp3")
        if (targetFile.exists() && targetFile.isFile && targetFile.length() > MIN_VALID_MP3_BYTES) {
            targetFile.setLastModified(System.currentTimeMillis())
            return targetFile.toURI().toASCIIString()
        }
        return null
    }

    /**
     * Opens a progressive MP3 transcode proxy for remote [mediaUri] when `ffmpeg` is available and not yet cached.
     * Returns `null` if `ffmpeg` is missing or [mediaUri] is not an HTTP(S) stream.
     */
    internal fun openProgressiveStream(
        mediaUri: String,
        headers: Map<String, String>,
        cacheKeyHint: String? = null,
        cacheDirOverride: File? = null,
    ): ProgressiveMp3StreamProxy? {
        if (!mediaUri.startsWith("http://", ignoreCase = true) &&
            !mediaUri.startsWith("https://", ignoreCase = true)
        ) {
            return null
        }
        val ffmpeg = findFfmpegExecutable() ?: return null
        val cacheDir = resolveCacheDirectory(cacheDirOverride)
        val key = buildCacheKey(mediaUri, cacheKeyHint)
        val targetFile = File(cacheDir, "$key.mp3")
        return ProgressiveMp3StreamProxy(
            ffmpegPath = ffmpeg,
            mediaUri = mediaUri,
            headers = headers,
            targetFile = targetFile,
            cacheDir = cacheDir,
            maxCacheFiles = DEFAULT_CACHE_LIMIT,
        )
    }

    /**
     * Transcodes only the first [seconds] (default 15s) of remote [mediaUri] into a temporary head `.mp3` `file:` URI.
     * Allows playback to start in ~0.5-1s after fetching only the leading audio bytes instead of the full track.
     */
    internal suspend fun prepareFastStartHeadMp3(
        mediaUri: String,
        headers: Map<String, String>,
        cacheKeyHint: String? = null,
        seconds: Int = FAST_START_HEAD_SECONDS,
        cacheDirOverride: File? = null,
    ): String? {
        if (!mediaUri.startsWith("http://", ignoreCase = true) &&
            !mediaUri.startsWith("https://", ignoreCase = true)
        ) {
            return null
        }
        val ffmpeg = findFfmpegExecutable() ?: return null
        val cacheDir = resolveCacheDirectory(cacheDirOverride)
        val key = buildCacheKey(mediaUri, cacheKeyHint)
        val headFile = File(cacheDir, "head_${key}_${UUID.randomUUID()}.mp3")
        return withContext(Dispatchers.IO) {
            try {
                val success = transcodeRemoteHeadToMp3(
                    ffmpeg = ffmpeg,
                    mediaUri = mediaUri,
                    headers = headers,
                    seconds = seconds,
                    outputFile = headFile,
                )
                if (success && headFile.exists() && headFile.length() > MIN_VALID_MP3_BYTES) {
                    headFile.toURI().toASCIIString()
                } else {
                    headFile.delete()
                    null
                }
            } catch (cancel: CancellationException) {
                headFile.delete()
                throw cancel
            } catch (_: Exception) {
                headFile.delete()
                null
            }
        }
    }

    /**
     * Transcodes the first [seconds] of a remote HTTP(S) stream into [outputFile] using 256 KB chunks.
     */
    private suspend fun transcodeRemoteHeadToMp3(
        ffmpeg: String,
        mediaUri: String,
        headers: Map<String, String>,
        seconds: Int,
        outputFile: File,
    ): Boolean {
        val process = ProcessBuilder(
            ffmpeg,
            "-y",
            "-v",
            "error",
            "-i",
            "pipe:0",
            "-t",
            seconds.toString(),
            "-vn",
            "-c:a",
            "libmp3lame",
            "-q:a",
            "4",
            outputFile.absolutePath,
        ).start()

        val stderrDrain = spawnDrainThread(process.errorStream)
        return try {
            try {
                BufferedOutputStream(process.outputStream, STREAM_BUFFER_BYTES * 2).use { ffmpegIn ->
                    streamRemoteChunksInto(
                        mediaUri = mediaUri,
                        headers = headers,
                        sink = ffmpegIn,
                        chunkSizeBytes = FAST_START_CHUNK_BYTES,
                        maxBytes = FAST_START_MAX_BYTES,
                    )
                    ffmpegIn.flush()
                }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                // Best-effort head feed stopped; let ffmpeg finish flushing partial head bytes or exit.
            }
            val finished = process.waitFor(FFMPEG_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            if (!finished) {
                terminateAndAwait(process)
                return false
            }
            stderrDrain.join(500L)
            process.exitValue() == 0
        } catch (cancel: CancellationException) {
            terminateAndAwait(process)
            throw cancel
        } catch (_: Exception) {
            terminateAndAwait(process)
            false
        } finally {
            if (process.isAlive) terminateAndAwait(process)
        }
    }

    /**
     * Transcodes [mediaUri] into a cached local `.mp3` `file:` URI using singleflight locking on [cacheKeyHint].
     * Returns `null` when [mediaUri] is already directly playable, `ffmpeg` is missing, or transcoding fails.
     */
    suspend fun prepareJavaFxCompatibleUri(
        mediaUri: String,
        headers: Map<String, String>,
        cacheKeyHint: String? = null,
        cacheDirOverride: File? = null,
    ): String? {
        if (isDirectlyPlayableByJavaFx(mediaUri)) return null
        val ffmpeg = findFfmpegExecutable() ?: return null
        val cacheDir = resolveCacheDirectory(cacheDirOverride)
        val key = buildCacheKey(mediaUri, cacheKeyHint)
        val targetFile = File(cacheDir, "$key.mp3")

        if (targetFile.exists() && targetFile.isFile && targetFile.length() > MIN_VALID_MP3_BYTES) {
            targetFile.setLastModified(System.currentTimeMillis())
            return targetFile.toURI().toASCIIString()
        }

        val lock = keyStripes[(key.hashCode() and Int.MAX_VALUE) % keyStripes.size]
        return lock.withLock {
            withContext(Dispatchers.IO) {
                if (targetFile.exists() && targetFile.isFile && targetFile.length() > MIN_VALID_MP3_BYTES) {
                    targetFile.setLastModified(System.currentTimeMillis())
                    return@withContext targetFile.toURI().toASCIIString()
                }

                val partFile = File(cacheDir, "$key.${UUID.randomUUID()}.part.mp3")
                try {
                    val success = when {
                        mediaUri.startsWith("file:", ignoreCase = true) -> {
                            val localFile = resolveLocalFile(mediaUri) ?: return@withContext null
                            if (!localFile.exists() || !localFile.isFile) return@withContext null
                            transcodeLocalFileToMp3(ffmpeg, localFile, partFile)
                        }
                        mediaUri.startsWith("http://", ignoreCase = true) ||
                            mediaUri.startsWith("https://", ignoreCase = true) -> {
                            transcodeRemoteStreamToMp3(ffmpeg, mediaUri, headers, partFile)
                        }
                        else -> false
                    }
                    if (success && partFile.exists() && partFile.length() > MIN_VALID_MP3_BYTES) {
                        moveAtomically(partFile, targetFile)
                        pruneOldCacheFiles(cacheDir, DEFAULT_CACHE_LIMIT)
                        targetFile.toURI().toASCIIString()
                    } else {
                        partFile.delete()
                        null
                    }
                } catch (cancel: CancellationException) {
                    partFile.delete()
                    throw cancel
                } catch (_: Exception) {
                    partFile.delete()
                    null
                }
            }
        }
    }

    /**
     * Retains the newest [maxFiles] `.mp3` entries in [cacheDir] by `lastModified()` and deletes older files.
     * Ignores active `.part.mp3` temporary files so in-flight transcodes are never removed prematurely.
     */
    internal fun pruneOldCacheFiles(cacheDir: File, maxFiles: Int = DEFAULT_CACHE_LIMIT) {
        if (!cacheDir.exists() || !cacheDir.isDirectory || maxFiles < 0) return
        val cached = cacheDir.listFiles { file ->
            file.isFile &&
                file.name.endsWith(".mp3", ignoreCase = true) &&
                !file.name.endsWith(".part.mp3", ignoreCase = true)
        }?.sortedByDescending { it.lastModified() } ?: return

        if (cached.size <= maxFiles) return
        for (stale in cached.drop(maxFiles)) {
            stale.delete()
        }
    }

    /**
     * Deletes orphaned `head_*.mp3` and `*.part.mp3` temporary files left behind by prior crashes or forced exits.
     */
    internal fun cleanupTransientFiles(cacheDirOverride: File? = null) {
        val cacheDir = resolveCacheDirectory(cacheDirOverride)
        if (!cacheDir.exists() || !cacheDir.isDirectory) return
        cacheDir.listFiles { file ->
            file.isFile && (
                (file.name.startsWith("head_", ignoreCase = true) && file.name.endsWith(".mp3", ignoreCase = true)) ||
                    file.name.endsWith(".part.mp3", ignoreCase = true)
                )
        }?.forEach { it.delete() }
    }

    /**
     * Transcodes a local audio file via `ffmpeg` into [partFile] with deterministic Windows process release.
     * Waits briefly after `destroyForcibly()` so [partFile] is never left locked on cancellation or timeout.
     */
    private suspend fun transcodeLocalFileToMp3(
        ffmpeg: String,
        sourceFile: File,
        partFile: File,
    ): Boolean {
        val process = ProcessBuilder(
            ffmpeg,
            "-y",
            "-v",
            "error",
            "-i",
            sourceFile.absolutePath,
            "-vn",
            "-c:a",
            "libmp3lame",
            "-q:a",
            "4",
            partFile.absolutePath,
        ).start()

        val stderrDrain = spawnDrainThread(process.errorStream)
        return try {
            currentCoroutineContext().ensureActive()
            val finished = process.waitFor(FFMPEG_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            if (!finished) {
                terminateAndAwait(process)
                return false
            }
            stderrDrain.join(1_000L)
            process.exitValue() == 0
        } catch (cancel: CancellationException) {
            terminateAndAwait(process)
            throw cancel
        } finally {
            if (process.isAlive) terminateAndAwait(process)
        }
    }

    /**
     * Streams a remote HTTP(S) track into `ffmpeg` `pipe:0` in 512 KB bounded `Range` chunks with chunk-level retries.
     * Awaits child process exit after `destroyForcibly()` so `.part.mp3` locks release cleanly on Windows.
     */
    private suspend fun transcodeRemoteStreamToMp3(
        ffmpeg: String,
        mediaUri: String,
        headers: Map<String, String>,
        partFile: File,
    ): Boolean {
        val process = ProcessBuilder(
            ffmpeg,
            "-y",
            "-v",
            "error",
            "-i",
            "pipe:0",
            "-vn",
            "-c:a",
            "libmp3lame",
            "-q:a",
            "4",
            partFile.absolutePath,
        ).start()

        val stderrDrain = spawnDrainThread(process.errorStream)
        return try {
            BufferedOutputStream(process.outputStream, STREAM_BUFFER_BYTES * 2).use { ffmpegIn ->
                streamRemoteChunksInto(mediaUri, headers, ffmpegIn)
                ffmpegIn.flush()
            }
            val finished = process.waitFor(FFMPEG_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            if (!finished) {
                terminateAndAwait(process)
                return false
            }
            stderrDrain.join(1_000L)
            process.exitValue() == 0
        } catch (cancel: CancellationException) {
            terminateAndAwait(process)
            throw cancel
        } catch (_: Exception) {
            terminateAndAwait(process)
            false
        } finally {
            if (process.isAlive) terminateAndAwait(process)
        }
    }

    /**
     * Fetches remote audio in sequential 512 KB byte-range chunks into [sink] with up to 3 attempts per chunk.
     * Falls back to an un-ranged `GET` when a non-DASH server rejects the initial `Range` header (`403`/`416`).
     */
    internal suspend fun streamRemoteChunksInto(
        mediaUri: String,
        headers: Map<String, String>,
        sink: BufferedOutputStream,
        chunkSizeBytes: Long = RANGE_CHUNK_BYTES,
        maxBytes: Long = Long.MAX_VALUE,
        allowPrivateHosts: Boolean = false,
    ) {
        var cursor = 0L
        var totalBytes: Long = -1L

        while (cursor < maxBytes && (totalBytes < 0L || cursor < totalBytes)) {
            currentCoroutineContext().ensureActive()
            val remainingBudget = maxBytes - cursor
            val stepSize = minOf(chunkSizeBytes, remainingBudget)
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
     * Downloads a single byte-range chunk (`cursor..endByte`) into [sink], retrying transient HTTP/IO errors.
     * Throws immediately on coroutine cancellation or persistent upstream failure after [CHUNK_MAX_ATTEMPTS].
     */
    private suspend fun fetchChunkWithRetry(
        mediaUri: String,
        headers: Map<String, String>,
        cursor: Long,
        endByte: Long,
        sink: BufferedOutputStream,
        allowPrivateHosts: Boolean = false,
    ): ChunkResult {
        val buffer = ByteArray(STREAM_BUFFER_BYTES)
        var lastError: Exception? = null
        var resumeCursor = cursor
        var totalWrittenForChunk = 0L
        var discoveredTotalBytes = -1L

        repeat(CHUNK_MAX_ATTEMPTS) { attempt ->
            currentCoroutineContext().ensureActive()
            var conn: HttpURLConnection? = null
            var bytesWrittenThisAttempt = 0L
            try {
                conn = followRedirects(mediaUri, headers, "bytes=$resumeCursor-$endByte", allowPrivateHosts)
                    ?: throw IOException("Too many or unsafe redirects fetching $mediaUri")
                var code = conn.responseCode
                if (resumeCursor == 0L && (code == 403 || code == 416)) {
                    conn.disconnect()
                    conn = followRedirects(mediaUri, headers, rangeHeader = null, allowPrivateHosts = allowPrivateHosts)
                        ?: throw IOException("Too many or unsafe redirects fetching $mediaUri")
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
                        currentCoroutineContext().ensureActive()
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
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (ex: Exception) {
                lastError = ex
                resumeCursor += bytesWrittenThisAttempt
                if (attempt == CHUNK_MAX_ATTEMPTS - 1 || resumeCursor > endByte) {
                    throw ex
                }
            } finally {
                conn?.disconnect()
            }
        }
        throw lastError ?: IOException("Chunk transfer failed")
    }

    /**
     * Validates [startUrl] and opens an upstream HTTP `GET` connection following up to [MAX_REDIRECTS] hops via [DesktopNetworkGuard].
     * Strips CRLF characters and drops sensitive credential headers on cross-origin redirects.
     */
    private fun followRedirects(
        startUrl: String,
        headers: Map<String, String>,
        rangeHeader: String?,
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
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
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
            }
            val status = conn.responseCode
            if (status in REDIRECT_CODES && hop < MAX_REDIRECTS) {
                val location = conn.getHeaderField("Location")
                conn.disconnect()
                if (location.isNullOrBlank()) return null
                val nextUri = DesktopNetworkGuard.validateRedirectTarget(currentUrl, location) ?: return null
                currentUri = nextUri
                return@repeat
            }
            return conn
        }
        return null
    }

    /**
     * Blocking variant of [streamRemoteChunksInto] for dedicated writer threads such as [ProgressiveMp3StreamProxy].
     * Aborts cleanly as soon as [isAborted] returns `true`.
     */
    internal fun streamRemoteChunksBlocking(
        mediaUri: String,
        headers: Map<String, String>,
        sink: BufferedOutputStream,
        isAborted: () -> Boolean,
    ) {
        var cursor = 0L
        var totalBytes: Long = -1L

        while (!isAborted() && (totalBytes < 0L || cursor < totalBytes)) {
            val endByte = if (totalBytes > 0L) {
                minOf(totalBytes - 1L, cursor + RANGE_CHUNK_BYTES - 1L)
            } else {
                cursor + RANGE_CHUNK_BYTES - 1L
            }
            val result = fetchChunkBlockingWithRetry(
                mediaUri = mediaUri,
                headers = headers,
                cursor = cursor,
                endByte = endByte,
                sink = sink,
                isAborted = isAborted,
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
     * Blocking chunk fetcher with 3-attempt retry for [streamRemoteChunksBlocking].
     */
    private fun fetchChunkBlockingWithRetry(
        mediaUri: String,
        headers: Map<String, String>,
        cursor: Long,
        endByte: Long,
        sink: BufferedOutputStream,
        isAborted: () -> Boolean,
    ): ChunkResult {
        val buffer = ByteArray(STREAM_BUFFER_BYTES)
        var lastError: Exception? = null
        repeat(CHUNK_MAX_ATTEMPTS) { attempt ->
            if (isAborted()) throw IOException("Stream aborted")
            var conn: HttpURLConnection? = null
            var bytesWrittenThisAttempt = 0L
            try {
                conn = followRedirects(mediaUri, headers, "bytes=$cursor-$endByte")
                    ?: throw IOException("Too many or unsafe redirects fetching $mediaUri")
                var code = conn.responseCode
                if (cursor == 0L && (code == 403 || code == 416)) {
                    conn.disconnect()
                    conn = followRedirects(mediaUri, headers, rangeHeader = null)
                        ?: throw IOException("Too many or unsafe redirects fetching $mediaUri")
                    code = conn.responseCode
                }
                if (code !in 200..299) {
                    throw IOException("HTTP $code streaming $mediaUri")
                }
                val isFull = (code == 200)
                val discoveredTotal = parseTotalFromContentRange(conn.getHeaderField("Content-Range"))
                    ?: conn.getHeaderField("Content-Length")?.trim()?.toLongOrNull()
                    ?: -1L
                conn.inputStream.use { input ->
                    while (!isAborted()) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        sink.write(buffer, 0, read)
                        bytesWrittenThisAttempt += read
                    }
                }
                return ChunkResult(
                    bytesWritten = bytesWrittenThisAttempt,
                    discoveredTotalBytes = discoveredTotal,
                    isFullResponse = isFull,
                )
            } catch (ex: Exception) {
                lastError = ex
                if (isAborted() || bytesWrittenThisAttempt > 0L || attempt == CHUNK_MAX_ATTEMPTS - 1) {
                    throw ex
                }
            } finally {
                conn?.disconnect()
            }
        }
        throw lastError ?: IOException("Chunk transfer failed")
    }

    /**
     * Forcibly terminates [process] and waits up to 2 seconds for Windows file handles to close cleanly.
     */
    internal fun terminateAndAwait(process: Process) {
        process.destroyForcibly()
        runCatching { process.waitFor(PROCESS_EXIT_WAIT_SECONDS, TimeUnit.SECONDS) }
    }

    /**
     * Extracts stable `(id, itag)` query identity from signed YouTube `googlevideo.com` URLs.
     * Returns `null` for non-YouTube URLs or URLs missing the `id` query parameter.
     */
    private fun extractYouTubeStreamIdentity(mediaUri: String): String? {
        val uri = runCatching { URI(mediaUri) }.getOrNull() ?: return null
        val host = uri.host?.lowercase().orEmpty()
        if (!host.contains("googlevideo.com")) return null
        val query = uri.rawQuery ?: return null
        val params = query.split('&')
            .mapNotNull { pair ->
                val eq = pair.indexOf('=')
                if (eq <= 0) null else pair.substring(0, eq) to pair.substring(eq + 1)
            }
            .toMap()
        val id = params["id"]?.takeIf { it.isNotBlank() } ?: return null
        val itag = params["itag"].orEmpty()
        return "yt:$id:$itag"
    }

    /**
     * Parses total byte count from an HTTP `Content-Range: bytes start-end/total` response header.
     * Returns `null` when absent or when total length is `*`.
     */
    private fun parseTotalFromContentRange(contentRange: String?): Long? {
        if (contentRange.isNullOrBlank()) return null
        return contentRange.substringAfter('/', "")
            .trim()
            .takeIf { it.isNotEmpty() && it.all(Char::isDigit) }
            ?.toLongOrNull()
    }

    /**
     * Converts a `file:` URI string into a local [File] instance, falling back cleanly for malformed URIs.
     * Returns `null` if [fileUri] is blank.
     */
    private fun resolveLocalFile(fileUri: String): File? {
        if (fileUri.isBlank()) return null
        return runCatching { File(URI(fileUri)) }
            .getOrElse { File(fileUri.removePrefix("file://").removePrefix("file:")) }
    }

    /**
     * Starts a daemon thread that drains [stream] continuously so child `ffmpeg` processes never block on full pipes.
     * Ignores read errors once the child process terminates.
     */
    internal fun spawnDrainThread(stream: InputStream): Thread {
        return Thread {
            runCatching { stream.use { it.readBytes() } }
        }.apply {
            isDaemon = true
            start()
        }
    }

    /**
     * Moves completed [partFile] into [targetFile] atomically where supported, falling back to overwrite move on Windows.
     * Leaves the existing cache invariant intact even on concurrent reads.
     */
    internal fun moveAtomically(partFile: File, targetFile: File) {
        val src = partFile.toPath()
        val dst = targetFile.toPath()
        try {
            Files.move(src, dst, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
        } catch (_: Exception) {
            Files.move(src, dst, StandardCopyOption.REPLACE_EXISTING)
        }
    }

    private data class ChunkResult(
        val bytesWritten: Long,
        val discoveredTotalBytes: Long,
        val isFullResponse: Boolean,
    )
}

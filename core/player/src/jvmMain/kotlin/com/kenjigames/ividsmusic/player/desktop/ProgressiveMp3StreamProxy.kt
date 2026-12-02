package com.kenjigames.ividsmusic.player.desktop

import kotlinx.coroutines.delay
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.Closeable
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.io.RandomAccessFile
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.Collections
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

/**
 * Progressive loopback HTTP proxy that streams `ffmpeg` MP3 output to JavaFX `MediaPlayer` in real time
 * while simultaneously teeing the completed MP3 into [targetFile] inside `fx_audio_cache`.
 */
internal class ProgressiveMp3StreamProxy(
    private val ffmpegPath: String,
    private val mediaUri: String,
    private val headers: Map<String, String>,
    private val targetFile: File,
    private val cacheDir: File,
    private val maxCacheFiles: Int = 80,
) : Closeable {

    private val closed = AtomicBoolean(false)
    private val transcodeFinished = AtomicBoolean(false)
    private val transcodeSucceeded = AtomicBoolean(false)
    private val writtenBytes = AtomicLong(0L)
    private val activePartReaders = AtomicInteger(0)
    private val dataLock = Object()

    private val partFile = File(cacheDir, "${targetFile.nameWithoutExtension}.${UUID.randomUUID()}.part.mp3")
    private val token = "ivids-${UUID.randomUUID()}.mp3"
    private val serverSocket = ServerSocket(0, 16, InetAddress.getLoopbackAddress())
    private val activeSockets: MutableSet<Socket> = Collections.synchronizedSet(mutableSetOf())
    private val clientExecutor = Executors.newFixedThreadPool(MAX_CONCURRENT_SOCKETS) { runnable ->
        Thread(runnable, "ivids-prog-conn-${serverSocket.localPort}").apply { isDaemon = true }
    }

    @Volatile
    private var ffmpegProcess: Process? = null

    /**
     * Loopback `.mp3` URL passed to JavaFX `Media` so OpenJFX streams progressive MP3 frames immediately.
     */
    val localUrl: String = "http://127.0.0.1:${serverSocket.localPort}/$token"

    private val acceptThread = Thread(
        { runAcceptLoop() },
        "ivids-prog-proxy-${serverSocket.localPort}",
    ).apply {
        isDaemon = true
        start()
    }

    private val transcodeThread = Thread(
        { runTranscodePipeline() },
        "ivids-prog-ffmpeg-${serverSocket.localPort}",
    ).apply {
        isDaemon = true
        start()
    }

    /**
     * Suspends until at least [minBytes] of MP3 audio have been transcoded or the stream finishes/fails.
     * Returns `true` when progressive playback can start immediately, `false` on early transcode failure.
     */
    suspend fun awaitStartupBuffer(
        minBytes: Long = STARTUP_BUFFER_BYTES,
        timeoutMs: Long = STARTUP_TIMEOUT_MS,
    ): Boolean {
        val deadlineMs = System.currentTimeMillis() + timeoutMs
        while (!closed.get()) {
            val bytes = writtenBytes.get()
            if (bytes >= minBytes) return true
            if (transcodeFinished.get()) {
                return transcodeSucceeded.get() && bytes > MIN_VALID_MP3_BYTES
            }
            if (System.currentTimeMillis() >= deadlineMs) {
                return bytes > MIN_VALID_MP3_BYTES
            }
            delay(STARTUP_POLL_MS)
        }
        return false
    }

    /**
     * Stops accepting new HTTP clients, terminates any active `ffmpeg` process, shuts down worker threads,
     * and cleans up unfinished `.part.mp3` files safely once active readers release their handles.
     */
    override fun close() {
        if (!closed.compareAndSet(false, true)) return
        synchronized(dataLock) {
            dataLock.notifyAll()
        }
        runCatching { serverSocket.close() }
        val snapshot = synchronized(activeSockets) {
            val copy = activeSockets.toList()
            activeSockets.clear()
            copy
        }
        for (socket in snapshot) {
            runCatching { socket.close() }
        }
        clientExecutor.shutdownNow()
        acceptThread.interrupt()
        ffmpegProcess?.let { proc ->
            DesktopAudioCacheTranscoder.terminateAndAwait(proc)
        }
        transcodeThread.interrupt()
        if (!transcodeSucceeded.get() && activePartReaders.get() == 0) {
            partFile.delete()
        }
    }

    /**
     * Runs `ffmpeg` (`pipe:0` -> `-f mp3 pipe:1`), tees MP3 output to [partFile], and promotes a copy to
     * [targetFile] before setting [transcodeSucceeded] so Windows open-handle locks never abort promotion.
     */
    private fun runTranscodePipeline() {
        var process: Process? = null
        var stderrDrain: Thread? = null
        var feederThread: Thread? = null
        try {
            if (closed.get()) return
            process = ProcessBuilder(
                ffmpegPath,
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
                "-f",
                "mp3",
                "pipe:1",
            ).start()
            ffmpegProcess = process
            stderrDrain = DesktopAudioCacheTranscoder.spawnDrainThread(process.errorStream)

            feederThread = Thread(
                {
                    try {
                        BufferedOutputStream(process.outputStream, STREAM_BUFFER_BYTES * 2).use { ffmpegIn ->
                            DesktopAudioCacheTranscoder.streamRemoteChunksBlocking(
                                mediaUri = mediaUri,
                                headers = headers,
                                sink = ffmpegIn,
                                isAborted = { closed.get() },
                            )
                            ffmpegIn.flush()
                        }
                    } catch (_: Exception) {
                        // Upstream closed or cancelled; process termination will unblock stdout reader.
                    }
                },
                "ivids-prog-feeder-${serverSocket.localPort}",
            ).apply {
                isDaemon = true
                start()
            }

            FileOutputStream(partFile).use { fileOut ->
                val buffer = ByteArray(STREAM_BUFFER_BYTES)
                process.inputStream.use { ffmpegOut ->
                    while (!closed.get()) {
                        val read = ffmpegOut.read(buffer)
                        if (read < 0) break
                        if (read == 0) continue
                        fileOut.write(buffer, 0, read)
                        fileOut.flush()
                        writtenBytes.addAndGet(read.toLong())
                        synchronized(dataLock) {
                            dataLock.notifyAll()
                        }
                    }
                }
            }

            val exited = process.waitFor(FFMPEG_FINISH_WAIT_SECONDS, java.util.concurrent.TimeUnit.SECONDS)
            stderrDrain.join(500L)
            feederThread.join(500L)
            val ok = !closed.get() && exited && process.exitValue() == 0 && partFile.length() > MIN_VALID_MP3_BYTES
            if (ok) {
                val stagingCopy = File(cacheDir, "${targetFile.name}.${UUID.randomUUID()}.tmp")
                try {
                    Files.copy(partFile.toPath(), stagingCopy.toPath(), StandardCopyOption.REPLACE_EXISTING)
                    DesktopAudioCacheTranscoder.moveAtomically(stagingCopy, targetFile)
                    DesktopAudioCacheTranscoder.pruneOldCacheFiles(cacheDir, maxCacheFiles)
                    transcodeSucceeded.set(true)
                } finally {
                    if (stagingCopy.exists()) stagingCopy.delete()
                }
            }
        } catch (_: Exception) {
            // Failure handled in finally.
        } finally {
            process?.let { proc ->
                if (proc.isAlive) DesktopAudioCacheTranscoder.terminateAndAwait(proc)
            }
            transcodeFinished.set(true)
            if (activePartReaders.get() == 0 && (transcodeSucceeded.get() || !transcodeSucceeded.get())) {
                partFile.delete()
            }
            synchronized(dataLock) {
                dataLock.notifyAll()
            }
        }
    }

    /**
     * Accepts loopback connections from JavaFX GStreamer until [close] shuts down [serverSocket],
     * synchronizing socket registration with [closed] and bounding active workers via [clientExecutor].
     */
    private fun runAcceptLoop() {
        while (!closed.get()) {
            val client = try {
                serverSocket.accept()
            } catch (_: Exception) {
                break
            }
            val accepted = synchronized(activeSockets) {
                if (closed.get() || activeSockets.size >= MAX_CONCURRENT_SOCKETS) {
                    false
                } else {
                    activeSockets.add(client)
                    true
                }
            }
            if (!accepted) {
                runCatching { client.close() }
                if (closed.get()) break
                continue
            }
            val submitted = runCatching {
                clientExecutor.execute { handleClient(client) }
                true
            }.getOrDefault(false)
            if (!submitted) {
                activeSockets.remove(client)
                runCatching { client.close() }
            }
        }
    }

    /**
     * Serves `HEAD` and `GET` (with optional `Range`) requests from the growing MP3 file on disk.
     */
    private fun handleClient(client: Socket) {
        try {
            client.soTimeout = CLIENT_TIMEOUT_MS
            val input = BufferedInputStream(client.getInputStream())
            val output = BufferedOutputStream(client.getOutputStream(), STREAM_BUFFER_BYTES)
            val request = readHttpRequest(input)
            if (request == null) {
                writeStatusResponse(output, 400, "Bad Request")
                return
            }
            if (request.path != "/$token") {
                writeStatusResponse(output, 404, "Not Found")
                return
            }
            if (request.method == "HEAD") {
                val headersBlock = buildString {
                    append("HTTP/1.1 200 OK\r\n")
                    append("Content-Type: audio/mpeg\r\n")
                    if (transcodeSucceeded.get() && targetFile.exists()) {
                        append("Content-Length: ").append(targetFile.length()).append("\r\n")
                        append("Accept-Ranges: bytes\r\n")
                    }
                    append("Connection: close\r\n\r\n")
                }
                output.write(headersBlock.toByteArray(Charsets.US_ASCII))
                output.flush()
                return
            }
            if (request.method != "GET") {
                writeStatusResponse(output, 405, "Method Not Allowed")
                return
            }
            if (request.invalidRange) {
                writeStatusResponse(output, 416, "Requested Range Not Satisfiable")
                return
            }
            streamGrowingFile(request.startByte, request.endByte, output)
        } catch (_: Exception) {
            // Client closed or aborted during seek/skip.
        } finally {
            activeSockets.remove(client)
            runCatching { client.close() }
        }
    }

    /**
     * Streams MP3 bytes starting at [startByte] up to optional [endByte], waiting on [dataLock] whenever reading
     * catches up to [writtenBytes] and releasing [partFile] cleanly via [activePartReaders].
     */
    private fun streamGrowingFile(startByte: Long?, endByte: Long?, output: BufferedOutputStream) {
        val cursorStart = (startByte ?: 0L).coerceAtLeast(0L)
        if (!awaitOffsetAvailable(cursorStart)) {
            writeStatusResponse(output, 416, "Requested Range Not Satisfiable")
            return
        }

        val knownFinalLength = if (transcodeSucceeded.get() && targetFile.exists()) targetFile.length() else -1L
        if (knownFinalLength > 0L && cursorStart >= knownFinalLength) {
            writeStatusResponse(output, 416, "Requested Range Not Satisfiable")
            return
        }
        val clampedEnd = when {
            knownFinalLength > 0L && endByte != null -> minOf(endByte, knownFinalLength - 1L)
            knownFinalLength > 0L -> knownFinalLength - 1L
            else -> endByte
        }
        if (clampedEnd != null && clampedEnd < cursorStart) {
            writeStatusResponse(output, 416, "Requested Range Not Satisfiable")
            return
        }

        val responseHeaders = buildString {
            if (startByte != null && knownFinalLength > 0L && clampedEnd != null) {
                append("HTTP/1.1 206 Partial Content\r\n")
                append("Content-Range: bytes ").append(cursorStart).append('-').append(clampedEnd)
                    .append('/').append(knownFinalLength).append("\r\n")
                append("Content-Length: ").append(clampedEnd - cursorStart + 1L).append("\r\n")
                append("Accept-Ranges: bytes\r\n")
            } else {
                append("HTTP/1.1 200 OK\r\n")
                if (knownFinalLength > 0L) {
                    append("Content-Length: ").append(knownFinalLength - cursorStart).append("\r\n")
                    append("Accept-Ranges: bytes\r\n")
                }
            }
            append("Content-Type: audio/mpeg\r\n")
            append("Connection: close\r\n\r\n")
        }
        output.write(responseHeaders.toByteArray(Charsets.US_ASCII))
        output.flush()

        var cursor = cursorStart
        val buffer = ByteArray(STREAM_BUFFER_BYTES)
        var raf: RandomAccessFile? = null
        var openedTarget = false
        var holdingPartRef = false
        try {
            while (!closed.get()) {
                if (clampedEnd != null && cursor > clampedEnd) break
                val available = writtenBytes.get()
                if (cursor < available) {
                    if (raf == null || (!openedTarget && transcodeSucceeded.get() && targetFile.exists())) {
                        runCatching { raf?.close() }
                        if (holdingPartRef) {
                            activePartReaders.decrementAndGet()
                            holdingPartRef = false
                        }
                        val backing = if (transcodeSucceeded.get() && targetFile.exists()) {
                            openedTarget = true
                            targetFile
                        } else {
                            activePartReaders.incrementAndGet()
                            holdingPartRef = true
                            partFile
                        }
                        if (!backing.exists()) break
                        raf = RandomAccessFile(backing, "r")
                        raf.seek(cursor)
                    }
                    val remainingInRange = clampedEnd?.let { it - cursor + 1L } ?: Long.MAX_VALUE
                    val toRead = minOf(buffer.size.toLong(), available - cursor, remainingInRange).toInt()
                    if (toRead <= 0) break
                    val read = raf.read(buffer, 0, toRead)
                    if (read > 0) {
                        output.write(buffer, 0, read)
                        output.flush()
                        cursor += read
                        continue
                    }
                }
                if (transcodeFinished.get() && cursor >= writtenBytes.get()) {
                    break
                }
                synchronized(dataLock) {
                    if (!closed.get() && cursor >= writtenBytes.get() && !transcodeFinished.get()) {
                        dataLock.wait(250L)
                    }
                }
            }
        } finally {
            runCatching { raf?.close() }
            if (holdingPartRef) {
                val remainingReaders = activePartReaders.decrementAndGet()
                if (remainingReaders == 0 && (transcodeFinished.get() || closed.get())) {
                    partFile.delete()
                }
            }
        }
    }

    /**
     * Waits up to 6 seconds for [offset] bytes to become available in the growing MP3 stream.
     */
    private fun awaitOffsetAvailable(offset: Long): Boolean {
        if (offset <= 0L) return true
        val deadline = System.currentTimeMillis() + 6_000L
        while (!closed.get()) {
            if (writtenBytes.get() > offset) return true
            if (transcodeFinished.get()) return writtenBytes.get() > offset
            if (System.currentTimeMillis() >= deadline) return false
            synchronized(dataLock) {
                if (!closed.get() && writtenBytes.get() <= offset && !transcodeFinished.get()) {
                    dataLock.wait(100L)
                }
            }
        }
        return false
    }

    private fun readHttpRequest(input: InputStream): ParsedHttpRequest? {
        val requestLine = readAsciiLine(input) ?: return null
        val parts = requestLine.split(' ')
        if (parts.size < 2) return null
        val method = parts[0].uppercase()
        val path = parts[1].substringBefore('?')
        var startByte: Long? = null
        var endByte: Long? = null
        var invalidRange = false
        var headerCount = 0
        while (headerCount < 64) {
            val line = readAsciiLine(input) ?: return null
            if (line.isEmpty()) break
            headerCount++
            val colon = line.indexOf(':')
            if (colon <= 0) continue
            val name = line.substring(0, colon).trim()
            if (name.equals("Range", ignoreCase = true)) {
                val value = line.substring(colon + 1).trim()
                if (!value.startsWith("bytes=", ignoreCase = true)) {
                    invalidRange = true
                    continue
                }
                val spec = value.substringAfter('=').substringBefore(',').trim()
                val dash = spec.indexOf('-')
                if (dash < 0) {
                    invalidRange = true
                    continue
                }
                val startPart = spec.substring(0, dash).trim()
                val endPart = spec.substring(dash + 1).trim()
                val parsedStart = startPart.toLongOrNull()
                val parsedEnd = if (endPart.isEmpty()) null else endPart.toLongOrNull()
                if (parsedStart == null || parsedStart < 0L || (endPart.isNotEmpty() && (parsedEnd == null || parsedEnd < parsedStart))) {
                    invalidRange = true
                } else {
                    startByte = parsedStart
                    endByte = parsedEnd
                }
            }
        }
        return ParsedHttpRequest(
            method = method,
            path = path,
            startByte = startByte,
            endByte = endByte,
            invalidRange = invalidRange,
        )
    }

    private fun readAsciiLine(input: InputStream): String? {
        val bytes = ArrayList<Byte>(128)
        while (true) {
            val next = input.read()
            if (next == -1) {
                return if (bytes.isEmpty()) null else bytes.toByteArray().toString(Charsets.US_ASCII)
            }
            if (next == '\n'.code) break
            if (next != '\r'.code) {
                if (bytes.size >= MAX_HEADER_LINE_BYTES) return null
                bytes.add(next.toByte())
            }
        }
        return bytes.toByteArray().toString(Charsets.US_ASCII)
    }

    private fun writeStatusResponse(output: BufferedOutputStream, code: Int, message: String) {
        val cleanMsg = DesktopNetworkGuard.sanitizeHeaderValue(message)
        val payload = "HTTP/1.1 $code $cleanMsg\r\nContent-Length: 0\r\nConnection: close\r\n\r\n"
        output.write(payload.toByteArray(Charsets.US_ASCII))
        output.flush()
    }

    private data class ParsedHttpRequest(
        val method: String,
        val path: String,
        val startByte: Long?,
        val endByte: Long?,
        val invalidRange: Boolean,
    )

    private companion object {
        const val STARTUP_BUFFER_BYTES = 131_072L
        const val STARTUP_TIMEOUT_MS = 8_000L
        const val STARTUP_POLL_MS = 35L
        const val STREAM_BUFFER_BYTES = 16_384
        const val CLIENT_TIMEOUT_MS = 30_000
        const val FFMPEG_FINISH_WAIT_SECONDS = 5L
        const val MIN_VALID_MP3_BYTES = 1_024L
        const val MAX_HEADER_LINE_BYTES = 8_192
        const val MAX_CONCURRENT_SOCKETS = 16
    }
}

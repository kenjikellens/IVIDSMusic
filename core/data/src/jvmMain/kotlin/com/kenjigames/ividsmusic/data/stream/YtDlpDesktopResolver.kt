package com.kenjigames.ividsmusic.data.stream

import com.kenjigames.ividsmusic.domain.model.AppResult
import com.kenjigames.ividsmusic.domain.model.AudioQuality
import com.kenjigames.ividsmusic.domain.model.DomainError
import com.kenjigames.ividsmusic.domain.model.StreamSource
import com.kenjigames.ividsmusic.domain.model.Track
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.io.InputStream
import java.util.concurrent.TimeUnit
import kotlin.coroutines.cancellation.CancellationException

/**
 * Windows Desktop Tier-4b [PlatformStreamFallback] invoking local `yt-dlp.exe` with a strict 10-second timeout.
 * Guarantees deterministic process termination via `destroyForcibly()` on timeout, error, or coroutine cancellation.
 */
class YtDlpDesktopResolver(
    private val bundledToolsDir: String?,
    private val json: Json,
    private val videoUrlLookup: (suspend (Track) -> String?)? = null,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val clockMs: () -> Long = { System.currentTimeMillis() },
    private val timeoutSeconds: Long = DEFAULT_TIMEOUT_SECONDS,
    private val managedToolsDir: String? = null
) : PlatformStreamFallback {

    /**
     * Resolves a progressive MP4/M4A stream URL via `yt-dlp.exe` using `track.videoId`, fast NewPipe watch-URL lookup, or `ytsearch1:`.
     */
    override suspend fun resolveTrack(
        track: Track,
        preferredQuality: AudioQuality
    ): AppResult<StreamSource.RemoteUrl> {
        val safeVideoId = track.videoId?.let(::extractYouTubeVideoId)
        val knownWatchUrl = safeVideoId?.let { "https://www.youtube.com/watch?v=$it" }
            ?: videoUrlLookup?.invoke(track)?.takeIf { NetworkSecurityGuard.validateHttpUri(it, allowPrivateHosts = false) != null }
        val resolvedVideoId = safeVideoId
            ?: knownWatchUrl?.let(::extractYouTubeVideoId)
        val target = knownWatchUrl ?: "ytsearch1:${buildYouTubeSearchQuery(track)}"
        return executeYtDlpUrlLookup(target, resolvedVideoId, preferredQuality)
    }

    /**
     * Resolves a direct M4A stream URL from a YouTube URL or video ID via `yt-dlp.exe`.
     */
    override suspend fun resolveDirectUrl(
        videoUrlOrId: String,
        preferredQuality: AudioQuality
    ): AppResult<StreamSource.RemoteUrl> {
        val videoId = extractYouTubeVideoId(videoUrlOrId)
            ?: return AppResult.Failure(DomainError.Validation("Invalid YouTube URL or ID: $videoUrlOrId"))
        return executeYtDlpUrlLookup("https://www.youtube.com/watch?v=$videoId", videoId, preferredQuality)
    }

    /**
     * Queries flat JSON metadata lines via `yt-dlp.exe --flat-playlist --dump-json` as a preview fallback on Desktop.
     * Validates that [youtubeUrl] is an HTTP(S) URL and passes `--` before the target to block option injection.
     */
    suspend fun previewPlaylistOrVideo(youtubeUrl: String): AppResult<List<Track>> = withContext(ioDispatcher) {
        val trimmedUrl = youtubeUrl.trim()
        if (NetworkSecurityGuard.validateHttpUri(trimmedUrl, allowPrivateHosts = false) == null) {
            return@withContext AppResult.Failure(DomainError.Validation("Invalid YouTube URL: $youtubeUrl"))
        }
        val executable = findYtDlpExecutable()
            ?: return@withContext AppResult.Failure(DomainError.ProcessFailure("yt-dlp.exe not found on Desktop"))

        val command = listOf(
            executable,
            "--flat-playlist",
            "--dump-json",
            "--no-warnings",
            "--",
            trimmedUrl
        )
        when (val result = runProcess(command, timeoutSeconds)) {
            is ProcessOutcome.Success -> {
                val tracks = result.stdout.lineSequence()
                    .map { it.trim() }
                    .filter { it.startsWith("{") }
                    .mapNotNull { line ->
                        runCatching { json.decodeFromString<YtDlpDumpItemDto>(line) }.getOrNull()
                    }
                    .mapNotNull { item ->
                        val validId = item.id?.let(::extractYouTubeVideoId) ?: return@mapNotNull null
                        val title = item.title?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                        Track(
                            id = "yt_$validId",
                            title = title,
                            artist = item.channel ?: item.uploader ?: "YouTube",
                            coverUrl = item.thumbnail.orEmpty(),
                            durationSeconds = item.duration?.toInt()?.coerceAtLeast(0) ?: 0,
                            videoId = validId
                        )
                    }
                    .toList()
                if (tracks.isEmpty()) {
                    AppResult.Failure(DomainError.StreamNotFound("yt-dlp returned no metadata for $youtubeUrl"))
                } else {
                    AppResult.Success(tracks)
                }
            }
            is ProcessOutcome.Failure -> AppResult.Failure(result.error)
        }
    }

    /**
     * Executes `yt-dlp.exe` to extract a direct audio stream URL for [target] and resolves its metadata.
     * Enforces [timeoutSeconds], `--` option termination, control-character rejection, and compact M4A preference.
     */
    private suspend fun executeYtDlpUrlLookup(
        target: String,
        videoId: String?,
        preferredQuality: AudioQuality
    ): AppResult<StreamSource.RemoteUrl> = withContext(ioDispatcher) {
        val cleanTarget = target.trim()
        val hasControlChars = cleanTarget.any { it == '\r' || it == '\n' || it == '\u0000' }
        if (hasControlChars ||
            cleanTarget.startsWith("-") ||
            (!cleanTarget.startsWith("ytsearch1:") &&
                NetworkSecurityGuard.validateHttpUri(cleanTarget, allowPrivateHosts = false) == null)
        ) {
            return@withContext AppResult.Failure(DomainError.Validation("Invalid stream target: $target"))
        }
        val executable = findYtDlpExecutable()
            ?: return@withContext AppResult.Failure(DomainError.ProcessFailure("yt-dlp.exe not found"))

        val command = listOf(
            executable,
            "--no-playlist",
            "--no-warnings",
            "-f",
            "bestaudio[ext=m4a]/140/bestaudio/18/best",
            "-g",
            "--",
            cleanTarget
        )
        when (val outcome = runProcess(command, timeoutSeconds)) {
            is ProcessOutcome.Success -> {
                val resolvedUrl = outcome.stdout.lineSequence()
                    .map { it.trim() }
                    .firstNotNullOfOrNull { line ->
                        NetworkSecurityGuard.validateHttpUri(line, allowPrivateHosts = false)?.toString()
                    }
                if (resolvedUrl == null) {
                    AppResult.Failure(DomainError.StreamNotFound("yt-dlp returned no safe playable URL"))
                } else {
                    AppResult.Success(
                        StreamSource.RemoteUrl(
                            url = resolvedUrl,
                            mimeType = "audio/mp4",
                            videoId = videoId,
                            quality = preferredQuality,
                            resolvedAtMs = clockMs()
                        )
                    )
                }
            }
            is ProcessOutcome.Failure -> AppResult.Failure(outcome.error)
        }
    }

    /**
     * Executes [command] with cooperative coroutine cancellation, bounded stdout/stderr drains, and forced termination on timeout.
     */
    private suspend fun runProcess(command: List<String>, waitSeconds: Long): ProcessOutcome {
        var process: Process? = null
        return try {
            process = ProcessBuilder(command)
                .redirectErrorStream(false)
                .start()

            var stdoutText = ""
            var stderrText = ""
            val outThread = Thread {
                stdoutText = readBoundedStream(process.inputStream)
            }.apply { isDaemon = true; start() }
            val errThread = Thread {
                stderrText = readBoundedStream(process.errorStream)
            }.apply { isDaemon = true; start() }

            val deadlineMs = System.currentTimeMillis() + waitSeconds * 1_000L
            while (process.isAlive) {
                if (System.currentTimeMillis() >= deadlineMs) {
                    terminateAndDrain(process, outThread, errThread)
                    return ProcessOutcome.Failure(
                        DomainError.ProcessFailure("yt-dlp timed out after ${waitSeconds}s")
                    )
                }
                delay(50L)
            }

            outThread.join(1_000L)
            errThread.join(1_000L)
            val exitCode = process.exitValue()
            if (exitCode != 0) {
                ProcessOutcome.Failure(
                    DomainError.ProcessFailure(
                        stderrText.trim().ifEmpty { "yt-dlp exited with code $exitCode" },
                        exitCode = exitCode
                    )
                )
            } else {
                ProcessOutcome.Success(stdoutText)
            }
        } catch (cancel: CancellationException) {
            process?.destroyForcibly()
            process?.let { runCatching { it.waitFor(2L, TimeUnit.SECONDS) } }
            throw cancel
        } catch (error: Exception) {
            process?.destroyForcibly()
            ProcessOutcome.Failure(
                DomainError.ProcessFailure(error.message ?: "Failed to execute yt-dlp")
            )
        } finally {
            if (process?.isAlive == true) {
                process.destroyForcibly()
            }
        }
    }

    /**
     * Forcibly terminates [process], awaits handle release briefly, and joins stdout/stderr drain threads.
     */
    private fun terminateAndDrain(process: Process, outThread: Thread, errThread: Thread) {
        process.destroyForcibly()
        runCatching { process.waitFor(2L, TimeUnit.SECONDS) }
        runCatching { process.inputStream.close() }
        runCatching { process.errorStream.close() }
        runCatching { outThread.join(500L) }
        runCatching { errThread.join(500L) }
    }

    /**
     * Reads [stream] up to [MAX_PROCESS_OUTPUT_BYTES] UTF-8 bytes so runaway subprocess output cannot exhaust memory.
     */
    private fun readBoundedStream(stream: InputStream): String {
        val out = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(8_192)
        var total = 0
        return runCatching {
            stream.use { input ->
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    if (total < MAX_PROCESS_OUTPUT_BYTES) {
                        val toWrite = minOf(read, MAX_PROCESS_OUTPUT_BYTES - total)
                        out.write(buffer, 0, toWrite)
                        total += toWrite
                    }
                }
            }
            out.toByteArray().decodeToString()
        }.getOrDefault("")
    }

    /** Resolves `yt-dlp.exe` prioritizing managed user tools, bundled resources, dev resources, and PATH (no bare CWD probing). */
    fun findYtDlpExecutable(): String? {
        val candidates = buildList {
            if (!managedToolsDir.isNullOrBlank()) {
                add(File(managedToolsDir, "yt-dlp.exe"))
                add(File(managedToolsDir, "yt-dlp"))
            }
            System.getenv("LOCALAPPDATA")?.takeIf { it.isNotBlank() }?.let { localAppData ->
                add(File(localAppData, "IVIDSMusic/tools/yt-dlp.exe"))
            }
            if (!bundledToolsDir.isNullOrBlank()) {
                add(File(bundledToolsDir, "yt-dlp.exe"))
                add(File(bundledToolsDir, "yt-dlp"))
            }
            val appResourcesDir = System.getProperty("compose.application.resources.dir")
            if (!appResourcesDir.isNullOrBlank()) {
                add(File(appResourcesDir, "yt-dlp.exe"))
            }
            val userDir = System.getProperty("user.dir")
            if (!userDir.isNullOrBlank()) {
                val current = File(userDir)
                add(File(current, "resources/windows/yt-dlp.exe"))
                add(File(current, "composeApp/resources/windows/yt-dlp.exe"))
                current.parentFile?.let { parent ->
                    add(File(parent, "composeApp/resources/windows/yt-dlp.exe"))
                }
            }
        }
        val direct = candidates.firstOrNull { it.exists() && it.isFile }
        if (direct != null) return direct.absolutePath

        val pathEnv = System.getenv("PATH").orEmpty()
        val pathSeparator = File.pathSeparatorChar
        for (dir in pathEnv.split(pathSeparator)) {
            if (dir.isBlank()) continue
            val exe = File(dir.trim(), "yt-dlp.exe")
            if (exe.exists() && exe.isFile) return exe.absolutePath
            val unixBin = File(dir.trim(), "yt-dlp")
            if (unixBin.exists() && unixBin.isFile) return unixBin.absolutePath
        }
        return null
    }

    private sealed interface ProcessOutcome {
        data class Success(val stdout: String) : ProcessOutcome
        data class Failure(val error: DomainError) : ProcessOutcome
    }

    @Serializable
    private data class YtDlpDumpItemDto(
        val id: String? = null,
        val title: String? = null,
        val channel: String? = null,
        val uploader: String? = null,
        val duration: Double? = null,
        val thumbnail: String? = null
    )

    companion object {
        const val DEFAULT_TIMEOUT_SECONDS = 10L
        private const val MAX_PROCESS_OUTPUT_BYTES = 8 * 1024 * 1024
    }
}

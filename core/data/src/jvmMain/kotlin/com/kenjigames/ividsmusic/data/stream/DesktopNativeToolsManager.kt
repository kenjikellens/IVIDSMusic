package com.kenjigames.ividsmusic.data.stream

import com.kenjigames.ividsmusic.data.local.AppStorageDirectories
import com.kenjigames.ividsmusic.data.local.DataStorePreferencesRepository
import com.kenjigames.ividsmusic.domain.model.UpdateMode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import java.util.zip.ZipInputStream

/**
 * Manages user-writable `yt-dlp.exe` updates (weekly check with SHA-256 verification) and portable
 * `ffmpeg.exe` provisioning on Windows under `%LOCALAPPDATA%\IVIDSMusic\tools\`.
 */
class DesktopNativeToolsManager(
    private val directories: AppStorageDirectories,
    private val preferencesRepository: DataStorePreferencesRepository,
    private val okHttpClient: OkHttpClient,
    private val json: Json,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val clockMs: () -> Long = { System.currentTimeMillis() },
) {

    private val noRedirectClient: OkHttpClient = okHttpClient.newBuilder()
        .followRedirects(false)
        .followSslRedirects(false)
        .build()

    /**
     * Resolves and ensures existence of the user-writable desktop tools folder (`.../IVIDSMusic/tools`).
     * Uses the parent of [AppStorageDirectories.filesDir] so cache clears never delete managed executables.
     */
    fun resolveManagedToolsDir(): File {
        val dataParent = File(directories.filesDir).parentFile ?: File(directories.filesDir)
        return File(dataParent, "tools").apply { mkdirs() }
    }

    /**
     * Returns the path to the managed user-writable `yt-dlp.exe` if present and non-empty, or `null`.
     */
    fun findManagedYtDlp(): String? =
        File(resolveManagedToolsDir(), "yt-dlp.exe")
            .takeIf { it.isFile && it.length() > MIN_EXECUTABLE_BYTES }
            ?.absolutePath

    /**
     * Returns the path to the managed user-writable `ffmpeg.exe` if present and non-empty, or `null`.
     */
    fun findManagedFfmpeg(): String? =
        File(resolveManagedToolsDir(), "ffmpeg.exe")
            .takeIf { it.isFile && it.length() > MIN_EXECUTABLE_BYTES }
            ?.absolutePath

    /**
     * Performs silent background tool readiness checks: provisions portable `ffmpeg.exe` when completely absent
     * and checks weekly for newer `yt-dlp.exe` releases unless [UpdateMode.OFF] is active.
     */
    suspend fun ensureToolsReady(
        ytDlpCurrentPath: String?,
        ffmpegCurrentPath: String?,
    ) = withContext(ioDispatcher) {
        val toolsDir = resolveManagedToolsDir()
        if (ffmpegCurrentPath.isNullOrBlank() && findManagedFfmpeg() == null) {
            runCatching { provisionPortableFfmpeg(toolsDir) }
        }
        val ytDlpMissing = ytDlpCurrentPath.isNullOrBlank() && findManagedYtDlp() == null
        val prefs = preferencesRepository.preferences.first()
        if (!ytDlpMissing && prefs.updateMode == UpdateMode.OFF) return@withContext
        val now = clockMs()
        val lastCheck = preferencesRepository.getLastYtDlpCheckMs()
        if (!ytDlpMissing && now - lastCheck < YTDLP_CHECK_INTERVAL_MS) {
            return@withContext
        }
        val checkSucceeded = runCatching { checkAndUpdateYtDlp(toolsDir, ytDlpCurrentPath) }.getOrDefault(false)
        if (checkSucceeded) {
            preferencesRepository.setLastYtDlpCheckMs(now)
        }
    }

    /**
     * Queries GitHub's latest `yt-dlp` release, verifies `SHA2-256SUMS`, and atomically promotes `yt-dlp.exe`.
     * Returns `true` only when the remote check succeeded (up to date or verified download), `false` on error.
     */
    private suspend fun checkAndUpdateYtDlp(toolsDir: File, currentPath: String?): Boolean {
        val currentVersion = currentPath?.let(::readToolVersionLine).orEmpty()
        val releaseJson = executeValidatedGetText(YTDLP_LATEST_RELEASE_API) ?: return false
        val release = runCatching { json.decodeFromString<GitHubReleaseDto>(releaseJson) }.getOrNull() ?: return false
        val latestTag = release.tag_name.trim()
        if (latestTag.isEmpty()) return false
        if (latestTag == currentVersion) return true

        val assetUrl = release.assets
            .firstOrNull { it.name.equals("yt-dlp.exe", ignoreCase = true) }
            ?.browser_download_url ?: return false
        val checksumUrl = release.assets
            .firstOrNull { it.name.equals("SHA2-256SUMS", ignoreCase = true) }
            ?.browser_download_url ?: return false

        if (NetworkSecurityGuard.validateHttpsUri(assetUrl, GITHUB_ALLOWED_HOSTS) == null ||
            NetworkSecurityGuard.validateHttpsUri(checksumUrl, GITHUB_ALLOWED_HOSTS) == null
        ) {
            return false
        }

        val sumsText = executeValidatedGetText(checksumUrl) ?: return false
        val expectedSha256 = parseSha256SumForAsset(sumsText, "yt-dlp.exe") ?: return false

        val targetExe = File(toolsDir, "yt-dlp.exe")
        val partExe = File(toolsDir, "yt-dlp.exe.part")
        return if (downloadToFile(assetUrl, partExe) &&
            partExe.length() > MIN_EXECUTABLE_BYTES &&
            verifySha256(partExe, expectedSha256)
        ) {
            moveAtomically(partExe, targetExe)
            true
        } else {
            partExe.delete()
            false
        }
    }

    /**
     * Parses a standard `SHA2-256SUMS` manifest line for [assetName] and returns the lowercase 64-char hex digest.
     */
    internal fun parseSha256SumForAsset(sumsText: String, assetName: String): String? {
        for (line in sumsText.lineSequence()) {
            val parts = line.trim().split(Regex("\\s+"), limit = 2)
            if (parts.size != 2) continue
            val hash = parts[0].trim().lowercase()
            val fileName = parts[1].trim().removePrefix("*").substringAfterLast('/')
            if (fileName.equals(assetName, ignoreCase = true) && SHA256_HEX_REGEX.matches(hash)) {
                return hash
            }
        }
        return null
    }

    /**
     * Computes SHA-256 of [file] and returns `true` only when it matches [expectedHex] (case-insensitive).
     */
    internal fun verifySha256(file: File, expectedHex: String): Boolean {
        if (!file.isFile || !SHA256_HEX_REGEX.matches(expectedHex)) return false
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(16_384)
        file.inputStream().use { input ->
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        val actual = digest.digest().joinToString("") { "%02x".format(it) }
        return actual.equals(expectedHex, ignoreCase = true)
    }

    /**
     * Downloads an official portable Windows `ffmpeg.exe` archive and safely extracts only `ffmpeg.exe`.
     */
    private suspend fun provisionPortableFfmpeg(toolsDir: File) {
        if (NetworkSecurityGuard.validateHttpsUri(PORTABLE_FFMPEG_ZIP_URL, GITHUB_ALLOWED_HOSTS) == null) return
        val zipPart = File(toolsDir, "ffmpeg-portable.zip.part")
        val exeTarget = File(toolsDir, "ffmpeg.exe")
        try {
            if (!downloadToFile(PORTABLE_FFMPEG_ZIP_URL, zipPart)) return
            val extracted = extractFfmpegFromZip(zipPart, exeTarget)
            if (!extracted && exeTarget.exists() && exeTarget.length() < MIN_EXECUTABLE_BYTES) {
                exeTarget.delete()
            }
        } finally {
            if (zipPart.exists()) zipPart.delete()
        }
    }

    /**
     * Extracts exclusively the single `ffmpeg.exe` binary from [zipFile] into [destExecutable] without Zip Slip
     * or zip-bomb risk, enforcing [MAX_TOOL_DOWNLOAD_BYTES] uncompressed output cap.
     */
    internal fun extractFfmpegFromZip(zipFile: File, destExecutable: File): Boolean {
        if (!zipFile.exists() || !zipFile.isFile) return false
        val stagingFile = File(destExecutable.parentFile, "${destExecutable.name}.part")
        if (stagingFile.exists()) stagingFile.delete()
        try {
            ZipInputStream(zipFile.inputStream().buffered()).use { zis ->
                while (true) {
                    val entry = zis.nextEntry ?: break
                    val entryName = entry.name.replace('\\', '/')
                    if (!entry.isDirectory &&
                        !entryName.contains("..") &&
                        (entryName.equals("ffmpeg.exe", ignoreCase = true) ||
                            entryName.endsWith("/ffmpeg.exe", ignoreCase = true))
                    ) {
                        var extractedBytes = 0L
                        FileOutputStream(stagingFile, false).use { out ->
                            val buffer = ByteArray(16_384)
                            while (true) {
                                val read = zis.read(buffer)
                                if (read < 0) break
                                extractedBytes += read
                                if (extractedBytes > MAX_TOOL_DOWNLOAD_BYTES) {
                                    throw IllegalStateException("Extracted ffmpeg.exe exceeds maximum size")
                                }
                                out.write(buffer, 0, read)
                            }
                            out.flush()
                        }
                        if (stagingFile.exists() && stagingFile.length() > 0L) {
                            moveAtomically(stagingFile, destExecutable)
                            return true
                        }
                    }
                    zis.closeEntry()
                }
            }
            return false
        } catch (cancel: CancellationException) {
            stagingFile.delete()
            throw cancel
        } catch (_: Exception) {
            stagingFile.delete()
            return false
        }
    }

    /**
     * Downloads a UTF-8 API/checksum response body capped strictly to [MAX_API_RESPONSE_BYTES] even for chunked encoding.
     */
    private fun executeValidatedGetText(url: String): String? {
        return executeValidatedRequest(url) { resp ->
            val body = resp.body ?: return@executeValidatedRequest null
            val declaredLen = body.contentLength()
            if (declaredLen > MAX_API_RESPONSE_BYTES) return@executeValidatedRequest null
            val buffer = ByteArray(16_384)
            val out = ByteArrayOutputStream()
            var total = 0L
            body.byteStream().use { input ->
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    total += read
                    if (total > MAX_API_RESPONSE_BYTES) return@executeValidatedRequest null
                    out.write(buffer, 0, read)
                }
            }
            out.toByteArray().decodeToString()
        }
    }

    private fun downloadToFile(url: String, destination: File): Boolean {
        destination.parentFile?.mkdirs()
        return executeValidatedRequest(url) { resp ->
            val body = resp.body ?: return@executeValidatedRequest false
            val declaredLength = body.contentLength()
            if (declaredLength > MAX_TOOL_DOWNLOAD_BYTES) return@executeValidatedRequest false
            var totalRead = 0L
            val buffer = ByteArray(16_384)
            body.byteStream().use { input ->
                FileOutputStream(destination, false).use { out ->
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        totalRead += read
                        if (totalRead > MAX_TOOL_DOWNLOAD_BYTES) {
                            return@executeValidatedRequest false
                        }
                        out.write(buffer, 0, read)
                    }
                    out.flush()
                }
            }
            true
        } ?: run {
            destination.delete()
            false
        }
    }

    /**
     * Executes an HTTPS `GET` pinned to [GITHUB_ALLOWED_HOSTS] and validates every redirect hop against SSRF.
     */
    private inline fun <T> executeValidatedRequest(
        startUrl: String,
        crossinline handler: (okhttp3.Response) -> T?
    ): T? {
        var currentUrl = startUrl
        repeat(MAX_REDIRECTS + 1) { hop ->
            if (NetworkSecurityGuard.validateHttpsUri(currentUrl, GITHUB_ALLOWED_HOSTS) == null) return null
            val req = Request.Builder()
                .url(currentUrl)
                .header("User-Agent", "IVIDSMusic-Desktop")
                .build()
            noRedirectClient.newCall(req).execute().use { resp ->
                if (resp.code in REDIRECT_CODES && hop < MAX_REDIRECTS) {
                    val loc = resp.header("Location") ?: return null
                    val next = NetworkSecurityGuard.validateRedirectTarget(currentUrl, loc) ?: return null
                    if (NetworkSecurityGuard.validateHttpsUri(next.toString(), GITHUB_ALLOWED_HOSTS) == null) {
                        return null
                    }
                    currentUrl = next.toString()
                    return@repeat
                }
                if (!resp.isSuccessful) return null
                return handler(resp)
            }
        }
        return null
    }

    /**
     * Runs `--version` on [executablePath] with a 4-second timeout and reads the first output line safely.
     * Ensures streams are closed and any hanging child process is forcibly terminated in `finally`.
     */
    private fun readToolVersionLine(executablePath: String): String? {
        val file = File(executablePath)
        if (!file.isFile) return null
        var proc: Process? = null
        return runCatching {
            proc = ProcessBuilder(executablePath, "--version")
                .redirectErrorStream(true)
                .start()
            val activeProc = proc!!
            val finished = activeProc.waitFor(4L, TimeUnit.SECONDS)
            if (!finished) {
                activeProc.destroyForcibly()
                return@runCatching null
            }
            activeProc.inputStream.bufferedReader().use { it.readLine()?.trim() }
        }.also {
            if (proc?.isAlive == true) {
                proc?.destroyForcibly()
            }
        }.getOrNull()
    }

    private fun moveAtomically(src: File, dst: File) {
        dst.parentFile?.mkdirs()
        try {
            Files.move(src.toPath(), dst.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
        } catch (_: Exception) {
            Files.move(src.toPath(), dst.toPath(), StandardCopyOption.REPLACE_EXISTING)
        }
    }

    @Serializable
    private data class GitHubReleaseDto(
        val tag_name: String = "",
        val assets: List<GitHubAssetDto> = emptyList(),
    )

    @Serializable
    private data class GitHubAssetDto(
        val name: String = "",
        val browser_download_url: String = "",
    )

    companion object {
        private const val YTDLP_LATEST_RELEASE_API = "https://api.github.com/repos/yt-dlp/yt-dlp/releases/latest"
        private const val PORTABLE_FFMPEG_ZIP_URL =
            "https://github.com/BtbN/FFmpeg-Builds/releases/download/latest/ffmpeg-master-latest-win64-gpl.zip"
        private const val YTDLP_CHECK_INTERVAL_MS = 7L * 24L * 60L * 60L * 1_000L
        private const val MIN_EXECUTABLE_BYTES = 100_000L
        private const val MAX_TOOL_DOWNLOAD_BYTES = 160L * 1024L * 1024L
        private const val MAX_API_RESPONSE_BYTES = 2L * 1024L * 1024L
        private const val MAX_REDIRECTS = 5
        private val REDIRECT_CODES = setOf(301, 302, 303, 307, 308)
        private val SHA256_HEX_REGEX = Regex("^[a-f0-9]{64}$")
        private val GITHUB_ALLOWED_HOSTS = setOf(
            "api.github.com",
            "github.com",
            "objects.githubusercontent.com",
            "release-assets.githubusercontent.com",
            "codeload.github.com"
        )
    }
}

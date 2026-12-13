package com.kenjigames.ividsmusic.platform

import com.kenjigames.ividsmusic.domain.model.UpdateMode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.awt.Desktop
import java.io.File
import java.net.HttpURLConnection
import java.net.URI
import javax.swing.JFileChooser
import javax.swing.SwingUtilities
import javax.swing.filechooser.FileNameExtensionFilter

/**
 * Windows Desktop implementation of [PlatformBridge] providing Swing directory selection and
 * system browser launching.
 */
actual class PlatformBridge {

    actual val isDesktop: Boolean = true
    actual val isTvDevice: Boolean = false
    actual val appVersion: String =
        System.getProperty("jpackage.app-version")?.takeIf { it.isNotBlank() } ?: "0.3.1"
    actual val buildEpochMs: Long =
        System.getProperty("ivids.build.epoch")?.toLongOrNull() ?: Long.MAX_VALUE

    /**
     * Opens a Swing folder chooser dialog on the Event Dispatch Thread and invokes [onPicked] with
     * the chosen directory path or null if cancelled.
     */
    actual fun pickDirectory(currentPath: String?, onPicked: (String?) -> Unit) {
        SwingUtilities.invokeLater {
            val selected = runCatching {
                val chooser = JFileChooser(currentPath?.let(::File)).apply {
                    fileSelectionMode = JFileChooser.DIRECTORIES_ONLY
                    isAcceptAllFileFilterUsed = false
                    dialogTitle = "Select Download Folder"
                }
                if (chooser.showOpenDialog(null) == JFileChooser.APPROVE_OPTION) {
                    chooser.selectedFile?.absolutePath
                } else {
                    null
                }
            }.getOrNull()
            onPicked(selected)
        }
    }

    /**
     * Opens a Swing save dialog for [suggestedName].[extension], writes UTF-8 [content], and invokes
     * [onResult] with the saved path or `null` if cancelled or failed.
     */
    actual fun saveTextFile(
        suggestedName: String,
        extension: String,
        content: String,
        onResult: (String?) -> Unit
    ) {
        SwingUtilities.invokeLater {
            val savedPath = runCatching {
                val cleanExt = extension.trimStart('.').lowercase()
                val chooser = JFileChooser().apply {
                    dialogTitle = "Save Backup"
                    selectedFile = File("${suggestedName.ifBlank { "ivids_backup" }}.$cleanExt")
                    fileFilter = FileNameExtensionFilter("${cleanExt.uppercase()} files", cleanExt)
                }
                if (chooser.showSaveDialog(null) == JFileChooser.APPROVE_OPTION) {
                    var target = chooser.selectedFile ?: return@runCatching null
                    if (!target.name.lowercase().endsWith(".$cleanExt")) {
                        target = File(target.parentFile, "${target.name}.$cleanExt")
                    }
                    target.writeText(content, Charsets.UTF_8)
                    target.absolutePath
                } else {
                    null
                }
            }.getOrNull()
            onResult(savedPath)
        }
    }

    /**
     * Opens a Swing file picker filtered to [extension] and invokes [onContent] with the UTF-8 contents.
     */
    actual fun openTextFile(extension: String, onContent: (String?) -> Unit) {
        SwingUtilities.invokeLater {
            val text = runCatching {
                val cleanExt = extension.trimStart('.').lowercase()
                val chooser = JFileChooser().apply {
                    fileSelectionMode = JFileChooser.FILES_ONLY
                    dialogTitle = "Open Backup"
                    fileFilter = FileNameExtensionFilter("${cleanExt.uppercase()} files", cleanExt)
                }
                if (chooser.showOpenDialog(null) == JFileChooser.APPROVE_OPTION) {
                    chooser.selectedFile?.takeIf { it.isFile }?.readText(Charsets.UTF_8)
                } else {
                    null
                }
            }.getOrNull()
            onContent(text)
        }
    }

    /**
     * Opens a Swing image chooser, copies the selected image into `.ividsmusic`, and invokes [onPicked].
     */
    actual fun pickImageFile(onPicked: (String?) -> Unit) {
        SwingUtilities.invokeLater {
            val selected = runCatching {
                val chooser = JFileChooser().apply {
                    fileSelectionMode = JFileChooser.FILES_ONLY
                    isAcceptAllFileFilterUsed = false
                    fileFilter = FileNameExtensionFilter("Images (PNG, JPG, WEBP)", "png", "jpg", "jpeg", "webp")
                    dialogTitle = "Select Profile Image"
                }
                if (chooser.showOpenDialog(null) == JFileChooser.APPROVE_OPTION) {
                    val source = chooser.selectedFile ?: return@runCatching null
                    val ext = source.extension.lowercase().takeIf { it in setOf("png", "jpg", "jpeg", "webp") } ?: "jpg"
                    val dir = File(System.getProperty("user.home"), ".ividsmusic").apply { mkdirs() }
                    dir.listFiles { _, name -> name.startsWith("profile_avatar_") }?.forEach { it.delete() }
                    val dest = File(dir, "profile_avatar_${System.currentTimeMillis()}.$ext")
                    source.copyTo(dest, overwrite = true)
                    dest.toURI().toString()
                } else {
                    null
                }
            }.getOrNull()
            onPicked(selected)
        }
    }

    /**
     * Opens a Swing save dialog for [suggestedName].[extension], writes UTF-8 [content], and invokes
     * [onResult] with the saved path or `null` if cancelled or failed.
     */
    actual fun saveTextFile(
        suggestedName: String,
        extension: String,
        content: String,
        onResult: (String?) -> Unit
    ) {
        SwingUtilities.invokeLater {
            val savedPath = runCatching {
                val cleanExt = extension.trimStart('.').lowercase()
                val chooser = JFileChooser().apply {
                    dialogTitle = "Save Backup"
                    selectedFile = File("${suggestedName.ifBlank { "ivids_backup" }}.$cleanExt")
                    fileFilter = FileNameExtensionFilter("${cleanExt.uppercase()} files", cleanExt)
                }
                if (chooser.showSaveDialog(null) == JFileChooser.APPROVE_OPTION) {
                    var target = chooser.selectedFile ?: return@runCatching null
                    if (!target.name.lowercase().endsWith(".$cleanExt")) {
                        target = File(target.parentFile, "${target.name}.$cleanExt")
                    }
                    target.writeText(content, Charsets.UTF_8)
                    target.absolutePath
                } else {
                    null
                }
            }.getOrNull()
            onResult(savedPath)
        }
    }

    /**
     * Opens a Swing file picker filtered to [extension] and invokes [onContent] with the UTF-8 contents.
     */
    actual fun openTextFile(extension: String, onContent: (String?) -> Unit) {
        SwingUtilities.invokeLater {
            val text = runCatching {
                val cleanExt = extension.trimStart('.').lowercase()
                val chooser = JFileChooser().apply {
                    fileSelectionMode = JFileChooser.FILES_ONLY
                    dialogTitle = "Open Backup"
                    fileFilter = FileNameExtensionFilter("${cleanExt.uppercase()} files", cleanExt)
                }
                if (chooser.showOpenDialog(null) == JFileChooser.APPROVE_OPTION) {
                    chooser.selectedFile?.takeIf { it.isFile }?.readText(Charsets.UTF_8)
                } else {
                    null
                }
            }.getOrNull()
            onContent(text)
        }
    }

    /**
     * Opens [url] in the host desktop browser after validating an `http://` or `https://` scheme.
     */
    actual fun openExternalUrl(url: String) {
        if (!isValidExternalHttpUrl(url)) return
        runCatching {
            if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)) {
                Desktop.getDesktop().browse(URI(url.trim()))
            }
        }
    }
}

/**
 * Desktop [AppUpdateChecker] querying GitHub Releases for Windows binaries or opening the
 * release download page.
 */
actual class AppUpdateChecker(
    private val platformBridge: PlatformBridge,
    private val json: Json = DefaultPlatformJson
) {
    private val _state = MutableStateFlow<AppUpdateState>(AppUpdateState.Idle)
    actual val state: StateFlow<AppUpdateState> = _state.asStateFlow()

    /**
     * Queries GitHub Releases API (and `main` `IVIDSMusic.exe` commits when [updateMode] is [UpdateMode.DEVELOPER])
     * to detect newer desktop builds cleanly.
     */
    actual suspend fun checkForUpdates(updateMode: UpdateMode) {
        _state.value = AppUpdateState.Checking("update_status_checking")
        withContext(Dispatchers.IO) {
            try {
                val releaseResult = fetchGithubText(GITHUB_RELEASE_URL)
                val latestRelease = when {
                    releaseResult == null -> null
                    releaseResult.statusCode == HttpURLConnection.HTTP_NOT_FOUND -> null
                    releaseResult.statusCode !in 200..299 -> {
                        if (updateMode != UpdateMode.DEVELOPER) {
                            _state.value = AppUpdateState.Error("HTTP ${releaseResult.statusCode}")
                            return@withContext
                        }
                        null
                    }
                    else -> {
                        val root = json.parseToJsonElement(releaseResult.body).jsonObject
                        parseLatestReleaseJson(root, FALLBACK_RELEASES_PAGE) { assets, htmlUrl ->
                            assets.firstNotNullOfOrNull { element ->
                                val obj = element.jsonObject
                                val name = obj["name"]?.jsonPrimitive?.content?.lowercase().orEmpty()
                                val url = obj["browser_download_url"]?.jsonPrimitive?.content
                                if ((name.endsWith(".exe") || name.endsWith(".zip")) && url != null && isValidTrustedUpdateUrl(url)) {
                                    url
                                } else {
                                    null
                                }
                            } ?: htmlUrl.takeIf(::isValidTrustedUpdateUrl)
                        }
                    }
                }

                val mainCommit = if (updateMode == UpdateMode.DEVELOPER) {
                    val commitResp = fetchGithubText(GITHUB_MAIN_EXE_COMMITS_URL)
                    if (commitResp != null && commitResp.statusCode in 200..299) {
                        parseMainBinaryCommitJson(json.parseToJsonElement(commitResp.body).jsonArray)
                    } else {
                        null
                    }
                } else {
                    null
                }

                _state.value = resolveUpdateDecision(
                    updateMode = updateMode,
                    appVersion = platformBridge.appVersion,
                    buildEpochMs = platformBridge.buildEpochMs,
                    latestRelease = latestRelease,
                    mainBinaryCommit = mainCommit,
                    mainRawDownloadUrl = GITHUB_MAIN_RAW_EXE_URL
                )
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (e: Exception) {
                _state.value = AppUpdateState.Error(e.message ?: "Update check failed")
            }
        }
    }

    /** Executes an HTTP GET against [url] on GitHub API and returns response status plus UTF-8 body. */
    private fun fetchGithubText(url: String): GithubHttpResponse? {
        var connection: HttpURLConnection? = null
        return try {
            connection = (URI.create(url).toURL().openConnection() as HttpURLConnection).apply {
                connectTimeout = 8_000
                readTimeout = 8_000
                setRequestProperty("Accept", "application/vnd.github.v3+json")
                setRequestProperty("User-Agent", "IVIDS-Music-Desktop")
            }
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val body = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            GithubHttpResponse(statusCode = code, body = body)
        } finally {
            connection?.disconnect()
        }
    }

    private data class GithubHttpResponse(val statusCode: Int, val body: String)

    /**
     * Opens the Windows executable download URL or release page in the default system browser after verifying
     * it points to an HTTPS trusted GitHub host.
     */
    actual suspend fun downloadAndInstallUpdate() {
        val current = _state.value as? AppUpdateState.Available ?: return
        if (!isValidTrustedUpdateUrl(current.downloadUrl)) {
            _state.value = AppUpdateState.Error("Untrusted update download URL")
            return
        }
        platformBridge.openExternalUrl(current.downloadUrl)
        _state.value = AppUpdateState.ReadyToInstall("update_opened_browser")
    }

    /**
     * Resets the update UI state back to [AppUpdateState.Idle].
     */
    actual fun dismiss() {
        _state.value = AppUpdateState.Idle
    }

    private companion object {
        const val GITHUB_RELEASE_URL =
            "https://api.github.com/repos/kenjikellens/IVIDSMusic/releases/latest"
        const val GITHUB_MAIN_EXE_COMMITS_URL =
            "https://api.github.com/repos/kenjikellens/IVIDSMusic/commits?path=IVIDSMusic.exe&sha=main&per_page=1"
        const val GITHUB_MAIN_RAW_EXE_URL =
            "https://raw.githubusercontent.com/kenjikellens/IVIDSMusic/main/IVIDSMusic.exe"
        const val FALLBACK_RELEASES_PAGE =
            "https://github.com/kenjikellens/IVIDSMusic/releases/latest"
    }
}

/**
 * Returns the desktop host's current local hour of day (`0..23`).
 */
actual fun currentLocalHour24(): Int = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)

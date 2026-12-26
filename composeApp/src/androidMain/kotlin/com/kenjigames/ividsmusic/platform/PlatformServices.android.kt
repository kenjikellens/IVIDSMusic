package com.kenjigames.ividsmusic.platform

import android.app.UiModeManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.kenjigames.ividsmusic.BuildConfig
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
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URI
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Android implementation of [PlatformBridge] using PackageManager Leanback detection and Action Intents.
 */
actual class PlatformBridge(private val context: Context) {

    actual val isDesktop: Boolean = false

    actual val isTvDevice: Boolean
        get() {
            val uiModeManager = context.getSystemService(Context.UI_MODE_SERVICE) as? UiModeManager
            val isTvUiMode = uiModeManager?.currentModeType == Configuration.UI_MODE_TYPE_TELEVISION
            return isTvUiMode || context.packageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK)
        }

    actual val appVersion: String
        get() = runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName
                ?: BuildConfig.VERSION_NAME
        }.getOrDefault(BuildConfig.VERSION_NAME)

    actual val buildEpochMs: Long
        get() = BuildConfig.BUILD_EPOCH_MS

    /**
     * Android stores offline files in app-scoped internal storage, so directory picking returns null.
     */
    actual fun pickDirectory(currentPath: String?, onPicked: (String?) -> Unit) {
        onPicked(null)
    }

    /**
     * Launches the registered Android photo picker via [MainActivity] when a document handler exists
     * on the device (avoiding crashes on TV ROMs without `DocumentsUI`) and invokes [onPicked].
     */
    actual fun pickImageFile(onPicked: (String?) -> Unit) {
        val probe = Intent(Intent.ACTION_GET_CONTENT).setType("image/*")
        if (!hasActivityForIntent(probe)) {
            onPicked(null)
            return
        }
        val launcher = imagePickerLauncher
        if (launcher != null) launcher(onPicked) else onPicked(null)
    }

    /** Returns `true` when at least one Android system Activity can handle [intent]. */
    private fun hasActivityForIntent(intent: Intent): Boolean =
        context.packageManager.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY) != null

    /**
     * Saves UTF-8 backup [content] to the app's external files backup folder on Android and invokes [onResult].
     */
    actual fun saveTextFile(
        suggestedName: String,
        extension: String,
        content: String,
        onResult: (String?) -> Unit
    ) {
        val path = runCatching {
            val cleanExt = extension.trimStart('.').lowercase()
            val dir = File(context.getExternalFilesDir(null) ?: context.filesDir, "backups").apply { mkdirs() }
            val target = File(dir, "${suggestedName.ifBlank { "ivids_backup" }}.$cleanExt")
            target.writeText(content, Charsets.UTF_8)
            target.absolutePath
        }.getOrNull()
        onResult(path)
    }

    /**
     * Reads the most recent backup file matching [extension] from the app's Android backup folder.
     */
    actual fun openTextFile(extension: String, onContent: (String?) -> Unit) {
        val text = runCatching {
            val cleanExt = extension.trimStart('.').lowercase()
            val dir = File(context.getExternalFilesDir(null) ?: context.filesDir, "backups")
            val latest = dir.listFiles { file ->
                file.isFile && file.name.lowercase().endsWith(".$cleanExt")
            }?.maxByOrNull { it.lastModified() }
            latest?.readText(Charsets.UTF_8)
        }.getOrNull()
        onContent(text)
    }

    companion object {
        private var imagePickerLauncher: (((String?) -> Unit) -> Unit)? = null

        /** Registers or clears the active Activity image-picker callback used by [pickImageFile]. */
        internal fun registerImagePicker(launcher: (((String?) -> Unit) -> Unit)?) {
            imagePickerLauncher = launcher
        }
    }

    /**
     * Opens [url] in an external Android browser activity after validating an `http://` or `https://` scheme.
     */
    actual fun openExternalUrl(url: String) {
        if (!isValidExternalHttpUrl(url)) return
        runCatching {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url.trim())).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }
    }
}

/**
 * Android OTA [AppUpdateChecker] querying GitHub Releases for Mobile or TV APKs and launching
 * the package installer via FileProvider.
 */
actual class AppUpdateChecker(
    private val context: Context,
    private val platformBridge: PlatformBridge,
    private val json: Json = DefaultPlatformJson
) {
    private val _state = MutableStateFlow<AppUpdateState>(AppUpdateState.Idle)
    private val isDownloading = AtomicBoolean(false)
    actual val state: StateFlow<AppUpdateState> = _state.asStateFlow()

    /**
     * Fetches the latest GitHub release tag (and `main` `IVIDSMusic.apk` commits in [UpdateMode.DEVELOPER])
     * and resolves flavor-matched APK updates against the installed build.
     */
    actual suspend fun checkForUpdates(updateMode: UpdateMode) {
        _state.value = AppUpdateState.Checking("update_status_checking")
        withContext(Dispatchers.IO) {
            try {
                val releaseResult = fetchGithubText(GITHUB_RELEASE_URL)
                val preferTv = platformBridge.isTvDevice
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
                        parseLatestReleaseJson(root, FALLBACK_RELEASES_PAGE) { assets, _ ->
                            var chosenUrl: String? = null
                            for (asset in assets) {
                                val obj = asset.jsonObject
                                val name = obj["name"]?.jsonPrimitive?.content?.lowercase().orEmpty()
                                val url = obj["browser_download_url"]?.jsonPrimitive?.content ?: continue
                                if (!name.endsWith(".apk") || !isValidTrustedUpdateUrl(url)) continue
                                chosenUrl = url
                                val isUniversal = name == "ividsmusic.apk" ||
                                    (!name.contains("tv") && !name.contains("mobile"))
                                val matchesFlavor = if (preferTv) name.contains("tv") else name.contains("mobile")
                                if (isUniversal || matchesFlavor) break
                            }
                            chosenUrl
                        }
                    }
                }

                val mainCommit = if (updateMode == UpdateMode.DEVELOPER) {
                    val commitResp = fetchGithubText(GITHUB_MAIN_APK_COMMITS_URL)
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
                    installedApkVersionCode = BuildConfig.VERSION_CODE,
                    mainRawDownloadUrl = GITHUB_MAIN_RAW_APK_URL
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
                setRequestProperty("User-Agent", "IVIDS-Music-Android")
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
     * Streams the selected APK asset into `cacheDir/updates` with single-flight protection, manual HTTPS
     * redirect validation, size bounds, and signing-certificate verification before launching the installer.
     */
    actual suspend fun downloadAndInstallUpdate() {
        val current = _state.value as? AppUpdateState.Available ?: return
        if (!isValidTrustedUpdateUrl(current.downloadUrl)) {
            _state.value = AppUpdateState.Error("Untrusted update download URL")
            return
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            !context.packageManager.canRequestPackageInstalls()
        ) {
            val permOpened = runCatching {
                val settingsIntent = Intent(
                    Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:${context.packageName}")
                ).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(settingsIntent)
                true
            }.getOrDefault(false)
            if (permOpened) {
                _state.value = AppUpdateState.ReadyToInstall("Allow unknown app installs, then tap Update")
                return
            }
        }
        if (!isDownloading.compareAndSet(false, true)) return

        withContext(Dispatchers.IO) {
            val updateDir = File(context.cacheDir, "updates").apply { mkdirs() }
            val apkFile = File(updateDir, "IVIDSMusic-update.apk")
            var connection: HttpURLConnection? = null
            try {
                _state.value = AppUpdateState.Downloading(0f)
                if (apkFile.exists()) apkFile.delete()
                connection = openValidatedUpdateConnection(current.downloadUrl.trim())
                if (connection == null) {
                    _state.value = AppUpdateState.Error("Blocked unsafe update redirect")
                    return@withContext
                }
                if (connection.responseCode !in 200..299) {
                    _state.value = AppUpdateState.Error("HTTP ${connection.responseCode}")
                    return@withContext
                }
                val declaredLen = connection.contentLengthLong
                if (declaredLen > MAX_UPDATE_APK_BYTES) {
                    _state.value = AppUpdateState.Error("Update package exceeds size limit")
                    return@withContext
                }
                val total = declaredLen.coerceAtLeast(1L)
                connection.inputStream.use { input ->
                    FileOutputStream(apkFile).use { output ->
                        val buffer = ByteArray(8192)
                        var downloaded = 0L
                        while (true) {
                            val read = input.read(buffer)
                            if (read <= 0) break
                            downloaded += read
                            if (downloaded > MAX_UPDATE_APK_BYTES) {
                                throw IllegalStateException("Update package exceeds size limit")
                            }
                            output.write(buffer, 0, read)
                            _state.value = AppUpdateState.Downloading(
                                (downloaded.toFloat() / total.toFloat()).coerceIn(0f, 1f)
                            )
                        }
                    }
                }
                if (!apkFile.exists() || apkFile.length() <= 0L) {
                    _state.value = AppUpdateState.Error("Downloaded update package is empty")
                    return@withContext
                }
                if (!verifyDownloadedApkSignature(apkFile)) {
                    apkFile.delete()
                    _state.value = AppUpdateState.Error("Update package signature verification failed")
                    return@withContext
                }
                val contentUri = FileProvider.getUriForFile(
                    context,
                    "${context.packageName}.fileprovider",
                    apkFile
                )
                val installIntent = Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(contentUri, "application/vnd.android.package-archive")
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(installIntent)
                _state.value = AppUpdateState.ReadyToInstall("Installer launched")
            } catch (cancel: CancellationException) {
                apkFile.delete()
                throw cancel
            } catch (e: Exception) {
                apkFile.delete()
                _state.value = AppUpdateState.Error(e.message ?: "Update download failed")
            } finally {
                connection?.disconnect()
                isDownloading.set(false)
            }
        }
    }

    /**
     * Follows up to 5 HTTPS redirects for [startUrl], validating each hop against trusted GitHub update hosts.
     */
    private fun openValidatedUpdateConnection(startUrl: String): HttpURLConnection? {
        var currentUrl = startUrl
        repeat(6) { hop ->
            if (!isValidTrustedUpdateUrl(currentUrl)) return null
            val conn = (URI.create(currentUrl).toURL().openConnection() as HttpURLConnection).apply {
                connectTimeout = 12_000
                readTimeout = 20_000
                instanceFollowRedirects = false
            }
            val code = conn.responseCode
            if (code in setOf(301, 302, 303, 307, 308) && hop < 5) {
                val location = conn.getHeaderField("Location")
                conn.disconnect()
                if (location.isNullOrBlank()) return null
                val resolved = runCatching { URI(currentUrl).resolve(location.trim()).toString() }.getOrNull()
                    ?: return null
                if (!isValidTrustedUpdateUrl(resolved)) return null
                currentUrl = resolved
                return@repeat
            }
            return conn
        }
        return null
    }

    /**
     * Verifies that [apkFile] matches this application's package name and signing certificate SHA-256 digest.
     */
    @Suppress("DEPRECATION")
    private fun verifyDownloadedApkSignature(apkFile: File): Boolean {
        return runCatching {
            val pm = context.packageManager
            val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                PackageManager.GET_SIGNING_CERTIFICATES
            } else {
                PackageManager.GET_SIGNATURES
            }
            val installedInfo = pm.getPackageInfo(context.packageName, flags)
            val archiveInfo = pm.getPackageArchiveInfo(apkFile.absolutePath, flags) ?: return false
            if (archiveInfo.packageName != context.packageName) return false

            val installedDigests = extractCertDigests(installedInfo)
            val archiveDigests = extractCertDigests(archiveInfo)
            installedDigests.isNotEmpty() && installedDigests.any { it in archiveDigests }
        }.getOrDefault(false)
    }

    @Suppress("DEPRECATION")
    private fun extractCertDigests(info: android.content.pm.PackageInfo): Set<String> {
        val signatures = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            info.signingInfo?.apkContentsSigners
        } else {
            info.signatures
        } ?: return emptySet()
        val digest = MessageDigest.getInstance("SHA-256")
        return signatures.map { sig ->
            digest.digest(sig.toByteArray()).joinToString("") { "%02x".format(it) }
        }.toSet()
    }

    /**
     * Resets the update UI state back to [AppUpdateState.Idle].
     */
    actual fun dismiss() {
        _state.value = AppUpdateState.Idle
    }

    private companion object {
        const val MAX_UPDATE_APK_BYTES = 150L * 1024L * 1024L
        const val GITHUB_RELEASE_URL =
            "https://api.github.com/repos/kenjikellens/IVIDSMusic/releases/latest"
        const val GITHUB_MAIN_APK_COMMITS_URL =
            "https://api.github.com/repos/kenjikellens/IVIDSMusic/commits?path=IVIDSMusic.apk&sha=main&per_page=1"
        const val GITHUB_MAIN_RAW_APK_URL =
            "https://raw.githubusercontent.com/kenjikellens/IVIDSMusic/main/IVIDSMusic.apk"
        const val FALLBACK_RELEASES_PAGE =
            "https://github.com/kenjikellens/IVIDSMusic/releases/latest"
    }
}

/**
 * Returns the Android device's current local hour of day (`0..23`).
 */
actual fun currentLocalHour24(): Int = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)

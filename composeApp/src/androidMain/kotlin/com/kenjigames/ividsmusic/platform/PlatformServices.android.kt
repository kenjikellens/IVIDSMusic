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
     * Launches the registered Android photo picker via [MainActivity] and invokes [onPicked] with a local URI.
     */
    actual fun pickImageFile(onPicked: (String?) -> Unit) {
        val launcher = imagePickerLauncher
        if (launcher != null) launcher(onPicked) else onPicked(null)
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
                                if (!name.endsWith(".apk")) continue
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
     * Streams the selected APK asset into `cacheDir/updates` and launches Android's package
     * installer intent through FileProvider after validating the HTTP(S) download URL.
     */
    actual suspend fun downloadAndInstallUpdate() {
        val current = _state.value as? AppUpdateState.Available ?: return
        if (!isValidExternalHttpUrl(current.downloadUrl)) {
            _state.value = AppUpdateState.Error("Invalid update download URL")
            return
        }
        withContext(Dispatchers.IO) {
            var connection: HttpURLConnection? = null
            try {
                _state.value = AppUpdateState.Downloading(0f)
                val updateDir = File(context.cacheDir, "updates").apply { mkdirs() }
                val apkFile = File(updateDir, "IVIDSMusic-update.apk")
                if (apkFile.exists()) apkFile.delete()
                connection = (URI.create(current.downloadUrl.trim()).toURL().openConnection() as HttpURLConnection).apply {
                    connectTimeout = 12_000
                    readTimeout = 20_000
                    instanceFollowRedirects = true
                }
                if (connection.responseCode !in 200..299) {
                    _state.value = AppUpdateState.Error("HTTP ${connection.responseCode}")
                    return@withContext
                }
                val total = connection.contentLengthLong.coerceAtLeast(1L)
                connection.inputStream.use { input ->
                    FileOutputStream(apkFile).use { output ->
                        val buffer = ByteArray(8192)
                        var downloaded = 0L
                        while (true) {
                            val read = input.read(buffer)
                            if (read <= 0) break
                            output.write(buffer, 0, read)
                            downloaded += read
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
                        return@withContext
                    }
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
                throw cancel
            } catch (e: Exception) {
                _state.value = AppUpdateState.Error(e.message ?: "Update download failed")
            } finally {
                connection?.disconnect()
            }
        }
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

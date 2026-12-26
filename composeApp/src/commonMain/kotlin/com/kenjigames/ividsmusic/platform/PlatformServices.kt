package com.kenjigames.ividsmusic.platform

import androidx.compose.runtime.Immutable
import com.kenjigames.ividsmusic.domain.model.UpdateMode
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** Shared lenient [Json] instance used as default parser by platform update checkers. */
internal val DefaultPlatformJson: Json = Json { ignoreUnknownKeys = true }

private const val DEV_BUILD_GRACE_MS = 120_000L

/** Parsed metadata for the latest official GitHub Release entry. */
internal data class LatestReleaseInfo(
    val tagName: String,
    val changelog: String,
    val htmlUrl: String,
    val publishedEpochMs: Long,
    val assetDownloadUrl: String?
)

/** Parsed metadata for the newest commit touching a compiled binary on GitHub `main`. */
internal data class MainBinaryCommitInfo(
    val fullSha: String,
    val shortSha: String,
    val commitEpochMs: Long,
    val message: String,
    val apkVersionCode: Int? = null
)

/**
 * Validates that [url] uses an `http://` or `https://` scheme without control characters or userinfo so
 * external browser intents cannot invoke local file or custom URI handlers.
 */
internal fun isValidExternalHttpUrl(url: String): Boolean {
    val trimmed = url.trim()
    if (trimmed.isEmpty() || trimmed.any { it.isWhitespace() || it.isISOControl() }) return false
    val lower = trimmed.lowercase()
    if (!lower.startsWith("https://") && !lower.startsWith("http://")) return false
    val authority = lower.substringAfter("://").substringBefore('/')
    return authority.isNotEmpty() && !authority.contains('@')
}

private val TRUSTED_UPDATE_HOSTS = setOf(
    "github.com",
    "api.github.com",
    "raw.githubusercontent.com",
    "objects.githubusercontent.com",
    "release-assets.githubusercontent.com"
)

/**
 * Validates that [url] is an `https://` URL pointing strictly to a trusted GitHub update host without userinfo.
 */
internal fun isValidTrustedUpdateUrl(url: String): Boolean {
    val trimmed = url.trim()
    if (!isValidExternalHttpUrl(trimmed) || !trimmed.lowercase().startsWith("https://")) return false
    val authority = trimmed.lowercase().substringAfter("https://").substringBefore('/').substringBefore('?')
    val host = authority.substringBefore(':').trimEnd('.')
    if (host.isEmpty()) return false
    return TRUSTED_UPDATE_HOSTS.any { allowed -> host == allowed || host.endsWith(".$allowed") }
}

/**
 * Compares dot-separated semantic version tags such as `0.2.5` and `v0.3.0`.
 */
internal fun isNewerVersion(current: String, latest: String): Boolean {
    val cParts = current.trim().removePrefix("v").split(".")
    val lParts = latest.trim().removePrefix("v").split(".")
    val maxLen = maxOf(cParts.size, lParts.size)
    for (i in 0 until maxLen) {
        val cVal = cParts.getOrNull(i)?.filter(Char::isDigit)?.toIntOrNull() ?: 0
        val lVal = lParts.getOrNull(i)?.filter(Char::isDigit)?.toIntOrNull() ?: 0
        if (lVal > cVal) return true
        if (cVal > lVal) return false
    }
    return false
}

/**
 * Parses an ISO-8601 UTC timestamp (`YYYY-MM-DDTHH:MM:SSZ` or fractional offset) into epoch milliseconds.
 */
internal fun parseIsoUtcEpochMs(raw: String?): Long? {
    val text = raw?.trim().orEmpty()
    val match = Regex("^(\\d{4})-(\\d{2})-(\\d{2})T(\\d{2}):(\\d{2}):(\\d{2})").find(text) ?: return null
    val year = match.groupValues[1].toIntOrNull() ?: return null
    val month = match.groupValues[2].toIntOrNull() ?: return null
    val day = match.groupValues[3].toIntOrNull() ?: return null
    val hour = match.groupValues[4].toIntOrNull() ?: return null
    val minute = match.groupValues[5].toIntOrNull() ?: return null
    val second = match.groupValues[6].toIntOrNull() ?: return null
    if (month !in 1..12 || day !in 1..31 || hour !in 0..23 || minute !in 0..59 || second !in 0..59) {
        return null
    }
    val days = daysFromCivilEpoch(year, month, day)
    return (((days * 24L + hour) * 60L + minute) * 60L + second) * 1_000L
}

private fun daysFromCivilEpoch(year: Int, month: Int, day: Int): Long {
    val y = year - if (month <= 2) 1 else 0
    val era = if (y >= 0) y / 400 else (y - 399) / 400
    val yoe = y - era * 400
    val m = month + if (month > 2) -3 else 9
    val doy = (153 * m + 2) / 5 + day - 1
    val doe = yoe * 365 + yoe / 4 - yoe / 100 + doy
    return era * 146_097L + doe - 719_468L
}

/**
 * Decides whether a Developer Mode `main` binary update, an official release update, or [AppUpdateState.UpToDate]
 * should be surfaced from GitHub release and commit metadata.
 */
internal fun resolveUpdateDecision(
    updateMode: UpdateMode,
    appVersion: String,
    buildEpochMs: Long,
    latestRelease: LatestReleaseInfo?,
    mainBinaryCommit: MainBinaryCommitInfo?,
    mainRawDownloadUrl: String,
    installedApkVersionCode: Int? = null
): AppUpdateState {
    if (updateMode == UpdateMode.DEVELOPER && mainBinaryCommit != null) {
        val newerThanLatestRelease = latestRelease == null ||
            mainBinaryCommit.commitEpochMs > latestRelease.publishedEpochMs
        val newerThanInstalledBuild = if (installedApkVersionCode != null && mainBinaryCommit.apkVersionCode != null) {
            mainBinaryCommit.apkVersionCode > installedApkVersionCode
        } else {
            buildEpochMs == Long.MIN_VALUE ||
                (buildEpochMs != Long.MAX_VALUE && mainBinaryCommit.commitEpochMs > buildEpochMs + DEV_BUILD_GRACE_MS)
        }
        if (newerThanLatestRelease && newerThanInstalledBuild) {
            return AppUpdateState.Available(
                version = "main (${mainBinaryCommit.shortSha})",
                changelog = mainBinaryCommit.message,
                downloadUrl = mainRawDownloadUrl,
                isDeveloperBuild = true,
                releaseReference = latestRelease?.tagName.orEmpty()
            )
        }
    }

    if (latestRelease != null &&
        isNewerVersion(appVersion, latestRelease.tagName) &&
        latestRelease.assetDownloadUrl != null
    ) {
        return AppUpdateState.Available(
            version = latestRelease.tagName,
            changelog = latestRelease.changelog,
            downloadUrl = latestRelease.assetDownloadUrl,
            isDeveloperBuild = false,
            releaseReference = latestRelease.tagName
        )
    }

    return AppUpdateState.UpToDate
}

/**
 * Extracts commit SHA, UTC timestamp, and first line message from a GitHub Commits list response.
 */
internal fun parseMainBinaryCommitJson(jsonArray: JsonArray): MainBinaryCommitInfo? {
    val first = jsonArray.firstOrNull() as? JsonObject ?: return null
    val fullSha = first["sha"]?.jsonPrimitive?.content?.trim().orEmpty()
    if (fullSha.isEmpty()) return null
    val commitObj = first["commit"]?.jsonObject ?: return null
    val dateStr = commitObj["committer"]?.jsonObject?.get("date")?.jsonPrimitive?.content
        ?: commitObj["author"]?.jsonObject?.get("date")?.jsonPrimitive?.content
    val epochMs = parseIsoUtcEpochMs(dateStr) ?: return null
    val message = commitObj["message"]?.jsonPrimitive?.content.orEmpty()
    val apkVersionCode = message.lineSequence()
        .firstOrNull { it.startsWith("APK-Version-Code:") }
        ?.substringAfter(':')?.trim()?.toIntOrNull()?.takeIf { it > 0 }
    return MainBinaryCommitInfo(
        fullSha = fullSha,
        shortSha = fullSha.take(7),
        commitEpochMs = epochMs,
        message = message.lineSequence().firstOrNull()?.trim().orEmpty(),
        apkVersionCode = apkVersionCode
    )
}

/**
 * Parses a GitHub Releases API JSON object into [LatestReleaseInfo] using [pickAssetUrl].
 */
internal fun parseLatestReleaseJson(
    root: JsonObject,
    fallbackHtmlUrl: String,
    pickAssetUrl: (JsonArray, String) -> String?
): LatestReleaseInfo {
    val tag = root["tag_name"]?.jsonPrimitive?.content.orEmpty()
    val changelog = root["body"]?.jsonPrimitive?.content.orEmpty()
    val htmlUrl = root["html_url"]?.jsonPrimitive?.content ?: fallbackHtmlUrl
    val publishedEpochMs = parseIsoUtcEpochMs(root["published_at"]?.jsonPrimitive?.content) ?: 0L
    val assets = root["assets"]?.jsonArray ?: JsonArray(emptyList())
    return LatestReleaseInfo(
        tagName = tag,
        changelog = changelog,
        htmlUrl = htmlUrl,
        publishedEpochMs = publishedEpochMs,
        assetDownloadUrl = pickAssetUrl(assets, htmlUrl)
    )
}

/**
 * Platform bridge exposing device form factor, version info, directory chooser, and external
 * browser launching cleanly to shared Compose ViewModels.
 */
expect class PlatformBridge {
    /** True when running on Windows/JVM Desktop rather than Android. */
    val isDesktop: Boolean

    /** True when running on Android TV Leanback hardware or TV flavor. */
    val isTvDevice: Boolean

    /** Current application semantic version string displayed in Settings and update checks. */
    val appVersion: String

    /** UTC compile/package timestamp of the running binary used by Developer Mode update checks. */
    val buildEpochMs: Long

    /** Opens a platform-native folder picker (Desktop) or returns null when unavailable. */
    fun pickDirectory(currentPath: String?, onPicked: (String?) -> Unit)

    /** Opens a platform-native image picker and returns a persistent local image URI or null. */
    fun pickImageFile(onPicked: (String?) -> Unit)

    /** Prompts or saves UTF-8 text [content] to a file named [suggestedName].[extension] and reports success. */
    fun saveTextFile(suggestedName: String, extension: String, content: String, onResult: (String?) -> Unit)

    /** Prompts or opens a UTF-8 text file matching [extension] and returns its text content or null. */
    fun openTextFile(extension: String, onContent: (String?) -> Unit)

    /** Opens [url] in the OS default web browser without crashing if no handler exists. */
    fun openExternalUrl(url: String)
}

/**
 * Represents the native self-update lifecycle across GitHub Releases and Developer `main` binary lookups.
 */
@Immutable
sealed interface AppUpdateState {
    /** No update check has been triggered or any active prompt was dismissed. */
    data object Idle : AppUpdateState
    /** Currently querying GitHub Releases API for newer release metadata. */
    data class Checking(val statusKey: String) : AppUpdateState
    /** Installed build matches or exceeds the latest published GitHub release. */
    data object UpToDate : AppUpdateState
    /** A newer release or `main` developer binary is available to download and install. */
    data class Available(
        val version: String,
        val changelog: String,
        val downloadUrl: String,
        val isDeveloperBuild: Boolean = false,
        val releaseReference: String = ""
    ) : AppUpdateState
    /** Streaming the update package onto local storage with normalized progress. */
    data class Downloading(val progress: Float) : AppUpdateState
    /** Package downloaded or installer launched cleanly (status key or diagnostic message). */
    data class ReadyToInstall(val message: String) : AppUpdateState
    /** Release check or package download failed with a diagnostic error message. */
    data class Error(val message: String) : AppUpdateState
}

/**
 * Platform self-updater checking GitHub Releases (or `main` branch binary commits in Developer Mode)
 * and triggering native Android APK installation or Desktop download/launch.
 */
expect class AppUpdateChecker {
    /** Observable self-update progress and availability state displayed in SettingsScreen. */
    val state: StateFlow<AppUpdateState>

    /** Queries GitHub Releases (and `main` binary commits when [updateMode] is DEVELOPER). */
    suspend fun checkForUpdates(updateMode: UpdateMode = UpdateMode.AUTO)

    /** Downloads and launches the pending update package or browser installer for the active release. */
    suspend fun downloadAndInstallUpdate()

    /** Resets update state back to [AppUpdateState.Idle] when dismissed by the user. */
    fun dismiss()
}

/**
 * Returns the device's current local hour of day in `0..23` for time-of-day UI greetings.
 */
expect fun currentLocalHour24(): Int

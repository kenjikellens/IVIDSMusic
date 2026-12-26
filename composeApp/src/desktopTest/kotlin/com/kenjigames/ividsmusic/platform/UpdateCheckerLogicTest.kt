package com.kenjigames.ividsmusic.platform

import com.kenjigames.ividsmusic.domain.model.UpdateMode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * Unit tests verifying Developer Mode `main` binary update resolution, ISO timestamp parsing, and release fallback.
 */
class UpdateCheckerLogicTest {

    /** Verifies ISO-8601 UTC timestamps parse chronologically into epoch milliseconds. */
    @Test
    fun parseIsoUtcEpochMsOrdersChronologically() {
        val earlier = parseIsoUtcEpochMs("2026-12-01T13:38:57Z")
        val later = parseIsoUtcEpochMs("2026-12-01T14:15:00Z")
        assertNotNull(earlier)
        assertNotNull(later)
        assertTrue(later > earlier)
    }

    /** Verifies Developer Mode flags a `main` binary commit when it is newer than the latest release and installed build. */
    @Test
    fun developerModeDetectsNewerMainBinaryAfterRelease() {
        val releaseEpoch = parseIsoUtcEpochMs("2026-12-01T13:38:57Z")!!
        val mainEpoch = parseIsoUtcEpochMs("2026-12-01T14:20:00Z")!!
        val buildEpoch = parseIsoUtcEpochMs("2026-12-01T13:35:00Z")!!

        val release = LatestReleaseInfo(
            tagName = "v0.3.1",
            changelog = "Release notes",
            htmlUrl = "https://github.com/kenjikellens/IVIDSMusic/releases/tag/v0.3.1",
            publishedEpochMs = releaseEpoch,
            assetDownloadUrl = "https://github.com/kenjikellens/IVIDSMusic/releases/download/v0.3.1/IVIDSMusic.exe"
        )
        val mainCommit = MainBinaryCommitInfo(
            fullSha = "abcdef1234567890",
            shortSha = "abcdef1",
            commitEpochMs = mainEpoch,
            message = "Update desktop standalone build"
        )

        val devResult = resolveUpdateDecision(
            updateMode = UpdateMode.DEVELOPER,
            appVersion = "0.3.1",
            buildEpochMs = buildEpoch,
            latestRelease = release,
            mainBinaryCommit = mainCommit,
            mainRawDownloadUrl = "https://raw.githubusercontent.com/kenjikellens/IVIDSMusic/main/IVIDSMusic.exe"
        )
        assertTrue(devResult is AppUpdateState.Available)
        assertTrue(devResult.isDeveloperBuild)
        assertEquals("main (abcdef1)", devResult.version)
        assertEquals("v0.3.1", devResult.releaseReference)

        val autoResult = resolveUpdateDecision(
            updateMode = UpdateMode.AUTO,
            appVersion = "0.3.1",
            buildEpochMs = buildEpoch,
            latestRelease = release,
            mainBinaryCommit = mainCommit,
            mainRawDownloadUrl = "https://raw.githubusercontent.com/kenjikellens/IVIDSMusic/main/IVIDSMusic.exe"
        )
        assertEquals(AppUpdateState.UpToDate, autoResult)
    }

    /** Verifies Developer Mode stays UpToDate when no `main` commit exceeds the latest official release. */
    @Test
    fun developerModeSkipsOlderMainBinaryWhenReleaseIsNewer() {
        val mainEpoch = parseIsoUtcEpochMs("2026-12-01T13:10:00Z")!!
        val releaseEpoch = parseIsoUtcEpochMs("2026-12-01T13:38:57Z")!!

        val result = resolveUpdateDecision(
            updateMode = UpdateMode.DEVELOPER,
            appVersion = "0.3.1",
            buildEpochMs = mainEpoch,
            latestRelease = LatestReleaseInfo(
                tagName = "v0.3.1",
                changelog = "Notes",
                htmlUrl = "https://example.com",
                publishedEpochMs = releaseEpoch,
                assetDownloadUrl = "https://example.com/IVIDSMusic.exe"
            ),
            mainBinaryCommit = MainBinaryCommitInfo(
                fullSha = "1234567890abcdef",
                shortSha = "1234567",
                commitEpochMs = mainEpoch,
                message = "Older commit"
            ),
            mainRawDownloadUrl = "https://raw.githubusercontent.com/kenjikellens/IVIDSMusic/main/IVIDSMusic.exe"
        )
        assertEquals(AppUpdateState.UpToDate, result)

        val releaseUpgrade = resolveUpdateDecision(
            updateMode = UpdateMode.DEVELOPER,
            appVersion = "0.3.0",
            buildEpochMs = mainEpoch,
            latestRelease = LatestReleaseInfo(
                tagName = "v0.3.1",
                changelog = "Notes",
                htmlUrl = "https://example.com",
                publishedEpochMs = releaseEpoch,
                assetDownloadUrl = "https://example.com/IVIDSMusic.exe"
            ),
            mainBinaryCommit = MainBinaryCommitInfo(
                fullSha = "1234567890abcdef",
                shortSha = "1234567",
                commitEpochMs = mainEpoch,
                message = "Older commit"
            ),
            mainRawDownloadUrl = "https://raw.githubusercontent.com/kenjikellens/IVIDSMusic/main/IVIDSMusic.exe"
        )
        assertTrue(releaseUpgrade is AppUpdateState.Available)
        assertFalse(releaseUpgrade.isDeveloperBuild)
        assertEquals("v0.3.1", releaseUpgrade.version)
    }

    @Test
    fun developerModeComparesApkVersionEvenWhenCommitIsDelayed() {
        val commit = parseMainBinaryCommitJson(
            kotlinx.serialization.json.Json.parseToJsonElement(
                """[{"sha":"abcdef1234567890","commit":{"committer":{"date":"2026-12-01T14:20:00Z"},"message":"Build APK\n\nAPK-Version-Code: 36"}}]"""
            ) as kotlinx.serialization.json.JsonArray
        )!!
        assertEquals("Build APK", commit.message)
        fun check(installed: Int) = resolveUpdateDecision(
            UpdateMode.DEVELOPER, "0.3.1", commit.commitEpochMs - 600_000L, null, commit,
            "https://raw.githubusercontent.com/kenjikellens/IVIDSMusic/main/IVIDSMusic.apk", installed
        )
        assertEquals(AppUpdateState.UpToDate, check(36))
        assertTrue(check(35) is AppUpdateState.Available)
    }

    /** Verifies update URL validator rejects cleartext HTTP, userinfo, and untrusted non-GitHub hosts. */
    @Test
    fun trustedUpdateUrlValidatorRequiresHttpsGitHubHosts() {
        assertTrue(isValidTrustedUpdateUrl("https://github.com/kenjikellens/IVIDSMusic/releases/download/v0.3.1/IVIDSMusic.apk"))
        assertTrue(isValidTrustedUpdateUrl("https://objects.githubusercontent.com/github-production-release-asset/123"))
        assertFalse(isValidTrustedUpdateUrl("http://github.com/kenjikellens/IVIDSMusic/releases/latest"))
        assertFalse(isValidTrustedUpdateUrl("https://evil.example.com/IVIDSMusic.apk"))
        assertFalse(isValidTrustedUpdateUrl("https://user:pass@github.com/kenjikellens/IVIDSMusic"))
        assertFalse(isValidExternalHttpUrl("https://user:pass@example.com/file"))
    }
}

package com.kenjigames.ividsmusic.data.stream

import com.kenjigames.ividsmusic.domain.model.Track
import io.ktor.client.request.get
import kotlin.math.abs

/**
 * Formats a clean YouTube search query from [track] artist and title metadata without mutating state.
 */
internal fun buildYouTubeSearchQuery(track: Track): String {
    val cleanArtist = track.artist.trim()
    val cleanTitle = track.title.trim()
    return when {
        cleanArtist.isNotEmpty() && cleanTitle.isNotEmpty() -> "$cleanArtist - $cleanTitle audio"
        cleanTitle.isNotEmpty() -> "$cleanTitle audio"
        else -> cleanArtist
    }
}

/**
 * Verifies whether [candidateSeconds] lies within 15 seconds of [expectedSeconds], allowing any match when unknown (`<= 0`).
 */
internal fun isDurationWithinTolerance(candidateSeconds: Int, expectedSeconds: Int): Boolean {
    if (expectedSeconds <= 0 || candidateSeconds <= 0) return true
    return abs(candidateSeconds - expectedSeconds) <= DURATION_TOLERANCE_SECONDS
}

/**
 * Normalizes bitrates reported in either kbps (`4..512`) or bps (`4_000..512_000`) into integer kbps.
 */
internal fun normalizeBitrateKbps(rawBitrate: Int): Int {
    if (rawBitrate <= 0) return 0
    return if (rawBitrate > 1_000) rawBitrate / 1_000 else rawBitrate
}

/**
 * Extracts an 11-character YouTube video ID from standard watch, short `youtu.be`, `shorts`, or raw ID inputs.
 */
internal fun extractYouTubeVideoId(raw: String): String? {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return null
    if (VIDEO_ID_REGEX.matches(trimmed)) return trimmed

    val watchMatch = WATCH_V_REGEX.find(trimmed)?.groupValues?.getOrNull(1)
    if (watchMatch != null) return watchMatch

    val shortMatch = SHORT_OR_SHORTS_REGEX.find(trimmed)?.groupValues?.getOrNull(1)
    if (shortMatch != null) return shortMatch

    return null
}

/**
 * Validates that [rawId] is an alphanumeric/underscore/hyphen video identifier (`3..32` chars) free of
 * path, query, fragment, or CLI flag injection characters.
 */
internal fun sanitizeSafeVideoId(rawId: String?): String? {
    val trimmed = rawId?.trim()?.takeIf { SAFE_VIDEO_ID_REGEX.matches(it) } ?: return null
    return trimmed
}

private const val DURATION_TOLERANCE_SECONDS = 15
private val VIDEO_ID_REGEX = Regex("^[A-Za-z0-9_-]{11}$")
private val SAFE_VIDEO_ID_REGEX = Regex("^[A-Za-z0-9_-]{3,32}$")
private val WATCH_V_REGEX = Regex("[?&]v=([A-Za-z0-9_-]{11})")
private val SHORT_OR_SHORTS_REGEX = Regex("(?:youtu\\.be/|/shorts/|/embed/)([A-Za-z0-9_-]{11})")

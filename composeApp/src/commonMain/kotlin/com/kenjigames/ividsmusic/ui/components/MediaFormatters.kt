package com.kenjigames.ividsmusic.ui.components

/**
 * Formats a non-negative byte count into a human-readable `B`, `KB`, `MB`, or `GB` label.
 */
fun formatByteSize(bytes: Long): String {
    val safe = bytes.coerceAtLeast(0L)
    return when {
        safe < 1024L -> "$safe B"
        safe < 1024L * 1024L -> "${safe / 1024L} KB"
        safe < 1024L * 1024L * 1024L -> {
            val tenths = (safe * 10L / (1024L * 1024L))
            "${tenths / 10L}.${tenths % 10L} MB"
        }
        else -> {
            val hundredths = (safe * 100L / (1024L * 1024L * 1024L))
            "${hundredths / 100L}.${(hundredths % 100L).toString().padStart(2, '0')} GB"
        }
    }
}

/**
 * Formats a cumulative duration in seconds into compact Spotify-style `Xh Ym` or `Xm Ys` text.
 */
fun formatPlaylistTotalDuration(totalSeconds: Int): String {
    val safe = totalSeconds.coerceAtLeast(0)
    val hours = safe / 3600
    val minutes = (safe % 3600) / 60
    val seconds = safe % 60
    return when {
        hours > 0 -> "${hours}h ${minutes}m"
        minutes > 0 -> "${minutes}m ${seconds}s"
        else -> "${seconds}s"
    }
}

/**
 * Formats [durationSeconds] into a crisp `m:ss` or `h:mm:ss` timestamp string for tabular rendering.
 */
fun formatDurationSeconds(durationSeconds: Int): String {
    if (durationSeconds <= 0) return "0:00"
    val hours = durationSeconds / 3600
    val minutes = (durationSeconds % 3600) / 60
    val seconds = durationSeconds % 60
    val secPad = seconds.toString().padStart(2, '0')
    return if (hours > 0) {
        val minPad = minutes.toString().padStart(2, '0')
        "$hours:$minPad:$secPad"
    } else {
        "$minutes:$secPad"
    }
}

/**
 * Formats [durationMs] into a tabular `m:ss` playback scrubber timestamp string.
 */
fun formatDurationMillis(durationMs: Long): String {
    if (durationMs <= 0L) return "0:00"
    return formatDurationSeconds((durationMs / 1000L).toInt())
}

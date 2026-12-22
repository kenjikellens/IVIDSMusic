package com.kenjigames.ividsmusic.data.stream

import com.kenjigames.ividsmusic.domain.model.Track
import io.ktor.client.request.get

/**
 * Locates valid pre-downloaded `.m4a` or `.mp3` files on disk before performing any remote stream lookups.
 */
interface LocalAudioLocator {
    /** Checks [track.localFilePath] and matching filenames inside [savedDirPath], returning a readable file path or `null`. */
    fun findLocalAudioPath(track: Track, savedDirPath: String): String?

    /** Returns `true` only when [filePath] points to a non-empty existing regular file. */
    fun isValidLocalFile(filePath: String?): Boolean
}

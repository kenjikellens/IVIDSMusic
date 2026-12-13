package com.kenjigames.ividsmusic.domain.port

import com.kenjigames.ividsmusic.domain.model.AppResult
import com.kenjigames.ividsmusic.domain.model.BackupRestoreSummary

/**
 * Port for portable JSON library/taste backups and standard `#EXTM3U` playlist exports.
 */
interface LibraryBackupPort {
    /** Serializes playlists, liked tracks, saved albums, and interest scores into a JSON backup string. */
    suspend fun exportJson(): AppResult<String>

    /** Validates and idempotently restores playlists, likes, albums, and scores from [rawJson]. */
    suspend fun importJson(rawJson: String): AppResult<BackupRestoreSummary>

    /** Exports playlist [playlistId] as a UTF-8 `#EXTM3U` playlist file string. */
    suspend fun exportPlaylistM3u(playlistId: Long): AppResult<String>
}

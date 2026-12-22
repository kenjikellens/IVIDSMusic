package com.kenjigames.ividsmusic.domain.port

import com.kenjigames.ividsmusic.domain.model.AppResult
import com.kenjigames.ividsmusic.domain.model.AudioQuality
import com.kenjigames.ividsmusic.domain.model.DownloadItem
import com.kenjigames.ividsmusic.domain.model.Track
import kotlinx.coroutines.flow.StateFlow

/**
 * Port managing offline audio downloads, YouTube URL metadata previews, storage metrics, and `saved/` scanning.
 * Implemented in `:core:data` with atomic `.part` -> `.m4a`/`.mp3` commits and optional Desktop `ffmpeg` transcoding.
 */
interface OfflineDownloadManager {
    /** Observable list of queued, active, completed, and failed download tasks. */
    val downloads: StateFlow<List<DownloadItem>>

    /** Observable path of the active offline audio output directory (`saved/` or user override). */
    val downloadDirectoryPath: StateFlow<String>

    /** Extracts metadata for a single video or playlist from [youtubeUrl] before starting downloads. */
    suspend fun previewUrl(youtubeUrl: String): AppResult<List<Track>>

    /** Enqueues [track] for offline download at target [quality] and returns its download item ID. */
    suspend fun enqueue(track: Track, quality: AudioQuality): AppResult<String>

    /** Enqueues a raw [youtubeUrl] download at [quality] with an optional [customTitle] override. */
    suspend fun enqueueUrl(
        youtubeUrl: String,
        quality: AudioQuality,
        customTitle: String? = null
    ): AppResult<String>

    /** Cancels an active or queued task identified by [downloadId] and removes temporary `.part` files. */
    suspend fun cancel(downloadId: String)

    /** Deletes the offline audio file for [trackId] and clears its download flag in [LibraryRepository]. */
    suspend fun deleteOfflineFile(trackId: String): AppResult<Unit>

    /** Scans the offline directory for `.mp3` and `.m4a` files and reconciles them with SQLite storage. */
    suspend fun scanSavedDirectory(): AppResult<List<Track>>

    /** Computes total byte size occupied by offline audio files in the saved directory. */
    suspend fun getSavedStorageBytes(): Long

    /** Validates, persists, and switches the active offline save folder to [path], then rescans it. */
    suspend fun setCustomSaveDirectory(path: String): AppResult<Unit>

    /** Deletes cached stream/audio temp artifacts under the app cache directory and clears stream TTL cache. */
    suspend fun clearAudioCache(): AppResult<Unit>

    /** Sums total byte size occupied by temporary cached files inside the audio cache directory. */
    suspend fun getAudioCacheBytes(): Long

    /** Returns the current saved directory absolute path synchronously. */
    fun getSavedDirectoryPath(): String
}

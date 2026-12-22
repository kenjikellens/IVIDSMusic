package com.kenjigames.ividsmusic.domain.port

import com.kenjigames.ividsmusic.domain.model.Album
import com.kenjigames.ividsmusic.domain.model.AppResult
import com.kenjigames.ividsmusic.domain.model.AudioQuality
import com.kenjigames.ividsmusic.domain.model.HistoryEntry
import com.kenjigames.ividsmusic.domain.model.Playlist
import com.kenjigames.ividsmusic.domain.model.Track
import kotlinx.coroutines.flow.Flow

/**
 * Local persistence port managing liked tracks, offline downloads, saved albums, custom playlists, and history.
 * Implemented on top of SQLDelight SQLite with relational foreign-key cascades and transactional guarantees.
 */
interface LibraryRepository {
    /** Emits all user-liked tracks ordered by most recently added. */
    fun observeLikedTracks(): Flow<List<Track>>

    /** Emits all locally downloaded offline tracks whose files exist on disk. */
    fun observeDownloadedTracks(): Flow<List<Track>>

    /** Emits all albums saved to the user's library. */
    fun observeSavedAlbums(): Flow<List<Album>>

    /** Emits all custom playlists populated with their ordered tracks. */
    fun observePlaylists(): Flow<List<Playlist>>

    /** Emits live updates for a single playlist identified by [playlistId], or `null` when deleted. */
    fun observePlaylist(playlistId: Long): Flow<Playlist?>

    /** Emits listening history capped at the 20 most recently played tracks, newest first. */
    fun observeHistory(): Flow<List<HistoryEntry>>

    /** Looks up a persisted track snapshot by [trackId] or returns `null` if absent. */
    suspend fun getTrack(trackId: String): Track?

    /** Inserts or updates [track] metadata while preserving local like/download state where applicable. */
    suspend fun upsertTrack(track: Track): AppResult<Unit>

    /** Marks [track] as liked or unliked in local persistent storage. */
    suspend fun setTrackLiked(track: Track, liked: Boolean): AppResult<Unit>

    /** Saves or removes [album] from the local saved albums table. */
    suspend fun setAlbumSaved(album: Album, saved: Boolean): AppResult<Unit>

    /** Records an offline download [filePath] and [quality] bitrate for [track] in SQLite. */
    suspend fun markTrackDownloaded(track: Track, filePath: String, quality: AudioQuality): AppResult<Unit>

    /** Clears the offline file reference and downloaded flag for [trackId] in SQLite. */
    suspend fun removeDownloadedTrack(trackId: String): AppResult<Unit>

    /** Atomically inserts [track] into listening history at [playedTimestampMs] while enforcing the 20-item cap. */
    suspend fun recordHistory(track: Track, playedTimestampMs: Long): AppResult<Unit>

    /** Deletes all entries from the listening history table. */
    suspend fun clearHistory(): AppResult<Unit>

    /** Creates a new custom playlist with [title] and optional [description]. */
    suspend fun createPlaylist(title: String, description: String = ""): AppResult<Playlist>

    /** Updates the title and optional description of playlist [playlistId]. */
    suspend fun renamePlaylist(playlistId: Long, newTitle: String, newDescription: String? = null): AppResult<Unit>

    /** Deletes playlist [playlistId] and cascades removal of its `playlist_tracks` rows. */
    suspend fun deletePlaylist(playlistId: Long): AppResult<Unit>

    /** Appends [track] to playlist [playlistId] without introducing duplicate entries. */
    suspend fun addTrackToPlaylist(playlistId: Long, track: Track): AppResult<Unit>

    /** Removes [trackId] from playlist [playlistId] and compacts remaining track indices. */
    suspend fun removeTrackFromPlaylist(playlistId: Long, trackId: String): AppResult<Unit>

    /** Persists a new ordering of [orderedTrackIds] for playlist [playlistId] inside one transaction. */
    suspend fun reorderPlaylistTracks(playlistId: Long, orderedTrackIds: List<String>): AppResult<Unit>

    /** Looks up a persisted YouTube video ID mapping for [trackId], or `null` if not yet cached. */
    suspend fun getCachedVideoId(trackId: String): String? = null

    /** Persists a verified YouTube [videoId] mapping for [trackId] to skip future search lookups. */
    suspend fun cacheVideoId(trackId: String, videoId: String) {}
}

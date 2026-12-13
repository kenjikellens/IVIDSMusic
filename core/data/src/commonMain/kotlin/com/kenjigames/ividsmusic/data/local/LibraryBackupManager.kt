package com.kenjigames.ividsmusic.data.local

import com.kenjigames.ividsmusic.domain.model.Album
import com.kenjigames.ividsmusic.domain.model.AppResult
import com.kenjigames.ividsmusic.domain.model.BackupRestoreSummary
import com.kenjigames.ividsmusic.domain.model.DomainError
import com.kenjigames.ividsmusic.domain.model.InterestScore
import com.kenjigames.ividsmusic.domain.model.ScoreEntityType
import com.kenjigames.ividsmusic.domain.model.Track
import com.kenjigames.ividsmusic.domain.port.LibraryBackupPort
import com.kenjigames.ividsmusic.domain.port.LibraryRepository
import com.kenjigames.ividsmusic.domain.port.ScoreRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * JSON and `#EXTM3U` backup coordinator implementing [LibraryBackupPort] over [LibraryRepository]
 * and [ScoreRepository] for zero-cloud portability across Desktop and Android devices.
 */
class LibraryBackupManager(
    private val libraryRepository: LibraryRepository,
    private val scoreRepository: ScoreRepository,
    private val clockMs: () -> Long = { System.currentTimeMillis() },
    private val json: Json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
    }
) : LibraryBackupPort {

    @Serializable
    private data class BackupPayload(
        val version: Int = BACKUP_SCHEMA_VERSION,
        val exportedAtMs: Long = 0L,
        val likedTracks: List<BackupTrack> = emptyList(),
        val savedAlbums: List<BackupAlbum> = emptyList(),
        val playlists: List<BackupPlaylist> = emptyList(),
        val scores: List<BackupScore> = emptyList()
    )

    @Serializable
    private data class BackupTrack(
        val id: String,
        val title: String,
        val artist: String,
        val artistId: String = "",
        val album: String = "",
        val albumId: String = "",
        val coverUrl: String = "",
        val durationSeconds: Int = 0,
        val genres: List<String> = emptyList(),
        val releaseYear: Int? = null,
        val rank: Int = 0
    )

    @Serializable
    private data class BackupAlbum(
        val id: String,
        val title: String,
        val artist: String,
        val artistId: String = "",
        val coverUrl: String = "",
        val trackCount: Int = 0,
        val releaseYear: Int? = null
    )

    @Serializable
    private data class BackupPlaylist(
        val title: String,
        val description: String = "",
        val tracks: List<BackupTrack> = emptyList()
    )

    @Serializable
    private data class BackupScore(
        val entityKey: String,
        val entityType: String,
        val entityId: String,
        val displayName: String,
        val score: Int,
        val lastUpdatedMs: Long
    )

    /**
     * Serializes liked tracks, saved albums, custom playlists, and local taste scores into a portable JSON backup.
     */
    override suspend fun exportJson(): AppResult<String> = try {
        val liked = libraryRepository.observeLikedTracks().first().map(::toBackupTrack)
        val albums = libraryRepository.observeSavedAlbums().first().map {
            BackupAlbum(
                id = it.id,
                title = it.title,
                artist = it.artist,
                artistId = it.artistId,
                coverUrl = it.coverUrl,
                trackCount = it.trackCount,
                releaseYear = it.releaseYear
            )
        }
        val playlists = libraryRepository.observePlaylists().first().map { pl ->
            BackupPlaylist(
                title = pl.title,
                description = pl.description,
                tracks = pl.tracks.map(::toBackupTrack)
            )
        }
        val scores = scoreRepository.getAllScores().map {
            BackupScore(
                entityKey = it.entityKey,
                entityType = it.entityType.name,
                entityId = it.entityId,
                displayName = it.displayName,
                score = it.score,
                lastUpdatedMs = it.lastUpdatedMs
            )
        }
        val payload = BackupPayload(
            exportedAtMs = clockMs(),
            likedTracks = liked,
            savedAlbums = albums,
            playlists = playlists,
            scores = scores
        )
        AppResult.Success(json.encodeToString(payload))
    } catch (cancel: CancellationException) {
        throw cancel
    } catch (error: Exception) {
        AppResult.Failure(DomainError.Storage(error.message ?: "Failed to export library backup"))
    }

    /**
     * Validates [rawJson] and restores playlists, liked tracks, saved albums, and taste scores idempotently.
     */
    override suspend fun importJson(rawJson: String): AppResult<BackupRestoreSummary> = try {
        val trimmed = rawJson.trim()
        if (trimmed.isEmpty()) {
            return AppResult.Failure(DomainError.Validation("Backup file is empty"))
        }
        val payload = json.decodeFromString<BackupPayload>(trimmed)
        var likedCount = 0
        var tracksCount = 0
        for (bt in payload.likedTracks) {
            if (bt.id.isBlank() || bt.title.isBlank()) continue
            val track = toDomainTrack(bt, isLiked = true)
            libraryRepository.setTrackLiked(track, true)
            likedCount++
            tracksCount++
        }

        var albumsCount = 0
        for (ba in payload.savedAlbums) {
            if (ba.id.isBlank() || ba.title.isBlank()) continue
            libraryRepository.setAlbumSaved(
                Album(
                    id = ba.id,
                    title = ba.title,
                    artist = ba.artist,
                    artistId = ba.artistId,
                    coverUrl = ba.coverUrl,
                    trackCount = ba.trackCount,
                    releaseYear = ba.releaseYear,
                    isSaved = true
                ),
                saved = true
            )
            albumsCount++
        }

        val existingPlaylists = libraryRepository.observePlaylists().first()
        val existingByTitle = existingPlaylists.associateBy { it.title.trim().lowercase() }
        var playlistsCount = 0
        for (bp in payload.playlists) {
            val cleanTitle = bp.title.trim()
            if (cleanTitle.isEmpty()) continue
            val existing = existingByTitle[cleanTitle.lowercase()]
            val targetId = existing?.id ?: (libraryRepository.createPlaylist(cleanTitle, bp.description) as? AppResult.Success)?.data?.id
            if (targetId != null) {
                playlistsCount++
                val existingTrackIds = existing?.tracks?.map { it.id }?.toSet().orEmpty()
                for (bt in bp.tracks) {
                    if (bt.id.isBlank() || bt.title.isBlank() || bt.id in existingTrackIds) continue
                    libraryRepository.addTrackToPlaylist(targetId, toDomainTrack(bt, isLiked = false))
                    tracksCount++
                }
            }
        }

        var scoresCount = 0
        for (bs in payload.scores) {
            val type = ScoreEntityType.entries.firstOrNull { it.name == bs.entityType } ?: continue
            if (bs.entityKey.isBlank() || bs.entityId.isBlank()) continue
            val current = scoreRepository.getScore(bs.entityKey)
            if (current == null || bs.lastUpdatedMs >= current.lastUpdatedMs) {
                scoreRepository.upsertScore(
                    InterestScore(
                        entityKey = bs.entityKey,
                        entityType = type,
                        entityId = bs.entityId,
                        displayName = bs.displayName,
                        score = bs.score.coerceIn(0, 100),
                        lastUpdatedMs = bs.lastUpdatedMs
                    )
                )
                scoresCount++
            }
        }

        AppResult.Success(
            BackupRestoreSummary(
                playlistsRestored = playlistsCount,
                tracksRestored = tracksCount,
                likedRestored = likedCount,
                albumsRestored = albumsCount,
                scoresRestored = scoresCount
            )
        )
    } catch (cancel: CancellationException) {
        throw cancel
    } catch (error: Exception) {
        AppResult.Failure(DomainError.Validation(error.message ?: "Invalid backup JSON format"))
    }

    /**
     * Generates a UTF-8 `#EXTM3U` playlist string for [playlistId] with duration and artist-title metadata.
     */
    override suspend fun exportPlaylistM3u(playlistId: Long): AppResult<String> = try {
        val playlist = libraryRepository.observePlaylist(playlistId).first()
            ?: return AppResult.Failure(DomainError.Validation("Playlist not found"))
        val lines = buildString {
            appendLine("#EXTM3U")
            appendLine("#PLAYLIST:${playlist.title}")
            for (track in playlist.tracks) {
                val duration = if (track.durationSeconds > 0) track.durationSeconds else -1
                appendLine("#EXTINF:$duration,${track.artist} - ${track.title}")
                val target = track.localFilePath?.takeIf { it.isNotBlank() }
                    ?: "https://music.youtube.com/watch?v=${track.videoId ?: track.id}"
                appendLine(target)
            }
        }
        AppResult.Success(lines)
    } catch (cancel: CancellationException) {
        throw cancel
    } catch (error: Exception) {
        AppResult.Failure(DomainError.Storage(error.message ?: "Failed to export M3U playlist"))
    }

    private fun toBackupTrack(track: Track): BackupTrack = BackupTrack(
        id = track.id,
        title = track.title,
        artist = track.artist,
        artistId = track.artistId,
        album = track.album,
        albumId = track.albumId,
        coverUrl = track.coverUrl,
        durationSeconds = track.durationSeconds,
        genres = track.genres,
        releaseYear = track.releaseYear,
        rank = track.rank
    )

    private fun toDomainTrack(bt: BackupTrack, isLiked: Boolean): Track = Track(
        id = bt.id,
        title = bt.title,
        artist = bt.artist,
        artistId = bt.artistId,
        album = bt.album,
        albumId = bt.albumId,
        coverUrl = bt.coverUrl,
        durationSeconds = bt.durationSeconds,
        genres = bt.genres,
        releaseYear = bt.releaseYear,
        rank = bt.rank,
        isLiked = isLiked
    )

    private companion object {
        const val BACKUP_SCHEMA_VERSION = 1
    }
}

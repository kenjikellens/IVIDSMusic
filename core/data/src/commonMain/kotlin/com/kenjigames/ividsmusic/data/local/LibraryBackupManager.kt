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
     * Validates [rawJson] size and schema bounds, sanitizes URLs and text fields, and restores playlists,
     * liked tracks, saved albums, and taste scores idempotently.
     */
    override suspend fun importJson(rawJson: String): AppResult<BackupRestoreSummary> {
        return try {
            val trimmed = rawJson.trim()
            if (trimmed.isEmpty()) {
                return AppResult.Failure(DomainError.Validation("Backup file is empty"))
            }
            if (trimmed.length > MAX_BACKUP_JSON_CHARS) {
                return AppResult.Failure(DomainError.Validation("Backup file exceeds maximum allowed size"))
            }
            val payload = json.decodeFromString<BackupPayload>(trimmed)
            var likedCount = 0
            var tracksCount = 0
            for (bt in payload.likedTracks.take(MAX_TRACKS_PER_IMPORT)) {
                val safeTitle = sanitizeText(bt.title, MAX_TITLE_LENGTH)
                val safeId = sanitizeId(bt.id)
                if (safeId.isEmpty() || safeTitle.isEmpty()) continue
                val track = toDomainTrack(bt, safeId, safeTitle, isLiked = true)
                libraryRepository.setTrackLiked(track, true)
                likedCount++
                tracksCount++
            }

            var albumsCount = 0
            for (ba in payload.savedAlbums.take(MAX_ALBUMS_PER_IMPORT)) {
                val safeId = sanitizeId(ba.id)
                val safeTitle = sanitizeText(ba.title, MAX_TITLE_LENGTH)
                if (safeId.isEmpty() || safeTitle.isEmpty()) continue
                libraryRepository.setAlbumSaved(
                    Album(
                        id = safeId,
                        title = safeTitle,
                        artist = sanitizeText(ba.artist, MAX_TITLE_LENGTH).ifEmpty { "Unknown Artist" },
                        artistId = sanitizeId(ba.artistId),
                        coverUrl = sanitizeHttpUrl(ba.coverUrl),
                        trackCount = ba.trackCount.coerceIn(0, 1_000),
                        releaseYear = ba.releaseYear?.takeIf { it in 1900..2100 },
                        isSaved = true
                    ),
                    saved = true
                )
                albumsCount++
            }

            val existingPlaylists = libraryRepository.observePlaylists().first()
            val existingByTitle = existingPlaylists.associateBy { it.title.trim().lowercase() }
            var playlistsCount = 0
            for (bp in payload.playlists.take(MAX_PLAYLISTS_PER_IMPORT)) {
                val cleanTitle = sanitizeText(bp.title, MAX_TITLE_LENGTH)
                if (cleanTitle.isEmpty()) continue
                val cleanDesc = sanitizeText(bp.description, MAX_DESCRIPTION_LENGTH)
                val existing = existingByTitle[cleanTitle.lowercase()]
                val targetId = existing?.id ?: (libraryRepository.createPlaylist(cleanTitle, cleanDesc) as? AppResult.Success)?.data?.id
                if (targetId != null) {
                    playlistsCount++
                    val existingTrackIds = existing?.tracks?.map { it.id }?.toSet().orEmpty()
                    for (bt in bp.tracks.take(MAX_TRACKS_PER_IMPORT)) {
                        if (tracksCount >= MAX_TRACKS_PER_IMPORT) break
                        val safeId = sanitizeId(bt.id)
                        val safeTitle = sanitizeText(bt.title, MAX_TITLE_LENGTH)
                        if (safeId.isEmpty() || safeTitle.isEmpty() || safeId in existingTrackIds) continue
                        libraryRepository.addTrackToPlaylist(targetId, toDomainTrack(bt, safeId, safeTitle, isLiked = false))
                        tracksCount++
                    }
                }
            }

            var scoresCount = 0
            for (bs in payload.scores.take(MAX_SCORES_PER_IMPORT)) {
                val type = ScoreEntityType.entries.firstOrNull { it.name == bs.entityType } ?: continue
                val safeKey = sanitizeText(bs.entityKey, MAX_TITLE_LENGTH)
                val safeEntityId = sanitizeText(bs.entityId, MAX_TITLE_LENGTH)
                if (safeKey.isEmpty() || safeEntityId.isEmpty()) continue
                val current = scoreRepository.getScore(safeKey)
                if (current == null || bs.lastUpdatedMs >= current.lastUpdatedMs) {
                    scoreRepository.upsertScore(
                        InterestScore(
                            entityKey = safeKey,
                            entityType = type,
                            entityId = safeEntityId,
                            displayName = sanitizeText(bs.displayName, MAX_TITLE_LENGTH).ifEmpty { safeEntityId },
                            score = bs.score.coerceIn(0, 100),
                            lastUpdatedMs = bs.lastUpdatedMs.coerceAtLeast(0L)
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
    }

    /**
     * Generates a UTF-8 `#EXTM3U` playlist string for [playlistId] with CRLF-sanitized metadata lines.
     */
    override suspend fun exportPlaylistM3u(playlistId: Long): AppResult<String> {
        return try {
            val playlist = libraryRepository.observePlaylist(playlistId).first()
                ?: return AppResult.Failure(DomainError.Validation("Playlist not found"))
            val safePlaylistTitle = sanitizeSingleLine(playlist.title, MAX_TITLE_LENGTH)
            val lines = buildString {
                appendLine("#EXTM3U")
                appendLine("#PLAYLIST:$safePlaylistTitle")
                for (track in playlist.tracks) {
                    val duration = if (track.durationSeconds > 0) track.durationSeconds else -1
                    val safeArtist = sanitizeSingleLine(track.artist, MAX_TITLE_LENGTH)
                    val safeTrackTitle = sanitizeSingleLine(track.title, MAX_TITLE_LENGTH)
                    appendLine("#EXTINF:$duration,$safeArtist - $safeTrackTitle")
                    val safeLocal = track.localFilePath?.takeIf { it.isNotBlank() && !it.contains('\n') && !it.contains('\r') }
                    val safeVideo = sanitizeId(track.videoId ?: track.id)
                    appendLine(safeLocal ?: "https://music.youtube.com/watch?v=$safeVideo")
                }
            }
            AppResult.Success(lines)
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (error: Exception) {
            AppResult.Failure(DomainError.Storage(error.message ?: "Failed to export M3U playlist"))
        }
    }

    /** Converts a domain [Track] into serializable [BackupTrack]. */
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

    /** Maps a sanitized [BackupTrack] back into a bounded domain [Track]. */
    private fun toDomainTrack(bt: BackupTrack, safeId: String, safeTitle: String, isLiked: Boolean): Track = Track(
        id = safeId,
        title = safeTitle,
        artist = sanitizeText(bt.artist, MAX_TITLE_LENGTH).ifEmpty { "Unknown Artist" },
        artistId = sanitizeId(bt.artistId),
        album = sanitizeText(bt.album, MAX_TITLE_LENGTH),
        albumId = sanitizeId(bt.albumId),
        coverUrl = sanitizeHttpUrl(bt.coverUrl),
        durationSeconds = bt.durationSeconds.coerceIn(0, 86_400),
        genres = bt.genres.map { sanitizeText(it, 60) }.filter { it.isNotEmpty() }.take(8),
        releaseYear = bt.releaseYear?.takeIf { it in 1900..2100 },
        rank = bt.rank.coerceAtLeast(0),
        isLiked = isLiked
    )

    /** Strips control characters and clamps [value] to [maxLen]. */
    private fun sanitizeText(value: String, maxLen: Int): String =
        value.replace(CONTROL_CHAR_REGEX, " ").trim().take(maxLen)

    /** Strips line breaks from M3U metadata fields to prevent `#EXTM3U` directive injection. */
    private fun sanitizeSingleLine(value: String, maxLen: Int): String =
        value.replace('\r', ' ').replace('\n', ' ').trim().take(maxLen)

    /** Normalizes entity/video identifiers, rejecting whitespace and control characters. */
    private fun sanitizeId(value: String): String =
        value.trim().filter { !it.isISOControl() && !it.isWhitespace() }.take(128)

    /** Permits only `https://` or `http://` artwork URLs, rejecting `file:`, `javascript:`, or `data:`. */
    private fun sanitizeHttpUrl(url: String): String {
        val trimmed = url.trim()
        val lower = trimmed.lowercase()
        return if ((lower.startsWith("https://") || lower.startsWith("http://")) && trimmed.length <= 1024) {
            trimmed
        } else {
            ""
        }
    }

    private companion object {
        const val BACKUP_SCHEMA_VERSION = 1
        const val MAX_BACKUP_JSON_CHARS = 5 * 1024 * 1024
        const val MAX_TRACKS_PER_IMPORT = 5_000
        const val MAX_ALBUMS_PER_IMPORT = 1_000
        const val MAX_PLAYLISTS_PER_IMPORT = 200
        const val MAX_SCORES_PER_IMPORT = 5_000
        const val MAX_TITLE_LENGTH = 200
        const val MAX_DESCRIPTION_LENGTH = 500
        val CONTROL_CHAR_REGEX = Regex("[\\p{Cc}&&[^\\t]]")
    }
}

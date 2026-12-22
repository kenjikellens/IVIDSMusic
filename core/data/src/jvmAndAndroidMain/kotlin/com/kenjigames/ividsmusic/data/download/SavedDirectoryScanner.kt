package com.kenjigames.ividsmusic.data.download

import com.kenjigames.ividsmusic.domain.model.AppResult
import com.kenjigames.ividsmusic.domain.model.AudioQuality
import com.kenjigames.ividsmusic.domain.model.DomainError
import com.kenjigames.ividsmusic.domain.model.Track
import com.kenjigames.ividsmusic.domain.port.LibraryRepository
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first

internal class SavedDirectoryScanner(
    private val libraryRepository: LibraryRepository,
    private val clockMs: () -> Long,
    private val activeJobs: ConcurrentHashMap<String, Job>
) {
    suspend fun scan(resolveActiveSavedDir: suspend () -> File): AppResult<List<Track>> =
        try {
            val savedDir = resolveActiveSavedDir()
            if (!savedDir.exists()) {
                savedDir.mkdirs()
            }
            cleanupStalePartFiles(savedDir)

            val persistedDownloads = libraryRepository.observeDownloadedTracks().first()
            for (existing in persistedDownloads) {
                val path = existing.localFilePath
                val file = path?.let(::File)
                if (file == null || !file.exists() || !file.isFile || file.length() <= 0L) {
                    libraryRepository.removeDownloadedTrack(existing.id)
                }
            }

            val audioFiles = savedDir.listFiles()
                ?.filter { it.isFile && it.length() > 0L && isSupportedAudioFile(it.name) }
                .orEmpty()

            val currentAfterPrune = libraryRepository.observeDownloadedTracks().first()
            val knownPaths = currentAfterPrune.mapNotNull { it.localFilePath }.toSet()
            val knownTracks = (currentAfterPrune + libraryRepository.observeLikedTracks().first() + libraryRepository.observeHistory().first().map { it.track })
                .distinctBy { it.id }

            for (file in audioFiles) {
                if (file.absolutePath in knownPaths) continue
                val (artist, title) = parseArtistAndTitle(file.nameWithoutExtension)
                val matchingRow = knownTracks.firstOrNull { row ->
                    row.artist.equals(artist, ignoreCase = true) && row.title.equals(title, ignoreCase = true)
                }
                val track = matchingRow ?: Track(
                    id = "local_${sha256Short(file.name)}",
                    title = title,
                    artist = artist,
                    isDownloaded = true,
                    localFilePath = file.absolutePath,
                    bitrateKbps = AudioQuality.Q196.kbps,
                    addedTimestampMs = file.lastModified().takeIf { it > 0L } ?: clockMs()
                )
                libraryRepository.markTrackDownloaded(
                    track = track,
                    filePath = file.absolutePath,
                    quality = AudioQuality.fromKbps(track.bitrateKbps ?: AudioQuality.Q196.kbps)
                )
            }

            AppResult.Success(libraryRepository.observeDownloadedTracks().first())
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (error: Exception) {
            AppResult.Failure(DomainError.Storage(error.message ?: "Failed to scan saved directory"))
        }

    private fun parseArtistAndTitle(nameWithoutExtension: String): Pair<String, String> {
        val parts = nameWithoutExtension.split(" - ", limit = 2)
        return if (parts.size == 2) {
            parts[0].trim().ifEmpty { "Unknown Artist" } to parts[1].trim().ifEmpty { nameWithoutExtension }
        } else {
            "Unknown Artist" to nameWithoutExtension.trim().ifEmpty { "Unknown Title" }
        }
    }

    /**
     * Removes orphaned `.part` staging files inside [savedDir] that have no active in-flight download job.
     */
    private fun cleanupStalePartFiles(savedDir: File) {
        val activeIds = activeJobs.keys.toSet()
        savedDir.listFiles { file ->
            file.isFile && file.name.endsWith(".part", ignoreCase = true)
        }?.forEach { stale ->
            val referencedByActive = activeIds.any { id -> stale.name.contains(".$id.part") }
            if (!referencedByActive) {
                stale.delete()
            }
        }
    }
}

internal fun isSupportedAudioFile(filename: String): Boolean {
    val lower = filename.lowercase()
    return lower.endsWith(".m4a") || lower.endsWith(".mp3")
}

internal fun sha256Short(input: String): String {
    val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray())
    return digest.take(8).joinToString("") { byte -> "%02x".format(byte) }
}

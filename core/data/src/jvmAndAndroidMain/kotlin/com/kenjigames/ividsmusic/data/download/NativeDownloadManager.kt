package com.kenjigames.ividsmusic.data.download

import com.kenjigames.ividsmusic.data.local.ActiveSaveDirectoryHolder
import com.kenjigames.ividsmusic.data.local.AppStorageDirectories
import com.kenjigames.ividsmusic.data.local.DataStorePreferencesRepository
import com.kenjigames.ividsmusic.data.stream.InMemoryStreamTtlCache
import com.kenjigames.ividsmusic.data.stream.JvmLocalAudioLocator
import com.kenjigames.ividsmusic.data.stream.YouTubeMetadataPreviewer
import com.kenjigames.ividsmusic.data.stream.extractYouTubeVideoId
import com.kenjigames.ividsmusic.domain.model.AppResult
import com.kenjigames.ividsmusic.domain.model.AudioQuality
import com.kenjigames.ividsmusic.domain.model.DomainError
import com.kenjigames.ividsmusic.domain.model.DownloadItem
import com.kenjigames.ividsmusic.domain.model.DownloadState
import com.kenjigames.ividsmusic.domain.model.StreamSource
import com.kenjigames.ividsmusic.domain.model.Track
import com.kenjigames.ividsmusic.domain.port.LibraryRepository
import com.kenjigames.ividsmusic.domain.port.OfflineDownloadManager
import com.kenjigames.ividsmusic.domain.port.StreamResolver
import java.io.File
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.OkHttpClient

/**
 * Outcome returned by [AudioTranscoder] when desktop transcoding converts a `.part` stream cleanly.
 */
data class TranscodeOutcome(
    val outputFile: File,
    val extension: String,
    val effectiveQuality: AudioQuality
)

/**
 * Optional platform audio transcoding hook invoked during offline downloads when target bitrate differs.
 * Desktop uses `ffmpeg` when installed; Android returns `null` to preserve native stream bitrate gracefully.
 */
interface AudioTranscoder {
    /** Returns `true` when an external encoder binary such as `ffmpeg` is available on the host. */
    fun isAvailable(): Boolean

    /** Transcodes [sourcePartFile] to [targetQuality] or returns `null` when skipped or unavailable. */
    suspend fun transcodeIfNeeded(
        sourcePartFile: File,
        sourceExtension: String,
        sourceQuality: AudioQuality,
        targetQuality: AudioQuality
    ): TranscodeOutcome?
}

/**
 * JVM/Android implementation of [OfflineDownloadManager] supporting selectable [AudioQuality], `.part` streaming,
 * atomic file promotion to `.m4a`/`.mp3`, optional Desktop `ffmpeg` transcoding, and `saved/` startup scanning.
 */
class NativeDownloadManager(
    private val directories: AppStorageDirectories,
    private val saveDirectoryHolder: ActiveSaveDirectoryHolder = ActiveSaveDirectoryHolder(directories.savedDir),
    private val streamResolver: StreamResolver,
    private val metadataPreviewer: YouTubeMetadataPreviewer,
    private val libraryRepository: LibraryRepository,
    private val preferencesRepository: DataStorePreferencesRepository,
    private val streamTtlCache: InMemoryStreamTtlCache,
    private val okHttpClient: OkHttpClient,
    private val audioTranscoder: AudioTranscoder,
    private val desktopPreviewFallback: (suspend (String) -> AppResult<List<Track>>)? = null,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val clockMs: () -> Long = { System.currentTimeMillis() },
    private val allowPrivateStreamHosts: Boolean = false
) : OfflineDownloadManager {

    private val scope = CoroutineScope(SupervisorJob() + ioDispatcher)
    private val activeJobs = ConcurrentHashMap<String, Job>()
    private val activeCalls = ConcurrentHashMap<String, Call>()
    private val scanner = SavedDirectoryScanner(libraryRepository, clockMs, activeJobs)
    private val writer = DownloadFileWriter(
        okHttpClient, ioDispatcher, clockMs, allowPrivateStreamHosts, activeCalls, ::updateItemState
    )

    private val _downloads = MutableStateFlow<List<DownloadItem>>(emptyList())

    /** Observable list of queued, downloading, transcoding, completed, and failed download entries. */
    override val downloads: StateFlow<List<DownloadItem>> = _downloads.asStateFlow()

    /** Observable path to the active offline `saved/` destination directory. */
    override val downloadDirectoryPath: StateFlow<String> = saveDirectoryHolder.path

    /**
     * Loads track metadata previews for a YouTube video or playlist URL using NewPipe with Desktop yt-dlp fallback.
     */
    override suspend fun previewUrl(youtubeUrl: String): AppResult<List<Track>> {
        val trimmed = youtubeUrl.trim()
        if (trimmed.isEmpty()) {
            return AppResult.Failure(DomainError.Validation("YouTube URL cannot be empty"))
        }
        val primary = metadataPreviewer.previewUrl(trimmed)
        if (primary is AppResult.Success && primary.data.isNotEmpty()) {
            return primary
        }
        val fallback = desktopPreviewFallback?.invoke(trimmed)
        return if (fallback is AppResult.Success && fallback.data.isNotEmpty()) fallback else primary
    }

    /**
     * Enqueues [track] for offline download at [quality] and starts asynchronous `.part` streaming.
     * Deduplicates concurrent active/queued downloads for the same `track.id` and returns the existing ID.
     */
    override suspend fun enqueue(track: Track, quality: AudioQuality): AppResult<String> {
        if (track.id.isBlank() || track.title.isBlank()) {
            return AppResult.Failure(DomainError.Validation("Track must have non-blank id and title"))
        }
        val existingActive = _downloads.value.firstOrNull { item ->
            item.track.id == track.id && (
                item.state is DownloadState.Queued ||
                    item.state is DownloadState.Resolving ||
                    item.state is DownloadState.Downloading ||
                    item.state is DownloadState.Transcoding
                )
        }
        if (existingActive != null) {
            return AppResult.Success(existingActive.id)
        }
        val itemId = UUID.randomUUID().toString()
        val item = DownloadItem(
            id = itemId,
            track = track,
            requestedQuality = quality,
            state = DownloadState.Queued(track, quality),
            createdAtMs = clockMs()
        )
        _downloads.update { current -> listOf(item) + current }
        launchDownloadJob(itemId, track, quality)
        return AppResult.Success(itemId)
    }

    /**
     * Enqueues a raw [youtubeUrl] download at [quality], extracting video ID and metadata safely.
     */
    override suspend fun enqueueUrl(
        youtubeUrl: String,
        quality: AudioQuality,
        customTitle: String?
    ): AppResult<String> {
        val videoId = extractYouTubeVideoId(youtubeUrl)
            ?: return AppResult.Failure(DomainError.Validation("Invalid YouTube URL or video ID: $youtubeUrl"))

        val previewTrack = (previewUrl(youtubeUrl) as? AppResult.Success)?.data?.firstOrNull()
        val effectiveTrack = Track(
            id = previewTrack?.id ?: "yt_$videoId",
            title = customTitle?.takeIf { it.isNotBlank() } ?: previewTrack?.title ?: "YouTube Track $videoId",
            artist = previewTrack?.artist?.ifBlank { "YouTube" } ?: "YouTube",
            coverUrl = previewTrack?.coverUrl.orEmpty(),
            durationSeconds = previewTrack?.durationSeconds ?: 0,
            videoId = videoId
        )
        return enqueue(effectiveTrack, quality)
    }

    /**
     * Cancels an active or queued download matching [downloadId], aborting HTTP calls and cleaning `.part` files.
     */
    override suspend fun cancel(downloadId: String) {
        activeCalls.remove(downloadId)?.cancel()
        activeJobs.remove(downloadId)?.cancel()
        updateItemState(downloadId, DownloadState.Cancelled)
    }

    /**
     * Removes an offline audio file on disk for [trackId] after verifying it lies inside the active saved
     * directory and uses a supported audio extension, then clears its downloaded state in SQLite.
     */
    override suspend fun deleteOfflineFile(trackId: String): AppResult<Unit> = withContext(ioDispatcher) {
        try {
            val persisted = libraryRepository.getTrack(trackId)
            val path = persisted?.localFilePath
            if (!path.isNullOrBlank()) {
                val savedCanonical = runCatching { resolveActiveSavedDir().canonicalFile }.getOrNull()
                val file = runCatching { File(path).canonicalFile }.getOrNull()
                val insideSavedDir = savedCanonical != null &&
                    file != null &&
                    file.path.startsWith(savedCanonical.path + File.separator)
                if (insideSavedDir && file!!.exists() && file.isFile && isSupportedAudioFile(file.name)) {
                    file.delete()
                }
            }
            libraryRepository.removeDownloadedTrack(trackId)
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (error: Exception) {
            AppResult.Failure(DomainError.Storage(error.message ?: "Failed to delete offline file"))
        }
    }

    /**
     * Scans the active `saved/` directory for `.mp3`/`.m4a` files, registers unrecognized tracks, and prunes missing files.
     */
    override suspend fun scanSavedDirectory(): AppResult<List<Track>> = withContext(ioDispatcher) {
        scanner.scan(::resolveActiveSavedDir)
    }

    /**
     * Sums total byte size of all `.mp3` and `.m4a` offline files stored in the active saved directory.
     */
    override suspend fun getSavedStorageBytes(): Long = withContext(ioDispatcher) {
        val dir = resolveActiveSavedDir()
        if (!dir.exists() || !dir.isDirectory) return@withContext 0L
        dir.listFiles()
            ?.filter { it.isFile && isSupportedAudioFile(it.name) }
            ?.sumOf { it.length() }
            ?: 0L
    }

    /**
     * Validates that [path] is canonical, non-system, and writable, persists it as save folder, and rescans.
     */
    override suspend fun setCustomSaveDirectory(path: String): AppResult<Unit> = withContext(ioDispatcher) {
        val trimmed = path.trim()
        if (trimmed.isEmpty()) {
            return@withContext AppResult.Failure(DomainError.Validation("Save directory path cannot be empty"))
        }
        val targetDir = runCatching { File(trimmed).canonicalFile }.getOrElse { File(trimmed).absoluteFile }
        if (targetDir.parentFile == null || isProtectedSystemDirectory(targetDir)) {
            return@withContext AppResult.Failure(DomainError.Validation("Cannot use a root or system directory: $trimmed"))
        }
        if (!targetDir.exists() && !targetDir.mkdirs()) {
            return@withContext AppResult.Failure(DomainError.Storage("Cannot create save directory: $trimmed"))
        }
        if (!targetDir.isDirectory) {
            return@withContext AppResult.Failure(DomainError.Validation("Path is not a directory: $trimmed"))
        }
        val probe = File(targetDir, ".ivids_write_test_${clockMs()}")
        val writable = try {
            probe.writeText("ok")
            probe.delete()
            true
        } catch (_: Exception) {
            false
        }
        if (!writable) {
            return@withContext AppResult.Failure(DomainError.Storage("Save directory is not writable: $trimmed"))
        }

        val persistRes = preferencesRepository.setCustomSaveDirectory(targetDir.absolutePath)
        if (persistRes is AppResult.Failure) return@withContext persistRes

        saveDirectoryHolder.update(targetDir.absolutePath)
        scanSavedDirectory()
        AppResult.Success(Unit)
    }

    /**
     * Deletes temporary cached files under [AppStorageDirectories.cacheDir] and flushes [InMemoryStreamTtlCache].
     */
    override suspend fun clearAudioCache(): AppResult<Unit> = withContext(ioDispatcher) {
        try {
            streamTtlCache.clear()
            val cacheRoot = File(directories.cacheDir)
            if (cacheRoot.exists() && cacheRoot.isDirectory) {
                cacheRoot.listFiles()?.forEach { child ->
                    deleteRecursivelySafe(child)
                }
            }
            AppResult.Success(Unit)
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (error: Exception) {
            AppResult.Failure(DomainError.Storage(error.message ?: "Failed to clear audio cache"))
        }
    }

    /**
     * Sums total byte size of all temporary cached files inside [AppStorageDirectories.cacheDir].
     */
    override suspend fun getAudioCacheBytes(): Long = withContext(ioDispatcher) {
        val cacheRoot = File(directories.cacheDir)
        if (!cacheRoot.exists() || !cacheRoot.isDirectory) return@withContext 0L
        cacheRoot.walkTopDown()
            .filter { it.isFile }
            .sumOf { it.length() }
    }

    /**
     * Cancels active download coroutines and HTTP calls cleanly on application shutdown.
     */
    fun shutdown() {
        activeCalls.values.forEach { runCatching { it.cancel() } }
        activeCalls.clear()
        activeJobs.values.forEach { it.cancel() }
        activeJobs.clear()
        scope.cancel()
    }

    /**
     * Returns the current offline saved directory path synchronously.
     */
    override fun getSavedDirectoryPath(): String = saveDirectoryHolder.current()

    private fun launchDownloadJob(
        downloadId: String,
        track: Track,
        requestedQuality: AudioQuality
    ) {
        val job = scope.launch {
            val savedDir = resolveActiveSavedDir()
            if (!savedDir.exists()) savedDir.mkdirs()

            val baseName = "${JvmLocalAudioLocator.sanitizeFilenamePart(track.artist)} - " +
                JvmLocalAudioLocator.sanitizeFilenamePart(track.title)
            val partFile = File(savedDir, "$baseName.$downloadId.part")
            var transcodedFile: File? = null

            try {
                updateItemState(downloadId, DownloadState.Resolving(track, requestedQuality))
                val remoteOnlyTrack = track.copy(localFilePath = null, isDownloaded = false)
                val resolvedResult = streamResolver.resolveRemoteOnly(remoteOnlyTrack, requestedQuality)
                if (resolvedResult is AppResult.Failure) {
                    updateItemState(downloadId, DownloadState.Failed(resolvedResult.error))
                    return@launch
                }

                val source = (resolvedResult as AppResult.Success).data
                val remoteSource = when (source) {
                    is StreamSource.RemoteUrl -> source
                    is StreamSource.LocalFile -> {
                        updateItemState(
                            downloadId,
                            DownloadState.Completed(source.filePath, source.quality)
                        )
                        return@launch
                    }
                }

                val sourceExtension = resolveContainerExtension(remoteSource.mimeType)

                writer.streamToPartFile(downloadId, remoteSource, partFile)

                var finalExtension = sourceExtension
                var effectiveQuality = remoteSource.quality
                var candidateOutputFile = partFile

                if (audioTranscoder.isAvailable() &&
                    (remoteSource.quality != requestedQuality || sourceExtension !in setOf("m4a", "mp3"))
                ) {
                    updateItemState(downloadId, DownloadState.Transcoding(track, requestedQuality))
                    val transcoded = audioTranscoder.transcodeIfNeeded(
                        sourcePartFile = partFile,
                        sourceExtension = sourceExtension,
                        sourceQuality = remoteSource.quality,
                        targetQuality = requestedQuality
                    )
                    if (transcoded != null && transcoded.outputFile.exists() && transcoded.outputFile.length() > 0L) {
                        transcodedFile = transcoded.outputFile
                        candidateOutputFile = transcoded.outputFile
                        finalExtension = transcoded.extension
                        effectiveQuality = transcoded.effectiveQuality
                    }
                }

                val finalFile = resolveTargetAudioFile(savedDir, baseName, finalExtension, track.id)
                writer.moveAtomically(candidateOutputFile, finalFile)
                if (candidateOutputFile != partFile && partFile.exists()) {
                    partFile.delete()
                }

                libraryRepository.markTrackDownloaded(
                    track = track,
                    filePath = finalFile.absolutePath,
                    quality = effectiveQuality
                )
                updateItemState(
                    downloadId,
                    DownloadState.Completed(finalFile.absolutePath, effectiveQuality)
                )
            } catch (cancel: CancellationException) {
                updateItemState(downloadId, DownloadState.Cancelled)
                throw cancel
            } catch (error: Exception) {
                val domainError = if (error is DownloadHttpException) {
                    DomainError.Network(error.message ?: "Download HTTP ${error.statusCode}", error.statusCode)
                } else {
                    DomainError.Storage(error.message ?: "Download failed")
                }
                updateItemState(downloadId, DownloadState.Failed(domainError))
            } finally {
                activeCalls.remove(downloadId)
                activeJobs.remove(downloadId)
                if (partFile.exists()) partFile.delete()
                if (transcodedFile?.exists() == true) transcodedFile.delete()
            }
        }
        activeJobs[downloadId] = job
    }

    private suspend fun resolveActiveSavedDir(): File {
        val custom = preferencesRepository.getCustomSaveDirectory()
        val effectivePath = if (!custom.isNullOrBlank()) custom else directories.savedDir
        if (saveDirectoryHolder.current() != effectivePath) {
            saveDirectoryHolder.update(effectivePath)
        }
        return File(effectivePath)
    }

    private fun updateItemState(downloadId: String, nextState: DownloadState) {
        _downloads.update { list ->
            list.map { item ->
                if (item.id == downloadId) item.copy(state = nextState) else item
            }
        }
    }

    private fun resolveContainerExtension(mimeType: String): String {
        val lower = mimeType.lowercase()
        return when {
            lower.contains("mpeg") || lower.contains("mp3") -> "mp3"
            lower.contains("webm") -> "webm"
            lower.contains("ogg") || lower.contains("opus") -> "ogg"
            else -> "m4a"
        }
    }

    /**
     * Resolves a target offline audio file in [savedDir] without overwriting another track that shares the same title/artist.
     */
    private suspend fun resolveTargetAudioFile(
        savedDir: File,
        baseName: String,
        extension: String,
        trackId: String
    ): File {
        val candidate = File(savedDir, "$baseName.$extension")
        if (!candidate.exists()) return candidate
        val owner = libraryRepository.getTrack(trackId)
        if (owner?.localFilePath == candidate.absolutePath) return candidate
        val existingOwnerMatches = libraryRepository.observeDownloadedTracks().first()
            .firstOrNull { it.localFilePath == candidate.absolutePath }
        if (existingOwnerMatches == null || existingOwnerMatches.id == trackId) return candidate
        return File(savedDir, "$baseName [${sha256Short(trackId)}].$extension")
    }

    /**
     * Checks whether [dir] points to a protected Windows, Unix, or internal app storage root directory.
     */
    private fun isProtectedSystemDirectory(dir: File): Boolean {
        val normalized = dir.absolutePath.trimEnd('\\', '/').lowercase()
        val winDir = System.getenv("WINDIR")?.trimEnd('\\', '/')?.lowercase()
        val programFiles = System.getenv("ProgramFiles")?.trimEnd('\\', '/')?.lowercase()
        val programFilesX86 = System.getenv("ProgramFiles(x86)")?.trimEnd('\\', '/')?.lowercase()
        val appData = System.getenv("APPDATA")?.trimEnd('\\', '/')?.lowercase()
        val localAppData = System.getenv("LOCALAPPDATA")?.trimEnd('\\', '/')?.lowercase()
        val userHome = System.getProperty("user.home")?.trimEnd('\\', '/')?.lowercase()
        val appFiles = runCatching { File(directories.filesDir).canonicalPath.trimEnd('\\', '/').lowercase() }.getOrNull()
        val appCache = runCatching { File(directories.cacheDir).canonicalPath.trimEnd('\\', '/').lowercase() }.getOrNull()
        return normalized == "/" ||
            normalized in setOf("/system", "/etc", "/usr", "/bin", "/sbin", "/lib", "/var", "/proc", "/dev", "/library") ||
            normalized.startsWith("/system/") ||
            normalized.startsWith("/etc/") ||
            normalized.startsWith("/proc/") ||
            normalized.startsWith("/dev/") ||
            (winDir != null && (normalized == winDir || normalized.startsWith("$winDir\\"))) ||
            (programFiles != null && (normalized == programFiles || normalized.startsWith("$programFiles\\"))) ||
            (programFilesX86 != null && (normalized == programFilesX86 || normalized.startsWith("$programFilesX86\\"))) ||
            (appData != null && normalized == appData) ||
            (localAppData != null && normalized == localAppData) ||
            (userHome != null && normalized == userHome) ||
            (appFiles != null && (normalized == appFiles || normalized.startsWith("$appFiles\\") || normalized.startsWith("$appFiles/"))) ||
            (appCache != null && (normalized == appCache || normalized.startsWith("$appCache\\") || normalized.startsWith("$appCache/")))
    }

    private fun deleteRecursivelySafe(target: File) {
        if (target.isDirectory) {
            target.listFiles()?.forEach(::deleteRecursivelySafe)
        }
        target.delete()
    }

}

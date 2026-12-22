package com.kenjigames.ividsmusic.ui.screens.downloader

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import com.kenjigames.ividsmusic.domain.model.AppResult
import com.kenjigames.ividsmusic.domain.model.AudioQuality
import com.kenjigames.ividsmusic.domain.model.DownloadItem
import com.kenjigames.ividsmusic.domain.model.Track
import com.kenjigames.ividsmusic.domain.port.LibraryRepository
import com.kenjigames.ividsmusic.domain.port.OfflineDownloadManager
import com.kenjigames.ividsmusic.domain.port.PreferencesRepository
import com.kenjigames.ividsmusic.platform.PlatformBridge
import com.kenjigames.ividsmusic.ui.BaseViewModel
import com.kenjigames.ividsmusic.ui.components.ToastController
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/**
 * Immutable UI state for [DownloaderScreen] covering URL preview tracks, per-download bitrate
 * selection (4..320 kbps), active download tasks, offline files, and storage metrics.
 */
@Immutable
data class DownloaderUiState(
    val urlInput: String = "",
    val saveDirectoryPath: String = "",
    val selectedQuality: AudioQuality = AudioQuality.Q196,
    val previewTracks: List<Track> = emptyList(),
    val selectedPreviewIds: Set<String> = emptySet(),
    val isLoadingPreview: Boolean = false,
    val isImportingPlaylist: Boolean = false,
    val activeDownloads: List<DownloadItem> = emptyList(),
    val savedTracks: List<Track> = emptyList(),
    val storageUsedBytes: Long = 0L,
    val errorMessage: String? = null
)

/**
 * Coordinates direct URL previews, per-download [AudioQuality] selection (`4..320` kbps),
 * active downloads, Desktop folder selection, and offline `saved/` directory scanning.
 */
@Stable
class DownloaderViewModel(
    private val downloadManager: OfflineDownloadManager,
    private val libraryRepository: LibraryRepository,
    private val preferencesRepository: PreferencesRepository,
    private val platformBridge: PlatformBridge,
    private val toastController: ToastController
) : BaseViewModel<DownloaderUiState>(DownloaderUiState(saveDirectoryPath = downloadManager.getSavedDirectoryPath())) {

    private var userOverrodeQuality = false

    init {
        observeDownloadsAndSavedTracks()
        refreshStorageMetrics()
    }

    /**
     * Updates the YouTube or playlist URL input field.
     */
    fun onUrlChanged(url: String) {
        updateState { it.copy(urlInput = url, errorMessage = null) }
    }

    /**
     * Overrides the per-download [AudioQuality] preset (`4`, `48`, `96`, `128`, `196`, `256`, `320` kbps)
     * directly on the Downloader screen.
     */
    fun selectQuality(quality: AudioQuality) {
        userOverrodeQuality = true
        updateState { it.copy(selectedQuality = quality) }
    }

    /**
     * Fetches preview metadata for the entered YouTube track or playlist URL via [OfflineDownloadManager].
     */
    fun loadPreview() {
        val url = uiState.value.urlInput.trim()
        if (url.isEmpty()) {
            updateState { it.copy(errorMessage = toastController.strings["log_warning_enter_url"]) }
            return
        }
        scope.launch {
            updateState { it.copy(isLoadingPreview = true, errorMessage = null) }
            when (val res = downloadManager.previewUrl(url)) {
                is AppResult.Success -> {
                    val ids = res.data.map { it.id }.toSet()
                    updateState {
                        it.copy(
                            previewTracks = res.data,
                            selectedPreviewIds = ids,
                            isLoadingPreview = false,
                            errorMessage = null
                        )
                    }
                }
                is AppResult.Failure -> {
                    updateState {
                        it.copy(isLoadingPreview = false, errorMessage = res.error.message)
                    }
                }
            }
        }
    }

    /**
     * Toggles selection of an individual track in the URL preview checklist.
     */
    fun togglePreviewSelection(trackId: String) {
        updateState { state ->
            val updated = if (trackId in state.selectedPreviewIds) {
                state.selectedPreviewIds - trackId
            } else {
                state.selectedPreviewIds + trackId
            }
            state.copy(selectedPreviewIds = updated)
        }
    }

    /**
     * Selects or deselects every track currently shown in the preview checklist.
     */
    fun selectAllPreview(selectAll: Boolean) {
        updateState { state ->
            val ids = if (selectAll) state.previewTracks.map { it.id }.toSet() else emptySet()
            state.copy(selectedPreviewIds = ids)
        }
    }

    /**
     * Enqueues either the selected preview tracks or the raw URL input at the chosen [AudioQuality].
     */
    fun startDownload() {
        val state = uiState.value
        val quality = state.selectedQuality
        val url = state.urlInput.trim()

        scope.launch {
            val selectedTracks = state.previewTracks.filter { it.id in state.selectedPreviewIds }
            if (selectedTracks.isNotEmpty()) {
                selectedTracks.forEach { track ->
                    downloadManager.enqueue(track, quality)
                }
                toastController.showLocalized("toast_bulk", "count" to selectedTracks.size.toString(), "quality" to quality.label)
                return@launch
            }
            if (url.isEmpty()) {
                updateState { it.copy(errorMessage = toastController.strings["log_warning_enter_url"]) }
                return@launch
            }
            when (val res = downloadManager.enqueueUrl(url, quality)) {
                is AppResult.Success -> toastController.showLocalized("toast_queued", "quality" to quality.label)
                is AppResult.Failure -> {
                    updateState { it.copy(errorMessage = res.error.message) }
                    toastController.show(res.error.message, isError = true)
                }
            }
        }
    }

    /**
     * Imports previewed tracks (or resolves [urlInput] first) into a new local IVIDS playlist
     * without downloading audio files until requested.
     */
    fun importAsPlaylist(customTitle: String = "") {
        val state = uiState.value
        val url = state.urlInput.trim()
        val selected = state.previewTracks.filter { it.id in state.selectedPreviewIds }
        if (selected.isEmpty() && url.isEmpty()) {
            updateState { it.copy(errorMessage = toastController.strings["log_warning_enter_url"]) }
            return
        }
        scope.launch {
            updateState { it.copy(isImportingPlaylist = true, errorMessage = null) }
            val tracksToImport = if (selected.isNotEmpty()) {
                selected
            } else {
                when (val previewRes = downloadManager.previewUrl(url)) {
                    is AppResult.Success -> previewRes.data
                    is AppResult.Failure -> {
                        updateState {
                            it.copy(isImportingPlaylist = false, errorMessage = previewRes.error.message)
                        }
                        toastController.show(previewRes.error.message, isError = true)
                        return@launch
                    }
                }
            }
            if (tracksToImport.isEmpty()) {
                updateState { it.copy(isImportingPlaylist = false, errorMessage = toastController.strings["preview_no_tracks"]) }
                return@launch
            }
            val resolvedTitle = customTitle.trim().ifEmpty {
                tracksToImport.firstOrNull()?.album?.takeIf { it.isNotBlank() }
                    ?: "Imported Playlist (${tracksToImport.size})"
            }
            when (val created = libraryRepository.createPlaylist(resolvedTitle, "Imported via URL")) {
                is AppResult.Success -> {
                    tracksToImport.forEach { track ->
                        libraryRepository.addTrackToPlaylist(created.data.id, track)
                    }
                    updateState { it.copy(isImportingPlaylist = false) }
                    toastController.show("${created.data.title} (${tracksToImport.size})")
                }
                is AppResult.Failure -> {
                    updateState {
                        it.copy(isImportingPlaylist = false, errorMessage = created.error.message)
                    }
                    toastController.show(created.error.message, isError = true)
                }
            }
        }
    }

    /**
     * Cancels an active or queued download job by [downloadId].
     */
    fun cancelDownload(downloadId: String) {
        scope.launch {
            downloadManager.cancel(downloadId)
        }
    }

    /**
     * Opens the platform folder chooser (Desktop) and updates [OfflineDownloadManager]'s output path.
     */
    fun browseOutputFolder() {
        platformBridge.pickDirectory(uiState.value.saveDirectoryPath) { picked ->
            if (!picked.isNullOrBlank()) {
                scope.launch {
                    when (val res = downloadManager.setCustomSaveDirectory(picked)) {
                        is AppResult.Success -> {
                            toastController.showLocalized("toast_folder", "path" to picked)
                            refreshStorageMetrics()
                        }
                        is AppResult.Failure -> toastController.show(res.error.message, isError = true)
                    }
                }
            }
        }
    }

    /**
     * Rescans the `saved/` directory for existing offline `.mp3`/`.m4a` tracks and updates storage metrics.
     */
    fun rescanSavedDirectory() {
        scope.launch {
            when (val res = downloadManager.scanSavedDirectory()) {
                is AppResult.Success -> toastController.showLocalized("toast_scanned", "count" to res.data.size.toString())
                is AppResult.Failure -> toastController.show(res.error.message, isError = true)
            }
            refreshStorageMetrics()
        }
    }

    /**
     * Deletes an offline track file on disk and clears its downloaded state in SQLite.
     */
    fun deleteOfflineTrack(trackId: String) {
        scope.launch {
            when (val res = downloadManager.deleteOfflineFile(trackId)) {
                is AppResult.Success -> {
                    toastController.showLocalized("toast_removed")
                    refreshStorageMetrics()
                }
                is AppResult.Failure -> toastController.show(res.error.message, isError = true)
            }
        }
    }

    /**
     * Recomputes occupied disk space in bytes inside the active saved folder.
     */
    private fun refreshStorageMetrics() {
        scope.launch {
            val bytes = downloadManager.getSavedStorageBytes()
            updateState { it.copy(storageUsedBytes = bytes) }
        }
    }

    /**
     * Typed bundle holding observed downloader streams before projecting into [DownloaderUiState].
     */
    private data class DownloadObserverSnapshot(
        val downloads: List<DownloadItem>,
        val dirPath: String,
        val savedTracks: List<Track>,
        val defaultQuality: AudioQuality
    )

    /**
     * Observes download tasks, output path, saved offline tracks, and default bitrate preference.
     */
    private fun observeDownloadsAndSavedTracks() {
        scope.launch {
            combine(
                downloadManager.downloads,
                downloadManager.downloadDirectoryPath,
                libraryRepository.observeDownloadedTracks(),
                preferencesRepository.preferences
            ) { downloads, dirPath, savedTracks, prefs ->
                DownloadObserverSnapshot(downloads, dirPath, savedTracks, prefs.downloadQuality)
            }.collectLatest { snap ->
                updateState { current ->
                    current.copy(
                        activeDownloads = snap.downloads,
                        saveDirectoryPath = snap.dirPath,
                        savedTracks = snap.savedTracks,
                        selectedQuality = if (userOverrodeQuality) current.selectedQuality else snap.defaultQuality
                    )
                }
                refreshStorageMetrics()
            }
        }
    }
}

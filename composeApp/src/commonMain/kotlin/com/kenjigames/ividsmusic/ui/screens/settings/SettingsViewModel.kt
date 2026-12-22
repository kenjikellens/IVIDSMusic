package com.kenjigames.ividsmusic.ui.screens.settings

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import com.kenjigames.ividsmusic.domain.model.AppResult
import com.kenjigames.ividsmusic.domain.model.AudioQuality
import com.kenjigames.ividsmusic.domain.model.EqualizerPreset
import com.kenjigames.ividsmusic.domain.model.LayoutMode
import com.kenjigames.ividsmusic.domain.model.UpdateMode
import com.kenjigames.ividsmusic.domain.port.LibraryBackupPort
import com.kenjigames.ividsmusic.domain.port.LibraryRepository
import com.kenjigames.ividsmusic.domain.port.MusicDiscoveryRepository
import com.kenjigames.ividsmusic.domain.port.OfflineDownloadManager
import com.kenjigames.ividsmusic.domain.port.PreferencesRepository
import com.kenjigames.ividsmusic.domain.port.ScoreRepository
import com.kenjigames.ividsmusic.platform.AppUpdateChecker
import com.kenjigames.ividsmusic.platform.AppUpdateState
import com.kenjigames.ividsmusic.platform.PlatformBridge
import com.kenjigames.ividsmusic.ui.BaseViewModel
import com.kenjigames.ividsmusic.ui.DomainInvalidation
import com.kenjigames.ividsmusic.ui.DomainInvalidationBus
import com.kenjigames.ividsmusic.ui.components.ToastController
import com.kenjigames.ividsmusic.ui.i18n.LocalizationManager
import com.kenjigames.ividsmusic.ui.i18n.SupportedLanguage
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class SettingsConfirmationAction(val titleKey: String) {
    ClearCache("clear_cache"),
    ClearDiscoveryCache("clear_discovery_cache"),
    ClearHistory("clear_history"),
    ResetScores("clear_scores"),
    ResetDefaults("reset_defaults")
}

/**
 * Immutable UI state for [SettingsScreen] covering scale factor (75%..150%), 16-language picker,
 * default download bitrate (`4..320` kbps), dynamic tinting, layout mode, and native app updates.
 */
@Immutable
data class SettingsUiState(
    val uiScale: Float = 1.0f,
    val language: SupportedLanguage = SupportedLanguage.EN,
    val defaultQuality: AudioQuality = AudioQuality.Q196,
    val dynamicTintEnabled: Boolean = true,
    val autoplayEnabled: Boolean = true,
    val minimizeToTrayOnClose: Boolean = true,
    val crossfadeSeconds: Int = 0,
    val equalizerPreset: EqualizerPreset = EqualizerPreset.FLAT,
    val discordRichPresenceEnabled: Boolean = false,
    val isDesktop: Boolean = false,
    val audioCacheBytes: Long = 0L,
    val layoutMode: LayoutMode = LayoutMode.AUTO,
    val updateMode: UpdateMode = UpdateMode.AUTO,
    val appVersion: String = "0.2.5",
    val updateState: AppUpdateState = AppUpdateState.Idle,
    val confirmation: SettingsConfirmationAction? = null
)

/**
 * Coordinates persisted user settings ([PreferencesRepository]), instant 16-language hot-swapping
 * ([LocalizationManager]), cache/score resets, and native self-updates ([AppUpdateChecker]).
 */
@Stable
class SettingsViewModel(
    private val preferencesRepository: PreferencesRepository,
    private val scoreRepository: ScoreRepository,
    private val offlineDownloadManager: OfflineDownloadManager,
    private val localizationManager: LocalizationManager,
    private val appUpdateChecker: AppUpdateChecker,
    private val platformBridge: PlatformBridge,
    private val toastController: ToastController,
    private val libraryRepository: LibraryRepository? = null,
    private val discoveryRepository: MusicDiscoveryRepository? = null,
    private val backupPort: LibraryBackupPort? = null,
    private val invalidations: DomainInvalidationBus = DomainInvalidationBus()
) : BaseViewModel<SettingsUiState>(
    SettingsUiState(appVersion = platformBridge.appVersion, isDesktop = platformBridge.isDesktop)
) {
    fun requestConfirmation(action: SettingsConfirmationAction?) {
        updateState { it.copy(confirmation = action) }
    }

    fun confirm(action: SettingsConfirmationAction) {
        if (uiState.value.confirmation != action) return
        requestConfirmation(null)
        when (action) {
            SettingsConfirmationAction.ClearCache -> clearAudioCache()
            SettingsConfirmationAction.ClearDiscoveryCache -> clearDiscoveryCache()
            SettingsConfirmationAction.ClearHistory -> confirmClearHistory()
            SettingsConfirmationAction.ResetScores -> confirmResetScores()
            SettingsConfirmationAction.ResetDefaults -> confirmResetDefaults()
        }
    }

    init {
        observePreferencesAndUpdates()
        refreshAudioCacheSize()
    }

    /**
     * Adjusts UI scale factor clamped within `0.75f..1.50f` (75%..150%) and persists it immediately.
     */
    fun setUiScale(scale: Float) {
        val rounded = ((scale.coerceIn(0.75f, 1.50f)) * 100f).roundToInt() / 100f
        scope.launch {
            preferencesRepository.setUiScale(rounded)
        }
    }

    /**
     * Switches the active language across all 16 JSON bundles immediately and saves the preference.
     */
    fun selectLanguage(language: SupportedLanguage) {
        scope.launch {
            localizationManager.setLanguage(language.code)
            preferencesRepository.setLanguageCode(language.code)
            toastController.show("${language.displayName}")
        }
    }

    /**
     * Persists the default [AudioQuality] bitrate (`4..320` kbps) for offline track downloads.
     */
    fun setDefaultDownloadQuality(quality: AudioQuality) {
        scope.launch {
            preferencesRepository.setDownloadQuality(quality)
        }
    }

    /**
     * Enables or disables 450ms dynamic album-art color tinting across backgrounds and accents.
     */
    fun setDynamicTintEnabled(enabled: Boolean) {
        scope.launch {
            preferencesRepository.setDynamicTintEnabled(enabled)
        }
    }

    /**
     * Enables or disables infinite recommendation radio autoplay when the queue ends.
     */
    fun setAutoplayEnabled(enabled: Boolean) {
        scope.launch {
            preferencesRepository.setAutoplayEnabled(enabled)
        }
    }

    /**
     * Enables or disables minimizing the Desktop window to the system tray on close (`X`).
     */
    fun setMinimizeToTrayOnClose(enabled: Boolean) {
        scope.launch {
            preferencesRepository.setMinimizeToTrayOnClose(enabled)
        }
    }

    /**
     * Persists smooth track crossfade duration in seconds (`0..8`).
     */
    fun setCrossfadeSeconds(seconds: Int) {
        scope.launch {
            preferencesRepository.setCrossfadeSeconds(seconds)
        }
    }

    /**
     * Persists the active multi-band [EqualizerPreset] curve.
     */
    fun setEqualizerPreset(preset: EqualizerPreset) {
        scope.launch {
            preferencesRepository.setEqualizerPreset(preset)
        }
    }

    /**
     * Enables or disables opt-in Discord Rich Presence IPC updates on Windows Desktop.
     */
    fun setDiscordRichPresenceEnabled(enabled: Boolean) {
        scope.launch {
            preferencesRepository.setDiscordRichPresenceEnabled(enabled)
        }
    }

    /**
     * Exports playlists, likes, saved albums, and taste scores via [LibraryBackupPort] and [PlatformBridge].
     */
    fun exportLibraryBackup() {
        val port = backupPort ?: return
        scope.launch {
            when (val res = port.exportJson()) {
                is AppResult.Success -> {
                    platformBridge.saveTextFile(
                        suggestedName = "ivids_music_backup",
                        extension = "json",
                        content = res.data
                    ) { path ->
                        if (path != null) {
                            toastController.show(localizationManager.strings.value["backup_exported"])
                        }
                    }
                }
                is AppResult.Failure -> toastController.show(res.error.message, isError = true)
            }
        }
    }

    /**
     * Opens a JSON backup file via [PlatformBridge] and restores playlists, likes, and scores.
     */
    fun importLibraryBackup() {
        val port = backupPort ?: return
        platformBridge.openTextFile("json") { raw ->
            if (raw.isNullOrBlank()) return@openTextFile
            scope.launch {
                when (val res = port.importJson(raw)) {
                    is AppResult.Success -> {
                        invalidations.publish(DomainInvalidation.SCORES)
                        toastController.show(
                            localizationManager.strings.value.format(
                                "backup_imported",
                                "playlists" to res.data.playlistsRestored.toString(),
                                "tracks" to res.data.tracksRestored.toString()
                            )
                        )
                    }
                    is AppResult.Failure -> toastController.show(res.error.message, isError = true)
                }
            }
        }
    }

    /**
     * Overrides the responsive shell [LayoutMode] (`AUTO`, `MOBILE`, `DESKTOP`, or `TV`).
     */
    fun setLayoutMode(mode: LayoutMode) {
        scope.launch {
            preferencesRepository.setLayoutMode(mode)
        }
    }

    /**
     * Updates the application [UpdateMode] strategy (`OFF`, `AUTO`, `MANUAL`, `DEVELOPER`) and checks
     * immediately when enabling Developer Mode so newer `main` builds surface without restarting.
     */
    fun setUpdateMode(mode: UpdateMode) {
        scope.launch {
            preferencesRepository.setUpdateMode(mode)
            if (mode == UpdateMode.DEVELOPER) {
                appUpdateChecker.checkForUpdates(mode)
            }
        }
    }

    /**
     * Triggers an immediate GitHub release or Developer `main` binary check via [AppUpdateChecker].
     */
    fun checkForUpdates() {
        scope.launch {
            appUpdateChecker.checkForUpdates(uiState.value.updateMode)
        }
    }

    /**
     * Shows a brief non-error confirmation toast such as clipboard copy confirmation.
     */
    fun notifyStatus(message: String) {
        toastController.show(message)
    }

    /**
     * Downloads and launches the platform update package for the currently discovered release.
     */
    fun downloadAndInstallUpdate() {
        scope.launch {
            appUpdateChecker.downloadAndInstallUpdate()
        }
    }

    /**
     * Clears cached streaming audio files and discovery cache, refreshes the displayed cache byte counter, and notifies user.
     */
    fun clearAudioCache() {
        scope.launch {
            when (val res = offlineDownloadManager.clearAudioCache()) {
                is AppResult.Success -> {
                    discoveryRepository?.clearCache()
                    invalidations.publish(DomainInvalidation.DISCOVERY)
                    refreshAudioCacheSize()
                    toastController.show(localizationManager.strings.value["cache_cleared"])
                }
                is AppResult.Failure -> toastController.show(res.error.message, isError = true)
            }
        }
    }

    /**
     * Clears cached charts and search results in [MusicDiscoveryRepository] and triggers fresh discovery loads.
     */
    fun clearDiscoveryCache() {
        scope.launch {
            discoveryRepository?.clearCache()
            invalidations.publish(DomainInvalidation.DISCOVERY)
            toastController.show(localizationManager.strings.value["discovery_cache_cleared"])
        }
    }

    /**
     * Deletes all persisted listening history entries in [LibraryRepository] and notifies the user.
     */
    fun confirmClearHistory() {
        val repo = libraryRepository ?: return
        scope.launch {
            when (val res = repo.clearHistory()) {
                is AppResult.Success -> toastController.show(localizationManager.strings.value["history_cleared"])
                is AppResult.Failure -> toastController.show(res.error.message, isError = true)
            }
        }
    }

    /**
     * Queries [OfflineDownloadManager.getAudioCacheBytes] and updates [SettingsUiState.audioCacheBytes].
     */
    fun refreshAudioCacheSize() {
        scope.launch {
            val bytes = offlineDownloadManager.getAudioCacheBytes()
            updateState { it.copy(audioCacheBytes = bytes) }
        }
    }

    /**
     * Purges all local recommendation interest scores in [ScoreRepository] and publishes the invalidation.
     */
    fun confirmResetScores() {
        scope.launch {
            when (val res = scoreRepository.clearAllScores()) {
                is AppResult.Success -> {
                    invalidations.publish(DomainInvalidation.SCORES)
                    toastController.show(localizationManager.strings.value["scores_cleared"])
                }
                is AppResult.Failure -> toastController.show(res.error.message, isError = true)
            }
        }
    }

    /**
     * Restores default UI scale (`100%`), English language, `Q196` bitrate, dynamic tint, and `AUTO` layout.
     */
    fun confirmResetDefaults() {
        scope.launch {
            preferencesRepository.setUiScale(1.0f)
            preferencesRepository.setLanguageCode("en")
            localizationManager.setLanguage("en")
            preferencesRepository.setDownloadQuality(AudioQuality.Q196)
            preferencesRepository.setDynamicTintEnabled(true)
            preferencesRepository.setLayoutMode(LayoutMode.AUTO)
            preferencesRepository.setUpdateMode(UpdateMode.AUTO)
            toastController.show(localizationManager.strings.value["defaults_restored"])
        }
    }

    /**
     * Keeps preferences and update checker state synchronized with [uiState].
     */
    private fun observePreferencesAndUpdates() {
        scope.launch {
            combine(
                preferencesRepository.preferences,
                appUpdateChecker.state
            ) { prefs, update ->
                prefs to update
            }.collectLatest { (prefs, update) ->
                updateState { current ->
                    current.copy(
                        uiScale = prefs.uiScale,
                        language = SupportedLanguage.fromCode(prefs.languageCode),
                        defaultQuality = prefs.downloadQuality,
                        dynamicTintEnabled = prefs.dynamicTintEnabled,
                        autoplayEnabled = prefs.autoplayEnabled,
                        minimizeToTrayOnClose = prefs.minimizeToTrayOnClose,
                        crossfadeSeconds = prefs.crossfadeSeconds,
                        equalizerPreset = prefs.equalizerPreset,
                        discordRichPresenceEnabled = prefs.discordRichPresenceEnabled,
                        layoutMode = prefs.layoutMode,
                        updateMode = prefs.updateMode,
                        updateState = update
                    )
                }
            }
        }
    }
}

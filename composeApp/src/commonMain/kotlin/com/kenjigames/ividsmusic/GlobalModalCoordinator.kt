package com.kenjigames.ividsmusic

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import com.kenjigames.ividsmusic.domain.model.AppResult
import com.kenjigames.ividsmusic.domain.model.UserPreferences
import com.kenjigames.ividsmusic.domain.port.LibraryRepository
import com.kenjigames.ividsmusic.ui.components.ConfirmationDialog
import com.kenjigames.ividsmusic.ui.components.CreatePlaylistDialog
import com.kenjigames.ividsmusic.ui.components.ToastController
import com.kenjigames.ividsmusic.ui.i18n.LocalStrings
import com.kenjigames.ividsmusic.ui.player.PlayerUiState
import kotlinx.coroutines.launch
import org.koin.compose.getKoin

internal class GlobalModalCoordinator {
    private var showCreatePlaylistModal by mutableStateOf(false)

    fun openCreatePlaylist() {
        showCreatePlaylistModal = true
    }

    @Composable
    fun Render(preferences: UserPreferences, playerState: PlayerUiState) {
        val koin = getKoin()
        val strings = LocalStrings.current
        val libraryRepository = remember { koin.get<LibraryRepository>() }
        val toastController = remember { koin.get<ToastController>() }
        val updateChecker = remember { koin.get<com.kenjigames.ividsmusic.platform.AppUpdateChecker>() }
        val scope = rememberCoroutineScope()
        var startupUpdateChecked by remember { mutableStateOf(false) }
        var dismissedUpdateVersion by remember { mutableStateOf<String?>(null) }
        val updateState by updateChecker.state.collectAsState()

        LaunchedEffect(preferences.updateMode) {
            if (!startupUpdateChecked &&
                (preferences.updateMode == com.kenjigames.ividsmusic.domain.model.UpdateMode.AUTO ||
                    preferences.updateMode == com.kenjigames.ividsmusic.domain.model.UpdateMode.DEVELOPER)
            ) {
                startupUpdateChecked = true
                updateChecker.checkForUpdates(preferences.updateMode)
            }
        }

        val availableUpdate = updateState as? com.kenjigames.ividsmusic.platform.AppUpdateState.Available
        if (availableUpdate != null && dismissedUpdateVersion != availableUpdate.version) {
            val dialogTitle = if (availableUpdate.isDeveloperBuild) {
                "${strings["update_main_available"]}: ${availableUpdate.version}"
            } else {
                "${strings["update_available"]}: v${availableUpdate.version.removePrefix("v")}"
            }
            val dialogMessage = if (availableUpdate.isDeveloperBuild) {
                val shortSha = availableUpdate.version.removePrefix("main (").removeSuffix(")")
                val summary = strings.format(
                    "update_main_desc",
                    "sha" to shortSha,
                    "release" to availableUpdate.releaseReference.ifBlank { "-" }
                )
                if (availableUpdate.changelog.isBlank()) {
                    summary
                } else {
                    "$summary\n\n${availableUpdate.changelog}"
                }
            } else {
                availableUpdate.changelog.ifBlank { strings["check_updates_desc"] }
            }
            ConfirmationDialog(
                title = dialogTitle,
                message = dialogMessage,
                confirmLabel = strings["update_install"],
                onConfirm = {
                    dismissedUpdateVersion = availableUpdate.version
                    scope.launch { updateChecker.downloadAndInstallUpdate() }
                },
                onDismiss = { dismissedUpdateVersion = availableUpdate.version }
            )
        }

        if (showCreatePlaylistModal) {
            CreatePlaylistDialog(
                onDismiss = { showCreatePlaylistModal = false },
                onCreate = { title, desc ->
                    showCreatePlaylistModal = false
                    scope.launch {
                        when (val res = libraryRepository.createPlaylist(title, desc)) {
                            is AppResult.Success -> {
                                playerState.currentTrack?.let { current ->
                                    libraryRepository.addTrackToPlaylist(res.data.id, current)
                                }
                                toastController.showLocalized("toast_created", "title" to res.data.title)
                            }
                            is AppResult.Failure -> toastController.show(res.error.message, isError = true)
                        }
                    }
                }
            )
        }
    }
}

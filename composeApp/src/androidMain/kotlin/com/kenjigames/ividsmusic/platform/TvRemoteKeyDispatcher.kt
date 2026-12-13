package com.kenjigames.ividsmusic.platform

import android.view.KeyEvent
import com.kenjigames.ividsmusic.ui.navigation.AppNavigator
import com.kenjigames.ividsmusic.ui.navigation.AppRoute
import com.kenjigames.ividsmusic.ui.player.PlayerViewModel

/**
 * Translates Android TV remote hardware keycodes (media transport, seek, menu, search)
 * into [PlayerViewModel] and [AppNavigator] actions without coupling Activity event boilerplate.
 */
class TvRemoteKeyDispatcher(
    private val playerViewModel: PlayerViewModel,
    private val navigator: AppNavigator
) {
    /**
     * Evaluates an Android hardware [KeyEvent] on TV devices, returning `true` when consumed by
     * media transport or search navigation and `false` to preserve standard D-Pad traversal.
     */
    fun dispatch(event: KeyEvent, onMenuKey: () -> Unit = {}): Boolean {
        if (event.action != KeyEvent.ACTION_DOWN) return false
        val isInitialPress = event.repeatCount == 0
        return when (event.keyCode) {
            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> {
                if (isInitialPress) playerViewModel.togglePlayPause()
                true
            }
            KeyEvent.KEYCODE_MEDIA_PLAY -> {
                if (isInitialPress && !playerViewModel.uiState.value.isPlaying) {
                    playerViewModel.togglePlayPause()
                }
                true
            }
            KeyEvent.KEYCODE_MEDIA_PAUSE, KeyEvent.KEYCODE_MEDIA_STOP -> {
                if (isInitialPress && playerViewModel.uiState.value.isPlaying) {
                    playerViewModel.togglePlayPause()
                }
                true
            }
            KeyEvent.KEYCODE_MEDIA_NEXT -> {
                if (isInitialPress) playerViewModel.next()
                true
            }
            KeyEvent.KEYCODE_MEDIA_PREVIOUS -> {
                if (isInitialPress) playerViewModel.previous()
                true
            }
            KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> {
                playerViewModel.seekRelative(SEEK_STEP_MS)
                true
            }
            KeyEvent.KEYCODE_MEDIA_REWIND -> {
                playerViewModel.seekRelative(-SEEK_STEP_MS)
                true
            }
            KeyEvent.KEYCODE_SEARCH -> {
                if (isInitialPress && navigator.currentRoute !is AppRoute.Search) {
                    navigator.navigateTo(AppRoute.Search())
                }
                true
            }
            KeyEvent.KEYCODE_MENU -> {
                if (isInitialPress) onMenuKey()
                true
            }
            else -> false
        }
    }

    private companion object {
        const val SEEK_STEP_MS = 10_000L
    }
}

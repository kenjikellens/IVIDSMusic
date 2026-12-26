package com.kenjigames.ividsmusic.ui.player

import androidx.compose.runtime.Composable

@Composable
internal actual fun PlayerTabBackHandler(enabled: Boolean, onBack: () -> Unit) {
    androidx.activity.compose.BackHandler(enabled, onBack)
}

package com.kenjigames.ividsmusic.ui.player

import androidx.compose.runtime.Composable

@Composable
internal expect fun PlayerTabBackHandler(enabled: Boolean, onBack: () -> Unit)

package com.kenjigames.ividsmusic.ui.player

import com.kenjigames.ividsmusic.domain.model.Track
import com.kenjigames.ividsmusic.ui.theme.ColorExtractor
import com.kenjigames.ividsmusic.ui.theme.IvidsColorTokens
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch

internal class TrackAccentCoordinator(
    private val scope: CoroutineScope,
    private val playerState: PlayerStateEditor
) {
    private var accentJob: Job? = null

    fun cancel() {
        accentJob?.cancel()
        playerState.update { it.copy(dynamicAccent = IvidsColorTokens.ChalkInk) }
    }

    /**
     * Launches asynchronous album-art color sampling via [ColorExtractor] for smooth 450ms tinting.
     */
    fun extractAccentForTrack(track: Track) {
        accentJob?.cancel()
        accentJob = scope.launch {
            val extracted = ColorExtractor.extractDominantColor(
                imageUrl = track.coverUrl,
                fallback = IvidsColorTokens.ChalkInk
            )
            ensureActive()
            playerState.update { it.copy(dynamicAccent = extracted) }
        }
    }
}

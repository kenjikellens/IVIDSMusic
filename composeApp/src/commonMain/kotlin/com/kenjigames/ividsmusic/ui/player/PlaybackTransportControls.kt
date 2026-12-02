package com.kenjigames.ividsmusic.ui.player

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.kenjigames.ividsmusic.domain.model.RepeatMode
import com.kenjigames.ividsmusic.ui.components.IvidsHoverStyle
import com.kenjigames.ividsmusic.ui.components.IvidsIconButton
import com.kenjigames.ividsmusic.ui.components.IvidsPlayCircleButton
import com.kenjigames.ividsmusic.ui.components.IvidsScrubber
import com.kenjigames.ividsmusic.ui.components.formatDurationMillis
import com.kenjigames.ividsmusic.ui.i18n.LocalStrings
import com.kenjigames.ividsmusic.ui.theme.IvidsColorTokens
import com.kenjigames.ividsmusic.ui.theme.IvidsTextStyles

/**
 * Visual layout preset for [PlaybackTransportControls], switching between the compact
 * [DESKTOP_DECK] footer and the full-width [MOBILE_SHEET] Now Playing layout.
 */
enum class TransportBarStyle {
    DESKTOP_DECK,
    MOBILE_SHEET;

    /** Returns true when duration labels sit inline beside the scrubber rather than below it. */
    fun showsSideButtonsInline(): Boolean = this == DESKTOP_DECK
}

/**
 * Immutable snapshot of playback transport state consumed by [PlaybackTransportControls].
 */
@Immutable
data class PlaybackTransportState(
    val isPlaying: Boolean,
    val isShuffle: Boolean,
    val repeatMode: RepeatMode,
    val positionMs: Long,
    val durationMs: Long,
    val isBuffering: Boolean,
    val hasPlayable: Boolean = true,
    val isSeekEnabled: Boolean = true
)

/**
 * Callback bundle for user-initiated transport and seek interactions in [PlaybackTransportControls].
 */
@Immutable
data class PlaybackTransportActions(
    val onTogglePlayPause: () -> Unit,
    val onPrevious: () -> Unit,
    val onNext: () -> Unit,
    val onToggleShuffle: () -> Unit,
    val onCycleRepeat: () -> Unit,
    val onSeekToFraction: (Float) -> Unit
)

/**
 * Shared playback transport controls and translucent [IvidsScrubber] seek bar reused by both
 * [DesktopPlayerDeck] and [NowPlayingSheet] according to [style].
 */
@Composable
fun PlaybackTransportControls(
    state: PlaybackTransportState,
    actions: PlaybackTransportActions,
    style: TransportBarStyle,
    modifier: Modifier = Modifier
) {
    var dragFraction by remember { mutableStateOf<Float?>(null) }
    val currentFraction = if (state.durationMs > 0L) {
        (state.positionMs.toFloat() / state.durationMs.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }
    val effectiveFraction = dragFraction ?: currentFraction
    val displayPosMs = (effectiveFraction * state.durationMs.coerceAtLeast(0L)).toLong()

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        if (style.showsSideButtonsInline()) {
            TransportButtonRow(
                state = state,
                actions = actions,
                style = style
            )
            TransportScrubberSection(
                fraction = effectiveFraction,
                displayPosMs = displayPosMs,
                durationMs = state.durationMs,
                isSeekEnabled = state.isSeekEnabled,
                style = style,
                onValueChange = { dragFraction = it },
                onValueChangeFinished = {
                    dragFraction?.let { actions.onSeekToFraction(it.coerceIn(0f, 1f)) }
                    dragFraction = null
                }
            )
        } else {
            TransportScrubberSection(
                fraction = effectiveFraction,
                displayPosMs = displayPosMs,
                durationMs = state.durationMs,
                isSeekEnabled = state.isSeekEnabled,
                style = style,
                onValueChange = { dragFraction = it },
                onValueChangeFinished = {
                    dragFraction?.let { actions.onSeekToFraction(it.coerceIn(0f, 1f)) }
                    dragFraction = null
                }
            )
            Spacer(modifier = Modifier.height(14.dp))
            TransportButtonRow(
                state = state,
                actions = actions,
                style = style
            )
        }
    }
}

/**
 * Renders the Shuffle, Previous, Play/Pause, Next, and Repeat button row sized for [style].
 */
@Composable
private fun TransportButtonRow(
    state: PlaybackTransportState,
    actions: PlaybackTransportActions,
    style: TransportBarStyle
) {
    val strings = LocalStrings.current
    val isDesktop = style == TransportBarStyle.DESKTOP_DECK
    val sideButtonSize = if (isDesktop) 34.dp else 44.dp
    val skipButtonSize = if (isDesktop) 36.dp else 48.dp
    val playButtonSize = if (isDesktop) 40.dp else 64.dp
    val playIconSize = if (isDesktop) 22.dp else 34.dp

    Row(
        modifier = if (isDesktop) Modifier else Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = if (isDesktop) Arrangement.spacedBy(10.dp) else Arrangement.SpaceEvenly
    ) {
        IvidsIconButton(
            onClick = actions.onToggleShuffle,
            size = sideButtonSize,
            hoverStyle = if (state.isShuffle) IvidsHoverStyle.PRIMARY_ACCENT else IvidsHoverStyle.NEUTRAL,
            tooltip = strings["shuffle"]
        ) {
            Icon(
                imageVector = Icons.Rounded.Shuffle,
                contentDescription = strings["shuffle"],
                tint = if (state.isShuffle) IvidsColorTokens.PrimaryCyan else IvidsColorTokens.SlateMuted,
                modifier = if (isDesktop) Modifier.size(18.dp) else Modifier
            )
        }
        IvidsIconButton(
            onClick = actions.onPrevious,
            enabled = state.hasPlayable,
            size = skipButtonSize,
            tooltip = strings["previous"]
        ) {
            Icon(
                imageVector = Icons.Rounded.SkipPrevious,
                contentDescription = strings["previous"],
                tint = IvidsColorTokens.ChalkInk,
                modifier = if (isDesktop) Modifier else Modifier.size(32.dp)
            )
        }
        IvidsPlayCircleButton(
            isPlaying = state.isPlaying,
            isBuffering = state.isBuffering,
            contentDescription = if (state.isPlaying) strings["pause"] else strings["play"],
            onClick = actions.onTogglePlayPause,
            enabled = state.hasPlayable,
            size = playButtonSize,
            iconSize = playIconSize,
            tooltip = if (state.isPlaying) strings["pause"] else strings["play"]
        )
        IvidsIconButton(
            onClick = actions.onNext,
            enabled = state.hasPlayable,
            size = skipButtonSize,
            tooltip = strings["next"]
        ) {
            Icon(
                imageVector = Icons.Rounded.SkipNext,
                contentDescription = strings["next"],
                tint = IvidsColorTokens.ChalkInk,
                modifier = if (isDesktop) Modifier else Modifier.size(32.dp)
            )
        }
        IvidsIconButton(
            onClick = actions.onCycleRepeat,
            size = sideButtonSize,
            hoverStyle = if (state.repeatMode != RepeatMode.OFF) IvidsHoverStyle.PRIMARY_ACCENT else IvidsHoverStyle.NEUTRAL,
            tooltip = strings["repeat"]
        ) {
            Icon(
                imageVector = if (state.repeatMode == RepeatMode.ONE) {
                    Icons.Rounded.RepeatOne
                } else {
                    Icons.Rounded.Repeat
                },
                contentDescription = "Repeat",
                tint = if (state.repeatMode != RepeatMode.OFF) IvidsColorTokens.PrimaryCyan else IvidsColorTokens.SlateMuted,
                modifier = if (isDesktop) Modifier.size(18.dp) else Modifier
            )
        }
    }
}

/**
 * Renders the translucent [IvidsScrubber] and tabular elapsed/total duration labels for [style].
 */
@Composable
private fun TransportScrubberSection(
    fraction: Float,
    displayPosMs: Long,
    durationMs: Long,
    isSeekEnabled: Boolean,
    style: TransportBarStyle,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: () -> Unit
) {
    if (style.showsSideButtonsInline()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = formatDurationMillis(displayPosMs),
                style = IvidsTextStyles.tabularTime(),
                color = IvidsColorTokens.SlateMuted
            )
            IvidsScrubber(
                value = fraction,
                onValueChange = onValueChange,
                onValueChangeFinished = onValueChangeFinished,
                valueRange = 0f..1f,
                translucentFill = true,
                enabled = isSeekEnabled,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = formatDurationMillis(durationMs),
                style = IvidsTextStyles.tabularTime(),
                color = IvidsColorTokens.SlateMuted
            )
        }
    } else {
        IvidsScrubber(
            value = fraction,
            onValueChange = onValueChange,
            onValueChangeFinished = onValueChangeFinished,
            valueRange = 0f..1f,
            alwaysShowThumb = true,
            trackHeight = 6.dp,
            translucentFill = true,
            enabled = isSeekEnabled,
            modifier = Modifier.fillMaxWidth()
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = formatDurationMillis(displayPosMs),
                style = IvidsTextStyles.tabularTime(),
                color = IvidsColorTokens.SlateMuted
            )
            Text(
                text = formatDurationMillis(durationMs),
                style = IvidsTextStyles.tabularTime(),
                color = IvidsColorTokens.SlateMuted
            )
        }
    }
}

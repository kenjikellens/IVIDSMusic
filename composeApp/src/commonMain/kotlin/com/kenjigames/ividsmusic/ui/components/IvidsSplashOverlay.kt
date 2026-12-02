package com.kenjigames.ividsmusic.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.kenjigames.ividsmusic.ui.theme.IvidsColorTokens

/**
 * Represents the startup splash overlay visibility lifecycle (`Visible` during hydration, `Dismissed` afterwards).
 */
@Immutable
sealed interface SplashState {
    /** Splash screen is actively covering the viewport while startup preferences and locale hydrate. */
    data object Visible : SplashState

    /** Startup splash has completed and faded out cleanly. */
    data object Dismissed : SplashState
}

/**
 * Full-screen `#090909` startup splash overlay displaying the centered hero [IvidsBrandMark] and spinner loader,
 * fading out smoothly once initial app preferences and localization are ready.
 */
@Composable
fun IvidsSplashOverlay(
    state: SplashState,
    isTv: Boolean = false,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(
        visible = state is SplashState.Visible,
        enter = EnterTransition.None,
        exit = fadeOut(tween(durationMillis = 260)),
        modifier = modifier
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(IvidsColorTokens.ObsidianStage)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {}
                ),
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(24.dp)
            ) {
                IvidsBrandMark(
                    size = IvidsBrandSize.HERO,
                    isTv = isTv
                )
                IvidsLoadingIndicator(
                    style = IvidsLoaderStyle.Spinner(
                        size = 24.dp,
                        color = IvidsColorTokens.PrimaryCyan
                    ),
                    layout = IvidsLoaderLayout.INLINE_ROW
                )
            }
        }
    }
}

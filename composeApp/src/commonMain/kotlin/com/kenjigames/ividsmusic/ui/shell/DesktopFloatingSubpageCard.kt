package com.kenjigames.ividsmusic.ui.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kenjigames.ividsmusic.ui.components.BlurredArtworkBackdrop
import com.kenjigames.ividsmusic.ui.theme.IvidsColorTokens
import com.kenjigames.ividsmusic.ui.theme.IvidsLayoutMetrics
import com.kenjigames.ividsmusic.ui.theme.LocalLayoutMetrics
import com.kenjigames.ividsmusic.ui.theme.tvFocusGroup

/**
 * Floating rounded Hero-style right sidebar card displayed on Desktop/TV for contextual subpages,
 * wrapping [BlurredArtworkBackdrop] across the entire container with 16dp edge margins and 24dp corners.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun DesktopFloatingSubpageCard(
    sheetWidth: Dp,
    artworkUrl: String?,
    onBack: () -> Unit,
    onExpand: () -> Unit,
    onClose: () -> Unit,
    content: @Composable () -> Unit
) {
    val cardFocusRequester = remember { FocusRequester() }
    val hostIsTv = LocalLayoutMetrics.current.isTvMode
    LaunchedEffect(Unit) {
        runCatching { cardFocusRequester.requestFocus() }
    }
    val sideCardMetrics = remember(hostIsTv) {
        IvidsLayoutMetrics(
            isCompactMobile = true,
            isTvMode = hostIsTv,
            screenHorizontalPadding = 22.dp,
            contentBottomClearance = 44.dp,
            cardWidth = if (hostIsTv) 164.dp else 148.dp,
            showTouchPlayFab = false,
            useDesktopPointerStyle = !hostIsTv
        )
    }

    Box(
        modifier = Modifier
            .fillMaxHeight()
            .width(sheetWidth)
            .padding(top = 16.dp, end = 16.dp, bottom = 16.dp)
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = IvidsColorTokens.VinylSurface,
            modifier = Modifier
                .fillMaxSize()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {}
                )
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(RoundedCornerShape(24.dp))
                    .focusRequester(cardFocusRequester)
                    .tvFocusGroup(isTvMode = hostIsTv)
            ) {
                BlurredArtworkBackdrop(
                    artworkUrl = artworkUrl,
                    tintColor = null,
                    scrimAlpha = 0.62f,
                    fallbackColor = IvidsColorTokens.VinylSurface,
                    modifier = Modifier.matchParentSize()
                )
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    Color.White.copy(alpha = 0.05f),
                                    Color.Transparent
                                )
                            )
                        )
                )

                Column(modifier = Modifier.fillMaxSize()) {
                    DesktopSubpageHeaderBar(
                        onBack = onBack,
                        onExpand = onExpand,
                        onClose = onClose,
                        horizontalPadding = 16.dp,
                        topPadding = 6.dp
                    )

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .fadingEdges(top = 16.dp, bottom = 40.dp, horizontal = 12.dp)
                    ) {
                        CompositionLocalProvider(LocalLayoutMetrics provides sideCardMetrics) {
                            content()
                        }
                    }
                }
            }
        }
    }
}

package com.kenjigames.ividsmusic.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kenjigames.ividsmusic.ui.i18n.AppStrings
import com.kenjigames.ividsmusic.ui.theme.IvidsColorTokens
import com.kenjigames.ividsmusic.ui.theme.IvidsTextStyles

/**
 * Constrains page content to [maxWidth] when specified, or fills full available width on desktop
 * and mobile when [maxWidth] is [Dp.Unspecified].
 */
@Composable
fun FramedScreenContainer(
    modifier: Modifier = Modifier,
    maxWidth: Dp = Dp.Unspecified,
    content: @Composable BoxScope.() -> Unit
) {
    Box(
        modifier = modifier.fillMaxWidth(),
        contentAlignment = Alignment.TopCenter
    ) {
        val innerModifier = if (maxWidth != Dp.Unspecified) {
            Modifier.widthIn(max = maxWidth).fillMaxWidth()
        } else {
            Modifier.fillMaxWidth()
        }
        Box(
            modifier = innerModifier,
            content = content
        )
    }
}

/**
 * Centralizes async loading ([IvidsLoadingIndicator] with [IvidsLoaderStyle.Spinner]), error retry
 * ([IvidsColorTokens.DangerCoral] banner), and loaded [content] rendering for detail and discovery screens.
 */
@Composable
fun <T> AsyncContentHost(
    isLoading: Boolean,
    errorMessage: String?,
    data: T?,
    onRetry: () -> Unit,
    loadingLabel: String,
    retryLabel: String,
    horizontalPadding: Dp,
    content: @Composable (T) -> Unit
) {
    when {
        isLoading -> {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = horizontalPadding, vertical = 22.dp)
            ) {
                IvidsLoadingIndicator(
                    style = IvidsLoaderStyle.Spinner(
                        size = 36.dp,
                        color = IvidsColorTokens.PrimaryCyan
                    ),
                    label = loadingLabel
                )
            }
        }
        errorMessage != null && data == null -> {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = IvidsColorTokens.DangerCoral.copy(alpha = 0.12f),
                modifier = Modifier.padding(horizontal = horizontalPadding, vertical = 22.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(18.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = errorMessage,
                        color = IvidsColorTokens.ChalkInk,
                        modifier = Modifier.weight(1f).padding(end = 12.dp)
                    )
                    IvidsPrimaryButton(onClick = onRetry) {
                        Text(retryLabel, color = IvidsColorTokens.ObsidianStage)
                    }
                }
            }
        }
        data != null -> {
            content(data)
        }
    }
}

/**
 * Renders the desktop Spotify-style track table column header (`#`, Title, Duration icon) with
 * configurable [trailingWidth] above a hairline divider.
 */
@Composable
fun TrackTableHeader(
    strings: AppStrings,
    trailingWidth: Dp = 84.dp,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(
                text = "#",
                style = IvidsTextStyles.tabularBadge(),
                color = IvidsColorTokens.SlateMuted,
                modifier = Modifier.width(26.dp)
            )
            Text(
                text = strings["title_column"],
                style = MaterialTheme.typography.labelMedium,
                color = IvidsColorTokens.SlateMuted,
                modifier = Modifier.weight(1f)
            )
            Icon(
                imageVector = Icons.Rounded.Schedule,
                contentDescription = strings["duration_column"],
                tint = IvidsColorTokens.SlateMuted,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(trailingWidth))
        }
        HorizontalDivider(color = IvidsColorTokens.HairlineSubtle)
    }
}

/**
 * Provides an optional collapse callback when a Desktop subpage is expanded to full width so
 * hero containers and subpage headers can render an inline collapse button directly inside the page.
 */
val LocalExpandedSubpageCollapse = staticCompositionLocalOf<(() -> Unit)?> { null }

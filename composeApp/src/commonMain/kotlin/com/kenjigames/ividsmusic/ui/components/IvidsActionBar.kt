package com.kenjigames.ividsmusic.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.kenjigames.ividsmusic.ui.theme.IvidsColorTokens

/**
 * Semantic visual roles for [IvidsActionItem] controls inside [IvidsActionBar].
 */
enum class IvidsActionRole {
    PRIMARY,
    TONAL,
    POSITIVE,
    DESTRUCTIVE
}

/**
 * Immutable OOP descriptor for an action button rendered either as an icon-only circle on Mobile
 * or a labeled pill on Desktop/TV inside [IvidsActionBar].
 */
@Immutable
data class IvidsActionItem(
    val icon: ImageVector,
    val label: String,
    val role: IvidsActionRole = IvidsActionRole.TONAL,
    val active: Boolean = false,
    val enabled: Boolean = true,
    val onClick: () -> Unit
)

/**
 * Renders [actions] either as a single icon-only horizontal row ([iconOnly] = true) or a wrapping
 * [FlowRow] of labeled pills ([iconOnly] = false) using semantic [IvidsActionRole] styling.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun IvidsActionBar(
    actions: List<IvidsActionItem>,
    iconOnly: Boolean,
    modifier: Modifier = Modifier
) {
    if (iconOnly) {
        Row(
            modifier = modifier,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            actions.forEach { action ->
                if (action.role == IvidsActionRole.PRIMARY) {
                    IvidsPlayCircleButton(
                        isPlaying = false,
                        isBuffering = false,
                        contentDescription = action.label,
                        onClick = action.onClick,
                        enabled = action.enabled,
                        size = 44.dp,
                        iconSize = 24.dp
                    )
                } else {
                    val tint = resolveActionTint(action)
                    val hoverStyle = if (action.active && action.role == IvidsActionRole.DESTRUCTIVE) {
                        IvidsHoverStyle.DESTRUCTIVE
                    } else {
                        IvidsHoverStyle.NEUTRAL
                    }
                    IvidsIconButton(
                        onClick = action.onClick,
                        enabled = action.enabled,
                        size = 44.dp,
                        hoverStyle = hoverStyle
                    ) {
                        Icon(
                            imageVector = action.icon,
                            contentDescription = action.label,
                            tint = tint
                        )
                    }
                }
            }
        }
        return
    }

    FlowRow(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        actions.forEach { action ->
            if (action.role == IvidsActionRole.PRIMARY) {
                IvidsPrimaryButton(
                    onClick = action.onClick,
                    enabled = action.enabled,
                    contentPadding = PaddingValues(horizontal = 22.dp, vertical = 12.dp)
                ) {
                    Icon(
                        imageVector = action.icon,
                        contentDescription = null,
                        tint = IvidsColorTokens.ObsidianStage,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = action.label,
                        style = MaterialTheme.typography.labelLarge,
                        color = IvidsColorTokens.ObsidianStage,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            } else {
                val tint = resolveActionTint(action)
                val (baseBg, hoverBg, hoverStyle) = resolvePillColors(action)
                IvidsTonalPill(
                    onClick = action.onClick,
                    enabled = action.enabled,
                    baseColor = baseBg,
                    hoverColor = hoverBg,
                    hoverStyle = hoverStyle,
                    contentPadding = PaddingValues(horizontal = 18.dp, vertical = 12.dp)
                ) {
                    Icon(
                        imageVector = action.icon,
                        contentDescription = null,
                        tint = tint,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = action.label,
                        style = MaterialTheme.typography.labelLarge,
                        color = tint,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }
    }
}

/**
 * Resolves the foreground icon and label tint color for [action] from its role and active state.
 */
private fun resolveActionTint(action: IvidsActionItem): Color = when {
    action.active && action.role == IvidsActionRole.POSITIVE -> IvidsColorTokens.SuccessMint
    action.active && action.role == IvidsActionRole.DESTRUCTIVE -> IvidsColorTokens.DangerCoral
    else -> IvidsColorTokens.ChalkInk
}

/**
 * Resolves background, hover fill, and [IvidsHoverStyle] for a labeled pill [action].
 */
private fun resolvePillColors(action: IvidsActionItem): Triple<Color, Color, IvidsHoverStyle> = when {
    action.active && action.role == IvidsActionRole.POSITIVE -> Triple(
        IvidsColorTokens.SuccessMint.copy(alpha = 0.16f),
        IvidsColorTokens.SuccessMint.copy(alpha = 0.28f),
        IvidsHoverStyle.NEUTRAL
    )
    action.active && action.role == IvidsActionRole.DESTRUCTIVE -> Triple(
        IvidsColorTokens.DangerCoral.copy(alpha = 0.16f),
        IvidsColorTokens.DangerCoral.copy(alpha = 0.28f),
        IvidsHoverStyle.DESTRUCTIVE
    )
    else -> Triple(
        Color(0x22FFFFFF),
        Color(0x3DFFFFFF),
        IvidsHoverStyle.NEUTRAL
    )
}

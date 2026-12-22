package com.kenjigames.ividsmusic.ui.screens.settings

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kenjigames.ividsmusic.domain.model.EqualizerPreset
import com.kenjigames.ividsmusic.domain.model.UpdateMode
import com.kenjigames.ividsmusic.ui.components.IvidsHoverStyle
import com.kenjigames.ividsmusic.ui.components.IvidsSwitch
import com.kenjigames.ividsmusic.ui.components.ividsHoverZoom
import com.kenjigames.ividsmusic.ui.components.ividsPressRipple
import com.kenjigames.ividsmusic.ui.components.rememberDelayedOnClick
import com.kenjigames.ividsmusic.ui.i18n.AppStrings
import com.kenjigames.ividsmusic.ui.theme.IvidsColorTokens
import com.kenjigames.ividsmusic.ui.theme.LocalLayoutMetrics
import com.kenjigames.ividsmusic.ui.theme.tvFocusable

internal val UI_SCALE_PRESETS = listOf(0.75f, 0.90f, 1.00f, 1.10f, 1.25f, 1.50f)

/**
 * Declarative specification for an entry rendered in the main [SettingsScreen] list.
 * Each subtype represents a distinct row role keyed uniquely for LazyColumn diffing.
 */
internal sealed interface SettingsItemSpec {
    val key: String

    /** Section header label separating logical groups of settings rows. */
    @Immutable
    data class Header(
        override val key: String,
        val title: String
    ) : SettingsItemSpec

    /** Horizontal hairline divider separating settings sections. */
    @Immutable
    data class Divider(
        override val key: String
    ) : SettingsItemSpec

    /** Navigational settings row that opens a detail sub-page on click. */
    @Immutable
    data class Navigation(
        override val key: String,
        val icon: ImageVector,
        val title: String,
        val subtitle: String,
        val onClick: () -> Unit
    ) : SettingsItemSpec

    /** Boolean preference row rendered with a trailing [IvidsSwitch] and full-row toggle click. */
    @Immutable
    data class Toggle(
        override val key: String,
        val icon: ImageVector,
        val title: String,
        val subtitle: String? = null,
        val checked: Boolean,
        val onCheckedChange: (Boolean) -> Unit
    ) : SettingsItemSpec

    /** Actionable settings row supporting optional status color, custom trailing widget, and extra content. */
    @Immutable
    data class Action(
        override val key: String,
        val icon: ImageVector,
        val title: String,
        val subtitle: String? = null,
        val subtitleColor: Color = IvidsColorTokens.SlateMuted,
        val isDestructive: Boolean = false,
        val trailing: (@Composable () -> Unit)? = null,
        val extraContent: (@Composable () -> Unit)? = null,
        val onClick: () -> Unit
    ) : SettingsItemSpec
}

/**
 * Declarative radio-option specification pairing a typed [value] with its display [label] and [selected] state.
 * Used by [SettingsRadioList] to render single-choice sub-page options uniformly.
 */
internal data class SettingsOptionSpec<T>(
    val value: T,
    val label: String,
    val selected: Boolean
)

/**
 * Dispatches a declarative [SettingsItemSpec] to its corresponding settings list composable
 * while applying consistent [horizontalPadding] across headers, rows, and dividers.
 */
@Composable
internal fun SettingsItemRow(
    spec: SettingsItemSpec,
    horizontalPadding: Dp
) {
    when (spec) {
        is SettingsItemSpec.Header -> SettingsSectionHeader(
            title = spec.title,
            horizontalPadding = horizontalPadding
        )
        is SettingsItemSpec.Divider -> HorizontalDivider(
            color = IvidsColorTokens.HairlineSubtle,
            modifier = Modifier.padding(vertical = 8.dp)
        )
        is SettingsItemSpec.Navigation -> SettingsListRow(
            icon = spec.icon,
            title = spec.title,
            subtitle = spec.subtitle,
            horizontalPadding = horizontalPadding,
            onClick = spec.onClick
        )
        is SettingsItemSpec.Toggle -> SettingsListRow(
            icon = spec.icon,
            title = spec.title,
            subtitle = spec.subtitle,
            horizontalPadding = horizontalPadding,
            trailing = {
                IvidsSwitch(
                    checked = spec.checked,
                    onCheckedChange = spec.onCheckedChange
                )
            },
            onClick = { spec.onCheckedChange(!spec.checked) }
        )
        is SettingsItemSpec.Action -> SettingsListRow(
            icon = spec.icon,
            title = spec.title,
            subtitle = spec.subtitle,
            subtitleColor = spec.subtitleColor,
            isDestructive = spec.isDestructive,
            horizontalPadding = horizontalPadding,
            trailing = spec.trailing,
            extraContent = spec.extraContent,
            onClick = spec.onClick
        )
    }
}

/**
 * Renders a vertical list of single-choice [options] using [SettingsRadioRow] and invokes [onSelect]
 * with the chosen option's typed value.
 */
@Composable
internal fun <T> SettingsRadioList(
    options: List<SettingsOptionSpec<T>>,
    horizontalPadding: Dp,
    onSelect: (T) -> Unit
) {
    val isDesktopPointer = LocalLayoutMetrics.current.useDesktopPointerStyle
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(if (isDesktopPointer) 4.dp else 0.dp)
    ) {
        options.forEach { option ->
            key(option.value) {
                SettingsRadioRow(
                    label = option.label,
                    selected = option.selected,
                    horizontalPadding = horizontalPadding,
                    onClick = { onSelect(option.value) }
                )
            }
        }
    }
}

/**
 * Renders a compact YouTube-style section header label aligned to the list row gutter.
 */
@Composable
internal fun SettingsSectionHeader(
    title: String,
    horizontalPadding: Dp
) {
    Text(
        text = title,
        style = MaterialTheme.typography.labelLarge,
        color = IvidsColorTokens.SlateMuted,
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = horizontalPadding, end = horizontalPadding, top = 8.dp, bottom = 4.dp)
    )
}

/**
 * Renders a single borderless, flat full-width settings list row directly on [ObsidianStage] with
 * leading icon, title, optional current-value subtitle, edge-to-edge touch ripple on mobile, and trailing widget.
 */
@Composable
internal fun SettingsListRow(
    icon: ImageVector,
    title: String,
    subtitle: String? = null,
    subtitleColor: Color = IvidsColorTokens.SlateMuted,
    isDestructive: Boolean = false,
    horizontalPadding: Dp = 16.dp,
    trailing: (@Composable () -> Unit)? = null,
    extraContent: (@Composable () -> Unit)? = null,
    onClick: () -> Unit
) {
    val metrics = LocalLayoutMetrics.current
    val isCompactMobile = metrics.isCompactMobile
    val isDesktopPointer = metrics.useDesktopPointerStyle
    val interactionSource = remember { MutableInteractionSource() }
    val isHovered by interactionSource.collectIsHoveredAsState()
    val contentTint = if (isDestructive) IvidsColorTokens.DangerCoral else IvidsColorTokens.ChalkInk
    val iconTint = when {
        isDestructive -> IvidsColorTokens.DangerCoral
        isHovered -> IvidsColorTokens.ChalkInk
        else -> IvidsColorTokens.SlateMuted
    }

    val hoverStyle = if (isDestructive) IvidsHoverStyle.DESTRUCTIVE else IvidsHoverStyle.NEUTRAL
    val rowShape: Shape = if (isDesktopPointer) RoundedCornerShape(10.dp) else RectangleShape
    val outerInset = if (isDesktopPointer) 10.dp else 0.dp
    val innerHorizontalPad = (horizontalPadding - outerInset).coerceAtLeast(12.dp)
    val delayedClick = rememberDelayedOnClick(delayMs = if (isCompactMobile) 50L else 80L, onClick = onClick)

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = outerInset)
            .clip(rowShape)
            .pointerHoverIcon(PointerIcon.Hand)
            .tvFocusable(shape = rowShape)
            .hoverable(interactionSource)
            .clickable(
                interactionSource = interactionSource,
                indication = ividsPressRipple(hoverStyle),
                onClick = delayedClick
            ),
        shape = rowShape,
        color = Color.Transparent
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = if (isDesktopPointer) 46.dp else 54.dp)
                .ividsHoverZoom(
                    hovered = isHovered,
                    shape = rowShape,
                    style = hoverStyle
                )
                .padding(horizontal = innerHorizontalPad, vertical = if (isDesktopPointer) 10.dp else 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(22.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = contentTint,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = subtitleColor,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (extraContent != null) {
                    extraContent()
                }
            }
            if (trailing != null) {
                trailing()
            } else {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                    contentDescription = null,
                    tint = if (isDestructive) IvidsColorTokens.DangerCoral.copy(alpha = 0.7f) else IvidsColorTokens.SlateSubtle,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

/**
 * Renders a settings option row inside [SettingsDetailScreen] with a right-aligned checkmark on
 * the selected item, matching the Desktop sidebar hover/ripple on PC and edge-to-edge rows on Mobile.
 */
@Composable
internal fun SettingsRadioRow(
    label: String,
    selected: Boolean,
    horizontalPadding: Dp,
    onClick: () -> Unit
) {
    val isDesktopPointer = LocalLayoutMetrics.current.useDesktopPointerStyle
    val interactionSource = remember { MutableInteractionSource() }
    val isHovered by interactionSource.collectIsHoveredAsState()
    val rowShape: Shape = if (isDesktopPointer) RoundedCornerShape(10.dp) else RectangleShape
    val outerInset = if (isDesktopPointer) 10.dp else 0.dp
    val innerHorizontalPad = (horizontalPadding - outerInset).coerceAtLeast(12.dp)
    val hoverStyle = if (selected) IvidsHoverStyle.PRIMARY_ACCENT else IvidsHoverStyle.NEUTRAL
    val delayedClick = rememberDelayedOnClick(delayMs = if (isDesktopPointer) 80L else 50L, onClick = onClick)

    val bgColor by animateColorAsState(
        targetValue = if (selected) IvidsColorTokens.PrimaryCyan.copy(alpha = 0.16f) else Color.Transparent,
        animationSpec = tween(150, easing = FastOutSlowInEasing),
        label = "SettingsRadioBg"
    )
    val textColor by animateColorAsState(
        targetValue = when {
            selected || isHovered -> IvidsColorTokens.ChalkInk
            else -> IvidsColorTokens.SlateMuted
        },
        animationSpec = tween(150, easing = FastOutSlowInEasing),
        label = "SettingsRadioText"
    )

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = outerInset)
            .clip(rowShape)
            .pointerHoverIcon(PointerIcon.Hand)
            .tvFocusable(shape = rowShape)
            .hoverable(interactionSource)
            .clickable(
                interactionSource = interactionSource,
                indication = ividsPressRipple(hoverStyle),
                onClick = delayedClick
            ),
        shape = rowShape,
        color = bgColor
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = if (isDesktopPointer) 42.dp else 48.dp)
                .ividsHoverZoom(
                    hovered = isHovered,
                    shape = rowShape,
                    style = hoverStyle
                )
                .padding(horizontal = innerHorizontalPad, vertical = if (isDesktopPointer) 9.dp else 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = label,
                style = if (isDesktopPointer) MaterialTheme.typography.bodyLarge else MaterialTheme.typography.titleMedium,
                color = textColor,
                modifier = Modifier.weight(1f)
            )
            if (selected) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = null,
                    tint = IvidsColorTokens.PrimaryCyan,
                    modifier = Modifier.size(if (isDesktopPointer) 18.dp else 20.dp)
                )
            }
        }
    }
}

/** Maps an [UpdateMode] enum value to its localized label in [AppStrings]. */
internal fun formatUpdateModeLabel(mode: UpdateMode, strings: AppStrings): String = when (mode) {
    UpdateMode.AUTO -> strings["update_mode_auto"]
    UpdateMode.MANUAL -> strings["update_mode_manual"]
    UpdateMode.OFF -> strings["update_mode_off"]
    UpdateMode.DEVELOPER -> strings["update_mode_developer"]
}

/** Maps an [EqualizerPreset] enum value to its localized label in [AppStrings]. */
internal fun formatEqualizerLabel(preset: EqualizerPreset, strings: AppStrings): String = when (preset) {
    EqualizerPreset.FLAT -> strings["eq_flat"]
    EqualizerPreset.BASS_BOOST -> strings["eq_bass_boost"]
    EqualizerPreset.VOCAL_CLARITY -> strings["eq_vocal_clarity"]
    EqualizerPreset.ELECTRONIC -> strings["eq_electronic"]
    EqualizerPreset.ROCK -> strings["eq_rock"]
    EqualizerPreset.LATE_NIGHT -> strings["eq_late_night"]
}

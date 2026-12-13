package com.kenjigames.ividsmusic.ui.screens.settings

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.CompareArrows
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.DesktopWindows
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Sensors
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.ZoomOutMap
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kenjigames.ividsmusic.domain.model.AudioQuality
import com.kenjigames.ividsmusic.domain.model.EqualizerPreset
import com.kenjigames.ividsmusic.domain.model.UpdateMode
import com.kenjigames.ividsmusic.platform.AppUpdateState
import com.kenjigames.ividsmusic.ui.components.AppErrorLog
import com.kenjigames.ividsmusic.ui.components.ConfirmationDialog
import com.kenjigames.ividsmusic.ui.components.FramedScreenContainer
import com.kenjigames.ividsmusic.ui.components.IvidsExpandedSubpageCollapseButton
import com.kenjigames.ividsmusic.ui.components.IvidsHoverStyle
import com.kenjigames.ividsmusic.ui.components.IvidsIconButton
import com.kenjigames.ividsmusic.ui.components.IvidsPrimaryButton
import com.kenjigames.ividsmusic.ui.components.IvidsSwitch
import com.kenjigames.ividsmusic.ui.components.IvidsTonalPill
import com.kenjigames.ividsmusic.ui.components.LocalExpandedSubpageCollapse
import com.kenjigames.ividsmusic.ui.components.formatByteSize
import com.kenjigames.ividsmusic.ui.components.ividsHoverZoom
import com.kenjigames.ividsmusic.ui.components.ividsPressRipple
import com.kenjigames.ividsmusic.ui.components.rememberDelayedOnClick
import com.kenjigames.ividsmusic.ui.i18n.AppStrings
import com.kenjigames.ividsmusic.ui.i18n.LocalStrings
import com.kenjigames.ividsmusic.ui.i18n.SupportedLanguage
import com.kenjigames.ividsmusic.ui.navigation.SettingsSection
import com.kenjigames.ividsmusic.ui.theme.IvidsColorTokens
import com.kenjigames.ividsmusic.ui.theme.LocalLayoutMetrics
import com.kenjigames.ividsmusic.ui.theme.tvFocusable
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

private val UI_SCALE_PRESETS = listOf(0.75f, 0.90f, 1.00f, 1.10f, 1.25f, 1.50f)

/**
 * Declarative specification for an entry rendered in the main [SettingsScreen] list.
 * Each subtype represents a distinct row role keyed uniquely for LazyColumn diffing.
 */
private sealed interface SettingsItemSpec {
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
private data class SettingsOptionSpec<T>(
    val value: T,
    val label: String,
    val selected: Boolean
)

/**
 * Renders the flat, borderless YouTube-style Settings list directly on the dark stage, navigating
 * via [onOpenSection] to right-sliding push sub-pages without popup dialogs.
 */
@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel,
    onOpenSection: (SettingsSection) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val state by viewModel.uiState.collectAsState()
    val errorEntries by AppErrorLog.entries.collectAsState()
    val strings = LocalStrings.current
    val metrics = LocalLayoutMetrics.current

    LaunchedEffect(Unit) {
        viewModel.refreshAudioCacheSize()
    }

    if (state.showClearCacheConfirm) {
        ConfirmationDialog(
            title = strings["clear_cache"],
            message = strings["clear_cache_desc"],
            confirmLabel = strings["confirm"],
            isDestructive = true,
            onConfirm = viewModel::clearAudioCache,
            onDismiss = { viewModel.setClearCacheConfirmOpen(false) }
        )
    }

    if (state.showClearDiscoveryCacheConfirm) {
        ConfirmationDialog(
            title = strings["clear_discovery_cache"],
            message = strings["clear_discovery_cache_desc"],
            confirmLabel = strings["confirm"],
            isDestructive = true,
            onConfirm = viewModel::clearDiscoveryCache,
            onDismiss = { viewModel.setClearDiscoveryCacheConfirmOpen(false) }
        )
    }

    if (state.showClearHistoryConfirm) {
        ConfirmationDialog(
            title = strings["clear_history"],
            message = strings["clear_history_desc"],
            confirmLabel = strings["confirm"],
            isDestructive = true,
            onConfirm = viewModel::confirmClearHistory,
            onDismiss = { viewModel.setClearHistoryConfirmOpen(false) }
        )
    }

    if (state.showResetScoresConfirm) {
        ConfirmationDialog(
            title = strings["clear_scores"],
            message = strings["clear_scores_desc"],
            confirmLabel = strings["confirm"],
            isDestructive = true,
            onConfirm = viewModel::confirmResetScores,
            onDismiss = { viewModel.setResetScoresConfirmOpen(false) }
        )
    }

    if (state.showResetDefaultsConfirm) {
        ConfirmationDialog(
            title = strings["reset_defaults"],
            message = strings["reset_defaults_desc"],
            confirmLabel = strings["confirm"],
            isDestructive = true,
            onConfirm = viewModel::confirmResetDefaults,
            onDismiss = { viewModel.setResetDefaultsConfirmOpen(false) }
        )
    }

    val rowHPad = 24.dp
    val (updateStatusText, updateStatusColor) = when (val upd = state.updateState) {
        is AppUpdateState.Idle -> "${strings["version"]} ${state.appVersion}" to IvidsColorTokens.SlateMuted
        is AppUpdateState.Checking -> strings[upd.statusKey] to IvidsColorTokens.ChalkInk
        is AppUpdateState.UpToDate -> strings["up_to_date"] to IvidsColorTokens.SuccessMint
        is AppUpdateState.Available -> {
            val header = if (upd.isDeveloperBuild) strings["update_main_available"] else strings["update_title"]
            "$header (${upd.version})" to IvidsColorTokens.ChalkInk
        }
        is AppUpdateState.Downloading -> "${(upd.progress * 100).roundToInt()}%" to IvidsColorTokens.ChalkInk
        is AppUpdateState.ReadyToInstall -> strings[upd.message] to IvidsColorTokens.SuccessMint
        is AppUpdateState.Error -> upd.message to IvidsColorTokens.DangerCoral
    }

    val settingsItems: List<SettingsItemSpec> = listOf(
        SettingsItemSpec.Header(key = "sec_appearance", title = strings["appearance"]),
        SettingsItemSpec.Navigation(
            key = "row_language",
            icon = Icons.Rounded.Language,
            title = strings["language"],
            subtitle = state.language.displayName,
            onClick = { onOpenSection(SettingsSection.LANGUAGE) }
        ),
        SettingsItemSpec.Navigation(
            key = "row_scale",
            icon = Icons.Rounded.ZoomOutMap,
            title = strings["interface_scale"],
            subtitle = "${(state.uiScale * 100).roundToInt()}%",
            onClick = { onOpenSection(SettingsSection.INTERFACE_SCALE) }
        ),
        SettingsItemSpec.Toggle(
            key = "row_tint",
            icon = Icons.Rounded.AutoAwesome,
            title = strings["dynamic_tint"],
            checked = state.dynamicTintEnabled,
            onCheckedChange = viewModel::setDynamicTintEnabled
        ),
        SettingsItemSpec.Divider(key = "div_audio"),
        SettingsItemSpec.Header(key = "sec_audio", title = strings["home_quality"]),
        SettingsItemSpec.Navigation(
            key = "row_quality",
            icon = Icons.Rounded.GraphicEq,
            title = strings["default_quality"],
            subtitle = state.defaultQuality.label,
            onClick = { onOpenSection(SettingsSection.AUDIO_QUALITY) }
        ),
        SettingsItemSpec.Navigation(
            key = "row_equalizer",
            icon = Icons.Rounded.Equalizer,
            title = strings["equalizer"],
            subtitle = formatEqualizerLabel(state.equalizerPreset, strings),
            onClick = { onOpenSection(SettingsSection.EQUALIZER) }
        ),
        SettingsItemSpec.Navigation(
            key = "row_crossfade",
            icon = Icons.AutoMirrored.Rounded.CompareArrows,
            title = strings["crossfade"],
            subtitle = if (state.crossfadeSeconds <= 0) strings["off"] else "${state.crossfadeSeconds}s",
            onClick = { onOpenSection(SettingsSection.CROSSFADE) }
        ),
        SettingsItemSpec.Toggle(
            key = "row_autoplay",
            icon = Icons.Rounded.AutoAwesome,
            title = strings["autoplay_radio"],
            subtitle = strings["autoplay_radio_desc"],
            checked = state.autoplayEnabled,
            onCheckedChange = viewModel::setAutoplayEnabled
        ),
        *(if (state.isDesktop) {
            arrayOf(
                SettingsItemSpec.Toggle(
                    key = "row_tray_close",
                    icon = Icons.Rounded.DesktopWindows,
                    title = strings["minimize_to_tray"],
                    subtitle = strings["minimize_to_tray_desc"],
                    checked = state.minimizeToTrayOnClose,
                    onCheckedChange = viewModel::setMinimizeToTrayOnClose
                ),
                SettingsItemSpec.Toggle(
                    key = "row_discord_rpc",
                    icon = Icons.Rounded.Sensors,
                    title = strings["discord_rpc"],
                    subtitle = strings["discord_rpc_desc"],
                    checked = state.discordRichPresenceEnabled,
                    onCheckedChange = viewModel::setDiscordRichPresenceEnabled
                )
            )
        } else {
            emptyArray()
        }),
        SettingsItemSpec.Divider(key = "div_updates"),
        SettingsItemSpec.Header(key = "sec_updates", title = strings["update"]),
        SettingsItemSpec.Navigation(
            key = "row_update_mode",
            icon = Icons.Rounded.Tune,
            title = strings["update_mode"],
            subtitle = formatUpdateModeLabel(state.updateMode, strings),
            onClick = { onOpenSection(SettingsSection.UPDATE_MODE) }
        ),
        SettingsItemSpec.Action(
            key = "row_check_updates",
            icon = Icons.Rounded.SystemUpdate,
            title = strings["check_updates"],
            subtitle = updateStatusText,
            subtitleColor = updateStatusColor,
            trailing = if (state.updateState is AppUpdateState.Available) {
                {
                    IvidsPrimaryButton(
                        onClick = viewModel::downloadAndInstallUpdate,
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                    ) {
                        Text(strings["update_now"], style = MaterialTheme.typography.labelMedium, color = IvidsColorTokens.ObsidianStage)
                    }
                }
            } else {
                null
            },
            extraContent = if (state.updateState is AppUpdateState.Downloading) {
                val downloading = state.updateState as AppUpdateState.Downloading
                {
                    LinearProgressIndicator(
                        progress = { downloading.progress },
                        color = IvidsColorTokens.ChalkInk,
                        trackColor = IvidsColorTokens.RecessedTrough,
                        modifier = Modifier.fillMaxWidth().padding(top = 6.dp).clip(CircleShape)
                    )
                }
            } else {
                null
            },
            onClick = if (state.updateState is AppUpdateState.Available) {
                viewModel::downloadAndInstallUpdate
            } else {
                viewModel::checkForUpdates
            }
        ),
        SettingsItemSpec.Divider(key = "div_data"),
        SettingsItemSpec.Header(key = "sec_data", title = strings["data_management"]),
        SettingsItemSpec.Action(
            key = "row_export_backup",
            icon = Icons.Rounded.Backup,
            title = strings["export_backup"],
            subtitle = strings["export_backup_desc"],
            onClick = viewModel::exportLibraryBackup
        ),
        SettingsItemSpec.Action(
            key = "row_import_backup",
            icon = Icons.Rounded.Restore,
            title = strings["import_backup"],
            subtitle = strings["import_backup_desc"],
            onClick = viewModel::importLibraryBackup
        ),
        SettingsItemSpec.Action(
            key = "row_clear_cache",
            icon = Icons.Rounded.DeleteSweep,
            title = strings["clear_cache"],
            subtitle = strings.format("cache_size_label", "size" to formatByteSize(state.audioCacheBytes)),
            isDestructive = true,
            onClick = { viewModel.setClearCacheConfirmOpen(true) }
        ),
        SettingsItemSpec.Action(
            key = "row_clear_discovery_cache",
            icon = Icons.Rounded.DeleteSweep,
            title = strings["clear_discovery_cache"],
            subtitle = strings["clear_discovery_cache_desc"],
            isDestructive = true,
            onClick = { viewModel.setClearDiscoveryCacheConfirmOpen(true) }
        ),
        SettingsItemSpec.Action(
            key = "row_clear_history",
            icon = Icons.Rounded.History,
            title = strings["clear_history"],
            isDestructive = true,
            onClick = { viewModel.setClearHistoryConfirmOpen(true) }
        ),
        SettingsItemSpec.Action(
            key = "row_clear_scores",
            icon = Icons.Rounded.DeleteSweep,
            title = strings["clear_scores"],
            isDestructive = true,
            onClick = { viewModel.setResetScoresConfirmOpen(true) }
        ),
        SettingsItemSpec.Action(
            key = "row_reset_defaults",
            icon = Icons.Rounded.RestartAlt,
            title = strings["reset_defaults"],
            isDestructive = true,
            onClick = { viewModel.setResetDefaultsConfirmOpen(true) }
        ),
        SettingsItemSpec.Divider(key = "div_developer"),
        SettingsItemSpec.Header(key = "sec_developer", title = strings["developer_settings"]),
        SettingsItemSpec.Navigation(
            key = "row_error_log",
            icon = Icons.Rounded.BugReport,
            title = strings["error_log"],
            subtitle = strings.format("error_log_count", "count" to errorEntries.size.toString()),
            onClick = { onOpenSection(SettingsSection.ERROR_LOG) }
        ),
        SettingsItemSpec.Divider(key = "div_about")
    )

    FramedScreenContainer(
        maxWidth = 760.dp,
        modifier = modifier.fillMaxSize()
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(if (metrics.useDesktopPointerStyle) 4.dp else 0.dp),
            contentPadding = PaddingValues(
                top = if (metrics.isCompactMobile) 14.dp else 24.dp,
                bottom = metrics.contentBottomClearance
            )
        ) {
            item(key = "settings_title") {
                Text(
                    text = strings["settings"],
                    style = MaterialTheme.typography.headlineMedium,
                    color = IvidsColorTokens.ChalkInk,
                    modifier = Modifier.padding(horizontal = rowHPad, vertical = 8.dp)
                )
            }

            items(settingsItems, key = { it.key }) { spec ->
                SettingsItemRow(spec = spec, horizontalPadding = rowHPad)
            }

            item(key = "sec_about") {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = rowHPad, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = strings["about"],
                        style = MaterialTheme.typography.labelLarge,
                        color = IvidsColorTokens.SlateMuted
                    )
                    Text(
                        text = "IVIDS Music • v${state.appVersion} • KenjiGames • ISC License",
                        style = MaterialTheme.typography.bodySmall,
                        color = IvidsColorTokens.SlateSubtle
                    )
                }
            }
        }
    }
}

/**
 * Displays a focused subpage for a single [SettingsSection] from [SettingsViewModel], rendering
 * an inline collapse button via [LocalExpandedSubpageCollapse] when expanded and sliding back
 * cleanly via [onNavigateBack].
 */
@Composable
fun SettingsDetailScreen(
    section: SettingsSection,
    viewModel: SettingsViewModel,
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val state by viewModel.uiState.collectAsState()
    val errorEntries by AppErrorLog.entries.collectAsState()
    val clipboardManager = LocalClipboardManager.current
    val strings = LocalStrings.current
    val metrics = LocalLayoutMetrics.current
    val onCollapseSubpage = LocalExpandedSubpageCollapse.current
    val rowHPad = 24.dp
    val scope = rememberCoroutineScope()
    var pendingCommit by remember(section) { mutableStateOf(false) }

    val pageTitle = when (section) {
        SettingsSection.LANGUAGE -> strings["language"]
        SettingsSection.INTERFACE_SCALE -> strings["interface_scale"]
        SettingsSection.AUDIO_QUALITY -> strings["default_quality"]
        SettingsSection.EQUALIZER -> strings["equalizer"]
        SettingsSection.CROSSFADE -> strings["crossfade"]
        SettingsSection.UPDATE_MODE -> strings["update_mode"]
        SettingsSection.ERROR_LOG -> strings["error_log"]
    }

    /** Commits [applySelection] immediately and slides back cleanly after 90ms visual feedback. */
    fun commitAndPop(applySelection: () -> Unit) {
        if (pendingCommit) return
        pendingCommit = true
        applySelection()
        scope.launch {
            delay(90L)
            onNavigateBack()
        }
    }

    FramedScreenContainer(
        maxWidth = 760.dp,
        modifier = modifier.fillMaxSize()
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(if (metrics.useDesktopPointerStyle) 4.dp else 0.dp),
            contentPadding = PaddingValues(
                top = if (metrics.isCompactMobile) 14.dp else 24.dp,
                bottom = metrics.contentBottomClearance
            )
        ) {
            item(key = "detail_title") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = rowHPad, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = pageTitle,
                        style = MaterialTheme.typography.headlineMedium,
                        color = IvidsColorTokens.ChalkInk,
                        modifier = Modifier.weight(1f)
                    )
                    if (onCollapseSubpage != null) {
                        IvidsExpandedSubpageCollapseButton(onCollapse = onCollapseSubpage)
                    }
                }
            }

            when (section) {
                SettingsSection.LANGUAGE -> item(key = "radio_language") {
                    SettingsRadioList(
                        options = SupportedLanguage.entries.map { lang ->
                            SettingsOptionSpec(lang, lang.displayName, lang == state.language)
                        },
                        horizontalPadding = rowHPad,
                        onSelect = { lang -> commitAndPop { viewModel.selectLanguage(lang) } }
                    )
                }
                SettingsSection.INTERFACE_SCALE -> {
                    val closestScale = UI_SCALE_PRESETS.minByOrNull { abs(it - state.uiScale) } ?: 1.0f
                    item(key = "radio_scale") {
                        SettingsRadioList(
                            options = UI_SCALE_PRESETS.map { preset ->
                                SettingsOptionSpec(preset, "${(preset * 100).roundToInt()}%", preset == closestScale)
                            },
                            horizontalPadding = rowHPad,
                            onSelect = { preset -> commitAndPop { viewModel.setUiScale(preset) } }
                        )
                    }
                }
                SettingsSection.AUDIO_QUALITY -> item(key = "radio_quality") {
                    SettingsRadioList(
                        options = AudioQuality.entries.map { quality ->
                            SettingsOptionSpec(quality, quality.label, quality == state.defaultQuality)
                        },
                        horizontalPadding = rowHPad,
                        onSelect = { quality -> commitAndPop { viewModel.setDefaultDownloadQuality(quality) } }
                    )
                }
                SettingsSection.EQUALIZER -> item(key = "radio_equalizer") {
                    SettingsRadioList(
                        options = EqualizerPreset.entries.map { preset ->
                            SettingsOptionSpec(preset, formatEqualizerLabel(preset, strings), preset == state.equalizerPreset)
                        },
                        horizontalPadding = rowHPad,
                        onSelect = { preset -> commitAndPop { viewModel.setEqualizerPreset(preset) } }
                    )
                }
                SettingsSection.CROSSFADE -> item(key = "radio_crossfade") {
                    val options = listOf(0, 2, 4, 6, 8)
                    SettingsRadioList(
                        options = options.map { sec ->
                            val label = if (sec == 0) strings["off"] else "${sec}s"
                            SettingsOptionSpec(sec, label, sec == state.crossfadeSeconds)
                        },
                        horizontalPadding = rowHPad,
                        onSelect = { sec -> commitAndPop { viewModel.setCrossfadeSeconds(sec) } }
                    )
                }
                SettingsSection.UPDATE_MODE -> item(key = "radio_update_mode") {
                    SettingsRadioList(
                        options = UpdateMode.entries.map { mode ->
                            SettingsOptionSpec(mode, formatUpdateModeLabel(mode, strings), mode == state.updateMode)
                        },
                        horizontalPadding = rowHPad,
                        onSelect = { mode -> commitAndPop { viewModel.setUpdateMode(mode) } }
                    )
                }
                SettingsSection.ERROR_LOG -> {
                    item(key = "error_log_actions") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = rowHPad, vertical = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IvidsPrimaryButton(
                                onClick = {
                                    clipboardManager.setText(AnnotatedString(AppErrorLog.formatAll(errorEntries)))
                                    viewModel.notifyStatus(strings["copied_to_clipboard"])
                                },
                                enabled = errorEntries.isNotEmpty(),
                                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 9.dp)
                            ) {
                                Icon(Icons.Rounded.ContentCopy, null, tint = IvidsColorTokens.ObsidianStage, modifier = Modifier.size(16.dp))
                                Text(strings["copy_all"], style = MaterialTheme.typography.labelLarge, color = IvidsColorTokens.ObsidianStage)
                            }
                            IvidsTonalPill(
                                onClick = { AppErrorLog.clear() },
                                enabled = errorEntries.isNotEmpty(),
                                hoverStyle = IvidsHoverStyle.DESTRUCTIVE,
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 9.dp)
                            ) {
                                Text(strings["clear_log"], style = MaterialTheme.typography.labelLarge, color = IvidsColorTokens.DangerCoral)
                            }
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                    }
                    if (errorEntries.isEmpty()) {
                        item(key = "error_log_empty") {
                            Text(
                                text = strings["error_log_empty"],
                                style = MaterialTheme.typography.bodyMedium,
                                color = IvidsColorTokens.SlateMuted,
                                modifier = Modifier.padding(horizontal = rowHPad, vertical = 14.dp)
                            )
                        }
                    } else {
                        items(errorEntries, key = { it.id }) { entry ->
                            androidx.compose.material3.Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = Color(0x14FFFFFF),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = rowHPad, vertical = 5.dp)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(start = 14.dp, end = 8.dp, top = 10.dp, bottom = 10.dp),
                                    verticalAlignment = Alignment.Top,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    SelectionContainer(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = entry.message,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = IvidsColorTokens.ChalkInk
                                        )
                                    }
                                    IvidsIconButton(
                                        onClick = {
                                            clipboardManager.setText(AnnotatedString(entry.message))
                                            viewModel.notifyStatus(strings["copied_to_clipboard"])
                                        },
                                        size = 34.dp
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.ContentCopy,
                                            contentDescription = strings["copy"],
                                            tint = IvidsColorTokens.ChalkInk,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Dispatches a declarative [SettingsItemSpec] to its corresponding settings list composable
 * while applying consistent [horizontalPadding] across headers, rows, and dividers.
 */
@Composable
private fun SettingsItemRow(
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
private fun <T> SettingsRadioList(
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
private fun SettingsSectionHeader(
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
private fun SettingsListRow(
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
private fun SettingsRadioRow(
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
private fun formatUpdateModeLabel(mode: UpdateMode, strings: AppStrings): String = when (mode) {
    UpdateMode.AUTO -> strings["update_mode_auto"]
    UpdateMode.MANUAL -> strings["update_mode_manual"]
    UpdateMode.OFF -> strings["update_mode_off"]
    UpdateMode.DEVELOPER -> strings["update_mode_developer"]
}

/** Maps an [EqualizerPreset] enum value to its localized label in [AppStrings]. */
private fun formatEqualizerLabel(preset: EqualizerPreset, strings: AppStrings): String = when (preset) {
    EqualizerPreset.FLAT -> strings["eq_flat"]
    EqualizerPreset.BASS_BOOST -> strings["eq_bass_boost"]
    EqualizerPreset.VOCAL_CLARITY -> strings["eq_vocal_clarity"]
    EqualizerPreset.ELECTRONIC -> strings["eq_electronic"]
    EqualizerPreset.ROCK -> strings["eq_rock"]
    EqualizerPreset.LATE_NIGHT -> strings["eq_late_night"]
}

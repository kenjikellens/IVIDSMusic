package com.kenjigames.ividsmusic.ui.screens.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.CompareArrows
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.BugReport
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
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.kenjigames.ividsmusic.platform.AppUpdateState
import com.kenjigames.ividsmusic.ui.components.AppErrorLog
import com.kenjigames.ividsmusic.ui.components.ConfirmationDialog
import com.kenjigames.ividsmusic.ui.components.FramedScreenContainer
import com.kenjigames.ividsmusic.ui.components.IvidsPrimaryButton
import com.kenjigames.ividsmusic.ui.components.formatByteSize
import com.kenjigames.ividsmusic.ui.i18n.LocalStrings
import com.kenjigames.ividsmusic.ui.navigation.SettingsSection
import com.kenjigames.ividsmusic.ui.theme.IvidsColorTokens
import com.kenjigames.ividsmusic.ui.theme.LocalLayoutMetrics
import kotlin.math.roundToInt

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

    state.confirmation?.let { action ->
        ConfirmationDialog(
            title = strings[action.titleKey],
            message = strings[action.titleKey + "_desc"],
            confirmLabel = strings["confirm"],
            isDestructive = true,
            onConfirm = { viewModel.confirm(action) },
            onDismiss = { viewModel.requestConfirmation(null) }
        )
    }

    fun description(key: String) = if (metrics.isCompactMobile) null else strings[key]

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
            subtitle = description("autoplay_radio_desc"),
            checked = state.autoplayEnabled,
            onCheckedChange = viewModel::setAutoplayEnabled
        ),
        *(if (state.isDesktop && !metrics.isCompactMobile) {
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
            subtitle = description("export_backup_desc"),
            onClick = viewModel::exportLibraryBackup
        ),
        SettingsItemSpec.Action(
            key = "row_import_backup",
            icon = Icons.Rounded.Restore,
            title = strings["import_backup"],
            subtitle = description("import_backup_desc"),
            onClick = viewModel::importLibraryBackup
        ),
        SettingsItemSpec.Action(
            key = "row_clear_cache",
            icon = Icons.Rounded.DeleteSweep,
            title = strings["clear_cache"],
            subtitle = strings.format("cache_size_label", "size" to formatByteSize(state.audioCacheBytes)),
            isDestructive = true,
            onClick = { viewModel.requestConfirmation(SettingsConfirmationAction.ClearCache) }
        ),
        SettingsItemSpec.Action(
            key = "row_clear_discovery_cache",
            icon = Icons.Rounded.DeleteSweep,
            title = strings["clear_discovery_cache"],
            subtitle = description("clear_discovery_cache_desc"),
            isDestructive = true,
            onClick = { viewModel.requestConfirmation(SettingsConfirmationAction.ClearDiscoveryCache) }
        ),
        SettingsItemSpec.Action(
            key = "row_clear_history",
            icon = Icons.Rounded.History,
            title = strings["clear_history"],
            isDestructive = true,
            onClick = { viewModel.requestConfirmation(SettingsConfirmationAction.ClearHistory) }
        ),
        SettingsItemSpec.Action(
            key = "row_clear_scores",
            icon = Icons.Rounded.DeleteSweep,
            title = strings["clear_scores"],
            isDestructive = true,
            onClick = { viewModel.requestConfirmation(SettingsConfirmationAction.ResetScores) }
        ),
        SettingsItemSpec.Action(
            key = "row_reset_defaults",
            icon = Icons.Rounded.RestartAlt,
            title = strings["reset_defaults"],
            isDestructive = true,
            onClick = { viewModel.requestConfirmation(SettingsConfirmationAction.ResetDefaults) }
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
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(
                    top = if (metrics.isCompactMobile) 14.dp else 24.dp,
                    bottom = metrics.contentBottomClearance
                ),
            verticalArrangement = Arrangement.spacedBy(if (metrics.useDesktopPointerStyle) 4.dp else 0.dp)
        ) {
            if (!metrics.hasMobileTopHeader) {
                Text(
                    text = strings["settings"],
                    style = MaterialTheme.typography.headlineMedium,
                    color = IvidsColorTokens.ChalkInk,
                    modifier = Modifier.padding(horizontal = rowHPad, vertical = 8.dp)
                )
            }

            settingsItems.forEach { spec ->
                key(spec.key) {
                    SettingsItemRow(spec = spec, horizontalPadding = rowHPad)
                }
            }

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

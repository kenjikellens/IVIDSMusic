package com.kenjigames.ividsmusic.ui.screens.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import com.kenjigames.ividsmusic.domain.model.AudioQuality
import com.kenjigames.ividsmusic.domain.model.EqualizerPreset
import com.kenjigames.ividsmusic.domain.model.UpdateMode
import com.kenjigames.ividsmusic.ui.components.AppErrorLog
import com.kenjigames.ividsmusic.ui.components.FramedScreenContainer
import com.kenjigames.ividsmusic.ui.components.IvidsExpandedSubpageCollapseButton
import com.kenjigames.ividsmusic.ui.components.IvidsHoverStyle
import com.kenjigames.ividsmusic.ui.components.IvidsIconButton
import com.kenjigames.ividsmusic.ui.components.IvidsPrimaryButton
import com.kenjigames.ividsmusic.ui.components.IvidsTonalPill
import com.kenjigames.ividsmusic.ui.components.LocalExpandedSubpageCollapse
import com.kenjigames.ividsmusic.ui.i18n.LocalStrings
import com.kenjigames.ividsmusic.ui.i18n.SupportedLanguage
import com.kenjigames.ividsmusic.ui.navigation.SettingsSection
import com.kenjigames.ividsmusic.ui.shell.AdaptiveSubpage
import com.kenjigames.ividsmusic.ui.theme.IvidsColorTokens
import com.kenjigames.ividsmusic.ui.theme.LocalLayoutMetrics
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

internal fun settingsDetailPage(
    section: SettingsSection,
    viewModel: SettingsViewModel,
    onBack: () -> Unit
) = AdaptiveSubpage { sidebar, modifier ->
    SettingsDetailScreen(section, viewModel, sidebar?.onBack ?: onBack, modifier)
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

            when (section) {
                SettingsSection.LANGUAGE -> SettingsRadioList(
                    options = SupportedLanguage.entries.map { lang ->
                        SettingsOptionSpec(lang, lang.displayName, lang == state.language)
                    },
                    horizontalPadding = rowHPad,
                    onSelect = { lang -> commitAndPop { viewModel.selectLanguage(lang) } }
                )
                SettingsSection.INTERFACE_SCALE -> {
                    val closestScale = UI_SCALE_PRESETS.minByOrNull { abs(it - state.uiScale) } ?: 1.0f
                    SettingsRadioList(
                        options = UI_SCALE_PRESETS.map { preset ->
                            SettingsOptionSpec(preset, "${(preset * 100).roundToInt()}%", preset == closestScale)
                        },
                        horizontalPadding = rowHPad,
                        onSelect = { preset -> commitAndPop { viewModel.setUiScale(preset) } }
                    )
                }
                SettingsSection.AUDIO_QUALITY -> SettingsRadioList(
                    options = AudioQuality.entries.map { quality ->
                        SettingsOptionSpec(quality, quality.label, quality == state.defaultQuality)
                    },
                    horizontalPadding = rowHPad,
                    onSelect = { quality -> commitAndPop { viewModel.setDefaultDownloadQuality(quality) } }
                )
                SettingsSection.EQUALIZER -> SettingsRadioList(
                    options = EqualizerPreset.entries.map { preset ->
                        SettingsOptionSpec(preset, formatEqualizerLabel(preset, strings), preset == state.equalizerPreset)
                    },
                    horizontalPadding = rowHPad,
                    onSelect = { preset -> commitAndPop { viewModel.setEqualizerPreset(preset) } }
                )
                SettingsSection.CROSSFADE -> {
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
                SettingsSection.UPDATE_MODE -> SettingsRadioList(
                    options = UpdateMode.entries.map { mode ->
                        SettingsOptionSpec(mode, formatUpdateModeLabel(mode, strings), mode == state.updateMode)
                    },
                    horizontalPadding = rowHPad,
                    onSelect = { mode -> commitAndPop { viewModel.setUpdateMode(mode) } }
                )
                SettingsSection.ERROR_LOG -> {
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
                    if (errorEntries.isEmpty()) {
                        Text(
                            text = strings["error_log_empty"],
                            style = MaterialTheme.typography.bodyMedium,
                            color = IvidsColorTokens.SlateMuted,
                            modifier = Modifier.padding(horizontal = rowHPad, vertical = 14.dp)
                        )
                    } else {
                        errorEntries.forEach { entry ->
                            key(entry.id) {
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
}

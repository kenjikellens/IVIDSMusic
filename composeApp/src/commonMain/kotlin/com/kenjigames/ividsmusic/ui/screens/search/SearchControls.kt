package com.kenjigames.ividsmusic.ui.screens.search

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kenjigames.ividsmusic.domain.model.SearchFilterType
import com.kenjigames.ividsmusic.ui.components.IvidsSegmentChip
import com.kenjigames.ividsmusic.ui.components.IvidsSegmentedBar
import com.kenjigames.ividsmusic.ui.components.IvidsSwitch
import com.kenjigames.ividsmusic.ui.components.IvidsTonalPill
import com.kenjigames.ividsmusic.ui.components.ividsSearchFieldColors
import com.kenjigames.ividsmusic.ui.i18n.LocalStrings
import com.kenjigames.ividsmusic.ui.theme.IvidsColorTokens
import com.kenjigames.ividsmusic.ui.theme.IvidsTextStyles
import com.kenjigames.ividsmusic.ui.theme.LocalLayoutMetrics
import com.kenjigames.ividsmusic.ui.theme.tvFocusable

/**
 * Renders the search input (on Mobile and Android TV, since Desktop uses [DesktopTopBar]), unified text
 * filter pills including the Release Year pill, and the collapsible year range panel.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SearchControlsHeader(
    state: SearchUiState,
    isCompactMobile: Boolean,
    showYearPanel: Boolean,
    gutter: androidx.compose.ui.unit.Dp,
    onQueryChange: (String) -> Unit,
    onSubmitQuery: (String) -> Unit,
    onSelectFilter: (SearchFilterType) -> Unit,
    onToggleYearPanel: () -> Unit,
    onYearFilterEnabledChange: (Boolean) -> Unit,
    onYearRangeChange: (ClosedFloatingPointRange<Float>) -> Unit
) {
    val strings = LocalStrings.current
    val isTvMode = LocalLayoutMetrics.current.isTvMode
    Column(
        modifier = Modifier.padding(horizontal = gutter),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        if (isCompactMobile || isTvMode) {
            OutlinedTextField(
                value = state.query,
                onValueChange = onQueryChange,
                placeholder = { Text(strings["search_placeholder"], color = IvidsColorTokens.SlateMuted) },
                leadingIcon = { Icon(Icons.Rounded.Search, null, tint = IvidsColorTokens.SlateMuted) },
                trailingIcon = {
                    if (state.query.isNotEmpty()) {
                        IconButton(
                            onClick = { onQueryChange("") },
                            modifier = Modifier.pointerHoverIcon(PointerIcon.Hand)
                        ) {
                            Icon(Icons.Rounded.Close, strings["close"], tint = IvidsColorTokens.SlateMuted)
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { onSubmitQuery(state.query) }),
                colors = ividsSearchFieldColors(),
                modifier = Modifier.fillMaxWidth().tvFocusable(shape = RoundedCornerShape(16.dp))
            )
        }

        IvidsSegmentedBar(
            items = SearchFilterType.entries,
            selected = state.filterType,
            labelProvider = { type ->
                when (type) {
                    SearchFilterType.ALL -> strings["filter_all"]
                    SearchFilterType.SONG -> strings["songs"]
                    SearchFilterType.ARTIST -> strings["artists"]
                    SearchFilterType.ALBUM -> strings["albums"]
                }
            },
            onSelect = onSelectFilter,
            trailingContent = {
                val yearPillLabel = if (state.yearFilterEnabled) {
                    "${state.yearRange.start.toInt()}–${state.yearRange.endInclusive.toInt()}"
                } else {
                    strings["year_filter_short"]
                }
                IvidsSegmentChip(
                    label = yearPillLabel,
                    selected = state.yearFilterEnabled || showYearPanel,
                    onClick = onToggleYearPanel
                )
            }
        )

        AnimatedVisibility(visible = showYearPanel) {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = IvidsColorTokens.GlassSurface
            ) {
                Column(modifier = Modifier.padding(18.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "${strings["year_filter"]}: ${
                                if (state.yearFilterEnabled) {
                                    "${state.yearRange.start.toInt()} – ${state.yearRange.endInclusive.toInt()}"
                                } else {
                                    strings["any_year"]
                                }
                            }",
                            style = IvidsTextStyles.tabularBadge(),
                            color = IvidsColorTokens.ChalkInk
                        )
                        IvidsSwitch(
                            checked = state.yearFilterEnabled,
                            onCheckedChange = onYearFilterEnabledChange
                        )
                    }
                    RangeSlider(
                        value = state.yearRange,
                        onValueChange = onYearRangeChange,
                        valueRange = 1950f..2026f,
                        colors = SliderDefaults.colors(
                            thumbColor = IvidsColorTokens.ChalkInk,
                            activeTrackColor = IvidsColorTokens.ChalkInk,
                            inactiveTrackColor = IvidsColorTokens.RecessedTrough
                        )
                    )
                }
            }
        }
    }
}

/**
 * Renders persisted recent search queries as removable tonal pills with a Clear action.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun RecentSearchesSection(
    recentSearches: List<String>,
    gutter: androidx.compose.ui.unit.Dp,
    onSelectRecent: (String) -> Unit,
    onRemoveRecent: (String) -> Unit,
    onClearRecent: () -> Unit
) {
    val strings = LocalStrings.current
    Column(
        modifier = Modifier.padding(horizontal = gutter),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = strings["recent_searches"],
                style = MaterialTheme.typography.titleMedium,
                color = IvidsColorTokens.ChalkInk
            )
            TextButton(onClick = onClearRecent) {
                Text(strings["clear_recent"], color = IvidsColorTokens.SlateMuted)
            }
        }
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            recentSearches.forEach { recent ->
                IvidsTonalPill(
                    onClick = { onSelectRecent(recent) },
                    baseColor = IvidsColorTokens.GlassSurface,
                    hoverColor = IvidsColorTokens.GlassHover,
                    contentPadding = PaddingValues(start = 12.dp, end = 8.dp, top = 7.dp, bottom = 7.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.History,
                        contentDescription = null,
                        tint = IvidsColorTokens.SlateMuted,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = recent,
                        style = MaterialTheme.typography.labelLarge,
                        color = IvidsColorTokens.ChalkInk,
                        maxLines = 1
                    )
                    IconButton(
                        onClick = { onRemoveRecent(recent) },
                        modifier = Modifier.size(20.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = strings["remove"],
                            tint = IvidsColorTokens.SlateMuted,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
            }
        }
    }
}

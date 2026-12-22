package com.kenjigames.ividsmusic.ui.shell

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import com.kenjigames.ividsmusic.ui.navigation.AppRoute
import com.kenjigames.ividsmusic.ui.screens.IvidsSubpage

internal class SidebarActions(
    val onBack: () -> Unit,
    val onExpand: () -> Unit,
    val onArtworkResolved: (String?) -> Unit
)

private val LocalSidebar = androidx.compose.runtime.staticCompositionLocalOf<SidebarActions?> { null }

internal class AdaptiveSubpage(
    private val content: @Composable (SidebarActions?, Modifier) -> Unit
) : IvidsSubpage {
    @Composable
    override fun Render(isSidebar: Boolean, modifier: Modifier) {
        content(if (isSidebar) checkNotNull(LocalSidebar.current) else null, modifier)
    }
}

@Composable
internal fun DesktopSubpagePreviewHost(
    route: AppRoute,
    sheetWidth: Dp,
    page: IvidsSubpage,
    onBack: () -> Unit,
    onExpand: () -> Unit,
    onClose: () -> Unit
) {
    var artwork by remember(route) { mutableStateOf<String?>(null) }
    val actions = remember(route, onBack, onExpand) {
        SidebarActions(onBack, onExpand) { artwork = it }
    }
    DesktopFloatingSubpageCard(
        sheetWidth = sheetWidth,
        artworkUrl = artwork,
        onBack = onBack,
        onExpand = onExpand,
        onClose = onClose
    ) {
        CompositionLocalProvider(LocalSidebar provides actions) {
            androidx.compose.runtime.key(route) {
                page.Render(isSidebar = true, modifier = Modifier)
            }
        }
    }
}

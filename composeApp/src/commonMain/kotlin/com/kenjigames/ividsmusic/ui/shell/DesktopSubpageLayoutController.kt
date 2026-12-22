package com.kenjigames.ividsmusic.ui.shell

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kenjigames.ividsmusic.ui.navigation.AppRoute
import com.kenjigames.ividsmusic.ui.navigation.isSubpage

/** An explicit choice belongs to one navigation, even when the same route is opened again. */
internal class DesktopSubpageLayoutController(
    private val sequence: Long? = null,
    private val expanded: Boolean = false
) {
    fun expand(navigationSeq: Long) = DesktopSubpageLayoutController(navigationSeq, expanded = true)

    fun collapse(navigationSeq: Long) = DesktopSubpageLayoutController(navigationSeq, expanded = false)

    fun expandNext(navigationSeq: Long) = expand(navigationSeq + 1L)

    fun isExpanded(route: AppRoute?, navigationSeq: Long): Boolean = when {
        route == null || !route.isSubpage -> false
        sequence == navigationSeq -> expanded
        route is AppRoute.SongDetail -> !route.preferSidebarOnDesktop
        route is AppRoute.Lyrics -> !route.preferSidebarOnDesktop
        else -> false
    }

    fun backdrop(route: AppRoute?, stack: List<AppRoute>): AppRoute {
        val previous = stack.getOrNull(stack.lastIndex - 1)
        if (route is AppRoute.Lyrics && previous != null && previous.isSubpage && previous !is AppRoute.Lyrics) {
            return previous
        }
        return stack.lastOrNull { !it.isSubpage } ?: AppRoute.Home
    }

    fun sheetWidth(width: Dp, tv: Boolean = false): Dp =
        (width * (if (tv) 0.40f else 0.38f)).coerceIn(360.dp, 460.dp)

    fun expandedRail(width: Dp) = width >= 880.dp

    fun showCompanion(width: Dp, isExpanded: Boolean, hasTarget: Boolean, hasPreview: Boolean) =
        isExpanded && width >= 1000.dp && hasTarget && hasPreview
}

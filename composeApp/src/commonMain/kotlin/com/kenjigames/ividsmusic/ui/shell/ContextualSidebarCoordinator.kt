package com.kenjigames.ividsmusic.ui.shell

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.staticCompositionLocalOf
import com.kenjigames.ividsmusic.ui.navigation.AppRoute
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Immutable descriptor for the active Desktop companion sidebar route alongside an expanded detail screen.
 */
@Immutable
data class ContextualSidebarTarget(
    val route: AppRoute
)

/**
 * Coordinates the Desktop contextual sidebar loop (`Song -> Artist -> Popular Album -> Song`) without polluting
 * the navigation back-stack until the user explicitly expands or navigates into a companion entity.
 */
@Stable
class ContextualSidebarCoordinator {

    private val _companionTarget = MutableStateFlow<ContextualSidebarTarget?>(null)
    private var ownerRoute: AppRoute? = null
    private var dismissedForOwner: Boolean = false

    /** Observable companion route currently displayed in the non-blocking right sidebar card. */
    val companionTarget: StateFlow<ContextualSidebarTarget?> = _companionTarget.asStateFlow()

    /**
     * Synchronizes coordinator ownership with the currently active top [route], clearing stale companion state
     * whenever the user navigates to a different screen.
     */
    fun syncOwnerRoute(route: AppRoute) {
        if (ownerRoute == route) return
        ownerRoute = route
        dismissedForOwner = false
        _companionTarget.value = null
    }

    /**
     * Publishes [companion] when the current owner route satisfies [predicate] and has not been dismissed.
     */
    fun publishCompanionMatching(predicate: (AppRoute) -> Boolean, companion: AppRoute?) {
        val current = ownerRoute ?: return
        if (!predicate(current) || dismissedForOwner) return
        _companionTarget.value = companion?.let(::ContextualSidebarTarget)
    }

    /**
     * Switches the Album companion sidebar to [trackId] when the user selects a specific track on an album.
     * Re-shows the companion sidebar even if the user had previously dismissed the lead track preview.
     */
    fun openTrackInAlbumSidebar(predicate: (AppRoute) -> Boolean, trackId: String) {
        val current = ownerRoute ?: return
        if (!predicate(current)) return
        dismissedForOwner = false
        _companionTarget.value = ContextualSidebarTarget(
            AppRoute.SongDetail(trackId = trackId, preferSidebarOnDesktop = true)
        )
    }

    /**
     * Displays [route] in the companion sidebar for the current owner route without closing or
     * replacing the expanded main screen.
     */
    fun openInCompanionSidebar(route: AppRoute) {
        if (ownerRoute == null) return
        dismissedForOwner = false
        _companionTarget.value = ContextualSidebarTarget(route)
    }

    /**
     * Dismisses the companion sidebar for the current owner route until navigation changes or a track is selected.
     */
    fun dismiss() {
        dismissedForOwner = true
        _companionTarget.value = null
    }
}

/**
 * Provides the active [ContextualSidebarCoordinator] to expanded detail screens (`SongDetail`, `ArtistDetail`, `AlbumDetail`).
 */
val LocalContextualSidebarCoordinator = staticCompositionLocalOf<ContextualSidebarCoordinator?> { null }

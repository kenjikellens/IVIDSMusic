package com.kenjigames.ividsmusic.ui.navigation

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * Closed hierarchy of all navigation destinations across Mobile, Desktop, and Android TV shells.
 */
@Immutable
sealed interface AppRoute {
    /** Primary discovery feed showing genre charts, top artists, and top albums. */
    data object Home : AppRoute
    /** Personalized algorithmic recommendations view powered by local interest scores. */
    data object Recommended : AppRoute
    /** Search and browse view with category filters and release-year range slider. */
    data class Search(val initialQuery: String = "") : AppRoute
    /** Local library tabs for liked songs, saved albums, playlists, and recent history. */
    data object Library : AppRoute
    /** Local listener profile stats, edit modal, 20-track history, and top genre breakdown. */
    data object Profile : AppRoute
    /** Direct URL downloader, per-download bitrate selector, and offline saved files browser. */
    data object Downloader : AppRoute
    /** Appearance, 16-language picker, default download quality, update checker, and storage settings. */
    data object Settings : AppRoute
    /** Pushed sub-page inside Settings rendering flat YouTube-style selection options for [section]. */
    data class SettingsDetail(val section: SettingsSection) : AppRoute
    /** Artist profile, popular tracks, discography, and related artists screen. */
    data class ArtistDetail(val artistId: String, val artistName: String = "") : AppRoute
    /** Album cover, metadata, batch actions, and ordered tracklist screen. */
    data class AlbumDetail(val albumId: String) : AppRoute
    /** Detailed track view with queue/playlist/download actions and similar tracks. */
    data class SongDetail(
        val trackId: String,
        val preferSidebarOnDesktop: Boolean = false
    ) : AppRoute
    /** Custom user playlist detail supporting inline rename, reordering, removal, and deletion. */
    data class PlaylistDetail(val playlistId: Long) : AppRoute
    /** Dedicated genre page listing top tracks for [genreName]. */
    data class GenreDetail(val genreName: String) : AppRoute
    /** Active playback queue subpage supporting reorder, jump, autoplay radio, and clear actions. */
    data object Queue : AppRoute
    /** Interactive "For You" Interest Test subpage rendered in the Desktop sidebar or full screen. */
    data object TasteQuiz : AppRoute
    /** Dedicated synced or plain lyrics subpage for [trackId] supporting sidebar and full-screen modes. */
    data class Lyrics(
        val trackId: String,
        val preferSidebarOnDesktop: Boolean = true
    ) : AppRoute
}

/**
 * Returns `true` when this route represents a contextual detail/picker subpage suitable for
 * Desktop's docked right-side sheet overlay.
 */
val AppRoute.isSubpage: Boolean
    get() = this is AppRoute.SettingsDetail ||
        this is AppRoute.ArtistDetail ||
        this is AppRoute.AlbumDetail ||
        this is AppRoute.SongDetail ||
        this is AppRoute.PlaylistDetail ||
        this is AppRoute.Queue ||
        this is AppRoute.TasteQuiz ||
        this is AppRoute.Lyrics

/**
 * Enumerates push sub-pages reachable from [AppRoute.Settings] without modal popups.
 */
enum class SettingsSection {
    LANGUAGE, INTERFACE_SCALE, AUDIO_QUALITY, EQUALIZER, CROSSFADE, UPDATE_MODE, ERROR_LOG
}

/**
 * Enumerates top-level root navigation destinations rendered in the bottom bar or sidebar rail.
 */
enum class RootDestination {
    HOME, RECOMMENDED, SEARCH, LIBRARY, PROFILE, DOWNLOADER, SETTINGS
}

/**
 * Enumerates navigation transition directions so Mobile mode can animate forward pushes from the
 * right, back pops to the right, and root tab switches with a clean crossfade.
 */
enum class NavTransitionType {
    NONE, PUSH, POP, TAB
}

/**
 * Manages the immutable navigation back-stack and [NavTransitionType] for IVIDS Music screens
 * without platform-coupled Fragment/NavHost overhead.
 */
@Stable
class AppNavigator(initialRoute: AppRoute = AppRoute.Home) {

    private val _backStack = MutableStateFlow(listOf(initialRoute))
    private val _transitionType = MutableStateFlow(NavTransitionType.NONE)
    private val _navigationSeq = MutableStateFlow(0L)

    /** Observable stack of active routes where the last element is the visible screen. */
    val backStack: StateFlow<List<AppRoute>> = _backStack.asStateFlow()

    /** Observable direction of the most recent navigation event for mobile transitions. */
    val transitionType: StateFlow<NavTransitionType> = _transitionType.asStateFlow()

    /** Monotonic counter bumped on every [navigateTo] invocation so collapsed subpages re-expand reliably. */
    val navigationSeq: StateFlow<Long> = _navigationSeq.asStateFlow()

    /** Returns the currently active top route on the back-stack. */
    val currentRoute: AppRoute
        get() = _backStack.value.lastOrNull() ?: AppRoute.Home

    /**
     * Pushes [route] onto the back-stack as a [NavTransitionType.PUSH], deduplicating consecutive
     * identical routes when [singleTop] is true while always bumping [navigationSeq] for shell expansion state.
     */
    fun navigateTo(route: AppRoute, singleTop: Boolean = true) {
        var pushed = false
        _backStack.update { stack ->
            val current = stack.lastOrNull()
            if (singleTop && current == route) {
                stack
            } else {
                pushed = true
                (stack + route).takeLast(32)
            }
        }
        _navigationSeq.update { it + 1L }
        if (pushed) {
            _transitionType.value = NavTransitionType.PUSH
        }
    }

    /**
     * Switches directly to a primary root tab with [NavTransitionType.TAB], collapsing any nested
     * detail stack underneath it.
     */
    fun switchRootTab(route: AppRoute) {
        if (_backStack.value.size == 1 && _backStack.value.firstOrNull() == route) return
        _transitionType.value = NavTransitionType.TAB
        _backStack.value = listOf(route)
    }

    /**
     * Pops the top route from the back-stack with [NavTransitionType.POP] if more than one entry
     * exists; returns true when handled.
     */
    fun navigateBack(): Boolean {
        var popped = false
        _backStack.update { stack ->
            if (stack.size > 1) {
                popped = true
                stack.dropLast(1)
            } else {
                stack
            }
        }
        if (popped) {
            _transitionType.value = NavTransitionType.POP
        }
        return popped
    }

    /**
     * Dismisses any contiguous trailing subpages above the underlying root screen and emits
     * [NavTransitionType.POP]. Returns `true` when at least one subpage was popped.
     */
    fun closeSubpages(): Boolean {
        var popped = false
        _backStack.update { stack ->
            var trimmed = stack
            while (trimmed.size > 1 && trimmed.last().isSubpage) {
                trimmed = trimmed.dropLast(1)
                popped = true
            }
            trimmed
        }
        if (popped) {
            _transitionType.value = NavTransitionType.POP
        }
        return popped
    }
}

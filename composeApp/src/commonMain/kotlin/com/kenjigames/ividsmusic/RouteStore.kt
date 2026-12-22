package com.kenjigames.ividsmusic

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.RememberObserver
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import com.kenjigames.ividsmusic.ui.BaseViewModel
import com.kenjigames.ividsmusic.ui.i18n.SupportedLanguage
import com.kenjigames.ividsmusic.ui.navigation.AppNavigator
import com.kenjigames.ividsmusic.ui.navigation.AppRoute

private fun AppRoute.entity(): AppRoute = when (this) {
    is AppRoute.SongDetail -> copy(preferSidebarOnDesktop = false)
    is AppRoute.Lyrics -> copy(preferSidebarOnDesktop = false)
    else -> this
}

/** Retain visited pages on the bounded back stack and any visible companion or outgoing page. */
internal class RouteStore(private val navigator: AppNavigator) {
    private class Entry(val model: BaseViewModel<*>, var owners: Int = 0)
    private val entries = mutableMapOf<AppRoute, Entry>()
    private var closed = false

    class Lease<VM>(val model: VM, private val release: () -> Unit) : RememberObserver {
        override fun onRemembered() = Unit
        override fun onAbandoned() = release()
        override fun onForgotten() = release()
    }

    @Suppress("UNCHECKED_CAST")
    fun <VM : BaseViewModel<*>> acquire(route: AppRoute, create: () -> VM): Lease<VM> {
        val key = route.entity()
        val entry = entries.getOrPut(key) { Entry(create()) }
        entry.owners++
        return Lease(entry.model as VM) {
            entry.owners--
            prune()
        }
    }

    @Composable
    fun <VM : BaseViewModel<*>> rememberScopedViewModel(route: AppRoute, create: () -> VM): VM =
        remember(this, route.entity()) { acquire(route, create) }.model

    fun prune() {
        val retained = if (closed) emptySet() else navigator.backStack.value.mapTo(mutableSetOf()) { it.entity() }
        val unused = entries.filter { (key, entry) -> entry.owners == 0 && key !in retained }
        unused.forEach { (key, entry) ->
            entries.remove(key)
            entry.model.dispose()
        }
    }

    fun close() {
        closed = true
        prune()
    }
}

@Composable
internal fun rememberRouteStore(
    navigator: AppNavigator,
    stack: List<AppRoute>,
    language: SupportedLanguage
): RouteStore {
    val store = remember(navigator, language) { RouteStore(navigator) }
    DisposableEffect(store) { onDispose { store.close() } }
    androidx.compose.runtime.key(stack) { SideEffect { store.prune() } }
    return store
}

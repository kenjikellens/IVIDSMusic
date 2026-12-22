package com.kenjigames.ividsmusic

import androidx.compose.ui.unit.dp
import com.kenjigames.ividsmusic.ui.BaseViewModel
import com.kenjigames.ividsmusic.ui.navigation.AppNavigator
import kotlin.test.assertSame
import com.kenjigames.ividsmusic.ui.DomainInvalidation
import com.kenjigames.ividsmusic.ui.DomainInvalidationBus
import com.kenjigames.ividsmusic.ui.navigation.AppRoute
import com.kenjigames.ividsmusic.ui.shell.DesktopSubpageLayoutController
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import com.kenjigames.ividsmusic.ui.components.ArtworkRequests
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.runTest

class SubpageAndInvalidationTest {
    @Test
    fun concurrentArtworkRequestsShareBytesOnlyForTheSameLimit() = runTest {
        val gate = CompletableDeferred<Unit>()
        val bytes = byteArrayOf(1, 2, 3)
        val blur = async(start = CoroutineStart.UNDISPATCHED) {
            ArtworkRequests.fetch("cover", 10) { gate.await(); bytes }
        }
        val tint = async(start = CoroutineStart.UNDISPATCHED) {
            ArtworkRequests.fetch("cover", 10) { error("duplicate download") }
        }
        assertEquals(null, ArtworkRequests.fetch("cover", 1) { null })
        gate.complete(Unit)
        assertSame(blur.await(), tint.await())
        assertEquals(null, ArtworkRequests.fetch("cover", 10) { null })
    }

    @Test
    fun detailSurvivesNavigationAndIsReleasedAfterItsLastVisibleOwner() {
        val navigator = AppNavigator()
        val store = RouteStore(navigator)
        val song = AppRoute.SongDetail("one")
        var disposals = 0
        class Model : BaseViewModel<Unit>(Unit) {
            override fun dispose() {
                disposals++
                super.dispose()
            }
        }
        navigator.navigateTo(song)
        val full = store.acquire(song, ::Model)
        navigator.navigateTo(AppRoute.Lyrics("one"))
        full.onForgotten()
        store.prune()
        val backdrop = store.acquire(song.copy(preferSidebarOnDesktop = true), ::Model)
        assertSame(full.model, backdrop.model)
        navigator.navigateBack()
        val returning = store.acquire(song, ::Model)
        backdrop.onForgotten()
        navigator.closeSubpages()
        store.prune()
        assertEquals(0, disposals)
        returning.onForgotten()
        store.close()
        assertEquals(1, disposals)
    }

    @Test
    fun expansionOverrideOnlyAppliesToOneNavigation() {
        val collapsed = DesktopSubpageLayoutController().collapse(4)
        val song = AppRoute.SongDetail("track")
        assertFalse(collapsed.isExpanded(song, 4))
        assertTrue(collapsed.isExpanded(song, 5))
        assertFalse(collapsed.isExpanded(song.copy(preferSidebarOnDesktop = true), 5))
        val expanded = collapsed.expandNext(7)
        assertTrue(expanded.isExpanded(AppRoute.Queue, 8))
        assertFalse(expanded.isExpanded(AppRoute.Queue, 9))
        assertFalse(expanded.isExpanded(AppRoute.Home, 8))
        assertFalse(expanded.isExpanded(null, 8))
    }

    @Test
    fun lyricsRetainThePreviousDetailAsBackdrop() {
        val layout = DesktopSubpageLayoutController()
        val song = AppRoute.SongDetail("track")
        val lyrics = AppRoute.Lyrics("track")
        val stack = listOf(AppRoute.Library, song, lyrics)
        assertEquals(song, layout.backdrop(lyrics, stack))
        assertEquals(AppRoute.Library, layout.backdrop(lyrics, stack + lyrics))
        assertEquals(AppRoute.Library, layout.backdrop(AppRoute.Queue, stack + AppRoute.Queue))
        assertEquals(AppRoute.Home, layout.backdrop(lyrics, emptyList()))
    }

    @Test
    fun desktopAndTvKeepSeparateWidthsAndCompanionThresholds() {
        val layout = DesktopSubpageLayoutController()
        assertEquals(360.dp, layout.sheetWidth(600.dp))
        assertEquals(380.dp, layout.sheetWidth(1000.dp))
        assertEquals(400.dp, layout.sheetWidth(1000.dp, tv = true))
        assertEquals(460.dp, layout.sheetWidth(1600.dp))
        assertFalse(layout.expandedRail(879.dp))
        assertTrue(layout.expandedRail(880.dp))
        assertFalse(layout.showCompanion(999.dp, true, true, true))
        assertTrue(layout.showCompanion(1000.dp, true, true, true))
        assertFalse(layout.showCompanion(1000.dp, true, false, true))
    }

    @Test
    fun invalidationsReachOnlyActiveSubscribers() = runTest {
        val bus = DomainInvalidationBus()
        val first = CoroutineScope(coroutineContext + Job())
        val received = mutableListOf<DomainInvalidation>()
        bus.publish(DomainInvalidation.SCORES)
        bus.observe(first) { received.add(it) }
        bus.publish(DomainInvalidation.DISCOVERY)
        first.cancel()
        bus.observe(backgroundScope) { received.add(it) }
        bus.publish(DomainInvalidation.SCORES)
        assertEquals(listOf(DomainInvalidation.DISCOVERY, DomainInvalidation.SCORES), received)
    }
}

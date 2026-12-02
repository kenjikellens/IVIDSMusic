package com.kenjigames.ividsmusic

import androidx.compose.ui.unit.dp
import com.kenjigames.ividsmusic.domain.model.CategoryRow
import com.kenjigames.ividsmusic.domain.model.LayoutMode
import com.kenjigames.ividsmusic.domain.model.RepeatMode
import com.kenjigames.ividsmusic.domain.model.Track
import com.kenjigames.ividsmusic.ui.player.resolveUpcomingPreviewTrack
import com.kenjigames.ividsmusic.domain.model.TrackSortOption
import com.kenjigames.ividsmusic.ui.components.MediaCardKind
import com.kenjigames.ividsmusic.ui.components.MediaCardModel
import com.kenjigames.ividsmusic.ui.components.TrackDisplayStyle
import com.kenjigames.ividsmusic.ui.components.TrackItemState
import com.kenjigames.ividsmusic.ui.player.TransportBarStyle
import com.kenjigames.ividsmusic.ui.components.formatByteSize
import com.kenjigames.ividsmusic.ui.components.formatDurationMillis
import com.kenjigames.ividsmusic.ui.components.formatDurationSeconds
import com.kenjigames.ividsmusic.ui.components.formatPlaylistTotalDuration
import com.kenjigames.ividsmusic.ui.i18n.AppStrings
import com.kenjigames.ividsmusic.ui.i18n.SupportedLanguage
import com.kenjigames.ividsmusic.ui.navigation.AppNavigator
import com.kenjigames.ividsmusic.ui.navigation.AppRoute
import com.kenjigames.ividsmusic.ui.navigation.isSubpage
import com.kenjigames.ividsmusic.ui.screens.home.formatHeroTrackSubtitle
import com.kenjigames.ividsmusic.ui.screens.home.healRecentTrackCovers
import com.kenjigames.ividsmusic.ui.screens.library.sortAndFilterTracks
import com.kenjigames.ividsmusic.ui.shell.ShellMode
import com.kenjigames.ividsmusic.ui.shell.resolveShellMode
import com.kenjigames.ividsmusic.ui.theme.IvidsColorTokens
import com.kenjigames.ividsmusic.ui.theme.clampAccentContrast
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Verifies pure presentation helpers including all 16 locales, RTL detection, backstack
 * navigation, shell mode breakpoints, tabular duration formatting, and accent contrast clamping.
 */
class UiLogicTest {

    /**
     * Ensures all 16 supported language codes resolve deterministically and Arabic marks RTL.
     */
    @Test
    fun supportedLanguagesCoverAll16Locales() {
        assertEquals(16, SupportedLanguage.entries.size)
        assertTrue(SupportedLanguage.fromCode("ar").isRtl)
        assertFalse(SupportedLanguage.fromCode("en").isRtl)
        assertEquals(SupportedLanguage.NL, SupportedLanguage.fromCode("nl"))
        assertEquals(SupportedLanguage.EN, SupportedLanguage.fromCode("unknown"))
    }

    /**
     * Ensures [AppStrings] interpolates template placeholders and falls back cleanly through English.
     */
    @Test
    fun appStringsFormatsAndFallsBackToEnglish() {
        val strings = AppStrings(
            language = SupportedLanguage.NL,
            entries = mapOf("home" to "Startpagina"),
            englishFallback = mapOf("albums_from_artist" to "Albums from {artist}")
        )
        assertEquals("Startpagina", strings["home"])
        assertEquals("Albums from Daft Punk", strings.format("albums_from_artist", "artist" to "Daft Punk"))
    }

    /**
     * Verifies [AppNavigator] deduplicates top routes, switches root tabs cleanly, and pops backstack.
     */
    @Test
    fun navigatorManagesBackstackAndSingleTop() {
        val nav = AppNavigator()
        nav.navigateTo(AppRoute.Search("rock"))
        nav.navigateTo(AppRoute.Search("rock"), singleTop = true)
        assertEquals(2, nav.backStack.value.size)

        assertTrue(nav.navigateBack())
        assertEquals(AppRoute.Home, nav.currentRoute)
        assertFalse(nav.navigateBack())

        nav.navigateTo(AppRoute.AlbumDetail("123"))
        nav.switchRootTab(AppRoute.Library)
        assertEquals(listOf(AppRoute.Library), nav.backStack.value)

        assertTrue(AppRoute.Queue.isSubpage)
        nav.navigateTo(AppRoute.Queue)
        assertEquals(AppRoute.Queue, nav.currentRoute)
        assertTrue(nav.closeSubpages())
        assertEquals(AppRoute.Library, nav.currentRoute)
    }

    /**
     * Confirms [resolveShellMode] chooses MOBILE `<600dp`, DESKTOP `>=600dp`, TV on Leanback, and obeys overrides.
     */
    @Test
    fun shellModeResolvesResponsiveBreakpointsAndOverrides() {
        assertEquals(ShellMode.MOBILE, resolveShellMode(LayoutMode.AUTO, isTvDevice = false, widthDp = 420.dp))
        assertEquals(ShellMode.DESKTOP, resolveShellMode(LayoutMode.AUTO, isTvDevice = false, widthDp = 960.dp))
        assertEquals(ShellMode.TV, resolveShellMode(LayoutMode.AUTO, isTvDevice = true, widthDp = 960.dp))
        assertEquals(ShellMode.MOBILE, resolveShellMode(LayoutMode.MOBILE, isTvDevice = false, widthDp = 1280.dp))
        assertEquals(ShellMode.TV, resolveShellMode(LayoutMode.TV, isTvDevice = false, widthDp = 1280.dp))
    }

    /**
     * Verifies duration formatting and dark-stage accent color contrast clamping.
     */
    @Test
    fun formatsDurationAndClampsDarkAccent() {
        assertEquals("3:05", formatDurationSeconds(185))
        assertEquals("1:01:05", formatDurationSeconds(3665))
        assertEquals("0:42", formatDurationMillis(42_500L))
        assertEquals("512 B", formatByteSize(512L))
        assertEquals("2.0 MB", formatByteSize(2L * 1024L * 1024L))
        assertEquals("45m 0s", formatPlaylistTotalDuration(45 * 60))
        assertEquals("1h 15m", formatPlaylistTotalDuration(75 * 60))
        assertEquals(IvidsColorTokens.PrimaryCyan, clampAccentContrast(0xFF050505.toInt(), IvidsColorTokens.PrimaryCyan))
    }

    /**
     * Verifies library track sorting across Title, Artist, Duration, text query, and Offline-only filtering.
     */
    @Test
    fun sortAndFilterTracksOrdersAndFiltersOffline() {
        val tracks = listOf(
            Track(id = "1", title = "Zeta", artist = "Beta", durationSeconds = 200, isDownloaded = false),
            Track(id = "2", title = "Alpha", artist = "Gamma", durationSeconds = 120, isDownloaded = true),
            Track(id = "3", title = "Mid", artist = "Alpha", durationSeconds = 300, isDownloaded = false)
        )
        assertEquals(listOf("2", "3", "1"), sortAndFilterTracks(tracks, "", TrackSortOption.TITLE, false, emptySet()).map { it.id })
        assertEquals(listOf("3", "1", "2"), sortAndFilterTracks(tracks, "", TrackSortOption.ARTIST, false, emptySet()).map { it.id })
        assertEquals(listOf("3", "1", "2"), sortAndFilterTracks(tracks, "", TrackSortOption.DURATION, false, emptySet()).map { it.id })
        assertEquals(listOf("2", "3"), sortAndFilterTracks(tracks, "", TrackSortOption.TITLE, true, setOf("3")).map { it.id })
        assertEquals(listOf("1"), sortAndFilterTracks(tracks, "beta", TrackSortOption.RECENT, false, emptySet()).map { it.id })
    }

    /**
     * Verifies [healRecentTrackCovers] restores blank or stale history cover URLs from live genre charts.
     */
    @Test
    fun healRecentTrackCoversRestoresBlankHistoryArtwork() {
        val chartTracks = listOf(
            Track(id = "pop_1", title = "Housewife", artist = "Tate McRae", coverUrl = "https://img/housewife.jpg")
        )
        val recent = listOf(
            Track(id = "pop_1", title = "Housewife", artist = "Tate McRae", coverUrl = ""),
            Track(id = "other", title = "End of Beginning", artist = "Djo", coverUrl = "https://img/djo.jpg")
        )
        val healed = healRecentTrackCovers(
            recent = recent,
            genreSections = listOf(CategoryRow("pop", "Pop", chartTracks))
        )
        assertEquals("https://img/housewife.jpg", healed[0].coverUrl)
        assertEquals("https://img/djo.jpg", healed[1].coverUrl)
    }

    /**
     * Verifies [formatHeroTrackSubtitle] joins real track artist, album or genre, release year, and duration.
     */
    @Test
    fun formatHeroTrackSubtitleFormatsAvailableTrackMetadata() {
        val full = Track(
            id = "h1",
            title = "Midnight City",
            artist = "M83",
            album = "Hurry Up, We're Dreaming",
            releaseYear = 2011,
            durationSeconds = 243
        )
        assertEquals("M83 • Hurry Up, We're Dreaming • 2011 • 4:03", formatHeroTrackSubtitle(full))

        val sparse = Track(
            id = "h2",
            title = "Nightcall",
            artist = "Kavinsky",
            genres = listOf("Synthwave"),
            durationSeconds = 0
        )
        assertEquals("Kavinsky • Synthwave", formatHeroTrackSubtitle(sparse))
    }

    /**
     * Verifies [resolveUpcomingPreviewTrack] returns the next queued track or wraps on RepeatMode.ALL.
     */
    @Test
    fun resolveUpcomingPreviewTrackRespectsQueueBoundsAndRepeatAll() {
        val t1 = Track(id = "1", title = "One", artist = "A")
        val t2 = Track(id = "2", title = "Two", artist = "B")
        assertEquals(t2, resolveUpcomingPreviewTrack(listOf(t1, t2), currentIndex = 0, repeatMode = RepeatMode.OFF))
        assertEquals(null, resolveUpcomingPreviewTrack(listOf(t1, t2), currentIndex = 1, repeatMode = RepeatMode.OFF))
        assertEquals(t1, resolveUpcomingPreviewTrack(listOf(t1, t2), currentIndex = 1, repeatMode = RepeatMode.ALL))
        assertEquals(null, resolveUpcomingPreviewTrack(listOf(t1), currentIndex = 0, repeatMode = RepeatMode.ALL))
        assertEquals(null, resolveUpcomingPreviewTrack(emptyList(), currentIndex = -1, repeatMode = RepeatMode.OFF))
    }

    /**
     * Verifies [TrackDisplayStyle] capability methods and [TrackItemState] defaults across
     * CARD, GRID, LIST, and QUEUE.
     */
    @Test
    fun trackDisplayStyleCapabilitiesAndStateDefaultsAreConsistent() {
        assertFalse(TrackDisplayStyle.CARD.showsLikeButton())
        assertTrue(TrackDisplayStyle.CARD.showsOverflowMenu())
        assertFalse(TrackDisplayStyle.CARD.showsQueueControls())
        assertFalse(TrackDisplayStyle.CARD.showsDuration())
        assertFalse(TrackDisplayStyle.CARD.showsExtendedOverflowActions())

        assertTrue(TrackDisplayStyle.GRID.showsLikeButton())
        assertTrue(TrackDisplayStyle.GRID.showsOverflowMenu())
        assertFalse(TrackDisplayStyle.GRID.showsQueueControls())
        assertFalse(TrackDisplayStyle.GRID.showsDuration())
        assertTrue(TrackDisplayStyle.GRID.showsExtendedOverflowActions())

        assertTrue(TrackDisplayStyle.LIST.showsLikeButton())
        assertTrue(TrackDisplayStyle.LIST.showsOverflowMenu())
        assertFalse(TrackDisplayStyle.LIST.showsQueueControls())
        assertTrue(TrackDisplayStyle.LIST.showsDuration())
        assertTrue(TrackDisplayStyle.LIST.showsExtendedOverflowActions())

        assertFalse(TrackDisplayStyle.QUEUE.showsLikeButton())
        assertFalse(TrackDisplayStyle.QUEUE.showsOverflowMenu())
        assertTrue(TrackDisplayStyle.QUEUE.showsQueueControls())
        assertFalse(TrackDisplayStyle.QUEUE.showsDuration())
        assertFalse(TrackDisplayStyle.QUEUE.showsExtendedOverflowActions())

        assertEquals(
            listOf(TrackDisplayStyle.CARD, TrackDisplayStyle.GRID, TrackDisplayStyle.LIST),
            TrackDisplayStyle.homeStyles()
        )
        assertEquals("view_card", TrackDisplayStyle.CARD.labelKey())
        assertEquals("view_grid", TrackDisplayStyle.GRID.labelKey())
        assertEquals("view_list", TrackDisplayStyle.LIST.labelKey())
        assertEquals(3, TrackDisplayStyle.homeStyles().map { it.icon() }.distinct().size)

        val track = Track(id = "t1", title = "Song", artist = "Artist", isLiked = true, isDownloaded = true)
        val itemState = TrackItemState(track = track)
        assertTrue(itemState.isLiked)
        assertTrue(itemState.isDownloaded)
        assertFalse(itemState.isCurrentlyPlaying)
    }

    /**
     * Verifies [MediaCardKind] artwork shape capabilities, [MediaCardModel] defaults, and
     * [TransportBarStyle] layout capabilities.
     */
    @Test
    fun mediaCardKindAndTransportBarStyleCapabilitiesAreConsistent() {
        assertTrue(MediaCardKind.ARTIST.isCircularArtwork())
        assertFalse(MediaCardKind.ALBUM.isCircularArtwork())
        assertFalse(MediaCardKind.PLAYLIST.isCircularArtwork())

        val card = MediaCardModel(
            id = "a1",
            title = "Artist",
            kind = MediaCardKind.ARTIST,
            onClick = {}
        )
        assertTrue(card.kind.isCircularArtwork())
        assertEquals(null, card.badgeText)
        assertTrue(card.contextActions.isEmpty())

        assertTrue(TransportBarStyle.DESKTOP_DECK.showsSideButtonsInline())
        assertFalse(TransportBarStyle.MOBILE_SHEET.showsSideButtonsInline())
    }
}

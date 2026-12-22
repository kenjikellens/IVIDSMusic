package com.kenjigames.ividsmusic

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import com.kenjigames.ividsmusic.domain.model.Playlist
import com.kenjigames.ividsmusic.domain.port.LibraryRepository
import com.kenjigames.ividsmusic.domain.port.MusicDiscoveryRepository
import com.kenjigames.ividsmusic.domain.port.RichMetadataRepository
import com.kenjigames.ividsmusic.ui.components.ToastController
import com.kenjigames.ividsmusic.ui.i18n.LocalStrings
import com.kenjigames.ividsmusic.ui.navigation.AppNavigator
import com.kenjigames.ividsmusic.ui.navigation.AppRoute
import com.kenjigames.ividsmusic.ui.player.PlayerUiState
import com.kenjigames.ividsmusic.ui.player.PlayerViewModel
import com.kenjigames.ividsmusic.ui.screens.IvidsSubpage
import com.kenjigames.ividsmusic.ui.screens.album.AlbumDetailScreen
import com.kenjigames.ividsmusic.ui.screens.album.AlbumViewModel
import com.kenjigames.ividsmusic.ui.screens.artist.ArtistDetailScreen
import com.kenjigames.ividsmusic.ui.screens.artist.ArtistViewModel
import com.kenjigames.ividsmusic.ui.screens.lyrics.LyricsPage
import com.kenjigames.ividsmusic.ui.screens.lyrics.LyricsViewModel
import com.kenjigames.ividsmusic.ui.screens.playlist.PlaylistDetailScreen
import com.kenjigames.ividsmusic.ui.screens.playlist.PlaylistDetailViewModel
import com.kenjigames.ividsmusic.ui.screens.queue.QueueScreen
import com.kenjigames.ividsmusic.ui.screens.recommended.RecommendedViewModel
import com.kenjigames.ividsmusic.ui.screens.recommended.TasteQuizPage
import com.kenjigames.ividsmusic.ui.screens.recommended.TasteQuizViewModel
import com.kenjigames.ividsmusic.ui.screens.search.SearchViewModel
import com.kenjigames.ividsmusic.ui.screens.settings.SettingsViewModel
import com.kenjigames.ividsmusic.ui.screens.settings.settingsDetailPage
import com.kenjigames.ividsmusic.ui.screens.song.SongDetailScreen
import com.kenjigames.ividsmusic.ui.screens.song.SongDetailViewModel
import com.kenjigames.ividsmusic.ui.shell.AdaptiveSubpage
import com.kenjigames.ividsmusic.ui.shell.AlbumPreview
import com.kenjigames.ividsmusic.ui.shell.ArtistPreview
import com.kenjigames.ividsmusic.ui.shell.PlaylistPreview
import com.kenjigames.ividsmusic.ui.shell.QueuePreview
import com.kenjigames.ividsmusic.ui.shell.SongPreview
import org.koin.core.Koin
import org.koin.core.parameter.parametersOf

internal class SubpageRegistry(
    private val koin: Koin,
    private val pages: RouteStore,
    private val playerState: PlayerUiState,
    private val playlists: List<Playlist>,
    private val likedIds: Set<String>,
    private val downloadedIds: Set<String>
) {
    private val navigator = koin.get<AppNavigator>()
    private val playerViewModel = koin.get<PlayerViewModel>()
    private val libraryRepository = koin.get<LibraryRepository>()
    private val discoveryRepository = koin.get<MusicDiscoveryRepository>()
    private val richMetadataRepository = koin.get<RichMetadataRepository>()
    private val toastController = koin.get<ToastController>()
    private val searchViewModel = koin.get<SearchViewModel>()
    private val recommendedViewModel by lazy { koin.get<RecommendedViewModel>() }
    private val tasteQuizViewModel = koin.get<TasteQuizViewModel>()
    private val openArtist = { id: String, name: String -> navigator.navigateTo(AppRoute.ArtistDetail(id, name)) }
    private val openAlbum = { id: String -> navigator.navigateTo(AppRoute.AlbumDetail(id)) }
    private val openSong = { id: String -> navigator.navigateTo(AppRoute.SongDetail(id)) }
    private val openLyrics = { id: String -> navigator.navigateTo(AppRoute.Lyrics(id, preferSidebarOnDesktop = false)) }

    /** Resolve once above the shell so expanding or docking keeps the same factory instance. */
    @Composable
    fun subpage(activeRoute: AppRoute): IvidsSubpage? {
        if (activeRoute !is AppRoute.Subpage) return null
        return when (activeRoute) {
            is AppRoute.ArtistDetail -> artistPage(activeRoute)

            is AppRoute.AlbumDetail -> albumPage(activeRoute)

            is AppRoute.SongDetail -> songPage(activeRoute)

            is AppRoute.Lyrics -> lyricsPage(activeRoute)

            is AppRoute.PlaylistDetail -> playlistPage(activeRoute)

            is AppRoute.Queue -> AdaptiveSubpage { sidebar, modifier ->
                if (sidebar != null) {
                    QueuePreview(playerViewModel, sidebar)
                } else {
                    val liveState by playerViewModel.uiState.collectAsState()
                    QueueScreen(liveState, playerViewModel, openSong, openArtist, modifier)
                }
            }

            is AppRoute.TasteQuiz -> AdaptiveSubpage { sidebar, modifier ->
                val strings = LocalStrings.current
                TasteQuizPage(tasteQuizViewModel, playerViewModel, sidebar?.onArtworkResolved ?: {}) { count ->
                    recommendedViewModel.refresh()
                    toastController.show(strings.format("taste_quiz_saved_toast", "count" to count.toString()))
                    if (sidebar != null) navigator.closeSubpages() else navigator.navigateBack()
                }.Render(sidebar != null, modifier)
            }

            is AppRoute.SettingsDetail -> settingsDetailPage(
                activeRoute.section, remember { koin.get<SettingsViewModel>() }
            ) { navigator.navigateBack() }
        }
    }

    @Composable
    private fun artistPage(activeRoute: AppRoute.ArtistDetail): IvidsSubpage {
        val vm = pages.rememberScopedViewModel(activeRoute) {
            koin.get<ArtistViewModel> {
                parametersOf(activeRoute.artistId, activeRoute.artistName)
            }
        }
        return AdaptiveSubpage { sidebar, modifier ->
            if (sidebar != null) {
                ArtistPreview(vm, playerViewModel, openAlbum, sidebar)
            } else {
                ArtistDetailScreen(
                    viewModel = vm,
                    modifier = modifier,
                    playerState = playerState,
                    playerViewModel = playerViewModel,
                    playlists = playlists,
                    likedIds = likedIds,
                    downloadedIds = downloadedIds,
                    libraryRepository = libraryRepository,
                    toastController = toastController,
                    onOpenAlbum = openAlbum,
                    onOpenArtist = openArtist,
                    onOpenSongDetail = openSong
                )
            }
        }
    }

    @Composable
    private fun albumPage(activeRoute: AppRoute.AlbumDetail): IvidsSubpage {
        val vm = pages.rememberScopedViewModel(activeRoute) {
            koin.get<AlbumViewModel> { parametersOf(activeRoute.albumId, true) }
        }
        return AdaptiveSubpage { sidebar, modifier ->
            if (sidebar != null) {
                AlbumPreview(vm, playerViewModel, openArtist, sidebar)
            } else {
                AlbumDetailScreen(
                    viewModel = vm,
                    modifier = modifier,
                    playerState = playerState,
                    playerViewModel = playerViewModel,
                    playlists = playlists,
                    likedIds = likedIds,
                    downloadedIds = downloadedIds,
                    libraryRepository = libraryRepository,
                    toastController = toastController,
                    onOpenArtist = openArtist,
                    onOpenAlbum = openAlbum,
                    onOpenSongDetail = openSong
                )
            }
        }
    }

    @Composable
    private fun songPage(activeRoute: AppRoute.SongDetail): IvidsSubpage {
        val vm = pages.rememberScopedViewModel(activeRoute) {
            koin.get<SongDetailViewModel> { parametersOf(activeRoute.trackId, true) }
        }
        return AdaptiveSubpage { sidebar, modifier ->
            if (sidebar != null) {
                SongPreview(
                    vm, playerViewModel, libraryRepository, playlists, likedIds, toastController,
                    openArtist, openAlbum, openLyrics, sidebar
                )
            } else {
                SongDetailScreen(
                    viewModel = vm,
                    modifier = modifier,
                    playerState = playerState,
                    playerViewModel = playerViewModel,
                    playlists = playlists,
                    likedIds = likedIds,
                    downloadedIds = downloadedIds,
                    libraryRepository = libraryRepository,
                    toastController = toastController,
                    onOpenArtist = openArtist,
                    onOpenAlbum = openAlbum,
                    onOpenSongDetail = openSong,
                    onOpenGenreSearch = { genre ->
                        searchViewModel.submitQuery(genre)
                        navigator.navigateTo(AppRoute.Search(genre))
                    },
                    onOpenLyrics = openLyrics
                )
            }
        }
    }

    @Composable
    private fun playlistPage(activeRoute: AppRoute.PlaylistDetail): IvidsSubpage {
        val vm = pages.rememberScopedViewModel(activeRoute) {
            koin.get<PlaylistDetailViewModel> { parametersOf(activeRoute.playlistId) }
        }
        return AdaptiveSubpage { sidebar, modifier ->
            if (sidebar != null) {
                PlaylistPreview(vm, playerViewModel, sidebar)
            } else {
                PlaylistDetailScreen(
                    viewModel = vm,
                    modifier = modifier,
                    playerState = playerState,
                    playerViewModel = playerViewModel,
                    allPlaylists = playlists,
                    likedIds = likedIds,
                    downloadedIds = downloadedIds,
                    libraryRepository = libraryRepository,
                    toastController = toastController,
                    onOpenArtist = openArtist,
                    onOpenSongDetail = openSong,
                    onNavigateBack = { navigator.navigateBack() }
                )
            }
        }
    }

    @Composable
    private fun lyricsPage(activeRoute: AppRoute.Lyrics): IvidsSubpage {
        val vm = pages.rememberScopedViewModel(activeRoute) {
            LyricsViewModel(
                activeRoute.trackId, discoveryRepository, libraryRepository,
                richMetadataRepository, playerViewModel
            )
        }
        return AdaptiveSubpage { sidebar, modifier ->
            LyricsPage(vm, playerViewModel, sidebar?.onArtworkResolved ?: {}).Render(sidebar != null, modifier)
        }
    }
}

package com.kenjigames.ividsmusic

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import com.kenjigames.ividsmusic.domain.model.Playlist
import com.kenjigames.ividsmusic.domain.model.Track
import com.kenjigames.ividsmusic.domain.port.LibraryRepository
import com.kenjigames.ividsmusic.platform.PlatformBridge
import com.kenjigames.ividsmusic.ui.components.ToastController
import com.kenjigames.ividsmusic.ui.navigation.AppNavigator
import com.kenjigames.ividsmusic.ui.navigation.AppRoute
import com.kenjigames.ividsmusic.ui.player.PlayerUiState
import com.kenjigames.ividsmusic.ui.player.PlayerViewModel
import com.kenjigames.ividsmusic.ui.screens.IvidsSubpage
import com.kenjigames.ividsmusic.ui.screens.downloader.DownloaderScreen
import com.kenjigames.ividsmusic.ui.screens.downloader.DownloaderViewModel
import com.kenjigames.ividsmusic.ui.screens.genre.GenreDetailScreen
import com.kenjigames.ividsmusic.ui.screens.genre.GenreViewModel
import com.kenjigames.ividsmusic.ui.screens.home.HomeScreen
import com.kenjigames.ividsmusic.ui.screens.home.HomeViewModel
import com.kenjigames.ividsmusic.ui.screens.library.LibraryScreen
import com.kenjigames.ividsmusic.ui.screens.library.LibraryViewModel
import com.kenjigames.ividsmusic.ui.screens.profile.ProfileScreen
import com.kenjigames.ividsmusic.ui.screens.profile.ProfileViewModel
import com.kenjigames.ividsmusic.ui.screens.recommended.RecommendedScreen
import com.kenjigames.ividsmusic.ui.screens.recommended.RecommendedViewModel
import com.kenjigames.ividsmusic.ui.screens.recommended.TasteQuizViewModel
import com.kenjigames.ividsmusic.ui.screens.search.SearchScreen
import com.kenjigames.ividsmusic.ui.screens.search.SearchViewModel
import com.kenjigames.ividsmusic.ui.screens.settings.SettingsScreen
import com.kenjigames.ividsmusic.ui.screens.settings.SettingsViewModel
import org.koin.core.Koin
import org.koin.core.parameter.parametersOf

internal class AppRouteHost(
    private val koin: Koin,
    private val pages: RouteStore,
    private val playerState: PlayerUiState,
    private val playlists: List<Playlist>,
    private val likedTracks: List<Track>,
    private val likedIds: Set<String>,
    private val downloadedIds: Set<String>
) {
    private val navigator = koin.get<AppNavigator>()
    private val playerViewModel = koin.get<PlayerViewModel>()
    private val libraryRepository = koin.get<LibraryRepository>()
    private val platformBridge = koin.get<PlatformBridge>()
    private val toastController = koin.get<ToastController>()
    private val homeViewModel = koin.get<HomeViewModel>()
    private val searchViewModel = koin.get<SearchViewModel>()
    private val recommendedViewModel by lazy { koin.get<RecommendedViewModel>() }
    private val tasteQuizViewModel = koin.get<TasteQuizViewModel>()
    private val openArtist = { id: String, name: String -> navigator.navigateTo(AppRoute.ArtistDetail(id, name)) }
    private val openAlbum = { id: String -> navigator.navigateTo(AppRoute.AlbumDetail(id)) }
    private val openSong = { id: String -> navigator.navigateTo(AppRoute.SongDetail(id)) }

    private val subpages = SubpageRegistry(koin, pages, playerState, playlists, likedIds, downloadedIds)

    @Composable
    fun subpage(route: AppRoute) = subpages.subpage(route)

    @Composable
    fun Render(activeRoute: AppRoute, page: IvidsSubpage?) {
        when (activeRoute) {
            is AppRoute.Home -> HomeScreen(
                viewModel = homeViewModel,
                onPlayTrack = { track, queue -> playerViewModel.playTrack(track, queue) },
                onOpenTrack = { track -> navigator.navigateTo(AppRoute.SongDetail(track.id)) },
                onOpenArtist = openArtist,
                onOpenAlbum = openAlbum,
                onExploreTrends = {
                    searchViewModel.submitQuery("Top Hits")
                    navigator.navigateTo(AppRoute.Search("Top Hits"))
                },
                playlists = playlists,
                likedTracks = likedTracks,
                playerViewModel = playerViewModel,
                libraryRepository = libraryRepository,
                toastController = toastController,
                onOpenPlaylist = { id -> navigator.navigateTo(AppRoute.PlaylistDetail(id)) },
                onOpenLikedSongs = { navigator.switchRootTab(AppRoute.Library) },
                onOpenGenre = { genre -> navigator.navigateTo(AppRoute.GenreDetail(genre)) }
            )

            is AppRoute.Search -> SearchScreen(
                initialQuery = activeRoute.initialQuery,
                viewModel = searchViewModel,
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

            is AppRoute.Library -> LibraryScreen(
                viewModel = remember { koin.get<LibraryViewModel>() },
                playerState = playerState,
                playerViewModel = playerViewModel,
                likedIds = likedIds,
                downloadedIds = downloadedIds,
                libraryRepository = libraryRepository,
                toastController = toastController,
                onOpenAlbum = openAlbum,
                onOpenArtist = openArtist,
                onOpenSongDetail = openSong,
                onOpenPlaylist = { id -> navigator.navigateTo(AppRoute.PlaylistDetail(id)) },
                onExploreMusic = { navigator.switchRootTab(AppRoute.Home) }
            )

            is AppRoute.GenreDetail -> {
                val vm = pages.rememberScopedViewModel(activeRoute) {
                    koin.get<GenreViewModel> { parametersOf(activeRoute.genreName) }
                }
                GenreDetailScreen(
                    viewModel = vm,
                    playerState = playerState,
                    playerViewModel = playerViewModel,
                    playlists = playlists,
                    likedIds = likedIds,
                    downloadedIds = downloadedIds,
                    libraryRepository = libraryRepository,
                    toastController = toastController,
                    onOpenArtist = openArtist,
                    onOpenSongDetail = openSong
                )
            }

            is AppRoute.Downloader -> DownloaderScreen(
                viewModel = remember { koin.get<DownloaderViewModel>() },
                playerState = playerState,
                playerViewModel = playerViewModel,
                playlists = playlists,
                likedIds = likedIds,
                libraryRepository = libraryRepository,
                toastController = toastController,
                isDesktopPlatform = platformBridge.isDesktop,
                onOpenArtist = openArtist,
                onOpenSongDetail = openSong
            )

            is AppRoute.Profile -> ProfileScreen(
                viewModel = remember { koin.get<ProfileViewModel>() },
                playerViewModel = playerViewModel,
                onOpenSongDetail = openSong,
                onOpenArtist = openArtist,
                onOpenAlbum = { id, _ -> navigator.navigateTo(AppRoute.AlbumDetail(id)) },
                onPickAvatarImage = { onPicked -> platformBridge.pickImageFile(onPicked) },
                playlists = playlists,
                libraryRepository = libraryRepository,
                toastController = toastController,
                onOpenSettings = { navigator.navigateTo(AppRoute.Settings) }
            )

            is AppRoute.Recommended -> RecommendedScreen(
                viewModel = recommendedViewModel,
                playerViewModel = playerViewModel,
                onOpenSongDetail = openSong,
                onOpenArtist = openArtist,
                onSearchTopic = { topic ->
                    searchViewModel.submitQuery(topic)
                    navigator.navigateTo(AppRoute.Search(topic))
                },
                onExploreMusic = { navigator.switchRootTab(AppRoute.Home) },
                playlists = playlists,
                libraryRepository = libraryRepository,
                toastController = toastController,
                onOpenTasteQuiz = {
                    tasteQuizViewModel.startFreshSession()
                    navigator.navigateTo(AppRoute.TasteQuiz)
                }
            )

            is AppRoute.Settings -> SettingsScreen(
                viewModel = remember { koin.get<SettingsViewModel>() },
                onOpenSection = { section -> navigator.navigateTo(AppRoute.SettingsDetail(section)) }
            )

            is AppRoute.Subpage -> checkNotNull(page).Render(isSidebar = false, modifier = Modifier)
        }
    }
}

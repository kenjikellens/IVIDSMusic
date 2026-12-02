# IVIDS Music - Source File Inventory

Actual Kotlin Multiplatform / Compose Multiplatform project structure (`composeApp`, `core/domain`, `core/data`, `core/player`, and `docs`).

## Root & Build Scripts
- `README.md` - Main project overview & build instructions
- `FEATURES_ROADMAP.md` - P0-P3 feature roadmap
- `build.bat` / `run_pc.bat` - Release build & standalone `IVIDSMusic.exe` launcher scripts
- `settings.gradle.kts` / `build.gradle.kts` / `gradle/libs.versions.toml`

## `:composeApp` (`composeApp/src/`)

### `commonMain/composeResources/`
- `drawable/ic_ivids_brand.png` - App brand mark icon
- `files/lang/*.json` - 16 localization bundles (`ar`, `de`, `en`, `es`, `fr`, `hi`, `it`, `ja`, `ko`, `nl`, `pl`, `pt`, `ro`, `ru`, `tr`, `zh`)
- `font/*.ttf` - Bundled Inter & Plus Jakarta Sans fonts

### `commonMain/kotlin/com/kenjigames/ividsmusic/`
- `App.kt` - Root composable, navigation back-stack host, startup `IvidsSplashOverlay`, update modal, toast overlay
- `di/AppModule.kt` - Koin app & ViewModel bindings
- `platform/PlatformServices.kt` - Multiplatform platform bridge (`expect/actual`)
- `ui/navigation/AppRoute.kt` - `AppRoute` (14 routes including `SongDetail(trackId, preferSidebarOnDesktop)`), `SettingsSection`, `AppNavigator` (with monotonic `navigationSeq`), `NavTransitionType`
- `ui/i18n/LocalizationManager.kt` - Cancellation-safe 16-language loader & `LocalStrings`
- `ui/input/TextInputShortcutGuard.kt` - Prevents global media shortcuts while typing
- `ui/state/AsyncFieldState.kt` - Typed `AsyncFieldState<T>` (`Loading`, `Ready`, `Empty`) & `AsyncFieldLoader`
- `ui/player/PlayerViewModel.kt`, `PlaybackTransportControls.kt`, `SmartPrefetchCoordinator.kt` & `NowPlayingSheet.kt` - Playback ViewModel, shared transport bar, sliding-window prefetching, and full-screen Now Playing sheet
- `ui/shell/`:
  - `AdaptiveAppShell.kt` - Root adaptive container (`MOBILE`, `DESKTOP`, `TV`), layout metrics, Desktop settle guard, and player hosts
  - `ContextualSidebarCoordinator.kt` - Coordinates the Desktop Song -> Artist -> Popular Album -> Song companion sidebar loop
  - `MobileShellChrome.kt` - `MobileTopHeader`, `MobileBottomBar`, swipeable `MiniPlayerBar`
  - `DesktopShellChrome.kt` - `SidebarNavigationRail`, `DesktopTopBar`, `DesktopSubpageHeaderBar`, `DesktopSubpageSideSheet`
  - `DesktopSubpagePreview.kt` - `DesktopFloatingSubpageCard`, `DesktopSubpagePreviewHost`, `SubpagePreviewSpec`, live queue & lyrics previews
  - `DesktopPlayerChrome.kt` - Persistent `DesktopPlayerDeck`
- `ui/components/`:
  - `IvidsBrandMark.kt` - `IvidsBrandMark` & `IvidsBrandSize` (`COMPACT`, `HERO`) unified icon + matching-scale wordmark
  - `IvidsSplashOverlay.kt` - `SplashState` & full-screen `#090909` startup splash overlay
  - `IvidsInteraction.kt` - `IvidsHoverStyle`, `resolveHoverColor`, `resolveRippleColor`, `ividsPressRipple`, `ividsHoverZoom`, `ividsTouchFeedback`
  - `IvidsControls.kt` - `IvidsScrubber`, `IvidsSwitch`, `IvidsSegmentedBar`, `IvidsTonalPill`, `IvidsPrimaryButton`, `IvidsPlayCircleButton`, `IvidsIconButton`, `AsyncContentHost`, `LivingAlbumHero`, `FramedScreenContainer`
  - `IvidsLoaders.kt` - Polymorphic `IvidsLoaderStyle` (`Vinyl`, `Spinner`), `IvidsLoaderLayout`, `IvidsVinylLoader`, `IvidsSpinnerLoader`, `IvidsLoadingIndicator`, `IvidsArtworkImage`
  - `IvidsCards.kt`, `IvidsActionBar.kt`, `TrackItem.kt`, `TrackItemFactory.kt`, `BitrateSelector.kt`, `BlurredArtworkBackdrop.kt`, `DialogsAndToasts.kt`, `TrackActionsModalHost.kt`
- `ui/theme/` - `IvidsColorTokens.kt`, `IvidsTheme.kt`, `IvidsTypography.kt`, `ColorExtractor.kt`, `TvFocusModifier.kt`
- `ui/screens/` - `IvidsPage.kt` (`IvidsSubpage` OOP contract) and Screen & ViewModel pairs in `album/`, `artist/`, `downloader/`, `genre/`, `home/`, `library/`, `playlist/`, `profile/`, `queue/`, `recommended/` (including `TasteQuizPage`, `TasteQuizViewModel`), `search/`, `settings/`, `song/`

### `androidMain/` & `desktopMain/`
- `androidMain/` - `MainActivity.kt`, `IvidsApplication.kt`, `AppModule.android.kt`, `PlatformServices.android.kt`, `BlurredArtworkBackdrop.android.kt`, `ColorExtractor.android.kt`
- `desktopMain/` - `Main.kt` (pre-loaded locale, dark Swing/AWT startup, deferred visibility, window bounds persistence, global keyboard shortcuts), `AppModule.desktop.kt`, `PlatformServices.desktop.kt`, `BlurredArtworkBackdrop.desktop.kt`, `ColorExtractor.desktop.kt`, `resources/icon.ico|png`

### `:composeApp` Tests
- `commonTest/.../UiLogicTest.kt`
- `desktopTest/.../` - `DesktopUiBehaviorTest.kt`, `DesktopIntegrationTest.kt`, `AppNavigatorTransitionTest.kt`, `PlayerViewModelP0Test.kt`, `MobileLayoutMetricsTest.kt`, `UiVisualSnapshotRunner.kt`

## `:core:domain` (`core/domain/src/`)
- `commonMain/.../domain/model/` - `MusicModels.kt`, `PlaybackModels.kt`, `TasteQuizModels.kt`
- `commonMain/.../domain/port/Repositories.kt` - Repository, `AudioEngine`, `StreamResolver`, and `OfflineDownloadManager` interfaces
- `commonMain/.../domain/usecase/` - `PlaybackQueueController.kt`, `RecommendationEngine.kt`, `ResolveTrackStreamUseCase.kt`, `BuildTasteQuizUseCase.kt`
- `commonTest/.../` - `AudioQualityTest.kt`, `PlaybackQueueControllerTest.kt`, `RecommendationEngineTest.kt`, `TasteQuizEngineTest.kt`

## `:core:data` (`core/data/src/`)
- `commonMain/sqldelight/.../IvidsMusic.sq` & `1.sqm` - SQLite schema, migrations & queries
- `commonMain/.../data/di/DataModule.kt` - Koin data module
- `commonMain/.../data/local/` - `AppStorageDirectories.kt`, `DataStorePreferencesRepository.kt`, `SqlLibraryRepository.kt`, `SqlScoreRepository.kt`
- `commonMain/.../data/remote/` - `CompositeMusicDiscoveryRepository.kt`, `DeezerApiClient.kt`, `ItunesApiClient.kt`, `RichMetadataRepositoryImpl.kt`, `dto/`
- `commonMain/.../data/stream/StreamResolverComponents.kt` - `CompositeStreamResolver`, `InMemoryStreamTtlCache`, `InvidiousFallbackResolver`
- `jvmAndAndroidMain/.../data/` - `NativeDownloadManager.kt`, `FilePlaybackSessionRepository.kt`, `NewPipeStreamResolver.kt`, `NetworkSecurityGuard.kt`, `JvmLocalAudioLocator.kt`
- `jvmMain/.../data/` - `DesktopFfmpegTranscoder.kt`, `DesktopNativeToolsManager.kt`, `YtDlpDesktopResolver.kt`, `PlatformDataModule.jvm.kt`
- `androidMain/.../data/` - `AndroidNoOpTranscoder.kt`, `AndroidStreamFallback.kt`, `PlatformDataModule.android.kt`
- `jvmTest/.../` - Data module, download, SQLite, preferences, discovery, stream, and security unit tests

## `:core:player` (`core/player/src/`)
- `commonMain/.../player/` - `EngineStateMachine.kt`, `StreamSourceValidator.kt`, `di/PlayerModule.kt`
- `jvmAndAndroidMain/.../player/` - `JvmNetworkSecurityPolicy.kt` (shared SSRF/header/redirect & non-DNS syntax validation)
- `androidMain/.../player/android/` - `AndroidAudioEngine.kt`, `AndroidPlaybackService.kt`, `AndroidAudioPrefetcher.kt`, `AndroidNetworkGuard.kt`, `AudioCacheProvider.kt`, `PlaybackDataSourceFactory.kt`, `PlaybackErrorMapper.kt`, `StreamHeaderRegistry.kt`
- `jvmMain/.../player/desktop/` - `DesktopAudioEngine.kt`, `DesktopMediaBackend.kt`, `DesktopUpstreamHttp.kt`, `ProgressiveMp3StreamProxy.kt`, `LocalHeaderProxy.kt`, `DesktopAudioPrefetcher.kt`, `DesktopAudioCacheTranscoder.kt`, `DesktopErrorMapper.kt`, `DesktopNetworkGuard.kt`, `JavaFxRuntime.kt`
- `jvmTest/.../` - `JvmNetworkSecurityPolicyTest.kt`, `EngineStateMachineTest.kt`, `StreamSourceValidatorTest.kt`, `DesktopAudioCacheTranscoderTest.kt`, `DesktopAudioEngineTest.kt`, `LocalHeaderProxyTest.kt`, `PlayerModuleJvmTest.kt`

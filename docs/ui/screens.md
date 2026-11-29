# Compose Multiplatform Screen & UI Specifications

All screens run from shared Kotlin composables in `composeApp/src/commonMain/kotlin/com/kenjigames/ividsmusic/ui/` across Windows Desktop, Android Mobile, and Android TV.

## Design System & Shell Architecture

- **Pure Neutral Palette (`IvidsColorTokens.kt`)**: Zero-tint neutral black/charcoal (`#000000` / `#090909` ObsidianStage, `#0A0A0A` AbyssRail, `#141414` GlassSurface, `#1C1C1C` ElevatedDeck, `#4DD0E1` PrimaryCyan for active controls, `#FFFFFF` ChalkInk).
- **Strictly Borderless UI**: Cards, pills, switches, segmented chips, and dialogs avoid borders/outlines and rely on tonal surface contrast (only TV D-pad focus uses `tvFocusable` focus rings).
- **Orthogonal Composition (`IvidsInteraction.kt`, `IvidsControls.kt`, `IvidsLoaders.kt`)**:
  - Style roles (`IvidsHoverStyle`: `NEUTRAL`, `ON_LIGHT`, `PRIMARY_ACCENT`, `DESTRUCTIVE`) stay decoupled from `Modifier.ividsHoverZoom`, `Modifier.ividsTouchFeedback`, and press-only `ividsPressRipple`. When `Dynamic Album Tint` (`LocalDynamicTintEnabled`) is enabled, neutral hover/ripple overlays and artwork backdrops subtly incorporate `LocalDynamicAccent`; Desktop hover zoom and row shrink-on-tap are automatically disabled on compact mobile touch viewports.
  - Shared primitives (`IvidsIconButton`, `IvidsPrimaryButton`, `IvidsPlayCircleButton`, `IvidsTonalPill`, `IvidsSegmentedBar`, `IvidsSwitch`, `IvidsScrubber`, `IvidsVinylLoader`, `IvidsVinylLoadingBox`) are reused everywhere.
- **Adaptive Shell (`ui/shell/`)**:
  - **Mobile (`< 600dp`, `MobileShellChrome.kt`)**: Edge-to-edge status/cutout/navigation/IME-aware chrome with aligned `MobileTopHeader`, flat full-cell `MobileBottomBar` (no rounded pill capsules), directional swipeable `MiniPlayerBar`, and full-bleed `0.dp`-radius list rows across Settings, Queue, and Track lists while cards retain rounded corners.
  - **Desktop & TV (`DesktopShellChrome.kt`, `DesktopPlayerChrome.kt`)**: Collapsible `SidebarNavigationRail` (236dp expanded / 78dp compact), centered search pill `DesktopTopBar` with left-pinned back button, persistent 88dp `DesktopPlayerDeck`, and toggleable `QueueSideSheet`. Universal Android APK (`IVIDSMusic.apk`) adapts dynamically via `FEATURE_LEANBACK` / `UI_MODE_TYPE_TELEVISION`.

## Navigation Routes (`AppRoute.kt`)

1. **Home (`HomeScreen`, `HomeViewModel`)**: Curated charts, genre rows, top artists, top albums, and trending/welcome hero (`LivingAlbumHero`, `MusicCard`). Uses `IvidsVinylLoadingBox` during initial load.
2. **Recommended (`RecommendedScreen`, `RecommendedViewModel`)**: Algorithmic Discovery Mix, Genre Fusion, and Taste Match sections driven by `RecommendationEngine` local scores, with top interest chips and manual refresh.
3. **Search (`SearchScreen`, `SearchViewModel`)**: Category filters (`IvidsSegmentedBar`: All, Songs, Artists, Albums), release-year range panel, recent search history chips, browse genre cards, pagination, and `TrackRowItem` results.
4. **Library (`LibraryScreen`, `LibraryViewModel`)**: Tabs for Liked Songs, Saved Albums, and Playlists, with live local search filtering, sort modes (`Recent`, `Title`, `Artist`, `Duration`), `Offline only` filter, Desktop `TrackTableHeader`, batch Play/Shuffle pills, and playlist creation dialog.
5. **Profile (`ProfileScreen`, `ProfileViewModel`)**: Listener stats cards (Liked Songs, Playlists, Minutes Played), editable local profile modal, recent listening carousel, and top genres progress breakdown.
6. **Downloader (`DownloaderScreen`, `DownloaderViewModel`)**: Direct YouTube URL/playlist downloader with URL preview checklist, per-download bitrate selector (`BitrateSelector`: all 7 `AudioQuality` presets `4..320 kbps`), active progress controls, Desktop save directory picker, and offline track library.
7. **Settings (`SettingsScreen`, `SettingsViewModel`)**: Flat settings surface (`#090909`) with `Autoplay Radio` toggle, live `fx_audio_cache` size indicator (refreshed on open and after clear), and right-push sub-pages (`AppRoute.SettingsDetail`) for Language (16 languages), UI Scale (`75%..150%`), Default Audio Quality, and Update Mode (`AUTO`, `MANUAL`, `OFF`, `DEVELOPER`), plus cache clearing, score reset, and reset-defaults confirmations.
8. **Settings Detail (`AppRoute.SettingsDetail(SettingsSection)`)**: Push sub-page rendering hover-reactive flat radio option lists (`SettingsRadioRow`) instead of nested cards or modal popups.
9. **Artist Detail (`ArtistDetailScreen`, `ArtistViewModel`)**: `LivingAlbumHero`, top tracks list, full discography `MusicCard` row, and related artists.
10. **Album Detail (`AlbumDetailScreen`, `AlbumViewModel`)**: Cover hero with Play All / Shuffle / Save Album actions and ordered `TrackRowItem` tracklist.
11. **Song Detail (`SongDetailScreen`, `SongDetailViewModel`)**: Artwork hero, queue/playlist/download/like/artist/album action pills, and similar tracks.
12. **Playlist Detail (`PlaylistDetailScreen`, `PlaylistDetailViewModel`)**: Custom playlist hero, inline title/description rename, local search, sort & `Offline only` filter, Desktop `TrackTableHeader`, move up/down or remove track controls, batch playback, and playlist deletion.

## Player Sheets & Desktop Ergonomics

- **`NowPlayingSheet` & `QueueSideSheet`**: Full-screen Mobile/Desktop Now Playing sheet (with swipe-to-dismiss, horizontal cover-swipe skip, queue reordering, and Autoplay Radio toggle) and Desktop `QueueSideSheet`.
- **Desktop Context Menus & Window Bounds**: Right-click context menus (`CardContextMenuAction`) on tracks/cards and persistent `window_bounds.json` window size/position restore in `Main.kt`.

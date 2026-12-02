# Compose Multiplatform Screen, Sidebar & Control Specifications

All screens run from shared Kotlin composables in `composeApp/src/commonMain/kotlin/com/kenjigames/ividsmusic/ui/` across Windows Desktop (`IVIDSMusic.exe`), Android Mobile, and Android TV (`IVIDSMusic.apk`).

---

## 1. Visual System, Brand Mark, Splash & Dual Loaders

- **Pure Neutral Palette (`IvidsColorTokens.kt`)**: Zero-tint neutral black/charcoal (`#000000`, `#090909` `ObsidianStage`, `#0A0A0A` `AbyssRail`, `#141414` `GlassSurface`, `#1C1C1C` `ElevatedDeck`, `#4DD0E1` `PrimaryCyan` strictly for active/primary brand controls, `#FFFFFF` `ChalkInk`).
- **Strictly Borderless UI**: Cards, pills, switches, segmented chips, and dialogs avoid borders/outlines and rely on tonal contrast (only TV D-pad focus uses `tvFocusable` focus rings).
- **Brand Mark (`IvidsBrandMark.kt`)**: Shared `IvidsBrandMark` (`COMPACT` for sidebar, `HERO` for splash) pairing `ic_ivids_brand` with a single-baseline annotated wordmark where `"IVIDS"` (`PrimaryCyan`, `ExtraBold`) and `"MUSIC"` / `"TV"` (`ChalkInk`, `SemiBold`) share the exact same font size and alignment.
- **Zero-Flash Startup & Splash (`IvidsSplashOverlay.kt`, `Main.kt`, `App.kt`)**:
  - Windows Desktop pre-sets Swing `UIManager` dark `#090909` defaults, defers `Window(visible = windowVisible)` until `#090909` window/contentPane backgrounds and dark Windows title bar are applied, and locks `ShellMode.DESKTOP` until initial maximized bounds settle (`>= 600x500dp`).
  - Both Desktop and Android render `IvidsSplashOverlay` (`#090909`, centered `HERO` `IvidsBrandMark`, `PrimaryCyan` spinner) and fade out cleanly once preferences/locale hydrate (`450ms..900ms` bounded).
- **Strict OOP Dual Loaders (`IvidsLoaders.kt`, `AsyncFieldState.kt`)**:
  - **`IvidsLoaderStyle.Vinyl` (`IvidsVinylLoader`)**: Reserved exclusively for **cover artwork loading** (`IvidsArtworkImage`) and **audio playback buffering** (`IvidsPlayCircleButton`).
  - **`IvidsLoaderStyle.Spinner` (`IvidsSpinnerLoader` + `IvidsLoadingIndicator`)**: Clean Canvas rotating arc spinner used for **full-page loads** (`AsyncContentHost`, `HomeScreen`, `SearchScreen`, `SongDetailScreen`, `GenreDetailScreen`, `RecommendedScreen`, `DesktopSubpagePreview`), **editorial description & lyrics fetching** (`AsyncFieldState<T>`), **search pagination**, and **downloader preview**.

---

## 2. Adaptive Shell, Sidebars & Contextual Loop

### Mobile (`< 600dp` width or `< 500dp` height — `MobileShellChrome.kt`)
- Edge-to-edge system inset chrome with `MobileTopHeader`, flat full-cell `MobileBottomBar`, swipeable `MiniPlayerBar` (horizontal swipe skip, tap to open `NowPlayingSheet`), and full-bleed `0.dp`-radius track/settings rows.

### Desktop & TV (`>= 600dp` width and `>= 500dp` height — `DesktopShellChrome.kt`, `DesktopPlayerChrome.kt`, `DesktopSubpagePreview.kt`)
- **Left Sidebar (`SidebarNavigationRail`)**: Collapsible (`236dp` expanded `>= 880dp`, `78dp` icon rail below `880dp`). Contains `IvidsBrandMark`, primary tabs (`Home`, `For You`, `Search`, `Library`, `You`, `Downloader`, `Settings`), `Liked Songs` shortcut, `New Playlist` button, and scrollable user playlists.
- **Top Bar (`DesktopTopBar`)**: Back arrow pinned far left; centered live search bar (`Ctrl+K` focus shortcut).
- **Right Floating Subpage Card (`DesktopFloatingSubpageCard`)**: `24dp` rounded Hero-style right panel (`16dp` outer margin, `BlurredArtworkBackdrop`, shared `DesktopSubpageHeaderBar` with Back, Expand-to-full-page, and Close buttons).
- **Player Deck vs Card/List Opening Rules**:
  - Clicking **artwork, song title, or Info (`i`)** in `DesktopPlayerDeck` opens `SongDetail` **in sidebar style first** (`preferSidebarOnDesktop = true`), expandable to full screen.
  - Clicking a **card or track row** on Home, Search, Library, Profile, Recommended, or Genre opens `SongDetail` **fully expanded** directly.
- **Contextual Sidebar Loop (`ContextualSidebarCoordinator`, Desktop `>= 1000dp`)**:
  - **Full Song Page** -> right companion sidebar shows **Artist** -> click **Expand** ->
  - **Full Artist Page** -> right companion sidebar shows **Most Popular Album** -> click **Expand** ->
  - **Full Album Page** (album info on top + ordered tracklist) -> right companion sidebar shows **Lead Track (or clicked track's) Song Info** -> click **Expand** -> back to **Full Song Page**.
  - Clicking `X` dismisses the companion sidebar for the current page without leaving the page.

---

## 3. Player Controls & Buttons Inventory

### Desktop Persistent Bottom Bar (`DesktopPlayerDeck` — 88dp, always visible)
- **Left (Track Context)**: Cover artwork (opens Song Info in sidebar), Track title (opens Song Info in sidebar), Artist name (opens Artist), Heart button (Like/Unlike), and inline Retry + Dismiss buttons on playback error.
- **Center (`PlaybackTransportControls`)**: Shuffle toggle (cyan when active), Previous, circular Play/Pause button (`IvidsPlayCircleButton`, displays Vinyl loader while buffering), Next, Repeat mode toggle (`OFF` / `ALL` / `ONE`, cyan when active), and interactive `IvidsScrubber` with elapsed/total time.
- **Right (Utilities)**: Download button (mint check when saved offline), Info (`i`) button (opens Song Info in sidebar), Queue toggle (cyan when open), Mute/Unmute toggle (cyan when unmuted), and Volume `IvidsScrubber`.

### Mobile `MiniPlayerBar` & Full-Screen `NowPlayingSheet`
- **`MiniPlayerBar`**: Cover, scrolling title (`IvidsMarqueeText`), artist, Like button, Play/Pause button (with Vinyl buffering loader), horizontal swipe left/right to skip next/previous, tap to expand `NowPlayingSheet`.
- **`NowPlayingSheet`**: Drag-down dismiss handle, horizontal cover-swipe skip, Song Info button, Artist link, Heart (Like), Dislike, Add to Playlist, Download, `PlaybackTransportControls` (Shuffle, Previous, Play/Pause, Next, Repeat, Scrubber), and **Queue tab** (jump to track, reorder Up/Down, remove track, Clear Queue, Autoplay Radio toggle).

### Global Desktop Keyboard Shortcuts (`Main.kt`, suppressed while typing via `TextInputShortcutGuard`)
- `Space` (Play/Pause), `Ctrl+K` (Focus Search), `Left`/`Right` (`-5s`/`+5s` seek), `Shift+Left`/`Shift+Right` (Previous/Next), `M` (Mute), `S` (Shuffle), `R` (Repeat), `L` (Like current), `Esc` (Dismiss overlay), plus hardware Media Keys.

---

## 4. All 14 Navigation Routes (`AppRoute.kt`) & Detail Page Actions

1. **Home (`HomeScreen`)**: Welcome/trending hero (`LivingAlbumHero`), recent listening, genre carousels (`MusicCard`), top artists, top albums, and view-style switcher (`Card` / `List` / `Grid`).
2. **For You (`RecommendedScreen`)**: Top interest chips, manual Refresh button, and algorithmic Discovery Mix, Genre Fusion, and Taste Match shelves.
3. **Search (`SearchScreen`)**: Category filter (`IvidsSegmentedBar`: All, Songs, Artists, Albums), release-year range slider, recent search history chips, browse genre cards, results, and Load More pagination button.
4. **Library (`LibraryScreen`)**: Tabs (`Liked Songs`, `Saved Albums`, `Playlists`), local search, sort (`Recent`, `Title`, `Artist`, `Duration`), `Offline only` toggle, batch Play All / Shuffle, and Create Playlist modal.
5. **Profile (`ProfileScreen`)**: Local listener stats (Liked Songs, Playlists, Minutes Played), avatar picker & name edit modal, recent listening history, top albums, and top genres progress bars.
6. **Downloader (`DownloaderScreen`)**: YouTube URL/playlist input, save folder browser (Desktop), 7-preset `BitrateSelector` (`4..320 kbps`), Start Download & Load Preview buttons, active download progress rows, and offline library list.
7. **Settings (`SettingsScreen`)**: Flat `#090909` list with `Autoplay Radio`, `Dynamic Album Tint`, `Language` (16 languages), `UI Scale` (`75%..150%`), `Default Audio Quality`, `Update Mode` (`AUTO`/`MANUAL`/`OFF`/`DEVELOPER`), `Error Log`, live cache size + `Clear Audio Cache`, `Reset Taste Scores`, and `Reset Preferences`.
8. **Settings Detail (`SettingsDetailScreen`)**: Flat radio/detail subpage with inline Collapse chevron when expanded on Desktop.
9. **Song Detail (`SongDetailScreen`)**: `LivingAlbumHero` (with inline Collapse chevron), genre chips, `SongDescriptionSection` (`AsyncFieldState` spinner/text + release year), Artist & Album context cards, similar tracks, and hero actions: **Play**, **Play Next**, **Add to Queue**, **Add to Playlist**, **Download**, **Like**.
10. **Album Detail (`AlbumDetailScreen`)**: `LivingAlbumHero` (album info at top + inline Collapse chevron), **Play All**, **Shuffle**, **Save Album**, and ordered `TrackItem` tracklist (clicking track info on Desktop opens that song in the right companion sidebar).
11. **Artist Detail (`ArtistDetailScreen`)**: `LivingAlbumHero`, **Play Top Track**, **Shuffle**, **Like Artist**, popular tracks list, discography albums row, and related artists.
12. **Playlist Detail (`PlaylistDetailScreen`)**: `LivingAlbumHero`, **Play All**, **Shuffle**, **Edit Details** (rename/description), **Delete Playlist**, local search/sort/offline filter, and per-track Move Up / Move Down / Remove actions.
13. **Genre Detail (`GenreDetailScreen`)**: Genre header with **Play All** / **Shuffle** and top tracks for the selected genre.
14. **Queue (`QueueScreen` / `QueueContentPanel`)**: Now Playing row, Up Next list with Jump / Move Up / Move Down / Remove / Song Details, Clear Queue, Autoplay Radio toggle, and inline Collapse chevron when expanded on Desktop.

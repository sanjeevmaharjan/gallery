# Gallery

A personal Android gallery app, built because the existing ones are bad:
bloated, ad-filled, cloud-pushing, or hiding every control in a menu.

Photos first, a configurable second tab, the rest in More. Fast. Offline by default. Yours.

## Design principles

- **No Material UI.** No `material3` dependency, no Material components, no
  dynamic color. The UI is custom, built from Compose foundation primitives
  (grids, pager, gestures, `BasicText`) with our own colors and type in
  `GalleryTheme.kt`. If a Material import ever sneaks in, that's a bug.
- **Masonry first, configurable second tab.** The home screen is a masonry of
  everything in ascending date order (oldest top, newest bottom, scroll up
  for older). A small floating pill (Photos | Secondary | More) overlays
  the bottom — no header line eating photo space; the secondary tab shows
  Folders, Favorites, or Vault, your choice, persisted.
- **Visible controls.** Actions are buttons in a bottom bar (Share /
  Favorite / Info / Delete), not mystery icons buried in overflow menus or
  long-presses. Icon labels are a setting, off by default for a clean look;
  More/Settings lists are always labeled.
- **One icon library: Lucide.** All icons are [Lucide](https://lucide.dev)
  (ISC/MIT, see `NOTICE`), vendored as vector drawables in
  `res/drawable/ic_*.xml` — no Material icons, no icon-font dependency.
  Icon size (small/medium/large) and icon labels (on/off, off by default)
  are settings; icon-only buttons keep 48dp touch targets and content
  descriptions.
- **Edge-to-edge done right.** targetSdk 35 draws under the status and
  navigation bars; every screen uses the shared `topBarInsets()` /
  `bottomBarInsets()` / `screenInsets()` helpers so no title bar overlaps
  the status bar and no bottom bar hides under the gesture bar.
- **No ads. No account. No cloud. No subscription. All features free.**
  The only network use in the app is OpenStreetMap map tiles, and only
  after explicit in-app consent (off by default; see the Map feature
  below). Everything else is fully offline.
- **Fast and local.** MediaStore queries + downscaled thumbnails, nothing
  phoning home, no background AI indexing.

## What works today (v0.4.0)

- Permission flow (Android 13+ granular media permissions, limited-access
  "selected photos" on Android 14+, legacy fallback)
- Masonry home screen (all photos/videos, ascending date, newest at bottom,
  scroll up for older) and a three-tab floating pill: Photos | Secondary
  (Folders/Favorites/Vault, configurable + persisted, default Folders) |
  More (chooser, other views, Trash, Settings). Focused tab label expands
  with animation; screen transitions fade/rise, sheets slide up, buttons
  and rows press-scale, selection badges pop in — all 120-250ms, nothing
  looping. Folders is a nested list (cover, name, count, latest date)
  under a compact switcher header; Favorites/Vault nest the same way.
  Scroll position is kept per screen (and per folder, and when returning
  from the viewer). Back: folder grid to Folders, Trash/Settings to More,
  tabs to Photos. The tab pill (and search button) hide while you scroll
  through pics and slide back on a small reverse scroll — no need to
  scroll to an end; they always show in selection mode and on
  More/Trash/Settings.
- Fast-scroll bar on the right edge of the grids: invisible when idle,
  fades in while scrolling, drag the thumb (or tap the track) to jump.
  The bubble label follows the sort — month/year when sorted by date,
  first letter when sorted by name, size range when sorted by size. In
  the default date sort the thumb sits at the bottom for the newest
  photos; drag it up to go back in time.
- Folder grid with cover thumbnails and item counts; photo/video grid per folder
- Immersive viewer: the photo fills the whole screen edge-to-edge,
  behind the system bars. Title/counter/back and the action tools are
  transparent gradient overlays floating over the photo, never lines of
  their own. Tap the photo to hide/show everything (tap dismisses the
  info panel first), or tap the eye button once to hide title, tools,
  hint, info, and the system bars (edge swipe reveals them transiently);
  tap again to bring chrome back. Controls also auto-hide after a few
  idle seconds (Settings > Auto-hide viewer controls, on by default).
  Swipe left/right for prev/next (also on video pages; short quick
  swipes page too), pinch to zoom
  and pan while zoomed, double-tap to toggle zoom, video playback with
  Play/Pause and ±10s overlay controls that hide with the chrome.
  Swipe up or long-press for file info / nerd stats (EXIF, dimensions,
  exact size, path, ids), swipe down to hide info or — if info is
  hidden — close back to the grid. A one-line gesture hint shows
  briefly when the viewer opens. Slideshow chrome is the same overlay.
  Photos load progressively: the cached thumbnail paints instantly,
  then a direct decode of the original swaps in at screen resolution
  (neighbors preload, zooming past 2x upgrades further), so the
  preview sharpens instead of staying at thumbnail quality.
- Overlay action bar (scrollable, nothing in a hidden menu): Share,
  Favorite, Info (incl. EXIF camera/ISO/aperture/exposure/focal
  length/date; GPS only if Android exposes it), Edit, Rename, Move,
  Copy, Vault, Slideshow, Delete
- Favorites: persisted locally, a secondary-tab view
- Delete with trash: Android 11+ system trash consent, Undo restores;
  pre-Android-11 falls back to direct delete
- Multi-select: long-press in masonry/folder grid, then Share / Favorite /
  Move / Copy / Vault / Delete many at once
- Move/copy between folders (existing folders or a new one under Pictures/),
  rename — with system write consent on Android 11+ where required
- Search (name/folder) and sort (date both ways, name, size) one-handed:
  a floating search button in the bottom thumb zone (bottom-right above
  the tab pill, dot when a query is active) opens a bottom-anchored
  panel — autofocused field just above the keyboard, clear button,
  result count, sort chips, hide folders (e.g. Screenshots, chat apps);
  tap outside or Back to dismiss
- Private vault: PIN-gated, copies encrypted with AES-256-GCM using an
  AndroidKeyStore key, stored in app-private storage; restore or delete
  from inside the vault. Adding to the vault does not auto-delete the
  original — delete it yourself if you want it only in the vault.
  Biometric unlock is not implemented yet (PIN only).
- Basic editor: rotate 90°, straighten ±15°, center-crop presets
  (Full/Square/4:3/3:4/16:9), saves a copy to Pictures/GalleryEdited.
  No free-form crop handles or filters yet.
- Map (More, and "View on map" in the viewer info panel when a photo
  has GPS): custom Canvas Web Mercator map with photo
  markers/clusters, pinch zoom, pan, tap a cluster for thumbnails,
  tap a thumbnail to open the viewer, "Open in Maps" hands off via a
  geo: intent. **Offline by default** (graticule, zero network).
  Online OpenStreetMap tiles are an explicit opt-in: a consent dialog
  on first map open explains that your IP address and the viewed map
  area go to OpenStreetMap's tile server, while photo GPS is never
  uploaded (markers are drawn locally); "Stay offline" is remembered
  and the choice can be changed anytime in Settings > Online map
  tiles (turning it off stops all fetching). Tile fetching follows
  the OSM tile usage policy: visible tiles only (no prefetch/bulk),
  max 2 concurrent downloads, app-identifying User-Agent, disk cache
  in cacheDir/map-tiles (~50 MB cap, honored at least 7 days), and
  "© OpenStreetMap contributors" attribution on the map. If tiles
  can't load, the map falls back to the offline graticule with a
  notice. GPS needs the media-location permission (Android redacts
  EXIF location without it), requested contextually when opening the
  map with an explanation; denial leaves an explanatory empty state.
- Trash (More): Android 11+ trashed items with counts, tap to select,
  Restore, Delete forever, Empty trash — all through the system consent
  dialogs. Below Android 11 it explains itself instead of pretending.
- Settings (More), persisted and applied live: secondary-tab choice, icon size
  (small/medium/large), icon labels on/off (off by default), grid density
  (compact/comfortable/large), video duration badges, default sort,
  slideshow interval (2/3/5/10s), auto-hide viewer controls, video
  autoplay, online map tiles on/off (off by default, see Map above),
  confirm before delete,
  thumbnail cache size (100/250/500 MB) with on-disk size + Clear cache,
  About (version, photo/video counts, total size, privacy note), and
  Reset settings to defaults.
- Thumbnail cache: in-memory LRU plus a size-capped disk cache
  (cacheDir/thumbnails, oldest-first eviction) for thumbnails; viewer-size
  bitmaps are memory-only. Keys include file size/date so edited files
  do not show stale thumbnails.
- Slideshow: auto-advance at the settings interval, Pause/Play, Prev/Next
- Fast first open: splash screen held only until first paint (1.8s hard
  cap), instant paint from a cached media index with background MediaStore
  refresh + diff, chunked first-load publishing, right-sized cached
  thumbnails
- Adaptive launcher icon (vector masonry tiles)
- Unit tests for folder grouping, sorting, search, selection, favorites,
  hidden folders, rename validation, slideshow, crop math, secondary-tab
  persistence + focused-label logic, fast-scroll
  thumb mapping (incl. the reversed masonry), bubble labels, the viewer
  swipe map, hide-on-scroll tab bar + viewer tap map, map
  projection/clustering/fit-bounds, slippy-tile math + visible-tile
  set, online-map consent defaults/round-trip, settings
  defaults/round-trip, and thumbnail cache
  key/eviction logic

## Gesture map

- Tabs: swipe left/right on Photos/Secondary/More switches tabs
  (drags starting on the fast-scroll track are ignored); long-press the
  secondary tab to choose what it shows. Tab pill hides while scrolling
  through pics, small reverse scroll brings it back.
- Masonry: pinch spread = larger thumbnails, pinch in = smaller
  (steps the persisted grid-density setting); long-press = multi-select;
  drag the fast-scroll thumb to jump.
- Viewer: swipe left/right prev/next; swipe up or long-press = info;
  drag down = close (photo follows your finger and fades; swipe down
  with info open hides info instead); tap = hide/show chrome (dismisses
  info first); eye button = hide everything incl. system bars;
  double-tap = zoom toggle; pinch/pan while zoomed (vertical gestures
  off while zoomed).
- Sheets (search/sort, destination picker, secondary chooser): swipe
  down on the drag handle, tap outside, or Back to dismiss.
- Search button: tap = search/sort panel; long-press with an active
  query = clear search.

## Building

Requirements: JDK 17, Android SDK 35.

```sh
# One-time: the Gradle wrapper JAR is a binary and isn't committed.
# Generate it once (needs a local Gradle 8.9+, or just open in Android Studio):
gradle wrapper --gradle-version 8.9

./gradlew testDebugUnitTest   # unit tests
./gradlew assembleDebug       # debug APK -> app/build/outputs/apk/debug/
```

CI (`.github/workflows/android.yml`) does the same on every push/PR to
`main`: sets up JDK 17 + Gradle, generates the wrapper if missing, runs unit
tests, builds the debug APK, and uploads it as a workflow artifact you can
download and install on your phone.

Package name is `com.sanjeevmaharjan.gallery` — change `applicationId` (and
the folder under `app/src/main/java/`) if you want something else.

## Roadmap

Done in v0.2.0: favorites, trash delete with undo, video playback, EXIF
info, multi-select, move/copy/rename, search + sort, hide folders, PIN
vault (encrypted), basic editor (rotate/straighten/center-crop presets),
slideshow, app icon, release-signing config (see below).

Still open:

- [ ] Biometric vault unlock (PIN only today)
- [ ] Free-form crop handles and filters in the editor
- [ ] Signed release APK/AAB published from CI (needs your keystore +
      secrets and a workflow update — see "Release signing")

## Release signing

No key material is committed. The release signing config reads, in order,
environment variables or a gitignored `keystore.properties` at the repo root:

```
GALLERY_KEYSTORE_PATH=/path/to/gallery.jks
GALLERY_KEYSTORE_PASSWORD=…
GALLERY_KEY_ALIAS=…
GALLERY_KEY_PASSWORD=…
```

Create a keystore once (keep it backed up — losing it means you cannot
update an installed release build):

```sh
keytool -genkeypair -v -keystore gallery.jks -alias gallery \
  -keyalg RSA -keysize 2048 -validity 10000
```

For CI, add repo secrets `GALLERY_KEYSTORE_BASE64` (base64 of the .jks),
`GALLERY_KEYSTORE_PASSWORD`, `GALLERY_KEY_ALIAS`, `GALLERY_KEY_PASSWORD`,
and extend `.github/workflows/android.yml` with a release job (exact YAML
was included in the roadmap-features PR description). Until then CI builds
the debug APK only, and `./gradlew assembleRelease` produces an unsigned
release APK locally.

## Tech

- Kotlin 2.0.21, Android Gradle Plugin 8.7.3, Gradle 8.9
- Jetpack Compose (foundation + ui only, BOM 2024.12.01)
- compileSdk / targetSdk 35, minSdk 26
- Single module (`:app`), no image-loading library (own memory+disk
  thumbnail cache over `ContentResolver.loadThumbnail`);
  `androidx.exifinterface` for EXIF, `androidx.core-splashscreen` for the
  splash screen

## License

MIT — see [LICENSE](LICENSE). Lucide icons: ISC/MIT — see [NOTICE](NOTICE).

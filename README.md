# Gallery

A personal Android gallery app, built because the existing ones are bad:
bloated, ad-filled, cloud-pushing, or hiding every control in a menu.

Masonry first, folders a floating tab away. Fast. Offline. Yours.

## Design principles

- **No Material UI.** No `material3` dependency, no Material components, no
  dynamic color. The UI is custom, built from Compose foundation primitives
  (grids, pager, gestures, `BasicText`) with our own colors and type in
  `GalleryTheme.kt`. If a Material import ever sneaks in, that's a bug.
- **Masonry first, folders a floating tab away.** The home screen is a masonry of
  everything in ascending date order (oldest top, newest bottom, scroll up
  for older); your real folders (Camera, Screenshots, WhatsApp, …) are one
  labeled button away.
- **Visible controls.** Actions are labeled buttons in a bottom bar
  (Share / Favorite / Info / Delete), not mystery icons buried in overflow
  menus or long-presses.
- **No ads. No account. No cloud. No subscription. All features free.**
  The app doesn't even request the INTERNET permission.
- **Fast and local.** MediaStore queries + downscaled thumbnails, nothing
  phoning home, no background AI indexing.

## What works today (v0.1.0 skeleton)

- Permission flow (Android 13+ granular media permissions, legacy fallback)
- Masonry home screen (all photos/videos, ascending date, newest at bottom)
- Folder grid with cover thumbnails and item counts
- Photo/video grid per folder, with video duration badges
- Full-screen viewer: swipe between items, pinch to zoom and pan
- Visible bottom action bar: Share (works), Info panel (name, folder, date,
  type, size, duration), Favorite and Delete are placeholders for now
- Unit tests for the folder-grouping logic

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

- [ ] Favorites (persist locally, favorites folder)
- [ ] Delete with trash (MediaStore trash flow, undo)
- [ ] Video playback in the viewer
- [ ] EXIF info (camera, ISO, aperture, location) in the info panel
- [ ] Multi-select (share/delete/move many at once)
- [ ] Move/copy between folders, rename
- [ ] Search and sort options (date, name, size)
- [ ] Hide folders / exclude screenshots & chat-app folders
- [ ] Private vault (PIN/biometric, encrypted)
- [ ] Basic editor (crop, rotate, straighten)
- [ ] Slideshow
- [ ] App icon (currently none set — add `mipmap` launcher icons)
- [ ] Release signing + signed APK/AAB in CI

## Tech

- Kotlin 2.0.21, Android Gradle Plugin 8.7.3, Gradle 8.9
- Jetpack Compose (foundation + ui only, BOM 2024.12.01)
- compileSdk / targetSdk 35, minSdk 26
- Single module (`:app`), no image-loading library yet (thumbnails via
  `ContentResolver.loadThumbnail`)

## License

MIT — see [LICENSE](LICENSE).

# Releasing Gallery (signed APK)

CI debug APKs are signed with an ephemeral debug key that changes between
runs, so Android can refuse in-place updates and force an
uninstall/reinstall that wipes favorites, vault, hidden folders, and
settings. A proper signed release fixes that permanently: same key every
release, in-place updates, and GitHub Releases that Obtainium can track.

Muse cannot edit `.github/workflows/*` or add repo secrets, so steps 1–3
are yours (one-time, ~10 minutes). Everything else is in this repo.

## ⚠️ Transition warning (read first)

The first signed release **cannot** update the debug build in place —
different signing certificate. You will uninstall the debug app once,
which wipes its data (favorites, vault copies, hidden folders, settings,
thumbnail cache). Do this transition **before** relying on favorites or
the vault, and never keep the sole copy of a photo in the vault. Every
release after that updates in place with data intact.

## 1. Generate the keystore (once, on your laptop)

```sh
keytool -genkeypair -v -keystore ~/gallery-release.jks -alias gallery \
  -keyalg RSA -keysize 2048 -validity 10000
```

- Choose strong, unique passwords for the keystore and the key (use the
  same password for both to keep CI simple, or different — the secrets
  below cover both).
- **Back up `~/gallery-release.jks` and both passwords in your password
  manager.** Losing the keystore means no future build can update the
  installed app — another uninstall/reinstall wipe.
- Never commit the `.jks` (`.gitignore` already covers `*.jks`,
  `*.keystore`, `keystore.properties`).

## 2. Add GitHub secrets

Encode the keystore:

```sh
base64 -w0 ~/gallery-release.jks > ~/gallery-release.jks.b64
```

In GitHub: repo **sanjeevmaharjan/gallery → Settings → Secrets and
variables → Actions → New repository secret**, add four secrets:

| Secret name | Value |
|---|---|
| `GALLERY_KEYSTORE_BASE64` | contents of `gallery-release.jks.b64` |
| `GALLERY_KEYSTORE_PASSWORD` | keystore password |
| `GALLERY_KEY_ALIAS` | `gallery` |
| `GALLERY_KEY_PASSWORD` | key password |

Delete the `.b64` file afterwards. Secrets are write-only in GitHub UI.

## 3. Replace the workflow file

Replace the entire contents of `.github/workflows/android.yml` with:

```yaml
name: Android CI

on:
  push:
    branches: [main]
    tags: ["v*"]
  pull_request:
    branches: [main]

permissions:
  contents: write

jobs:
  build:
    runs-on: ubuntu-latest
    steps:
      - uses: actions/checkout@v4
      - uses: actions/setup-java@v4
        with:
          distribution: temurin
          java-version: "17"
      - uses: gradle/actions/setup-gradle@v4
        with:
          gradle-version: "8.9"
      - name: Generate wrapper if missing
        run: |
          if [ ! -f gradlew ]; then gradle wrapper --gradle-version 8.9; fi
          chmod +x gradlew
      - name: Unit tests
        run: ./gradlew testDebugUnitTest
      - name: Debug APK
        run: ./gradlew assembleDebug
      - name: Upload debug APK
        uses: actions/upload-artifact@v4
        with:
          name: gallery-debug-apk
          path: app/build/outputs/apk/debug/app-debug.apk

  release:
    # Signed release only on version tags, never on PRs.
    if: startsWith(github.ref, 'refs/tags/v')
    needs: build
    runs-on: ubuntu-latest
    steps:
      - uses: actions/checkout@v4
      - uses: actions/setup-java@v4
        with:
          distribution: temurin
          java-version: "17"
      - uses: gradle/actions/setup-gradle@v4
        with:
          gradle-version: "8.9"
      - name: Generate wrapper if missing
        run: |
          if [ ! -f gradlew ]; then gradle wrapper --gradle-version 8.9; fi
          chmod +x gradlew
      - name: Decode keystore
        env:
          GALLERY_KEYSTORE_BASE64: ${{ secrets.GALLERY_KEYSTORE_BASE64 }}
        run: |
          echo "$GALLERY_KEYSTORE_BASE64" | base64 -d > "$RUNNER_TEMP/gallery-release.jks"
      - name: Signed release APK
        env:
          GALLERY_KEYSTORE_PATH: ${{ runner.temp }}/gallery-release.jks
          GALLERY_KEYSTORE_PASSWORD: ${{ secrets.GALLERY_KEYSTORE_PASSWORD }}
          GALLERY_KEY_ALIAS: ${{ secrets.GALLERY_KEY_ALIAS }}
          GALLERY_KEY_PASSWORD: ${{ secrets.GALLERY_KEY_PASSWORD }}
        run: ./gradlew assembleRelease
      - name: Upload release APK artifact
        uses: actions/upload-artifact@v4
        with:
          name: gallery-release-apk
          path: app/build/outputs/apk/release/app-release.apk
      - name: Publish GitHub Release
        env:
          GH_TOKEN: ${{ github.token }}
        run: |
          gh release create "$GITHUB_REF_NAME" \
            app/build/outputs/apk/release/app-release.apk \
            --title "Gallery $GITHUB_REF_NAME" \
            --generate-notes
```

Notes: `permissions: contents: write` lets the release job publish the
GitHub Release. The debug job is unchanged in behavior (tests + debug
artifact on push/PR). The release job runs only on `v*` tags.

## 4. Cut a release

1. Bump `versionCode` (+1, must always increase) and `versionName` in
   `app/build.gradle.kts`, merge to `main`.
2. Tag and push:
   ```sh
   git tag v0.5.0 && git push origin v0.5.0
   ```
   (Or create the tag in GitHub UI: Releases → Draft a new release →
   choose tag — but then CI builds after; the workflow publishes the
   release itself, so prefer pushing the tag.)
3. CI builds the signed APK and publishes a GitHub Release with
   `app-release.apk` attached.

First time only: uninstall the debug app, install the release APK, set
up favorites/vault again. After that, install each new release over the
old one — data stays.

## 5. Obtainium (optional auto-updates)

1. Install Obtainium (F-Droid / GitHub).
2. Add app → source: GitHub → `sanjeevmaharjan/gallery`.
3. It tracks GitHub Releases and offers the signed APK update in place.

## Local signed build (optional)

Create `keystore.properties` at repo root (gitignored):

```
GALLERY_KEYSTORE_PATH=/home/you/gallery-release.jks
GALLERY_KEYSTORE_PASSWORD=…
GALLERY_KEY_ALIAS=gallery
GALLERY_KEY_PASSWORD=…
```

Then `./gradlew assembleRelease`. Without env vars or this file,
`assembleRelease` produces an **unsigned** APK (not installable) instead
of silently using the debug key.

## Release build notes

- R8 minification + resource shrinking are on for release, with
  conservative keep rules in `app/proguard-rules.pro`. First release:
  smoke-test viewer, vault, map, editor, and settings after installing —
  R8 issues only show at runtime.
- `versionCode` can be overridden in CI via `GALLERY_VERSION_CODE`, but
  it must still increase monotonically; manual bumps are the default.

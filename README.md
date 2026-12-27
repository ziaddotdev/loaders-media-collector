# LOADERS

LOADERS is an Android app that downloads video and audio from the sites yt-dlp supports. It has an in-app browser and takes links from the Android share sheet, so a link can go from a page or another app straight into a download. The engine is youtubedl-android: a bundled yt-dlp, FFmpeg and CPython that run on the device, so nothing is processed on a server.

## Rocky Engine

The engine layer is called Rocky Engine. It is the part of LOADERS that fetches and finishes a download: the bundled yt-dlp, FFmpeg and CPython that run on the device, the per-platform providers, and the merge and save steps. The name covers that layer only: the components keep their own names, versions and licences, and the app's package name is unchanged.

## The download path

LOADERS picks a link out of what you paste, share, or open in the browser. It asks the engine for the formats the site really offers and you choose one, or take a preset such as the best video with audio. When the site serves video and audio separately, FFmpeg merges them into the container you chose.

A download runs in a foreground service with a notification that can pause, resume or cancel it, and it keeps running while the app is in the background. The finished file is written through MediaStore: video to `Movies/LOADERS`, audio to `Music/LOADERS`, with `Downloads/LOADERS` as the fallback when a build rejects the file type. Files can also be saved to a folder you pick. No storage permission is needed for any of this.

## Requirements

- Android 7.0 (API 24) or newer.
- A device with `arm64-v8a` or `x86_64`. These are the only ABIs the build produces.

## Install

Download the APK from the [releases page](https://github.com/ziaddotdev/loaders-media-collector/releases/latest) and open it. Android will ask you to allow installs from whichever app you downloaded with; allow it for that install. The app's own page is [loaders.ziad.devs.li](https://loaders.ziad.devs.li).

## Build from source

You need JDK 17 or newer, and the Android SDK with Platform 37.1, which is what the build compiles against (`compileSdk 37` with minor API level 1; `targetSdk` is 36). An internet connection is needed the first time for the Gradle dependencies. Set `ANDROID_HOME` to your SDK path, or open the project in Android Studio.

```bash
./gradlew :app:assembleDebug
```

The debug APK lands in `app/build/outputs/apk/debug/`.

Release builds are signed with a keystore the build reads from the environment: `KEYSTORE_PATH` (default `my-upload-key.jks` in the repository root), `STORE_PASSWORD` and `KEY_PASSWORD`, with the key alias `upload`.

```bash
export KEYSTORE_PATH=/absolute/path/to/upload-key.jks
export STORE_PASSWORD=...
export KEY_PASSWORD=...
./gradlew :app:assembleRelease
```

No keystore is committed and none should be. Without one, `assembleRelease` falls back to the debug signing config: it installs, but it will not match the certificate of the published APK, so it cannot update an existing install.

Tests:

```bash
./gradlew :app:testDebugUnitTest
./gradlew :app:connectedDebugAndroidTest
```

[docs/BUILDING.md](docs/BUILDING.md) covers the rest, including the two packaging settings the engine needs in order to run its native binaries.

## Project layout

Everything lives under `com.loadz` in `app/src/main/java/com/loadz`.

| Path | What is in it |
| --- | --- |
| `LoadersApplication.kt`, `MainActivity.kt`, `ExternalShareActivity.kt`, `AppContainer.kt` | App startup, the Compose host and navigation, the share-sheet entry point, and the dependency container |
| `browser/` | The in-app browser: WebView pool and tabs, history and bookmarks, and the WebView clients |
| `core/` | Shared helpers: app link parsing, URL and network guards, formatters, the diagnostics log, error types, licence text loading |
| `data/` | Room database, repositories, and DataStore settings |
| `domain/` | Models and interfaces for downloads, formats, settings, the engine, media merging and component updates |
| `download/` | The foreground service, the download queue manager, and the boot receiver that restores the queue |
| `engine/` | The yt-dlp engine implementation, the yt-dlp options it builds, and the site-specific routing |
| `media/` | Saving through MediaStore, and the FFmpeg merger |
| `ui/` | Compose screens, shared components, theme and navigation |
| `updates/` | The yt-dlp component update manager, its health check and its rollback |

More detail is in `docs/`: [ARCHITECTURE.md](docs/ARCHITECTURE.md), [BUILDING.md](docs/BUILDING.md), [PLATFORMS.md](docs/PLATFORMS.md) and [PRIVACY.md](docs/PRIVACY.md).

## Engine updates

yt-dlp is updated at runtime, not by rebuilding the app. LOADERS reads the official yt-dlp releases, checks the downloaded binary against the SHA-256 that release publishes, installs it, then runs a health check that probes the new version. If that health check fails, the previous copy is restored automatically and Settings tells you it happened. The app refuses an update outright when the engine cannot initialize, and when there is no restorable copy of the current yt-dlp to fall back to. While a backup exists, rollback can also be triggered by hand from Settings.

## Privacy

The app collects nothing. There is no account, no sign-in, no backend of its own, no analytics and no crash reporting. Settings, downloads, browser history and bookmarks, and the diagnostics log stay in app-private storage; finished files go to MediaStore or a folder you choose. The only network requests are the sites you ask for, the official yt-dlp release endpoints for updates, and the search engine you pick in the browser. [docs/PRIVACY.md](docs/PRIVACY.md) lists exactly what is stored, every request the app makes, and what each permission is for.

## Support

- **Bugs and feature requests:** [open an issue](https://github.com/ziaddotdev/loaders-media-collector/issues/new/choose). The templates ask for the LOADERS version, your Android version and phone model, the site you were downloading from, and the engine log line, which is what makes a report answerable in one reply.
- **A download that used to work and stopped:** try Settings -> Check for updates before reporting. Most broken sites are fixed by a yt-dlp update, not by a new LOADERS release.
- **Email:** _to be added_ <!-- TODO(contact): replace with the Proton address -->

## Licence

LOADERS is licensed under the GNU General Public License, version 3. See [LICENSE](LICENSE) for the full text.

Third-party components, their versions and their licences are recorded in [NOTICE.md](NOTICE.md), with a plain index in [LIBRARIES.md](LIBRARIES.md). The app also lists them on its Licences screen in Settings.

# Building

One checkout and one Gradle command. The engine, its Python runtime and its FFmpeg build arrive from Maven Central as normal dependencies, so there is nothing to compile by hand first.

## What you need

- JDK 17 or newer
- Android SDK with platform 37 (minor API level 1) and the matching build tools; `targetSdk` is 36
- Linux, macOS or Windows
- An internet connection the first time, for the Gradle dependencies

Set `ANDROID_HOME` to your SDK path, or let Android Studio do it for you.

There is nothing else to configure. The app needs no API keys and no account: the only thing it talks to at build time is Maven Central and the Google Maven repository. The Secrets Gradle Plugin is applied and reads `.env`, falling back to the committed `.env.example` for defaults, so an absent or empty `.env` builds fine; it is there only so a key can be added later without editing the build. The Google Services Gradle Plugin is declared in the version catalog and the root build but not applied to the app, so nothing here reads a `google-services.json`.

## Build

```bash
./gradlew :app:assembleDebug
```

The debug APK lands in `app/build/outputs/apk/debug/`.

One setting is not optional and is already in the project. It exists because Android will not execute a file that lives in the app's data directory, and the engine is an executable:

- `packaging { jniLibs { useLegacyPackaging = true } }` in `app/build.gradle.kts`

The source manifest does not declare `android:extractNativeLibs`; this packaging setting is what puts it in the merged manifest. Remove the block and the engine cannot start.

The app builds `arm64-v8a` and `x86_64`, which are the two ABIs in `abiFilters`. Add or drop ABIs there if you need to.

## Release build

The release build type uses a signing config that reads its keystore from `KEYSTORE_PATH`, `STORE_PASSWORD` and `KEY_PASSWORD`, and falls back to `my-upload-key.jks` in the repository root with the alias `upload`. Provide all three before `assembleRelease`:

```bash
export KEYSTORE_PATH=/absolute/path/to/upload-key.jks
export STORE_PASSWORD=...
export KEY_PASSWORD=...
./gradlew :app:assembleRelease
```

No keystore is in this repository, and none should ever be committed. The keystore is the app's identity: whoever holds it can publish updates to your installs.

## Things that will bite you

**`useLegacyPackaging`.** Covered above, and the single most common reason a fresh clone builds and then fails at runtime.

**Binary size.** The engine brings a Python runtime and FFmpeg for each ABI. A debug build with both ABIs is large. For day to day work, narrow `abiFilters` to `arm64-v8a`.

**16 KB page size.** If you replace or rebuild any native library yourself, it has to be linked with `-Wl,-z,max-page-size=16384`, or Android 15 devices with 16 KB pages will refuse to load it.

**Engine updates.** yt-dlp is updated at runtime from its official releases, not by rebuilding the app. If a site breaks, check for an engine update in Settings before changing code.

**Missing `google-services.json`.** Not needed. The Google Services plugin is not applied, so a fresh clone builds without a Firebase project.

## Tests

```bash
./gradlew :app:testDebugUnitTest
```

Instrumented tests need a device or an emulator:

```bash
./gradlew :app:connectedDebugAndroidTest
```

## A quick check on a device

```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Then in the app: Settings, engine info should show a yt-dlp version and no initialisation error, and the diagnostics log should contain the runtime starting cleanly. Paste a link, wait for the format sheet, download one 720p item, and confirm the saved file plays with sound.

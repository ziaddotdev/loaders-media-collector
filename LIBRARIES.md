# Libraries

Every library LOADERS uses, one row each: what it is, which version, its licence, where it comes from, and what the app uses it for. [NOTICE.md](NOTICE.md) carries the same set with the licence notices and the compliance notes; this file is the index.

The build declares a few more libraries in `gradle/libs.versions.toml` that are commented out in `app/build.gradle.kts` and are not part of the APK: Firebase, CameraX, Retrofit and Moshi, Play Services location, Accompanist permissions. They are not listed below because nothing links them.

## Engine

| Library | Version | Licence | Upstream | Used for |
| --- | --- | --- | --- | --- |
| youtubedl-android | 0.18.1 | GPL-3.0 | https://github.com/yausername/youtubedl-android | The Android wrapper around yt-dlp. Starts the extractor as a process on the device, carries the Python runtime and the FFmpeg build, and gives the app the Kotlin API for extraction, progress and cancellation. |
| yt-dlp | Official release, updatable at runtime | The Unlicense | https://github.com/yt-dlp/yt-dlp | Reads a link, lists the formats the source really offers, and downloads the chosen streams. |
| CPython | Bundled with the engine | PSF-2.0 | https://www.python.org/ | The interpreter yt-dlp runs on. |
| FFmpeg and ffprobe | Bundled with the engine, GPL build | GPL-3.0 (built with `--enable-gpl` and `--enable-version3`) | https://ffmpeg.org/ | Merges separate video and audio tracks, remuxes into the chosen container, and inspects the finished file. |
| QuickJS | Bundled with the engine | MIT | https://github.com/quickjs-ng/quickjs | JavaScript runtime for the challenge some sites put in front of a stream URL. |
| yt-dlp-ejs | Fetched by yt-dlp at runtime | The Unlicense | https://github.com/yt-dlp/ejs | The JavaScript challenge components yt-dlp asks for on demand. |

## App

All Apache-2.0 unless the licence column says otherwise.

| Library | Version | Licence | Upstream | Used for |
| --- | --- | --- | --- | --- |
| Kotlin standard library | 2.4.21 | Apache-2.0 | https://kotlinlang.org/ | The language runtime. |
| kotlinx.coroutines (core, android) | 1.10.2 | Apache-2.0 | https://github.com/Kotlin/kotlinx.coroutines | Concurrency for extraction, the download queue and progress reporting. |
| kotlinx.serialization-json | 1.8.0 | Apache-2.0 | https://github.com/Kotlin/kotlinx.serialization | Parses the JSON the engine returns. |
| androidx.core:core-ktx | 1.18.0 | Apache-2.0 | https://developer.android.com/jetpack/androidx/releases/core | Core Kotlin extensions. |
| androidx.core:core-splashscreen | 1.2.0 | Apache-2.0 | https://developer.android.com/develop/ui/views/launch/splash-screen | The launch screen. |
| androidx.activity:activity-compose | 1.10.1 | Apache-2.0 | https://developer.android.com/jetpack/androidx/releases/activity | Compose entry point for the single activity. |
| Compose BOM | 2024.09.00 | Apache-2.0 | https://developer.android.com/develop/ui/compose/bom | Version alignment for the Compose artifacts below. |
| androidx.compose.ui, ui-graphics | BOM | Apache-2.0 | https://developer.android.com/jetpack/androidx/releases/compose-ui | The UI toolkit and drawing. |
| androidx.compose.material3 | BOM | Apache-2.0 | https://developer.android.com/jetpack/androidx/releases/compose-material3 | Material 3 components and theming. |
| androidx.compose.material:material-icons-core, material-icons-extended | BOM | Apache-2.0 | https://developer.android.com/jetpack/androidx/releases/compose-material | Icons. |
| androidx.compose.ui:ui-tooling-preview | BOM | Apache-2.0 | https://developer.android.com/jetpack/androidx/releases/compose-ui | Compose previews in Android Studio. |
| androidx.lifecycle:lifecycle-runtime-ktx, lifecycle-runtime-compose, lifecycle-viewmodel-compose | 2.8.7 | Apache-2.0 | https://developer.android.com/jetpack/androidx/releases/lifecycle | Lifecycle-aware state and ViewModels. |
| androidx.navigation:navigation-compose | 2.8.9 | Apache-2.0 | https://developer.android.com/jetpack/androidx/releases/navigation | Screen navigation. |
| androidx.room:room-runtime, room-ktx | 2.7.0 | Apache-2.0 | https://developer.android.com/jetpack/androidx/releases/room | Local database for download tasks, the library index, browser history and bookmarks, and update history. |
| androidx.room:room-compiler | 2.7.0 | Apache-2.0 | https://developer.android.com/jetpack/androidx/releases/room | Room code generation at build time. |
| androidx.work:work-runtime-ktx | 2.10.0 | Apache-2.0 | https://developer.android.com/jetpack/androidx/releases/work | Deferrable work, including periodic engine update checks. |
| androidx.datastore:datastore-preferences | 1.1.7 | Apache-2.0 | https://developer.android.com/jetpack/androidx/releases/datastore | Settings storage. |
| androidx.webkit:webkit | 1.14.0 | Apache-2.0 | https://developer.android.com/jetpack/androidx/releases/webkit | The WebView features the in-app browser needs: a separate profile for private tabs, Safe Browsing, and algorithmic darkening. |
| OkHttp | 4.10.0 | Apache-2.0 | https://square.github.io/okhttp/ | HTTP client for release checks and verified update downloads. |
| Coil (coil-compose) | 2.7.0 | Apache-2.0 | https://coil-kt.github.io/coil/ | Loading thumbnails and images in Compose. |
| Media3 ExoPlayer (media3-exoplayer, media3-ui, media3-session) | 1.11.2 | Apache-2.0 | https://developer.android.com/media/media3/exoplayer | The in-app player: playback, tracks, subtitles, repeat mode and the player surface. |

## Fonts

| Asset | Licence | Upstream | Used for |
| --- | --- | --- | --- |
| IBM Plex Sans Arabic | OFL-1.1 | https://github.com/IBM/plex | The main UI typeface, Arabic and Latin in one family. |
| Space Grotesk | OFL-1.1 | https://github.com/floriankarsten/space-grotesk | The Rocky Engine wordmark and LOADERS brand headings. |
| JetBrains Mono | OFL-1.1 | https://github.com/JetBrains/JetBrainsMono | The diagnostics log. |

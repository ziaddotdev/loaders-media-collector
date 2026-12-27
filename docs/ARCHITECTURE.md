# Architecture

LOADERS is a single-module Android app in Kotlin, using Jetpack Compose for the interface and a plain manual dependency container instead of a DI framework. This document covers how the pieces fit together and why a few of them look unusual.

## Rocky Engine

The engine layer below is Rocky Engine. Everything from `engine/` down through `media/` and the download service is part of it: the bundled yt-dlp, FFmpeg and CPython, the per-platform providers, and the merge and save steps. Rocky Engine is a name for that layer, not a fork: the components keep their own names, versions and licences.

## Layers

```
ui/          Compose screens, shared components, theme
  home        paste a link, analyse it, start a download
  downloads   the queue, and the library of finished files: search, sort, open, share, save a copy
  settings    appearance, language, storage, network, updates, diagnostics
  components  engine components and their update state
  licenses    the in-app copy of NOTICE.md
domain/      models, format selection rules, contracts. No Android UI code
  format      FormatSelectionRules: which real formats to offer and how to pair them
  media       MediaMerger contract
  updates     component and update models
data/        Room database, DataStore settings, repositories
engine/      the yt-dlp engine and the per-platform providers
  routing     PlatformRouter, PlatformDownloadProvider, GenericYtDlpProvider
  youtube     YouTube provider and fragment policy
  pinterest   Pinterest extractor, resolver, format selector, audio validator
media/       FFmpeg merge and MediaStore saving
download/    queue manager, foreground service, boot receiver
browser/     the in-app browser
  engine      WebView factory, clients, download listener
  tabs        tab state and the most-recently-used tab manager
  data        history and bookmark DAOs, and their repository
  domain      URL policy, models, and the hand it gives to the extractor
  downloads   direct file downloads, and the handoff into the download queue
  ui          browser screen, address bar, home, history, bookmarks, tab switcher
updates/     official component update checks, verification and rollback
core/        error mapping, diagnostics log, locale, network monitor, formatters
```

Screens do not talk to yt-dlp themselves. The ViewModels go through the `DownloadEngine` contract in `domain/engine` and everything else goes through the repositories, so the engine can be replaced without touching a screen.

## The engine

Media extraction is yt-dlp, through the standard [youtubedl-android](https://github.com/yausername/youtubedl-android) library. It is a Gradle dependency, not vendored code: the library bundles the yt-dlp executable and the Python runtime that runs it, provides the Kotlin API the app calls, and merges the native binaries into the APK.

That shape is deliberate. yt-dlp is a Python program that is replaced often, and the library runs it as a process on a bundled interpreter rather than linking it as a native binary. That means the extractor can be updated on its own schedule, which matters because sites change and a stale extractor is a broken app.

### Why the executables are named `lib*.so`

Android 10 and later refuse to execute a file that lives in the app's data directory, and refuse to load a library from there too. The only directory an app may execute from is its native library directory, and the packager only puts files named `lib*.so` there. So the interpreter, the QuickJS CLI, `ffmpeg` and `ffprobe` all ship as `lib*.so` inside `jniLibs`, and one build setting is required to keep them executable:

- `packaging { jniLibs { useLegacyPackaging = true } }` in `app/build.gradle.kts`

The source manifest does not declare `android:extractNativeLibs`; this packaging setting is what puts it in the merged manifest. Remove the block and the engine cannot start.

### Format selection

`FormatSelectionRules` decides what to offer from what the source returned:

- a muxed video and audio stream is preferred when it is good enough
- otherwise the best video-only and best audio-only streams are paired and merged
- a silent video is accepted as a video without an audio track rather than reported as a failure, because some sources genuinely publish muted clips
- nothing is offered that the source did not return, so a quality that does not exist cannot be picked

After the merge, `FfmpegMediaMerger.inspect` checks the output for the tracks that should be there. A download is only marked complete once that check passes.

### Platform providers

`PlatformRouter` decides which provider handles a URL. YouTube and Pinterest have their own providers, because both need handling beyond the generic path: YouTube for fragment policy and JavaScript challenges, Pinterest for pins that resolve to an image, a muted video or a redirect. Everything else goes through `GenericYtDlpProvider`, which passes any valid `http` or `https` URL straight to yt-dlp with no domain allowlist. There is no list of permitted sites to keep in sync.

## Downloads

`DownloadQueueManager` owns the task list and the concurrency limit. `DownloadForegroundService` keeps work alive while the app is in the background and posts the progress notification with pause and cancel actions. `BootCompletedReceiver` restores the queue after a restart when there is unfinished work.

A task moves through queued, extracting, ready, downloading, merging, verifying, completed, with paused, failed, cancelled, waiting-to-retry and resume-unsupported as the side exits. Failures map to a small set of error codes in `core/AppError.kt` so the UI can explain what happened instead of showing a stack trace: private or restricted content, no suitable format, expired URL, rate limited, insufficient storage, network lost, merge failed, verification failed, resume unsupported.

## Engine updates

`OfficialComponentUpdateManager` checks the official release channels and `ComponentUpdateWorker` runs the check in the background, once a day, only when there is no download in progress and the Wi-Fi-only setting allows it. The components it tracks are seeded with their source repository and release page, so the app can always say where a version came from.

Only yt-dlp is updatable at runtime. An update is the `yt-dlp` binary from yt-dlp's latest official GitHub release: it is downloaded to a staging file with resume support, checked against the SHA-256 that release publishes and against the shape of a yt-dlp executable, copied into the engine's yt-dlp directory with the previous copy kept as a backup, and then health checked by asking the engine for its version. If the health check fails, the backup is restored, the app says so, and the failure is written to the update history.

The JavaScript challenge components are not part of that path. yt-dlp is started with `--remote-components ejs:github`, so it fetches the components it needs from its own release channel while it runs. Everything else, CPython, FFmpeg and QuickJS, is a native library inside the APK and changes only with a signed app release, because Android does not allow an app to swap its own executables.

## The browser

The browser is a normal `WebView` stack in `browser/`, kept apart from the extraction code. `BrowserWebViewFactory` builds the WebView: file and content access off, mixed content never allowed, Safe Browsing and algorithmic darkening where the WebView supports them, and a separate WebView profile for private tabs so their cookies and history never mix with the normal profile. `BrowserWebViewClient` and `BrowserChromeClient` own navigation, and `BrowserUrlPolicy` decides what a typed string is: a URL, a search query for the chosen engine, or a scheme the app refuses to open.

`BrowserTabManager` holds the tabs and evicts the least recently used one past its cap. History and bookmarks live in the same Room database as the download queue, and `BrowserRepositoryImpl` records a visit for a normal tab but never for a private one.

There are two ways a page becomes a download. A media page is handed to the extractor: `AnalyzeCurrentPageUseCase` passes the URL to `DownloadEngine` and the usual format sheet follows, so a page opened in the browser gets the same real format list as a pasted link. A direct link to a file is downloaded by `DirectFileDownloadManager` instead, with the same public-network guard the rest of the app uses, and it appears in the browser's downloads sheet.

## Data

Room holds download tasks, the library index, browser history and bookmarks, and update history. DataStore holds settings. Nothing leaves the device, and there is no server component to leave it to.

## Tests

`app/src/test` runs on the JVM with Robolectric. The tests cover URL validation and routing, `FormatSelectionRules` including the muted single-stream and dual-track merge cases, error code mapping, FFmpeg track inspection, the SHA-256 enforcement and rollback path for updates, the browser's URL policy, tab eviction, history redaction and bookmark rules, and the app container. Live extraction against real sites is not covered by automated tests, because that depends on the sites; [PLATFORMS.md](PLATFORMS.md) records what has been verified on a device and what has not.

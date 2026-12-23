# LOADERS Diagnostics: Technical Specification

| Field | Value |
| --- | --- |
| Document | LOADERS-Diagnostics-Spec |
| Version | 1.0 |
| Date | 21 December 2026 |
| Status | Proposed, supersedes the Diagnostics screen as merged in PR #2 |
| Applies to | LOADERS `com.ziadev.loaders`, version 1.0.0 (versionCode 1), minSdk 24, targetSdk 36 |
| Audience | The developer maintaining the LOADERS codebase |

This document specifies a diagnostics and error-report tool inside the LOADERS Android app. It defines what the report contains, how the log behind it is captured, what must never appear in it, how the two actions (copy and share) behave, the exact text format, the limits, and the acceptance criteria a reviewer can run through. Section 11 gives the Kotlin shape of every class involved so the work can be cut into commits without further design.

---

## 1. Purpose and scope

LOADERS runs media extraction on the device: a Kotlin app, a bundled CPython interpreter, yt-dlp, a GPL build of FFmpeg and ffprobe, and a QuickJS runtime. When a download fails, a merge produces the wrong file, or an engine update refuses to apply, the user sees a short error string. The cause lives in a stack trace, a component version, or a device property that the user cannot see and would not know to send.

The diagnostics tool closes that gap. It produces one plain-text report that carries the state of the install, the state of every bundled and updatable component, the last failure with its exception type and stack, and the recent log. The user copies it or shares it, and the report arrives complete.

In scope:

1. A Diagnostics screen under **Settings → Advanced → Diagnostics**.
2. A structured, thread-safe, in-memory log that the whole app writes to.
3. A report builder that renders the log and a fixed set of device and component facts as plain text.
4. Copy to clipboard and share as text or as a `.txt` file.
5. Redaction rules that hold in debug and release builds.

Out of scope:

1. Uploading the report anywhere. There is no backend, and this feature adds none.
2. Crash reporting, analytics, or remote logging.
3. Persisting the log across process death, beyond the single last-failure record defined in section 3.7.
4. Reading other apps' data, the clipboard, the user's media, or anything outside the app sandbox.

Design rule that governs the rest of the document: the report is assembled from facts the app already holds plus a bounded in-memory log. Nothing is fetched over the network to build it, and nothing is read that the app would not otherwise touch while doing its normal work.

## 2. Where it lives and how it is reached

### 2.1 Placement

The screen sits under **Settings → Advanced → Diagnostics**. It is not part of the About section. Today the row lives in the About card of `SettingsScreen.kt` (`settings_diagnostics_row`, first row of `settings_section_about`); that row moves to a new Advanced section and the About card keeps only licence, repository and version rows.

### 2.2 Settings structure after the change

`SettingsScreen.kt` renders its sections as a single `LazyColumn` of `LoadersSectionHeader` items followed by `ExpressiveSettingsCard` blocks. The section order becomes:

1. Appearance (`settings_section_appearance`)
2. Downloads (`settings_section_downloads`)
3. Engines (`settings_section_engines`)
4. Browser (`settings_section_browser`)
5. Advanced (`settings_section_advanced`) - new
6. About (`settings_section_about`)

The Advanced card holds one row for now:

| Property | Value |
| --- | --- |
| Headline | `R.string.diagnostics_entry_title` ("Diagnostics") |
| Supporting | `R.string.diagnostics_entry_desc` ("Build and share a technical report of this install") |
| Leading icon | `Icons.Default.BugReport` |
| Trailing | `Icons.AutoMirrored.Filled.KeyboardArrowRight` |
| Test tag | `settings_diagnostics_row` (unchanged) |
| Click | `onNavigateToDiagnostics()` |

Placing it in Advanced rather than About is deliberate. The report contains stack traces and internal version numbers. A user who opens About is looking for the licence and the version string; a user who opens Advanced is looking for machinery, and a bug report is machinery.

### 2.3 Navigation

`LoadersRoute.Diagnostics` already exists as a `@Serializable data object` in `LoadersDestinations.kt` and is wired in `MainActivity`. The route does not change. Only the row that navigates to it moves.

### 2.4 Screen anatomy

`DiagnosticsScreen` is a `Column` with a `LoadersTopBar` and a body:

1. Top bar title: `R.string.diagnostics_title` ("Diagnostics"), back arrow, and two actions: copy (test tag `diagnostics_copy_button`) and share (`diagnostics_share_button`). Both are `IconButton`s with content descriptions from string resources, and both fire `HapticFeedbackType.LongPress` before acting.
2. A one-line summary under the top bar: `report size in lines and KiB`, for example `142 lines, 11.4 KiB`. This tells the user whether they are about to share something large.
3. The body: the rendered report in a monospace `LazyColumn` (`JetBrains Mono` via the existing `FontFamily.Monospace`), one report line per row, 2dp vertical padding.
4. Empty state: when the log holds no entries the body shows `R.string.diagnostics_empty` centred, and both actions still work because the report always renders its header and device sections.
5. A `Clear log` text button at the bottom of the list, guarded by a confirmation dialog. Clearing empties the log buffer only; the device and component sections are unaffected.

The screen never blocks on the network. The component section reads from the local Room table (`ComponentRecord`), so it renders instantly from the last known state. A refresh of component versions is a separate, explicit action on the Engines screen.

## 3. Report contents

Every field below is required unless the row says otherwise. "Source" names where the value comes from in the current codebase.

### 3.1 Header

| Field | Source | Example |
| --- | --- | --- |
| `report_format` | constant | `1` |
| `generated_at` | `Clock` at build time, ISO-8601 with offset | `2026-12-21T22:41:07+02:00` |
| `report_id` | 8 hex chars from `SecureRandom` | `7f3c1a9e` |
| `app_version` | `BuildConfig.VERSION_NAME` | `1.0.0` |
| `app_version_code` | `BuildConfig.VERSION_CODE` | `1` |
| `build_type` | `BuildConfig.BUILD_TYPE` | `release` |
| `package` | `BuildConfig.APPLICATION_ID` | `com.ziadev.loaders` |

`report_id` exists so two reports in the same second can be told apart when a user sends both. It carries no device or user information.

### 3.2 App section

| Field | Source | Notes |
| --- | --- | --- |
| `first_install` | `PackageInfo.firstInstallTime` | ISO-8601, local offset |
| `last_update` | `PackageInfo.lastUpdateTime` | ISO-8601, local offset |
| `installer` | `PackageManager.getInstallSourceInfo` | `com.android.vending`, `org.fdroid.fdroid`, `null` (sideload), `unknown` on API < 30 |
| `debuggable` | `ApplicationInfo.FLAG_DEBUGGABLE` | `true`/`false` |
| `process_uptime` | elapsed time since `Application.onCreate` | seconds |
| `locale` | `Resources.getConfiguration().locales[0]` | BCP-47 tag |
| `locale_list` | all locales in the configuration | comma separated |
| `theme` | current `uiMode` night bit | `light`/`dark` |

### 3.3 Device section

| Field | Source | Notes |
| --- | --- | --- |
| `manufacturer` | `Build.MANUFACTURER` | capitalised as today |
| `model` | `Build.MODEL` | |
| `device` | `Build.DEVICE` | |
| `hardware` | `Build.HARDWARE` | |
| `android_release` | `Build.VERSION.RELEASE` | `15` |
| `api_level` | `Build.VERSION.SDK_INT` | `35` |
| `security_patch` | `Build.VERSION.SECURITY_PATCH` | `2026-11-01` |
| `abis` | `Build.SUPPORTED_ABIS` | comma separated, primary first |
| `primary_abi` | `Build.SUPPORTED_ABIS[0]` | `arm64-v8a` |
| `is_64_bit` | `Process.is64Bit()` | |
| `device_fingerprint_hash` | SHA-256 of `Build.FINGERPRINT`, first 12 hex chars | see section 5, this replaces the raw fingerprint |

The raw `Build.FINGERPRINT` is not included. It identifies a build and, combined with other data, narrows a device to a region and carrier. The 12-character hash is enough to tell whether two reports came from the same build image, which is the only question the raw value answers.

### 3.4 Display section

| Field | Source | Notes |
| --- | --- | --- |
| `resolution_px` | `WindowMetrics.currentWindowMetrics.bounds` | `1080x2400` |
| `size_dp` | same bounds divided by density | `393x873` |
| `density_dpi` | `DisplayMetrics.densityDpi` | `440` |
| `density` | `DisplayMetrics.density` | `2.75` |
| `font_scale` | `Configuration.fontScale` | `1.0` |
| `smallest_width_dp` | `Configuration.smallestScreenWidthDp` | `392` |
| `orientation` | `Configuration.orientation` | `portrait`/`landscape` |
| `refresh_rate` | `Display.refreshRate` on API 30+, else `unknown` | `120.0` |

### 3.5 Storage section

| Field | Source | Notes |
| --- | --- | --- |
| `internal_total` | `StatFs(filesDir.path)` | bytes, plus MiB in the value line |
| `internal_free` | same | |
| `internal_available_to_app` | `filesDir.usableSpace` | respects quotas |
| `cache_free` | `cacheDir.usableSpace` | |
| `external_app_total` | `StatFs(getExternalFilesDir(null))` | omitted when external storage is not mounted |
| `external_app_free` | same | |
| `app_data_bytes` | bounded walk of `filesDir` | capped at 10,000 files; reports `>=` when capped |
| `app_cache_bytes` | bounded walk of `cacheDir` | same cap |
| `media_output_bytes` | bounded walk of the app's `Downloads/LOADERS` directory | same cap |

Sizes are printed as raw bytes and as a human-readable value: `internal_free: 41234567168 (39.3 GiB)`. Raw bytes first so two reports compare without parsing units.

### 3.6 Memory section

| Field | Source | Notes |
| --- | --- | --- |
| `ram_total` | `ActivityManager.MemoryInfo.totalMem` | bytes plus MiB |
| `ram_available` | `MemoryInfo.availMem` | |
| `low_ram_device` | `ActivityManager.isLowRamDevice` | |
| `memory_class` | `ActivityManager.memoryClass` | MiB |
| `large_memory_class` | `ActivityManager.largeMemoryClass` | MiB |
| `heap_max` | `Runtime.maxMemory()` | bytes plus MiB |
| `heap_used` | `Runtime.totalMemory() - Runtime.freeMemory()` | |
| `native_heap` | `Debug.getNativeHeapAllocatedSize()` | debug builds and release builds alike, it is a cheap call |

"RAM class" in the sense the report needs is `memory_class` plus `low_ram_device`. Those two decide whether the app is running in a constrained configuration, which is what a reviewer needs when a merge runs out of memory on a 2 GB device.

### 3.7 Components section

One row per `ComponentRecord` in the Room table, ordered by a fixed component order, not by database order:

1. `yt-dlp` (`ID_YT_DLP`)
2. `yt-dlp-ejs` (`ID_EJS`)
3. `youtubedl-android` (`ID_WRAPPER`)
4. `FFmpeg` (`ID_FFMPEG`)
5. `ffprobe` (`ID_FFPROBE`)
6. `QuickJS Runtime` (`ID_JS_RUNTIME`)
7. `CPython` (synthesised, see below)

Per component:

| Field | Source |
| --- | --- |
| `installed` | `ComponentRecord.installedVersion`, or the live probe where one exists |
| `latest_known` | `ComponentRecord.latestKnownVersion`, or `unknown` |
| `status` | `ComponentRecord.updateStatus`, one of `UP_TO_DATE`, `UPDATE_AVAILABLE`, `CHECKING`, `UPDATING`, `FAILED`, `UNAVAILABLE` |
| `strategy` | `RUNTIME_UPDATABLE` or `APP_RELEASE_BUNDLED` |
| `last_checked` | `lastCheckedAt` as ISO-8601, or `never` |
| `last_updated` | `lastUpdatedAt` as ISO-8601, or `never` |
| `rollback` | `available` / `unavailable`, from `canRollback` |
| `checksum` | first 12 hex chars of `checksum`, or `none` |
| `asset` | host and file name of `downloadAssetUrl` with the query string stripped, or `none` |

`yt-dlp` gets one extra field, `live_probe`, because its installed version can change without a database write: `YtDlpDownloadEngine.refreshYtDlpVersion()` probes the binary with `--version`. The report calls the cached probe value; it does not spawn a process at render time. If the probe has never run, `live_probe: unknown`.

`CPython` has no `ComponentType` today and is not in the Room table. The collector synthesises it: the wrapper bundles the interpreter and exposes no version API in 0.18.1, so the value comes from `EngineRuntime.pythonVersion`, a constant recorded at build time next to the wrapper version and updated when the wrapper dependency changes. If a future wrapper exposes the runtime version, the collector prefers the live value and the constant becomes the fallback. The report marks a constant-sourced value `(build constant)` so a reviewer knows it was not probed.

### 3.8 Last failure section

The report carries one failure record, the most recent one that the app recorded, persisted so it survives process death:

| Field | Notes |
| --- | --- |
| `when` | ISO-8601 with offset |
| `phase` | `CHECK`, `DOWNLOAD`, `VERIFY`, `INSTALL`, `ROLLBACK`, `MERGE`, `EXTRACT`, `OTHER` |
| `component` | component id for update failures, `n/a` for download or merge failures |
| `task_id` | download task id when the failure belongs to one, else `n/a` |
| `exception_type` | fully qualified class name, for example `java.io.IOException` |
| `message` | first 500 characters of `Throwable.message`, redacted |
| `frames` | first 30 stack frames, `Class.method(File.kt:123)`, oldest-first order as the JVM produced them |
| `cause_chain` | up to 3 causes, `Caused by: <type>: <message>` |

The record is written by `UpdateFailureStore` (new) from the update path (`OfficialComponentUpdateManager`), the merge path (`FfmpegMediaMerger`), and the download queue (`DownloadQueueManager`). It is one record, overwritten each time, stored as JSON in `filesDir/diagnostics/last_failure.json`. It is not a history; the Room `UpdateHistoryRecord` table already carries history for updates, and the log carries the immediate context.

Stack frames are filtered before storage: frames from `com.ziadev.loaders` and `com.example` are kept in full; framework frames are kept only if they are within the first three of the trace; `java.lang.reflect` and `android.os.Handler` dispatch frames are dropped. This keeps a 30-frame budget on the code that actually failed.

### 3.9 Log section

The log section prints the buffered entries oldest first, one entry per line, in the format defined in section 7.4. Section 4 defines how entries are captured.

### 3.10 Section order

Sections always appear in this order, and a section with no data still appears with an explicit placeholder:

1. Header (lines 1-7)
2. `[APP]`
3. `[DEVICE]`
4. `[DISPLAY]`
5. `[STORAGE]`
6. `[MEMORY]`
7. `[COMPONENTS]`
8. `[LAST_FAILURE]`
9. `[LOG]`

Fixed order matters more than it looks. Two reports from two builds can be diffed line by line when the order never varies.

---

## 4. Log capture

### 4.1 Data model

A log entry is a record, not a formatted string. The current implementation stores `List<String>` inside `MutableStateFlow`, formatted at write time, which throws away the level and the tag as soon as the line exists and copies the whole list on every write. Both problems are fixed by the model below.

```kotlin
data class LogEntry(
    val seq: Long,          // monotonic, assigned under the lock
    val at: Long,           // System.currentTimeMillis()
    val level: LogLevel,
    val tag: String,        // 1..32 chars, [A-Za-z0-9_-]
    val message: String,    // already redacted, capped at 512 chars
    val stack: List<String> = emptyList(), // frames for ERROR/ASSERT only
)
```

`seq` is what makes ordering stable when two threads write in the same millisecond and what lets the renderer state "entries 411-1410 shown, 411 older dropped" without guessing.

### 4.2 Buffer

| Property | Value | Rationale |
| --- | --- | --- |
| Max entries | 1,000 | Ten times the current 200; a failed update plus a failed merge plus the surrounding queue traffic fits comfortably |
| Max characters per entry | 512 | Matches the cap already applied in `DiagnosticsLog.redactSensitive` |
| Max stack frames per entry | 30 | Enough to reach app code from a framework entry point |
| Max total bytes | 512 KiB | Hard ceiling so the buffer cannot grow a heap problem on a low-RAM device |
| Eviction | oldest first, on every write that overflows | A diagnostic log is only useful near the failure |

Both limits are enforced: entries are evicted when the count exceeds 1,000 or when the summed size of `message` plus `stack` exceeds 512 KiB, whichever trips first. Evicted entries increment `droppedCount`, which the renderer reports once at the top of the log section.

The buffer is created once in `AppContainer` (`val diagnosticsLog = DiagnosticsLog()`) and injected into every consumer, exactly as today. There is no static singleton and no second instance.

### 4.3 Thread safety

Writes arrive from the main thread (Compose callbacks), the download foreground service, `Dispatchers.IO` coroutines in the update manager, the yt-dlp stdout/stderr gobblers, and the FFmpeg process reader. The design therefore assumes concurrency, not main-thread writes.

- One `ReentrantLock` guards the buffer. `tryLock` is not used; a log write is microseconds and must not be skipped.
- Write path: redact, cap, append, evict, increment `droppedCount`, release. No allocation beyond the entry itself, no list copy of the whole buffer.
- Read path: `snapshot()` takes the lock, copies the entries into an immutable list, releases, and returns. Copying 1,000 entries costs about 40 microseconds, which is acceptable at render time and unacceptable per write.
- Observation: a `MutableStateFlow<Snapshot>` is published from a single coroutine that samples the buffer at most every 250 ms while a collector is active, plus once immediately after any write that carries level `ERROR` or above. The UI therefore never recomposes per log line, and an error appears without waiting for the next tick.
- Reentrancy: if a log call happens while the renderer holds the lock (for example a `toString()` that logs), the lock is reentrant and the entry is appended normally.

### 4.4 Levels and release behaviour

```kotlin
enum class LogLevel { VERBOSE, DEBUG, INFO, WARN, ERROR, ASSERT }
```

| Build | VERBOSE | DEBUG | INFO | WARN | ERROR | ASSERT |
| --- | --- | --- | --- | --- | --- | --- |
| Debug | recorded | recorded | recorded | recorded | recorded | recorded |
| Release, default | dropped at the call | dropped at the call | recorded | recorded | recorded | recorded |
| Release, verbose toggle on | recorded | recorded | recorded | recorded | recorded | recorded |

The verbose toggle is a switch in the Advanced section (`settings_advanced_verbose_logging`) that sets `DiagnosticsSettings.verboseLogging`. It is session-scoped: it resets to off on process start, so a user cannot leave a release build in a state that writes every debug line forever. The toggle row states what it does in one sentence and shows the buffer size it will fill.

There is no `BuildConfig.DEBUG` guard anywhere on the logging path. The filter is a runtime level check, so a release build keeps writing the same INFO/WARN/ERROR lines a debug build writes. That property already holds today and must not regress: a grep for `BuildConfig.DEBUG` inside `core/DiagnosticsLog.kt`, `domain/updates/`, `media/` and `download/` must return nothing.

`android.util.Log` is not used anywhere in the project, and this feature does not introduce it. Logcat output would duplicate the buffer, would be visible to other apps on old API levels, and would be stripped differently by minification.

### 4.5 Who writes to the log

The tag set is fixed so reports from different builds remain comparable. New writers must reuse an existing tag or add one to this table.

| Tag | Written by | Typical content |
| --- | --- | --- |
| `Engine` | `YtDlpDownloadEngine` | engine init, yt-dlp version probe result, init failure |
| `Updates` | `OfficialComponentUpdateManager` | check results, download start and failure, checksum rejection, install, health check, rollback |
| `Download` | `YtDlpDownloadEngine`, provider routing | extraction start, format chosen (resolution, codec, container), progress milestones at 25/50/75 percent, completion |
| `Queue` | `DownloadQueueManager` | enqueue, resume, save, completion, failure with error code |
| `MediaMerger` | `FfmpegMediaMerger` | ffmpeg command shape (input count, output container), probe result, transcode fallback, failure |
| `YouTube` | `YouTubeDownloadProvider` | provider-specific decisions (fragment policy, client selection) |
| `Pinterest` | `PinterestMediaResolver` | provider-specific decisions |
| `Browser` | browser module | tab lifecycle, download handoff; no URLs |
| `Settings` | settings and DataStore | a setting changed, named by key, never by value when the value is free text |

What each writer must respect:

1. `message` is built from constants and numbers, never by concatenating a URL, a title, a file name, or anything the user typed.
2. A failure is logged through `logException(tag, phase, throwable)`, which stores the exception type, the redacted message and the filtered frames. PR #1 introduced `logException`; this specification keeps it and extends it with the phase.
3. Progress lines are sampled. A download that reports every 200 ms must not fill the buffer; the engine logs at the 25, 50 and 75 percent marks plus completion.

### 4.6 What is deliberately excluded

The following never enters the buffer, at any level, in any build:

1. Media URLs, including the query string, the signature parameters, and the path. Only the host may be logged, and only in the form `host=youtube.com`.
2. Media titles, file names and output paths. The log records the extension and the byte size instead.
3. Account identifiers of any kind: Google account, YouTube cookies, session identifiers.
4. Cookies, `Authorization` headers, `Set-Cookie` values, and any header value.
5. Anything the user typed: search terms, the contents of the URL field, folder names chosen in the system picker.
6. Clipboard contents. The app never reads the clipboard except to write the report.
7. File paths outside the app sandbox. Paths inside it are normalised (section 5.3).
8. The full device fingerprint, IMEI, serial, Android ID, advertising ID, or any identifier that survives a reinstall.
9. Content of downloaded files, format JSON bodies, and yt-dlp metadata dumps. A JSON body may be summarised by counts and keys, never by values.

### 4.7 Lifetime

The buffer lives as long as the process. It is not written to disk, not mirrored to Room, and not restored after the process is killed. The only failure data that survives process death is the single `last_failure.json` record from section 3.8, which is written deliberately, redacted the same way, and capped at 8 KiB.

### 4.8 Overflow behaviour

When the buffer is full, the oldest entry is dropped and `droppedCount` increments. The renderer prepends one synthetic line inside the log section:

```
[log] 411 older entries dropped from a 1000-entry buffer
```

This line is produced at render time and is not stored, so it cannot itself overflow the buffer.

## 5. Privacy and redaction

These are hard requirements. A build that violates one of them does not ship.

### 5.1 Requirements

| ID | Requirement |
| --- | --- |
| P1 | No personal media URL with its query string, token or signature ever appears in the report. Only a bare host may appear. |
| P2 | No account identifier, cookie, auth header, or session value appears. |
| P3 | No file path outside the app sandbox appears. Inside paths are normalised to `<appdata>/`, `<cache>/`, `<external>/`, `<media>/`. |
| P4 | No clipboard content appears. The app never reads the clipboard. |
| P5 | Nothing the user typed appears: search terms, typed URLs, folder names. |
| P6 | No stable device identifier appears: IMEI, serial, Android ID, advertising ID. The fingerprint appears only as a 12-hex hash. |
| P7 | Redaction runs at write time and again at render time. Two independent passes, so a bug in one does not leak. |
| P8 | The report is plain text and is never uploaded by the app. Sharing is the user's action through the system share sheet. |
| P9 | A unit test asserts that a corpus of dirty inputs produces a report matching none of the forbidden patterns. The test fails the build. |

### 5.2 Redaction pipeline

`Redactor` is a pure object with one public function:

```kotlin
object Redactor {
    fun redact(input: String): String
}
```

It applies an ordered list of rules. Order matters: the URL rule runs before the token rule, so a token inside a URL is removed as part of the URL rather than leaving a dangling key.

| Order | Rule | Action |
| --- | --- | --- |
| 1 | Absolute URL with scheme | Keep scheme and host, replace the rest with `/…`; strip query and fragment entirely |
| 2 | Query parameters (`signature`, `sig`, `lsig`, `token`, `auth`, `access_token`, `key`, `cookie`, `expires`, `policy`, `hdnts`, `sparams`) | Replace value with `[REDACTED]` (keeps the existing regex in `DiagnosticsLog`) |
| 3 | Header lines (`Cookie`, `Authorization`, `Set-Cookie`, `X-Goog-*`) | Replace value with `[REDACTED]` |
| 4 | Bearer and Basic tokens (`Bearer <token>`, `Basic <base64>`) | Replace token with `[REDACTED]` |
| 5 | Long opaque tokens: 32+ chars of `[A-Za-z0-9_\-\.=]` | Replace with `<token>` |
| 6 | Email addresses | Replace with `<email>` |
| 7 | Phone numbers in E.164 and local Egyptian form | Replace with `<phone>` |
| 8 | IPv4 and IPv6 literals | Replace with `<ip>` |
| 9 | Sandbox paths | `/data/user/0/com.ziadev.loaders` and `/data/data/com.ziadev.loaders` become `<appdata>`; `cacheDir` becomes `<cache>`; `/storage/emulated/0` and `/sdcard` become `<external>`; the app's `Downloads/LOADERS` becomes `<media>` |
| 10 | Home directory and any remaining absolute path under `/data/` or `/storage/` | Replace the leading segment with `<path>` and keep only the last component's extension |
| 11 | Control characters, tabs, and newlines inside a message | Replace with a single space, so one entry stays one line |

Rule 5 is the safety net for tokens the named rules do not know about. Rule 11 protects the report format itself: an embedded newline in a message would otherwise forge a line.

### 5.3 Path normalisation detail

A path is normalised by prefix match against the app's own directories, resolved at first use: `filesDir`, `cacheDir`, `noBackupFilesDir`, `getExternalFilesDir(null)`, and the MediaStore output directory. Anything else absolute is reduced to `<path>/…/<ext>`. The intent is that a report says `merge output: <cache>/merge/out.mkv` rather than naming the user's folder structure.

### 5.4 How redaction is tested

1. `RedactorTest` holds a fixture file, `diagnostics-redaction-fixtures.txt`, with one dirty input per line and its expected output on the next line. It covers signed media URLs, Google Video CDN URLs with `expire` and `sig`, Pinterest CDN URLs, cookie headers, bearer tokens, base64 blobs, file paths on internal and external storage, Arabic text, emoji, and control characters.
2. `ReportLeakGateTest` builds a full report from a synthetic state, every field of which is loaded with a hostile value, then asserts that the rendered text matches none of the forbidden patterns: `https?://\S+\?`, `[A-Za-z0-9_\-]{32,}`, email, phone, `/storage/`, `/data/data/`, `IMEI`, `android_id`. This is requirement P9.
3. `DiagnosticsLogTest` asserts the 512-character cap, the 1,000-entry eviction, the byte ceiling, and that an `ERROR` write publishes a snapshot immediately.
4. A manual acceptance step in section 10 runs one real failing download with the device in verbose mode and reads the shared file looking for anything that should not be there. Automated tests catch patterns; this step catches judgment errors.

---

## 6. Report assembly

### 6.1 Shape

The report is built by one pure function and a fixed list of collectors.

```kotlin
object DiagnosticsReport {
    fun build(snapshot: DiagnosticsSnapshot, now: Instant): String
}

data class DiagnosticsSnapshot(
    val environment: DiagnosticsEnvironment,
    val app: AppFacts,
    val device: DeviceFacts,
    val display: DisplayFacts,
    val storage: StorageFacts,
    val memory: MemoryFacts,
    val components: List<ComponentRecord>,
    val lastFailure: UpdateFailure?,
    val log: List<LogEntry>,
    val droppedLogEntries: Int,
)
```

`build` takes everything it needs as arguments. It reads no system service, no file, no clock. That is what makes it testable and what lets `ReportLeakGateTest` drive it with hostile values. The collectors run in the ViewModel, once per screen open and on pull to refresh, and produce the snapshot.

### 6.2 Collectors

```kotlin
interface DiagnosticsCollector<T> {
    val id: String
    fun collect(): T
}
```

| Collector | Produces | Where it runs |
| --- | --- | --- |
| `EnvironmentCollector` | `DiagnosticsEnvironment` (existing class, extended with `is64Bit`, `installer`, `debuggable`) | main thread, cheap |
| `AppFactsCollector` | install and update times, process uptime, locales, theme | main thread |
| `DeviceCollector` | build fields, ABIs, fingerprint hash | main thread |
| `DisplayCollector` | metrics, density, font scale, refresh rate | main thread |
| `StorageCollector` | `StatFs` values, bounded directory walks | `Dispatchers.IO` |
| `MemoryCollector` | `ActivityManager` and `Runtime` values | main thread |
| `ComponentCollector` | `ComponentUpdateManager.observeComponents().first()` plus the synthesised CPython row | `Dispatchers.IO` |
| `FailureCollector` | `UpdateFailureStore.read()` | `Dispatchers.IO` |
| `LogCollector` | `diagnosticsLog.snapshot()` | main thread, copy under lock |

Each collector call is wrapped in `runCatching` and a 1-second `withTimeout`. A collector that throws or times out contributes its section placeholder (`unavailable: <reason>`) and the rest of the report still renders. A diagnostics tool that crashes on a broken device property is worse than no diagnostics tool.

### 6.3 Render time and size

Rendering 1,000 log entries plus about 120 field lines takes single-digit milliseconds. The ViewModel builds the snapshot on `Dispatchers.Default`, publishes the rendered string in `DiagnosticsUiState.report`, and the screen renders the string split by lines. The screen never renders the report on every recomposition: the string is a state value that only changes when the snapshot changes.

## 7. Report format

### 7.1 Rules

1. UTF-8, `\n` line endings. No BOM.
2. ASCII only in keys and section headers. Values may be any script, including Arabic, and are printed as-is.
3. Field lines are `key: value`, key in `snake_case`, one space after the colon.
4. Section headers are `[NAME]` in upper case, alone on their line, preceded by one blank line.
5. Timestamps are ISO-8601 with the device's offset: `2026-12-21T22:41:07+02:00`. No locale-formatted dates anywhere.
6. Byte sizes print raw bytes then the human value in parentheses.
7. Booleans print `true` / `false`.
8. Missing values print `unknown`; an empty list prints `none`.
9. Every line is at most 512 characters. Longer values are cut and suffixed `…`.
10. The report ends with `[END]`. Its presence is what proves the file was not truncated in transit.

### 7.2 Exact layout

```
LOADERS-DIAGNOSTICS v1
generated: 2026-12-21T22:41:07+02:00
report_id: 7f3c1a9e
app: 1.0.0 (1) release
package: com.ziadev.loaders

[APP]
first_install: 2026-12-15T19:02:44+02:00
last_update: 2026-12-21T18:40:11+02:00
installer: com.android.vending
debuggable: false
process_uptime_s: 812
locale: ar-EG
locale_list: ar-EG,en-US
theme: dark

[DEVICE]
manufacturer: Samsung
model: SM-A266B
device: a26x
hardware: mt6855
android_release: 15
api_level: 35
security_patch: 2026-11-01
abis: arm64-v8a, armeabi-v7a
primary_abi: arm64-v8a
is_64_bit: true
device_fingerprint_hash: 4b91c0d2a7e5

[DISPLAY]
resolution_px: 1080x2340
size_dp: 393x851
density_dpi: 440
density: 2.75
font_scale: 1.0
smallest_width_dp: 392
orientation: portrait
refresh_rate: 120.0

[STORAGE]
internal_total: 126579605504 (117.9 GiB)
internal_free: 41234567168 (39.3 GiB)
internal_available_to_app: 40967888896 (38.2 GiB)
cache_free: 40967888896 (38.2 GiB)
external_app_total: 126579605504 (117.9 GiB)
external_app_free: 41234567168 (39.3 GiB)
app_data_bytes: 18432000 (17.6 MiB)
app_cache_bytes: 268435456 (256.0 MiB)
media_output_bytes: 1048576000 (1.0 GiB)

[MEMORY]
ram_total: 8354197504 (7.8 GiB)
ram_available: 2147483648 (2.0 GiB)
low_ram_device: false
memory_class: 512
large_memory_class: 512
heap_max: 536870912 (512.0 MiB)
heap_used: 96468992 (92.0 MiB)
native_heap: 41943040 (40.0 MiB)

[COMPONENTS]
yt-dlp
  installed: 2025.12.01
  latest_known: 2025.12.15
  status: UPDATE_AVAILABLE
  strategy: RUNTIME_UPDATABLE
  last_checked: 2026-12-21T21:10:00+02:00
  last_updated: 2026-12-19T08:22:41+02:00
  rollback: available
  checksum: a1b2c3d4e5f6
  asset: github.com/yt-dlp
  live_probe: 2025.12.01
yt-dlp-ejs
  installed: bundled
  latest_known: unknown
  status: UP_TO_DATE
  strategy: APP_RELEASE_BUNDLED
  last_checked: never
  last_updated: never
  rollback: unavailable
  checksum: none
  asset: none
youtubedl-android
  installed: 0.18.1
  status: UP_TO_DATE
  strategy: APP_RELEASE_BUNDLED
FFmpeg
  installed: 0.18.1-ffmpeg
  status: UP_TO_DATE
  strategy: APP_RELEASE_BUNDLED
ffprobe
  installed: 0.18.1-ffprobe
  status: UP_TO_DATE
  strategy: APP_RELEASE_BUNDLED
QuickJS Runtime
  installed: 0.18.1-quickjs
  status: UP_TO_DATE
  strategy: APP_RELEASE_BUNDLED
CPython
  installed: 3.8 (build constant)
  status: UP_TO_DATE
  strategy: APP_RELEASE_BUNDLED

[LAST_FAILURE]
when: 2026-12-21T21:58:31+02:00
phase: DOWNLOAD
component: yt-dlp
task_id: 8f21
exception_type: java.io.IOException
message: Download failed for yt-dlp (installed 2025.12.01, target 2025.12.15): unexpected end of stream
frames:
  at com.example.updates.OfficialComponentUpdateManager.downloadUpdate(OfficialComponentUpdateManager.kt:412)
  at com.example.updates.OfficialComponentUpdateManager.access$downloadUpdate(OfficialComponentUpdateManager.kt:44)
  at com.example.ui.screens.components.ComponentsViewModel$onUpdate$1.invokeSuspend(ComponentsViewModel.kt:88)
cause_chain:
  Caused by: java.io.EOFException: unexpected end of stream

[LOG]
# 1000 entries, oldest first, 411 older dropped
22:40:58.011 I/Engine Initialized yt-dlp (2025.12.01) & FFmpeg
22:41:02.113 I/Updates Checking yt-dlp releases at github.com
22:41:02.980 I/Updates yt-dlp 2025.12.15 available (checksum verified)
22:41:03.221 E/Updates Download failed for yt-dlp (installed 2025.12.01, target 2025.12.15): java.io.IOException: unexpected end of stream
    at com.example.updates.OfficialComponentUpdateManager.downloadUpdate(OfficialComponentUpdateManager.kt:412)
    at com.example.ui.screens.components.ComponentsViewModel$onUpdate$1.invokeSuspend(ComponentsViewModel.kt:88)

[END]
```

Rows after the first two are abbreviated in this sample. Every component prints the full field set listed in section 3.7, in the order given there.

### 7.3 Stable header

The first line is exactly `LOADERS-DIAGNOSTICS v1` in every build, every locale, every report. It is the string a reader or a script matches to recognise the format, and its version suffix is the only part that changes when the format changes. `app:` on line 4 identifies the build.

Two reports are comparable when lines 1 and 4 match. The screen shows the line count and size before either action runs (section 2.4), so a user who pastes two reports into one message knows which build each one describes.

### 7.4 Log line format

```
HH:mm:ss.SSS L/Tag message
```

- `HH:mm:ss.SSS` is the wall clock at write time, in the device's time zone. The report's `generated:` timestamp carries the offset, so a reader can place the lines.
- `L` is the first letter of the level: `V D I W E A`.
- `Tag` is the writer's tag, no spaces.
- Stack frames follow on their own lines, indented four spaces, prefixed `at `.

The wall-clock format matches what the current `DiagnosticsLog` produces (`HH:mm:ss`), extended with milliseconds so two events in the same second keep their order.

## 8. Actions

### 8.1 Copy to clipboard

1. `ClipboardManager.setPrimaryClip(ClipData.newPlainText("LOADERS diagnostics", report))`.
2. On API 33 and above, set `ClipDescription.EXTRA_IS_SENSITIVE` in the clip's `extras` so the system clipboard preview does not render the report on screen. The flag does not restrict reading; it stops the preview from showing stack traces to anyone glancing at the phone.
3. Show the existing `R.string.diagnostics_copied` snackbar.
4. Long-press haptic before the action, as today.

The clipboard is not cleared afterwards. The user asked for the report; clearing it silently would break the paste they are about to do.

### 8.2 Share

The share action picks one of two intents by report size. The threshold is 64 KiB.

**Text variant, report at or under 64 KiB**

```kotlin
Intent(Intent.ACTION_SEND).apply {
    type = "text/plain"
    putExtra(Intent.EXTRA_SUBJECT, subject)
    putExtra(Intent.EXTRA_TEXT, report)
}
context.startActivity(Intent.createChooser(intent, subject))
```

`EXTRA_TEXT` travels inside a binder transaction. Android's transaction buffer is about 1 MiB shared with everything else the receiving app does, and several messaging apps copy extras into their own state before showing a composer. 64 KiB keeps the report well clear of a `TransactionTooLargeException` and keeps the message editable in apps that inline the text.

**File variant, report over 64 KiB**

1. Write the report to `cacheDir/diagnostics/LOADERS-diagnostics-yyyyMMdd-HHmmss.txt` (ASCII digits, device time zone).
2. `FileProvider.getUriForFile(context, "${BuildConfig.APPLICATION_ID}.fileprovider", file)`.
3. Build the intent:

```kotlin
Intent(Intent.ACTION_SEND).apply {
    type = "text/plain"
    putExtra(Intent.EXTRA_SUBJECT, subject)
    putExtra(Intent.EXTRA_STREAM, uri)
    clipData = ClipData.newRawUri("LOADERS diagnostics", uri)
    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
}
```

The `ClipData` is what grants the read permission to the target chosen in the chooser on API 16 through 32; the flag alone covers the common case but not every target that reads the stream through a nested intent.

**FileProvider**

The app already declares `androidx.core.content.FileProvider` with authority `${applicationId}.fileprovider` and `@xml/file_paths`. The existing paths cover `external-files-path Download/`, `files-path downloads/` and `files-path downloads_temp/`. This feature adds one line to `res/xml/file_paths.xml`:

```xml
<cache-path name="diagnostics" path="diagnostics/" />
```

No manifest change, no new provider, no new permission.

**Subject**

`LOADERS diagnostics, 1.0.0 (1), 2026-12-21 22:41`

Built from constants and the version code, never from the device model or anything user-supplied.

**Chooser title**

`R.string.diagnostics_share` ("Share report").

### 8.3 Large report handling

The rendered report is capped at 1 MiB before either action runs:

1. If the non-log sections plus the log exceed 1 MiB, log entries are dropped from the oldest end until the total fits. Non-log sections are never truncated, because they are the part a reviewer cannot reconstruct.
2. The dropped count is reported in the `#` line at the top of `[LOG]`, so the file says what it lost.
3. With the log capped at 512 KiB (section 4.2), the 1 MiB ceiling is a backstop for a future section, not something a normal report reaches.

### 8.4 Failure behaviour

| Condition | Behaviour |
| --- | --- |
| No app handles `ACTION_SEND` (`ActivityNotFoundException`) | Copy the report to the clipboard, show a snackbar: "No app accepted the share, the report is on your clipboard" |
| File write fails (storage full, permission) | Fall back to the text variant if the report is under 64 KiB, otherwise show "Could not write the report" and offer copy |
| `FileProvider` returns no URI | Same as a write failure |
| Clipboard service unavailable | Show "Could not copy the report"; do not crash. `setPrimaryClip` on a null service is the one place a cast can throw, and the existing code already guards it with `as?` |
| Snapshot build throws | The ViewModel catches, renders a minimal report (header plus `error: report build failed, <type>`), and the screen shows a retry action |
| Share cancelled by the user | No message. Cancelling is a valid answer |

### 8.5 Cleanup

`cacheDir/diagnostics/` is pruned on `Application.onCreate`: files older than 24 hours are deleted, and the directory is kept under 5 files by deleting the oldest. The directory is also cleared by the app's existing "clear cache" affordance, because it is inside `cacheDir`.

---

## 9. Limits and failure behaviour

| Item | Limit | Behaviour at the limit |
| --- | --- | --- |
| Log entries in memory | 1,000 | Oldest evicted, `droppedCount` incremented |
| Characters per log entry | 512 | Cut, suffixed `…` |
| Stack frames per entry | 30 | Kept from the top of the trace, app frames prioritised |
| Log bytes in memory | 512 KiB | Oldest evicted until under the ceiling |
| Report size | 1 MiB | Oldest log entries dropped, count reported in the `#` line |
| `EXTRA_TEXT` share | 64 KiB | Above it, the file variant is used |
| Last failure record | 8 KiB on disk | Message cut at 500 characters, frames cut at 30, causes at 3 |
| Storage directory walk | 10,000 files per directory | Value prefixed `>=` |
| Collector call | 1 second | Section renders `unavailable: timeout` |
| Cached report files | 5 files, 24 hours | Oldest deleted at app start |
| Empty report | n/a | Header and device sections still render; `[LOG]` prints `# 0 entries` and `(empty)`; copy and share stay enabled |
| Empty log with a failure recorded | n/a | `[LAST_FAILURE]` carries the failure, so an empty log still produces a useful report |
| Share target missing | n/a | Clipboard fallback plus snackbar |
| Share cancelled | n/a | Silent |

Truncation rules in one sentence: non-log sections are never truncated, the log is truncated from the oldest end, and every truncation is stated in the report.

## 10. Acceptance criteria

A reviewer runs these on a release build, on a device running API 24 or newer. Each line is pass or fail.

**Placement and navigation**

- [ ] Settings shows a section header "Advanced" between Browser and About.
- [ ] The Advanced card holds a Diagnostics row with the bug icon and a chevron.
- [ ] The About card no longer contains the Diagnostics row.
- [ ] Tapping the row opens the Diagnostics screen; back returns to Settings with the scroll position preserved.
- [ ] The row's test tag is still `settings_diagnostics_row` and the screen's list tag is still `diagnostics_log_list`.

**Content**

- [ ] The report starts with `LOADERS-DIAGNOSTICS v1` on line 1 and ends with `[END]`.
- [ ] Sections appear in the order APP, DEVICE, DISPLAY, STORAGE, MEMORY, COMPONENTS, LAST_FAILURE, LOG.
- [ ] App version name, version code, build type and package match the installed APK.
- [ ] Android release, API level, manufacturer, model and primary ABI are present and correct.
- [ ] Screen size in px and dp, density, font scale and orientation are present.
- [ ] Total and free internal storage are present and change after adding a large file.
- [ ] `memory_class` and `low_ram_device` are present.
- [ ] All seven component rows appear, each with status, strategy, last checked and last updated.
- [ ] A component with no check yet prints `last_checked: never`, not an empty value.
- [ ] The CPython row is present and marked `(build constant)` when not probed.

**Failure capture**

- [ ] Force a yt-dlp update failure with the network cut mid-download. `[LAST_FAILURE]` shows phase `DOWNLOAD`, the exception type, the message, and at least one app frame.
- [ ] Kill the app, reopen Diagnostics. The same failure is still there (it survived process death).
- [ ] Force a merge failure on a task whose audio track is missing. `[LAST_FAILURE]` shows phase `MERGE` and an FFmpeg-related message, and the log holds the matching `MediaMerger` lines.

**Log**

- [ ] The `[LOG]` header line states the entry count and the dropped count.
- [ ] Each log line matches `HH:mm:ss.SSS L/Tag message`.
- [ ] Turning on the Advanced verbose toggle makes DEBUG lines appear after a fresh download; killing the app turns it off again.
- [ ] In a release build with verbose off, no DEBUG line appears in the report.
- [ ] Clearing the log empties `[LOG]`, leaves `[COMPONENTS]` and `[LAST_FAILURE]` intact, and asks for confirmation first.

**Privacy**

- [ ] Run a real download of a signed CDN URL. The report contains no `?`, no `sig=`, no `expire=`, and no media URL path; only a bare host appears.
- [ ] The report contains no file path outside the app sandbox; sandbox paths appear as `<appdata>`, `<cache>`, `<external>` or `<media>`.
- [ ] The report contains no email address, phone number, cookie value, or `Authorization` value.
- [ ] The report contains no device serial, IMEI, Android ID, or advertising ID.
- [ ] The raw `Build.FINGERPRINT` does not appear; only a 12-hex `device_fingerprint_hash`.
- [ ] Copy the report, then check that the clipboard preview on API 33 or newer does not show its contents.
- [ ] `ReportLeakGateTest` and `RedactorTest` pass.

**Actions**

- [ ] Copy puts the full report on the clipboard and shows the confirmation snackbar.
- [ ] Pasting into a notes app reproduces the report exactly, including the `[END]` line.
- [ ] Share opens the system chooser with the subject `LOADERS diagnostics, <version> (<code>), <date time>`.
- [ ] Sharing into an email app produces a body that matches the clipboard content.
- [ ] With a synthetic 200 KiB report, share produces the file variant: a `.txt` attachment named `LOADERS-diagnostics-yyyyMMdd-HHmmss.txt` that opens in a text editor.
- [ ] The file variant works when the receiving app is chosen from the chooser on API 24 and on API 34.
- [ ] With no share target installed, the clipboard fallback and its snackbar appear instead of a crash.
- [ ] Cancelling the chooser shows no message.

**Build and code**

- [ ] A grep for `BuildConfig.DEBUG` across `core/DiagnosticsLog.kt`, `domain/updates/`, `media/` and `download/` returns nothing.
- [ ] A grep for `android.util.Log` across `app/src/main/java` returns nothing.
- [ ] The release build passes `assembleRelease` with minification on, and the stack frames in `[LAST_FAILURE]` still carry class and method names (section 11.9).
- [ ] The Diagnostics screen opens in under 300 ms on a cold start with a full buffer.

## 11. Kotlin implementation sketch

### 11.1 Files

New or changed, relative to `app/src/main/java/com/example/`:

```
core/
  DiagnosticsLog.kt          changed: structured entries, levels, ring buffer
  Redactor.kt                new: the redaction rules
  DiagnosticsSettings.kt     new: verbose toggle, session-scoped
domain/model/
  DiagnosticsModels.kt       new: LogEntry, LogLevel, UpdateFailure, DiagnosticsSnapshot
  ComponentModels.kt         unchanged
domain/updates/
  UpdateFailureStore.kt      new: persists the last failure as JSON
  OfficialComponentUpdateManager.kt   changed: logException with phase, write the failure record
media/FfmpegMediaMerger.kt   changed: write the failure record on merge failure
download/DownloadQueueManager.kt    changed: write the failure record on task failure
ui/screens/diagnostics/
  DiagnosticsEnvironment.kt  moved out of DiagnosticsReport.kt, extended
  DiagnosticsCollectors.kt   new: the nine collectors
  DiagnosticsReport.kt       changed: renders the snapshot in the format of section 7
  DiagnosticsShare.kt       new: copy, text share, file share, fallbacks
  DiagnosticsViewModel.kt    changed: snapshot building, refresh, clear
  DiagnosticsScreen.kt       changed: summary line, clear action, confirmation dialog
ui/screens/settings/SettingsScreen.kt  changed: Advanced section, row moved out of About
res/xml/file_paths.xml       changed: cache-path for diagnostics/
res/values/strings.xml       changed: new strings
res/values-ar/strings.xml    changed: Arabic for the same strings
```

### 11.2 DiagnosticsLog

```kotlin
class DiagnosticsLog(
    private val capacity: Int = 1_000,
    private val maxEntryChars: Int = 512,
    private val maxTotalBytes: Int = 512 * 1024,
    private val settings: DiagnosticsSettings,
) {
    private val lock = ReentrantLock()
    private val entries = ArrayDeque<LogEntry>(capacity)
    private var nextSeq = 1L
    private var dropped = 0
    private var bytes = 0

    val snapshots: StateFlow<Snapshot>   // sampled, see section 4.3

    fun log(level: LogLevel, tag: String, message: String)
    fun logException(tag: String, phase: FailurePhase, t: Throwable)
    fun userEvent(tag: String, event: UserEvent)   // enum only, no free text
    fun snapshot(): Snapshot
    fun clear()

    data class Snapshot(val entries: List<LogEntry>, val dropped: Int)
}
```

`userEvent` exists so a call site that wants to record "user tapped share" cannot pass a string by accident. `UserEvent` is an enum of app-defined events; anything with free text is a compile error.

### 11.3 Redactor

```kotlin
object Redactor {
    fun redact(input: String): String
    internal fun normalisePaths(input: String, sandbox: SandboxPaths): String
    val forbiddenPatterns: List<Regex>   // used by tests only
}
```

Pure, no Android dependencies, no I/O. `sandbox` is passed in by the caller (`AppContainer` builds it once from `filesDir`, `cacheDir`, `getExternalFilesDir(null)` and the MediaStore output directory) so the object stays unit-testable on the JVM.

### 11.4 UpdateFailureStore

```kotlin
class UpdateFailureStore(private val dir: File) {   // filesDir/diagnostics
    fun write(failure: UpdateFailure)
    fun read(): UpdateFailure?
    fun clear()
}

data class UpdateFailure(
    val at: Long,
    val phase: FailurePhase,      // CHECK, DOWNLOAD, VERIFY, INSTALL, ROLLBACK, MERGE, EXTRACT, OTHER
    val componentId: String?,     // null for download and merge failures
    val taskId: String?,          // null when not a download task
    val exceptionType: String,
    val message: String,          // redacted, <= 500 chars
    val frames: List<String>,     // <= 30, filtered
    val causes: List<String>,     // <= 3, "<type>: <message>"
)
```

Serialised with `kotlinx.serialization-json` (already a dependency). Written atomically: write `last_failure.json.tmp`, then rename. A read failure is swallowed and returns `null`, so a corrupt file cannot break the screen.

### 11.5 DiagnosticsReport

```kotlin
object DiagnosticsReport {
    fun build(snapshot: DiagnosticsSnapshot, now: Instant): String
    private fun renderHeader(sb: StringBuilder, env: DiagnosticsEnvironment, now: Instant, id: String)
    private fun renderApp(sb: StringBuilder, app: AppFacts)
    private fun renderDevice(sb: StringBuilder, device: DeviceFacts)
    private fun renderDisplay(sb: StringBuilder, display: DisplayFacts)
    private fun renderStorage(sb: StringBuilder, storage: StorageFacts)
    private fun renderMemory(sb: StringBuilder, memory: MemoryFacts)
    private fun renderComponents(sb: StringBuilder, components: List<ComponentRecord>)
    private fun renderLastFailure(sb: StringBuilder, failure: UpdateFailure?)
    private fun renderLog(sb: StringBuilder, log: List<LogEntry>, dropped: Int)
}
```

Each renderer is private and appends to one `StringBuilder`. The public surface is one function, which keeps the format in one file and makes a format change a single diff.

### 11.6 DiagnosticsShare

```kotlin
object DiagnosticsShare {
    fun copy(context: Context, report: String): Boolean
    fun share(context: Context, report: String, subject: String): ShareResult
    fun pruneCache(context: Context)
}

sealed interface ShareResult {
    data class Launched(val viaFile: Boolean) : ShareResult
    data object NoTarget : ShareResult        // caller copies to clipboard and shows the fallback message
    data class Failed(val reason: String) : ShareResult
}
```

`share` returns a result instead of throwing, so the screen owns the user-visible consequence and the composable stays free of `try/catch`.

### 11.7 ViewModel

```kotlin
data class DiagnosticsUiState(
    val report: String = "",
    val lines: List<String> = emptyList(),
    val summary: String = "",        // "142 lines, 11.4 KiB"
    val isBuilding: Boolean = false,
    val buildError: String? = null,
)

class DiagnosticsViewModel(
    private val diagnosticsLog: DiagnosticsLog,
    private val updateManager: ComponentUpdateManager,
    private val environment: DiagnosticsEnvironment,
    private val collectors: List<DiagnosticsCollector<*>>,
    private val failureStore: UpdateFailureStore,
) : ViewModel() {
    val uiState: StateFlow<DiagnosticsUiState>
    fun refresh()
    fun clearLog()
    class Factory(...) : ViewModelProvider.Factory
}
```

The existing ViewModel already combines `diagnosticsLog.entries` with the component flow. The change is that it combines a snapshot flow instead, debounced to 250 ms, and that it builds the report on `Dispatchers.Default` rather than inside the `combine` transform.

### 11.8 Wiring

`AppContainer` gains the new objects and passes them down:

```kotlin
val diagnosticsSettings = DiagnosticsSettings(context)
val diagnosticsLog = DiagnosticsLog(settings = diagnosticsSettings)
val updateFailureStore = UpdateFailureStore(File(context.filesDir, "diagnostics"))
```

`OfficialComponentUpdateManager`, `FfmpegMediaMerger`, `DownloadQueueManager` and `YtDlpDownloadEngine` already take `diagnosticsLog`; they additionally take `updateFailureStore` where a failure can occur.

### 11.9 ProGuard and R8

Minification is on (`isMinifyEnabled = true`). Stack frames must keep class and method names or the `[LAST_FAILURE]` section becomes unreadable. `proguard-rules.pro` gains:

```
-keepnames class com.example.**
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
```

`-keepnames` keeps names without blocking removal or optimisation. `SourceFile` and `LineNumberTable` are what make `(OfficialComponentUpdateManager.kt:412)` appear at all.

### 11.10 Strings

| Key | English | Arabic |
| --- | --- | --- |
| `settings_section_advanced` | Advanced | متقدم |
| `diagnostics_entry_title` | Diagnostics | التشخيص |
| `diagnostics_entry_desc` | Build and share a technical report of this install | اعمل تقرير تقني عن التثبيت ده وشاركه |
| `settings_advanced_verbose_logging` | Detailed logging | تسجيل مفصّل |
| `settings_advanced_verbose_logging_desc` | Records debug lines until the app is closed | بيسجّل تفاصيل زيادة لحد ما التطبيق يتقفل |
| `diagnostics_title` | Diagnostics | التشخيص |
| `diagnostics_copy` | Copy report | نسخ التقرير |
| `diagnostics_share` | Share report | مشاركة التقرير |
| `diagnostics_copied` | Report copied | التقرير اتنسخ |
| `diagnostics_share_subject` | LOADERS diagnostics | تشخيص LOADERS |
| `diagnostics_empty` | Nothing logged yet. The report still carries the device and component sections. | لسه مفيش حاجة متسجلة. التقرير فيه بيانات الجهاز والكومبوننتس. |
| `diagnostics_clear_log` | Clear log | مسح السجل |
| `diagnostics_clear_log_confirm` | Clear the log buffer? Device and component sections stay. | أمسح السجل؟ بيانات الجهاز والكومبوننتس هتفضل. |
| `diagnostics_share_no_target` | No app accepted the share, the report is on your clipboard | مفيش تطبيق قبل المشاركة، التقرير بقى على الكليبورد |

### 11.11 Commit plan

1. `core/DiagnosticsLog.kt` structured rewrite plus `Redactor` plus `DiagnosticsModels`, with the unit tests. The UI still compiles because `snapshot()` and a `lines` compatibility accessor exist.
2. `UpdateFailureStore`, the three failure-writing call sites, and the ProGuard keep rules.
3. `DiagnosticsReport` format rewrite, collectors, ViewModel changes, screen changes.
4. `DiagnosticsShare`, `file_paths.xml`, strings, and the Settings move to Advanced.

Each commit builds and runs. Commit 1 changes no visible behaviour; commit 4 is the only one a user can see.

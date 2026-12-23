# LOADERS: the two PR #5 fixes, for a tree that is not `main`

Written 22 Dec 2026. Repo `github.com/ziaddotdev/loaders-media-collector`.
PR #5: https://github.com/ziaddotdev/loaders-media-collector/pull/5, squash-merged into `main` as `378ce8364a89ee70443683fba0788ef9fa7d158f`, base `aaf662c`.

Two fixes, one file each:

| File | What it does |
| --- | --- |
| `app/proguard-rules.pro` | Keeps Jackson so R8 stops breaking engine initialization in release builds |
| `app/src/main/java/com/example/updates/OfficialComponentUpdateManager.kt` | Stops an update or a rollback from destroying the only working yt-dlp |

---

## 0. Read this before touching anything

**Your tree is not `main`, and this is written for that.** `main` is `versionName = "1.0.0"`, `versionCode = 1`. The build on your phone is `1.1.0 (2)` from an uncommitted working copy. `main`'s rollback entry point is `override suspend fun rollback(componentId: String)`; your copy has `rollbackLocked`, and every line number differs.

So:

- Every instruction below names a **function** and the **shape of the code around the change**, not a line number.
- The diff in section 2.1 is against `aaf662c` on `main`. It is there to show exactly what changed. Do not run `git apply` on it against your tree and do not trust its line numbers.
- Two files change. Nothing else. No dependency versions change (see section 4).

---

## 1. Fix 1 - Jackson keep rules in `app/proguard-rules.pro`

### 1.1 What to add

Append this block to the end of `app/proguard-rules.pro`:

```proguard
# Jackson is loaded by youtubedl-android's YoutubeDL object initializer
# (ObjectMapper in the static initializer), not by our code. The AAR ships no
# consumer rules, so R8 renames and strips it and engine init dies on a
# class-load error before yt-dlp ever runs.
-keep class com.fasterxml.jackson.databind.** { *; }
-keep class com.fasterxml.jackson.core.** { *; }
-keep class com.fasterxml.jackson.annotation.** { *; }
-keepnames class com.fasterxml.jackson.** { *; }
-dontwarn com.fasterxml.jackson.**
# Jackson finds its modules through ServiceLoader; the implementing classes must
# keep their names and no-arg constructors.
-keep class * implements com.fasterxml.jackson.databind.Module { *; }
-keepclassmembers class * {
    @com.fasterxml.jackson.annotation.* <fields>;
}
```

### 1.2 Notes

- **The existing `-keep class com.yausername.** { *; }` block must stay.** Ours keeps the wrapper; this block keeps what the wrapper loads. Both are needed.
- **Do not replace the file.** Your copy is part of an uncommitted working copy and may already differ from `main`'s. First check whether the block above is already present; if it is, change nothing. Keep every other rule your copy has.
- Append only. Do not reorder or reformat the existing rules, and do not touch `-assumenosideeffects` on `android.util.Log` (that is what makes the `Log.e` in the engine necessary).

### 1.3 Why this is the fix

`youtubedl-android` 0.18.1 constructs a Jackson `ObjectMapper` in the `YoutubeDL` object initializer, so merely touching `YoutubeDL` loads Jackson before any yt-dlp process runs. Verified against the published artifact `io.github.junkfood02.youtubedl-android:library:0.18.1`:

- its POM declares `com.fasterxml.jackson.core:jackson-databind` 2.11.1 and `jackson-annotations` 2.11.1 at `runtime` scope;
- `YoutubeDL.class` and `com/yausername/youtubedl_android/mapper/*.class` reference `com/fasterxml`;
- the AAR contains no `META-INF/proguard` consumer rules, so nothing protected Jackson on our side.

R8 was free to rename and strip it, which is what a class-load failure whose message is `cs0` looks like.

---

## 2. Fix 2 - update and rollback safety in `OfficialComponentUpdateManager.kt`

### 2.1 The diff, exactly as merged (against `aaf662c`)

```diff
diff --git a/app/proguard-rules.pro b/app/proguard-rules.pro
index 45bf210..9ee1de3 100644
--- a/app/proguard-rules.pro
+++ b/app/proguard-rules.pro
@@ -80,3 +80,19 @@
 # OkHttp picks its TLS platform implementation reflectively by class name.
 -keepnames class okhttp3.internal.platform.** { *; }
 -keepnames class okhttp3.internal.platform.android.** { *; }
+
+# Jackson is loaded by youtubedl-android's YoutubeDL object initializer
+# (ObjectMapper in the static initializer), not by our code. The AAR ships no
+# consumer rules, so R8 renames and strips it and engine init dies on a
+# class-load error before yt-dlp ever runs.
+-keep class com.fasterxml.jackson.databind.** { *; }
+-keep class com.fasterxml.jackson.core.** { *; }
+-keep class com.fasterxml.jackson.annotation.** { *; }
+-keepnames class com.fasterxml.jackson.** { *; }
+-dontwarn com.fasterxml.jackson.**
+# Jackson finds its modules through ServiceLoader; the implementing classes must
+# keep their names and no-arg constructors.
+-keep class * implements com.fasterxml.jackson.databind.Module { *; }
+-keepclassmembers class * {
+    @com.fasterxml.jackson.annotation.* <fields>;
+}
diff --git a/app/src/main/java/com/example/updates/OfficialComponentUpdateManager.kt b/app/src/main/java/com/example/updates/OfficialComponentUpdateManager.kt
index 868171a..49d4367 100644
--- a/app/src/main/java/com/example/updates/OfficialComponentUpdateManager.kt
+++ b/app/src/main/java/com/example/updates/OfficialComponentUpdateManager.kt
@@ -746,23 +746,40 @@ class OfficialComponentUpdateManager(
         totalBytes = stagedFile.length(),
       )
       componentRepository.upsert(comp.copy(updateStatus = ComponentUpdateStatus.UPDATING))
-      downloadEngine.initialize()
+
+      // Installing an engine update on a device whose engine does not start cannot be
+      // verified afterwards, so refuse before touching the active binary.
+      val engineInfo = downloadEngine.initialize()
+      if (!engineInfo.isInitialized) {
+        diagnosticsLog.log("Updates", "Update refused for $componentId: engine does not initialize")
+        componentRepository.upsert(comp.copy(updateStatus = ComponentUpdateStatus.FAILED))
+        return@withContext Result.failure(
+          AppError(ErrorCode.UPDATE_CHECK_FAILED, "Engine does not initialize; fix the engine before updating it"),
+        )
+      }
 
       val ytdlpDir = File(appContext.noBackupFilesDir, "youtubedl-android/yt-dlp").apply { mkdirs() }
       val activeYtDlpFile = File(ytdlpDir, "yt-dlp")
       val backupDir = backupDir(componentId).apply { mkdirs() }
       val backupYtDlpFile = File(backupDir, "yt-dlp")
 
-      if (activeYtDlpFile.exists() && isValidYtDlpPayload(activeYtDlpFile)) {
-        activeYtDlpFile.copyTo(backupYtDlpFile, overwrite = true)
+      // A restorable copy is a precondition, not an optimisation: without it a failed
+      // health check leaves the device with no working engine at all.
+      val canBackUp = activeYtDlpFile.exists() && isValidYtDlpPayload(activeYtDlpFile)
+      if (!canBackUp) {
+        diagnosticsLog.log("Updates", "Update refused for $componentId: no restorable copy of the current yt-dlp")
+        componentRepository.upsert(comp.copy(updateStatus = ComponentUpdateStatus.FAILED))
+        return@withContext Result.failure(
+          AppError(ErrorCode.UPDATE_CHECK_FAILED, "No restorable copy of the current yt-dlp; update refused"),
+        )
       }
+      activeYtDlpFile.copyTo(backupYtDlpFile, overwrite = true)
+      writeBackupSha256(backupYtDlpFile)
 
       stagedFile.copyTo(activeYtDlpFile, overwrite = true)
       activeYtDlpFile.setExecutable(true, false)
       stagedFile.delete()
 
-      writeYtDlpSharedPrefs(targetVersion)
-
       val verifiedVersion = downloadEngine.refreshYtDlpVersion()
         ?.takeIf { it.isNotBlank() && it != "unavailable" && it != "bundled" }
 
@@ -781,10 +798,20 @@ class OfficialComponentUpdateManager(
             toVersion = targetVersion,
             sourceUrl = comp.releasePageUrl,
             succeeded = false,
-            message = "Health check failed; rolled back to previous working version",
+            message = if (rollbackRes.isSuccess) {
+              "Health check failed; rolled back to previous working version"
+            } else {
+              "Health check failed; rollback failed: ${rollbackRes.exceptionOrNull()?.message ?: "unknown error"}"
+            },
             timestamp = System.currentTimeMillis(),
           ),
         )
+        if (rollbackRes.isFailure) {
+          // Keep canRollback so the user can retry once the engine is healthy again.
+          componentRepository.upsert(
+            comp.copy(updateStatus = ComponentUpdateStatus.FAILED, canRollback = true),
+          )
+        }
         return@withContext Result.failure(
           AppError(ErrorCode.UPDATE_CHECK_FAILED, "Health check failed after installing yt-dlp $targetVersion"),
         )
@@ -878,14 +905,33 @@ class OfficialComponentUpdateManager(
         ?: error("No verified backup available")
 
       val targetFile = File(appContext.noBackupFilesDir, "youtubedl-android/yt-dlp/yt-dlp")
-      targetFile.parentFile?.mkdirs()
-      sourceBackup.copyTo(targetFile, overwrite = true)
+      val targetDir = targetFile.parentFile
+      targetDir?.mkdirs()
+      val incoming = File(targetDir, "yt-dlp.restore")
+      val previous = File(targetDir, "yt-dlp.previous")
+
+      sourceBackup.copyTo(incoming, overwrite = true)
+      incoming.setExecutable(true, false)
+      if (targetFile.exists()) targetFile.copyTo(previous, overwrite = true)
+      incoming.copyTo(targetFile, overwrite = true)
       targetFile.setExecutable(true, false)
-      sourceBackup.delete()
+      incoming.delete()
 
       val restoredVer = downloadEngine.refreshYtDlpVersion()
-        ?.takeIf { it.isNotBlank() && it != "unavailable" }
-        ?: error("Could not verify engine after rollback")
+        ?.takeIf { it.isNotBlank() && it != "unavailable" && it != "bundled" }
+
+      if (restoredVer == null) {
+        // Put the device back exactly as it was and keep the backup so a retry can work.
+        if (previous.exists()) {
+          previous.copyTo(targetFile, overwrite = true)
+          targetFile.setExecutable(true, false)
+        }
+        error("Could not verify engine after rollback; backup kept at ${sourceBackup.path}")
+      }
+
+      previous.delete()
+      sourceBackup.delete()
+      backupSha256File(sourceBackup).delete()
       writeYtDlpSharedPrefs(restoredVer)
 
       componentRepository.upsert(
@@ -920,6 +966,26 @@ class OfficialComponentUpdateManager(
 
   private fun hasVerifiedBackupFile(componentId: String): Boolean = findVerifiedBackupFile(componentId) != null
 
+  private fun backupSha256File(backupFile: File): File =
+    File(backupFile.parentFile, "${backupFile.name}.sha256")
+
+  private fun writeBackupSha256(backupFile: File) {
+    runCatching { backupSha256File(backupFile).writeText(computeSha256(backupFile)) }
+      .onFailure { diagnosticsLog.log("Updates", "Could not record backup SHA-256: ${it.message}") }
+  }
+
+  /**
+   * True/false when a hash was recorded next to the backup, null when there is none
+   * (legacy backups), in which case the payload header check alone decides.
+   */
+  private fun backupMatchesRecordedSha256(backupFile: File): Boolean? {
+    val recorded = runCatching {
+      backupSha256File(backupFile).takeIf { it.isFile }?.readText()?.trim()
+    }.getOrNull()
+    if (!isValidSha256Hex(recorded)) return null
+    return computeSha256(backupFile).equals(recorded, ignoreCase = true)
+  }
+
   private fun findVerifiedBackupFile(componentId: String): File? {
     val backupFile = File(backupDir(componentId), "yt-dlp")
     val legacyBackupFile = File(backupDir(componentId), "yt-dlp/yt-dlp")
@@ -928,7 +994,7 @@ class OfficialComponentUpdateManager(
       legacyBackupFile.isFile -> legacyBackupFile
       else -> null
     }
-    return candidate?.takeIf { isValidYtDlpPayload(it) }
+    return candidate?.takeIf { isValidYtDlpPayload(it) && backupMatchesRecordedSha256(it) != false }
   }
 
   private fun writeYtDlpSharedPrefs(version: String) {
```

### 2.2 What each change does, in words

All of these are inside `OfficialComponentUpdateManager`. Match by function name.

**A. `applyUpdate` - the engine health check is no longer ignored.**
Where it currently calls `downloadEngine.initialize()` and throws the result away, capture it and refuse the update when the engine did not start:

```kotlin
val engineInfo = downloadEngine.initialize()
if (!engineInfo.isInitialized) {
  diagnosticsLog.log("Updates", "Update refused for $componentId: engine does not initialize")
  componentRepository.upsert(comp.copy(updateStatus = ComponentUpdateStatus.FAILED))
  return@withContext Result.failure(
    AppError(ErrorCode.UPDATE_CHECK_FAILED, "Engine does not initialize; fix the engine before updating it"),
  )
}
```

Installing a new engine on a device whose engine does not start cannot be verified afterwards, so it is refused before the active binary is touched. This block sits after the `UpdateProgressState(INSTALLING)` / `upsert(UPDATING)` lines and before the `ytdlpDir` / `activeYtDlpFile` / `backupDir` / `backupYtDlpFile` declarations.

**B. `applyUpdate` - a restorable copy is a precondition, not an optimisation.**
The old code copied the active file to the backup only `if (activeYtDlpFile.exists() && isValidYtDlpPayload(activeYtDlpFile))` and then overwrote the target regardless. Replace that `if` with a refusal plus an unconditional copy:

```kotlin
val canBackUp = activeYtDlpFile.exists() && isValidYtDlpPayload(activeYtDlpFile)
if (!canBackUp) {
  diagnosticsLog.log("Updates", "Update refused for $componentId: no restorable copy of the current yt-dlp")
  componentRepository.upsert(comp.copy(updateStatus = ComponentUpdateStatus.FAILED))
  return@withContext Result.failure(
    AppError(ErrorCode.UPDATE_CHECK_FAILED, "No restorable copy of the current yt-dlp; update refused"),
  )
}
activeYtDlpFile.copyTo(backupYtDlpFile, overwrite = true)
writeBackupSha256(backupYtDlpFile)
```

**C. `applyUpdate` - the prefs write moves after verification.**
Delete the `writeYtDlpSharedPrefs(targetVersion)` call that sits between `stagedFile.delete()` and `val verifiedVersion = downloadEngine.refreshYtDlpVersion()`. The only prefs write left in the success path is the existing `writeYtDlpSharedPrefs(verifiedVersion)` after the null check. On a failed health check the prefs keep the old version instead of claiming the new one while the DB says the old one.

**D. `applyUpdate` - the history entry tells the truth, and a failed rollback stays retryable.**
In the `if (verifiedVersion == null)` branch, the message becomes conditional:

```kotlin
message = if (rollbackRes.isSuccess) {
  "Health check failed; rolled back to previous working version"
} else {
  "Health check failed; rollback failed: ${rollbackRes.exceptionOrNull()?.message ?: "unknown error"}"
},
```

and after `componentRepository.addHistory(...)`, before the `return@withContext Result.failure(...)`:

```kotlin
if (rollbackRes.isFailure) {
  // Keep canRollback so the user can retry once the engine is healthy again.
  componentRepository.upsert(
    comp.copy(updateStatus = ComponentUpdateStatus.FAILED, canRollback = true),
  )
}
```

`canRollback` is still cleared only by a verified rollback.

**E. `rollback` - copy, verify, then delete.**
This is the destructive one. The old code copied the backup over the target and deleted the backup *before* verifying the engine, so a failed verification left no backup and an unverified binary. Replace that whole block with:

```kotlin
val targetFile = File(appContext.noBackupFilesDir, "youtubedl-android/yt-dlp/yt-dlp")
val targetDir = targetFile.parentFile
targetDir?.mkdirs()
val incoming = File(targetDir, "yt-dlp.restore")
val previous = File(targetDir, "yt-dlp.previous")

sourceBackup.copyTo(incoming, overwrite = true)
incoming.setExecutable(true, false)
if (targetFile.exists()) targetFile.copyTo(previous, overwrite = true)
incoming.copyTo(targetFile, overwrite = true)
targetFile.setExecutable(true, false)
incoming.delete()

val restoredVer = downloadEngine.refreshYtDlpVersion()
  ?.takeIf { it.isNotBlank() && it != "unavailable" && it != "bundled" }

if (restoredVer == null) {
  // Put the device back exactly as it was and keep the backup so a retry can work.
  if (previous.exists()) {
    previous.copyTo(targetFile, overwrite = true)
    targetFile.setExecutable(true, false)
  }
  error("Could not verify engine after rollback; backup kept at ${sourceBackup.path}")
}

previous.delete()
sourceBackup.delete()
backupSha256File(sourceBackup).delete()
writeYtDlpSharedPrefs(restoredVer)
```

Everything after that in `rollback` (the `componentRepository.upsert` with `canRollback = false`, the history entry, `Result.success`) is unchanged. The `?: error("No verified backup available")` line above it is unchanged.

**F. `rollback` - the restored version must not be `"bundled"`.**
The `takeIf` in E adds `&& it != "bundled"` to the old `isNotBlank() && it != "unavailable"`, matching what `applyUpdate` already required.

**G. Backup integrity - three small private helpers plus one line in `findVerifiedBackupFile`.**
Add next to `hasVerifiedBackupFile` / `findVerifiedBackupFile`:

```kotlin
private fun backupSha256File(backupFile: File): File =
  File(backupFile.parentFile, "${backupFile.name}.sha256")

private fun writeBackupSha256(backupFile: File) {
  runCatching { backupSha256File(backupFile).writeText(computeSha256(backupFile)) }
    .onFailure { diagnosticsLog.log("Updates", "Could not record backup SHA-256: ${it.message}") }
}

/**
 * True/false when a hash was recorded next to the backup, null when there is none
 * (legacy backups), in which case the payload header check alone decides.
 */
private fun backupMatchesRecordedSha256(backupFile: File): Boolean? {
  val recorded = runCatching {
    backupSha256File(backupFile).takeIf { it.isFile }?.readText()?.trim()
  }.getOrNull()
  if (!isValidSha256Hex(recorded)) return null
  return computeSha256(backupFile).equals(recorded, ignoreCase = true)
}
```

and change the last line of `findVerifiedBackupFile` from

```kotlin
return candidate?.takeIf { isValidYtDlpPayload(it) }
```

to

```kotlin
return candidate?.takeIf { isValidYtDlpPayload(it) && backupMatchesRecordedSha256(it) != false }
```

`computeSha256` and `isValidSha256Hex` already exist in the companion object; no new imports are needed (`java.io.File` and `java.security.MessageDigest` are already imported). Backups taken before this change have no `.sha256` file, so they still pass on the header check and none are invalidated.

### 2.3 If your copy has drifted

- **`rollbackLocked` instead of `rollback`.** Apply E and F inside whatever function actually performs the restore. If `rollbackLocked` is the body and `rollback` just takes a lock and delegates to it, change `rollbackLocked` and leave the wrapper alone. If both contain a restore, both need it, and they must end up identical in behaviour.
- **If `applyUpdate` never calls `downloadEngine.initialize()`**, add the call in the position described in A (after the `UPDATING` upsert, before the backup step) and check `isInitialized` as shown.
- **If the backup path, the staged-file name, or `isValidYtDlpPayload` is named differently in your copy**, use your equivalents. The rule is the ordering: refuse if there is nothing restorable, then back up, then install, then verify, and never delete a backup before a verified version.
- **If your copy already writes prefs somewhere else**, make sure no prefs write happens before a verified version, and that the value written is the verified one.

---

## 3. What to verify after applying

There is no CI on this repo, and none of this has been compiled or run by the assistant that produced the patch. Build it and test it.

### 3.1 The R8 fix

1. `./gradlew :app:assembleRelease`
2. `adb uninstall com.ziadev.loaders` - a dirty install proves nothing, the failure is on a fresh install - then `adb install app/build/outputs/apk/release/app-release.apk`
3. `adb logcat -s LOADERS-ENGINE` while launching. Expect `Initialized yt-dlp (...) & FFmpeg`, not `Initialization failed`.
4. Open Diagnostics: the Engine line should read `Initialized yt-dlp (<version>) & FFmpeg`.
5. Paste one URL and run an extraction. Initialization alone is not proof.
6. Read `app/build/outputs/mapping/release/mapping.txt` and search for `cs0` and for `com.fasterxml.jackson.databind.ObjectMapper ->`. That tells you what the old build did and whether Jackson is now kept under its own name.

### 3.2 The rollback fix, four cases

1. **Broken engine.** Fresh install, engine failing to initialize, trigger an update. Expect a refusal with a readable message, no overwrite, and no history entry claiming success.
2. **Failed health check.** Debug build, stage a file that passes the payload check but cannot run (`#!/bin/sh\nexit 1`, padded past the 100 KB floor). Trigger `applyUpdate`. Expect: rollback attempted, rollback reported as failed, backup still on disk, prefs still the old version, DB still the old version, history naming the failure.
3. **Successful rollback.** Stage a real newer yt-dlp, let it install, then force the health check to fail (temporarily make `refreshYtDlpVersion` return null). Expect: previous binary restored, engine verified, backup deleted only after verification, prefs and DB agreeing on the restored version.
4. **Nothing lost.** After every case above, list the backup directory and read the Components row and the `youtubedl-android` prefs (`dlpVersion`, `dlpVersionName`). They must agree.

---

## 4. Do not guess

- **If a hunk does not apply, stop and read the surrounding function.** Find `applyUpdate`, `rollback` (or `rollbackLocked`), `findVerifiedBackupFile`, `hasVerifiedBackupFile`. Apply the change described in section 2.2 by hand, preserving the ordering. Do not renumber, do not delete neighbouring code to make the patch fit, and do not invent a new API to avoid the mismatch.
- **Do not change the `youtubedl-android` version and do not pin yt-dlp.** The bundled interpreter in 0.18.1 is **Python 3.12**, not 3.8: `usr/lib/python3.12/` is what is inside `libpython.zip.so` in the published `library-0.18.1.aar` (entries dated 2025-09-27). The "python 3.8" line in the library's README is stale. Python is not a blocker and no version change is needed for these fixes.
- **Do not add commons-io keep rules.** The class name is not confirmed.
- **Do not raise `DiagnosticsLog`'s default 500-char cap.** Pass `maxChars` at the call site if a longer entry is needed; the Diagnostics screen holds 200 entries.
- **Do not touch the logging change that is already in `main`** (`describeInitFailure`, the `LOADERS-ENGINE` `Log.e`, `maxChars = INIT_FAILURE_MAX_CHARS`). It is a separate merged change, and these fixes depend on it existing, not on rewriting it.
- **No new dependencies, no changes to initialization logic, no changes to `EngineInfo`.** If a fix seems to need one, stop and ask instead.

---

## 5. One caveat these fixes introduce

With the refusal in 2.2 A and B, a device whose active yt-dlp is corrupt **and** whose engine does not initialize can no longer repair itself through an update, and the app has no "restore bundled binary" action. That is the deliberate trade: refuse rather than overwrite with no way back. The recovery path is a follow-up (delete the active file and re-run init so the bundled binary is extracted again) and is not part of these two fixes.

## 6. Sources

- `main` at `aaf662c`: `app/proguard-rules.pro`, `app/src/main/java/com/example/updates/OfficialComponentUpdateManager.kt`, `app/src/main/java/com/example/engine/YtDlpDownloadEngine.kt`, `app/src/main/java/com/example/core/DiagnosticsLog.kt`.
- PR #5 diff: https://github.com/ziaddotdev/loaders-media-collector/pull/5.diff
- PR #4 (logging, already merged): https://github.com/ziaddotdev/loaders-media-collector/pull/4
- Artifact checks: `io.github.junkfood02.youtubedl-android:library:0.18.1` POM and AAR from Maven Central.

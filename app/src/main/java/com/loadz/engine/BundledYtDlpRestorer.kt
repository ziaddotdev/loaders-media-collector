package com.loadz.engine

import android.content.Context
import com.loadz.core.DiagnosticsLog
import java.io.File
import java.io.InputStream

/**
 * Puts the yt-dlp copy that ships inside the APK back in place of the active one.
 *
 * youtubedl-android extracts the bundled payload (`res/raw/ytdlp`) into
 * `noBackupFilesDir/youtubedl-android/yt-dlp/yt-dlp` the first time the engine initializes. An
 * on-demand update then replaces that file with a downloaded release, so the extracted copy is the
 * only thing that ever changes. When that file ends up corrupt the engine cannot start, and without
 * a restore path the app has no way back: this class rewrites the file from the bundled payload and
 * drops the stale version record so the engine reports what it is actually running.
 */
class BundledYtDlpRestorer(
  context: Context,
  private val diagnosticsLog: DiagnosticsLog,
) {

  private val appContext = context.applicationContext

  fun activeBinaryFile(): File = File(
    File(appContext.noBackupFilesDir, ENGINE_DIR),
    YtDlpBinary.FILE_NAME,
  )

  /** True when the active binary is missing or no longer a runnable yt-dlp payload. */
  fun isActiveBinaryCorrupt(): Boolean {
    val active = activeBinaryFile()
    return !active.isFile || !YtDlpBinary.isValidPayload(active)
  }

  /**
   * Rewrites the active binary from the bundled payload and clears the recorded version.
   * Returns the number of bytes written, or the failure that kept the device untouched.
   */
  fun restore(): Result<Long> {
    val active = activeBinaryFile()
    val result = YtDlpBinary.installBundled(openBundledPayload = ::openBundledPayload, activeFile = active)
    result.fold(
      onSuccess = { bytes ->
        clearRecordedVersion()
        diagnosticsLog.log("Engine", "Restored bundled yt-dlp ($bytes bytes) at ${active.name}")
      },
      onFailure = { err ->
        diagnosticsLog.log("Engine", "Bundled yt-dlp restore failed: ${err.message}")
      },
    )
    return result
  }

  private fun openBundledPayload(): InputStream {
    val resId = appContext.resources.getIdentifier(
      BUNDLED_RESOURCE_NAME,
      "raw",
      appContext.packageName,
    )
    if (resId == 0) {
      throw IllegalStateException("Bundled yt-dlp payload is missing from the app package")
    }
    return appContext.resources.openRawResource(resId)
  }

  /**
   * The version keys belong to the copy that was just replaced. Leaving them behind would make the
   * app claim a version that is no longer installed.
   */
  private fun clearRecordedVersion() {
    runCatching {
      appContext.getSharedPreferences(YTDL_SHARED_PREFS_NAME, Context.MODE_PRIVATE)
        .edit()
        .remove(KEY_DLP_VERSION)
        .remove(KEY_DLP_VERSION_NAME)
        .apply()
    }.onFailure {
      diagnosticsLog.log("Engine", "Could not clear recorded yt-dlp version: ${it.message}")
    }
  }

  private companion object {
    const val ENGINE_DIR = "youtubedl-android/yt-dlp"
    const val BUNDLED_RESOURCE_NAME = "ytdlp"
    const val YTDL_SHARED_PREFS_NAME = "youtubedl-android"
    const val KEY_DLP_VERSION = "dlpVersion"
    const val KEY_DLP_VERSION_NAME = "dlpVersionName"
  }
}

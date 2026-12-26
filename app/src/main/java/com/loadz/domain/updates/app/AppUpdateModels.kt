package com.loadz.domain.updates.app

import java.io.File

/** A published LOADERS release that this build could install. */
data class AppRelease(
  val versionName: String,
  val tagName: String,
  val apkUrl: String,
  val apkSizeBytes: Long?,
  val notes: String,
)

enum class AppUpdateFailure {
  NETWORK,
  NO_RELEASE,
  NO_APK,
  DOWNLOAD_FAILED,
  PARTIAL_FILE,
  VERIFICATION,
}

sealed interface AppUpdateState {
  data object Idle : AppUpdateState
  data object Checking : AppUpdateState

  /** The installed build is the newest published one. */
  data object UpToDate : AppUpdateState

  data class Available(val release: AppRelease) : AppUpdateState

  data class Downloading(
    val release: AppRelease,
    val progressPercent: Float,
    val downloadedBytes: Long,
    val totalBytes: Long?,
  ) : AppUpdateState

  /** The connection dropped mid-download; the app is waiting to pick the file up again. */
  data class Retrying(
    val release: AppRelease,
    val attempt: Int,
    val maxAttempts: Int,
    val downloadedBytes: Long,
    val totalBytes: Long?,
  ) : AppUpdateState

  /**
   * Downloaded and checked: same app, newer version, same signing certificate as the installed
   * copy. Android still needs the user to tap Install in the system installer.
   */
  data class ReadyToInstall(
    val release: AppRelease,
    val apkFile: File,
    val sha256: String,
  ) : AppUpdateState

  /** The user has not allowed LOADERS to install packages, so the installer would be refused. */
  data class NeedsInstallPermission(
    val release: AppRelease,
    val apkFile: File,
    val sha256: String,
  ) : AppUpdateState

  data class Failed(
    val failure: AppUpdateFailure,
    val release: AppRelease? = null,
  ) : AppUpdateState
}

/** Compares dotted version names the way the release tags are numbered: 1.3.10 is newer than 1.3.9. */
object AppVersion {
  fun parse(value: String): List<Int>? {
    val cleaned = value.trim().removePrefix("v").removePrefix("V")
    if (cleaned.isBlank()) return null
    val parts = cleaned.split('.', '-', '+')
    val numbers = ArrayList<Int>(parts.size)
    for (part in parts) {
      val digits = part.takeWhile { it.isDigit() }
      if (digits.isEmpty()) return if (numbers.isEmpty()) null else numbers
      numbers.add(digits.toIntOrNull() ?: return null)
    }
    return numbers.ifEmpty { null }
  }

  fun isNewer(candidate: String, installed: String): Boolean {
    val a = parse(candidate) ?: return false
    val b = parse(installed) ?: return false
    val size = maxOf(a.size, b.size)
    for (i in 0 until size) {
      val left = a.getOrElse(i) { 0 }
      val right = b.getOrElse(i) { 0 }
      if (left != right) return left > right
    }
    return false
  }
}

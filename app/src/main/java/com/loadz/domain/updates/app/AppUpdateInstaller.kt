package com.loadz.domain.updates.app

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.loadz.core.DiagnosticsLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileInputStream
import java.security.MessageDigest

/**
 * Downloads the release APK, checks it really is this app, newer than the installed build and
 * signed with the same certificate, and then hands it to Android's package installer.
 *
 * Android does not allow a silent install outside an app store, so the last step always needs the
 * user to tap Install in the system installer. This class never claims otherwise.
 */
class AppUpdateInstaller(
  private val context: Context,
  private val diagnosticsLog: DiagnosticsLog,
  private val client: OkHttpClient = AppUpdateChecker.defaultClient(),
) {

  fun updatesDir(): File = File(context.cacheDir, "updates").apply { mkdirs() }

  fun apkFileFor(release: AppRelease): File = File(updatesDir(), "loaders-${release.versionName}.apk")

  suspend fun download(
    release: AppRelease,
    onProgress: (downloaded: Long, total: Long?) -> Unit,
  ): Result<File> = withContext(Dispatchers.IO) {
    val target = apkFileFor(release)
    val partial = File(target.parentFile, target.name + ".part")
    partial.delete()
    target.delete()
    val request = Request.Builder()
      .url(release.apkUrl)
      .header("Accept", "application/octet-stream")
      .header("User-Agent", "LOADERS-Android")
      .build()
    try {
      client.newCall(request).execute().use { response ->
        if (!response.isSuccessful) {
          diagnosticsLog.log("AppUpdate", "APK download answered ${response.code}")
          return@withContext Result.failure(AppUpdateChecker.UpdateError(AppUpdateFailure.DOWNLOAD_FAILED))
        }
        val body = response.body ?: return@withContext Result.failure(
          AppUpdateChecker.UpdateError(AppUpdateFailure.DOWNLOAD_FAILED),
        )
        val total = body.contentLength().takeIf { it > 0L } ?: release.apkSizeBytes
        var downloaded = 0L
        body.byteStream().use { input ->
          partial.outputStream().use { output ->
            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
            while (true) {
              val read = input.read(buffer)
              if (read <= 0) break
              output.write(buffer, 0, read)
              downloaded += read
              onProgress(downloaded, total)
            }
            output.flush()
          }
        }
        if (downloaded <= 0L) {
          partial.delete()
          return@withContext Result.failure(AppUpdateChecker.UpdateError(AppUpdateFailure.PARTIAL_FILE))
        }
        if (total != null && downloaded != total) {
          partial.delete()
          diagnosticsLog.log("AppUpdate", "APK stopped at $downloaded of $total bytes")
          return@withContext Result.failure(AppUpdateChecker.UpdateError(AppUpdateFailure.PARTIAL_FILE))
        }
        if (!partial.renameTo(target)) {
          partial.delete()
          return@withContext Result.failure(AppUpdateChecker.UpdateError(AppUpdateFailure.PARTIAL_FILE))
        }
        diagnosticsLog.log("AppUpdate", "downloaded ${release.versionName} ($downloaded bytes)")
        Result.success(target)
      }
    } catch (t: Throwable) {
      partial.delete()
      diagnosticsLog.log("AppUpdate", "APK download failed: ${t.javaClass.simpleName}")
      Result.failure(AppUpdateChecker.UpdateError(AppUpdateFailure.DOWNLOAD_FAILED))
    }
  }

  /**
   * The downloaded file must be this package, a higher version than the installed one, and signed
   * with the same certificate. Anything else is deleted instead of being offered for install.
   */
  fun verify(file: File, release: AppRelease): Result<String> {
    if (!file.isFile || file.length() <= 0L) {
      return Result.failure(AppUpdateChecker.UpdateError(AppUpdateFailure.PARTIAL_FILE))
    }
    val archive = archiveInfo(file)
      ?: return Result.failure(AppUpdateChecker.UpdateError(AppUpdateFailure.VERIFICATION))
    if (archive.packageName != context.packageName) {
      file.delete()
      return Result.failure(AppUpdateChecker.UpdateError(AppUpdateFailure.VERIFICATION))
    }
    val archiveVersionCode = archive.longVersionCodeCompat()
    val installedVersionCode = installedVersionCode()
    if (archiveVersionCode <= installedVersionCode) {
      file.delete()
      diagnosticsLog.log(
        "AppUpdate",
        "downloaded versionCode $archiveVersionCode is not newer than $installedVersionCode",
      )
      return Result.failure(AppUpdateChecker.UpdateError(AppUpdateFailure.VERIFICATION))
    }
    if (AppVersion.parse(archive.versionName.orEmpty()) == null ||
      archive.versionName.orEmpty() != release.versionName
    ) {
      file.delete()
      diagnosticsLog.log("AppUpdate", "downloaded APK reports ${archive.versionName}, expected ${release.versionName}")
      return Result.failure(AppUpdateChecker.UpdateError(AppUpdateFailure.VERIFICATION))
    }
    val archiveSigners = signerDigests(archive)
    val installedSigners = installedSignerDigests()
    if (archiveSigners.isEmpty() || installedSigners.isEmpty() ||
      archiveSigners.intersect(installedSigners).isEmpty()
    ) {
      file.delete()
      diagnosticsLog.log("AppUpdate", "downloaded APK is not signed like the installed app")
      return Result.failure(AppUpdateChecker.UpdateError(AppUpdateFailure.VERIFICATION))
    }
    return Result.success(sha256(file))
  }

  fun canInstallPackages(): Boolean =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      context.packageManager.canRequestPackageInstalls()
    } else {
      true
    }

  fun openInstallPermissionSettings() {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
    val intent = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES).apply {
      data = Uri.parse("package:${context.packageName}")
      addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    runCatching { context.startActivity(intent) }
  }

  /** Hands the APK to the system installer. The user still taps Install there. */
  fun openInstaller(file: File): Result<Unit> {
    return try {
      val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
      val intent = Intent(Intent.ACTION_VIEW).apply {
        setDataAndType(uri, "application/vnd.android.package-archive")
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
      }
      context.startActivity(intent)
      Result.success(Unit)
    } catch (t: Throwable) {
      diagnosticsLog.log("AppUpdate", "installer could not open: ${t.javaClass.simpleName}")
      Result.failure(t)
    }
  }

  private fun installedVersionCode(): Long {
    val info = context.packageManager.getPackageInfo(context.packageName, 0)
    return info.longVersionCodeCompat()
  }

  @Suppress("DEPRECATION")
  private fun archiveInfo(file: File): android.content.pm.PackageInfo? {
    val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
      PackageManager.GET_SIGNING_CERTIFICATES
    } else {
      PackageManager.GET_SIGNATURES
    }
    return context.packageManager.getPackageArchiveInfo(file.absolutePath, flags)
  }

  @Suppress("DEPRECATION")
  private fun installedSignerDigests(): Set<String> {
    val info = context.packageManager.getPackageInfo(
      context.packageName,
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        PackageManager.GET_SIGNING_CERTIFICATES
      } else {
        PackageManager.GET_SIGNATURES
      },
    )
    return signerDigests(info)
  }

  @Suppress("DEPRECATION")
  private fun signerDigests(info: android.content.pm.PackageInfo): Set<String> {
    val signatures = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
      val signers = info.signingInfo ?: return emptySet()
      if (signers.hasMultipleSigners()) signers.apkContentsSigners else signers.signingCertificateHistory
    } else {
      info.signatures
    } ?: return emptySet()
    return signatures.mapNotNull { signature ->
      runCatching {
        val digest = MessageDigest.getInstance("SHA-256").digest(signature.toByteArray())
        digest.joinToString("") { byte -> "%02x".format(byte) }
      }.getOrNull()
    }.toSet()
  }

  private fun sha256(file: File): String {
    val digest = MessageDigest.getInstance("SHA-256")
    FileInputStream(file).use { input ->
      val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
      while (true) {
        val read = input.read(buffer)
        if (read <= 0) break
        digest.update(buffer, 0, read)
      }
    }
    return digest.digest().joinToString("") { byte -> "%02x".format(byte) }
  }

  @Suppress("DEPRECATION")
  private fun android.content.pm.PackageInfo.longVersionCodeCompat(): Long =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) longVersionCode else versionCode.toLong()
}

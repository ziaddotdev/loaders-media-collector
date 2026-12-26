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

  fun partialFileFor(release: AppRelease): File =
    File(updatesDir(), "loaders-${release.versionName}.apk.part")

  private fun metaFileFor(release: AppRelease): File =
    File(updatesDir(), "loaders-${release.versionName}.apk.meta")

  /** How many bytes of this release are already on disk, 0 when nothing usable is there. */
  fun partialBytes(release: AppRelease): Long {
    val partial = partialFileFor(release)
    return if (partial.isFile && partial.length() > 0L) partial.length() else 0L
  }

  fun clearPartial(release: AppRelease) {
    partialFileFor(release).delete()
    metaFileFor(release).delete()
  }

  private fun readMeta(release: AppRelease): Pair<String?, String?> {
    val file = metaFileFor(release)
    if (!file.isFile) return null to null
    return runCatching {
      val lines = file.readLines()
      val etag = lines.getOrNull(0)?.takeIf { it.isNotBlank() && it != "-" }
      val lastModified = lines.getOrNull(1)?.takeIf { it.isNotBlank() && it != "-" }
      etag to lastModified
    }.getOrDefault(null to null)
  }

  private fun writeMeta(release: AppRelease, etag: String?, lastModified: String?) {
    runCatching {
      metaFileFor(release).writeText("${etag ?: "-"}\n${lastModified ?: "-"}\n")
    }
  }

  /**
   * Downloads the APK. With [resume] and a partial file on disk it asks for the rest of the file
   * with a Range request, and only accepts the answer when the server confirms it is the same
   * file (If-Range). A server that ignores the range restarts the download instead of appending
   * to a file it no longer matches.
   */
  suspend fun download(
    release: AppRelease,
    onProgress: (downloaded: Long, total: Long?) -> Unit,
    resume: Boolean = false,
  ): Result<File> = withContext(Dispatchers.IO) {
    val target = apkFileFor(release)
    val partial = partialFileFor(release)
    var alreadyThere = if (resume) partialBytes(release) else 0L
    if (alreadyThere <= 0L) {
      clearPartial(release)
      target.delete()
      alreadyThere = 0L
    }
    val requestBuilder = Request.Builder()
      .url(release.apkUrl)
      .header("Accept", "application/octet-stream")
      .header("User-Agent", "LOADERS-Android")
    if (alreadyThere > 0L) {
      requestBuilder.header("Range", "bytes=$alreadyThere-")
      val (etag, lastModified) = readMeta(release)
      when {
        etag != null -> requestBuilder.header("If-Range", etag)
        lastModified != null -> requestBuilder.header("If-Range", lastModified)
      }
    }
    try {
      client.newCall(requestBuilder.build()).execute().use { response ->
        if (response.code == 416) {
          // Nothing left to ask for, or the file changed underneath: start over next time.
          clearPartial(release)
          diagnosticsLog.log("AppUpdate", "server refused the resume range (416)")
          return@withContext Result.failure(AppUpdateChecker.UpdateError(AppUpdateFailure.PARTIAL_FILE))
        }
        if (!response.isSuccessful) {
          diagnosticsLog.log("AppUpdate", "APK download answered ${response.code}")
          return@withContext Result.failure(AppUpdateChecker.UpdateError(AppUpdateFailure.DOWNLOAD_FAILED))
        }
        val body = response.body ?: return@withContext Result.failure(
          AppUpdateChecker.UpdateError(AppUpdateFailure.DOWNLOAD_FAILED),
        )
        val appending = alreadyThere > 0L && response.code == 206
        if (alreadyThere > 0L && !appending) {
          // The server sent the whole file again; keep the bytes it actually sent.
          partial.delete()
          alreadyThere = 0L
        }
        if (!appending) {
          writeMeta(release, response.header("ETag"), response.header("Last-Modified"))
        }
        val remaining = body.contentLength().takeIf { it > 0L }
        val total = remaining?.let { it + alreadyThere } ?: release.apkSizeBytes
        var downloaded = alreadyThere
        body.byteStream().use { input ->
          java.io.FileOutputStream(partial, appending).use { output ->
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
          return@withContext Result.failure(AppUpdateChecker.UpdateError(AppUpdateFailure.PARTIAL_FILE))
        }
        if (total != null && downloaded < total) {
          // Keep what arrived: the next attempt resumes from here.
          diagnosticsLog.log("AppUpdate", "APK stopped at $downloaded of $total bytes; kept for resume")
          return@withContext Result.failure(AppUpdateChecker.UpdateError(AppUpdateFailure.PARTIAL_FILE))
        }
        if (!partial.renameTo(target)) {
          return@withContext Result.failure(AppUpdateChecker.UpdateError(AppUpdateFailure.PARTIAL_FILE))
        }
        clearPartial(release)
        diagnosticsLog.log("AppUpdate", "downloaded ${release.versionName} ($downloaded bytes)")
        Result.success(target)
      }
    } catch (t: Throwable) {
      diagnosticsLog.log("AppUpdate", "APK download failed: ${t.javaClass.simpleName}")
      Result.failure(AppUpdateChecker.UpdateError(AppUpdateFailure.DOWNLOAD_FAILED))
    }
  }

  /**
   * The downloaded file must be this package, a higher version than the installed one, signed with
   * the release certificate and with the same certificate as the installed build. Every check is
   * written to the diagnostics log with what it saw, and a failure names the check that stopped it
   * instead of a single "not valid" for all of them.
   */
  fun verify(file: File, release: AppRelease): Result<String> {
    if (!file.isFile || file.length() <= 0L) {
      return Result.failure(AppUpdateChecker.UpdateError(AppUpdateFailure.PARTIAL_FILE))
    }
    val archive = archiveInfo(file)
    if (archive == null) {
      val detail = "Android could not read the ${file.length()} byte file as an app"
      diagnosticsLog.log("AppUpdate", "verify unreadable: $detail")
      file.delete()
      return fail(AppUpdateFailure.VERIFICATION_UNREADABLE, detail)
    }

    diagnosticsLog.log(
      "AppUpdate",
      "verify package=${archive.packageName} installed=${context.packageName}",
    )
    if (archive.packageName != context.packageName) {
      val detail = "package ${archive.packageName}, expected ${context.packageName}"
      diagnosticsLog.log("AppUpdate", "verify failed: $detail")
      file.delete()
      return fail(AppUpdateFailure.VERIFICATION_PACKAGE, detail)
    }

    val archiveVersionCode = archive.longVersionCodeCompat()
    val installedVersionCode = installedVersionCode()
    diagnosticsLog.log(
      "AppUpdate",
      "verify versionCode=$archiveVersionCode installed=$installedVersionCode",
    )
    if (archiveVersionCode <= installedVersionCode) {
      val detail = "versionCode $archiveVersionCode, installed $installedVersionCode"
      diagnosticsLog.log("AppUpdate", "verify failed: not newer ($detail)")
      file.delete()
      return fail(AppUpdateFailure.VERIFICATION_VERSION_CODE, detail)
    }

    val archiveVersionName = archive.versionName.orEmpty()
    diagnosticsLog.log(
      "AppUpdate",
      "verify versionName=$archiveVersionName expected=${release.versionName}",
    )
    if (AppVersion.parse(archiveVersionName) == null || archiveVersionName != release.versionName) {
      val detail = "versionName $archiveVersionName, published ${release.versionName}"
      diagnosticsLog.log("AppUpdate", "verify failed: $detail")
      file.delete()
      return fail(AppUpdateFailure.VERIFICATION_VERSION_NAME, detail)
    }

    val archiveSigners = signerDigests(archive)
    val installedSigners = installedSignerDigests()
    val installedIsDebug = isInstalledBuildDebuggable()
    val fileSha256 = lazy { sha256(file) }
    diagnosticsLog.log(
      "AppUpdate",
      "verify sdk=${Build.VERSION.SDK_INT} signerFlags=${signerFlagsLabel()}",
    )
    diagnosticsLog.log(
      "AppUpdate",
      "verify signers=${archiveSigners.shortDigests()} installed=${installedSigners.shortDigests()} " +
        "releaseCertificate=${archiveSigners.any { it == RELEASE_SIGNER_SHA256 }} " +
        "installedDebuggable=$installedIsDebug publishedSha256=${release.apkSha256?.take(16) ?: "none"}",
    )

    if (archiveSigners.isEmpty()) {
      // Some devices do not hand back an archive's signers. The SHA-256 GitHub publishes for the
      // asset proves the file is the published build, so a device that cannot read the signature
      // still updates instead of being locked out.
      val published = release.apkSha256
      val actual = fileSha256.value
      if (published != null && published == actual) {
        diagnosticsLog.log(
          "AppUpdate",
          "verify signature unreadable on this device; sha256 matches the published digest",
        )
        diagnosticsLog.log("AppUpdate", "verify passed for ${release.versionName} by sha256")
        return Result.success(actual)
      }
      val detail = if (published != null) {
        "signature unreadable, sha256 $actual does not match the published $published"
      } else {
        "signature unreadable and the release publishes no sha256"
      }
      diagnosticsLog.log("AppUpdate", "verify failed: $detail")
      file.delete()
      return fail(
        if (published != null) AppUpdateFailure.VERIFICATION_NOT_RELEASE_SIGNED
        else AppUpdateFailure.VERIFICATION_SIGNATURE,
        detail,
      )
    }

    if (archiveSigners.none { it == RELEASE_SIGNER_SHA256 }) {
      val detail = "APK signer ${archiveSigners.shortDigests()}, " +
        "release certificate ${RELEASE_SIGNER_SHA256.take(16)}"
      diagnosticsLog.log("AppUpdate", "verify failed: $detail")
      file.delete()
      return fail(AppUpdateFailure.VERIFICATION_NOT_RELEASE_SIGNED, detail)
    }

    if (installedSigners.isEmpty()) {
      // The installed build's signers could not be read either; the published sha256 is the
      // remaining proof, and Android still refuses a real mismatch at install time.
      val published = release.apkSha256
      val actual = fileSha256.value
      if (published != null && published == actual) {
        diagnosticsLog.log(
          "AppUpdate",
          "verify installed signers unreadable; sha256 matches the published digest",
        )
        diagnosticsLog.log("AppUpdate", "verify passed for ${release.versionName} by sha256")
        return Result.success(actual)
      }
      val detail = "installed signer none, APK signer ${archiveSigners.shortDigests()}"
      diagnosticsLog.log("AppUpdate", "verify failed: $detail")
      file.delete()
      return fail(AppUpdateFailure.VERIFICATION_SIGNATURE, detail)
    }

    if (archiveSigners.intersect(installedSigners).isEmpty()) {
      val detail = buildString {
        append("installed signer ${installedSigners.shortDigests()}, ")
        append("APK signer ${archiveSigners.shortDigests()}")
        if (installedIsDebug) append(", installed build is debuggable")
      }
      diagnosticsLog.log("AppUpdate", "verify failed: $detail")
      file.delete()
      return fail(AppUpdateFailure.VERIFICATION_SIGNATURE, detail)
    }

    diagnosticsLog.log("AppUpdate", "verify passed for ${release.versionName}")
    return Result.success(fileSha256.value)
  }

  private fun fail(failure: AppUpdateFailure, detail: String): Result<String> =
    Result.failure(AppUpdateChecker.UpdateError(failure, detail))

  private fun Set<String>.shortDigests(): String =
    if (isEmpty()) "none" else joinToString(",") { it.take(16) }

  private fun isInstalledBuildDebuggable(): Boolean =
    (context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0

  /** Which PackageManager flag this Android version needs to hand back signing certificates. */
  private fun signerFlagsLabel(): String =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) "GET_SIGNING_CERTIFICATES" else "GET_SIGNATURES"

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

  companion object {
    /**
     * SHA-256 of the certificate every published LOADERS APK is signed with, the same fingerprint
     * the release workflow checks with apksigner. An APK that does not carry it is not a release
     * build, whatever its version name says.
     */
    const val RELEASE_SIGNER_SHA256 =
      "75116e8e98f22371d036bc2b84f5b011793c74ef272b3451c1eea4541c9bbfbb"
  }
}

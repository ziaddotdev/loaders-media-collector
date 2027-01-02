package com.loadz.appupdate

import com.loadz.core.DiagnosticsLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

/**
 * Reads the newest published release of this repository from the public GitHub releases API.
 * Only the release itself is trusted for the version number: the download is verified again after
 * it lands (package name, version code and signing certificate) before anything is installed.
 */
class AppUpdateChecker(
  private val diagnosticsLog: DiagnosticsLog,
  private val client: OkHttpClient = defaultClient(),
) {

  suspend fun latestRelease(installedVersionName: String): Result<AppRelease?> = withContext(Dispatchers.IO) {
    val request = Request.Builder()
      .url(RELEASES_LATEST_URL)
      .header("Accept", "application/vnd.github+json")
      .header("User-Agent", "LOADERS-Android")
      .build()
    try {
      client.newCall(request).execute().use { response ->
        if (!response.isSuccessful) {
          // The API is rate limited per IP (60 requests an hour), and a phone that checks on every
          // launch can hit that. The releases page redirect is not subject to that limit, so the
          // version is still found and the user is not shown a stale release.
          diagnosticsLog.log("AppUpdate", "Releases API answered ${response.code}; trying the redirect")
          val fromRedirect = latestTagFromRedirect()
          return@withContext if (fromRedirect == null) {
            Result.failure(UpdateError(AppUpdateFailure.NETWORK))
          } else {
            Result.success(fromRedirect.takeIf { AppVersion.isNewer(it.versionName, installedVersionName) })
          }
        }
        val body = response.body?.string().orEmpty()
        val release = parseRelease(body)
        if (release == null) {
          diagnosticsLog.log("AppUpdate", "Releases API answer had no usable release")
          return@withContext Result.failure(UpdateError(AppUpdateFailure.NO_RELEASE))
        }
        val newer = AppVersion.isNewer(release.versionName, installedVersionName)
        diagnosticsLog.log(
          "AppUpdate",
          "latest=${release.versionName} installed=$installedVersionName newer=$newer",
        )
        Result.success(release.takeIf { newer })
      }
    } catch (t: Throwable) {
      diagnosticsLog.log("AppUpdate", "release check failed: ${t.javaClass.simpleName}")
      Result.failure(UpdateError(AppUpdateFailure.NETWORK))
    }
  }

  /**
   * The newest release tag, read from the redirect of the repository's /releases/latest page.
   * No API, no rate limit, no JSON: the Location header ends in /tag/vX.Y.Z. The APK URL is the
   * one this repository has published for every release, and the download is still verified
   * against the package name, version code and signing certificate before it is installed.
   */
  internal fun latestTagFromRedirect(): AppRelease? = try {
    val request = Request.Builder()
      .url(LATEST_PAGE_URL)
      .header("User-Agent", "LOADERS-Android")
      .build()
    client.newCall(request).execute().use { response ->
      val location = response.header("Location").orEmpty()
      val tag = location.substringAfterLast("/tag/", "").trim().takeIf { it.isNotEmpty() }
      val versionName = tag?.removePrefix("v")?.removePrefix("V")
      if (tag == null || versionName == null || AppVersion.parse(versionName) == null) {
        diagnosticsLog.log("AppUpdate", "releases page redirect had no usable tag")
        null
      } else {
        diagnosticsLog.log("AppUpdate", "redirect fallback found $tag")
        AppRelease(
          versionName = versionName,
          tagName = tag,
          apkUrl = "$RELEASE_DOWNLOAD_BASE/$tag/$APK_ASSET_NAME",
          apkSizeBytes = null,
          notes = "",
          apkSha256 = null,
        )
      }
    }
  } catch (t: Throwable) {
    diagnosticsLog.log("AppUpdate", "redirect fallback failed: ${t.javaClass.simpleName}")
    null
  }

  /** Visible for tests: the asset pick is what decides which APK the app downloads. */
  internal fun parseRelease(body: String): AppRelease? {
    val root = runCatching { Json.parseToJsonElement(body).jsonObject }.getOrNull() ?: return null
    val tag = root.string("tag_name")?.takeIf { it.isNotBlank() } ?: return null
    val versionName = tag.removePrefix("v").removePrefix("V")
    if (AppVersion.parse(versionName) == null) return null
    val assets = root["assets"] as? JsonArray ?: JsonArray(emptyList())
    val apk = assets.mapNotNull { it as? JsonObject }.firstOrNull { asset ->
      asset.string("name") == APK_ASSET_NAME
    } ?: return null
    val url = apk.string("browser_download_url")?.takeIf { it.startsWith("https://") } ?: return null
    return AppRelease(
      versionName = versionName,
      tagName = tag,
      apkUrl = url,
      apkSizeBytes = apk["size"]?.jsonPrimitive?.longOrNull,
      notes = root.string("body").orEmpty(),
      apkSha256 = apk.string("digest")?.publishedSha256(),
    )
  }

  private fun JsonObject.string(key: String): String? =
    runCatching { this[key]?.jsonPrimitive?.content }.getOrNull()

  /** GitHub publishes an asset digest as "sha256:<64 hex>"; anything else is not usable here. */
  private fun String.publishedSha256(): String? {
    val value = removePrefix("sha256:").removePrefix("SHA256:").trim().lowercase()
    return value.takeIf { it.length == 64 && it.all { c -> c in '0'..'9' || c in 'a'..'f' } }
  }

  class UpdateError(val failure: AppUpdateFailure, val detail: String? = null) :
    Exception(detail ?: failure.name)

  companion object {
    const val RELEASES_LATEST_URL =
      "https://api.github.com/repos/ziaddotdev/loaders-media-collector/releases/latest"
    const val APK_ASSET_NAME = "app-release.apk"
    const val LATEST_PAGE_URL =
      "https://github.com/ziaddotdev/loaders-media-collector/releases/latest"
    const val RELEASE_DOWNLOAD_BASE =
      "https://github.com/ziaddotdev/loaders-media-collector/releases/download"

    fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
      .connectTimeout(20, TimeUnit.SECONDS)
      .readTimeout(30, TimeUnit.SECONDS)
      .callTimeout(60, TimeUnit.SECONDS)
      .build()
  }
}

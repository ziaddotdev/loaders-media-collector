package com.loadz.core

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import com.loadz.domain.model.LanguagePreference
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.Locale
import java.util.concurrent.TimeUnit

enum class AppLicenseVariant(
  val url: String,
  val assetFileName: String,
) {
  ENGLISH(AppLicenseInfo.LICENSE_EN_RAW_URL, AppLicenseInfo.LICENSE_EN_ASSET),
  ARABIC(AppLicenseInfo.LICENSE_AR_RAW_URL, AppLicenseInfo.LICENSE_AR_ASSET),
}

@Serializable
data class LicenseCatalog(
  val updated: String = "",
  val sections: List<LicenseSection> = emptyList(),
)

@Serializable
data class LicenseSection(
  val id: String,
  val items: List<LicenseItem> = emptyList(),
)

@Serializable
data class LicenseItem(
  val id: String,
  val name: String,
  val version: String,
  val versionLabelKey: String? = null,
  val licence: String,
  val url: String,
  val purpose: String,
  val badge: String,
  val group: String? = null,
  val artifacts: List<String> = emptyList(),
)

object AppLicenseInfo {
  const val REPO_URL = "https://github.com/ziad-developer-test/loaders-media-collector/"
  const val LICENSE_EN_RAW_URL =
    "https://raw.githubusercontent.com/ziad-developer-test/loaders-media-collector/refs/heads/main/LICENSE"
  const val LICENSE_AR_RAW_URL =
    "https://raw.githubusercontent.com/ziad-developer-test/loaders-media-collector/refs/heads/main/LICENSE-ar.md"

  const val LICENSE_EN_ASSET = "LICENSE"
  const val LICENSE_AR_ASSET = "LICENSE-ar.md"
  const val LICENSES_CATALOG_ASSET = "licenses.json"

  private const val MAX_LICENSE_BYTES = 256 * 1024L
  private val ALLOWED_LICENSE_HOSTS = setOf("raw.githubusercontent.com", "github.com")
  private val catalogJson = Json { ignoreUnknownKeys = true }

  private val httpClient: OkHttpClient by lazy {
    OkHttpClient.Builder()
      .dns(SafeNetworkGuard.publicOnlyDns)
      .addNetworkInterceptor { chain ->
        val url = chain.request().url
        val host = url.host.lowercase(Locale.US)
        if (!url.isHttps || host !in ALLOWED_LICENSE_HOSTS) {
          throw IOException("Blocked untrusted license host: $host")
        }
        chain.proceed(chain.request())
      }
      .connectTimeout(10, TimeUnit.SECONDS)
      .readTimeout(15, TimeUnit.SECONDS)
      .followRedirects(true)
      .build()
  }

  fun defaultVariantFor(
    languagePreference: LanguagePreference,
    systemLocaleLanguage: String = Locale.getDefault().language,
  ): AppLicenseVariant {
    return when (languagePreference) {
      LanguagePreference.ARABIC -> AppLicenseVariant.ARABIC
      LanguagePreference.ENGLISH -> AppLicenseVariant.ENGLISH
      LanguagePreference.RUSSIAN -> AppLicenseVariant.ENGLISH
      LanguagePreference.SYSTEM -> {
        if (systemLocaleLanguage.startsWith("ar", ignoreCase = true)) {
          AppLicenseVariant.ARABIC
        } else {
          AppLicenseVariant.ENGLISH
        }
      }
    }
  }

  fun loadBundledLicenseText(
    context: Context,
    variant: AppLicenseVariant,
  ): String {
    val primary = runCatching {
      context.assets.open(variant.assetFileName).bufferedReader(Charsets.UTF_8).use { it.readText().trim() }
    }.getOrNull()
    if (!primary.isNullOrEmpty()) return primary

    val fallback = if (variant == AppLicenseVariant.ARABIC) {
      AppLicenseVariant.ENGLISH
    } else {
      AppLicenseVariant.ARABIC
    }
    return runCatching {
      context.assets.open(fallback.assetFileName).bufferedReader(Charsets.UTF_8).use { it.readText().trim() }
    }.getOrDefault("")
  }

  fun loadLicenseCatalog(context: Context): LicenseCatalog {
    return runCatching {
      val raw = context.assets.open(LICENSES_CATALOG_ASSET).bufferedReader(Charsets.UTF_8).use { it.readText() }
      catalogJson.decodeFromString<LicenseCatalog>(raw)
    }.getOrDefault(LicenseCatalog())
  }

  suspend fun fetchLicenseText(
    variant: AppLicenseVariant,
    client: OkHttpClient = httpClient,
  ): Result<String> = withContext(Dispatchers.IO) {
    runCatching {
      require(SafeNetworkGuard.isSafePublicHttpUrl(variant.url, requireHttps = true)) {
        "Unsafe license URL"
      }
      val request = Request.Builder()
        .url(variant.url)
        .header("Accept", "text/plain, text/markdown;q=0.9, */*;q=0.5")
        .get()
        .build()
      client.newCall(request).execute().use { response ->
        if (!response.isSuccessful) {
          throw IOException("HTTP ${response.code}")
        }
        val body = response.body ?: throw IOException("Empty response body")
        val contentLength = body.contentLength()
        if (contentLength > MAX_LICENSE_BYTES) {
          throw IOException("License response exceeds max allowed size")
        }
        val source = body.source()
        source.request(MAX_LICENSE_BYTES + 1)
        val buffer = source.buffer
        if (buffer.size > MAX_LICENSE_BYTES) {
          throw IOException("License response exceeds max allowed size")
        }
        val text = buffer.clone().readUtf8().trim()
        if (text.isEmpty()) {
          throw IOException("License file is empty")
        }
        text
      }
    }
  }

  fun openSafeExternalUrl(context: Context, url: String): Boolean {
    if (!SafeNetworkGuard.isSafePublicHttpUrl(url, requireHttps = true)) return false
    return runCatching {
      val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
      }
      context.startActivity(intent)
      true
    }.getOrDefault(false)
  }

  fun copyUrlToClipboard(context: Context, label: String, url: String) {
    runCatching {
      val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
      clipboard?.setPrimaryClip(ClipData.newPlainText(label, url))
    }
  }
}

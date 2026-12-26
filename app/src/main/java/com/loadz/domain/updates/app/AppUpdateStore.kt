package com.loadz.domain.updates.app

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** The newest release the app has seen, kept across restarts so the banner shows at launch. */
data class KnownRelease(
  val versionName: String,
  val tagName: String,
  val apkUrl: String,
  val apkSizeBytes: Long?,
  val checkedAt: Long,
) {
  fun toRelease(): AppRelease = AppRelease(
    versionName = versionName,
    tagName = tagName,
    apkUrl = apkUrl,
    apkSizeBytes = apkSizeBytes,
    notes = "",
  )
}

private val Context.appUpdateDataStore: DataStore<Preferences> by preferencesDataStore(
  name = "app_update",
)

/**
 * Remembers the last release the update check found. The banner reads this, not the in-memory
 * screen state, so it survives leaving the screen and restarting the app.
 */
class AppUpdateStore(private val context: Context) {

  val knownRelease: Flow<KnownRelease?> = context.appUpdateDataStore.data.map { prefs ->
    val version = prefs[VERSION] ?: return@map null
    KnownRelease(
      versionName = version,
      tagName = prefs[TAG].orEmpty(),
      apkUrl = prefs[APK_URL].orEmpty(),
      apkSizeBytes = prefs[APK_SIZE],
      checkedAt = prefs[CHECKED_AT] ?: 0L,
    )
  }

  suspend fun save(release: AppRelease, checkedAt: Long) {
    context.appUpdateDataStore.edit { prefs ->
      prefs[VERSION] = release.versionName
      prefs[TAG] = release.tagName
      prefs[APK_URL] = release.apkUrl
      if (release.apkSizeBytes != null) prefs[APK_SIZE] = release.apkSizeBytes else prefs.remove(APK_SIZE)
      prefs[CHECKED_AT] = checkedAt
    }
  }

  suspend fun clear() {
    context.appUpdateDataStore.edit { prefs ->
      prefs.remove(VERSION)
      prefs.remove(TAG)
      prefs.remove(APK_URL)
      prefs.remove(APK_SIZE)
      prefs.remove(CHECKED_AT)
    }
  }

  private companion object {
    val VERSION = stringPreferencesKey("latest_version")
    val TAG = stringPreferencesKey("latest_tag")
    val APK_URL = stringPreferencesKey("apk_url")
    val APK_SIZE = longPreferencesKey("apk_size")
    val CHECKED_AT = longPreferencesKey("checked_at")
  }
}

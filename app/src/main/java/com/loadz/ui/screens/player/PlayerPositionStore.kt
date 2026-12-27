package com.loadz.ui.screens.player

import android.content.Context
import java.util.concurrent.ConcurrentHashMap

/**
 * Remembers where each file was left, so reopening it continues instead of starting over.
 *
 * Kept in memory and written to the app's preferences: a position that only lives in memory is lost
 * exactly when it matters, which is when Android kills the process in the background.
 */
class PlayerPositionStore(context: Context) {

  private val preferences = context.applicationContext
    .getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)

  private val cache = ConcurrentHashMap<String, Long>()

  fun positionFor(key: String): Long =
    cache[key] ?: preferences.getLong(key, 0L)

  fun save(key: String, positionMs: Long, durationMs: Long) {
    if (key.isBlank()) return
    // Near the very start there is nothing worth resuming, and near the end the user is done.
    val keep = when {
      durationMs <= 0L -> positionMs > 5_000L
      positionMs < 5_000L -> false
      positionMs > durationMs - 10_000L -> false
      else -> true
    }
    if (!keep) {
      clear(key)
      return
    }
    cache[key] = positionMs
    preferences.edit().putLong(key, positionMs).apply()
  }

  fun clear(key: String) {
    cache.remove(key)
    preferences.edit().remove(key).apply()
  }

  private companion object {
    const val PREFERENCES_NAME = "player_positions"
  }
}

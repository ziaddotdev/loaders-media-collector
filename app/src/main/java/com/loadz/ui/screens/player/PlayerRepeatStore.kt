package com.loadz.ui.screens.player

import android.content.Context
import androidx.media3.common.Player

/**
 * Remembers the player's repeat choice between visits: off, this video, or the whole list.
 *
 * It lives in its own preferences file so the stored positions and the repeat choice cannot
 * overwrite each other, and it reads back as "off" on a fresh install.
 */
class PlayerRepeatStore(context: Context) {

  private val preferences = context.applicationContext
    .getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)

  fun repeatMode(): Int {
    val stored = preferences.getInt(KEY_REPEAT_MODE, Player.REPEAT_MODE_OFF)
    return stored.takeIf {
      it == Player.REPEAT_MODE_OFF || it == Player.REPEAT_MODE_ONE || it == Player.REPEAT_MODE_ALL
    } ?: Player.REPEAT_MODE_OFF
  }

  fun saveRepeatMode(mode: Int) {
    preferences.edit().putInt(KEY_REPEAT_MODE, mode).apply()
  }

  private companion object {
    const val PREFERENCES_NAME = "player_settings"
    const val KEY_REPEAT_MODE = "repeat_mode"
  }
}

/** Off, then this video, then the whole list, and back to off. */
fun nextRepeatMode(current: Int): Int = when (current) {
  Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ONE
  Player.REPEAT_MODE_ONE -> Player.REPEAT_MODE_ALL
  else -> Player.REPEAT_MODE_OFF
}

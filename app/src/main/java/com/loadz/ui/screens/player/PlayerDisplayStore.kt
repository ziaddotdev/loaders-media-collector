package com.loadz.ui.screens.player

import android.content.Context
import androidx.media3.ui.AspectRatioFrameLayout

/**
 * How the picture fills the screen, remembered between visits.
 *
 * The four modes are the ones the reference players offer: fit the whole frame (letterboxed), zoom
 * until the frame covers the screen (cropping the edges), stretch to the screen, or fill the width
 * and letterbox the rest. Pinch zoom is a separate scale on top of the chosen mode and is not
 * stored: it belongs to the video you were watching, not to the player.
 */
class PlayerDisplayStore(context: Context) {

  private val preferences = context.applicationContext
    .getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)

  fun resizeMode(): Int {
    val stored = preferences.getInt(KEY_RESIZE_MODE, AspectRatioFrameLayout.RESIZE_MODE_FIT)
    return stored.takeIf { it in VALID_MODES } ?: AspectRatioFrameLayout.RESIZE_MODE_FIT
  }

  fun saveResizeMode(mode: Int) {
    preferences.edit().putInt(KEY_RESIZE_MODE, mode).apply()
  }

  /**
   * Whether the sound keeps going when the user leaves the app. Off by default: watching normally
   * must behave the way it always did, and only the button in the player switches the mode on.
   */
  fun backgroundAudio(): Boolean = preferences.getBoolean(KEY_BACKGROUND_AUDIO, false)

  fun saveBackgroundAudio(enabled: Boolean) {
    preferences.edit().putBoolean(KEY_BACKGROUND_AUDIO, enabled).apply()
  }

  companion object {
    val VALID_MODES = setOf(
      AspectRatioFrameLayout.RESIZE_MODE_FIT,
      AspectRatioFrameLayout.RESIZE_MODE_ZOOM,
      AspectRatioFrameLayout.RESIZE_MODE_FILL,
      AspectRatioFrameLayout.RESIZE_MODE_FIXED_WIDTH,
    )

    private const val PREFERENCES_NAME = "player_settings"
    private const val KEY_RESIZE_MODE = "resize_mode"
    private const val KEY_BACKGROUND_AUDIO = "background_audio"
  }
}

/** The display modes in the order the sheet shows them, with the fit mode first as the default. */
val DISPLAY_MODES = listOf(
  AspectRatioFrameLayout.RESIZE_MODE_FIT,
  AspectRatioFrameLayout.RESIZE_MODE_ZOOM,
  AspectRatioFrameLayout.RESIZE_MODE_FIXED_WIDTH,
  AspectRatioFrameLayout.RESIZE_MODE_FILL,
)

package com.loadz.ui.screens.player

/**
 * The sleep timer: pause playback after a stretch of time, or when the current video ends.
 *
 * It pauses instead of stopping, so the position is kept and the next morning the file is where it
 * was left. Nothing is stored: a timer that survived a restart would surprise the user hours later.
 */
enum class PlayerSleepOption(val minutes: Int) {
  OFF(0),
  MIN_15(15),
  MIN_30(30),
  MIN_45(45),
  MIN_60(60),
  END_OF_VIDEO(-1),
  ;

  val isTimer: Boolean get() = this != OFF
}

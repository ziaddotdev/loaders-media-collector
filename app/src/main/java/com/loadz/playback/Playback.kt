package com.loadz.playback

import android.content.Context
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.exoplayer.ExoPlayer

/**
 * The one ExoPlayer in this process.
 *
 * It is held here rather than by the player screen because the screen can go away while the sound
 * should not: [PlaybackService] keeps the same instance alive in a media-playback service, and the
 * screen picks it up again when it comes back. One instance means one position, one queue and no
 * hand-off glitch between the foreground screen and the background service.
 */
object Playback {

  @Volatile
  private var instance: ExoPlayer? = null

  fun player(context: Context): ExoPlayer =
    instance ?: synchronized(this) {
      instance ?: ExoPlayer.Builder(context.applicationContext)
        .setAudioAttributes(
          AudioAttributes.Builder()
            .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
            .setUsage(C.USAGE_MEDIA)
            .build(),
          /* handleAudioFocus = */ true,
        )
        // Headphones pulled out pause the sound instead of blasting it out of the speaker.
        .setHandleAudioBecomingNoisy(true)
        .build()
        .also { instance = it }
    }

  fun release() {
    synchronized(this) {
      instance?.release()
      instance = null
    }
  }
}

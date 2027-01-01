package com.loadz.playback

import androidx.media3.common.Player
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService

/**
 * Keeps playback running when the screen is off or the user leaves the app.
 *
 * The ExoPlayer itself is the process-wide instance in [Playback]; this service gives it a media
 * session, which is what produces the media notification with pause, seek and stop, and what keeps
 * the process alive while something is playing. Audio focus is already handled by that player, so a
 * call or another player pauses this one properly instead of talking over it.
 */
class PlaybackService : MediaSessionService() {

  private var mediaSession: MediaSession? = null

  override fun onCreate() {
    super.onCreate()
    val player = Playback.player(this)
    mediaSession = MediaSession.Builder(this, player)
      .setCallback(object : MediaSession.Callback {
        override fun onPostConnect(session: MediaSession, controller: MediaSession.ControllerInfo) = Unit
      })
      .build()

    // Nothing left to keep alive once the file has ended: the notification goes with the service.
    player.addListener(object : Player.Listener {
      override fun onPlaybackStateChanged(playbackState: Int) {
        if (playbackState == Player.STATE_ENDED && !player.playWhenReady) stopSelf()
      }
    })
  }

  override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = mediaSession

  override fun onTaskRemoved(rootIntent: android.content.Intent?) {
    val player = mediaSession?.player
    if (player == null || !player.playWhenReady || player.mediaItemCount == 0) {
      stopSelf()
    }
  }

  override fun onDestroy() {
    mediaSession?.release()
    mediaSession = null
    super.onDestroy()
  }
}

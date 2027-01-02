package com.loadz.playback

import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.CommandButton
import androidx.media3.session.MediaSession.ConnectionResult.AcceptedResultBuilder
import com.google.common.util.concurrent.Futures.immediateFuture
import com.google.common.util.concurrent.ListenableFuture
import com.loadz.R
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
@OptIn(UnstableApi::class)
class PlaybackService : MediaSessionService() {

  private companion object {
    /** Ten seconds, matching the buttons in the player itself. */
    const val SEEK_STEP_MS = 10_000L
  }

  private var mediaSession: MediaSession? = null

  override fun onCreate() {
    super.onCreate()
    val player = Playback.player(this)
    // A fixed step for the two buttons in the notification, so "back" and "forward" mean the same
    // thing there as they do in the player.
    player.seekBackIncrementMs = SEEK_STEP_MS
    player.seekForwardIncrementMs = SEEK_STEP_MS

    mediaSession = MediaSession.Builder(this, player)
      .setCallback(object : MediaSession.Callback {
        /**
         * The notification, the lock screen and Android Auto are all controllers. The notification
         * and the lock screen get two extra buttons, back and forward by ten seconds, in place of
         * the previous/next track buttons that mean nothing for a single file.
         */
        override fun onConnectAsync(
          session: MediaSession,
          controller: MediaSession.ControllerInfo,
        ): ListenableFuture<MediaSession.ConnectionResult> {
          if (!session.isMediaNotificationController(controller)) {
            return immediateFuture(AcceptedResultBuilder(session, controller).build())
          }
          val commands = MediaSession.ConnectionResult.DEFAULT_PLAYER_COMMANDS.buildUpon()
            .remove(Player.COMMAND_SEEK_TO_NEXT)
            .remove(Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM)
            .remove(Player.COMMAND_SEEK_TO_PREVIOUS)
            .remove(Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM)
            .build()
          return immediateFuture(
            AcceptedResultBuilder(session, controller)
              .setMediaButtonPreferences(listOf(seekBackButton(), seekForwardButton()))
              .setAvailablePlayerCommands(commands)
              .build(),
          )
        }
      })
      .build()

    // Nothing left to keep alive once the file has ended: the notification goes with the service.
    player.addListener(object : Player.Listener {
      override fun onPlaybackStateChanged(playbackState: Int) {
        if (playbackState == Player.STATE_ENDED && !player.playWhenReady) stopSelf()
      }
    })
  }

  private fun seekBackButton(): CommandButton = CommandButton.Builder()
    .setDisplayName(getString(R.string.player_rewind))
    .setIconResId(androidx.media3.session.R.drawable.media3_notification_seek_back)
    .setPlayerCommand(Player.COMMAND_SEEK_BACK)
    .build()

  private fun seekForwardButton(): CommandButton = CommandButton.Builder()
    .setDisplayName(getString(R.string.player_forward))
    .setIconResId(androidx.media3.session.R.drawable.media3_notification_seek_forward)
    .setPlayerCommand(Player.COMMAND_SEEK_FORWARD)
    .build()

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

package com.loadz.playback

import android.app.PendingIntent
import android.content.Intent
import android.graphics.BitmapFactory
import androidx.core.app.NotificationCompat
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.CommandButton
import androidx.media3.session.MediaNotification
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.MediaStyleNotificationHelper
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures.immediateFuture
import com.google.common.util.concurrent.ListenableFuture
import com.loadz.MainActivity
import com.loadz.R

/**
 * Keeps playback running when the screen is off or the user leaves the app.
 *
 * The ExoPlayer itself is the process-wide instance in [Playback]; this service gives it a media
 * session, which is what keeps the process alive while something is playing and what the lock
 * screen, the headphone buttons and Android's own media controls talk to. Audio focus is already
 * handled by that player, so a call or another player pauses this one properly.
 *
 * The notification's buttons do not go through the session: each one is a plain service intent with
 * an action of ours, handled in [onStartCommand] against the same player. Media3 routes notification
 * buttons as media-button events through the session controller, and on 2.3.29 those arrived but did
 * nothing, so the buttons now call the player directly and only the session is left to the platform.
 */
@OptIn(UnstableApi::class)
class PlaybackService : MediaSessionService() {

  companion object {
    /** Ten seconds, matching the buttons in the player itself. */
    const val SEEK_STEP_MS = 10_000L

    const val ACTION_PLAY_PAUSE = "com.loadz.playback.PLAY_PAUSE"
    const val ACTION_REWIND = "com.loadz.playback.REWIND"
    const val ACTION_FORWARD = "com.loadz.playback.FORWARD"
    const val ACTION_STOP = "com.loadz.playback.STOP"

    const val NOTIFICATION_ID = 4711
    private const val CHANNEL_ID = "loaders_playback"
  }

  private var mediaSession: MediaSession? = null

  override fun onCreate() {
    super.onCreate()
    val player = Playback.player(this)
    // A fixed step for the two buttons in the notification, so "back" and "forward" mean the same
    // thing there as they do in the player.
    player.setSeekBackIncrementMs(SEEK_STEP_MS)
    player.setSeekForwardIncrementMs(SEEK_STEP_MS)

    setMediaNotificationProvider(PlaybackNotificationProvider())

    mediaSession = MediaSession.Builder(this, player)
      // Tapping the notification or the lock-screen card opens the app instead of doing nothing.
      .setSessionActivity(openAppPendingIntent())
      .setCallback(object : MediaSession.Callback {
        /**
         * Android's own media controls get two extra buttons, back and forward by ten seconds, in
         * place of the previous/next track buttons that mean nothing for a single file.
         */
        override fun onConnectAsync(
          session: MediaSession,
          controller: MediaSession.ControllerInfo,
        ): ListenableFuture<MediaSession.ConnectionResult> {
          if (!session.isMediaNotificationController(controller)) {
            return immediateFuture(MediaSession.ConnectionResult.AcceptedResultBuilder(session, controller).build())
          }
          val commands = MediaSession.ConnectionResult.DEFAULT_PLAYER_COMMANDS.buildUpon()
            .remove(Player.COMMAND_SEEK_TO_NEXT)
            .remove(Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM)
            .remove(Player.COMMAND_SEEK_TO_PREVIOUS)
            .remove(Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM)
            .build()
          return immediateFuture(
            MediaSession.ConnectionResult.AcceptedResultBuilder(session, controller)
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

  /**
   * The notification's own buttons arrive here, so they act on the player whatever state the
   * session is in. Anything else goes to the library as before.
   */
  override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
    when (intent?.action) {
      ACTION_PLAY_PAUSE, ACTION_REWIND, ACTION_FORWARD -> {
        PlaybackCommands.handle(Playback.player(this), intent.action)
        return super.onStartCommand(intent, flags, startId)
      }

      ACTION_STOP -> {
        Playback.player(this).pause()
        stopSelf()
        return super.onStartCommand(intent, flags, startId)
      }
    }
    return super.onStartCommand(intent, flags, startId)
  }

  private fun seekBackButton(): CommandButton = CommandButton.Builder()
    .setDisplayName(getString(R.string.player_rewind))
    .setIconResId(android.R.drawable.ic_media_rew)
    .setPlayerCommand(Player.COMMAND_SEEK_BACK)
    .build()

  private fun seekForwardButton(): CommandButton = CommandButton.Builder()
    .setDisplayName(getString(R.string.player_forward))
    .setIconResId(android.R.drawable.ic_media_ff)
    .setPlayerCommand(Player.COMMAND_SEEK_FORWARD)
    .build()

  private fun openAppPendingIntent(): PendingIntent {
    val intent = Intent(this, MainActivity::class.java)
      .setAction(Intent.ACTION_MAIN)
      .addCategory(Intent.CATEGORY_LAUNCHER)
      .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
    return PendingIntent.getActivity(
      this,
      0,
      intent,
      PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )
  }

  private fun actionPendingIntent(action: String, requestCode: Int): PendingIntent =
    PendingIntent.getService(
      this,
      requestCode,
      Intent(this, PlaybackService::class.java).setAction(action),
      PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

  /**
   * The notification itself: title, artwork, and three buttons that carry an action of ours.
   * Media3 still owns the channel, the foreground promotion and the session link, which is what the
   * lock screen and the system media controls read.
   */
  private inner class PlaybackNotificationProvider : MediaNotification.Provider {

    override fun createNotification(
      mediaSession: MediaSession,
      mediaButtonPreferences: ImmutableList<CommandButton>,
      actionFactory: MediaNotification.ActionFactory,
      onNotificationChangedCallback: MediaNotification.Provider.Callback,
    ): MediaNotification {
      val player = mediaSession.player
      val metadata = player.mediaMetadata
      val playing = player.playWhenReady

      val builder = NotificationCompat.Builder(this@PlaybackService, CHANNEL_ID)
        .setSmallIcon(R.drawable.ic_loaders_symbol)
        .setContentTitle(metadata.title?.toString() ?: getString(R.string.player_title))
        .setContentText(getString(R.string.player_background_audio_chip))
        .setContentIntent(openAppPendingIntent())
        .setDeleteIntent(actionPendingIntent(ACTION_STOP, 4))
        .setCategory(NotificationCompat.CATEGORY_TRANSPORT)
        .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
        .setPriority(NotificationCompat.PRIORITY_LOW)
        .setOnlyAlertOnce(true)
        .setSilent(true)
        .setShowWhen(false)
        .setOngoing(playing)
        .addAction(
          android.R.drawable.ic_media_rew,
          getString(R.string.player_rewind),
          actionPendingIntent(ACTION_REWIND, 1),
        )
        .addAction(
          if (playing) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play,
          getString(if (playing) R.string.player_pause else R.string.player_play),
          actionPendingIntent(ACTION_PLAY_PAUSE, 2),
        )
        .addAction(
          android.R.drawable.ic_media_ff,
          getString(R.string.player_forward),
          actionPendingIntent(ACTION_FORWARD, 3),
        )
        .setStyle(
          MediaStyleNotificationHelper.MediaStyle(mediaSession)
            .setShowActionsInCompactView(0, 1, 2),
        )

      metadata.artworkData?.let { data ->
        runCatching { BitmapFactory.decodeByteArray(data, 0, data.size) }
          .getOrNull()
          ?.let { builder.setLargeIcon(it) }
      }

      return MediaNotification(NOTIFICATION_ID, builder.build())
    }

    override fun handleCustomCommand(
      session: MediaSession,
      action: String,
      extras: android.os.Bundle,
    ): Boolean = false

    override fun getNotificationChannelInfo(): MediaNotification.Provider.NotificationChannelInfo =
      MediaNotification.Provider.NotificationChannelInfo(
        CHANNEL_ID,
        getString(R.string.player_notification_channel),
      )
  }

  override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = mediaSession

  override fun onTaskRemoved(rootIntent: Intent?) {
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

/** The three things the notification's buttons do, kept apart so they can be tested on their own. */
internal object PlaybackCommands {

  /** @return true when the action was one of ours. */
  fun handle(player: Player, action: String?): Boolean {
    when (action) {
      PlaybackService.ACTION_PLAY_PAUSE ->
        if (player.playWhenReady) player.pause() else player.play()
      PlaybackService.ACTION_REWIND -> player.seekBack()
      PlaybackService.ACTION_FORWARD -> player.seekForward()
      else -> return false
    }
    return true
  }
}

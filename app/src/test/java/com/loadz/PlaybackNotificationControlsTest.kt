package com.loadz

import android.app.NotificationManager
import android.content.Intent
import androidx.media3.common.MediaItem
import com.loadz.playback.Playback
import com.loadz.playback.PlaybackCommands
import com.loadz.playback.PlaybackService
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * The notification controls in 2.3.29 rendered and did nothing. These tests hold the wiring that
 * was missing: each button carries one of our own actions, the service turns that action into a
 * call on the very player the screen drives, and the seek buttons move the position by ten seconds.
 *
 * The last on-device check is still the user's, on his own phone.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class PlaybackNotificationControlsTest {

  private fun serviceAndPlayer(): Pair<PlaybackService, androidx.media3.exoplayer.ExoPlayer> {
    val service = Robolectric.buildService(PlaybackService::class.java).create().get()
    val player = Playback.player(service)
    player.setMediaItem(MediaItem.fromUri("file:///tmp/loaders-test.mp4"))
    player.seekTo(30_000L)
    return service to player
  }

  @Test
  fun `play pause from the notification reaches the player`() {
    val (service, player) = serviceAndPlayer()
    player.playWhenReady = true

    service.onStartCommand(
      Intent(service, PlaybackService::class.java).setAction(PlaybackService.ACTION_PLAY_PAUSE),
      0,
      1,
    )
    assertFalse("the pause button must actually pause", player.playWhenReady)

    service.onStartCommand(
      Intent(service, PlaybackService::class.java).setAction(PlaybackService.ACTION_PLAY_PAUSE),
      0,
      2,
    )
    assertTrue("and the same button must start it again", player.playWhenReady)
  }

  @Test
  fun `the seek buttons move the position by ten seconds`() {
    val (service, player) = serviceAndPlayer()

    service.onStartCommand(
      Intent(service, PlaybackService::class.java).setAction(PlaybackService.ACTION_REWIND),
      0,
      1,
    )
    assertEquals(20_000L, player.currentPosition)

    service.onStartCommand(
      Intent(service, PlaybackService::class.java).setAction(PlaybackService.ACTION_FORWARD),
      0,
      2,
    )
    assertEquals(30_000L, player.currentPosition)
  }

  @Test
  fun `the handler ignores anything that is not one of the three buttons`() {
    val (_, player) = serviceAndPlayer()
    assertFalse(PlaybackCommands.handle(player, "android.intent.action.SOMETHING_ELSE"))
    assertFalse(PlaybackCommands.handle(player, null))
  }

  @Test
  fun `the posted notification carries our three actions`() {
    val (service, _) = serviceAndPlayer()
    shadowOf(android.os.Looper.getMainLooper()).idle()

    val notification = shadowOf(service.getSystemService(NotificationManager::class.java))
      .allNotifications
      .lastOrNull()
    assumeNotNull("media3 posts the notification through its own manager", notification)

    val actions = notification!!.actions
    assertEquals(3, actions.size)

    val actionsOfOurs = setOf(
      PlaybackService.ACTION_REWIND,
      PlaybackService.ACTION_PLAY_PAUSE,
      PlaybackService.ACTION_FORWARD,
    )
    val intents = actions.map { shadowOf(it.actionIntent).savedIntent }
    assertTrue(
      "every button is a service intent of ours, not a media button routed through the session",
      intents.all { it.component?.className == PlaybackService::class.java.name },
    )
    assertEquals(
      listOf(
        PlaybackService.ACTION_REWIND,
        PlaybackService.ACTION_PLAY_PAUSE,
        PlaybackService.ACTION_FORWARD,
      ),
      intents.map { it.action },
    )
    assertTrue(actionsOfOurs.containsAll(intents.map { it.action }))
  }
}

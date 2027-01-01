package com.loadz.ui.screens.player

import android.os.SystemClock
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs

/** What a drag on the video is currently doing. */
enum class PlayerGestureMode { NONE, SEEK, BRIGHTNESS, VOLUME, PINCH }

/**
 * The touch layer over the video: one pointer loop decides between a tap, a double tap and a drag,
 * so two gestures can never both claim the same movement.
 *
 * The rules are the ones the reference players settled on: nothing starts inside the outer 24dp,
 * a vertical drag only counts after 5% of the height, a drag across the whole screen seeks 30
 * seconds, and a tap waits out the double-tap window before it toggles the controls.
 */
@Composable
fun PlayerGestureLayer(
  enabled: Boolean,
  onTap: () -> Unit,
  onDoubleTap: (zone: PlayerTapZone) -> Unit,
  onSeekPreview: (deltaMs: Long) -> Unit,
  onSeekCommit: (deltaMs: Long) -> Unit,
  onSeekCancel: () -> Unit,
  onBrightnessStart: () -> Float,
  onBrightnessChange: (fraction: Float) -> Unit,
  onVolumeStart: () -> Float,
  onVolumeChange: (fraction: Float) -> Unit,
  onZoomStart: () -> Float,
  onZoomChange: (scale: Float) -> Unit,
  onLongPressStart: () -> Unit,
  onLongPressEnd: () -> Unit,
  onGestureStart: () -> Unit,
  onGestureEnd: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val scope = rememberCoroutineScope()
  var singleTapJob by remember { mutableStateOf<Job?>(null) }
  var longPressJob by remember { mutableStateOf<Job?>(null) }
  var lastTapAt by remember { mutableLongStateOf(0L) }

  Box(
    modifier = modifier
      .fillMaxSize()
      .pointerInput(enabled) {
        if (!enabled) return@pointerInput
        val edge = PlayerUi.GESTURE_EDGE_DP.dp.toPx()
        val slop = viewConfiguration.touchSlop
        val doubleTapMs = PlayerUi.DOUBLE_TAP_MS

        awaitEachGesture {
          // A press a control already took (a button, the seek bar) is not ours: without this the
          // tap handler also flipped the controls after every button press.
          val down = awaitFirstDown(requireUnconsumed = true)
          val start = down.position
          // The outer edge belongs to the system's own back and notification gestures.
          if (start.x < edge || start.y < edge ||
            start.x > size.width - edge || start.y > size.height - edge
          ) {
            return@awaitEachGesture
          }

          var pointer = down
          var mode = PlayerGestureMode.NONE
          // Hold to run at double speed, the way the players people already use do it. The timer
          // only fires when the finger has not moved and no second finger arrived.
          var longPressFired = false
          var pinchStartDistance = 0f
          var pinchStartZoom = 1f
          var totalX = 0f
          var totalY = 0f
          var seekDelta = 0L
          var volumeStart = 0f
          var brightnessStart = 0f
          var dragged = false

          var pressed = true

          longPressJob = scope.launch {
            delay(PlayerUi.LONG_PRESS_MS)
            if (!dragged && pressed) {
              longPressFired = true
              onLongPressStart()
            }
          }
          do {
            val event = awaitPointerEvent()
            val change = event.changes.firstOrNull { it.id == pointer.id } ?: break
            pointer = change
            pressed = change.pressed
            totalX = change.position.x - start.x
            totalY = change.position.y - start.y

            // A second finger turns the gesture into a pinch, whatever the first one was doing.
            val pressedPointers = event.changes.filter { it.pressed }
            val pinching = pressedPointers.size >= 2 || mode == PlayerGestureMode.PINCH
            if (pinching) {
              longPressJob?.cancel()
              longPressJob = null
              // One finger left of a pinch is still the pinch: measuring needs both, so the scale
              // simply holds until the second finger comes back or the hand lifts.
              if (pressedPointers.size >= 2) {
                val distance = pinchDistance(pressedPointers)
                if (mode != PlayerGestureMode.PINCH) {
                  mode = PlayerGestureMode.PINCH
                  dragged = true
                  pinchStartDistance = distance
                  pinchStartZoom = onZoomStart()
                  onGestureStart()
                }
                if (pinchStartDistance > 1f && distance > 1f) {
                  onZoomChange((pinchStartZoom * (distance / pinchStartDistance)).coerceIn(1f, 3f))
                }
              }
              event.changes.forEach { it.consume() }
            } else if (mode == PlayerGestureMode.NONE && (abs(totalX) > slop || abs(totalY) > slop)) {
              mode = when {
                abs(totalX) > abs(totalY) -> PlayerGestureMode.SEEK
                start.x < size.width / 2f -> PlayerGestureMode.BRIGHTNESS
                else -> PlayerGestureMode.VOLUME
              }
              dragged = true
              onGestureStart()
              when (mode) {
                PlayerGestureMode.BRIGHTNESS -> brightnessStart = onBrightnessStart()
                PlayerGestureMode.VOLUME -> volumeStart = onVolumeStart()
                else -> Unit
              }
            }

            when (mode) {
              PlayerGestureMode.SEEK -> {
                seekDelta = (totalX / size.width * PlayerUi.SEEK_PER_SCREEN_MS).toLong()
                onSeekPreview(seekDelta)
                change.consume()
              }

              PlayerGestureMode.BRIGHTNESS -> {
                if (abs(totalY) > size.height * PlayerUi.VERTICAL_START_FRACTION) {
                  onBrightnessChange((brightnessStart - totalY / size.height).coerceIn(0f, 1f))
                  change.consume()
                }
              }

              PlayerGestureMode.VOLUME -> {
                if (abs(totalY) > size.height * PlayerUi.VERTICAL_START_FRACTION) {
                  onVolumeChange((volumeStart - totalY / size.height).coerceIn(0f, 1f))
                  change.consume()
                }
              }

              PlayerGestureMode.NONE, PlayerGestureMode.PINCH -> Unit
            }
          } while (pressed)

          longPressJob?.cancel()
          longPressJob = null
          if (longPressFired) onLongPressEnd()

          when {
            mode == PlayerGestureMode.PINCH -> {
              onGestureEnd()
            }

            mode == PlayerGestureMode.SEEK -> {
              if (abs(totalX) > 8.dp.toPx() && seekDelta != 0L) {
                onSeekCommit(seekDelta)
              }
              onSeekCancel()
            }

            dragged -> {
              // The finger is up: the volume and brightness readouts go with it.
              onSeekCancel()
              onGestureEnd()
            }

            else -> {
              val now = SystemClock.uptimeMillis()
              val isSecondTap = now - lastTapAt <= doubleTapMs
              lastTapAt = if (isSecondTap) 0L else now
              if (isSecondTap) {
                singleTapJob?.cancel()
                singleTapJob = null
                val zone = when {
                  start.x < size.width * 0.35f -> PlayerTapZone.BACK
                  start.x > size.width * 0.65f -> PlayerTapZone.FORWARD
                  else -> PlayerTapZone.CENTER
                }
                onDoubleTap(zone)
              } else {
                singleTapJob?.cancel()
                singleTapJob = scope.launch {
                  delay(doubleTapMs)
                  onTap()
                }
              }
            }
          }
        }
      }
      .testTag("player_gesture_layer"),
  )
}

/** Where a double tap landed: the left and right thirds seek, the middle toggles playback. */
enum class PlayerTapZone { BACK, CENTER, FORWARD }

/** Distance between the first two pressed fingers, for the pinch scale. */
private fun pinchDistance(changes: List<androidx.compose.ui.input.pointer.PointerInputChange>): Float {
  val first = changes[0].position
  val second = changes[1].position
  return kotlin.math.hypot(first.x - second.x, first.y - second.y)
}

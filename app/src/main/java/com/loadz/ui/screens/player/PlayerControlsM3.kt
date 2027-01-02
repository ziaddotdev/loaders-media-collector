package com.loadz.ui.screens.player

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.ClosedCaption
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.PictureInPictureAlt
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.ScreenRotation
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.media3.common.Player
import androidx.media3.ui.AspectRatioFrameLayout
import com.loadz.R
import com.loadz.core.Formatters
import kotlinx.coroutines.delay

/**
 * The numbers the player screen is built on. They come from the players that got these details
 * right: a three second hide, a 300ms double-tap window that keeps collecting taps for 750ms, a
 * 24dp edge that belongs to the system, and a seek bar that reads as a line rather than a widget.
 */
/** Speeds the sheet offers, from the slowest worth having to the fastest. */
val PLAYER_SPEEDS = listOf(0.25f, 0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 1.75f, 2.0f, 2.5f, 3.0f)

fun formatSpeed(speed: Float): String =
  if (speed == speed.toInt().toFloat()) "${speed.toInt()}.0x" else "${speed}x"

object PlayerUi {
  const val CONTROLS_TIMEOUT_MS = 3_000L
  const val FADE_MS = 200
  const val DOUBLE_TAP_MS = 300L
  const val DOUBLE_TAP_RESET_MS = 750L
  const val SEEK_STEP_MS = 10_000L
  const val SEEK_PER_SCREEN_MS = 30_000L
  const val GESTURE_EDGE_DP = 24f
  const val VERTICAL_START_FRACTION = 0.05f
  const val LONG_PRESS_MS = 400L
  const val TRACK_HEIGHT_DP = 8f
  const val THUMB_WIDTH_DP = 4f
  const val THUMB_HEIGHT_DP = 20f
  const val TOUCH_TARGET_DP = 48f
  const val PLAY_CIRCLE_DP = 64f
}

/**
 * The controls of the player: a top bar, a centre row and a bottom block, drawn over a scrim that
 * fades into the video instead of a panel that sits on top of it.
 */
@Composable
fun PlayerControlsM3(
  player: Player,
  title: String,
  isAudioOnly: Boolean,
  isFullscreen: Boolean,
  subtitlesAvailable: Boolean,
  subtitlesVisible: Boolean,
  orientationLocked: Boolean,
  playbackSpeed: Float,
  onOpenSpeed: () -> Unit,
  displayMode: Int,
  onOpenDisplay: () -> Unit,
  backgroundAudio: Boolean,
  onToggleBackgroundAudio: () -> Unit,
  sleepTimerActive: Boolean,
  sleepTimerText: String?,
  onOpenSleepTimer: () -> Unit,
  pipAvailable: Boolean,
  onEnterPip: () -> Unit,
  onOpenTracks: () -> Unit,
  onBack: () -> Unit,
  onTogglePlayPause: () -> Unit,
  onRestart: () -> Unit,
  onSeekBy: (Long) -> Unit,
  onToggleSubtitles: () -> Unit,
  onPickSubtitle: () -> Unit,
  onToggleOrientationLock: () -> Unit,
  onRotate: () -> Unit,
  onToggleFullscreen: () -> Unit,
  repeatMode: Int,
  onCycleRepeat: () -> Unit,
  onOpenExternally: () -> Unit,
  onUserInteraction: () -> Unit,
  modifier: Modifier = Modifier,
) {
  var isPlaying by remember { mutableStateOf(player.isPlaying) }
  var positionMs by remember { mutableLongStateOf(0L) }
  var durationMs by remember { mutableLongStateOf(0L) }
  var isDragging by remember { mutableStateOf(false) }
  var dragPositionMs by remember { mutableLongStateOf(0L) }
  var showRemaining by remember { mutableStateOf(false) }

  DisposableEffect(player) {
    val listener = object : Player.Listener {
      override fun onIsPlayingChanged(playing: Boolean) {
        isPlaying = playing
      }
    }
    player.addListener(listener)
    onDispose { player.removeListener(listener) }
  }

  LaunchedEffect(player) {
    while (true) {
      if (!isDragging) {
        positionMs = player.currentPosition.coerceAtLeast(0L)
        durationMs = player.duration.takeIf { it > 0L } ?: 0L
        isPlaying = player.isPlaying
      }
      delay(400)
    }
  }

  val seekMax = durationMs.coerceAtLeast(1L).toFloat()
  val shownPosition = if (isDragging) dragPositionMs else positionMs
  val buffered = player.bufferedPosition.coerceAtLeast(shownPosition).coerceAtMost(seekMax.toLong())

  // The screen is edge to edge, so the controls keep clear of the clock and the gesture bar.
  // In fullscreen the bars are hidden and these insets are zero, which is the behaviour we want.
  val safeArea = WindowInsets.systemBars.asPaddingValues()
  val topInset = safeArea.calculateTopPadding()
  val bottomInset = safeArea.calculateBottomPadding()

  // The root has to take the whole screen: with only fillMaxWidth the weighted spacers inside the
  // column collapse, and the transport controls end up clustered near the top instead of sitting
  // over the middle of the picture.
  Box(modifier = modifier.fillMaxSize()) {
    // The scrim is what keeps the controls readable over a bright frame without a panel in the way.
    Box(
      modifier = Modifier
        .fillMaxWidth()
        .height(96.dp + topInset)
        .background(
          Brush.verticalGradient(
            listOf(Color.Black.copy(alpha = 0.6f), Color.Transparent),
          ),
        ),
    )
    Box(
      modifier = Modifier
        .fillMaxWidth()
        .height(160.dp + bottomInset)
        .align(Alignment.BottomCenter)
        .background(
          Brush.verticalGradient(
            listOf(Color.Transparent, Color.Black.copy(alpha = 0.6f)),
          ),
        ),
    )

    Column(
      modifier = Modifier
        .fillMaxSize()
        .padding(safeArea),
    ) {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        PlayerIconButton(
          onClick = { onUserInteraction(); onBack() },
          testTag = "player_back_button",
        ) {
          Icon(
            Icons.AutoMirrored.Filled.ArrowBack,
            contentDescription = stringResource(R.string.action_back),
            tint = Color.White,
          )
        }
        Text(
          text = title,
          style = MaterialTheme.typography.titleMedium,
          color = Color.White,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier
            .weight(1f)
            .padding(horizontal = 8.dp),
        )
        Surface(
          shape = RoundedCornerShape(50),
          color = Color.Black.copy(alpha = 0.35f),
          modifier = Modifier.testTag("player_speed_capsule"),
        ) {
          Text(
            text = formatSpeed(playbackSpeed),
            style = MaterialTheme.typography.labelLarge,
            color = Color.White,
            modifier = Modifier
              .clickable { onUserInteraction(); onOpenSpeed() }
              .padding(horizontal = 10.dp, vertical = 6.dp),
          )
        }
        if (subtitlesAvailable) {
          PlayerIconButton(
            onClick = { onUserInteraction(); onToggleSubtitles() },
            testTag = "player_subtitles_toggle",
          ) {
            Icon(
              Icons.Default.ClosedCaption,
              contentDescription = stringResource(
                if (subtitlesVisible) R.string.player_hide_subtitles else R.string.player_show_subtitles,
              ),
              tint = if (subtitlesVisible) MaterialTheme.colorScheme.secondary else Color.White,
            )
          }
        }
        PlayerIconButton(
          onClick = { onUserInteraction(); onPickSubtitle() },
          testTag = "player_pick_subtitle_button",
        ) {
          Icon(
            Icons.Default.ClosedCaption,
            contentDescription = stringResource(R.string.player_pick_subtitle),
            tint = Color.White,
          )
        }
        PlayerIconButton(
          onClick = { onUserInteraction(); onOpenExternally() },
          testTag = "player_open_external_button",
        ) {
          Icon(
            Icons.Default.OpenInNew,
            contentDescription = stringResource(R.string.action_open_external),
            tint = Color.White,
          )
        }
        PlayerIconButton(
          onClick = { onUserInteraction(); onOpenTracks() },
          testTag = "player_tracks_button",
        ) {
          Icon(
            Icons.Default.Tune,
            contentDescription = stringResource(R.string.player_tracks),
            tint = Color.White,
          )
        }
        if (pipAvailable) {
          PlayerIconButton(
            onClick = { onUserInteraction(); onEnterPip() },
            testTag = "player_pip_button",
          ) {
            Icon(
              Icons.Default.PictureInPictureAlt,
              contentDescription = stringResource(R.string.player_pip),
              tint = Color.White,
            )
          }
        }
        PlayerIconButton(
          onClick = { onUserInteraction(); onToggleFullscreen() },
          testTag = "player_fullscreen_button",
        ) {
          Icon(
            if (isFullscreen) Icons.Default.FullscreenExit else Icons.Default.Fullscreen,
            contentDescription = stringResource(
              if (isFullscreen) R.string.player_exit_fullscreen else R.string.player_fullscreen,
            ),
            tint = Color.White,
          )
        }
      }

      Spacer(Modifier.weight(1f))

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        PlayerIconButton(
          onClick = { onUserInteraction(); onSeekBy(-PlayerUi.SEEK_STEP_MS) },
          testTag = "player_rewind_button",
        ) {
          Icon(
            Icons.Default.Replay10,
            contentDescription = stringResource(R.string.player_rewind),
            tint = Color.White,
          )
        }
        Spacer(Modifier.width(40.dp))
        Surface(
          shape = CircleShape,
          color = Color.White.copy(alpha = 0.16f),
          modifier = Modifier
            .size(PlayerUi.PLAY_CIRCLE_DP.dp)
            .testTag("player_play_pause_button"),
        ) {
          IconButton(onClick = { onUserInteraction(); onTogglePlayPause() }) {
            Icon(
              if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
              contentDescription = stringResource(
                if (isPlaying) R.string.player_pause else R.string.player_play,
              ),
              tint = Color.White,
              modifier = Modifier.size(32.dp),
            )
          }
        }
        Spacer(Modifier.width(40.dp))
        PlayerIconButton(
          onClick = { onUserInteraction(); onSeekBy(PlayerUi.SEEK_STEP_MS) },
          testTag = "player_forward_button",
        ) {
          Icon(
            Icons.Default.Forward10,
            contentDescription = stringResource(R.string.player_forward),
            tint = Color.White,
          )
        }
      }

      Spacer(Modifier.weight(1f))

      Row(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Surface(
          shape = RoundedCornerShape(50),
          color = Color.Black.copy(alpha = 0.22f),
          modifier = Modifier.testTag("player_time_capsule"),
        ) {
          Text(
            text = if (showRemaining) {
              "-" + formatClock(((durationMs - shownPosition).coerceAtLeast(0L)) / 1000L)
            } else {
              formatClock(shownPosition / 1000L)
            } + " / " + formatClock(durationMs / 1000L),
            // Arabic lays a paragraph out right to left, which put the duration first and read as
            // "36 / 28" with the position past the end. The clock runs left to right everywhere.
            style = MaterialTheme.typography.labelMedium.copy(textDirection = TextDirection.Ltr),
            color = Color.White,
            modifier = Modifier
              .padding(horizontal = 10.dp, vertical = 4.dp)
              .testTag("player_position_text"),
          )
        }
        Spacer(Modifier.weight(1f))
        if (isAudioOnly) {
          Text(
            text = stringResource(R.string.player_audio_only_note),
            style = MaterialTheme.typography.labelMedium,
            color = Color.White.copy(alpha = 0.8f),
          )
        }
      }

      PlayerSeekBar(
        positionMs = shownPosition,
        durationMs = durationMs,
        bufferedMs = buffered,
        onScrubStart = {
          isDragging = true
          onUserInteraction()
        },
        onScrub = { value ->
          dragPositionMs = value
          onUserInteraction()
        },
        onScrubEnd = {
          onUserInteraction()
          player.seekTo(dragPositionMs)
          positionMs = dragPositionMs
          isDragging = false
        },
        modifier = Modifier.padding(horizontal = 12.dp),
      )

      Row(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
      ) {
        PlayerIconButton(
          onClick = { onUserInteraction(); onToggleOrientationLock() },
          testTag = "player_orientation_lock_button",
        ) {
          Icon(
            if (orientationLocked) Icons.Default.Lock else Icons.Default.LockOpen,
            contentDescription = stringResource(
              if (orientationLocked) R.string.player_unlock_rotation else R.string.player_lock_rotation,
            ),
            tint = if (orientationLocked) MaterialTheme.colorScheme.secondary else Color.White,
          )
        }
        PlayerIconButton(
          onClick = { onUserInteraction(); onRotate() },
          testTag = "player_rotate_button",
        ) {
          Icon(
            Icons.Default.ScreenRotation,
            contentDescription = stringResource(R.string.player_rotate),
            tint = Color.White,
          )
        }
        PlayerIconButton(
          onClick = { onUserInteraction(); onRestart() },
          testTag = "player_restart_button",
        ) {
          Icon(
            Icons.Default.Refresh,
            contentDescription = stringResource(R.string.player_restart),
            tint = Color.White,
          )
        }
        PlayerIconButton(
          onClick = { onUserInteraction(); onCycleRepeat() },
          testTag = "player_repeat_button",
        ) {
          Icon(
            imageVector = if (repeatMode == Player.REPEAT_MODE_ONE) {
              Icons.Default.RepeatOne
            } else {
              Icons.Default.Repeat
            },
            contentDescription = stringResource(
              when (repeatMode) {
                Player.REPEAT_MODE_ONE -> R.string.player_repeat_one
                Player.REPEAT_MODE_ALL -> R.string.player_repeat_all
                else -> R.string.player_repeat_off
              },
            ),
            // Off is dimmed, a chosen mode is the accent colour, so the state reads at a glance.
            tint = when (repeatMode) {
              Player.REPEAT_MODE_ONE, Player.REPEAT_MODE_ALL -> MaterialTheme.colorScheme.secondary
              else -> Color.White.copy(alpha = 0.55f)
            },
          )
        }
        PlayerIconButton(
          onClick = { onUserInteraction(); onToggleBackgroundAudio() },
          testTag = "player_background_audio_button",
        ) {
          Icon(
            Icons.Default.Headphones,
            contentDescription = stringResource(
              if (backgroundAudio) R.string.player_background_audio_on else R.string.player_background_audio_off,
            ),
            tint = if (backgroundAudio) MaterialTheme.colorScheme.secondary else Color.White.copy(alpha = 0.6f),
          )
        }
        PlayerIconButton(
          onClick = { onUserInteraction(); onOpenDisplay() },
          testTag = "player_display_button",
        ) {
          Icon(
            Icons.Default.AspectRatio,
            contentDescription = stringResource(R.string.player_display_mode),
            tint = Color.White,
          )
        }
        PlayerIconButton(
          onClick = { onUserInteraction(); onOpenSleepTimer() },
          testTag = "player_sleep_timer_button",
        ) {
          Icon(
            Icons.Default.Bedtime,
            contentDescription = stringResource(R.string.player_sleep_timer),
            tint = if (sleepTimerActive) MaterialTheme.colorScheme.secondary else Color.White,
          )
        }
        sleepTimerText?.let { text ->
          Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.secondary,
            // One line, never wrapped: a label squeezed between icons used to break into a column
            // of single letters running down the edge of the screen.
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.testTag("player_sleep_timer_chip"),
          )
        }
        Spacer(Modifier.weight(1f))
        val bufferedFraction by animateFloatAsState(
          targetValue = if (seekMax > 0f) (buffered.toFloat() / seekMax).coerceIn(0f, 1f) else 0f,
          label = "buffered",
        )
        // Only while scrubbing: a finished local file is always 100%, which is just noise.
        if (isDragging && bufferedFraction > 0f) {
          Text(
            text = "${(bufferedFraction * 100).toInt()}%",
            style = MaterialTheme.typography.labelSmall,
            color = Color.White.copy(alpha = 0.7f),
          )
        }
      }
    }
  }
}

/**
 * The seek bar: a thin line that grows under the finger, the way the players people already use
 * behave. The bar is 3dp and the thumb 13dp at rest, both grow while scrubbing, and the 48dp
 * touch strip never shrinks, so a thin look never costs a bigger target.
 */
@Composable
private fun PlayerSeekBar(
  positionMs: Long,
  durationMs: Long,
  bufferedMs: Long,
  onScrubStart: () -> Unit,
  onScrub: (Long) -> Unit,
  onScrubEnd: () -> Unit,
  modifier: Modifier = Modifier,
) {
  var scrubbing by remember { mutableStateOf(false) }
  var widthPx by remember { mutableIntStateOf(0) }
  val seekBarLabel = stringResource(R.string.player_seek_bar)
  val trackHeight by animateDpAsState(
    targetValue = if (scrubbing) 6.dp else 3.dp,
    label = "seekTrackHeight",
  )
  val thumbSize by animateDpAsState(
    targetValue = if (scrubbing) 20.dp else 13.dp,
    label = "seekThumbSize",
  )
  val fraction = if (durationMs > 0L) {
    (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
  } else {
    0f
  }
  val bufferedFraction = if (durationMs > 0L) {
    (bufferedMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
  } else {
    0f
  }

  Box(
    modifier = modifier
      .fillMaxWidth()
      .heightIn(min = PlayerUi.TOUCH_TARGET_DP.dp)
      // The bar is drawn on a canvas and read by a finger, so a screen reader got nothing from it:
      // no position, no range, and no way to move. These semantics give it all three, and the
      // setProgress action is what makes TalkBack's swipe up and down seek instead of nothing.
      .semantics {
        contentDescription = seekBarLabel
        progressBarRangeInfo = ProgressBarRangeInfo(
          current = fraction,
          range = 0f..1f,
        )
        stateDescription = "${
          Formatters.formatDurationSeconds(positionMs / 1000L)
        } / ${Formatters.formatDurationSeconds(durationMs / 1000L)}"
        setProgress { target ->
          if (durationMs <= 0L) {
            false
          } else {
            onScrub((target.coerceIn(0f, 1f) * durationMs).toLong())
            onScrubEnd()
            true
          }
        }
      }
      .onSizeChanged { widthPx = it.width }
      .pointerInput(durationMs, widthPx) {
        if (durationMs <= 0L || widthPx <= 0) return@pointerInput
        awaitEachGesture {
          val down = awaitFirstDown(requireUnconsumed = true)
          down.consume()
          val msAt = { x: Float -> ((x / widthPx).coerceIn(0f, 1f) * durationMs).toLong() }
          scrubbing = true
          onScrubStart()
          onScrub(msAt(down.position.x))
          var pressed = true
          while (pressed) {
            val event = awaitPointerEvent()
            val change = event.changes.firstOrNull { it.id == down.id } ?: break
            pressed = change.pressed
            change.consume()
            onScrub(msAt(change.position.x))
          }
          scrubbing = false
          onScrubEnd()
        }
      }
      .testTag("player_seek_bar"),
    contentAlignment = Alignment.CenterStart,
  ) {
    Canvas(
      modifier = Modifier
        .fillMaxWidth()
        .height(thumbSize),
    ) {
      val thickness = trackHeight.toPx()
      val radius = thickness / 2f
      val centerY = size.height / 2f
      val corner = CornerRadius(radius, radius)
      drawRoundRect(
        color = Color.White.copy(alpha = 0.24f),
        topLeft = Offset(0f, centerY - radius),
        size = Size(size.width, thickness),
        cornerRadius = corner,
      )
      if (bufferedFraction > 0f) {
        drawRoundRect(
          color = Color.White.copy(alpha = 0.4f),
          topLeft = Offset(0f, centerY - radius),
          size = Size(size.width * bufferedFraction, thickness),
          cornerRadius = corner,
        )
      }
      if (fraction > 0f) {
        drawRoundRect(
          color = Color.White,
          topLeft = Offset(0f, centerY - radius),
          size = Size(size.width * fraction, thickness),
          cornerRadius = corner,
        )
      }
      val thumbRadius = thumbSize.toPx() / 2f
      val thumbX = (size.width * fraction).coerceIn(thumbRadius, size.width - thumbRadius)
      drawCircle(
        color = Color.White,
        radius = thumbRadius,
        center = Offset(thumbX, centerY),
      )
    }
  }
}

/** The speeds the player offers, as a sheet rather than a row of numbers over the video. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlayerSpeedSheet(
  current: Float,
  onPick: (Float) -> Unit,
  onDismiss: () -> Unit,
) {
  val sheetState = rememberModalBottomSheetState()
  ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
      Text(
        text = stringResource(R.string.player_speed),
        style = MaterialTheme.typography.titleMedium,
      )
      Spacer(Modifier.height(8.dp))
      PLAYER_SPEEDS.forEach { speed ->
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .clickable { onPick(speed) }
            .padding(vertical = 12.dp)
            .testTag("player_speed_${speed}"),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = formatSpeed(speed),
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.weight(1f),
          )
          if (speed == current) {
            Icon(Icons.Default.Check, contentDescription = null)
          }
        }
      }
      Spacer(Modifier.height(16.dp))
    }
  }
}

/** Audio and subtitle tracks the file carries, as the player sees them. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlayerTracksSheet(
  audioTracks: List<TrackChoice>,
  subtitleTracks: List<TrackChoice>,
  onPickAudio: (String?) -> Unit,
  onPickSubtitle: (String?) -> Unit,
  onDismiss: () -> Unit,
) {
  val sheetState = rememberModalBottomSheetState()
  ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
      Text(
        text = stringResource(R.string.player_audio_tracks),
        style = MaterialTheme.typography.titleMedium,
      )
      Spacer(Modifier.height(4.dp))
      if (audioTracks.isEmpty()) {
        Text(
          text = stringResource(R.string.player_no_tracks),
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
      audioTracks.forEach { track ->
        TrackRow(
          label = track.label,
          selected = track.selected,
          testTag = "player_audio_track_${track.id}",
          onClick = { onPickAudio(track.id) },
        )
      }
      Spacer(Modifier.height(12.dp))
      Text(
        text = stringResource(R.string.player_subtitle_tracks),
        style = MaterialTheme.typography.titleMedium,
      )
      Spacer(Modifier.height(4.dp))
      TrackRow(
        label = stringResource(R.string.player_subtitles_off),
        selected = subtitleTracks.none { it.selected },
        testTag = "player_subtitle_track_off",
        onClick = { onPickSubtitle(null) },
      )
      subtitleTracks.forEach { track ->
        TrackRow(
          label = track.label,
          selected = track.selected,
          testTag = "player_subtitle_track_${track.id}",
          onClick = { onPickSubtitle(track.id) },
        )
      }
      Spacer(Modifier.height(16.dp))
    }
  }
}

/** One selectable track: its id, what to call it, and whether it is the one playing. */
data class TrackChoice(val id: String, val label: String, val selected: Boolean)

@Composable
private fun TrackRow(
  label: String,
  selected: Boolean,
  testTag: String,
  onClick: () -> Unit,
) {
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .clickable(onClick = onClick)
      .padding(vertical = 12.dp)
      .testTag(testTag),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Text(
      text = label,
      style = MaterialTheme.typography.bodyLarge,
      modifier = Modifier.weight(1f),
    )
    if (selected) {
      Icon(Icons.Default.Check, contentDescription = null)
    }
  }
}

@Composable
private fun PlayerIconButton(
  onClick: () -> Unit,
  testTag: String,
  content: @Composable () -> Unit,
) {
  Box(
    modifier = Modifier
      .size(PlayerUi.TOUCH_TARGET_DP.dp)
      .testTag(testTag),
    contentAlignment = Alignment.Center,
  ) {
    IconButton(onClick = onClick) { content() }
  }
}

/**
 * How the picture fills the screen, plus the way back from a pinch. The modes are the reference
 * players' set: fit, zoom (crop), fill width, stretch. Picking a mode also clears the pinch, so the
 * two never stack into a picture nobody asked for.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlayerDisplaySheet(
  current: Int,
  zoom: Float,
  onPick: (Int) -> Unit,
  onResetZoom: () -> Unit,
  onDismiss: () -> Unit,
) {
  val sheetState = rememberModalBottomSheetState()
  ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
      Text(
        text = stringResource(R.string.player_display_mode),
        style = MaterialTheme.typography.titleMedium,
      )
      Spacer(Modifier.height(8.dp))
      DISPLAY_MODES.forEach { mode ->
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .clickable { onPick(mode) }
            .padding(vertical = 12.dp)
            .testTag("player_display_$mode"),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = stringResource(displayModeLabel(mode)),
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.weight(1f),
          )
          if (mode == current) {
            Icon(Icons.Default.Check, contentDescription = null)
          }
        }
      }
      if (zoom > 1.01f) {
        TextButton(onClick = onResetZoom, modifier = Modifier.testTag("player_zoom_reset")) {
          Text(stringResource(R.string.player_zoom_reset, (zoom * 100).toInt()))
        }
      }
      Spacer(Modifier.height(8.dp))
    }
  }
}

private fun displayModeLabel(mode: Int): Int = when (mode) {
  AspectRatioFrameLayout.RESIZE_MODE_ZOOM -> R.string.player_display_zoom
  AspectRatioFrameLayout.RESIZE_MODE_FIXED_WIDTH -> R.string.player_display_fill_width
  AspectRatioFrameLayout.RESIZE_MODE_FILL -> R.string.player_display_stretch
  else -> R.string.player_display_fit
}

/** Pause after a while, or when this video ends. The timer never survives leaving the player. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlayerSleepTimerSheet(
  current: PlayerSleepOption,
  onPick: (PlayerSleepOption) -> Unit,
  onDismiss: () -> Unit,
) {
  val sheetState = rememberModalBottomSheetState()
  ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
      Text(
        text = stringResource(R.string.player_sleep_timer),
        style = MaterialTheme.typography.titleMedium,
      )
      Spacer(Modifier.height(8.dp))
      PlayerSleepOption.entries.forEach { option ->
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .clickable { onPick(option) }
            .padding(vertical = 12.dp)
            .testTag("player_sleep_${option.name}"),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = sleepOptionLabel(option),
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.weight(1f),
          )
          if (option == current) {
            Icon(Icons.Default.Check, contentDescription = null)
          }
        }
      }
      Spacer(Modifier.height(8.dp))
    }
  }
}

@Composable
private fun sleepOptionLabel(option: PlayerSleepOption): String = when (option) {
  PlayerSleepOption.OFF -> stringResource(R.string.player_sleep_off)
  PlayerSleepOption.END_OF_VIDEO -> stringResource(R.string.player_sleep_end_of_video)
  else -> stringResource(R.string.player_sleep_minutes, option.minutes)
}

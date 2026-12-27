package com.loadz.ui.screens.player

import android.app.Activity
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.graphics.Color as AndroidColor
import android.provider.Settings
import android.view.ViewGroup
import androidx.annotation.OptIn
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material.icons.filled.VideoFile
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.CaptionStyleCompat
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import com.loadz.R
import com.loadz.core.findActivity
import com.loadz.ui.components.LoadersEmptyState
import com.loadz.ui.components.LoadersSpacing
import com.loadz.ui.components.LoadersTopBar
import com.loadz.ui.theme.PillShape
import kotlinx.coroutines.delay

/**
 * Plays a downloaded file inside the app from its saved location. Video and audio share one
 * screen and one set of controls; audio simply shows its artwork where the video frame would be.
 */
@Composable
fun PlayerScreen(
  viewModel: PlayerViewModel,
  taskId: String,
  onBack: () -> Unit,
  modifier: Modifier = Modifier,
  onOpenExternally: (PlayableMedia) -> Boolean = { false },
) {
  val state by viewModel.uiState.collectAsStateWithLifecycle()
  LaunchedEffect(taskId) { viewModel.load(taskId) }

  when (val current = state) {
    is PlayerUiState.Ready -> {
      var isFullscreen by rememberSaveable(current.media.uri) { mutableStateOf(false) }
      PlaybackScreen(
        media = current.media,
        isFullscreen = isFullscreen,
        onToggleFullscreen = { isFullscreen = !isFullscreen },
        onBack = onBack,
        onOpenExternally = { onOpenExternally(current.media) },
        modifier = modifier,
      )
    }

    else -> PlayerStatusScreen(
      state = current,
      onBack = onBack,
      onRetry = viewModel::reload,
      modifier = modifier,
    )
  }
}

@OptIn(UnstableApi::class)
@Composable
private fun PlaybackScreen(
  media: PlayableMedia,
  isFullscreen: Boolean,
  onToggleFullscreen: () -> Unit,
  onBack: () -> Unit,
  onOpenExternally: () -> Boolean,
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  val view = LocalView.current
  val lifecycleOwner = LocalLifecycleOwner.current
  var playbackFailed by remember(media.uri) { mutableStateOf(false) }
  var noExternalPlayer by remember(media.uri) { mutableStateOf(false) }

  var extraSubtitleUris by remember(media.uri) { mutableStateOf<List<String>>(emptyList()) }
  var subtitlesVisible by remember(media.uri) { mutableStateOf(true) }
  var orientationLocked by remember(media.uri) { mutableStateOf(false) }
  var controlsVisible by remember(media.uri) { mutableStateOf(true) }
  var interactionTick by remember(media.uri) { mutableIntStateOf(0) }
  var subtitlePickerOpen by remember(media.uri) { mutableStateOf(false) }
  var forcedOrientation by remember(media.uri) { mutableStateOf<Int?>(null) }
  var seekPreviewTarget by remember(media.uri) { mutableStateOf<Long?>(null) }
  var seekPreviewDelta by remember(media.uri) { mutableLongStateOf(0L) }
  var volumeFraction by remember(media.uri) { mutableStateOf<Float?>(null) }
  var brightnessFraction by remember(media.uri) { mutableStateOf<Float?>(null) }
  val positionStore = remember(context) { PlayerPositionStore(context) }
  val positionKey = remember(media.taskId, media.uri) { "${media.taskId}|${media.uri}" }
  var playbackSpeed by remember(media.uri) { mutableStateOf(1.0f) }
  var speedSheetOpen by remember(media.uri) { mutableStateOf(false) }
  var tracksSheetOpen by remember(media.uri) { mutableStateOf(false) }
  var tracksSnapshot by remember(media.uri) { mutableStateOf<androidx.media3.common.Tracks?>(null) }
  val pipAvailable = remember(context) {
    android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O &&
      context.packageManager.hasSystemFeature(android.content.pm.PackageManager.FEATURE_PICTURE_IN_PICTURE)
  }
  var firstFrameReady by remember(media.uri) { mutableStateOf(false) }
  var buffering by remember(media.uri) { mutableStateOf(true) }
  var resumedOnce by remember(media.uri) { mutableStateOf(false) }
  val audioManager = remember(context) {
    context.getSystemService(android.content.Context.AUDIO_SERVICE) as? android.media.AudioManager
  }
  var isPlaying by remember(media.uri) { mutableStateOf(true) }
  val noteInteraction: () -> Unit = { interactionTick++ }

  val player = remember(media.uri) {
    ExoPlayer.Builder(context).build().apply {
      setMediaItem(buildMediaItem(media.uri, media.subtitleUris))
      prepare()
      playWhenReady = true
    }
  }

  // A subtitle picked from the device is added to the same item without losing the position.
  LaunchedEffect(extraSubtitleUris) {
    if (extraSubtitleUris.isEmpty()) return@LaunchedEffect
    val position = player.currentPosition
    val wasPlaying = player.isPlaying
    player.setMediaItem(buildMediaItem(media.uri, media.subtitleUris + extraSubtitleUris))
    player.prepare()
    player.seekTo(position)
    player.playWhenReady = wasPlaying
  }

  DisposableEffect(player) {
    val listener = object : Player.Listener {
      override fun onIsPlayingChanged(playing: Boolean) {
        isPlaying = playing
        if (!playing) controlsVisible = true
      }
    }
    player.addListener(listener)
    onDispose { player.removeListener(listener) }
  }

  // Coming back to a file continues where it was left instead of starting over.
  DisposableEffect(player, positionKey) {
    val listener = object : Player.Listener {
      override fun onPlaybackStateChanged(playbackState: Int) {
        buffering = playbackState == Player.STATE_BUFFERING
        if (playbackState == Player.STATE_READY) {
          firstFrameReady = true
          buffering = false
          if (!resumedOnce) {
            resumedOnce = true
            val saved = positionStore.positionFor(positionKey)
            if (saved > 0L) player.seekTo(saved)
          }
        }
      }

      override fun onIsPlayingChanged(playing: Boolean) {
        if (playing) firstFrameReady = true
      }

      override fun onTracksChanged(tracks: androidx.media3.common.Tracks) {
        tracksSnapshot = tracks
      }
    }
    player.addListener(listener)
    onDispose {
      player.removeListener(listener)
      runCatching {
        positionStore.save(positionKey, player.currentPosition, player.duration)
      }
    }
  }

  // The controls step aside while the file plays, and come back on a tap or any interaction.
  LaunchedEffect(controlsVisible, isPlaying, interactionTick, subtitlePickerOpen, playbackFailed) {
    if (!controlsVisible || !isPlaying || subtitlePickerOpen || playbackFailed) return@LaunchedEffect
    kotlinx.coroutines.delay(CONTROLS_AUTO_HIDE_MS)
    controlsVisible = false
  }

  LaunchedEffect(subtitlesVisible) {
    player.trackSelectionParameters = player.trackSelectionParameters
      .buildUpon()
      .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, !subtitlesVisible)
      .build()
  }

  val subtitlePicker = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.OpenDocument(),
  ) { picked ->
    subtitlePickerOpen = false
    if (picked != null) {
      runCatching {
        context.contentResolver.takePersistableUriPermission(
          picked,
          Intent.FLAG_GRANT_READ_URI_PERMISSION,
        )
      }
      extraSubtitleUris = extraSubtitleUris + picked.toString()
      subtitlesVisible = true
    }
  }

  DisposableEffect(player) {
    val listener = object : Player.Listener {
      override fun onPlayerError(error: PlaybackException) {
        playbackFailed = true
      }

      override fun onPlaybackStateChanged(playbackState: Int) {
        if (playbackState == Player.STATE_READY) playbackFailed = false
      }
    }
    player.addListener(listener)
    onDispose {
      player.removeListener(listener)
      player.release()
    }
  }

  // Stop playback when the app goes to the background instead of playing on unseen. This is the
  // same rule for audio and video: there is no background service and no notification controls.
  DisposableEffect(lifecycleOwner, player) {
    val observer = LifecycleEventObserver { _, event ->
      if (event == Lifecycle.Event.ON_STOP) {
        player.pause()
        runCatching { positionStore.save(positionKey, player.currentPosition, player.duration) }
      }
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
  }

  // Fullscreen turns a video sideways; audio never rotates.
  LaunchedEffect(isFullscreen, orientationLocked, forcedOrientation) {
    val activity = context.findActivity() ?: return@LaunchedEffect
    val landscape =
      activity.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
    activity.requestedOrientation = when {
      // The rotate button turns the screen itself, not just the lock: it wins until the next press.
      forcedOrientation != null -> forcedOrientation!!
      media.isAudioOnly -> ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
      // The lock is the user's own switch: it holds the current direction in normal and in
      // fullscreen mode, whatever the device is doing.
      orientationLocked -> if (landscape) {
        ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
      } else {
        ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
      }
      !isFullscreen -> ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
      autoRotateEnabled(context) -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
      else -> ActivityInfo.SCREEN_ORIENTATION_USER_LANDSCAPE
    }
  }
  DisposableEffect(Unit) {
    onDispose {
      context.findActivity()?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
    }
  }

  // Fullscreen hides the system bars and gives the player the whole window.
  LaunchedEffect(isFullscreen) {
    val window = context.findActivity()?.window ?: return@LaunchedEffect
    val controller = WindowCompat.getInsetsController(window, view)
    if (isFullscreen) {
      controller.hide(WindowInsetsCompat.Type.systemBars())
      controller.systemBarsBehavior =
        WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
    } else {
      controller.show(WindowInsetsCompat.Type.systemBars())
    }
  }
  DisposableEffect(Unit) {
    onDispose {
      val window = context.findActivity()?.window ?: return@onDispose
      WindowCompat.getInsetsController(window, view).show(WindowInsetsCompat.Type.systemBars())
    }
  }

  Box(
    modifier = modifier
      .fillMaxSize()
      .background(Color.Black),
  ) {
    if (media.isAudioOnly) {
      AudioArtwork(media = media, modifier = Modifier.fillMaxSize())
    } else {
      VideoSurface(player = player, modifier = Modifier.fillMaxSize())
    }

    // One pointer loop decides between a tap, a double tap and a drag, so the three never fight.
    PlayerGestureLayer(
      enabled = !playbackFailed,
      onTap = {
        controlsVisible = !controlsVisible
        interactionTick++
      },
      onDoubleTap = { zone ->
        when (zone) {
          PlayerTapZone.BACK -> seekBy(player, -PlayerUi.SEEK_STEP_MS)
          PlayerTapZone.FORWARD -> seekBy(player, PlayerUi.SEEK_STEP_MS)
          PlayerTapZone.CENTER -> if (player.isPlaying) player.pause() else player.play()
        }
        interactionTick++
      },
      onSeekPreview = { delta ->
        seekPreviewDelta = delta
        seekPreviewTarget = seekTarget(player, delta)
      },
      onSeekCommit = { delta ->
        seekBy(player, delta)
        seekPreviewTarget = null
        interactionTick++
      },
      onSeekCancel = {
        seekPreviewTarget = null
      },
      onBrightnessStart = {
        val window = context.findActivity()?.window
        val current = window?.attributes?.screenBrightness ?: -1f
        if (current >= 0f) current else 0.5f
      },
      onBrightnessChange = { fraction ->
        brightnessFraction = fraction
        runCatching {
          val window = context.findActivity()?.window ?: return@runCatching
          val attributes = window.attributes
          attributes.screenBrightness = fraction.coerceIn(0.01f, 1f)
          window.attributes = attributes
        }
        interactionTick++
      },
      onVolumeStart = {
        val max = audioManager?.getStreamMaxVolume(android.media.AudioManager.STREAM_MUSIC) ?: 1
        val current = audioManager?.getStreamVolume(android.media.AudioManager.STREAM_MUSIC) ?: 0
        if (max > 0) current.toFloat() / max.toFloat() else 0f
      },
      onVolumeChange = { fraction ->
        volumeFraction = fraction
        val max = audioManager?.getStreamMaxVolume(android.media.AudioManager.STREAM_MUSIC) ?: 0
        if (max > 0) {
          val target = (fraction * max).toInt().coerceIn(0, max)
          runCatching {
            audioManager?.setStreamVolume(android.media.AudioManager.STREAM_MUSIC, target, 0)
          }
        }
        interactionTick++
      },
      onGestureStart = {
        controlsVisible = true
        volumeFraction = null
        brightnessFraction = null
      },
      modifier = Modifier.fillMaxSize(),
    )

    AnimatedVisibility(
      visible = controlsVisible,
      enter = fadeIn(),
      exit = fadeOut(),
      modifier = Modifier.fillMaxSize(),
    ) {
      PlayerControlsM3(
        player = player,
        title = media.title,
        isAudioOnly = media.isAudioOnly,
        isFullscreen = isFullscreen,
        subtitlesAvailable = (media.subtitleUris + extraSubtitleUris).isNotEmpty(),
        subtitlesVisible = subtitlesVisible,
        orientationLocked = orientationLocked,
        playbackSpeed = playbackSpeed,
        onOpenSpeed = {
          speedSheetOpen = true
          controlsVisible = true
        },
        pipAvailable = pipAvailable,
        onEnterPip = {
          val activity = context.findActivity()
          if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O && activity != null) {
            runCatching {
              activity.enterPictureInPictureMode(
                android.app.PictureInPictureParams.Builder().build(),
              )
            }
          }
        },
        onOpenTracks = {
          tracksSnapshot = player.currentTracks
          tracksSheetOpen = true
          controlsVisible = true
        },
        onBack = onBack,
        onTogglePlayPause = {
          if (player.isPlaying) player.pause() else player.play()
        },
        onRestart = {
          player.seekTo(0L)
          player.play()
        },
        onSeekBy = { delta ->
          val total = player.duration.takeIf { it > 0L }
          val target = (player.currentPosition + delta).coerceAtLeast(0L)
          player.seekTo(total?.let { target.coerceAtMost(it) } ?: target)
        },
        onToggleSubtitles = { subtitlesVisible = !subtitlesVisible },
        onPickSubtitle = {
          subtitlePickerOpen = true
          controlsVisible = true
          subtitlePicker.launch(
            arrayOf(
              "application/x-subrip",
              "text/vtt",
              "text/plain",
              "application/octet-stream",
              "*/*",
            ),
          )
        },
        onToggleOrientationLock = { orientationLocked = !orientationLocked },
        onRotate = {
          val activity = context.findActivity()
          val landscape = activity?.resources?.configuration?.orientation ==
            Configuration.ORIENTATION_LANDSCAPE
          forcedOrientation = if (landscape) {
            ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
          } else {
            ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
          }
        },
        onToggleFullscreen = onToggleFullscreen,
        onOpenExternally = { noExternalPlayer = !onOpenExternally() },
        onUserInteraction = noteInteraction,
        modifier = Modifier.fillMaxSize(),
      )
    }

    if (noExternalPlayer) {
      Surface(
        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.95f),
        shape = MaterialTheme.shapes.medium,
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
        modifier = Modifier
          .align(Alignment.TopCenter)
          .padding(LoadersSpacing.sm)
          .testTag("player_no_external_app_message"),
      ) {
        Text(
          text = stringResource(R.string.player_no_external_app),
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onErrorContainer,
          modifier = Modifier.padding(
            horizontal = LoadersSpacing.sm,
            vertical = LoadersSpacing.xs,
          ),
        )
      }
    }

    seekPreviewTarget?.let { target ->
      PlayerDragOverlay(
        label = (if (seekPreviewDelta >= 0) "+" else "-") + formatClock(kotlin.math.abs(seekPreviewDelta) / 1000L),
        value = formatClock(target / 1000L) + " / " + formatClock(player.duration.coerceAtLeast(0L) / 1000L),
        modifier = Modifier.align(Alignment.Center),
      )
    }

    volumeFraction?.let { fraction ->
      PlayerDragOverlay(
        label = stringResource(R.string.player_volume),
        value = "${(fraction * 100).toInt()}%",
        modifier = Modifier.align(Alignment.CenterEnd),
      )
    }

    brightnessFraction?.let { fraction ->
      PlayerDragOverlay(
        label = stringResource(R.string.player_brightness),
        value = "${(fraction * 100).toInt()}%",
        modifier = Modifier.align(Alignment.CenterStart),
      )
    }

    if (!firstFrameReady) {
      Box(
        modifier = Modifier
          .fillMaxSize()
          .testTag("player_loading_overlay"),
        contentAlignment = Alignment.Center,
      ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
          Text(
            text = media.title,
            style = MaterialTheme.typography.titleMedium,
            color = Color.White.copy(alpha = 0.9f),
            maxLines = 2,
            modifier = Modifier.padding(horizontal = LoadersSpacing.lg),
          )
          Spacer(Modifier.height(LoadersSpacing.md))
          CircularProgressIndicator(color = MaterialTheme.colorScheme.secondary)
        }
      }
    } else if (buffering) {
      LinearProgressIndicator(
        color = MaterialTheme.colorScheme.secondary,
        trackColor = Color.Transparent,
        modifier = Modifier
          .fillMaxWidth()
          .align(Alignment.TopCenter)
          .testTag("player_buffering_indicator"),
      )
    }

    if (tracksSheetOpen) {
      val tracks = tracksSnapshot
      PlayerTracksSheet(
        audioTracks = tracks.toChoices(androidx.media3.common.C.TRACK_TYPE_AUDIO),
        subtitleTracks = tracks.toChoices(androidx.media3.common.C.TRACK_TYPE_TEXT),
        onPickAudio = { id ->
          tracks.selectTrack(player, androidx.media3.common.C.TRACK_TYPE_AUDIO, id)
          tracksSheetOpen = false
          interactionTick++
        },
        onPickSubtitle = { id ->
          tracks.selectTrack(player, androidx.media3.common.C.TRACK_TYPE_TEXT, id)
          tracksSheetOpen = false
          interactionTick++
        },
        onDismiss = { tracksSheetOpen = false },
      )
    }

    if (speedSheetOpen) {
      PlayerSpeedSheet(
        current = playbackSpeed,
        onPick = { speed ->
          playbackSpeed = speed
          player.setPlaybackSpeed(speed)
          speedSheetOpen = false
          interactionTick++
        },
        onDismiss = { speedSheetOpen = false },
      )
    }

    if (playbackFailed) {
      PlaybackFailureOverlay(
        onBack = onBack,
        onOpenExternally = { noExternalPlayer = !onOpenExternally() },
      )
    }
  }
}

@OptIn(UnstableApi::class)
@Composable
private fun VideoSurface(
  player: Player,
  modifier: Modifier = Modifier,
) {
  AndroidView(
    factory = { ctx ->
      PlayerView(ctx).apply {
        this.player = player
        // The controls are Compose, shared with the audio screen, so PlayerView draws only.
        useController = false
        // Readable subtitles: a soft dark plate, a sensible size, and lifted above the controls.
        subtitleView?.setStyle(
          CaptionStyleCompat(
            AndroidColor.WHITE,
            AndroidColor.argb(150, 0, 0, 0),
            AndroidColor.TRANSPARENT,
            CaptionStyleCompat.EDGE_TYPE_NONE,
            AndroidColor.WHITE,
            null,
          ),
        )
        subtitleView?.setApplyEmbeddedStyles(false)
        subtitleView?.setApplyEmbeddedFontSizes(false)
        subtitleView?.setFractionalTextSize(0.055f)
        subtitleView?.setBottomPaddingFraction(0.22f)
        setBackgroundColor(android.graphics.Color.BLACK)
        layoutParams = ViewGroup.LayoutParams(
          ViewGroup.LayoutParams.MATCH_PARENT,
          ViewGroup.LayoutParams.MATCH_PARENT,
        )
      }
    },
    update = { it.player = player },
    modifier = modifier
      .background(Color.Black)
      .testTag("player_video_surface"),
  )
}

@Composable
private fun AudioArtwork(media: PlayableMedia, modifier: Modifier = Modifier) {
  Box(
    modifier = modifier
      .background(MaterialTheme.colorScheme.surfaceContainerHigh)
      .testTag("player_audio_artwork"),
    contentAlignment = Alignment.Center,
  ) {
    if (!media.thumbnailUrl.isNullOrBlank()) {
      AsyncImage(
        model = media.thumbnailUrl,
        contentDescription = media.title,
        contentScale = ContentScale.Crop,
        modifier = Modifier
          .fillMaxSize()
          .padding(LoadersSpacing.lg),
      )
    } else {
      // No artwork: a large, tidy icon instead of an empty screen.
      Icon(
        imageVector = Icons.Default.AudioFile,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.size(140.dp),
      )
    }
  }
}

@OptIn(UnstableApi::class)
@Composable
private fun PlayerControls(
  player: Player,
  isAudioOnly: Boolean,
  subtitlesAvailable: Boolean,
  subtitlesVisible: Boolean,
  onToggleSubtitles: () -> Unit,
  onPickSubtitle: () -> Unit,
  orientationLocked: Boolean,
  onToggleOrientationLock: () -> Unit,
  onOpenExternally: () -> Unit,
  onUserInteraction: () -> Unit,
  modifier: Modifier = Modifier,
) {
  var isPlaying by remember { mutableStateOf(player.isPlaying) }
  var positionMs by remember { mutableLongStateOf(0L) }
  var durationMs by remember { mutableLongStateOf(0L) }
  var isDragging by remember { mutableStateOf(false) }
  var dragPositionMs by remember { mutableLongStateOf(0L) }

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

  Surface(
    color = MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.92f),
    shape = MaterialTheme.shapes.large,
    tonalElevation = 0.dp,
    shadowElevation = 0.dp,
    modifier = modifier.testTag("player_controls"),
  ) {
    Column(
      modifier = Modifier.padding(horizontal = LoadersSpacing.sm, vertical = LoadersSpacing.xs),
      verticalArrangement = Arrangement.spacedBy(LoadersSpacing.xxs),
    ) {
      Slider(
        value = shownPosition.coerceIn(0L, seekMax.toLong()).toFloat(),
        onValueChange = { value ->
          isDragging = true
          dragPositionMs = value.toLong()
          onUserInteraction()
        },
        onValueChangeFinished = {
          onUserInteraction()
          player.seekTo(dragPositionMs)
          positionMs = dragPositionMs
          isDragging = false
        },
        valueRange = 0f..seekMax,
        colors = SliderDefaults.colors(
          thumbColor = MaterialTheme.colorScheme.secondary,
          activeTrackColor = MaterialTheme.colorScheme.secondary,
          inactiveTrackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
        ),
        modifier = Modifier
          .fillMaxWidth()
          .testTag("player_seek_bar"),
      )

      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(LoadersSpacing.xxs),
      ) {
        Text(
          text = formatClock(shownPosition / 1000L),
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.testTag("player_position_text"),
        )

        Row(
          modifier = Modifier.weight(1f),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.Center,
        ) {
          IconButton(
            onClick = {
              onUserInteraction()
              player.seekTo((player.currentPosition - SKIP_MS).coerceAtLeast(0L))
            },
            modifier = Modifier.testTag("player_rewind_button"),
          ) {
            Icon(
              imageVector = Icons.Default.Replay10,
              contentDescription = stringResource(R.string.player_rewind),
            )
          }
          IconButton(
            onClick = {
              onUserInteraction()
              if (player.isPlaying) player.pause() else player.play()
            },
            modifier = Modifier
              .size(56.dp)
              .testTag("player_play_pause_button"),
          ) {
            Icon(
              imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
              contentDescription = stringResource(
                if (isPlaying) R.string.player_pause else R.string.player_play,
              ),
              tint = MaterialTheme.colorScheme.secondary,
              modifier = Modifier.size(36.dp),
            )
          }
          IconButton(
            onClick = {
              onUserInteraction()
              val limit = if (durationMs > 0L) durationMs else Long.MAX_VALUE
              player.seekTo((player.currentPosition + SKIP_MS).coerceAtMost(limit))
            },
            modifier = Modifier.testTag("player_forward_button"),
          ) {
            Icon(
              imageVector = Icons.Default.Forward10,
              contentDescription = stringResource(R.string.player_forward),
            )
          }
        }

        Text(
          text = formatClock(durationMs / 1000L),
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.testTag("player_duration_text"),
        )

        // Opens the same file in another player. Kept at the end of the row so the play button
        // stays the centre of the controls.
        IconButton(
          onClick = onOpenExternally,
          modifier = Modifier
            .size(40.dp)
            .testTag("player_controls_open_external_button"),
        ) {
          Icon(
            imageVector = Icons.AutoMirrored.Filled.OpenInNew,
            contentDescription = stringResource(R.string.action_open_external),
            modifier = Modifier.size(20.dp),
          )
        }
      }

      if (!isAudioOnly) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(LoadersSpacing.xxs),
        ) {
          IconButton(
            onClick = onToggleSubtitles,
            enabled = subtitlesAvailable,
            modifier = Modifier
              .size(40.dp)
              .testTag("player_subtitle_toggle_button"),
          ) {
            Icon(
              imageVector = Icons.Default.Subtitles,
              contentDescription = stringResource(
                if (subtitlesVisible) R.string.player_hide_subtitles else R.string.player_show_subtitles,
              ),
              tint = if (subtitlesVisible && subtitlesAvailable) {
                MaterialTheme.colorScheme.secondary
              } else {
                MaterialTheme.colorScheme.onSurfaceVariant
              },
              modifier = Modifier.size(20.dp),
            )
          }
          IconButton(
            onClick = onPickSubtitle,
            modifier = Modifier
              .size(40.dp)
              .testTag("player_pick_subtitle_button"),
          ) {
            Icon(
              imageVector = Icons.Default.Subtitles,
              contentDescription = stringResource(R.string.player_pick_subtitle),
              tint = MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.size(20.dp),
            )
          }
          IconButton(
            onClick = onToggleOrientationLock,
            modifier = Modifier
              .size(40.dp)
              .testTag("player_orientation_lock_button"),
          ) {
            Icon(
              imageVector = if (orientationLocked) Icons.Default.Lock else Icons.Default.LockOpen,
              contentDescription = stringResource(
                if (orientationLocked) {
                  R.string.player_unlock_rotation
                } else {
                  R.string.player_lock_rotation
                },
              ),
              tint = MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.size(20.dp),
            )
          }
        }
      }

      if (isAudioOnly) {
        Text(
          text = stringResource(R.string.player_audio_only_note),
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = LoadersSpacing.xxs),
          textAlign = TextAlign.Center,
        )
      }
    }
  }
}

@Composable
private fun PlaybackFailureOverlay(
  onBack: () -> Unit,
  onOpenExternally: () -> Unit,
) {
  Surface(
    color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.96f),
    modifier = Modifier
      .fillMaxSize()
      .testTag("player_error_overlay"),
  ) {
    Column(
      modifier = Modifier
        .fillMaxSize()
        .padding(LoadersSpacing.lg),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.Center,
    ) {
      Icon(
        imageVector = Icons.Default.ErrorOutline,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.error,
        modifier = Modifier.size(40.dp),
      )
      Text(
        text = stringResource(R.string.player_error_title),
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.onSurface,
        textAlign = TextAlign.Center,
        modifier = Modifier.padding(top = LoadersSpacing.sm),
      )
      Text(
        text = stringResource(R.string.player_error_body),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
        modifier = Modifier.padding(top = LoadersSpacing.xxs),
      )
      Column(
        modifier = Modifier.padding(top = LoadersSpacing.md),
        verticalArrangement = Arrangement.spacedBy(LoadersSpacing.xs),
      ) {
        FilledTonalButton(
          onClick = onOpenExternally,
          shape = PillShape,
          modifier = Modifier.testTag("player_error_open_external_button"),
        ) {
          Icon(
            imageVector = Icons.AutoMirrored.Filled.OpenInNew,
            contentDescription = null,
            modifier = Modifier.size(18.dp),
          )
          Text(
            text = stringResource(R.string.action_open_external),
            modifier = Modifier.padding(start = LoadersSpacing.xxs),
          )
        }
        FilledTonalButton(
          onClick = onBack,
          shape = PillShape,
          modifier = Modifier.testTag("player_error_back_button"),
        ) {
          Text(stringResource(R.string.player_back))
        }
      }
    }
  }
}

@Composable
private fun PlayerStatusScreen(
  state: PlayerUiState,
  onBack: () -> Unit,
  onRetry: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Scaffold(
    modifier = modifier.fillMaxSize(),
    containerColor = MaterialTheme.colorScheme.background,
    topBar = {
      LoadersTopBar(
        title = stringResource(R.string.player_title),
        onNavigateBack = onBack,
      )
    },
  ) { innerPadding ->
    Box(
      modifier = Modifier
        .fillMaxSize()
        .padding(innerPadding)
        .padding(LoadersSpacing.md),
      contentAlignment = Alignment.Center,
    ) {
      when (state) {
        is PlayerUiState.Loading -> CircularProgressIndicator(
          color = MaterialTheme.colorScheme.secondary,
          modifier = Modifier.testTag("player_loading"),
        )

        is PlayerUiState.Missing -> LoadersEmptyState(
          icon = Icons.Default.VideoFile,
          title = stringResource(R.string.player_missing_title),
          body = stringResource(R.string.player_missing_body),
          actionLabel = stringResource(R.string.player_retry),
          onAction = onRetry,
          modifier = Modifier.testTag("player_missing_state"),
        )

        is PlayerUiState.NotFound -> LoadersEmptyState(
          icon = Icons.Default.PlayArrow,
          title = stringResource(R.string.player_not_found_title),
          body = stringResource(R.string.player_not_found_body),
          actionLabel = stringResource(R.string.player_back),
          onAction = onBack,
          modifier = Modifier.testTag("player_not_found_state"),
        )

        is PlayerUiState.Ready -> Unit
      }
    }
  }
}

private const val SKIP_MS = 10_000L

/** How long the controls stay up with nothing happening. */
private const val CONTROLS_AUTO_HIDE_MS = 3_500L

/** A clock label that shows 0:00 at the start instead of an empty string. */
/** The tracks of one type, labelled the way the file labels them. */
private fun androidx.media3.common.Tracks?.toChoices(type: Int): List<TrackChoice> {
  if (this == null) return emptyList()
  val choices = mutableListOf<TrackChoice>()
  for (group in groups) {
    if (group.type != type) continue
    for (index in 0 until group.length) {
      val format = group.getTrackFormat(index)
      val label = format.label
        ?: format.language
        ?: format.id
        ?: "Track ${index + 1}"
      choices += TrackChoice(
        id = "${group.mediaTrackGroup.id}:$index",
        label = label,
        selected = group.isTrackSelected(index),
      )
    }
  }
  return choices
}

/** Turns one track type on or off: null means off for subtitles and the default for audio. */
private fun androidx.media3.common.Tracks?.selectTrack(
  player: Player,
  type: Int,
  id: String?,
) {
  val builder = player.trackSelectionParameters.buildUpon()
  if (id == null) {
    if (type == androidx.media3.common.C.TRACK_TYPE_TEXT) {
      builder.setTrackTypeDisabled(type, true)
    } else {
      builder.setTrackTypeDisabled(type, false)
    }
    player.trackSelectionParameters = builder.build()
    return
  }
  if (this == null) return
  for (group in groups) {
    if (group.type != type) continue
    for (index in 0 until group.length) {
      if ("${group.mediaTrackGroup.id}:$index" != id) continue
      builder.setTrackTypeDisabled(type, false)
      builder.setOverrideForType(
        androidx.media3.common.TrackSelectionOverride(group.mediaTrackGroup, index),
      )
      player.trackSelectionParameters = builder.build()
      return
    }
  }
}

/** Moves the player by [deltaMs], kept inside the file. */
private fun seekBy(player: Player, deltaMs: Long) {
  val total = player.duration.takeIf { it > 0L }
  val target = (player.currentPosition + deltaMs).coerceAtLeast(0L)
  player.seekTo(total?.let { target.coerceAtMost(it) } ?: target)
}

/** Where a drag would land, for the preview the user sees while dragging. */
private fun seekTarget(player: Player, deltaMs: Long): Long {
  val total = player.duration.takeIf { it > 0L } ?: Long.MAX_VALUE
  return (player.currentPosition + deltaMs).coerceIn(0L, total)
}

/** The capsule a drag shows: what the gesture is doing and where it would land. */
@Composable
private fun PlayerDragOverlay(label: String, value: String, modifier: Modifier = Modifier) {
  Surface(
    shape = RoundedCornerShape(16.dp),
    color = Color.Black.copy(alpha = 0.6f),
    modifier = modifier.padding(LoadersSpacing.md),
  ) {
    Column(
      modifier = Modifier.padding(horizontal = LoadersSpacing.md, vertical = LoadersSpacing.xs),
      horizontalAlignment = Alignment.CenterHorizontally,
    ) {
      Text(
        text = label,
        color = Color.White,
        style = MaterialTheme.typography.titleMedium,
      )
      Text(
        text = value,
        color = Color.White.copy(alpha = 0.85f),
        style = MaterialTheme.typography.labelLarge,
      )
    }
  }
}

internal fun formatClock(totalSeconds: Long): String {
  val safe = totalSeconds.coerceAtLeast(0L)
  val hours = safe / 3600
  val minutes = (safe % 3600) / 60
  val seconds = safe % 60
  return if (hours > 0) {
    String.format(java.util.Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
  } else {
    String.format(java.util.Locale.US, "%d:%02d", minutes, seconds)
  }
}

private fun autoRotateEnabled(context: android.content.Context): Boolean = runCatching {
  Settings.System.getInt(context.contentResolver, Settings.System.ACCELEROMETER_ROTATION, 1) == 1
}.getOrDefault(true)

private fun subtitleMimeType(uri: String): String? = when (uri.substringAfterLast('.', "").lowercase()) {
  "srt" -> MimeTypes.APPLICATION_SUBRIP
  "vtt" -> MimeTypes.TEXT_VTT
  "ass", "ssa" -> MimeTypes.TEXT_SSA
  else -> null
}

/** One media item that already carries every subtitle file found next to it. */
private fun buildMediaItem(mediaUri: String, subtitleUris: List<String>): MediaItem {
  val configurations = subtitleUris.distinct().mapNotNull { uri ->
    val mime = subtitleMimeType(uri) ?: return@mapNotNull null
    MediaItem.SubtitleConfiguration.Builder(android.net.Uri.parse(uri))
      .setMimeType(mime)
      .setSelectionFlags(C.SELECTION_FLAG_DEFAULT)
      .build()
  }
  return MediaItem.Builder()
    .setUri(mediaUri)
    .setSubtitleConfigurations(configurations)
    .build()
}

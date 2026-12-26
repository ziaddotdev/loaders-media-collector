package com.loadz.ui.screens.player

import android.app.Activity
import android.view.ViewGroup
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.VideoFile
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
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
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import com.loadz.R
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

  val player = remember(media.uri) {
    ExoPlayer.Builder(context).build().apply {
      setMediaItem(MediaItem.fromUri(media.uri))
      prepare()
      playWhenReady = true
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
      if (event == Lifecycle.Event.ON_STOP) player.pause()
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
  }

  // Fullscreen hides the system bars and gives the player the whole window.
  LaunchedEffect(isFullscreen) {
    val window = (context as? Activity)?.window ?: return@LaunchedEffect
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
      val window = (context as? Activity)?.window ?: return@onDispose
      WindowCompat.getInsetsController(window, view).show(WindowInsetsCompat.Type.systemBars())
    }
  }

  Scaffold(
    modifier = modifier.fillMaxSize(),
    containerColor = Color.Black,
    topBar = {
      if (!isFullscreen) {
        LoadersTopBar(
          title = media.title,
          onNavigateBack = onBack,
          actions = {
            IconButton(
              onClick = onToggleFullscreen,
              modifier = Modifier.testTag("player_fullscreen_button"),
            ) {
              Icon(
                imageVector = Icons.Default.Fullscreen,
                contentDescription = stringResource(R.string.player_fullscreen),
              )
            }
            IconButton(
              onClick = { noExternalPlayer = !onOpenExternally() },
              modifier = Modifier.testTag("player_open_external_button"),
            ) {
              Icon(
                imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                contentDescription = stringResource(R.string.action_open_external),
              )
            }
          },
        )
      }
    },
  ) { innerPadding ->
    val contentPadding = if (isFullscreen) PaddingValues(0.dp) else innerPadding
    Box(
      modifier = Modifier
        .fillMaxSize()
        .padding(contentPadding)
        .background(Color.Black),
    ) {
      if (media.isAudioOnly) {
        AudioArtwork(media = media, modifier = Modifier.fillMaxSize())
      } else {
        VideoSurface(player = player, modifier = Modifier.fillMaxSize())
      }

      PlayerControls(
        player = player,
        isAudioOnly = media.isAudioOnly,
        onOpenExternally = { noExternalPlayer = !onOpenExternally() },
        modifier = Modifier
          .align(Alignment.BottomCenter)
          .fillMaxWidth()
          .padding(LoadersSpacing.sm),
      )

      if (isFullscreen) {
        IconButton(
          onClick = onToggleFullscreen,
          modifier = Modifier
            .align(Alignment.TopEnd)
            .padding(LoadersSpacing.sm)
            .testTag("player_exit_fullscreen_button"),
        ) {
          Icon(
            imageVector = Icons.Default.FullscreenExit,
            contentDescription = stringResource(R.string.player_exit_fullscreen),
            tint = Color.White,
          )
        }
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

      if (playbackFailed) {
        PlaybackFailureOverlay(
          onBack = onBack,
          onOpenExternally = { noExternalPlayer = !onOpenExternally() },
        )
      }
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
  onOpenExternally: () -> Unit,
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
        },
        onValueChangeFinished = {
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
            onClick = { player.seekTo((player.currentPosition - SKIP_MS).coerceAtLeast(0L)) },
            modifier = Modifier.testTag("player_rewind_button"),
          ) {
            Icon(
              imageVector = Icons.Default.Replay10,
              contentDescription = stringResource(R.string.player_rewind),
            )
          }
          IconButton(
            onClick = {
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

/** A clock label that shows 0:00 at the start instead of an empty string. */
private fun formatClock(totalSeconds: Long): String {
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

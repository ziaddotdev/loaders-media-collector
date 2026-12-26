package com.loadz.ui.screens.player

import android.app.Activity
import android.view.ViewGroup
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.VideoFile
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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

/**
 * Plays a downloaded file inside the app from its saved location, so watching something never
 * leaves LOADERS. Video fills the screen area with the full set of controls; an audio-only
 * download plays as audio with artwork and the same controls.
 */
@Composable
fun PlayerScreen(
  viewModel: PlayerViewModel,
  taskId: String,
  onBack: () -> Unit,
  modifier: Modifier = Modifier,
  onOpenExternally: (PlayableMedia) -> Unit = {},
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
  onOpenExternally: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  val view = LocalView.current
  val lifecycleOwner = LocalLifecycleOwner.current
  var playbackFailed by remember(media.uri) { mutableStateOf(false) }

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

  // Stop playback when the app goes to the background instead of playing on unseen.
  DisposableEffect(lifecycleOwner, player) {
    val observer = LifecycleEventObserver { _, event ->
      if (event == Lifecycle.Event.ON_STOP) player.pause()
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
  }

  // Fullscreen hides the system bars and gives the video the whole window.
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
    containerColor = if (isFullscreen) Color.Black else MaterialTheme.colorScheme.background,
    topBar = {
      if (!isFullscreen) {
        LoadersTopBar(
          title = media.title,
          onNavigateBack = onBack,
          actions = {
            if (!media.isAudioOnly) {
              IconButton(
                onClick = onToggleFullscreen,
                modifier = Modifier.testTag("player_fullscreen_button"),
              ) {
                Icon(
                  imageVector = Icons.Default.Fullscreen,
                  contentDescription = stringResource(R.string.player_fullscreen),
                )
              }
            }
            IconButton(
              onClick = onOpenExternally,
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
        .padding(contentPadding),
    ) {
      if (media.isAudioOnly) {
        AudioOnlyBody(
          media = media,
          player = player,
          modifier = Modifier.fillMaxSize(),
        )
      } else {
        VideoBody(
          player = player,
          modifier = Modifier.fillMaxSize(),
        )
      }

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

      if (playbackFailed) {
        PlaybackFailureOverlay(onBack = onBack, onOpenExternally = onOpenExternally)
      }
    }
  }
}

@OptIn(UnstableApi::class)
@Composable
private fun VideoBody(
  player: Player,
  modifier: Modifier = Modifier,
) {
  AndroidView(
    factory = { ctx ->
      PlayerView(ctx).apply {
        this.player = player
        useController = true
        setShowBuffering(PlayerView.SHOW_BUFFERING_WHEN_PLAYING)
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

@OptIn(UnstableApi::class)
@Composable
private fun AudioOnlyBody(
  media: PlayableMedia,
  player: Player,
  modifier: Modifier = Modifier,
) {
  Column(modifier = modifier) {
    Box(
      modifier = Modifier
        .weight(1f)
        .fillMaxWidth()
        .padding(LoadersSpacing.lg),
      contentAlignment = Alignment.Center,
    ) {
      Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(LoadersSpacing.md),
      ) {
        if (!media.thumbnailUrl.isNullOrBlank()) {
          AsyncImage(
            model = media.thumbnailUrl,
            contentDescription = media.title,
            contentScale = ContentScale.Crop,
            modifier = Modifier
              .size(220.dp)
              .background(
                MaterialTheme.colorScheme.surfaceContainerHigh,
                MaterialTheme.shapes.large,
              )
              .testTag("player_audio_artwork"),
          )
        } else {
          Icon(
            imageVector = Icons.Default.AudioFile,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(96.dp),
          )
        }
        Text(
          text = media.title,
          style = MaterialTheme.typography.titleMedium,
          fontWeight = FontWeight.Bold,
          color = MaterialTheme.colorScheme.onSurface,
          textAlign = TextAlign.Center,
          maxLines = 3,
          overflow = TextOverflow.Ellipsis,
        )
      }
    }

    AndroidView(
      factory = { ctx ->
        PlayerView(ctx).apply {
          this.player = player
          useController = true
          // Audio has no video frame to tap, so the controls stay put.
          setControllerShowTimeoutMs(0)
          setControllerHideOnTouch(false)
          setShowBuffering(PlayerView.SHOW_BUFFERING_WHEN_PLAYING)
          layoutParams = ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
          )
        }
      },
      update = { it.player = player },
      modifier = Modifier
        .fillMaxWidth()
        .height(120.dp)
        .testTag("player_audio_controls"),
    )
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

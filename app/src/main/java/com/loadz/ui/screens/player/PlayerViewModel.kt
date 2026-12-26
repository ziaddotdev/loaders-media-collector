package com.loadz.ui.screens.player

import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.lifecycle.ViewModel
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.loadz.data.repository.DownloadRepository
import com.loadz.download.DownloadQueueManager
import com.loadz.domain.model.DownloadTaskRecord
import com.loadz.media.MediaStoreSaver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** One downloaded item resolved to something the player can open. */
data class PlayableMedia(
  val taskId: String,
  val uri: String,
  val title: String,
  val container: String,
  val isAudioOnly: Boolean,
  val thumbnailUrl: String?,
  /** Subtitle files found next to the media, ready for the player to load on its own. */
  val subtitleUris: List<String> = emptyList(),
)

sealed interface PlayerUiState {
  data object Loading : PlayerUiState
  data class Ready(val media: PlayableMedia) : PlayerUiState

  /** The download record exists but its file is gone from the device. */
  data object Missing : PlayerUiState

  /** The download record itself is gone. */
  data object NotFound : PlayerUiState
}

/**
 * Resolves a completed download to a playable local URI. The player never streams from the
 * source URL: it only opens the file the app already saved.
 */
class PlayerViewModel(
  private val appContext: android.content.Context,
  private val downloadRepository: DownloadRepository,
  private val queueManager: DownloadQueueManager,
  private val mediaStoreSaver: MediaStoreSaver,
) : ViewModel() {

  private val state = MutableStateFlow<PlayerUiState>(PlayerUiState.Loading)
  val uiState: StateFlow<PlayerUiState> = state.asStateFlow()

  private var loadedTaskId: String? = null

  fun load(taskId: String) {
    if (loadedTaskId == taskId && state.value is PlayerUiState.Ready) return
    loadedTaskId = taskId
    viewModelScope.launch {
      state.value = PlayerUiState.Loading
      val task = downloadRepository.getTask(taskId)
      if (task == null) {
        state.value = PlayerUiState.NotFound
        return@launch
      }
      val uri = queueManager.getPlayableUriString(task)
      val fileIsThere = uri != null && withContext(Dispatchers.IO) { mediaStoreSaver.exists(uri) }
      state.value = if (fileIsThere && uri != null) {
        PlayerUiState.Ready(
          PlayableMedia(
            taskId = task.id,
            uri = uri,
            title = task.title,
            container = task.container,
            isAudioOnly = task.isAudioOnly,
            thumbnailUrl = task.thumbnailUrl,
            subtitleUris = if (task.isAudioOnly) emptyList() else findSidecarSubtitles(task, uri),
          ),
        )
      } else {
        PlayerUiState.Missing
      }
    }
  }

  /**
   * Subtitle files that sit next to the video with the same base name, plus the sidecar the
   * download recorded. Media3 reads SRT, VTT and SSA/ASS itself, so nothing is parsed here.
   */
  private suspend fun findSidecarSubtitles(task: DownloadTaskRecord, mediaUri: String): List<String> =
    withContext(Dispatchers.IO) {
      val found = LinkedHashSet<String>()
      task.subtitleSidecarUri
        ?.takeIf { it.isNotBlank() && mediaStoreSaver.exists(it) }
        ?.let { found += it }

      val baseName = task.outputFileName.substringBeforeLast('.').ifBlank {
        Uri.parse(mediaUri).lastPathSegment?.substringBeforeLast('.') ?: task.title
      }
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && baseName.isNotBlank()) {
        runCatching {
          val relativePath = queryRelativePath(mediaUri)
          val projection = arrayOf(MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DISPLAY_NAME)
          val selection = if (relativePath != null) {
            "${MediaStore.MediaColumns.RELATIVE_PATH}=?"
          } else {
            null
          }
          val args = if (relativePath != null) arrayOf(relativePath) else null
          appContext.contentResolver.query(
            MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL),
            projection,
            selection,
            args,
            null,
          )?.use { cursor ->
            val nameIndex = cursor.getColumnIndex(MediaStore.MediaColumns.DISPLAY_NAME)
            val idIndex = cursor.getColumnIndex(MediaStore.MediaColumns._ID)
            while (cursor.moveToNext() && found.size < MAX_SIDECAR_SUBTITLES) {
              val name = cursor.getString(nameIndex) ?: continue
              if (!name.startsWith("$baseName.", ignoreCase = true)) continue
              if (!SUBTITLE_EXTENSIONS.any { name.endsWith(it, ignoreCase = true) }) continue
              val id = cursor.getLong(idIndex)
              found += Uri.withAppendedPath(MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL), id.toString()).toString()
            }
          }
        }
      }
      found.toList()
    }

  private fun queryRelativePath(mediaUri: String): String? = runCatching {
    appContext.contentResolver.query(
      Uri.parse(mediaUri),
      arrayOf(MediaStore.MediaColumns.RELATIVE_PATH),
      null,
      null,
      null,
    )?.use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }
  }.getOrNull()

  fun reload() {
    loadedTaskId?.let { load(it) }
  }

  class Factory(
    private val appContext: android.content.Context,
    private val downloadRepository: DownloadRepository,
    private val queueManager: DownloadQueueManager,
    private val mediaStoreSaver: MediaStoreSaver,
  ) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
      return PlayerViewModel(appContext, downloadRepository, queueManager, mediaStoreSaver) as T
    }
  }
}

private val SUBTITLE_EXTENSIONS = listOf(".srt", ".vtt", ".ass", ".ssa")
private const val MAX_SIDECAR_SUBTITLES = 8

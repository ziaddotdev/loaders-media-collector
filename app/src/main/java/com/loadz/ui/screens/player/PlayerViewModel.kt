package com.loadz.ui.screens.player

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.loadz.data.repository.DownloadRepository
import com.loadz.download.DownloadQueueManager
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
          ),
        )
      } else {
        PlayerUiState.Missing
      }
    }
  }

  fun reload() {
    loadedTaskId?.let { load(it) }
  }

  class Factory(
    private val downloadRepository: DownloadRepository,
    private val queueManager: DownloadQueueManager,
    private val mediaStoreSaver: MediaStoreSaver,
  ) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
      return PlayerViewModel(downloadRepository, queueManager, mediaStoreSaver) as T
    }
  }
}

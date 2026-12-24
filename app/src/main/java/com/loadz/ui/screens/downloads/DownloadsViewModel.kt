package com.loadz.ui.screens.downloads

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.loadz.R
import com.loadz.domain.model.DownloadStatus
import com.loadz.domain.model.DownloadTaskRecord
import com.loadz.domain.model.PlaylistProgressSummary
import com.loadz.domain.format.PlaylistAndSubtitleRules
import com.loadz.download.DownloadQueueManager
import com.loadz.media.MediaStoreSaver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class DownloadFilter {
  ALL,
  ACTIVE,
  COMPLETED,
  FAILED,
}

enum class DownloadSort {
  NEWEST,
  OLDEST,
  NAME,
  SIZE,
}

data class DownloadsUiState(
  val filter: DownloadFilter = DownloadFilter.ALL,
  val searchQuery: String = "",
  val sort: DownloadSort = DownloadSort.NEWEST,
  val tasks: List<DownloadTaskRecord> = emptyList(),
  val playlistSummaries: List<PlaylistProgressSummary> = emptyList(),
  val totalTaskCount: Int = 0,
  val totalCompletedCount: Int = 0,
  val filterMatchCountBeforeSearch: Int = 0,
  val stagedLocalTaskIds: Set<String> = emptySet(),
  val missingFileIds: Set<String> = emptySet(),
  val savedLocations: Map<String, String> = emptyMap(),
  val isPreparingShare: Boolean = false,
  val actionMessage: String? = null,
)

class DownloadsViewModel(
  private val queueManager: DownloadQueueManager,
  private val appContext: Context? = null,
  private val mediaStoreSaver: MediaStoreSaver? = null,
) : ViewModel() {

  private val filterState = MutableStateFlow(DownloadFilter.ALL)
  private val searchQueryState = MutableStateFlow("")
  private val sortState = MutableStateFlow(DownloadSort.NEWEST)
  private val missingIdsState = MutableStateFlow<Set<String>>(emptySet())
  private val stagedIdsState = MutableStateFlow<Set<String>>(emptySet())
  private val savedLocationsState = MutableStateFlow<Map<String, String>>(emptyMap())
  private val screenVisibleState = MutableStateFlow(false)
  private val isPreparingShareState = MutableStateFlow(false)
  private val actionMessageState = MutableStateFlow<String?>(null)

  /** Completed tasks whose files were last checked, so an unchanged list is not checked again. */
  private var lastAvailabilityKey: Set<String>? = null

  private data class FileAvailability(
    val missingIds: Set<String>,
    val stagedIds: Set<String>,
    val savedLocations: Map<String, String>,
  )

  private data class AvailabilitySnapshot(
    val missingIds: Set<String>,
    val stagedIds: Set<String>,
    val savedLocations: Map<String, String>,
  )

  private val fileAvailabilityFlow = combine(
    missingIdsState,
    stagedIdsState,
    savedLocationsState,
  ) { missingIds, stagedIds, savedLocations ->
    FileAvailability(
      missingIds = missingIds,
      stagedIds = stagedIds,
      savedLocations = savedLocations,
    )
  }

  private val controlsFlow = combine(
    filterState,
    searchQueryState,
    sortState,
    fileAvailabilityFlow,
  ) { filter, query, sort, files ->
    DownloadsControls(
      filter = filter,
      searchQuery = query,
      sort = sort,
      missingIds = files.missingIds,
      stagedIds = files.stagedIds,
      savedLocations = files.savedLocations,
    )
  }

  val uiState: StateFlow<DownloadsUiState> = combine(
    controlsFlow,
    isPreparingShareState,
    actionMessageState,
    queueManager.tasksFlow,
  ) { controls, preparingShare, message, allTasks ->
    val filterMatched = when (controls.filter) {
      DownloadFilter.ALL -> allTasks
      DownloadFilter.ACTIVE -> allTasks.filter {
        it.status.isActiveWork || it.status == DownloadStatus.PAUSED
      }
      DownloadFilter.COMPLETED -> allTasks.filter { it.status == DownloadStatus.COMPLETED }
      DownloadFilter.FAILED -> allTasks.filter {
        it.status == DownloadStatus.FAILED ||
          it.status == DownloadStatus.CANCELLED ||
          it.status == DownloadStatus.RESUME_UNSUPPORTED
      }
    }

    val query = controls.searchQuery
    val searchFiltered = if (query.isBlank()) {
      filterMatched
    } else {
      val q = query.trim().lowercase()
      filterMatched.filter {
        it.title.lowercase().contains(q) ||
          it.outputFileName.lowercase().contains(q) ||
          it.extractorKey.lowercase().contains(q) ||
          it.container.lowercase().contains(q) ||
          it.qualityLabel.lowercase().contains(q)
      }
    }

    val sorted = when (controls.sort) {
      DownloadSort.NEWEST -> searchFiltered.sortedByDescending { it.updatedAt }
      DownloadSort.OLDEST -> searchFiltered.sortedBy { it.updatedAt }
      DownloadSort.NAME -> searchFiltered.sortedBy { it.title.lowercase() }
      DownloadSort.SIZE -> searchFiltered.sortedByDescending { it.estimatedTotalBytes ?: it.downloadedBytes }
    }

    val completedTasks = allTasks.filter { it.status == DownloadStatus.COMPLETED }
    val completedIds = completedTasks.map { it.id }.toSet()

    val playlistSummaries = PlaylistAndSubtitleRules.computePlaylistSummaries(allTasks)

    DownloadsUiState(
      filter = controls.filter,
      searchQuery = query,
      sort = controls.sort,
      tasks = sorted,
      playlistSummaries = playlistSummaries,
      totalTaskCount = allTasks.size,
      totalCompletedCount = completedTasks.size,
      filterMatchCountBeforeSearch = filterMatched.size,
      stagedLocalTaskIds = controls.stagedIds.intersect(completedIds),
      missingFileIds = controls.missingIds.intersect(completedIds),
      savedLocations = controls.savedLocations,
      isPreparingShare = preparingShare,
      actionMessage = message,
    )
  }.stateIn(
    scope = viewModelScope,
    started = SharingStarted.WhileSubscribed(5000),
    initialValue = DownloadsUiState(),
  )

  init {
    // Checking availability opens a ContentResolver handle per completed download, so it runs only
    // while the screen is visible and only when the completed set actually changed. It used to
    // run on every task emission, including every progress tick of a running download.
    viewModelScope.launch {
      screenVisibleState.collectLatest { visible ->
        if (!visible) return@collectLatest
        queueManager.tasksFlow.collect { tasks -> refreshAvailabilityFor(tasks) }
      }
    }
  }

  fun setScreenVisible(visible: Boolean) {
    screenVisibleState.value = visible
  }

  fun setFilter(filter: DownloadFilter) {
    filterState.value = filter
  }

  fun setSearchQuery(query: String) {
    searchQueryState.value = query
  }

  fun setSort(sort: DownloadSort) {
    sortState.value = sort
  }

  fun refreshAvailability() {
    viewModelScope.launch {
      val tasks = queueManager.tasksFlow.first()
      refreshAvailabilityFor(tasks, force = true)
    }
  }

  private suspend fun refreshAvailabilityFor(
    allTasks: List<DownloadTaskRecord>,
    force: Boolean = false,
  ) {
    val completed = allTasks.filter { it.status == DownloadStatus.COMPLETED }
    val key = completed.map { "${it.id}|${it.finalUri.orEmpty()}" }.toSet()
    if (!force && key == lastAvailabilityKey) return
    lastAvailabilityKey = key

    val snapshot = withContext(Dispatchers.IO) {
      val missingIds = LinkedHashSet<String>()
      val stagedIds = LinkedHashSet<String>()
      val locations = LinkedHashMap<String, String>()
      for (task in completed) {
        val uri = task.finalUri
        if (!uri.isNullOrBlank()) {
          if (mediaStoreSaver != null && !mediaStoreSaver.exists(uri)) {
            missingIds.add(task.id)
          } else {
            mediaStoreSaver?.describeSavedLocation(uri)?.let { locations[task.id] = it }
          }
        } else if (queueManager.findStagedMediaFile(task) != null) {
          stagedIds.add(task.id)
        } else {
          missingIds.add(task.id)
        }
      }
      AvailabilitySnapshot(
        missingIds = missingIds,
        stagedIds = stagedIds,
        savedLocations = locations,
      )
    }
    missingIdsState.value = snapshot.missingIds
    stagedIdsState.value = snapshot.stagedIds
    savedLocationsState.value = snapshot.savedLocations
  }

  fun cleanMissingEntries() {
    viewModelScope.launch {
      val missing = missingIdsState.value
      if (missing.isEmpty()) return@launch
      var removed = 0
      for (id in missing) {
        queueManager.deleteTask(id, deleteSavedFile = false)
        removed++
      }
      missingIdsState.value = emptySet()
      actionMessageState.value = appContext?.getString(R.string.library_cleaned_missing_msg, removed)
    }
  }

  fun pause(taskId: String) = queueManager.pause(taskId)
  fun resume(taskId: String) = queueManager.resume(taskId)
  fun retry(taskId: String) = queueManager.retry(taskId)
  fun cancel(taskId: String) = queueManager.cancel(taskId)
  fun pausePlaylist(playlistId: String) = queueManager.pausePlaylist(playlistId)
  fun resumePlaylist(playlistId: String) = queueManager.resumePlaylist(playlistId)

  fun deleteTask(taskId: String, deleteSavedFile: Boolean) {
    queueManager.deleteTask(taskId, deleteSavedFile)
    actionMessageState.value = appContext?.getString(R.string.library_deleted_msg)
  }

  fun consumeMessage() {
    actionMessageState.value = null
  }

  fun getPlayableUri(task: DownloadTaskRecord): String? = queueManager.getPlayableUriString(task)

  fun prepareShareableMedia(
    task: DownloadTaskRecord,
    onReady: (uriString: String, containerExt: String) -> Unit,
    onMissing: () -> Unit,
  ) {
    if (isPreparingShareState.value) return
    viewModelScope.launch {
      isPreparingShareState.value = true
      try {
        val prepared = queueManager.prepareShareableMedia(task)
        if (prepared != null) {
          onReady(prepared.first, prepared.second)
        } else {
          refreshAvailability()
          onMissing()
        }
      } finally {
        isPreparingShareState.value = false
      }
    }
  }

  fun saveToDevice(taskId: String, onOutcome: (Result<String>) -> Unit = {}) {
    viewModelScope.launch {
      val res = queueManager.saveTaskToDevice(taskId)
      refreshAvailability()
      onOutcome(res)
    }
  }

  private data class DownloadsControls(
    val filter: DownloadFilter,
    val searchQuery: String,
    val sort: DownloadSort,
    val missingIds: Set<String>,
    val stagedIds: Set<String>,
    val savedLocations: Map<String, String>,
  )

  class Factory(
    private val appContext: Context,
    private val queueManager: DownloadQueueManager,
    private val mediaStoreSaver: MediaStoreSaver,
  ) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
      return DownloadsViewModel(
        queueManager = queueManager,
        appContext = appContext,
        mediaStoreSaver = mediaStoreSaver,
      ) as T
    }
  }
}

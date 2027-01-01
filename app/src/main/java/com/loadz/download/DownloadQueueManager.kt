package com.loadz.download

import android.content.Context
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.os.SystemClock
import androidx.core.content.FileProvider
import com.loadz.R
import com.loadz.core.AndroidFormatters
import com.loadz.core.AppError
import com.loadz.core.DiagnosticsLog
import com.loadz.core.ErrorCode
import com.loadz.core.Formatters
import com.loadz.core.NetworkMonitor
import com.loadz.core.NetworkResumePolicy
import com.loadz.core.SafeNetworkGuard
import com.loadz.core.userMessage
import com.loadz.data.repository.DownloadRepository
import com.loadz.data.settings.SettingsDataStore
import com.loadz.domain.engine.DownloadEngine
import com.loadz.domain.format.FormatSelectionRules
import com.loadz.domain.format.PlaylistAndSubtitleRules
import com.loadz.domain.format.ResolvedFormatSelection
import com.loadz.domain.media.MediaMerger
import com.loadz.domain.model.AppSettings
import com.loadz.domain.model.DownloadProgressEvent
import com.loadz.domain.model.DownloadRequest
import com.loadz.domain.model.DownloadStatus
import com.loadz.domain.model.DownloadTaskRecord
import com.loadz.domain.model.FailurePhase
import com.loadz.domain.model.FormatKind
import com.loadz.domain.model.MediaInfoResult
import com.loadz.domain.model.PlaylistEntry
import com.loadz.domain.model.PlaylistInfoResult
import com.loadz.domain.model.QualityPreset
import com.loadz.domain.model.SubtitleDownloadOptions
import com.loadz.domain.model.SubtitleMode
import com.loadz.domain.updates.UpdateFailureStore
import com.loadz.engine.CancelledSignalException
import com.loadz.engine.PausedSignalException
import com.loadz.engine.YtDlpDownloadEngine
import com.loadz.media.FfmpegMediaMerger
import com.loadz.media.MediaStoreSaver
import java.io.File
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

internal class DynamicPermitPool(initialLimit: Int) {
  private val mutex = Mutex()
  private var limit: Int = initialLimit.coerceIn(1, 4)
  private var activeCount: Int = 0
  private val waiters = ArrayDeque<CompletableDeferred<Unit>>()

  suspend fun setLimit(newLimit: Int) {
    val clamped = newLimit.coerceIn(1, 4)
    val toWake = mutableListOf<CompletableDeferred<Unit>>()
    mutex.withLock {
      limit = clamped
      while (activeCount < limit && waiters.isNotEmpty()) {
        val next = waiters.removeFirst()
        if (next.isActive) {
          activeCount++
          toWake += next
        }
      }
    }
    toWake.forEach { deferred ->
      if (!deferred.complete(Unit)) {
        release()
      }
    }
  }

  suspend fun acquire() {
    val waiter: CompletableDeferred<Unit>? = mutex.withLock {
      if (activeCount < limit) {
        activeCount++
        null
      } else {
        CompletableDeferred<Unit>().also { waiters.addLast(it) }
      }
    }
    if (waiter == null) return

    try {
      waiter.await()
    } catch (c: CancellationException) {
      val hadBeenGranted = mutex.withLock {
        val removedFromQueue = waiters.remove(waiter)
        !removedFromQueue && waiter.isCompleted && !waiter.isCancelled
      }
      if (hadBeenGranted) {
        release()
      }
      throw c
    }
  }

  suspend fun release() {
    var toWake: CompletableDeferred<Unit>? = null
    mutex.withLock {
      if (activeCount > 0) {
        activeCount--
      }
      while (activeCount < limit && waiters.isNotEmpty()) {
        val next = waiters.removeFirst()
        if (next.isActive) {
          activeCount++
          toWake = next
          break
        }
      }
    }
    if (toWake != null && !toWake.complete(Unit)) {
      release()
    }
  }

  suspend inline fun <T> withPermit(block: () -> T): T {
    acquire()
    return try {
      block()
    } finally {
      kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable) {
        release()
      }
    }
  }
}

class DownloadQueueManager(
  context: Context,
  private val downloadRepository: DownloadRepository,
  private val settingsDataStore: SettingsDataStore,
  private val downloadEngine: DownloadEngine,
  private val mediaMerger: MediaMerger,
  private val mediaStoreSaver: MediaStoreSaver,
  private val networkMonitor: NetworkMonitor,
  private val diagnosticsLog: DiagnosticsLog,
  private val updateFailureStore: UpdateFailureStore? = null,
) {
  private val appContext = context.applicationContext
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

  private val liveProgress = MutableStateFlow<Map<String, DownloadProgressEvent>>(emptyMap())
  private val runningJobs = ConcurrentHashMap<String, Job>()
  private val permitPool = DynamicPermitPool(initialLimit = 2)

  /** Paces downloads that come from the same site; off unless the user sets a delay. */
  private val hostDelayGate = HostDelayGate()

  /**
   * Height caps for tasks that were queued straight from a share, keyed by task id.
   *
   * Deliberately not persisted: a cap only matters for the first format resolution, right after the
   * share. Keeping it in memory avoids a schema migration for every install, and the fallback when
   * the process dies mid-extraction (the retry uses the full best-available preset) is acceptable.
   */
  private val taskHeightCaps = ConcurrentHashMap<String, Int>()

  /** Elapsed-realtime when a share launched this task, used for the share timing measurement. */
  private val shareLaunchMarks = ConcurrentHashMap<String, Long>()

  init {
    // Downloads stopped by a dropped connection, or parked by the Wi-Fi-only setting, used to sit
    // there until the user pressed retry on each one. The platform says when a connection is back,
    // and the queue starts them again by itself.
    networkMonitor.watchAvailability {
      scope.launch { resumeNetworkStoppedTasks() }
    }
  }

  /**
   * Starts again the tasks the network stopped, once the network and the settings allow it.
   * Returns how many were put back in the queue.
   */
  internal suspend fun resumeNetworkStoppedTasks(allowAutoStartService: Boolean = true): Int {
    if (!allowAutoStartService) return 0
    val settings = settingsDataStore.currentSettings()
    val parked = downloadRepository.allTasks.first().filter { task ->
      NetworkResumePolicy.shouldResume(
        status = task.status,
        lastErrorCode = task.lastErrorCode,
        isOnline = networkMonitor.isOnline(),
        isUnmeteredWifi = networkMonitor.isUnmeteredWifi(),
        wifiOnlyDownloads = settings.wifiOnlyDownloads,
      )
    }
    if (parked.isEmpty()) return 0

    var resumed = 0
    for (task in parked) {
      val updated = task.copy(
        status = DownloadStatus.QUEUED,
        speedBytesPerSecond = null,
        etaSeconds = null,
        lastErrorCode = null,
        lastErrorMessage = null,
        lastErrorDetail = null,
        updatedAt = System.currentTimeMillis(),
      )
      downloadRepository.upsert(updated)
      launchTaskWorker(updated, isResume = task.downloadedBytes > 0L)
      resumed++
    }
    if (resumed > 0) {
      DownloadForegroundService.start(appContext)
      diagnosticsLog.log("Queue", "Resumed $resumed download(s) the network had stopped")
    }
    return resumed
  }

  val tasksFlow: Flow<List<DownloadTaskRecord>> = combine(
    downloadRepository.allTasks,
    liveProgress,
  ) { tasks, progressMap ->
    tasks.map { task ->
      val live = progressMap[task.id]
      if (live != null && task.status.isActiveWork) {
        task.copy(
          status = live.status,
          progressPercent = live.progressPercent,
          downloadedBytes = live.downloadedBytes,
          estimatedTotalBytes = live.estimatedTotalBytes ?: task.estimatedTotalBytes,
          speedBytesPerSecond = live.speedBytesPerSecond,
          etaSeconds = live.etaSeconds,
          supportsResume = live.supportsResume ?: task.supportsResume,
        )
      } else {
        task
      }
    }
  }

  init {
    scope.launch {
      settingsDataStore.settingsFlow.collect { settings ->
        permitPool.setLimit(settings.concurrentDownloads)
      }
    }
  }

  suspend fun enqueueDownload(
    mediaInfo: MediaInfoResult,
    selection: ResolvedFormatSelection,
    preset: QualityPreset,
    subtitleOptions: SubtitleDownloadOptions? = null,
  ): Result<String> {
    val taskId = UUID.randomUUID().toString()
    val tempDir = SafeNetworkGuard.resolveConfinedChild(
      File(appContext.filesDir, "downloads_temp"),
      taskId,
    ).apply { mkdirs() }

    val availableBytes = AndroidFormatters.availableBytesInDir(tempDir)
    val requiredBytes = (selection.estimatedTotalBytes ?: 0L) + MIN_FREE_SPACE_BUFFER_BYTES
    if (selection.estimatedTotalBytes != null && availableBytes < requiredBytes) {
      tempDir.deleteRecursively()
      return Result.failure(AppError(ErrorCode.INSUFFICIENT_STORAGE))
    }

    val settings = settingsDataStore.currentSettings()
    val effectiveDownloadSubs = if (selection.isAudioOnly) {
      false
    } else {
      subtitleOptions?.enabled ?: settings.autoDownloadSubtitles
    }
    val effectiveSubMode = subtitleOptions?.mode ?: settings.subtitleMode
    val effectiveSubLang = if (effectiveDownloadSubs) {
      mediaInfo.subtitleInfo.preferredLanguageTag
    } else {
      null
    }

    val safeBaseName = Formatters.sanitizeFileName(mediaInfo.title)
    val now = System.currentTimeMillis()
    val record = DownloadTaskRecord(
      id = taskId,
      sourceUrl = mediaInfo.sourceUrl,
      extractorKey = mediaInfo.extractorKey,
      title = mediaInfo.title,
      thumbnailUrl = mediaInfo.thumbnailUrl,
      durationSeconds = mediaInfo.durationSeconds,
      selectedFormatId = selection.selectedFormatId,
      videoFormatId = selection.videoFormatId,
      audioFormatId = selection.audioFormatId,
      container = selection.container,
      qualityLabel = selection.qualityLabel,
      isAudioOnly = selection.isAudioOnly,
      requiresMerge = selection.requiresMerge,
      outputFileName = safeBaseName,
      temporaryFilePath = tempDir.absolutePath,
      finalUri = null,
      status = DownloadStatus.QUEUED,
      progressPercent = 0f,
      downloadedBytes = 0L,
      estimatedTotalBytes = selection.estimatedTotalBytes,
      speedBytesPerSecond = null,
      etaSeconds = null,
      supportsResume = true,
      createdAt = now,
      updatedAt = now,
      lastErrorCode = null,
      lastErrorMessage = null,
      expectsAudio = selection.expectsAudio,
      preset = preset,
      audioOutputFormat = selection.audioOutputFormat,
      audioBitratePreset = selection.audioBitratePreset,
      audioSampleRate = selection.audioSampleRate,
      audioChannelMode = selection.audioChannelMode,
      downloadSubtitles = effectiveDownloadSubs && !effectiveSubLang.isNullOrBlank(),
      subtitleMode = effectiveSubMode,
      subtitleLanguage = effectiveSubLang,
    )

    downloadRepository.upsert(record)
    diagnosticsLog.log(
      "Queue",
      "Enqueued task $taskId (${selection.qualityLabel}, expectsAudio=${selection.expectsAudio}, sub=${record.subtitleLanguage ?: "none"}/${record.subtitleMode})",
    )
    DownloadForegroundService.start(appContext)
    launchTaskWorker(record, isResume = false)
    return Result.success(taskId)
  }

  /**
   * Queues a download straight from a shared link, before anything has been extracted.
   *
   * The record is written with an empty [DownloadTaskRecord.selectedFormatId], the same shape the
   * playlist queue uses: the worker extracts the media itself, resolves [preset] with the optional
   * [maxHeight] cap, and only then starts the transfer. That is what makes a share start downloading
   * without waiting for the format list.
   *
   * The caller must be on screen (the share activity) when this runs: it starts the foreground
   * service, and Android 12+ refuses that from the background.
   */
  suspend fun enqueueUrlImmediately(
    url: String,
    preset: QualityPreset = QualityPreset.BEST_AVAILABLE,
    maxHeight: Int? = DEFAULT_SHARE_MAX_HEIGHT,
    intentReceivedAtElapsedMs: Long? = null,
  ): Result<String> {
    val trimmed = url.trim()
    if (trimmed.isEmpty() || !Formatters.isValidHttpUrl(trimmed)) {
      return Result.failure(AppError(ErrorCode.INVALID_URL))
    }

    val taskId = UUID.randomUUID().toString()
    val tempDir = SafeNetworkGuard.resolveConfinedChild(
      File(appContext.filesDir, "downloads_temp"),
      taskId,
    ).apply { mkdirs() }

    val settings = settingsDataStore.currentSettings()
    val now = System.currentTimeMillis()
    val record = DownloadTaskRecord(
      id = taskId,
      sourceUrl = trimmed,
      extractorKey = "",
      title = trimmed,
      thumbnailUrl = null,
      durationSeconds = null,
      selectedFormatId = "",
      videoFormatId = null,
      audioFormatId = null,
      container = if (preset == QualityPreset.AUDIO_ONLY) settings.audioOutputFormat.ext else "mp4",
      qualityLabel = "",
      isAudioOnly = preset == QualityPreset.AUDIO_ONLY,
      requiresMerge = false,
      outputFileName = Formatters.sanitizeFileName(trimmed),
      temporaryFilePath = tempDir.absolutePath,
      finalUri = null,
      status = DownloadStatus.QUEUED,
      progressPercent = 0f,
      downloadedBytes = 0L,
      estimatedTotalBytes = null,
      speedBytesPerSecond = null,
      etaSeconds = null,
      supportsResume = true,
      createdAt = now,
      updatedAt = now,
      lastErrorCode = null,
      lastErrorMessage = null,
      expectsAudio = preset != QualityPreset.AUDIO_ONLY,
      preset = preset,
      audioOutputFormat = settings.audioOutputFormat,
      audioBitratePreset = settings.audioBitratePreset,
      audioSampleRate = settings.audioSampleRate,
      audioChannelMode = settings.audioChannelMode,
      downloadSubtitles = settings.autoDownloadSubtitles && preset != QualityPreset.AUDIO_ONLY,
      subtitleMode = settings.subtitleMode,
      subtitleLanguage = null,
    )

    downloadRepository.upsert(record)
    maxHeight?.let { taskHeightCaps[taskId] = it }
    intentReceivedAtElapsedMs?.let { shareLaunchMarks[taskId] = it }
    // A short id: the diagnostics redactor masks anything token-shaped, and a full UUID would be
    // logged as a redacted blob, leaving nothing to match a timing line to a task.
    val shortId = taskId.take(8)
    diagnosticsLog.log(
      "Queue",
      "Fast-share enqueued $shortId (preset=$preset, cap=${maxHeight ?: "none"})",
    )
    intentReceivedAtElapsedMs?.let { mark ->
      diagnosticsLog.log(
        SHARE_TIMING_TAG,
        "intent->queued ${SystemClock.elapsedRealtime() - mark} ms (task $shortId)",
      )
    }
    DownloadForegroundService.start(appContext, diagnosticsLog)
    launchTaskWorker(record, isResume = false)
    return Result.success(taskId)
  }

  suspend fun enqueuePlaylist(
    playlist: PlaylistInfoResult,
    selectedEntries: List<PlaylistEntry>,
    preset: QualityPreset,
    downloadSubtitles: Boolean,
    subtitleMode: SubtitleMode,
  ): Result<List<String>> {
    if (selectedEntries.isEmpty()) {
      return Result.success(emptyList())
    }
    val settings = settingsDataStore.currentSettings()
    val isAudioOnly = preset == QualityPreset.AUDIO_ONLY
    val effectiveDownloadSubs = downloadSubtitles && !isAudioOnly
    val now = System.currentTimeMillis()
    val playlistId = playlist.playlistId.ifBlank { UUID.randomUUID().toString() }
    val derivedExtractor = if (
      playlist.sourceUrl.contains("youtube", ignoreCase = true) ||
      playlist.sourceUrl.contains("youtu.be", ignoreCase = true)
    ) {
      "youtube"
    } else {
      "playlist"
    }
    val defaultContainer = if (isAudioOnly) {
      settings.audioOutputFormat.ext
    } else {
      "mp4"
    }
    val qualityLabel = when (preset) {
      QualityPreset.AUDIO_ONLY -> settings.audioOutputFormat.name
      QualityPreset.BEST_MP4 -> appContext.getString(R.string.quality_best_mp4)
      else -> appContext.getString(R.string.quality_best)
    }

    val records = selectedEntries.mapIndexed { idx, entry ->
      val taskId = UUID.randomUUID().toString()
      val tempDir = SafeNetworkGuard.resolveConfinedChild(
        File(appContext.filesDir, "downloads_temp"),
        taskId,
      ).apply { mkdirs() }
      val safeBaseName = Formatters.sanitizeFileName(entry.title.ifBlank { "video_${idx + 1}" })
      DownloadTaskRecord(
        id = taskId,
        // A post's entries have no URL of their own; the post URL plus the entry index identifies
        // the item, and the engine turns that index into --playlist-items.
        sourceUrl = entry.url.ifBlank { playlist.sourceUrl },
        extractorKey = derivedExtractor,
        title = entry.title.ifBlank { entry.url },
        thumbnailUrl = entry.thumbnailUrl,
        durationSeconds = entry.durationSeconds,
        selectedFormatId = "",
        videoFormatId = null,
        audioFormatId = null,
        container = defaultContainer,
        qualityLabel = qualityLabel,
        isAudioOnly = isAudioOnly,
        requiresMerge = false,
        outputFileName = safeBaseName,
        temporaryFilePath = tempDir.absolutePath,
        finalUri = null,
        status = DownloadStatus.QUEUED,
        progressPercent = 0f,
        downloadedBytes = 0L,
        estimatedTotalBytes = null,
        speedBytesPerSecond = null,
        etaSeconds = null,
        supportsResume = true,
        createdAt = now + idx,
        updatedAt = now + idx,
        lastErrorCode = null,
        lastErrorMessage = null,
        expectsAudio = !isAudioOnly,
        preset = preset,
        audioOutputFormat = settings.audioOutputFormat,
        audioBitratePreset = settings.audioBitratePreset,
        audioSampleRate = settings.audioSampleRate,
        audioChannelMode = settings.audioChannelMode,
        playlistId = playlistId,
        playlistTitle = playlist.title.ifBlank { appContext.getString(R.string.playlist_untitled) },
        playlistIndex = entry.index.takeIf { it > 0 } ?: (idx + 1),
        downloadSubtitles = effectiveDownloadSubs,
        subtitleMode = subtitleMode,
        subtitleLanguage = null,
      )
    }

    records.forEach { downloadRepository.upsert(it) }
    diagnosticsLog.log(
      "Queue",
      "Enqueued playlist $playlistId (${records.size} items, preset=$preset, subs=$effectiveDownloadSubs/$subtitleMode)",
    )
    DownloadForegroundService.start(appContext)
    records.forEach { launchTaskWorker(it, isResume = false) }
    return Result.success(records.map { it.id })
  }

  fun pausePlaylist(playlistId: String) {
    scope.launch {
      val tasks = downloadRepository.getTasksByPlaylistId(playlistId)
      val toPause = tasks.filter { !it.status.isTerminal && it.status != DownloadStatus.PAUSED }
      toPause.forEach { task ->
        downloadEngine.pause(task.id)
        runningJobs[task.id]?.cancel()
        runningJobs.remove(task.id)
        liveProgress.update { it - task.id }
        val latest = downloadRepository.getTask(task.id) ?: return@forEach
        if (!latest.status.isTerminal) {
          downloadRepository.upsert(
            latest.copy(
              status = DownloadStatus.PAUSED,
              speedBytesPerSecond = null,
              etaSeconds = null,
              updatedAt = System.currentTimeMillis(),
            ),
          )
        }
      }
      diagnosticsLog.log("Queue", "Paused ${toPause.size} tasks in playlist $playlistId")
    }
  }

  fun resumePlaylist(playlistId: String) {
    scope.launch {
      val tasks = downloadRepository.getTasksByPlaylistId(playlistId)
        .filter {
          it.status == DownloadStatus.PAUSED ||
            it.status == DownloadStatus.FAILED ||
            it.status == DownloadStatus.CANCELLED ||
            it.status == DownloadStatus.RESUME_UNSUPPORTED
        }
        .sortedBy { it.playlistIndex ?: Int.MAX_VALUE }
      if (tasks.isEmpty()) return@launch

      val now = System.currentTimeMillis()
      val updatedList = tasks.map { task ->
        val canResumePartial = task.status == DownloadStatus.PAUSED &&
          task.downloadedBytes > 0L &&
          task.selectedFormatId.isNotBlank()
        val updated = task.copy(
          status = DownloadStatus.QUEUED,
          speedBytesPerSecond = null,
          etaSeconds = null,
          lastErrorCode = null,
          lastErrorMessage = null,
          updatedAt = now,
        )
        downloadRepository.upsert(updated)
        updated to canResumePartial
      }
      DownloadForegroundService.start(appContext)
      updatedList.forEach { (task, isResume) ->
        launchTaskWorker(task, isResume = isResume)
      }
      diagnosticsLog.log("Queue", "Resumed ${updatedList.size} tasks in playlist $playlistId")
    }
  }

  fun pause(taskId: String) {
    scope.launch {
      downloadEngine.pause(taskId)
      runningJobs[taskId]?.cancel()
      runningJobs.remove(taskId)
      liveProgress.update { it - taskId }
      val current = downloadRepository.getTask(taskId) ?: return@launch
      if (!current.status.isTerminal) {
        downloadRepository.upsert(
          current.copy(
            status = DownloadStatus.PAUSED,
            speedBytesPerSecond = null,
            etaSeconds = null,
            // A pause the user asked for carries no network reason, so the network watcher leaves
            // it exactly where it is. Only a pause the network caused is started again for them.
            lastErrorCode = null,
            lastErrorMessage = null,
            lastErrorDetail = null,
            updatedAt = System.currentTimeMillis(),
          ),
        )
      }
    }
  }

  fun resume(taskId: String) {
    scope.launch {
      val current = downloadRepository.getTask(taskId) ?: return@launch
      if (current.status == DownloadStatus.RESUME_UNSUPPORTED) {
        retry(taskId)
        return@launch
      }
      val updated = current.copy(
        status = DownloadStatus.QUEUED,
        lastErrorCode = null,
        lastErrorMessage = null,
        updatedAt = System.currentTimeMillis(),
      )
      downloadRepository.upsert(updated)
      DownloadForegroundService.start(appContext)
      launchTaskWorker(updated, isResume = true)
    }
  }

  fun retry(taskId: String) {
    scope.launch {
      val current = downloadRepository.getTask(taskId) ?: return@launch
      val shouldRestartFresh = current.status == DownloadStatus.RESUME_UNSUPPORTED ||
        current.status == DownloadStatus.CANCELLED ||
        current.lastErrorCode == ErrorCode.SOURCE_NO_AUDIO.name ||
        current.lastErrorCode == ErrorCode.MP3_ENCODING_FAILED.name
      if (shouldRestartFresh) {
        confinedTaskTempDir(current)?.let { mediaMerger.cleanupTemporaryFiles(it) }
      }
      val reset = current.copy(
        status = DownloadStatus.QUEUED,
        progressPercent = if (shouldRestartFresh) 0f else current.progressPercent,
        downloadedBytes = if (shouldRestartFresh) 0L else current.downloadedBytes,
        speedBytesPerSecond = null,
        etaSeconds = null,
        lastErrorCode = null,
        lastErrorMessage = null,
        updatedAt = System.currentTimeMillis(),
      )
      downloadRepository.upsert(reset)
      DownloadForegroundService.start(appContext)
      launchTaskWorker(reset, isResume = !shouldRestartFresh)
    }
  }

  fun cancel(taskId: String) {
    scope.launch {
      downloadEngine.cancel(taskId)
      runningJobs[taskId]?.cancel()
      runningJobs.remove(taskId)
      liveProgress.update { it - taskId }
      val current = downloadRepository.getTask(taskId) ?: return@launch
      confinedTaskTempDir(current)?.let { mediaMerger.cleanupTemporaryFiles(it) }
      downloadRepository.upsert(
        current.copy(
          status = DownloadStatus.CANCELLED,
          speedBytesPerSecond = null,
          etaSeconds = null,
          updatedAt = System.currentTimeMillis(),
        ),
      )
    }
  }

  fun deleteTask(taskId: String, deleteSavedFile: Boolean) {
    scope.launch {
      downloadEngine.cancel(taskId)
      runningJobs[taskId]?.cancel()
      runningJobs.remove(taskId)
      liveProgress.update { it - taskId }
      val current = downloadRepository.getTask(taskId)
      if (current != null) {
        if (deleteSavedFile && !current.finalUri.isNullOrBlank()) {
          mediaStoreSaver.delete(current.finalUri)
        }
        if (deleteSavedFile && !current.subtitleSidecarUri.isNullOrBlank()) {
          mediaStoreSaver.delete(current.subtitleSidecarUri)
        }
        confinedTaskTempDir(current)?.let { mediaMerger.cleanupTemporaryFiles(it) }
      }
      downloadRepository.deleteTask(taskId)
    }
  }

  /**
   * Saves a verified completed download that was held in internal app storage (when autoSaveToDevice = false)
   * into the user's configured device storage folder.
   */
  suspend fun saveTaskToDevice(taskId: String): Result<String> = withContext(Dispatchers.IO) {
    val task = downloadRepository.getTask(taskId)
      ?: return@withContext Result.failure(AppError(ErrorCode.STORAGE_SAVE_FAILED, "Task not found"))
    val existingUri = task.finalUri
    if (!existingUri.isNullOrBlank() && mediaStoreSaver.exists(existingUri)) {
      return@withContext Result.success(existingUri)
    }

    val stagedFile = findStagedMediaFile(task)
      ?: return@withContext Result.failure(AppError(ErrorCode.STORAGE_SAVE_FAILED, "Staged file missing"))

    val inspection = mediaMerger.inspect(stagedFile)
    val streamValid = verifyInspectionMatchesTask(task, inspection)
    if (!streamValid) {
      return@withContext Result.failure(
        AppError(
          if (!task.isAudioOnly && task.expectsAudio && !inspection.hasAudioTrack) {
            ErrorCode.SOURCE_NO_AUDIO
          } else {
            ErrorCode.VERIFY_FAILED
          },
          inspection.detail,
        ),
      )
    }

    val settings = settingsDataStore.currentSettings()
    val producedExt = stagedFile.extension.lowercase().ifBlank { task.container }
    val saveResult = mediaStoreSaver.saveToDestination(
      sourceFile = stagedFile,
      desiredBaseName = task.outputFileName,
      containerExt = producedExt,
      isAudioOnly = task.isAudioOnly,
      settings = settings,
    )
    if (saveResult.isFailure) {
      val errMsg = saveResult.exceptionOrNull()?.message.orEmpty()
      val isSpaceError = "no space" in errMsg.lowercase() || "enospc" in errMsg.lowercase()
      return@withContext Result.failure(
        AppError(if (isSpaceError) ErrorCode.INSUFFICIENT_STORAGE else ErrorCode.STORAGE_SAVE_FAILED, errMsg),
      )
    }

    val savedUri = saveResult.getOrThrow()
    var savedSubtitleUri = task.subtitleSidecarUri
    if (task.downloadSubtitles && task.subtitleMode == SubtitleMode.SIDE_CAR && !task.isAudioOnly) {
      val sidecarFile = findSidecarSubtitleFile(confinedTaskTempDir(task))
      if (sidecarFile != null) {
        val subResult = mediaStoreSaver.saveSidecarSubtitle(
          sourceFile = sidecarFile,
          desiredBaseName = task.outputFileName,
          languageTag = task.subtitleLanguage ?: "ar",
          subtitleExt = sidecarFile.extension.lowercase(Locale.US).ifBlank { "srt" },
          settings = settings,
        )
        if (subResult.isSuccess) {
          savedSubtitleUri = subResult.getOrNull()
        } else {
          diagnosticsLog.log(
            "Queue",
            "Sidecar subtitle save failed for task $taskId: ${subResult.exceptionOrNull()?.message}",
          )
        }
      }
    }
    if (settings.cleanupTempFiles) {
      confinedTaskTempDir(task)?.let { mediaMerger.cleanupTemporaryFiles(it) }
    }
    downloadRepository.upsert(
      task.copy(
        finalUri = savedUri,
        subtitleSidecarUri = savedSubtitleUri,
        container = producedExt,
        updatedAt = System.currentTimeMillis(),
      ),
    )
    diagnosticsLog.log("Queue", "Manually saved task $taskId to device folder")
    Result.success(savedUri)
  }

  private fun confinedTaskTempDir(task: DownloadTaskRecord): File? {
    val rawPath = task.temporaryFilePath.trim()
    if (rawPath.isEmpty()) return null
    val base = File(appContext.filesDir, "downloads_temp")
    val target = File(rawPath)
    return target.takeIf { SafeNetworkGuard.isPathConfined(base, it) }
  }

  fun findStagedMediaFile(task: DownloadTaskRecord): File? {
    val root = confinedTaskTempDir(task) ?: return null
    if (!root.exists()) return null
    if (root.isFile) return root.takeIf { it.length() > 0L }

    val candidates = root.listFiles().orEmpty()
      .filter { file ->
        val lower = file.name.lowercase(Locale.US)
        file.isFile &&
          file.length() > 0L &&
          !lower.endsWith(".part") &&
          !lower.endsWith(".ytdl") &&
          !lower.endsWith(".srt") &&
          !lower.endsWith(".vtt") &&
          !lower.endsWith(".ass") &&
          ".temp." !in lower &&
          ".tmp." !in lower
      }
    if (candidates.isEmpty()) return null
    return candidates.firstOrNull { it.extension.equals(task.container, ignoreCase = true) }
      ?: candidates.maxByOrNull { it.length() }
  }

  private fun findSidecarSubtitleFile(root: File?): File? {
    if (root == null || !root.exists() || !root.isDirectory) return null
    return root.listFiles().orEmpty()
      .filter { file ->
        val lower = file.name.lowercase(Locale.US)
        file.isFile &&
          file.length() > 0L &&
          !lower.endsWith(".part") &&
          !lower.endsWith(".ytdl") &&
          ".temp." !in lower &&
          ".tmp." !in lower &&
          (lower.endsWith(".srt") || lower.endsWith(".vtt") || lower.endsWith(".ass"))
      }
      .maxByOrNull {
        when (it.extension.lowercase(Locale.US)) {
          "srt" -> 3
          "vtt" -> 2
          "ass" -> 1
          else -> 0
        }
      }
  }

  fun getPlayableUriString(task: DownloadTaskRecord): String? {
    if (!task.finalUri.isNullOrBlank()) return task.finalUri
    val staged = findStagedMediaFile(task) ?: return null
    return runCatching {
      FileProvider.getUriForFile(
        appContext,
        "${appContext.packageName}.fileprovider",
        staged,
      ).toString()
    }.getOrNull()
  }

  /**
   * Ensures a downloaded video is in a universally shareable WhatsApp-compatible H.264/AAC MP4
   * format before opening Android's share sheet, automatically converting legacy/incompatible
   * downloads (.webm, .mkv, VP9, AV1, HEVC, Opus) when needed.
   */
  suspend fun prepareShareableMedia(task: DownloadTaskRecord): Pair<String, String>? = withContext(Dispatchers.IO) {
    val rawUri = getPlayableUriString(task) ?: return@withContext null
    if (!mediaStoreSaver.exists(rawUri)) return@withContext null
    if (task.isAudioOnly) {
      return@withContext rawUri to task.container
    }

    val staged = findStagedMediaFile(task)
    if (staged != null && mediaMerger.isWhatsAppCompatibleVideo(staged)) {
      val stagedUri = FileProvider.getUriForFile(appContext, "${appContext.packageName}.fileprovider", staged).toString()
      return@withContext stagedUri to "mp4"
    }

    val parsedUri = Uri.parse(rawUri)
    if (staged == null && inspectContentUriIsWhatsAppCompatible(parsedUri, task.container)) {
      return@withContext rawUri to "mp4"
    }

    val shareCacheDir = SafeNetworkGuard.resolveConfinedChild(
      File(appContext.filesDir, "downloads_temp"),
      "share_cache",
    ).apply { mkdirs() }
    pruneStaleShareCache(shareCacheDir)

    val compatTarget = File(shareCacheDir, "${task.id}_share.mp4")
    if (compatTarget.exists() && compatTarget.length() > 0L && mediaMerger.isWhatsAppCompatibleVideo(compatTarget)) {
      val cachedUri = FileProvider.getUriForFile(appContext, "${appContext.packageName}.fileprovider", compatTarget).toString()
      return@withContext cachedUri to "mp4"
    }

    val sourceFile = if (staged != null) {
      staged
    } else {
      val ext = task.container.lowercase(Locale.US).ifBlank { "mp4" }
      val tempSrc = File(shareCacheDir, "${task.id}_src.$ext")
      val copied = runCatching {
        appContext.contentResolver.openInputStream(parsedUri)?.use { input ->
          tempSrc.outputStream().use { out -> input.copyTo(out, 64 * 1024) }
          true
        } ?: false
      }.getOrDefault(false)
      if (!copied || !tempSrc.exists() || tempSrc.length() == 0L) {
        runCatching { tempSrc.delete() }
        return@withContext rawUri to task.container
      }
      tempSrc
    }

    val converted = mediaMerger.ensureWhatsAppCompatibleMp4(
      sourceFile = sourceFile,
      outputFile = compatTarget,
      expectsAudio = task.expectsAudio,
    )
    if (staged == null) {
      runCatching { sourceFile.delete() }
    }

    if (converted.isSuccess) {
      val compatFile = converted.getOrThrow()
      val compatUri = FileProvider.getUriForFile(appContext, "${appContext.packageName}.fileprovider", compatFile).toString()
      return@withContext compatUri to "mp4"
    }

    diagnosticsLog.log(
      "Queue",
      "Share compatibility conversion fallback for task ${task.id}: ${converted.exceptionOrNull()?.message}",
    )
    rawUri to task.container
  }

  private fun inspectContentUriIsWhatsAppCompatible(uri: Uri, containerHint: String): Boolean {
    val extHint = containerHint.lowercase(Locale.US)
    if (extHint.isNotBlank() && extHint !in setOf("mp4", "m4v")) {
      return false
    }
    val resolvedMime = runCatching { appContext.contentResolver.getType(uri) }.getOrNull()?.lowercase(Locale.US)
    if (resolvedMime != null && resolvedMime != "video/mp4" && resolvedMime != "video/m4v" && resolvedMime != "application/octet-stream") {
      return false
    }
    val extractor = MediaExtractor()
    return try {
      extractor.setDataSource(appContext, uri, null)
      var videoCodec: String? = null
      var audioCodec: String? = null
      var audioChannels: Int? = null
      for (i in 0 until extractor.trackCount) {
        val fmt = extractor.getTrackFormat(i)
        val mime = fmt.getString(MediaFormat.KEY_MIME).orEmpty().lowercase(Locale.US)
        when {
          mime.startsWith("video/") && videoCodec == null ->
            videoCodec = FfmpegMediaMerger.normalizeVideoCodecFromMime(mime)
          mime.startsWith("audio/") && audioCodec == null -> {
            audioCodec = mime.removePrefix("audio/")
            if (fmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
              audioChannels = fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            }
          }
        }
      }
      FfmpegMediaMerger.isH264VideoCodec(videoCodec) &&
        (audioCodec == null || (FfmpegMediaMerger.isAacAudioCodec(audioCodec) && (audioChannels == null || audioChannels <= 2)))
    } catch (_: Throwable) {
      false
    } finally {
      runCatching { extractor.release() }
    }
  }

  private fun pruneStaleShareCache(cacheDir: File) {
    val cutoff = System.currentTimeMillis() - 24L * 60L * 60L * 1000L
    cacheDir.listFiles().orEmpty().forEach { file ->
      if (file.isFile && file.lastModified() < cutoff) {
        runCatching { file.delete() }
      }
    }
  }

  suspend fun restoreInterruptedTasksOnStartup(allowAutoStartService: Boolean) {
    restoreInterruptedTasksOnly(allowAutoStartService)
    // A task the network stopped is not "interrupted": it is parked on purpose, and it starts
    // again on its own as soon as the connection and the settings allow it.
    resumeNetworkStoppedTasks(allowAutoStartService)
  }

  private suspend fun restoreInterruptedTasksOnly(allowAutoStartService: Boolean) {
    val interrupted = downloadRepository.getInterruptedTasks()
    if (interrupted.isEmpty()) return

    var hasQueuedToStart = false
    for (task in interrupted) {
      if (task.status == DownloadStatus.QUEUED) {
        if (allowAutoStartService) {
          hasQueuedToStart = true
          launchTaskWorker(task, isResume = task.downloadedBytes > 0L)
        } else {
          downloadRepository.upsert(
            task.copy(status = DownloadStatus.PAUSED, updatedAt = System.currentTimeMillis()),
          )
        }
      } else {
        // Safely pause interrupted DOWNLOADING/MERGING/EXTRACTING tasks so .part files remain intact
        downloadRepository.upsert(
          task.copy(
            status = DownloadStatus.PAUSED,
            speedBytesPerSecond = null,
            etaSeconds = null,
            updatedAt = System.currentTimeMillis(),
          ),
        )
      }
    }
    if (hasQueuedToStart && allowAutoStartService) {
      DownloadForegroundService.start(appContext)
    }
  }

  private fun launchTaskWorker(
    initialRecord: DownloadTaskRecord,
    isResume: Boolean,
  ) {
    if (runningJobs[initialRecord.id]?.isActive == true) return

    val job = scope.launch {
      permitPool.withPermit {
        executeSingleTask(initialRecord.id, isResume)
      }
      runningJobs.remove(initialRecord.id)
      liveProgress.update { it - initialRecord.id }
    }
    runningJobs[initialRecord.id] = job
  }

  internal suspend fun executeSingleTask(
    taskId: String,
    isResume: Boolean,
  ) {
    var currentTask = downloadRepository.getTask(taskId) ?: return
    if (currentTask.status == DownloadStatus.CANCELLED || currentTask.status == DownloadStatus.PAUSED) return

    val settings = settingsDataStore.currentSettings()
    if (!networkMonitor.isOnline()) {
      failTask(currentTask, AppError(ErrorCode.NETWORK_LOST))
      return
    }
    if (settings.wifiOnlyDownloads && !networkMonitor.isUnmeteredWifi()) {
      val wifiErr = AppError(ErrorCode.WIFI_REQUIRED)
      downloadRepository.upsert(
        currentTask.copy(
          status = DownloadStatus.PAUSED,
          lastErrorCode = wifiErr.code.name,
          lastErrorMessage = wifiErr.userMessage(appContext),
          updatedAt = System.currentTimeMillis(),
        ),
      )
      return
    }

    // Wait out the gap before touching the site again: a burst of downloads from one host is what
    // gets the next one refused. Zero delay returns at once.
    val hostDelayMillis = hostDelayGate.waitMillis(
      currentTask.sourceUrl,
      settings.delayBetweenDownloadsSeconds,
    )
    if (hostDelayMillis > 0L) delay(hostDelayMillis)
    hostDelayGate.recordStart(currentTask.sourceUrl)

    var lastDbPersist = 0L
    val progressHandler: suspend (DownloadProgressEvent) -> Unit = { event ->
      liveProgress.update { it + (taskId to event) }
      val now = System.currentTimeMillis()
      if (now - lastDbPersist >= 500L || event.status == DownloadStatus.MERGING) {
        lastDbPersist = now
        downloadRepository.updateProgress(
          id = taskId,
          status = event.status,
          progressPercent = event.progressPercent,
          downloadedBytes = event.downloadedBytes,
          estimatedTotalBytes = event.estimatedTotalBytes,
          speedBps = event.speedBytesPerSecond,
          etaSeconds = event.etaSeconds,
        )
      }
    }

    var effectiveIsResume = isResume
    if (currentTask.selectedFormatId.isBlank()) {
      downloadRepository.updateProgress(
        id = taskId,
        status = DownloadStatus.EXTRACTING,
        progressPercent = currentTask.progressPercent,
        downloadedBytes = currentTask.downloadedBytes,
        estimatedTotalBytes = currentTask.estimatedTotalBytes,
        speedBps = null,
        etaSeconds = null,
      )
      val freshMedia = try {
        downloadEngine.extractMediaFresh(currentTask.sourceUrl)
      } catch (c: CancellationException) {
        throw c
      } catch (t: Throwable) {
        failTask(currentTask, AppError.fromEngineThrowable(t))
        return
      }
      val checkAfterExtract = downloadRepository.getTask(taskId) ?: return
      if (checkAfterExtract.status == DownloadStatus.CANCELLED || checkAfterExtract.status == DownloadStatus.PAUSED) {
        return
      }
      val resolved = FormatSelectionRules.resolvePreset(
        mediaInfo = freshMedia,
        preset = currentTask.preset,
        preferredContainer = settings.preferredContainer,
        audioOutputFormat = currentTask.audioOutputFormat,
        includeAudioWithVideo = currentTask.expectsAudio,
        audioBitratePreset = currentTask.audioBitratePreset,
        audioSampleRate = currentTask.audioSampleRate,
        audioChannelMode = currentTask.audioChannelMode,
        maxHeight = taskHeightCaps.remove(taskId),
      )
      if (resolved == null) {
        val code = if (!currentTask.isAudioOnly && currentTask.expectsAudio &&
          FormatSelectionRules.hasVideoFormats(freshMedia) &&
          !FormatSelectionRules.hasAnyAudioSource(freshMedia)
        ) {
          ErrorCode.SOURCE_NO_AUDIO
        } else {
          ErrorCode.NO_SUITABLE_FORMAT
        }
        failTask(currentTask, AppError(code, "No matching format available for playlist entry"))
        return
      }
      val resolvedSubLang = if (currentTask.downloadSubtitles && !resolved.isAudioOnly) {
        freshMedia.subtitleInfo.preferredLanguageTag
      } else {
        null
      }
      val safeBaseName = Formatters.sanitizeFileName(freshMedia.title.ifBlank { currentTask.title })
      currentTask = checkAfterExtract.copy(
        title = freshMedia.title.ifBlank { currentTask.title },
        extractorKey = freshMedia.extractorKey.ifBlank { currentTask.extractorKey },
        thumbnailUrl = freshMedia.thumbnailUrl ?: currentTask.thumbnailUrl,
        durationSeconds = freshMedia.durationSeconds ?: currentTask.durationSeconds,
        outputFileName = safeBaseName,
        selectedFormatId = resolved.selectedFormatId,
        videoFormatId = resolved.videoFormatId,
        audioFormatId = resolved.audioFormatId,
        container = resolved.container,
        qualityLabel = resolved.qualityLabel,
        isAudioOnly = resolved.isAudioOnly,
        requiresMerge = resolved.requiresMerge,
        expectsAudio = resolved.expectsAudio,
        estimatedTotalBytes = resolved.estimatedTotalBytes,
        audioOutputFormat = resolved.audioOutputFormat,
        audioBitratePreset = resolved.audioBitratePreset,
        audioSampleRate = resolved.audioSampleRate,
        audioChannelMode = resolved.audioChannelMode,
        subtitleLanguage = resolvedSubLang,
        updatedAt = System.currentTimeMillis(),
      )
      downloadRepository.upsert(currentTask)
      effectiveIsResume = false
    }

    shareLaunchMarks.remove(taskId)?.let { mark ->
      diagnosticsLog.log(
        SHARE_TIMING_TAG,
        "intent->transfer ${SystemClock.elapsedRealtime() - mark} ms (task ${taskId.take(8)})",
      )
    }
    var activeRequest = buildDownloadRequest(currentTask, effectiveIsResume)
    downloadRepository.updateProgress(
      id = taskId,
      status = DownloadStatus.DOWNLOADING,
      progressPercent = currentTask.progressPercent,
      downloadedBytes = currentTask.downloadedBytes,
      estimatedTotalBytes = currentTask.estimatedTotalBytes,
      speedBps = null,
      etaSeconds = null,
    )

    var downloadResult = if (effectiveIsResume) {
      downloadEngine.resume(activeRequest, progressHandler)
    } else {
      downloadEngine.startDownload(activeRequest, progressHandler)
    }

    var reExtractedOnce = false
    val firstErr = downloadResult.exceptionOrNull()
    if (firstErr is AppError &&
      (firstErr.code == ErrorCode.URL_EXPIRED || firstErr.code == ErrorCode.LOGIN_REQUIRED ||
        firstErr.code == ErrorCode.NO_SUITABLE_FORMAT || firstErr.code == ErrorCode.SITE_REJECTED)
    ) {
      reExtractedOnce = true
      val rebuilt = tryReExtractAndRebuild(
        task = currentTask,
        settings = settings,
        excludeFormatId = null,
      )
      if (rebuilt.isFailure) {
        val rebuildErr = (rebuilt.exceptionOrNull() as? AppError) ?: firstErr
        failTask(downloadRepository.getTask(taskId) ?: currentTask, rebuildErr)
        return
      }
      val rebuildData = rebuilt.getOrThrow()
      currentTask = rebuildData.updatedTask
      val sameFormats = rebuildData.formatsMatchPrevious
      activeRequest = buildDownloadRequest(currentTask, isResume = sameFormats)
      if (!sameFormats) {
        confinedTaskTempDir(currentTask)?.let {
          mediaMerger.cleanupTemporaryFiles(it)
          it.mkdirs()
        }
        downloadResult = downloadEngine.startDownload(activeRequest.copy(isResume = false), progressHandler)
      } else {
        downloadResult = downloadEngine.resume(activeRequest, progressHandler)
      }
    }

    if (downloadResult.isFailure) {
      val err = downloadResult.exceptionOrNull()
      when (err) {
        is PausedSignalException -> {
          val latest = downloadRepository.getTask(taskId) ?: return
          downloadRepository.upsert(
            latest.copy(
              status = DownloadStatus.PAUSED,
              speedBytesPerSecond = null,
              etaSeconds = null,
              updatedAt = System.currentTimeMillis(),
            ),
          )
        }
        is CancelledSignalException -> {
          confinedTaskTempDir(currentTask)?.let { mediaMerger.cleanupTemporaryFiles(it) }
          val latest = downloadRepository.getTask(taskId) ?: return
          downloadRepository.upsert(
            latest.copy(
              status = DownloadStatus.CANCELLED,
              speedBytesPerSecond = null,
              etaSeconds = null,
              updatedAt = System.currentTimeMillis(),
            ),
          )
        }
        is AppError -> {
          if (err.code == ErrorCode.RESUME_UNSUPPORTED) {
            val latest = downloadRepository.getTask(taskId) ?: return
            downloadRepository.upsert(
              latest.copy(
                status = DownloadStatus.RESUME_UNSUPPORTED,
                supportsResume = false,
                speedBytesPerSecond = null,
                etaSeconds = null,
                lastErrorCode = err.code.name,
                lastErrorMessage = err.userMessage(appContext),
                updatedAt = System.currentTimeMillis(),
              ),
            )
          } else if (err.code == ErrorCode.SOURCE_NO_AUDIO && !reExtractedOnce && currentTask.expectsAudio && !currentTask.isAudioOnly) {
            // Silent muxed clip returned when user wanted video + audio: try fresh extraction for another format
            reExtractedOnce = true
            val altAttempt = attemptAudioBearingFallback(currentTask, settings, progressHandler)
            if (altAttempt != null) {
              if (altAttempt.isSuccess) {
                finalizeVerifiedDownload(
                  taskId = taskId,
                  producedPath = altAttempt.getOrThrow(),
                  settings = settings,
                )
                return
              }
              val altErr = altAttempt.exceptionOrNull()
              failTask(
                downloadRepository.getTask(taskId) ?: currentTask,
                (altErr as? AppError) ?: AppError.fromEngineThrowable(altErr ?: err),
              )
              return
            }
            failTask(downloadRepository.getTask(taskId) ?: currentTask, err)
          } else {
            failTask(downloadRepository.getTask(taskId) ?: currentTask, err)
          }
        }
        else -> {
          failTask(downloadRepository.getTask(taskId) ?: currentTask, AppError.fromEngineThrowable(err ?: Exception("Unknown")))
        }
      }
      return
    }

    var producedPath = downloadResult.getOrThrow()
    var latest = downloadRepository.getTask(taskId) ?: currentTask

    downloadRepository.updateProgress(
      id = taskId,
      status = DownloadStatus.VERIFYING,
      progressPercent = 99f,
      downloadedBytes = File(producedPath).length(),
      estimatedTotalBytes = File(producedPath).length(),
      speedBps = null,
      etaSeconds = null,
    )

    var inspection = mediaMerger.inspect(File(producedPath))
    var streamValid = verifyInspectionMatchesTask(latest, inspection)

    // If video lacks audio when user expected video + audio, re-extract once for an audio-bearing alternative
    if (!streamValid && !latest.isAudioOnly && latest.expectsAudio && inspection.hasVideoTrack && !inspection.hasAudioTrack && !reExtractedOnce) {
      reExtractedOnce = true
      val altAttempt = attemptAudioBearingFallback(latest, settings, progressHandler)
      if (altAttempt != null && altAttempt.isSuccess) {
        producedPath = altAttempt.getOrThrow()
        latest = downloadRepository.getTask(taskId) ?: latest
        inspection = mediaMerger.inspect(File(producedPath))
        streamValid = verifyInspectionMatchesTask(latest, inspection)
      } else if (altAttempt != null && altAttempt.isFailure) {
        val altErr = altAttempt.exceptionOrNull()
        failTask(
          downloadRepository.getTask(taskId) ?: latest,
          (altErr as? AppError) ?: AppError.fromEngineThrowable(altErr ?: Exception("Missing audio")),
        )
        return
      }
    }

    if (!streamValid) {
      val verifyError = if (!latest.isAudioOnly && latest.expectsAudio && !inspection.hasAudioTrack) {
        AppError(ErrorCode.SOURCE_NO_AUDIO, inspection.detail)
      } else {
        AppError(ErrorCode.VERIFY_FAILED, inspection.detail)
      }
      failTask(latest, verifyError)
      return
    }

    val hasEmbeddedSubtitles = latest.downloadSubtitles &&
      latest.subtitleMode == SubtitleMode.EMBED &&
      !latest.subtitleLanguage.isNullOrBlank()
    if (!latest.isAudioOnly && latest.container.equals("mp4", ignoreCase = true) && !hasEmbeddedSubtitles) {
      val producedFile = File(producedPath)
      if (!mediaMerger.isWhatsAppCompatibleVideo(producedFile)) {
        val compatOut = File(producedFile.parentFile, "media.compat.mp4")
        val compatRes = mediaMerger.ensureWhatsAppCompatibleMp4(
          sourceFile = producedFile,
          outputFile = compatOut,
          expectsAudio = latest.expectsAudio,
        )
        if (compatRes.isSuccess) {
          val normalizedFile = compatRes.getOrThrow()
          if (normalizedFile.absolutePath != producedFile.absolutePath) {
            runCatching { producedFile.delete() }
          }
          producedPath = normalizedFile.absolutePath
          inspection = mediaMerger.inspect(normalizedFile)
        }
      }
    }

    finalizeVerifiedDownload(
      taskId = taskId,
      producedPath = producedPath,
      settings = settings,
      preComputedInspection = inspection,
    )
  }

  private suspend fun attemptAudioBearingFallback(
    task: DownloadTaskRecord,
    settings: AppSettings,
    progressHandler: suspend (DownloadProgressEvent) -> Unit,
  ): Result<String>? {
    val rebuilt = tryReExtractAndRebuild(
      task = task,
      settings = settings,
      excludeFormatId = task.selectedFormatId,
    )
    if (rebuilt.isFailure) return Result.failure(rebuilt.exceptionOrNull()!!)
    val rebuildData = rebuilt.getOrThrow()
    val updatedTask = rebuildData.updatedTask
    confinedTaskTempDir(updatedTask)?.let {
      mediaMerger.cleanupTemporaryFiles(it)
      it.mkdirs()
    }
    val newReq = buildDownloadRequest(updatedTask, isResume = false)
    return downloadEngine.startDownload(newReq, progressHandler)
  }

  private data class RebuildResult(
    val updatedTask: DownloadTaskRecord,
    val formatsMatchPrevious: Boolean,
  )

  private suspend fun tryReExtractAndRebuild(
    task: DownloadTaskRecord,
    settings: AppSettings,
    excludeFormatId: String?,
  ): Result<RebuildResult> {
    diagnosticsLog.log("Queue", "Re-extracting fresh formats for task ${task.id} (exclude=$excludeFormatId)")
    downloadRepository.updateProgress(
      id = task.id,
      status = DownloadStatus.EXTRACTING,
      progressPercent = task.progressPercent,
      downloadedBytes = task.downloadedBytes,
      estimatedTotalBytes = task.estimatedTotalBytes,
      speedBps = null,
      etaSeconds = null,
    )

    val freshMedia = try {
      downloadEngine.extractMediaFresh(task.sourceUrl)
    } catch (t: Throwable) {
      return Result.failure(AppError.fromEngineThrowable(t))
    }

    val filteredFormats = if (excludeFormatId.isNullOrBlank()) {
      freshMedia.formats
    } else {
      freshMedia.formats.filterNot { it.formatId == excludeFormatId }
    }
    val candidateMedia = freshMedia.copy(formats = filteredFormats)

    val resolved = resolveReplacementSelection(
      task = task,
      media = candidateMedia,
      settings = settings,
    ) ?: return Result.failure(
      AppError(
        if (!task.isAudioOnly && task.expectsAudio &&
          FormatSelectionRules.hasVideoFormats(freshMedia) &&
          !FormatSelectionRules.hasAnyAudioSource(freshMedia)
        ) {
          ErrorCode.SOURCE_NO_AUDIO
        } else {
          ErrorCode.NO_SUITABLE_FORMAT
        },
        "No matching format available after re-extraction",
      ),
    )

    val formatsMatchPrevious = resolved.selectedFormatId == task.selectedFormatId &&
      resolved.videoFormatId == task.videoFormatId &&
      resolved.audioFormatId == task.audioFormatId &&
      resolved.container.equals(task.container, ignoreCase = true)

    val updatedTask = task.copy(
      title = freshMedia.title.ifBlank { task.title },
      extractorKey = freshMedia.extractorKey.ifBlank { task.extractorKey },
      thumbnailUrl = freshMedia.thumbnailUrl ?: task.thumbnailUrl,
      durationSeconds = freshMedia.durationSeconds ?: task.durationSeconds,
      selectedFormatId = resolved.selectedFormatId,
      videoFormatId = resolved.videoFormatId,
      audioFormatId = resolved.audioFormatId,
      container = resolved.container,
      qualityLabel = resolved.qualityLabel,
      isAudioOnly = resolved.isAudioOnly,
      requiresMerge = resolved.requiresMerge,
      expectsAudio = resolved.expectsAudio,
      audioOutputFormat = resolved.audioOutputFormat,
      audioBitratePreset = resolved.audioBitratePreset,
      audioSampleRate = resolved.audioSampleRate,
      audioChannelMode = resolved.audioChannelMode,
      estimatedTotalBytes = resolved.estimatedTotalBytes ?: task.estimatedTotalBytes,
      downloadedBytes = if (formatsMatchPrevious) task.downloadedBytes else 0L,
      progressPercent = if (formatsMatchPrevious) task.progressPercent else 0f,
      subtitleLanguage = if (task.downloadSubtitles && !resolved.isAudioOnly) {
        task.subtitleLanguage ?: freshMedia.subtitleInfo.preferredLanguageTag
      } else {
        null
      },
      updatedAt = System.currentTimeMillis(),
    )
    downloadRepository.upsert(updatedTask)
    return Result.success(RebuildResult(updatedTask = updatedTask, formatsMatchPrevious = formatsMatchPrevious))
  }

  private fun resolveReplacementSelection(
    task: DownloadTaskRecord,
    media: MediaInfoResult,
    settings: AppSettings,
  ): ResolvedFormatSelection? {
    if (media.formats.isEmpty()) return null
    if (task.preset == QualityPreset.MANUAL) {
      val exactMatch = when {
        task.isAudioOnly && !task.audioFormatId.isNullOrBlank() ->
          media.formats.firstOrNull { it.formatId == task.audioFormatId }
        !task.videoFormatId.isNullOrBlank() ->
          media.formats.firstOrNull { it.formatId == task.videoFormatId }
        else -> media.formats.firstOrNull { it.formatId == task.selectedFormatId }
      }
      if (exactMatch != null) {
        return FormatSelectionRules.resolveManualOrNull(
          mediaInfo = media,
          chosen = exactMatch,
          preferredContainer = settings.preferredContainer,
          audioOutputFormat = task.audioOutputFormat,
          includeAudioWithVideo = task.expectsAudio,
          audioBitratePreset = task.audioBitratePreset,
          audioSampleRate = task.audioSampleRate,
          audioChannelMode = task.audioChannelMode,
        )
      }
      // If manual video format ID rotated on CDN, match same height/kind when possible
      val targetHeight = HEIGHT_REGEX.find(task.qualityLabel)?.groupValues?.getOrNull(1)?.toIntOrNull()
      if (!task.isAudioOnly && targetHeight != null) {
        val sameHeight = media.formats.firstOrNull {
          it.height == targetHeight &&
            (it.kind == FormatKind.VIDEO_WITH_AUDIO ||
              (it.kind == FormatKind.VIDEO_ONLY && (!task.expectsAudio || media.formats.any { f -> f.kind == FormatKind.AUDIO_ONLY })))
        }
        if (sameHeight != null) {
          return FormatSelectionRules.resolveManualOrNull(
            mediaInfo = media,
            chosen = sameHeight,
            preferredContainer = settings.preferredContainer,
            audioOutputFormat = task.audioOutputFormat,
            includeAudioWithVideo = task.expectsAudio,
            audioBitratePreset = task.audioBitratePreset,
            audioSampleRate = task.audioSampleRate,
            audioChannelMode = task.audioChannelMode,
          )
        }
      }
      return null
    }

    return FormatSelectionRules.resolvePreset(
      mediaInfo = media,
      preset = task.preset,
      preferredContainer = settings.preferredContainer,
      audioOutputFormat = task.audioOutputFormat,
      includeAudioWithVideo = task.expectsAudio,
      audioBitratePreset = task.audioBitratePreset,
      audioSampleRate = task.audioSampleRate,
      audioChannelMode = task.audioChannelMode,
    )
  }

  private fun buildDownloadRequest(task: DownloadTaskRecord, isResume: Boolean): DownloadRequest {
    return DownloadRequest(
      taskId = task.id,
      sourceUrl = task.sourceUrl,
      title = task.title,
      extractorKey = task.extractorKey,
      thumbnailUrl = task.thumbnailUrl,
      durationSeconds = task.durationSeconds,
      preset = task.preset,
      selectedFormatId = task.selectedFormatId,
      videoFormatId = task.videoFormatId,
      audioFormatId = task.audioFormatId,
      container = task.container,
      outputFileName = task.outputFileName,
      estimatedTotalBytes = task.estimatedTotalBytes,
      requiresMerge = task.requiresMerge,
      isAudioOnly = task.isAudioOnly,
      tempDirPath = task.temporaryFilePath,
      isResume = isResume,
      qualityLabel = task.qualityLabel,
      expectsAudio = task.expectsAudio,
      audioOutputFormat = task.audioOutputFormat,
      audioBitratePreset = task.audioBitratePreset,
      audioSampleRate = task.audioSampleRate,
      audioChannelMode = task.audioChannelMode,
      downloadSubtitles = task.downloadSubtitles,
      subtitleMode = task.subtitleMode,
      subtitleLanguage = task.subtitleLanguage,
      playlistItemIndex = task.playlistIndex
        ?.takeIf { PlaylistAndSubtitleRules.extractPlaylistIdFromUrl(task.sourceUrl) == null },
    )
  }

  private suspend fun verifyInspectionMatchesTask(
    task: DownloadTaskRecord,
    inspection: com.loadz.domain.media.MediaInspectionResult,
  ): Boolean {
    if (!inspection.isValid) return false
    return if (task.isAudioOnly) {
      inspection.hasAudioTrack && !inspection.hasVideoTrack
    } else {
      inspection.hasVideoTrack && (!task.expectsAudio || inspection.hasAudioTrack)
    }
  }

  private suspend fun finalizeVerifiedDownload(
    taskId: String,
    producedPath: String,
    settings: AppSettings,
    preComputedInspection: com.loadz.domain.media.MediaInspectionResult? = null,
  ) {
    val latest = downloadRepository.getTask(taskId) ?: return
    val producedFile = File(producedPath)
    val inspection = preComputedInspection ?: mediaMerger.inspect(producedFile)
    val producedExt = producedFile.extension.lowercase().ifBlank { latest.container }
    val finalSize = producedFile.length()
    val durationSec = inspection.durationMillis?.div(1000L) ?: latest.durationSeconds
    val updatedQualityLabel = if (!producedExt.equals(latest.container, ignoreCase = true) &&
      latest.qualityLabel.contains(latest.container, ignoreCase = true)
    ) {
      latest.qualityLabel.replace(Regex(Regex.escape(latest.container), RegexOption.IGNORE_CASE), producedExt.uppercase())
    } else {
      latest.qualityLabel
    }

    var savedUri: String? = null
    var savedSubtitleUri: String? = latest.subtitleSidecarUri
    val tempDir = confinedTaskTempDir(latest)
    val sidecarFile = if (latest.downloadSubtitles &&
      latest.subtitleMode == SubtitleMode.SIDE_CAR &&
      !latest.isAudioOnly
    ) {
      findSidecarSubtitleFile(tempDir)
    } else {
      null
    }
    if (settings.autoSaveToDevice) {
      val saveStartMs = SystemClock.elapsedRealtime()
      val saveResult = mediaStoreSaver.saveToDestination(
        sourceFile = producedFile,
        desiredBaseName = latest.outputFileName,
        containerExt = producedExt,
        isAudioOnly = latest.isAudioOnly,
        settings = settings,
      )
      if (saveResult.isFailure) {
        val errMsg = saveResult.exceptionOrNull()?.message.orEmpty()
        val isSpaceError = "no space" in errMsg.lowercase() || "enospc" in errMsg.lowercase()
        val code = if (isSpaceError) ErrorCode.INSUFFICIENT_STORAGE else ErrorCode.STORAGE_SAVE_FAILED
        failTask(latest, AppError(code, errMsg))
        return
      }
      savedUri = saveResult.getOrThrow()
      if (sidecarFile != null) {
        val subResult = mediaStoreSaver.saveSidecarSubtitle(
          sourceFile = sidecarFile,
          desiredBaseName = latest.outputFileName,
          languageTag = latest.subtitleLanguage ?: "ar",
          subtitleExt = sidecarFile.extension.lowercase(Locale.US).ifBlank { "srt" },
          settings = settings,
        )
        if (subResult.isSuccess) {
          savedSubtitleUri = subResult.getOrNull()
        } else {
          diagnosticsLog.log(
            "Queue",
            "Sidecar subtitle save failed for task $taskId: ${subResult.exceptionOrNull()?.message}",
          )
        }
      }
      val saveElapsed = (SystemClock.elapsedRealtime() - saveStartMs).coerceAtLeast(0L)
      diagnosticsLog.log("Queue", "Saved task $taskId to MediaStore in ${saveElapsed}ms")

      if (settings.cleanupTempFiles) {
        tempDir?.let { mediaMerger.cleanupTemporaryFiles(it) }
      }
    } else {
      // Auto-save is OFF: keep verified output (and sidecar subtitle, if any) intact inside app staging dir
      tempDir?.listFiles().orEmpty().forEach { child ->
        val keepProduced = child.absolutePath == producedFile.absolutePath
        val keepSidecar = sidecarFile != null && child.absolutePath == sidecarFile.absolutePath
        if (!keepProduced && !keepSidecar) {
          runCatching { child.deleteRecursively() }
        }
      }
      diagnosticsLog.log("Queue", "Completed task $taskId in app storage (auto-save disabled)")
    }

    // Subtitles are best-effort: when the media itself verified, a missing subtitle track is a
    // note on a completed download, never a failure.
    val subtitlesRequested = latest.downloadSubtitles &&
      latest.subtitleMode == SubtitleMode.SIDE_CAR &&
      !latest.isAudioOnly
    val subtitlesMissingNote = if (subtitlesRequested && sidecarFile == null) {
      diagnosticsLog.log("Queue", "Task $taskId completed without subtitles (no sidecar track fetched)")
      appContext.getString(R.string.subtitles_unavailable_note)
    } else {
      null
    }

    downloadRepository.upsert(
      latest.copy(
        container = producedExt,
        qualityLabel = updatedQualityLabel,
        finalUri = savedUri,
        subtitleSidecarUri = savedSubtitleUri,
        durationSeconds = durationSec,
        status = DownloadStatus.COMPLETED,
        progressPercent = 100f,
        downloadedBytes = finalSize,
        estimatedTotalBytes = finalSize,
        speedBytesPerSecond = null,
        etaSeconds = 0L,
        lastErrorCode = null,
        lastErrorMessage = subtitlesMissingNote,
        updatedAt = System.currentTimeMillis(),
      ),
    )
    diagnosticsLog.log("Queue", "Completed and verified task $taskId (${latest.outputFileName}.$producedExt)")
  }

  private suspend fun failTask(task: DownloadTaskRecord, error: AppError) {
    val phase = when (error.code) {
      ErrorCode.MERGE_FAILED -> FailurePhase.MERGE
      ErrorCode.EXTRACT_FAILED, ErrorCode.NO_SUITABLE_FORMAT, ErrorCode.UNSUPPORTED_SOURCE,
      ErrorCode.SITE_REJECTED,
      -> FailurePhase.EXTRACT
      ErrorCode.NETWORK_LOST, ErrorCode.URL_EXPIRED, ErrorCode.RATE_LIMITED -> FailurePhase.DOWNLOAD
      else -> FailurePhase.OTHER
    }
    val redactedDetail = error.technicalDetail?.let { DiagnosticsLog.redactSensitive(it) }
    diagnosticsLog.logException("Queue", phase, error)
    updateFailureStore?.write(
      UpdateFailureStore.fromThrowable(
        phase = phase,
        throwable = error,
        taskId = task.id,
      ),
    )
    val baseMessage = error.userMessage(appContext)
    val detail = redactedDetail?.trim()?.takeIf {
      it.isNotEmpty() && !it.equals(error.code.name, ignoreCase = true)
    }
    downloadRepository.upsert(
      task.copy(
        status = DownloadStatus.FAILED,
        speedBytesPerSecond = null,
        etaSeconds = null,
        lastErrorCode = error.code.name,
        lastErrorMessage = baseMessage,
        lastErrorDetail = detail,
        updatedAt = System.currentTimeMillis(),
      ),
    )
  }

  companion object {
    /** The quality ceiling a fast-share download uses when nobody chose a format. */
    const val DEFAULT_SHARE_MAX_HEIGHT = 1080

    /** Diagnostics tag for the share timing measurement: intent arrival to queue, then to transfer. */
    const val SHARE_TIMING_TAG = "ShareTiming"

    private const val MIN_FREE_SPACE_BUFFER_BYTES = 20L * 1024L * 1024L
    private val HEIGHT_REGEX = Regex("""(\d{3,4})p""")
  }
}

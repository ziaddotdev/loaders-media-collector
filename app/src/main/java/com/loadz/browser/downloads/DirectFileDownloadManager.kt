package com.loadz.browser.downloads

import android.content.Context
import android.net.Uri
import com.loadz.browser.domain.BrowserUrlPolicy
import com.loadz.browser.engine.BrowserDownloadListener
import com.loadz.browser.engine.PendingDirectDownload
import com.loadz.core.DiagnosticsLog
import com.loadz.core.SafeNetworkGuard
import com.loadz.data.settings.SettingsDataStore
import com.loadz.domain.model.SaveLocationMode
import com.loadz.media.MediaStoreSaver
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

enum class DirectDownloadStatus {
  QUEUED,
  DOWNLOADING,
  PAUSED,
  SAVING,
  COMPLETED,
  FAILED,
  CANCELLED,
}

data class DirectDownloadTask(
  val id: String,
  val url: String,
  val fileName: String,
  val mimeType: String,
  val downloadedBytes: Long = 0L,
  val totalBytes: Long = -1L,
  val supportsRangeResume: Boolean = false,
  val status: DirectDownloadStatus = DirectDownloadStatus.QUEUED,
  val savedUri: String? = null,
  val errorMessage: String? = null,
  val targetSafUri: String? = null,
) {
  val progressFraction: Float?
    get() = if (totalBytes > 0L) (downloadedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else null
}

/**
 * Handles direct HTTP/HTTPS file downloads triggered by WebView (PDF, ZIP, APK, docs, etc.),
 * strictly isolated from yt-dlp video extraction and DownloadQueueManager.
 */
class DirectFileDownloadManager(
  context: Context,
  private val settingsDataStore: SettingsDataStore,
  private val mediaStoreSaver: MediaStoreSaver,
  private val diagnosticsLog: DiagnosticsLog,
) {
  private val appContext = context.applicationContext
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  private val client = OkHttpClient.Builder()
    .dns(SafeNetworkGuard.publicOnlyDns)
    .addNetworkInterceptor(SafeNetworkGuard.createUrlGuardInterceptor(requireHttps = false, trustedHostsOnly = false))
    .connectTimeout(20, TimeUnit.SECONDS)
    .readTimeout(45, TimeUnit.SECONDS)
    .followRedirects(true)
    .followSslRedirects(true)
    .build()

  private val stagingRoot = File(appContext.filesDir, "browser_direct_downloads")
  private val activeJobs = ConcurrentHashMap<String, Job>()

  private val _tasks = MutableStateFlow<List<DirectDownloadTask>>(emptyList())
  val tasks: StateFlow<List<DirectDownloadTask>> = _tasks.asStateFlow()

  fun startDownload(
    pending: PendingDirectDownload,
    explicitTargetSafUri: Uri? = null,
  ): String? {
    if (!BrowserUrlPolicy.isHttpOrHttps(pending.url) || !SafeNetworkGuard.isSafePublicHttpUrl(pending.url)) return null

    val id = UUID.randomUUID().toString()
    val safeName = BrowserDownloadListener.sanitizeDownloadedFileName(pending.fileName)
    val task = DirectDownloadTask(
      id = id,
      url = pending.url,
      fileName = safeName,
      mimeType = pending.mimeType,
      totalBytes = pending.contentLength,
      status = DirectDownloadStatus.QUEUED,
      targetSafUri = explicitTargetSafUri?.toString(),
    )
    _tasks.update { listOf(task) + it }
    launchTask(id, isResume = false)
    return id
  }

  fun pause(taskId: String) {
    activeJobs.remove(taskId)?.cancel()
    updateTask(taskId) { task ->
      if (task.status == DirectDownloadStatus.DOWNLOADING || task.status == DirectDownloadStatus.QUEUED) {
        task.copy(status = DirectDownloadStatus.PAUSED)
      } else {
        task
      }
    }
  }

  fun resume(taskId: String) {
    val task = _tasks.value.firstOrNull { it.id == taskId } ?: return
    if (task.status != DirectDownloadStatus.PAUSED && task.status != DirectDownloadStatus.FAILED) return
    val canResumePartial = task.supportsRangeResume && taskFile(taskId).exists() && taskFile(taskId).length() > 0L
    updateTask(taskId) { it.copy(status = DirectDownloadStatus.QUEUED, errorMessage = null) }
    launchTask(taskId, isResume = canResumePartial)
  }

  fun cancel(taskId: String) {
    activeJobs.remove(taskId)?.cancel()
    runCatching { confinedTaskDir(taskId).deleteRecursively() }
    updateTask(taskId) { it.copy(status = DirectDownloadStatus.CANCELLED) }
  }

  fun removeEntry(taskId: String) {
    activeJobs.remove(taskId)?.cancel()
    runCatching { confinedTaskDir(taskId).deleteRecursively() }
    _tasks.update { list -> list.filterNot { it.id == taskId } }
  }

  private fun confinedTaskDir(taskId: String): File {
    return SafeNetworkGuard.resolveConfinedChild(stagingRoot, taskId)
  }

  private fun taskFile(taskId: String): File {
    val dir = confinedTaskDir(taskId).apply { mkdirs() }
    return File(dir, "download.part")
  }

  private fun launchTask(taskId: String, isResume: Boolean) {
    if (activeJobs[taskId]?.isActive == true) return
    val job = scope.launch {
      executeDownload(taskId, isResume)
      activeJobs.remove(taskId)
    }
    activeJobs[taskId] = job
  }

  private suspend fun executeDownload(taskId: String, isResume: Boolean) {
    val initial = _tasks.value.firstOrNull { it.id == taskId } ?: return
    val partFile = taskFile(taskId)
    val existingBytes = if (isResume && partFile.exists()) partFile.length() else 0L
    if (!isResume && partFile.exists()) {
      partFile.delete()
    }

    updateTask(taskId) { it.copy(status = DirectDownloadStatus.DOWNLOADING, errorMessage = null) }

    try {
      val reqBuilder = Request.Builder().url(initial.url)
      if (existingBytes > 0L) {
        reqBuilder.header("Range", "bytes=$existingBytes-")
      }
      client.newCall(reqBuilder.build()).execute().use { response ->
        if (!response.isSuccessful) {
          throw IllegalStateException("HTTP ${response.code}")
        }
        val body = response.body ?: throw IllegalStateException("Empty response body")
        val isPartial206 = response.code == 206
        val acceptRanges = response.header("Accept-Ranges")?.contains("bytes", ignoreCase = true) == true
        val supportsResume = isPartial206 || acceptRanges

        val appendMode = isPartial206 && existingBytes > 0L
        if (!appendMode && existingBytes > 0L && partFile.exists()) {
          partFile.delete()
        }
        val startingOffset = if (appendMode) existingBytes else 0L
        val contentLengthHeader = body.contentLength()
        val expectedTotal = when {
          contentLengthHeader > 0L && appendMode -> startingOffset + contentLengthHeader
          contentLengthHeader > 0L -> contentLengthHeader
          else -> initial.totalBytes
        }

        updateTask(taskId) {
          it.copy(
            downloadedBytes = startingOffset,
            totalBytes = expectedTotal,
            supportsRangeResume = supportsResume,
          )
        }

        var writtenTotal = startingOffset
        var lastEmitMs = 0L
        val buffer = ByteArray(32 * 1024)
        body.byteStream().use { input ->
          FileOutputStream(partFile, appendMode).use { output ->
            while (true) {
              if (!kotlinx.coroutines.currentCoroutineContext()[Job]!!.isActive) {
                throw CancellationException("Download paused or cancelled")
              }
              val read = input.read(buffer)
              if (read == -1) break
              output.write(buffer, 0, read)
              writtenTotal += read
              val now = System.currentTimeMillis()
              if (now - lastEmitMs >= 200L) {
                lastEmitMs = now
                updateTask(taskId) {
                  it.copy(downloadedBytes = writtenTotal, totalBytes = expectedTotal)
                }
              }
            }
            output.flush()
          }
        }

        if (expectedTotal > 0L && writtenTotal != expectedTotal) {
          throw IllegalStateException("Incomplete download ($writtenTotal / $expectedTotal bytes)")
        }
        if (!partFile.exists() || partFile.length() == 0L) {
          throw IllegalStateException("Downloaded file is empty")
        }

        updateTask(taskId) {
          it.copy(
            status = DirectDownloadStatus.SAVING,
            downloadedBytes = writtenTotal,
            totalBytes = if (expectedTotal > 0L) expectedTotal else writtenTotal,
          )
        }

        val savedUri = persistDownloadedFile(initial, partFile)
        runCatching { confinedTaskDir(taskId).deleteRecursively() }
        updateTask(taskId) {
          it.copy(
            status = DirectDownloadStatus.COMPLETED,
            savedUri = savedUri,
            downloadedBytes = writtenTotal,
            totalBytes = if (expectedTotal > 0L) expectedTotal else writtenTotal,
          )
        }
        diagnosticsLog.log("BrowserDownload", "Saved direct file ${initial.fileName}")
      }
    } catch (c: CancellationException) {
      throw c
    } catch (t: Throwable) {
      val host = BrowserUrlPolicy.extractHost(initial.url) ?: "unknown"
      val safeMsg = DiagnosticsLog.redactSensitive(t.message ?: "Download failed")
      diagnosticsLog.log("BrowserDownload", "Direct download failed ($host): $safeMsg")
      updateTask(taskId) {
        it.copy(
          status = DirectDownloadStatus.FAILED,
          errorMessage = safeMsg,
        )
      }
    }
  }

  private suspend fun persistDownloadedFile(task: DirectDownloadTask, sourceFile: File): String {
    val explicitUri = task.targetSafUri?.let { Uri.parse(it) }
    if (explicitUri != null) {
      appContext.contentResolver.openOutputStream(explicitUri)?.use { out ->
        sourceFile.inputStream().use { input -> input.copyTo(out, 64 * 1024) }
        out.flush()
      } ?: throw IllegalStateException("Cannot write to selected destination")
      return explicitUri.toString()
    }

    val appSettings = settingsDataStore.currentSettings()
    val effectiveSettings = if (appSettings.saveLocationMode == SaveLocationMode.MOVIES) {
      appSettings.copy(saveLocationMode = SaveLocationMode.DOWNLOADS)
    } else {
      appSettings
    }
    val dotIdx = task.fileName.lastIndexOf('.')
    val baseName = if (dotIdx > 0) task.fileName.substring(0, dotIdx) else task.fileName
    val ext = if (dotIdx in 1 until task.fileName.lastIndex) {
      task.fileName.substring(dotIdx + 1)
    } else {
      "bin"
    }
    val saveResult = mediaStoreSaver.saveToDestination(
      sourceFile = sourceFile,
      desiredBaseName = baseName,
      containerExt = ext,
      isAudioOnly = false,
      settings = effectiveSettings,
    )
    return saveResult.getOrThrow()
  }

  private fun updateTask(taskId: String, transform: (DirectDownloadTask) -> DirectDownloadTask) {
    _tasks.update { list ->
      list.map { if (it.id == taskId) transform(it) else it }
    }
  }
}

package com.loadz

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.SystemClock
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.loadz.core.AppError
import com.loadz.core.DiagnosticsLog
import com.loadz.core.ErrorCode
import com.loadz.core.NetworkMonitor
import com.loadz.data.db.LoadersDatabase
import com.loadz.data.repository.DownloadRepository
import com.loadz.data.settings.SettingsDataStore
import com.loadz.domain.engine.DownloadEngine
import com.loadz.domain.media.MediaInspectionResult
import com.loadz.domain.media.MediaMerger
import com.loadz.domain.model.DownloadProgressEvent
import com.loadz.domain.model.DownloadRequest
import com.loadz.domain.model.DownloadStatus
import com.loadz.domain.model.EngineInfo
import com.loadz.domain.model.MediaFormatItem
import com.loadz.domain.model.MediaInfoResult
import com.loadz.download.DownloadQueueManager
import com.loadz.media.MediaStoreSaver
import java.io.File
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowNetworkCapabilities

/**
 * Covers the "fast share" queue entry: a shared link is queued before anything is extracted, it
 * carries the height cap, and the timing measurement the change is judged by is recorded.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class FastShareQueueTest {

  private fun onlineContext(): Context {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
    val activeNet = cm.activeNetwork ?: org.robolectric.shadows.ShadowNetwork.newInstance(1)
    Shadows.shadowOf(cm).setDefaultNetworkActive(true)
    val caps = ShadowNetworkCapabilities.newInstance()
    Shadows.shadowOf(caps).apply {
      addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
      addCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
      addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
      addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
    }
    Shadows.shadowOf(cm).setNetworkCapabilities(activeNet, caps)
    return context
  }

  private fun queueManager(
    context: Context,
    repo: DownloadRepository,
    settingsStore: SettingsDataStore,
    diagnostics: DiagnosticsLog,
    engine: DownloadEngine,
  ): DownloadQueueManager {
    val merger = object : MediaMerger {
      override suspend fun merge(videoFile: File, audioFile: File, outputFile: File) = Result.success(outputFile)
      override suspend fun extractAudio(sourceFile: File, outputFile: File) = Result.success(outputFile)
      override suspend fun inspect(file: File) =
        MediaInspectionResult(true, hasVideoTrack = true, hasAudioTrack = true, 30_000L, "video/mp4", 1280, 720)
      override suspend fun cleanupTemporaryFiles(taskTempDir: File) {
        taskTempDir.deleteRecursively()
      }
    }
    return DownloadQueueManager(
      context = context,
      downloadRepository = repo,
      settingsDataStore = settingsStore,
      downloadEngine = engine,
      mediaMerger = merger,
      mediaStoreSaver = MediaStoreSaver(context),
      networkMonitor = NetworkMonitor(context),
      diagnosticsLog = diagnostics,
    )
  }

  private fun blankEngine(extractionGate: CompletableDeferred<Unit>?): DownloadEngine = object : DownloadEngine {
    override suspend fun initialize() = EngineInfo(true, "2026.01.01", "0.18.1", "0.18.1", "quickjs")
    override suspend fun getEngineInfo() = initialize()
    override suspend fun refreshYtDlpVersion() = "2026.01.01"
    override suspend fun extractMedia(url: String): MediaInfoResult {
      extractionGate?.complete(Unit)
      awaitCancellation()
    }
    override suspend fun listFormats(url: String): List<MediaFormatItem> = emptyList()
    override suspend fun startDownload(
      request: DownloadRequest,
      onProgress: suspend (DownloadProgressEvent) -> Unit,
    ): Result<String> = Result.failure(AppError(ErrorCode.EXTRACT_FAILED))
    override suspend fun resume(
      request: DownloadRequest,
      onProgress: suspend (DownloadProgressEvent) -> Unit,
    ): Result<String> = Result.failure(AppError(ErrorCode.EXTRACT_FAILED))
    override suspend fun pause(taskId: String) = true
    override suspend fun cancel(taskId: String) = true
    override fun observeProgress(taskId: String): Flow<DownloadProgressEvent> = emptyFlow()
  }

  private suspend fun awaitLog(diagnostics: DiagnosticsLog, predicate: (String) -> Boolean): Boolean {
    repeat(100) {
      val lines = diagnostics.snapshot().entries.map(DiagnosticsLog::formatLine)
      if (lines.any(predicate)) return true
      kotlinx.coroutines.delay(20)
    }
    return false
  }

  @Test
  fun `fast share queues the link with a blank format and logs the timing before extracting`() = runBlocking {
    val context = onlineContext()
    val db = Room.inMemoryDatabaseBuilder(context, LoadersDatabase::class.java)
      .allowMainThreadQueries()
      .build()
    val repo = DownloadRepository(db.downloadTaskDao())
    val diagnostics = DiagnosticsLog()
    val extractionStarted = CompletableDeferred<Unit>()
    val qm = queueManager(context, repo, SettingsDataStore(context), diagnostics, blankEngine(extractionStarted))

    try {
      val result = qm.enqueueUrlImmediately(
        url = "https://example.org/watch?v=fast",
        maxHeight = DownloadQueueManager.DEFAULT_SHARE_MAX_HEIGHT,
        intentReceivedAtElapsedMs = SystemClock.elapsedRealtime(),
      )
      assertTrue(result.isSuccess)
      val taskId = result.getOrThrow()

      // The worker is blocked inside the extraction, so the record keeps the shape the fast path
      // wrote: no format id yet, which is what lets the download start without a format screen.
      extractionStarted.await()
      val queued = repo.getTask(taskId)!!
      assertEquals("", queued.selectedFormatId)
      assertEquals(DownloadStatus.EXTRACTING, queued.status)
      assertEquals("https://example.org/watch?v=fast", queued.sourceUrl)

      assertTrue(
        "the queue line should name the cap",
        // The diagnostics redactor masks a full UUID, so the queue line carries the short id.
        awaitLog(diagnostics) {
          it.contains("Fast-share enqueued ${taskId.take(8)}") &&
            it.contains("cap=1080") &&
            it.contains("preset=BEST_AVAILABLE")
        },
      )
      assertTrue(
        "the share timing must be recorded from intent arrival to the queue",
        awaitLog(diagnostics) {
          it.contains(DownloadQueueManager.SHARE_TIMING_TAG) && it.contains("intent->queued")
        },
      )
    } finally {
      db.close()
    }
  }

  @Test
  fun `fast share refuses a link that is not a URL`() = runBlocking {
    val context = onlineContext()
    val db = Room.inMemoryDatabaseBuilder(context, LoadersDatabase::class.java)
      .allowMainThreadQueries()
      .build()
    val repo = DownloadRepository(db.downloadTaskDao())
    val qm = queueManager(context, repo, SettingsDataStore(context), DiagnosticsLog(), blankEngine(null))

    try {
      val result = qm.enqueueUrlImmediately(url = "  not a link  ")
      assertTrue(result.isFailure)
      assertEquals(ErrorCode.INVALID_URL, (result.exceptionOrNull() as AppError).code)
      assertTrue(repo.allTasks.first().isEmpty())
    } finally {
      db.close()
    }
  }
}

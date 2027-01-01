package com.loadz

import android.content.Context
import android.net.Uri
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.loadz.core.AppError
import com.loadz.core.DiagnosticsLog
import com.loadz.core.ErrorCode
import com.loadz.core.Formatters
import com.loadz.core.NetworkMonitor
import com.loadz.data.db.LoadersDatabase
import com.loadz.data.repository.ComponentRepository
import com.loadz.data.repository.DownloadRepository
import com.loadz.data.settings.SettingsDataStore
import com.loadz.domain.engine.DownloadEngine
import com.loadz.engine.BundledYtDlpRestorer
import com.loadz.domain.format.FormatSelectionRules
import com.loadz.domain.media.MediaInspectionResult
import com.loadz.domain.media.MediaMerger
import com.loadz.domain.model.AppSettings
import com.loadz.domain.model.ComponentRecord
import com.loadz.domain.model.ComponentType
import com.loadz.domain.model.ComponentUpdateStatus
import com.loadz.domain.model.ComponentUpdateStrategy
import com.loadz.domain.model.ContainerPreference
import com.loadz.domain.model.DownloadProgressEvent
import com.loadz.domain.model.DownloadRequest
import com.loadz.domain.model.EngineInfo
import com.loadz.domain.model.FormatKind
import com.loadz.domain.model.MediaFormatItem
import com.loadz.domain.model.MediaInfoResult
import com.loadz.domain.model.QualityPreset
import com.loadz.domain.model.SaveLocationMode
import com.loadz.engine.YtDlpDownloadEngine
import com.loadz.media.MediaStoreSaver
import com.loadz.updates.OfficialComponentUpdateManager
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PlatformAndSecurityTest {

  private lateinit var context: Context
  private lateinit var db: LoadersDatabase
  private lateinit var componentRepository: ComponentRepository
  private lateinit var downloadRepository: DownloadRepository

  @Before
  fun setUp() {
    context = ApplicationProvider.getApplicationContext()
    db = Room.inMemoryDatabaseBuilder(context, LoadersDatabase::class.java)
      .allowMainThreadQueries()
      .build()
    componentRepository = ComponentRepository(db.componentDao())
    downloadRepository = DownloadRepository(db.downloadTaskDao())
  }

  @After
  fun tearDown() {
    db.close()
    File(context.filesDir, "updates").deleteRecursively()
    File(context.filesDir, "platform_logos").deleteRecursively()
    File(context.noBackupFilesDir, "youtubedl-android").deleteRecursively()
  }

  @Test
  fun `priority platform catalog URLs and short share links are accepted generically without domain allowlists`() {
    val platformSampleUrls = listOf(
      "https://www.tiktok.com/@creator/video/7321000000000000000",
      "https://vm.tiktok.com/ZM6abc123/",
      "https://www.pinterest.com/pin/123456789012345/",
      "https://pin.it/3AbCdEf",
      "https://www.instagram.com/reel/C5xyz12345/",
      "https://www.facebook.com/reel/987654321098765",
      "https://fb.watch/abcDEF1234/",
      "https://www.youtube.com/watch?v=dQw4w9WgXcQ",
      "https://youtu.be/dQw4w9WgXcQ",
      "https://x.com/i/status/1800000000000000000",
      "https://twitter.com/user/status/1800000000000000000",
      "https://www.reddit.com/r/videos/comments/abc123/sample_title/",
      "https://v.redd.it/xyz987654321",
      "https://vimeo.com/76979871",
      "https://www.twitch.tv/videos/2100000000",
      "https://www.snapchat.com/spotlight/W7_EDlXWTBiXAEEniNoMPwAAY",
      "https://t.me/channel_name/452",
      "https://www.dailymotion.com/video/x8abcde",
      "https://dai.ly/x8abcde",
      "https://archive.org/details/sample_media_item",
    )

    platformSampleUrls.forEach { sample ->
      assertTrue("Expected generic HTTP(S) URL acceptance for $sample", Formatters.isValidHttpUrl(sample))
      assertEquals(sample, Formatters.extractFirstHttpUrl("Shared link: $sample"))
    }
  }

  @Test
  fun `extractor error mapping distinguishes unsupported private no-format and expired links`() {
    val unsupported = AppError.fromEngineThrowable(Exception("ERROR: Unsupported URL: https://example.com/page"))
    assertEquals(ErrorCode.UNSUPPORTED_SOURCE, unsupported.code)

    val privateClip = AppError.fromEngineThrowable(Exception("ERROR: [instagram] This story is private. Sign in to continue"))
    assertEquals(ErrorCode.PRIVATE_OR_RESTRICTED, privateClip.code)

    val noVideo = AppError.fromEngineThrowable(Exception("ERROR: No video could be found in this tweet"))
    assertEquals(ErrorCode.NO_SUITABLE_FORMAT, noVideo.code)

    // A bare 403 says nothing about why it was refused, but it does say the site answered and said
    // no: it gets the site-refused sentence, not the app-failed one. The message has to say the
    // link went stale before it is reported as expired.
    val plainForbidden = AppError.fromEngineThrowable(Exception("ERROR: HTTP Error 403: Forbidden"))
    assertEquals(ErrorCode.SITE_REJECTED, plainForbidden.code)

    // An expired link outranks any wording about signing in that travels with it: signing in
    // again does not fix a stale media URL, extracting again does.
    val expired = AppError.fromEngineThrowable(
      Exception("ERROR: HTTP Error 403: Forbidden. The signed URL has expired. Sign in to continue"),
    )
    assertEquals(ErrorCode.URL_EXPIRED, expired.code)

    val noFormatsResult = FormatSelectionRules.resolvePreset(
      mediaInfo = MediaInfoResult("https://example.org/post", "x", "Text only", null, null, null, emptyList()),
      preset = QualityPreset.BEST_AVAILABLE,
      preferredContainer = ContainerPreference.AUTO,
    )
    assertNull(noFormatsResult)
  }

  @Test
  fun `manual muxed mp4 selection clears audioFormatId so muted clips pass track verification`() {
    val mutedReelMuxed = MediaFormatItem(
      formatId = "1080p",
      ext = "mp4",
      resolutionLabel = "1080p",
      height = 1080,
      width = 1920,
      fps = 30,
      vcodec = "avc1",
      acodec = "mp4a",
      tbrKbps = 2400.0,
      estimatedBytes = 8_000_000L,
      kind = FormatKind.VIDEO_WITH_AUDIO,
      formatNote = "direct mp4",
    )
    val media = MediaInfoResult(
      sourceUrl = "https://www.instagram.com/reel/abc/",
      extractorKey = "instagram",
      title = "Muted Reel",
      uploader = "creator",
      thumbnailUrl = null,
      durationSeconds = 15L,
      formats = listOf(mutedReelMuxed),
    )

    val resolved = FormatSelectionRules.resolveManual(media, mutedReelMuxed, ContainerPreference.AUTO)
    assertFalse(resolved.requiresMerge)
    assertNull(resolved.audioFormatId)
    assertEquals("1080p", resolved.videoFormatId)
  }

  @Test
  fun `app container initializes cleanly without platform logo fetching or logo directory creation`() {
    val logoDir = File(context.filesDir, "platform_logos")
    logoDir.deleteRecursively()
    val container = AppContainer(context)
    assertNotNull(container.downloadEngine)
    assertFalse("No platform_logos directory should be created at startup", logoDir.exists())
  }

  @Test
  fun `update verification rejects missing sha256 checksum mismatch and triggers auto rollback on health failure`() = runBlocking {
    var liveVersionResponse: String? = "2026.01.01"
    val fakeEngine = object : DownloadEngine {
      override suspend fun initialize() = EngineInfo(true, "2026.01.01", "0.18.1", "0.18.1", "0.18.1")
      override suspend fun getEngineInfo() = EngineInfo(true, liveVersionResponse ?: "unavailable", "0.18.1", "0.18.1", "0.18.1")
      override suspend fun refreshYtDlpVersion() = liveVersionResponse
      override suspend fun extractMedia(url: String) = error("unused")
      override suspend fun listFormats(url: String) = emptyList<MediaFormatItem>()
      override suspend fun startDownload(request: DownloadRequest, onProgress: suspend (DownloadProgressEvent) -> Unit) = Result.failure<String>(Exception("unused"))
      override suspend fun pause(taskId: String) = false
      override suspend fun resume(request: DownloadRequest, onProgress: suspend (DownloadProgressEvent) -> Unit) = Result.failure<String>(Exception("unused"))
      override suspend fun cancel(taskId: String) = false
      override fun observeProgress(taskId: String): Flow<DownloadProgressEvent> = emptyFlow()
    }

    val manager = OfficialComponentUpdateManager(
      context = context,
      componentRepository = componentRepository,
      downloadRepository = downloadRepository,
      downloadEngine = fakeEngine,
      networkMonitor = NetworkMonitor(context),
      diagnosticsLog = DiagnosticsLog(),
      bundledRestorer = BundledYtDlpRestorer(context, DiagnosticsLog()),
    )
    manager.seedInitialComponentsIfNeeded()

    // Bundled components remain APP_RELEASE_BUNDLED and refuse runtime update calls
    val bundled = componentRepository.getById(OfficialComponentUpdateManager.ID_FFMPEG)!!
    assertEquals(ComponentUpdateStrategy.APP_RELEASE_BUNDLED, bundled.updateStrategy)
    assertTrue(manager.applyUpdate(OfficialComponentUpdateManager.ID_FFMPEG).isFailure)

    // Stage a valid yt-dlp zip payload (> 100KB)
    val stageDir = File(context.filesDir, "updates/staging/${OfficialComponentUpdateManager.ID_YT_DLP}").apply { mkdirs() }
    val stagedFile = File(stageDir, "staged_update.bin")
    val payload = byteArrayOf(0x50, 0x4B, 0x03, 0x04) + ByteArray(110_000) { 0x41 }
    stagedFile.writeBytes(payload)
    val realSha = OfficialComponentUpdateManager.computeSha256(stagedFile)

    // Case 1: missing checksum must FAIL verification
    val existingYt = componentRepository.getById(OfficialComponentUpdateManager.ID_YT_DLP)!!
    componentRepository.upsert(
      existingYt.copy(
        latestKnownVersion = "2026.12.14",
        updateStatus = ComponentUpdateStatus.UPDATE_AVAILABLE,
        checksum = null,
      ),
    )
    val missingShaRes = manager.verifyUpdate(OfficialComponentUpdateManager.ID_YT_DLP)
    assertTrue(missingShaRes.isFailure)
    assertFalse(stagedFile.exists())

    // Case 2: valid payload + matching SHA-256 passes verifyUpdate, then fails post-update health check -> auto rollback
    val activeDir = File(context.noBackupFilesDir, "youtubedl-android/yt-dlp").apply { mkdirs() }
    val currentYtFile = File(activeDir, "yt-dlp")
    currentYtFile.writeBytes(byteArrayOf('#'.code.toByte(), '!'.code.toByte()) + ByteArray(110_000) { 0x42 })
    val previousSha = OfficialComponentUpdateManager.computeSha256(currentYtFile)

    stagedFile.writeBytes(payload)
    componentRepository.upsert(
      existingYt.copy(
        installedVersion = "2026.01.01",
        latestKnownVersion = "2026.12.14",
        updateStatus = ComponentUpdateStatus.UPDATE_AVAILABLE,
        checksum = realSha,
      ),
    )
    assertTrue(manager.verifyUpdate(OfficialComponentUpdateManager.ID_YT_DLP).isSuccess)

    // Simulate broken new version on refreshYtDlpVersion() while restoring works on rollback
    var calls = 0
    val rollbackTestingEngine = object : DownloadEngine by fakeEngine {
      override suspend fun refreshYtDlpVersion(): String? {
        calls++
        return if (calls == 1) null else "2026.01.01"
      }
    }
    val rollbackManager = OfficialComponentUpdateManager(
      context = context,
      componentRepository = componentRepository,
      downloadRepository = downloadRepository,
      downloadEngine = rollbackTestingEngine,
      networkMonitor = NetworkMonitor(context),
      diagnosticsLog = DiagnosticsLog(),
      bundledRestorer = BundledYtDlpRestorer(context, DiagnosticsLog()),
    )
    val applyRes = rollbackManager.applyUpdate(OfficialComponentUpdateManager.ID_YT_DLP)
    assertTrue(applyRes.isFailure)
    assertEquals(previousSha, OfficialComponentUpdateManager.computeSha256(currentYtFile))
    assertTrue(rollbackManager.autoRollbackNotice.first())
    val restoredComp = componentRepository.getById(OfficialComponentUpdateManager.ID_YT_DLP)!!
    assertEquals("2026.01.01", restoredComp.installedVersion)
    assertFalse(restoredComp.canRollback)
  }

  @Test
  fun `default save location is MOVIES so videos appear in device gallery and file manager`() = runBlocking {
    assertEquals(SaveLocationMode.MOVIES, AppSettings().saveLocationMode)
    val dataStore = SettingsDataStore(context)
    assertEquals(SaveLocationMode.MOVIES, dataStore.currentSettings().saveLocationMode)
  }

  @Test
  fun `media store saver copies local saved media to chosen destination URI`() = runBlocking {
    val tempDir = File(context.cacheDir, "media_copy_test").apply {
      deleteRecursively()
      mkdirs()
    }
    try {
      val srcFile = File(tempDir, "source_clip.mp4")
      val dstFile = File(tempDir, "exported_clip.mp4")
      val sampleBytes = byteArrayOf(0x00, 0x00, 0x00, 0x18, 0x66, 0x74, 0x79, 0x70) + ByteArray(256) { 0x33 }
      srcFile.writeBytes(sampleBytes)

      val saver = MediaStoreSaver(context)
      val copyRes = saver.copySavedMediaToUri(Uri.fromFile(srcFile).toString(), Uri.fromFile(dstFile))
      assertTrue(copyRes.isSuccess)
      assertTrue(dstFile.exists())
      assertEquals(sampleBytes.toList(), dstFile.readBytes().toList())

      val missingRes = saver.copySavedMediaToUri(
        Uri.fromFile(File(tempDir, "missing.mp4")).toString(),
        Uri.fromFile(dstFile),
      )
      assertTrue(missingRes.isFailure)
    } finally {
      tempDir.deleteRecursively()
    }
  }

  @Test
  fun `download engine rescues audio extraction and unmerged video plus audio streams cleanly`() = runBlocking {
    val tempRoot = File(context.cacheDir, "engine_finalize_test").apply {
      deleteRecursively()
      mkdirs()
    }
    try {
      var extractCalls = 0
      var mergeCalls = 0
      val fakeMerger = object : MediaMerger {
        override suspend fun merge(videoFile: File, audioFile: File, outputFile: File): Result<File> {
          mergeCalls++
          outputFile.writeBytes(byteArrayOf(1, 2, 3, 4))
          return Result.success(outputFile)
        }

        override suspend fun extractAudio(sourceFile: File, outputFile: File): Result<File> {
          extractCalls++
          outputFile.writeBytes(byteArrayOf(5, 6, 7, 8))
          return Result.success(outputFile)
        }

        override suspend fun inspect(file: File): MediaInspectionResult {
          val n = file.name
          return when {
            "f137" in n -> MediaInspectionResult(true, hasVideoTrack = true, hasAudioTrack = false, 1000L, "video/mp4", 1920, 1080)
            "f140" in n -> MediaInspectionResult(true, hasVideoTrack = false, hasAudioTrack = true, 1000L, "audio/mp4", null, null)
            n.endsWith(".m4a") -> MediaInspectionResult(true, hasVideoTrack = false, hasAudioTrack = true, 1000L, "audio/mp4", null, null)
            else -> MediaInspectionResult(true, hasVideoTrack = true, hasAudioTrack = true, 1000L, "video/mp4", 1920, 1080)
          }
        }

        override suspend fun cleanupTemporaryFiles(taskTempDir: File) {
          taskTempDir.deleteRecursively()
        }
      }

      val engineDiagnostics = DiagnosticsLog()
      val engine = YtDlpDownloadEngine(
        process = testEngineProcess(context),
        cookieStore = testCookieProvider(context, engineDiagnostics),
        diagnosticsLog = engineDiagnostics,
        paths = testEnginePaths(context),
        mediaMerger = fakeMerger,
      )

      // 1. Audio-only downloaded as muxed .mp4 -> triggers extractAudio to media.m4a
      val audioDir = File(tempRoot, "audio_case").apply { mkdirs() }
      File(audioDir, "media.mp4").writeBytes(ByteArray(128) { 1 })
      val audioReq = DownloadRequest(
        taskId = "t-audio",
        sourceUrl = "https://example.org/v1",
        title = "Clip",
        extractorKey = "tiktok",
        thumbnailUrl = null,
        durationSeconds = 10L,
        preset = QualityPreset.AUDIO_ONLY,
        selectedFormatId = "0",
        videoFormatId = null,
        audioFormatId = "0",
        container = "m4a",
        outputFileName = "clip",
        estimatedTotalBytes = 128L,
        requiresMerge = true,
        isAudioOnly = true,
        tempDirPath = audioDir.absolutePath,
        isResume = false,
        qualityLabel = "Audio (M4A)",
      )
      val audioRes = engine.finalizeProducedMedia(audioReq, audioDir) {}
      assertTrue(audioRes.isSuccess)
      assertEquals(1, extractCalls)
      assertTrue(audioRes.getOrThrow().endsWith("media.m4a"))

      // 2. Unmerged video + audio tracks -> ignores half-baked media.temp.mp4 and merges via fakeMerger
      val mergeDir = File(tempRoot, "merge_case").apply { mkdirs() }
      File(mergeDir, "media.temp.mp4").writeBytes(ByteArray(32) { 9 })
      File(mergeDir, "media.f137.mp4").writeBytes(ByteArray(256) { 2 })
      File(mergeDir, "media.f140.m4a").writeBytes(ByteArray(64) { 3 })
      val mergeReq = audioReq.copy(
        taskId = "t-merge",
        preset = QualityPreset.BEST_AVAILABLE,
        selectedFormatId = "137+140",
        videoFormatId = "137",
        audioFormatId = "140",
        container = "mp4",
        isAudioOnly = false,
        requiresMerge = true,
        tempDirPath = mergeDir.absolutePath,
        qualityLabel = "1080p · MP4",
      )
      val mergeRes = engine.finalizeProducedMedia(mergeReq, mergeDir) {}
      assertTrue(mergeRes.isSuccess)
      assertEquals(1, mergeCalls)
      assertTrue(mergeRes.getOrThrow().endsWith("media.mp4"))

      // 3. Single video-only track when merged audio was expected -> fails with VERIFY_FAILED
      val missingAudioDir = File(tempRoot, "missing_audio_case").apply { mkdirs() }
      File(missingAudioDir, "media.f137.mp4").writeBytes(ByteArray(256) { 2 })
      val missingAudioRes = engine.finalizeProducedMedia(mergeReq, missingAudioDir) {}
      assertTrue(missingAudioRes.isFailure)
      assertEquals(ErrorCode.VERIFY_FAILED, (missingAudioRes.exceptionOrNull() as AppError).code)
    } finally {
      tempRoot.deleteRecursively()
    }
  }
}

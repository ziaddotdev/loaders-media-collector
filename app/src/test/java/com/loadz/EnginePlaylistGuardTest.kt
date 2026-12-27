package com.loadz

import androidx.test.core.app.ApplicationProvider
import com.loadz.core.DiagnosticsLog
import com.loadz.domain.media.MediaInspectionResult
import com.loadz.domain.format.PlaylistAndSubtitleRules
import com.loadz.domain.media.MediaMerger
import com.loadz.domain.model.DownloadRequest
import com.loadz.domain.model.QualityPreset
import com.loadz.engine.YtDlpDownloadEngine
import com.loadz.engine.pinterest.PinterestFeatureConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

/**
 * Guards the two engine-level decisions behind the X and Pinterest reports.
 *
 * The engine cannot reach the network from a JVM test, so these assert the exact command line that
 * goes to yt-dlp. What each option does to a real post was checked against the bundled yt-dlp
 * version outside the test suite; see the commit message.
 */
@RunWith(RobolectricTestRunner::class)
class EnginePlaylistGuardTest {

  private val unusedMerger = object : MediaMerger {
    override suspend fun merge(videoFile: File, audioFile: File, outputFile: File): Result<File> =
      Result.success(outputFile)

    override suspend fun extractAudio(sourceFile: File, outputFile: File): Result<File> =
      Result.success(outputFile)

    override suspend fun inspect(file: File): MediaInspectionResult =
      MediaInspectionResult(true, hasVideoTrack = true, hasAudioTrack = true, 1000L, "video/mp4", 1920, 1080)

    override suspend fun cleanupTemporaryFiles(taskTempDir: File) {
      taskTempDir.deleteRecursively()
    }
  }

  private fun engine(): YtDlpDownloadEngine {
    val context = ApplicationProvider.getApplicationContext<android.content.Context>()
    val diagnostics = DiagnosticsLog()
    return YtDlpDownloadEngine(
      process = testEngineProcess(context),
      cookieStore = testCookieProvider(context, diagnostics),
      diagnosticsLog = diagnostics,
      mediaMerger = unusedMerger,
      paths = testEnginePaths(context),
    )
  }

  private fun DownloadRequest.commandLine(): List<String> = engine().buildDownloadRequest(
    request = this,
    formatSelector = selectedFormatId,
    outputTemplate = "%(id)s.%(ext)s",
    concurrentFragments = 4,
    useFallbackYoutubeClients = false,
  ).arguments

  private fun valueOf(command: List<String>, option: String): String? {
    val index = command.indexOf(option)
    return if (index >= 0 && index + 1 < command.size) command[index + 1] else null
  }

  @Test
  fun `extract request leaves a playlist link alone so its entries can be listed`() {
    val command = engine()
      .buildExtractRequest("https://x.com/SpaceX/status/2135491927021932996", useFallbackYoutubeClients = false)
      .arguments

    assertFalse(command.contains("--playlist-items"))
    assertTrue(command.contains("--no-playlist"))
    assertTrue(command.contains("--no-warnings"))
  }

  @Test
  fun `download request writes one file per task for a multi-video post`() {
    val command = downloadRequest().commandLine()

    assertEquals("1", valueOf(command, "--playlist-items"))
    assertEquals("http-25128", valueOf(command, "-f"))
    assertTrue(command.contains("--no-playlist"))
  }

  @Test
  fun `a real playlist link keeps its playlist on download`() {
    val command = downloadRequest("https://www.youtube.com/watch?v=aqz-KE-bpKQ&list=PL1234567890").commandLine()

    assertFalse(command.contains("--playlist-items"))
  }

  @Test
  fun `pinterest is not paused by default`() {
    assertFalse(PinterestFeatureConfig.isTemporarilyPaused)
  }

  private fun downloadRequest(
    sourceUrl: String = "https://x.com/SpaceX/status/2135491927021932996",
  ) = DownloadRequest(
    taskId = "t-x-multi",
    sourceUrl = sourceUrl,
    title = "SpaceX clip",
    extractorKey = "twitter",
    thumbnailUrl = null,
    durationSeconds = 20L,
    preset = QualityPreset.BEST_AVAILABLE,
    selectedFormatId = "http-25128",
    videoFormatId = "http-25128",
    audioFormatId = null,
    container = "mp4",
    outputFileName = "spacex",
    estimatedTotalBytes = 30_000_000L,
    requiresMerge = false,
    isAudioOnly = false,
    tempDirPath = File("build/tmp/engine-playlist-guard").apply { mkdirs() }.absolutePath,
    isResume = false,
  )

  @Test
  fun `download request fetches the item the user picked from a multi-video post`() {
    val request = DownloadRequest(
      taskId = "task-pick",
      sourceUrl = "https://x.com/SpaceX/status/2135491927021932996",
      title = "Second video of the post",
      extractorKey = "twitter",
      thumbnailUrl = null,
      durationSeconds = 19L,
      preset = QualityPreset.BEST_AVAILABLE,
      selectedFormatId = "bv*+ba/b",
      videoFormatId = null,
      audioFormatId = null,
      container = "mp4",
      outputFileName = "second.mp4",
      estimatedTotalBytes = null,
      requiresMerge = true,
      isAudioOnly = false,
      tempDirPath = "/tmp/loaders-test",
      playlistItemIndex = 2,
    )

    val command = request.commandLine()

    assertEquals("2", valueOf(command, "--playlist-items"))
    assertTrue(command.contains("--no-playlist"))
  }

  @Test
  fun `a multi-video post keeps its url-less entries so the picker can list them`() {
    val json = """
      {"_type":"playlist","id":"2135491927021932996","title":"SpaceX post","entries":[
        {"id":"2135491390318530560","title":"SpaceX clip one"},
        {"id":"2135491462829576192","title":"SpaceX clip two"}
      ]}
    """.trimIndent()

    val playlist = PlaylistAndSubtitleRules.parsePlaylistJson(
      rawJson = json,
      sourceUrl = "https://x.com/SpaceX/status/2135491927021932996",
      keepEntriesWithoutUrl = true,
    )

    assertEquals(2, playlist.entries.size)
    assertEquals(listOf(1, 2), playlist.entries.map { it.index })
    assertTrue(playlist.entries.all { it.url.isBlank() })
    assertEquals("SpaceX clip one", playlist.entries.first().title)
  }

  @Test
  fun `a real playlist link still drops entries it cannot address`() {
    val json = """
      {"_type":"playlist","id":"PL123","title":"Board","entries":[
        {"id":"abc","title":"Pinned without a link"}
      ]}
    """.trimIndent()

    val playlist = PlaylistAndSubtitleRules.parsePlaylistJson(
      rawJson = json,
      sourceUrl = "https://www.pinterest.com/board/",
    )

    assertTrue(playlist.entries.isEmpty())
  }

}

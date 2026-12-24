package com.loadz

import com.loadz.domain.format.PlaylistAndSubtitleRules
import com.loadz.domain.model.DownloadStatus
import com.loadz.domain.model.DownloadTaskRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaylistAndSubtitleRulesTest {

  @Test
  fun dedicatedPlaylistUrlDetection_handlesPlaylistAndWatchWithList() {
    assertTrue(PlaylistAndSubtitleRules.isDedicatedPlaylistUrl("https://www.youtube.com/playlist?list=PL1234567890"))
    assertFalse(PlaylistAndSubtitleRules.isDedicatedPlaylistUrl("https://www.youtube.com/watch?v=abc123&list=PL1234567890"))
    assertTrue(PlaylistAndSubtitleRules.hasPlaylistParam("https://www.youtube.com/watch?v=abc123&list=PL1234567890"))
    assertFalse(PlaylistAndSubtitleRules.hasPlaylistParam("https://www.youtube.com/watch?v=abc123&list=RDabc12345678"))
    assertFalse(PlaylistAndSubtitleRules.isDedicatedPlaylistUrl("https://www.youtube.com/watch?v=abc123&list=RDabc12345678"))
  }

  @Test
  fun resolveSubtitleInfo_prefersManualArabicThenAutoArabicThenManualEnglishThenAutoEnglish() {
    val manualAr = PlaylistAndSubtitleRules.resolveSubtitleInfo(
      manualKeys = listOf("en", "ar-EG", "live_chat"),
      autoKeys = listOf("ar", "en"),
    )
    assertTrue(manualAr.hasArabic)
    assertTrue(manualAr.hasEnglish)
    assertFalse(manualAr.isArabicAutoOnly)
    assertEquals("ar-EG", manualAr.preferredLanguageTag)
    assertFalse(manualAr.availableLanguages.contains("live_chat"))

    val autoAr = PlaylistAndSubtitleRules.resolveSubtitleInfo(
      manualKeys = listOf("en"),
      autoKeys = listOf("ar"),
    )
    assertTrue(autoAr.hasArabic)
    assertTrue(autoAr.isArabicAutoOnly)
    assertEquals("ar", autoAr.preferredLanguageTag)

    val manualEn = PlaylistAndSubtitleRules.resolveSubtitleInfo(
      manualKeys = listOf("en-US", "fr"),
      autoKeys = listOf("en"),
    )
    assertFalse(manualEn.hasArabic)
    assertTrue(manualEn.hasEnglish)
    assertFalse(manualEn.isEnglishAutoOnly)
    assertEquals("en-US", manualEn.preferredLanguageTag)

    val autoEn = PlaylistAndSubtitleRules.resolveSubtitleInfo(
      manualKeys = listOf("fr"),
      autoKeys = listOf("en-orig"),
    )
    assertTrue(autoEn.hasEnglish)
    assertTrue(autoEn.isEnglishAutoOnly)
    assertEquals("en-orig", autoEn.preferredLanguageTag)

    val none = PlaylistAndSubtitleRules.resolveSubtitleInfo(
      manualKeys = listOf("fr", "live_chat"),
      autoKeys = listOf("de"),
    )
    assertFalse(none.hasSupportedSubtitle)
    assertNull(none.preferredLanguageTag)
  }

  @Test
  fun parsePlaylistJson_skipsDeletedAndPrivateVideosAndBuildsUrlsAndThumbs() {
    val raw = """
      {
        "id": "PL_TEST",
        "title": "My List",
        "uploader": "Channel X",
        "extractor_key": "YoutubeTab",
        "entries": [
          {"id": "vid1", "title": "First Video", "duration": 125.0, "ie_key": "Youtube"},
          {"id": "vid2", "title": "[Deleted video]", "ie_key": "Youtube"},
          {"id": "vid3", "title": "[Private video]", "ie_key": "Youtube"},
          {"id": "vid4", "title": "Second Video", "duration": 60.0, "ie_key": "Youtube", "thumbnail": "https://example.org/t.jpg"}
        ]
      }
    """.trimIndent()

    val parsed = PlaylistAndSubtitleRules.parsePlaylistJson(raw, "https://www.youtube.com/playlist?list=PL_TEST")
    assertEquals("PL_TEST", parsed.playlistId)
    assertEquals("My List", parsed.title)
    assertEquals("Channel X", parsed.uploader)
    assertEquals(2, parsed.entries.size)
    assertEquals("https://www.youtube.com/watch?v=vid1", parsed.entries[0].url)
    assertEquals("https://i.ytimg.com/vi/vid1/hqdefault.jpg", parsed.entries[0].thumbnailUrl)
    assertEquals(1, parsed.entries[0].index)
    assertEquals("https://example.org/t.jpg", parsed.entries[1].thumbnailUrl)
    assertEquals(2, parsed.entries[1].index)
  }

  @Test
  fun parseSingleVideoJson_extractsFormatsAndSubtitles() {
    val raw = """
      {
        "id": "v1",
        "title": "Demo",
        "extractor_key": "Youtube",
        "duration": 90.0,
        "formats": [
          {"format_id": "22", "ext": "mp4", "height": 720, "width": 1280, "vcodec": "avc1", "acodec": "mp4a", "filesize": 1000000}
        ],
        "subtitles": {"ar": [{"ext": "vtt"}]},
        "automatic_captions": {"en": [{"ext": "vtt"}], "live_chat": []}
      }
    """.trimIndent()

    val media = PlaylistAndSubtitleRules.parseSingleVideoJson(raw, "https://www.youtube.com/watch?v=v1")
    assertEquals("Demo", media?.title)
    assertEquals(1, media?.formats?.size)
    assertEquals("ar", media?.subtitleInfo?.preferredLanguageTag)
    assertFalse(media?.subtitleInfo?.isArabicAutoOnly ?: true)
  }

  @Test
  fun computePlaylistSummaries_calculatesCountsAndActionsAccurately() {
    val tasks = listOf(
      sampleTask("1", "PL1", "Course", DownloadStatus.COMPLETED, 100f, 10L),
      sampleTask("2", "PL1", "Course", DownloadStatus.DOWNLOADING, 50f, 20L),
      sampleTask("3", "PL1", "Course", DownloadStatus.PAUSED, 30f, 15L),
      sampleTask("4", "PL1", "Course", DownloadStatus.FAILED, 0f, 12L),
      sampleTask("5", null, null, DownloadStatus.COMPLETED, 100f, 30L),
    )

    val summaries = PlaylistAndSubtitleRules.computePlaylistSummaries(tasks)
    assertEquals(1, summaries.size)
    val s = summaries.first()
    assertEquals("PL1", s.playlistId)
    assertEquals("Course", s.title)
    assertEquals(4, s.total)
    assertEquals(1, s.completed)
    assertEquals(3, s.remaining)
    assertEquals(2, s.pausedOrStopped)
    assertEquals(1, s.active)
    assertTrue(s.canPauseAll)
    assertTrue(s.canResumeAll)
    assertEquals(45f, s.progressPercent, 0.01f)
  }

  private fun sampleTask(
    id: String,
    playlistId: String?,
    playlistTitle: String?,
    status: DownloadStatus,
    progress: Float,
    updatedAt: Long,
  ) = DownloadTaskRecord(
    id = id,
    sourceUrl = "https://www.youtube.com/watch?v=$id",
    extractorKey = "youtube",
    title = "Task $id",
    thumbnailUrl = null,
    durationSeconds = 60L,
    selectedFormatId = "22",
    videoFormatId = "22",
    audioFormatId = null,
    container = "mp4",
    qualityLabel = "720p",
    isAudioOnly = false,
    requiresMerge = false,
    outputFileName = "task_$id",
    temporaryFilePath = "/tmp/$id",
    finalUri = null,
    status = status,
    progressPercent = progress,
    downloadedBytes = 0L,
    estimatedTotalBytes = 100L,
    speedBytesPerSecond = null,
    etaSeconds = null,
    supportsResume = true,
    createdAt = updatedAt,
    updatedAt = updatedAt,
    lastErrorCode = null,
    lastErrorMessage = null,
    playlistId = playlistId,
    playlistTitle = playlistTitle,
  )
}

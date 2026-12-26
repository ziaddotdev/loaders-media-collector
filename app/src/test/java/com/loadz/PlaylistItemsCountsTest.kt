package com.loadz

import com.loadz.domain.model.DownloadStatus
import com.loadz.domain.model.DownloadTaskRecord
import com.loadz.ui.screens.downloads.playlistItemsCounts
import org.junit.Assert.assertEquals
import org.junit.Test

/** The playlist sheet reports what the user cares about: how many items are done and how many failed. */
class PlaylistItemsCountsTest {

  private fun task(id: String, index: Int, status: DownloadStatus) = DownloadTaskRecord(
    id = id,
    sourceUrl = "https://www.youtube.com/playlist?list=PL123",
    extractorKey = "youtube",
    title = "Item $index",
    thumbnailUrl = null,
    durationSeconds = 60L,
    selectedFormatId = "22",
    videoFormatId = "22",
    audioFormatId = null,
    container = "mp4",
    qualityLabel = "720p",
    isAudioOnly = false,
    requiresMerge = false,
    outputFileName = "item-$index.mp4",
    temporaryFilePath = "",
    finalUri = "content://media/external/downloads/$index",
    status = status,
    progressPercent = if (status == DownloadStatus.COMPLETED) 100f else 40f,
    downloadedBytes = 1024L,
    estimatedTotalBytes = 4096L,
    speedBytesPerSecond = null,
    etaSeconds = null,
    supportsResume = true,
    createdAt = 0L,
    updatedAt = 0L,
    lastErrorCode = null,
    lastErrorMessage = null,
    playlistId = "PL123",
    playlistTitle = "Test playlist",
    playlistIndex = index,
  )

  @Test
  fun `counts done items and stopped items out of the whole playlist`() {
    val items = listOf(
      task("a", 1, DownloadStatus.COMPLETED),
      task("b", 2, DownloadStatus.COMPLETED),
      task("c", 3, DownloadStatus.DOWNLOADING),
      task("d", 4, DownloadStatus.FAILED),
      task("e", 5, DownloadStatus.RESUME_UNSUPPORTED),
    )

    val counts = playlistItemsCounts(items)

    assertEquals(2, counts.completed)
    assertEquals(5, counts.total)
    assertEquals(2, counts.failed)
  }

  @Test
  fun `an empty playlist counts as zero without failing`() {
    val counts = playlistItemsCounts(emptyList())

    assertEquals(0, counts.completed)
    assertEquals(0, counts.total)
    assertEquals(0, counts.failed)
  }
}

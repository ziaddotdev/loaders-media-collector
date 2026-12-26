package com.loadz

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import com.loadz.domain.model.DownloadStatus
import com.loadz.domain.model.DownloadTaskRecord
import com.loadz.ui.components.DownloadTaskCard
import com.loadz.ui.theme.LoadersTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The completed-download card leads with an in-app play button, and the way to another app
 * stays available in the overflow menu instead of replacing it.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class InAppPlayerCardTest {

  @get:Rule
  val composeTestRule = createComposeRule()

  private fun completedTask(): DownloadTaskRecord = DownloadTaskRecord(
    id = "task-1",
    sourceUrl = "https://x.com/example/status/1",
    extractorKey = "twitter",
    title = "Test clip",
    thumbnailUrl = null,
    durationSeconds = 12L,
    selectedFormatId = "bv*+ba",
    videoFormatId = null,
    audioFormatId = null,
    container = "mp4",
    qualityLabel = "720p",
    isAudioOnly = false,
    requiresMerge = true,
    outputFileName = "test-clip.mp4",
    temporaryFilePath = "",
    finalUri = "content://media/external/video/media/1",
    status = DownloadStatus.COMPLETED,
    progressPercent = 100f,
    downloadedBytes = 1024L,
    estimatedTotalBytes = 1024L,
    speedBytesPerSecond = null,
    etaSeconds = null,
    supportsResume = true,
    createdAt = 0L,
    updatedAt = 0L,
    lastErrorCode = null,
    lastErrorMessage = null,
  )

  @Test
  fun `completed card plays in app and keeps external open in the overflow menu`() {
    var playCalls = 0
    var externalCalls = 0

    composeTestRule.setContent {
      LoadersTheme {
        DownloadTaskCard(
          task = completedTask(),
          onPause = {},
          onResume = {},
          onRetry = {},
          onCancel = {},
          onOpen = { playCalls++ },
          onShare = {},
          onRequestDelete = {},
          onOpenExternally = { externalCalls++ },
        )
      }
    }

    composeTestRule.onNodeWithTag("play_button_task-1").assertIsDisplayed().performClick()
    composeTestRule.runOnIdle { assertEquals(1, playCalls) }
    composeTestRule.runOnIdle { assertEquals(0, externalCalls) }

    composeTestRule.onNodeWithTag("task_more_button_task-1").performClick()
    composeTestRule.onNodeWithTag("open_external_button_task-1").assertIsDisplayed().performClick()
    composeTestRule.runOnIdle { assertEquals(1, externalCalls) }
    composeTestRule.runOnIdle { assertEquals(1, playCalls) }
  }
}

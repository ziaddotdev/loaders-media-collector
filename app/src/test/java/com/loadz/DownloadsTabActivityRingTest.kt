package com.loadz

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.test.core.app.ApplicationProvider
import com.loadz.core.LocalizedAppWrapper
import com.loadz.domain.model.LanguagePreference
import com.loadz.ui.theme.LoadersTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DownloadsTabActivityRingTest {

  @get:Rule
  val composeTestRule = createComposeRule()

  @Test
  fun `downloads tab swaps icon for activity ring and formats counts accurately`() {
    val app = ApplicationProvider.getApplicationContext<LoadersApplication>()
    var activeCount by mutableIntStateOf(0)

    composeTestRule.setContent {
      LocalizedAppWrapper(language = LanguagePreference.ENGLISH) {
        LoadersTheme {
          LoadersAppShell(
            container = app.container,
            activeDownloadCount = activeCount,
            openDownloadsRequested = false,
            onOpenDownloadsConsumed = {},
            reduceMotion = true,
          )
        }
      }
    }

    composeTestRule.waitForIdle()
    // Idle: no ring, no count
    composeTestRule.onNodeWithTag("nav_downloads").assertIsDisplayed()
    composeTestRule.onNodeWithTag("downloads_activity_ring", useUnmergedTree = true).assertDoesNotExist()
    composeTestRule.onNodeWithTag("downloads_activity_count", useUnmergedTree = true).assertDoesNotExist()

    // 1 running job
    activeCount = 1
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("downloads_activity_ring", useUnmergedTree = true).assertIsDisplayed()
    composeTestRule.onNodeWithTag("downloads_activity_count", useUnmergedTree = true).assertTextEquals("1")

    // 9 running jobs
    activeCount = 9
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("downloads_activity_count", useUnmergedTree = true).assertTextEquals("9")

    // 10 running jobs (two digits)
    activeCount = 10
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("downloads_activity_count", useUnmergedTree = true).assertTextEquals("10")

    // 99 running jobs (two digits)
    activeCount = 99
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("downloads_activity_count", useUnmergedTree = true).assertTextEquals("99")

    // Above 99 -> 99+
    activeCount = 120
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("downloads_activity_count", useUnmergedTree = true).assertTextEquals("99+")

    // Last job finishes -> ring gone immediately
    activeCount = 0
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("downloads_activity_ring", useUnmergedTree = true).assertDoesNotExist()
    composeTestRule.onNodeWithTag("downloads_activity_count", useUnmergedTree = true).assertDoesNotExist()
  }
}

package com.loadz

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.loadz.browser.domain.BrowserBookmarkItem
import com.loadz.browser.domain.BrowserUrlPolicy
import com.loadz.browser.ui.BrowserAddressBar
import com.loadz.browser.ui.BrowserHomeContent
import com.loadz.core.AppLicenseInfo
import com.loadz.core.AppLicenseVariant
import com.loadz.core.AppLinkParser
import com.loadz.core.IncomingNavigationTarget
import com.loadz.core.LocalizedAppWrapper
import com.loadz.core.SafeNetworkGuard
import com.loadz.domain.model.AppSettings
import com.loadz.domain.model.DownloadStatus
import com.loadz.domain.model.DownloadTaskRecord
import com.loadz.domain.model.FormatKind
import com.loadz.domain.model.LanguagePreference
import com.loadz.domain.model.MediaFormatItem
import com.loadz.domain.model.MediaInfoResult
import com.loadz.ui.components.AppLicenseDialog
import com.loadz.ui.components.FormatSelectionSheetContent
import com.loadz.ui.screens.downloads.DownloadsScreenContent
import com.loadz.ui.screens.downloads.DownloadsUiState
import com.loadz.ui.screens.home.HomeScreenContent
import com.loadz.ui.screens.home.HomeUiState
import com.loadz.ui.screens.home.SharedLocalFileItem
import com.loadz.ui.screens.home.SharedLocalMediaUiState
import com.loadz.ui.screens.settings.SettingsScreenContent
import com.loadz.ui.screens.settings.SettingsUiState
import com.loadz.ui.theme.LoadersTheme
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.performScrollToNode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.net.InetAddress

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ProductionHardeningAndAppLinksTest {

  @get:Rule
  val composeTestRule = createComposeRule()

  @Test
  fun `applicationId and manifest package resolve to com ziadev loaders`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    assertEquals("com.ziadev.loaders", BuildConfig.APPLICATION_ID)
    assertEquals("com.ziadev.loaders", context.packageName)
  }

  @Test
  fun `app link parser routes verified app links and blocks dangerous or local SSRF targets`() {
    val appLinkAnalyze = Intent(
      Intent.ACTION_VIEW,
      Uri.parse("https://loaders.ziadev.com/open?url=https%3A%2F%2Fwww.youtube.com%2Fwatch%3Fv%3DdQw4w9WgXcQ"),
    )
    assertEquals(
      IncomingNavigationTarget.AnalyzeMediaUrl("https://www.youtube.com/watch?v=dQw4w9WgXcQ"),
      AppLinkParser.parseIncomingIntent(appLinkAnalyze),
    )

    val liveAppLinkAnalyze = Intent(
      Intent.ACTION_VIEW,
      Uri.parse("https://ziad.devs.li/open?url=https%3A%2F%2Fwww.youtube.com%2Fwatch%3Fv%3DdQw4w9WgXcQ"),
    )
    assertEquals(
      IncomingNavigationTarget.AnalyzeMediaUrl("https://www.youtube.com/watch?v=dQw4w9WgXcQ"),
      AppLinkParser.parseIncomingIntent(liveAppLinkAnalyze),
    )

    val loadersSiteAnalyze = Intent(
      Intent.ACTION_VIEW,
      Uri.parse("https://loaders.ziad.devs.li/open?url=https%3A%2F%2Fwww.youtube.com%2Fwatch%3Fv%3DdQw4w9WgXcQ"),
    )
    assertEquals(
      IncomingNavigationTarget.AnalyzeMediaUrl("https://www.youtube.com/watch?v=dQw4w9WgXcQ"),
      AppLinkParser.parseIncomingIntent(loadersSiteAnalyze),
    )

    val liveAppLinkSearch = Intent(Intent.ACTION_VIEW, Uri.parse("https://ziad.devs.li/search?q=kotlin%20compose"))
    assertEquals(
      IncomingNavigationTarget.SearchInBrowser("kotlin compose"),
      AppLinkParser.parseIncomingIntent(liveAppLinkSearch),
    )

    val liveAppLinkHome = Intent(Intent.ACTION_VIEW, Uri.parse("https://ziad.devs.li/"))
    assertEquals(
      IncomingNavigationTarget.OpenBrowserHome,
      AppLinkParser.parseIncomingIntent(liveAppLinkHome),
    )

    val customSchemeAnalyze = Intent(
      Intent.ACTION_VIEW,
      Uri.parse("loaders://open?url=https%3A%2F%2Fyoutu.be%2Fabc123"),
    )
    assertEquals(
      IncomingNavigationTarget.AnalyzeMediaUrl("https://youtu.be/abc123"),
      AppLinkParser.parseIncomingIntent(customSchemeAnalyze),
    )

    val customSchemeSearch = Intent(
      Intent.ACTION_VIEW,
      Uri.parse("loaders://search?q=kotlin%20compose"),
    )
    assertEquals(
      IncomingNavigationTarget.SearchInBrowser("kotlin compose"),
      AppLinkParser.parseIncomingIntent(customSchemeSearch),
    )

    val openHome = Intent(Intent.ACTION_VIEW, Uri.parse("loaders://open"))
    assertEquals(IncomingNavigationTarget.OpenBrowserHome, AppLinkParser.parseIncomingIntent(openHome))

    val directMedia = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.tiktok.com/@creator/video/123"))
    assertEquals(
      IncomingNavigationTarget.AnalyzeMediaUrl("https://www.tiktok.com/@creator/video/123"),
      AppLinkParser.parseIncomingIntent(directMedia),
    )

    val maliciousUris = listOf(
      "javascript:alert(1)",
      "file:///etc/passwd",
      "intent://scan/#Intent;end",
      "loaders://open?url=http%3A%2F%2F127.0.0.1%3A8080%2Fadmin",
      "loaders://open?url=http%3A%2F%2F169.254.169.254%2Flatest%2Fmeta-data%2F",
      "loaders://open?url=javascript%3Aalert(1)",
      "https://loaders.ziadev.com/open?url=http%3A%2F%2F192.168.1.1%2F",
      "https://localhost/watch?v=1",
    )
    maliciousUris.forEach { raw ->
      val parsed = AppLinkParser.parseIncomingIntent(Intent(Intent.ACTION_VIEW, Uri.parse(raw)))
      assertNull("Expected AppLinkParser to reject $raw", parsed)
    }
  }

  @Test
  fun `safe network guard blocks private metadata IPs untrusted update hosts and path traversal`() {
    val blockedHosts = listOf(
      "localhost",
      "127.0.0.1",
      "::1",
      "169.254.169.254",
      "10.0.0.1",
      "172.16.0.5",
      "192.168.1.10",
      "100.64.0.1",
      "metadata.google.internal",
      "router.local",
      "db.internal",
    )
    blockedHosts.forEach { host ->
      assertFalse("Expected host $host to be blocked", SafeNetworkGuard.isAllowedExternalHostString(host))
      assertFalse("Expected http://$host/x to be blocked", SafeNetworkGuard.isSafePublicHttpUrl("http://$host/x"))
    }
    assertFalse(SafeNetworkGuard.isSafePublicHttpUrl("http://[::1]/x"))
    assertFalse(SafeNetworkGuard.isSafePublicHttpUrl("http://[::ffff:127.0.0.1]/x"))

    assertFalse(SafeNetworkGuard.isPublicRoutableAddress(InetAddress.getByName("127.0.0.1")))
    assertFalse(SafeNetworkGuard.isPublicRoutableAddress(InetAddress.getByName("169.254.169.254")))
    assertFalse(SafeNetworkGuard.isPublicRoutableAddress(InetAddress.getByName("10.1.2.3")))
    assertTrue(SafeNetworkGuard.isPublicRoutableAddress(InetAddress.getByName("8.8.8.8")))
    assertTrue(SafeNetworkGuard.isSafePublicHttpUrl("https://www.youtube.com/watch?v=123"))

    assertTrue(SafeNetworkGuard.isTrustedOfficialUpdateUrl("https://github.com/yt-dlp/yt-dlp/releases/download/2026.01.01/yt-dlp"))
    assertTrue(SafeNetworkGuard.isTrustedOfficialUpdateUrl("https://objects.githubusercontent.com/github-production-release-asset/123"))
    assertTrue(SafeNetworkGuard.isTrustedOfficialUpdateUrl("https://raw.githubusercontent.com/yt-dlp/yt-dlp/master/README.md"))
    assertTrue(SafeNetworkGuard.isTrustedOfficialUpdateUrl("https://media-assets.githubusercontent.com/release/yt-dlp"))
    assertTrue(SafeNetworkGuard.isTrustedOfficialUpdateUrl("https://github-production-release-asset-2e65be.s3.amazonaws.com/123"))
    assertTrue(SafeNetworkGuard.isTrustedOfficialUpdateUrl("https://github-production-release-asset-2e65be.s3.us-east-1.amazonaws.com/123"))
    assertFalse(SafeNetworkGuard.isTrustedOfficialUpdateUrl("http://github.com/yt-dlp/yt-dlp/releases/latest"))
    assertFalse(SafeNetworkGuard.isTrustedOfficialUpdateUrl("https://evil.example.com/yt-dlp"))
    assertFalse(SafeNetworkGuard.isTrustedOfficialUpdateUrl("https://evilgithubusercontent.com/yt-dlp"))
    assertFalse(SafeNetworkGuard.isTrustedOfficialUpdateUrl("https://github-production-release-asset-2e65be.s3.amazonaws.com.evil.com/yt-dlp"))

    val baseDir = File(ApplicationProvider.getApplicationContext<Context>().cacheDir, "confinement_test").apply {
      mkdirs()
    }
    try {
      val valid = SafeNetworkGuard.resolveConfinedChild(baseDir, "task-123")
      assertTrue(SafeNetworkGuard.isPathConfined(baseDir, valid))
      assertFalse(SafeNetworkGuard.isPathConfined(baseDir, File(baseDir, "../outside")))

      val threw = runCatching { SafeNetworkGuard.resolveConfinedChild(baseDir, "../outside") }.isFailure
      assertTrue(threw)
      val threwDots = runCatching { SafeNetworkGuard.resolveConfinedChild(baseDir, "..") }.isFailure
      assertTrue(threwDots)
    } finally {
      baseDir.deleteRecursively()
    }
  }

  @Test
  fun `home screen defaults to search for plain text and switches to analyze when link entered`() {
    assertFalse(BrowserUrlPolicy.isLikelyWebLink("funny cat videos"))
    assertFalse(BrowserUrlPolicy.isLikelyWebLink("شرح كوتلن"))
    assertTrue(BrowserUrlPolicy.isLikelyWebLink("youtube.com/watch?v=abc"))
    assertTrue(BrowserUrlPolicy.isLikelyWebLink("https://www.instagram.com/reel/xyz/"))

    var searchedQuery = ""
    composeTestRule.setContent {
      LocalizedAppWrapper(language = LanguagePreference.ENGLISH) {
        LoadersTheme {
          HomeScreenContent(
            uiState = HomeUiState(urlInput = "kotlin tutorials"),
            onUrlChanged = {},
            onPasteFromClipboard = {},
            onApplyDetectedClipboard = {},
            onClearUrl = {},
            onAnalyze = {},
            onNavigateToDownloads = {},
            onNavigateToLibrary = {},
            onPauseTask = {},
            onResumeTask = {},
            onCancelTask = {},
            onRetryTask = {},
            onSearchInBrowser = { searchedQuery = it },
          )
        }
      }
    }

    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("analyze_button").assertDoesNotExist()
    composeTestRule.onNodeWithTag("home_search_button").assertIsDisplayed()
    composeTestRule.onNodeWithText("Search").assertIsDisplayed()
    composeTestRule.onNodeWithTag("home_search_button").performClick()
    composeTestRule.waitForIdle()
    assertEquals("kotlin tutorials", searchedQuery)
  }

  @Test
  fun `home screen switches primary button to analyze when link without scheme is typed`() {
    var analyzeClicks = 0
    composeTestRule.setContent {
      LocalizedAppWrapper(language = LanguagePreference.ARABIC) {
        LoadersTheme {
          HomeScreenContent(
            uiState = HomeUiState(urlInput = "youtube.com/watch?v=abc"),
            onUrlChanged = {},
            onPasteFromClipboard = {},
            onApplyDetectedClipboard = {},
            onClearUrl = {},
            onAnalyze = { analyzeClicks++ },
            onNavigateToDownloads = {},
            onNavigateToLibrary = {},
            onPauseTask = {},
            onResumeTask = {},
            onCancelTask = {},
            onRetryTask = {},
          )
        }
      }
    }

    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("home_search_button").assertDoesNotExist()
    composeTestRule.onNodeWithTag("analyze_button").assertIsDisplayed()
    composeTestRule.onNodeWithText("تحليل الرابط").assertIsDisplayed()
    composeTestRule.onNodeWithTag("analyze_button").performClick()
    composeTestRule.waitForIdle()
    assertEquals(1, analyzeClicks)
  }

  @Test
  fun `browser search button uses Search and arabic sirsh instead of Go`() {
    composeTestRule.setContent {
      LocalizedAppWrapper(language = LanguagePreference.ARABIC) {
        LoadersTheme {
          BrowserHomeContent(
            isIncognito = false,
            isPrivateIsolated = false,
            bookmarks = emptyList(),
            recentHistory = emptyList(),
            onSubmitQueryOrUrl = {},
            onOpenUrl = {},
            onNewNormalTab = {},
            onNewPrivateTab = {},
            onOpenAllBookmarks = {},
            onOpenAllHistory = {},
            onShowPrivateInfo = {},
          )
        }
      }
    }

    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("browser_home_search_input").performTextInput("android")
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("browser_home_search_submit").assertIsDisplayed()
    composeTestRule.onNodeWithText("سيرش").assertIsDisplayed()
    composeTestRule.onNodeWithText("انتقال").assertDoesNotExist()
  }

  @Test
  fun `share intent parser handles text links, local content videos, invalid shares, and history flag`() {
    val textWithComment = Intent(Intent.ACTION_SEND).apply {
      type = "text/plain"
      putExtra(Intent.EXTRA_TEXT, "Watch this clip https://www.youtube.com/watch?v=dQw4w9WgXcQ amazing!")
    }
    assertEquals(
      IncomingNavigationTarget.AnalyzeMediaUrl("https://www.youtube.com/watch?v=dQw4w9WgXcQ"),
      AppLinkParser.parseIncomingIntent(textWithComment),
    )

    val domainOnlyShare = Intent(Intent.ACTION_SEND).apply {
      type = "text/plain"
      putExtra(Intent.EXTRA_TEXT, "youtu.be/abc123")
    }
    assertEquals(
      IncomingNavigationTarget.AnalyzeMediaUrl("https://youtu.be/abc123"),
      AppLinkParser.parseIncomingIntent(domainOnlyShare),
    )

    val blockedShare = Intent(Intent.ACTION_SEND).apply {
      type = "text/plain"
      putExtra(Intent.EXTRA_TEXT, "http://127.0.0.1:8080/internal")
    }
    val blockedParsed = AppLinkParser.parseIncomingIntent(blockedShare)
    assertTrue(blockedParsed is IncomingNavigationTarget.InvalidShareInput && blockedParsed.isBlockedUnsafe)

    val plainNonLinkShare = Intent(Intent.ACTION_SEND).apply {
      type = "text/plain"
      putExtra(Intent.EXTRA_TEXT, "just some plain notes without urls")
    }
    val invalidParsed = AppLinkParser.parseIncomingIntent(plainNonLinkShare)
    assertTrue(invalidParsed is IncomingNavigationTarget.InvalidShareInput && !invalidParsed.isBlockedUnsafe)

    val videoUri1 = Uri.parse("content://media/external/video/media/42")
    val videoUri2 = Uri.parse("content://media/external/video/media/43")
    val singleVideoShare = Intent(Intent.ACTION_SEND).apply {
      type = "video/mp4"
      putExtra(Intent.EXTRA_STREAM, videoUri1)
    }
    assertEquals(
      IncomingNavigationTarget.SharedLocalVideos(listOf(videoUri1), "video/mp4"),
      AppLinkParser.parseIncomingIntent(singleVideoShare),
    )

    val unsafeFileUriShare = Intent(Intent.ACTION_SEND).apply {
      type = "video/mp4"
      putExtra(Intent.EXTRA_STREAM, Uri.parse("file:///sdcard/secret.mp4"))
    }
    assertTrue(AppLinkParser.parseIncomingIntent(unsafeFileUriShare) is IncomingNavigationTarget.UnsupportedSharedFile)

    val multiVideoShare = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
      type = "video/*"
      putParcelableArrayListExtra(
        Intent.EXTRA_STREAM,
        arrayListOf(videoUri1, videoUri2, videoUri1, Uri.parse("file:///tmp/bad.mp4")),
      )
      clipData = ClipData.newUri(
        ApplicationProvider.getApplicationContext<Context>().contentResolver,
        "video",
        videoUri2,
      )
    }
    val multiParsed = AppLinkParser.parseIncomingIntent(multiVideoShare)
    assertEquals(
      IncomingNavigationTarget.SharedLocalVideos(listOf(videoUri1, videoUri2), "video/*"),
      multiParsed,
    )

    val unsupportedImage = Intent(Intent.ACTION_SEND).apply {
      type = "image/png"
      putExtra(Intent.EXTRA_STREAM, Uri.parse("content://media/external/images/media/1"))
    }
    assertTrue(AppLinkParser.parseIncomingIntent(unsupportedImage) is IncomingNavigationTarget.UnsupportedSharedFile)

    val fromHistory = Intent(Intent.ACTION_SEND).apply {
      type = "text/plain"
      putExtra(Intent.EXTRA_TEXT, "https://www.youtube.com/watch?v=dQw4w9WgXcQ")
      addFlags(Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY)
    }
    assertNull(AppLinkParser.parseIncomingIntent(fromHistory))
  }

  @Test
  fun `home screen displays error recovery buttons and shared local video sheet`() {
    var openedBrowserUrl = ""
    var saveTriggered = 0
    val localUri = Uri.parse("content://media/external/video/media/77")

    composeTestRule.setContent {
      LocalizedAppWrapper(language = LanguagePreference.ENGLISH) {
        LoadersTheme {
          HomeScreenContent(
            uiState = HomeUiState(
              urlInput = "https://example.com/watch?v=1",
              errorMessage = "Could not extract available formats from this link.",
              sharedLocalMedia = SharedLocalMediaUiState(
                files = listOf(
                  SharedLocalFileItem(
                    uri = localUri,
                    displayName = "clip_77.mp4",
                    mimeType = "video/mp4",
                    sizeBytes = 2_097_152L,
                    extension = "mp4",
                  ),
                ),
              ),
            ),
            onUrlChanged = {},
            onPasteFromClipboard = {},
            onApplyDetectedClipboard = {},
            onClearUrl = {},
            onAnalyze = {},
            onNavigateToDownloads = {},
            onNavigateToLibrary = {},
            onPauseTask = {},
            onResumeTask = {},
            onCancelTask = {},
            onRetryTask = {},
            onOpenUrlInBrowser = { openedBrowserUrl = it },
            onSaveSharedLocalVideos = { saveTriggered++ },
          )
        }
      }
    }

    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("shared_local_video_sheet").assertIsDisplayed()
    composeTestRule.onNodeWithText("Shared local video").assertIsDisplayed()
    composeTestRule.onNodeWithText("Device video · not an internet link").assertIsDisplayed()
    composeTestRule.onNodeWithText("clip_77.mp4").assertIsDisplayed()
    composeTestRule.onNodeWithTag("save_shared_local_video_button").performClick()
    composeTestRule.waitForIdle()
    assertEquals(1, saveTriggered)

    composeTestRule.onNodeWithTag("error_copy_link_button").assertIsDisplayed()
    composeTestRule.onNodeWithTag("error_open_browser_button").assertIsDisplayed().performClick()
    composeTestRule.waitForIdle()
    assertEquals("https://example.com/watch?v=1", openedBrowserUrl)
  }

  @Test
  fun `browser address bar remains permanently visible when browser home scrolls`() {
    val bookmarks = (1..14).map { idx ->
      BrowserBookmarkItem("b$idx", "https://example$idx.org", "Site $idx", 100L + idx, 100L + idx)
    }

    composeTestRule.setContent {
      LocalizedAppWrapper(language = LanguagePreference.ENGLISH) {
        LoadersTheme {
          androidx.compose.foundation.layout.Column {
            BrowserAddressBar(
              activeTab = null,
              isPrivateIsolated = false,
              isBookmarked = false,
              onNavigateBackToApp = {},
              onSubmitAddress = {},
              onPasteFromClipboard = { null },
              onReloadOrStop = {},
              onToggleBookmark = {},
              onNewNormalTab = {},
              onNewPrivateTab = {},
              onOpenBookmarks = {},
              onOpenHistory = {},
              onOpenDirectDownloads = {},
              onOpenInExternalBrowser = {},
              onShowPrivateInfo = {},
              applyStatusBarPadding = false,
            )
            BrowserHomeContent(
              isIncognito = false,
              isPrivateIsolated = false,
              bookmarks = bookmarks,
              recentHistory = emptyList(),
              onSubmitQueryOrUrl = {},
              onOpenUrl = {},
              onNewNormalTab = {},
              onNewPrivateTab = {},
              onOpenAllBookmarks = {},
              onOpenAllHistory = {},
              onShowPrivateInfo = {},
            )
          }
        }
      }
    }

    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("browser_address_input").assertIsDisplayed()
    composeTestRule.onNodeWithTag("browser_home_list").performTouchInput {
      swipeUp(startY = bottom * 0.8f, endY = top + (bottom - top) * 0.1f)
    }
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("browser_address_input").assertIsDisplayed()
  }

  @Test
  fun `external share popup displays formats ready state and triggers download and close`() {
    var downloadTriggered = 0
    var dismissed = 0
    val sampleMedia = MediaInfoResult(
      sourceUrl = "https://www.youtube.com/watch?v=dQw4w9WgXcQ",
      extractorKey = "youtube",
      title = "Popup Clip Sample",
      uploader = "Creator",
      thumbnailUrl = null,
      durationSeconds = 95L,
      formats = listOf(
        MediaFormatItem("22", "mp4", "720p", 720, 1280, 30, "avc1", "mp4a", 1500.0, 20_000_000L, FormatKind.VIDEO_WITH_AUDIO, "720p"),
      ),
    )

    composeTestRule.setContent {
      LocalizedAppWrapper(language = LanguagePreference.ENGLISH) {
        LoadersTheme {
          ExternalSharePopupContent(
            uiState = ExternalSharePopupUiState(
              content = ExternalSharePopupContentState.FormatsReady(
                url = sampleMedia.sourceUrl,
                mediaInfo = sampleMedia,
              ),
            ),
            onDismiss = { dismissed++ },
            onRetry = {},
            onOpenInBrowser = {},
            onStartDownload = { _, _ -> downloadTriggered++ },
            onSaveLocalVideos = {},
          )
        }
      }
    }

    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("external_share_popup_card").assertIsDisplayed()
    composeTestRule.onNodeWithText("Quick Download").assertIsDisplayed()
    composeTestRule.onNodeWithText("Popup Clip Sample").assertIsDisplayed()
    composeTestRule.onNodeWithTag("start_download_button").performClick()
    composeTestRule.waitForIdle()
    assertEquals(1, downloadTriggered)

    composeTestRule.onNodeWithTag("external_popup_close_button").performClick()
    composeTestRule.waitForIdle()
    assertEquals(1, dismissed)
  }

  @Test
  fun `external share popup renders second share target after first share completes`() {
    var activeState by mutableStateOf(
      ExternalSharePopupUiState(
        content = ExternalSharePopupContentState.Analyzing("https://youtube.com/watch?v=first"),
        finishWithToastMessage = null,
      ),
    )

    composeTestRule.setContent {
      LocalizedAppWrapper(language = LanguagePreference.ENGLISH) {
        LoadersTheme {
          ExternalSharePopupContent(
            uiState = activeState,
            onDismiss = {},
            onRetry = {},
            onOpenInBrowser = {},
            onStartDownload = { _, _ -> },
            onSaveLocalVideos = {},
          )
        }
      }
    }

    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithText("https://youtube.com/watch?v=first").assertIsDisplayed()

    activeState = ExternalSharePopupUiState(
      content = ExternalSharePopupContentState.Analyzing("https://tiktok.com/@creator/video/2"),
      finishWithToastMessage = null,
    )

    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("external_share_popup_card").assertIsDisplayed()
    composeTestRule.onNodeWithText("https://tiktok.com/@creator/video/2").assertIsDisplayed()
  }

  @Test
  fun `downloads screen shows two-pane detail view on expanded width`() {
    val sampleTask = DownloadTaskRecord(
      id = "task-1",
      sourceUrl = "https://www.youtube.com/watch?v=dQw4w9WgXcQ",
      extractorKey = "youtube",
      title = "Expanded Pane Video",
      thumbnailUrl = null,
      durationSeconds = 120L,
      selectedFormatId = "22",
      videoFormatId = "22",
      audioFormatId = null,
      container = "mp4",
      qualityLabel = "720p · MP4",
      isAudioOnly = false,
      requiresMerge = false,
      outputFileName = "expanded_pane_video",
      temporaryFilePath = "",
      finalUri = "content://media/external/downloads/10",
      status = DownloadStatus.COMPLETED,
      progressPercent = 100f,
      downloadedBytes = 10_000_000L,
      estimatedTotalBytes = 10_000_000L,
      speedBytesPerSecond = null,
      etaSeconds = null,
      supportsResume = false,
      createdAt = 1000L,
      updatedAt = 2000L,
      lastErrorCode = null,
      lastErrorMessage = null,
    )

    composeTestRule.setContent {
      LocalizedAppWrapper(language = LanguagePreference.ENGLISH) {
        LoadersTheme {
          Box(modifier = Modifier.width(960.dp)) {
            DownloadsScreenContent(
              uiState = DownloadsUiState(tasks = listOf(sampleTask), totalCompletedCount = 1),
              onSelectFilter = {},
              onPause = {},
              onResume = {},
              onRetry = {},
              onCancel = {},
              onOpen = {},
              onShare = {},
              onRequestDelete = {},
            )
          }
        }
      }
    }

    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("downloads_detail_pane").assertIsDisplayed()
    composeTestRule.onNodeWithContentDescription("Sort: Newest").assertIsDisplayed()
  }

  @Test
  fun `format selection body switches between video and audio segmented controls`() {
    val media = MediaInfoResult(
      sourceUrl = "https://www.youtube.com/watch?v=dQw4w9WgXcQ",
      extractorKey = "youtube",
      title = "Segmented Control Clip",
      uploader = "Creator",
      thumbnailUrl = null,
      durationSeconds = 95L,
      formats = listOf(
        MediaFormatItem("22", "mp4", "720p", 720, 1280, 30, "avc1", "mp4a", 1500.0, 20_000_000L, FormatKind.VIDEO_WITH_AUDIO, "720p"),
        MediaFormatItem("140", "m4a", "audio", null, null, null, null, "mp4a", 128.0, 3_000_000L, FormatKind.AUDIO_ONLY, "128k"),
      ),
    )

    composeTestRule.setContent {
      LocalizedAppWrapper(language = LanguagePreference.ENGLISH) {
        LoadersTheme {
          FormatSelectionSheetContent(
            mediaInfo = media,
            defaultPreset = com.loadz.domain.model.QualityPreset.BEST_AVAILABLE,
            preferredContainer = com.loadz.domain.model.ContainerPreference.AUTO,
            saveDestinationLabel = "Downloads",
            onDismiss = {},
            onStartDownload = { _, _ -> },
          )
        }
      }
    }

    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("format_mode_video").assertIsDisplayed()
    composeTestRule.onNodeWithTag("format_mode_audio").assertIsDisplayed().performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("audio_output_mp3").assertIsDisplayed()
  }

  @Test
  fun `settings screen removes diagnostics row and shows app license and repository rows`() {
    assertTrue(SafeNetworkGuard.isSafePublicHttpUrl(AppLicenseInfo.REPO_URL, requireHttps = true))
    assertTrue(SafeNetworkGuard.isSafePublicHttpUrl(AppLicenseInfo.LICENSE_EN_RAW_URL, requireHttps = true))
    assertTrue(SafeNetworkGuard.isSafePublicHttpUrl(AppLicenseInfo.LICENSE_AR_RAW_URL, requireHttps = true))

    composeTestRule.setContent {
      LocalizedAppWrapper(language = LanguagePreference.ENGLISH) {
        LoadersTheme {
          SettingsScreenContent(
            uiState = SettingsUiState(settings = AppSettings(appLicenseAccepted = false)),
            onSetTheme = {},
            onSetLanguage = {},
            onSetSaveLocation = {},
            onPickCustomFolder = {},
            onSetDefaultQuality = {},
            onSetPreferredContainer = {},
            onSetWifiOnlyDownloads = {},
            onSetConcurrentDownloads = {},
            onSetNotifications = {},
            onSetCleanupTemp = {},
            onSetWifiOnlyUpdates = {},
            onSetAutoCheckUpdates = {},
            onPrimaryUpdateAction = {},
            onConfirmRollback = {},
            onDismissAutoRollbackNotice = {},
            onNavigateToLicenses = {},
          )
        }
      }
    }

    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("settings_lazy_list")
      .performScrollToNode(hasTestTag("settings_app_repo_row"))
    composeTestRule.onNodeWithTag("settings_app_license_row").assertIsDisplayed()
    composeTestRule.onNodeWithTag("settings_app_repo_row").assertIsDisplayed()
    composeTestRule.onNodeWithText(AppLicenseInfo.REPO_URL).assertIsDisplayed()
    composeTestRule.onNodeWithTag("settings_diagnostics_row").assertDoesNotExist()
  }

  @Test
  fun `app license dialog switches between arabic and english license and invokes accept`() {
    var accepted = 0
    var declined = 0

    composeTestRule.setContent {
      LocalizedAppWrapper(language = LanguagePreference.ARABIC) {
        LoadersTheme {
          AppLicenseDialog(
            isMandatoryApproval = true,
            isAccepted = false,
            initialLanguage = LanguagePreference.ARABIC,
            onAccept = { accepted++ },
            onDeclineOrClose = { declined++ },
            fetchLicenseText = { variant ->
              when (variant) {
                AppLicenseVariant.ARABIC -> Result.success("نص الرخصة العربية التجريبي")
                AppLicenseVariant.ENGLISH -> Result.success("Sample MIT English License Text")
              }
            },
          )
        }
      }
    }

    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("app_license_dialog").assertIsDisplayed()
    composeTestRule.onNodeWithText("نص الرخصة العربية التجريبي").assertIsDisplayed()

    composeTestRule.onNodeWithTag("license_tab_english").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithText("Sample MIT English License Text").assertIsDisplayed()

    composeTestRule.onNodeWithTag("license_accept_button").performClick()
    composeTestRule.waitForIdle()
    assertEquals(1, accepted)
    assertEquals(0, declined)
  }
}

package com.loadz

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.loadz.browser.data.BrowserRepositoryImpl
import com.loadz.browser.domain.BrowserBookmarkItem
import com.loadz.browser.domain.BrowserHistoryItem
import com.loadz.browser.domain.BrowserUrlPolicy
import com.loadz.browser.domain.usecase.AddBookmarkUseCase
import com.loadz.browser.domain.usecase.AnalyzeCurrentPageUseCase
import com.loadz.browser.domain.usecase.RecordVisitUseCase
import com.loadz.browser.engine.BrowserDownloadListener
import com.loadz.browser.tabs.BrowserTabManager
import com.loadz.browser.ui.BrowserBookmarksScreen
import com.loadz.browser.ui.BrowserHistoryScreen
import com.loadz.browser.ui.BrowserHomeContent
import com.loadz.core.AppError
import com.loadz.core.DiagnosticsLog
import com.loadz.core.ErrorCode
import com.loadz.core.LocalizedAppWrapper
import com.loadz.data.db.LoadersDatabase
import com.loadz.domain.engine.DownloadEngine
import com.loadz.domain.model.BrowserSettings
import com.loadz.domain.model.DownloadProgressEvent
import com.loadz.domain.model.DownloadRequest
import com.loadz.domain.model.EngineInfo
import com.loadz.domain.model.FormatKind
import com.loadz.domain.model.LanguagePreference
import com.loadz.domain.model.MediaFormatItem
import com.loadz.domain.model.MediaInfoResult
import com.loadz.domain.model.SearchEngineOption
import com.loadz.ui.screens.downloads.DownloadFilter
import com.loadz.ui.screens.downloads.DownloadSort
import com.loadz.ui.screens.downloads.DownloadsScreenContent
import com.loadz.ui.screens.downloads.DownloadsUiState
import com.loadz.ui.screens.home.HomeScreenContent
import com.loadz.ui.screens.home.HomeUiState
import com.loadz.ui.screens.settings.SettingsScreenContent
import com.loadz.ui.screens.settings.SettingsUiState
import com.loadz.ui.theme.LoadersTheme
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
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import com.loadz.ui.screens.settings.BrowserSettingsContent
import com.loadz.ui.screens.settings.BrowserSettingsActions

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class BrowserFeatureTest {

  @get:Rule
  val composeTestRule = createComposeRule()

  private lateinit var context: Context
  private lateinit var db: LoadersDatabase

  @Before
  fun setUp() {
    context = ApplicationProvider.getApplicationContext()
    db = Room.inMemoryDatabaseBuilder(context, LoadersDatabase::class.java)
      .allowMainThreadQueries()
      .build()
  }

  @After
  fun tearDown() {
    db.close()
    File(context.cacheDir, "migration_v3_test.db").delete()
  }

  @Test
  fun `url policy resolves domains vs search queries and rejects dangerous schemes`() {
    val settings = BrowserSettings(searchEngine = SearchEngineOption.DUCKDUCKGO)

    assertEquals("https://example.org", BrowserUrlPolicy.resolveAddressInput("example.org", settings))
    assertEquals("https://www.youtube.com/watch?v=1", BrowserUrlPolicy.resolveAddressInput("https://www.youtube.com/watch?v=1", settings))
    assertEquals(
      "https://duckduckgo.com/?q=kotlin+compose",
      BrowserUrlPolicy.resolveAddressInput("kotlin compose", settings),
    )

    assertNull(BrowserUrlPolicy.resolveAddressInput("javascript:alert(1)", settings))
    assertNull(BrowserUrlPolicy.resolveAddressInput("file:///etc/passwd", settings))
    assertNull(BrowserUrlPolicy.resolveAddressInput("data:text/html,<script>", settings))
    assertNull(BrowserUrlPolicy.resolveAddressInput("intent://scan/#Intent;end", settings))
  }

  @Test
  fun `history url sanitization redacts sensitive tokens and preserves regular query params`() {
    val dirty = "https://example.com/watch?v=abc123&token=supersecret999&api_key=xyz&page=2"
    val sanitized = BrowserUrlPolicy.sanitizeUrlForHistory(dirty)
    assertNotNull(sanitized)
    assertTrue(sanitized!!.contains("v=abc123"))
    assertTrue(sanitized.contains("page=2"))
    assertFalse(sanitized.contains("supersecret999"))
    assertFalse(sanitized.contains("xyz"))
    assertTrue(sanitized.contains("REDACTED"))
  }

  @Test
  fun `download filename sanitizer strips traversal segments and invalid characters`() {
    assertEquals("report.pdf", BrowserDownloadListener.sanitizeDownloadedFileName("../../secret/report.pdf"))
    assertEquals("archive.zip", BrowserDownloadListener.sanitizeDownloadedFileName("dir\\subdir\\archive.zip"))
    assertEquals("download", BrowserDownloadListener.sanitizeDownloadedFileName(".."))
  }

  @Test
  fun `tab manager enforces MRU eviction cap and signals private profile cleanup`() {
    val manager = BrowserTabManager(maxActiveWebViews = 3)
    val t1 = manager.snapshot.value.activeTab!!
    val t2 = manager.openNewTab("https://two.example", isIncognito = false)
    val t3 = manager.openNewTab("https://three.example", isIncognito = true)
    val t4 = manager.openNewTab("https://four.example", isIncognito = false)

    assertEquals(4, manager.snapshot.value.tabs.size)
    assertEquals(t4.id, manager.snapshot.value.activeTab?.id)
    assertTrue(t1.id in manager.evictTabEvents.value)
    assertFalse(t2.id in manager.evictTabEvents.value)
    assertFalse(t3.id in manager.evictTabEvents.value)

    val closedLastPrivate = manager.closeTab(t3.id)
    assertTrue(closedLastPrivate)
    assertEquals(3, manager.snapshot.value.tabs.size)
  }

  @Test
  fun `record visit skips incognito tabs and bookmark repository enforces url uniqueness`() = runBlocking {
    val repo = BrowserRepositoryImpl(db.browserHistoryDao(), db.browserBookmarkDao())
    val recordVisit = RecordVisitUseCase(repo)
    val addBookmark = AddBookmarkUseCase(repo)

    recordVisit("https://private.example/secret?token=abc", "Secret Page", isIncognito = true)
    assertTrue(repo.observeHistory().first().isEmpty())

    recordVisit("https://public.example/article?token=secret123", "Public Article", isIncognito = false)
    val history = repo.observeHistory().first()
    assertEquals(1, history.size)
    assertFalse(history.first().url.contains("secret123"))

    assertTrue(addBookmark("https://example.org/docs", "Docs"))
    assertTrue(addBookmark("https://example.org/docs", "Updated Docs"))
    val bookmarks = repo.observeBookmarks().first()
    assertEquals(1, bookmarks.size)
    assertEquals("Updated Docs", bookmarks.first().title)
  }

  @Test
  fun `database migration 3 to 4 preserves download tasks and enables browser tables`() = runBlocking {
    val dbFile = File(context.cacheDir, "migration_v3_test.db").apply { delete() }

    val helper = object : SQLiteOpenHelper(context, dbFile.absolutePath, null, 3) {
      override fun onCreate(sqldb: SQLiteDatabase) {
        sqldb.execSQL(
          """
          CREATE TABLE IF NOT EXISTS `download_tasks` (
            `id` TEXT NOT NULL,
            `sourceUrl` TEXT NOT NULL,
            `extractorKey` TEXT NOT NULL,
            `title` TEXT NOT NULL,
            `thumbnailUrl` TEXT,
            `durationSeconds` INTEGER,
            `selectedFormatId` TEXT NOT NULL,
            `videoFormatId` TEXT,
            `audioFormatId` TEXT,
            `container` TEXT NOT NULL,
            `qualityLabel` TEXT NOT NULL,
            `isAudioOnly` INTEGER NOT NULL,
            `requiresMerge` INTEGER NOT NULL,
            `outputFileName` TEXT NOT NULL,
            `temporaryFilePath` TEXT NOT NULL,
            `finalUri` TEXT,
            `status` TEXT NOT NULL,
            `progressPercent` REAL NOT NULL,
            `downloadedBytes` INTEGER NOT NULL,
            `estimatedTotalBytes` INTEGER,
            `speedBytesPerSecond` INTEGER,
            `etaSeconds` INTEGER,
            `supportsResume` INTEGER NOT NULL,
            `createdAt` INTEGER NOT NULL,
            `updatedAt` INTEGER NOT NULL,
            `lastErrorCode` TEXT,
            `lastErrorMessage` TEXT,
            `expectsAudio` INTEGER NOT NULL DEFAULT 1,
            `preset` TEXT NOT NULL DEFAULT 'BEST_AVAILABLE',
            `audioOutputFormat` TEXT NOT NULL DEFAULT 'M4A',
            `audioBitratePreset` TEXT NOT NULL DEFAULT 'ORIGINAL',
            `audioSampleRate` TEXT NOT NULL DEFAULT 'ORIGINAL',
            `audioChannelMode` TEXT NOT NULL DEFAULT 'ORIGINAL',
            PRIMARY KEY(`id`)
          )
          """.trimIndent(),
        )
        sqldb.execSQL(
          """
          CREATE TABLE IF NOT EXISTS `component_info` (
            `componentId` TEXT NOT NULL,
            `displayName` TEXT NOT NULL,
            `installedVersion` TEXT NOT NULL,
            `latestKnownVersion` TEXT,
            `sourceRepository` TEXT NOT NULL,
            `releasePageUrl` TEXT NOT NULL,
            `lastCheckedAt` INTEGER,
            `lastUpdatedAt` INTEGER,
            `updateStatus` TEXT NOT NULL,
            `checksum` TEXT,
            `componentType` TEXT NOT NULL,
            `updateStrategy` TEXT NOT NULL,
            `releaseNotes` TEXT,
            `updateSizeBytes` INTEGER,
            `downloadAssetUrl` TEXT,
            `canRollback` INTEGER NOT NULL,
            PRIMARY KEY(`componentId`)
          )
          """.trimIndent(),
        )
        sqldb.execSQL(
          """
          CREATE TABLE IF NOT EXISTS `update_history` (
            `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
            `componentId` TEXT NOT NULL,
            `componentName` TEXT NOT NULL,
            `fromVersion` TEXT NOT NULL,
            `toVersion` TEXT NOT NULL,
            `sourceUrl` TEXT NOT NULL,
            `succeeded` INTEGER NOT NULL,
            `message` TEXT NOT NULL,
            `timestamp` INTEGER NOT NULL
          )
          """.trimIndent(),
        )
      }

      override fun onUpgrade(sqldb: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
    }

    helper.writableDatabase.use { sqldb ->
      sqldb.execSQL(
        """
        INSERT INTO `download_tasks` (
          `id`, `sourceUrl`, `extractorKey`, `title`, `thumbnailUrl`, `durationSeconds`,
          `selectedFormatId`, `videoFormatId`, `audioFormatId`, `container`, `qualityLabel`,
          `isAudioOnly`, `requiresMerge`, `outputFileName`, `temporaryFilePath`, `finalUri`,
          `status`, `progressPercent`, `downloadedBytes`, `estimatedTotalBytes`, `speedBytesPerSecond`,
          `etaSeconds`, `supportsResume`, `createdAt`, `updatedAt`, `lastErrorCode`, `lastErrorMessage`
        ) VALUES (
          'v3-task-1', 'https://example.com/v', 'youtube', 'Migrated Video', NULL, 60,
          '22', '22', NULL, 'mp4', '720p', 0, 0, 'migrated_video', '', 'content://v/1',
          'COMPLETED', 100.0, 1024, 1024, NULL, NULL, 1, 1000, 2000, NULL, NULL
        )
        """.trimIndent(),
      )
    }
    helper.close()

    val migratedDb = Room.databaseBuilder(context, LoadersDatabase::class.java, dbFile.absolutePath)
      .addMigrations(
        LoadersDatabase.MIGRATION_1_2,
        LoadersDatabase.MIGRATION_2_3,
        LoadersDatabase.MIGRATION_3_4,
        LoadersDatabase.MIGRATION_4_5,
        LoadersDatabase.MIGRATION_5_6,
        LoadersDatabase.MIGRATION_6_7,
        LoadersDatabase.MIGRATION_7_8,
      )
      .allowMainThreadQueries()
      .build()
    try {
      val preservedTasks = migratedDb.downloadTaskDao().getAllTasksOnce()
      assertEquals(1, preservedTasks.size)
      assertEquals("Migrated Video", preservedTasks.first().title)

      val browserRepo = BrowserRepositoryImpl(migratedDb.browserHistoryDao(), migratedDb.browserBookmarkDao())
      browserRepo.recordVisit("https://example.org/migrated", "After Migration")
      assertEquals(1, browserRepo.observeHistory().first().size)
    } finally {
      migratedDb.close()
    }
  }

  @Test
  fun `analyze current page delegates to DownloadEngine without synthesizing fake formats`() = runBlocking {
    val realFormats = listOf(
      MediaFormatItem("22", "mp4", "720p", 720, 1280, 30, "avc1", "mp4a", 1500.0, 10_000_000L, FormatKind.VIDEO_WITH_AUDIO, "720p"),
    )
    val fakeEngine = object : DownloadEngine {
      override suspend fun initialize() = EngineInfo(true, "2026.01.01", "0.18", "0.18", "0.18")
      override suspend fun getEngineInfo() = EngineInfo(true, "2026.01.01", "0.18", "0.18", "0.18")
      override suspend fun refreshYtDlpVersion() = "2026.01.01"
      override suspend fun extractMedia(url: String): MediaInfoResult {
        if (url.contains("unsupported")) {
          throw AppError(ErrorCode.UNSUPPORTED_SOURCE)
        }
        return MediaInfoResult(
          sourceUrl = url,
          extractorKey = "youtube",
          title = "Real Browser Video",
          uploader = "Channel",
          thumbnailUrl = null,
          durationSeconds = 90L,
          formats = realFormats,
        )
      }
      override suspend fun listFormats(url: String) = realFormats
      override suspend fun startDownload(request: DownloadRequest, onProgress: suspend (DownloadProgressEvent) -> Unit) = Result.failure<String>(Exception("unused"))
      override suspend fun pause(taskId: String) = false
      override suspend fun resume(request: DownloadRequest, onProgress: suspend (DownloadProgressEvent) -> Unit) = Result.failure<String>(Exception("unused"))
      override suspend fun cancel(taskId: String) = false
      override fun observeProgress(taskId: String): Flow<DownloadProgressEvent> = emptyFlow()
    }

    val useCase = AnalyzeCurrentPageUseCase(fakeEngine, DiagnosticsLog())

    val invalidRes = useCase("javascript:alert(1)")
    assertTrue(invalidRes.isFailure)
    assertEquals(ErrorCode.INVALID_URL, (invalidRes.exceptionOrNull() as AppError).code)

    val okRes = useCase("https://example.org/watch?v=99")
    assertTrue(okRes.isSuccess)
    assertEquals(1, okRes.getOrThrow().formats.size)
    assertEquals("Real Browser Video", okRes.getOrThrow().title)

    val unsupportedRes = useCase("https://unsupported.example.org/post")
    assertTrue(unsupportedRes.isFailure)
    assertEquals(ErrorCode.UNSUPPORTED_SOURCE, (unsupportedRes.exceptionOrNull() as AppError).code)
  }

  @Test
  fun `the brand lockup stays left to right in Arabic while the top bar mirrors`() {
    composeTestRule.setContent {
      LocalizedAppWrapper(language = LanguagePreference.ARABIC) {
        LoadersTheme {
          HomeScreenContent(
            uiState = HomeUiState(),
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
          )
        }
      }
    }
    composeTestRule.waitForIdle()
    // The mark sits left of the name even when the screen is right to left.
    val mark = composeTestRule.onNodeWithTag("loaders_brand_mark").getUnclippedBoundsInRoot()
    val name = composeTestRule.onNodeWithTag("loaders_brand_name").getUnclippedBoundsInRoot()
    assertTrue("mark ${mark.left} should be left of name ${name.left}", mark.left < name.left)
    // The report button and the version label still follow the screen direction.
    composeTestRule.onNodeWithTag("home_report_icon_button").assertIsDisplayed()
    composeTestRule.onNodeWithTag("home_version_label").assertIsDisplayed()
  }

  @Test
  fun `home screen shows the brand lockup and the report button in the top bar`() {
    var browserOpenedCount = 0
    var reportOpenedCount = 0
    composeTestRule.setContent {
      LocalizedAppWrapper(language = LanguagePreference.ENGLISH) {
        LoadersTheme {
          HomeScreenContent(
            uiState = HomeUiState(),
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
            onNavigateToBrowser = { browserOpenedCount++ },
            onReport = { reportOpenedCount++ },
          )
        }
      }
    }
    composeTestRule.waitForIdle()
    // No browser card and no browser shortcut: the browser has its own tab in the navigation bar.
    composeTestRule.onNodeWithTag("home_browser_card").assertDoesNotExist()
    composeTestRule.onNodeWithTag("home_browser_icon_button").assertDoesNotExist()
    // The top bar is the lockup, mark and name together.
    composeTestRule.onNodeWithTag("loaders_brand_lockup").assertIsDisplayed()
    composeTestRule.onNodeWithTag("loaders_brand_mark").assertIsDisplayed()
    composeTestRule.onNodeWithTag("loaders_wordmark").assertDoesNotExist()
    // The report button sits in the corner the browser shortcut used to, and opens the report
    // screen the shake opens.
    // The version sits in the other corner and reads straight from versionName.
    composeTestRule.onNodeWithTag("home_version_label").assertIsDisplayed()
    composeTestRule.onNodeWithTag("home_report_icon_button").assertIsDisplayed().performClick()
    composeTestRule.waitForIdle()
    assertEquals(1, reportOpenedCount)
    assertEquals(0, browserOpenedCount)
  }

  @Test
  fun `browser home hides recent history in private mode and history bookmarks render in Arabic`() {
    val sampleBookmarks = listOf(
      BrowserBookmarkItem("b1", "https://example.org", "Example Docs", 100L, 200L),
    )
    val sampleHistory = listOf(
      BrowserHistoryItem("h1", "https://news.example.org", "News Site", 300L, 2),
    )

    composeTestRule.setContent {
      LocalizedAppWrapper(language = LanguagePreference.ARABIC) {
        LoadersTheme {
          BrowserHomeContent(
            isIncognito = true,
            isPrivateIsolated = false,
            bookmarks = sampleBookmarks,
            recentHistory = sampleHistory,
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
    composeTestRule.onNodeWithText("بلا سجل").assertIsDisplayed()
    composeTestRule.onNodeWithText("News Site").assertDoesNotExist()
  }

  @Test
  fun `history and bookmarks screens trigger open and delete actions cleanly`() {
    var openedUrl: String? = null
    var deletedHistoryId: String? = null
    composeTestRule.setContent {
      LoadersTheme {
        BrowserHistoryScreen(
          historyItems = listOf(BrowserHistoryItem("h1", "https://example.com/a", "Article A", 1_700_000_000_000L, 1)),
          onOpenUrl = { openedUrl = it },
          onDeleteItem = { deletedHistoryId = it },
          onClearAll = {},
          onNavigateBack = {},
        )
      }
    }
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithText("Article A").assertIsDisplayed().performClick()
    composeTestRule.onNodeWithTag("delete_history_h1").performClick()
    assertEquals("https://example.com/a", openedUrl)
    assertEquals("h1", deletedHistoryId)
  }

  @Test
  fun `settings screen shows browser section controls`() {
    composeTestRule.setContent {
      LoadersTheme {
        BrowserSettingsContent(
          uiState = SettingsUiState(),
          actions = BrowserSettingsActions(),
          onNavigateBack = {},
          onShowMessage = {},
        )
      }
    }
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("settings_lazy_list")
      .performScrollToNode(hasTestTag("settings_browser_clear_site_data_row"))
    composeTestRule.onNodeWithTag("settings_browser_search_engine_row").assertExists()
    composeTestRule.onNodeWithTag("settings_browser_clear_site_data_row").assertExists()
  }

  @Test
  fun `bottom navigation replaces library with browser and opens unified downloads library`() {
    val app = ApplicationProvider.getApplicationContext<LoadersApplication>()
    composeTestRule.setContent {
      LocalizedAppWrapper(language = LanguagePreference.ENGLISH) {
        LoadersTheme {
          LoadersAppShell(
            container = app.container,
            activeDownloadCount = 2,
            sharedText = null,
            onSharedTextConsumed = {},
            openDownloadsRequested = false,
            onOpenDownloadsConsumed = {},
            reduceMotion = true,
          )
        }
      }
    }

    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("nav_home").assertIsDisplayed()
    composeTestRule.onNodeWithTag("nav_downloads").assertIsDisplayed()
    composeTestRule.onNodeWithTag("nav_browser").assertIsDisplayed()
    composeTestRule.onNodeWithTag("nav_settings").assertIsDisplayed()
    composeTestRule.onNodeWithTag("nav_library").assertDoesNotExist()

    composeTestRule.onNodeWithTag("nav_browser").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("browser_analyze_media_button").assertIsDisplayed()
    // The browser tab is immersive: the shell hides the bottom bar there (showBottomNavBar
    // excludes isBrowserTab), so the tab is gone while the browser is open.
    composeTestRule.onNodeWithTag("nav_browser").assertDoesNotExist()
    // The shell hides the bottom bar while the browser is open, so leave the browser first.
    composeTestRule.onNodeWithTag("browser_exit_button").performClick()
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag("nav_downloads").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithText("Downloads & Library").assertIsDisplayed()
    // The search field is collapsed until the toggle opens it.
    composeTestRule.onNodeWithTag("downloads_search_toggle_button").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("downloads_search_input").assertIsDisplayed()
    composeTestRule.onNodeWithTag("filter_completed").assertIsDisplayed()
    composeTestRule.onNodeWithTag("downloads_sort_button").assertIsDisplayed()
  }

  @Test
  fun `merged downloads screen supports search sort missing banner and library empty state`() {
    var selectedSort: DownloadSort? = null
    var cleanedMissing = false
    var searchCleared = false
    var lastQuery = ""

    composeTestRule.setContent {
      LocalizedAppWrapper(language = LanguagePreference.ENGLISH) {
        LoadersTheme {
          DownloadsScreenContent(
            uiState = DownloadsUiState(
              isLoading = false,
              filter = DownloadFilter.COMPLETED,
              searchQuery = "missing_clip",
              totalTaskCount = 4,
              totalCompletedCount = 2,
              filterMatchCountBeforeSearch = 2,
              missingFileIds = setOf("t-1"),
              tasks = emptyList(),
            ),
            onSelectFilter = {},
            onSearchChanged = {
              lastQuery = it
              if (it.isEmpty()) searchCleared = true
            },
            onSortChanged = { selectedSort = it },
            onCleanMissing = { cleanedMissing = true },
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

    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithText("Downloads & Library").assertIsDisplayed()
    composeTestRule.onNodeWithText("Library (2)").assertIsDisplayed()
    composeTestRule.onNodeWithTag("downloads_missing_files_banner").assertIsDisplayed()
    composeTestRule.onNodeWithTag("downloads_clean_missing_button").performClick()
    composeTestRule.waitForIdle()
    assertTrue(cleanedMissing)

    composeTestRule.onNodeWithTag("downloads_sort_button").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("downloads_sort_name").performClick()
    composeTestRule.waitForIdle()
    assertEquals(DownloadSort.NAME, selectedSort)

    composeTestRule.onNodeWithTag("downloads_search_input").performTextInput("x")
    assertTrue(lastQuery.isNotEmpty())

    composeTestRule.onNodeWithText("No matching items").performScrollTo().assertIsDisplayed()
    composeTestRule.onNodeWithText("Clear search").performScrollTo().performClick()
    composeTestRule.waitForIdle()
    assertTrue(searchCleared)
  }
}

package com.loadz

import com.loadz.domain.model.AppFacts
import com.loadz.domain.model.BoundedSize
import com.loadz.domain.model.DeviceFacts
import com.loadz.domain.model.DiagnosticsComponentInfo
import com.loadz.domain.model.DiagnosticsEnvironment
import com.loadz.domain.model.DiagnosticsSnapshot
import com.loadz.domain.model.DisplayFacts
import com.loadz.domain.model.EngineRuntime
import com.loadz.domain.model.LogEntry
import com.loadz.domain.model.LogLevel
import com.loadz.domain.model.MemoryFacts
import com.loadz.domain.model.StorageFacts
import com.loadz.ui.screens.diagnostics.DiagnosticsReport
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.TimeZone

class DiagnosticsReportTest {

  private fun baseSnapshot(
    log: List<LogEntry> = emptyList(),
    dropped: Int = 0,
  ) = DiagnosticsSnapshot(
    environment = DiagnosticsEnvironment(
      appVersion = "1.1.0",
      appVersionCode = 2,
      buildType = "release",
      packageName = "com.ziadev.loaders",
      is64Bit = true,
      installer = "com.android.vending",
      debuggable = false,
    ),
    app = AppFacts(
      firstInstallTimeMs = 1_765_000_000_000L,
      lastUpdateTimeMs = 1_765_500_000_000L,
      installer = "com.android.vending",
      debuggable = false,
      processUptimeSeconds = 812L,
      locale = "ar-EG",
      localeList = listOf("ar-EG", "en-US"),
      theme = "dark",
    ),
    device = DeviceFacts(
      manufacturer = "Samsung",
      model = "SM-A266B",
      device = "a26x",
      hardware = "mt6855",
      androidRelease = "15",
      apiLevel = 35,
      securityPatch = "2026-11-01",
      abis = listOf("arm64-v8a", "armeabi-v7a"),
      primaryAbi = "arm64-v8a",
      is64Bit = true,
      deviceFingerprintHash = "4b91c0d2a7e5",
    ),
    display = DisplayFacts(
      resolutionPx = "1080x2340",
      sizeDp = "393x851",
      densityDpi = 440,
      density = 2.75f,
      fontScale = 1.0f,
      smallestWidthDp = 392,
      orientation = "portrait",
      refreshRate = "120.0",
    ),
    storage = StorageFacts(
      internalTotalBytes = 126_579_605_504L,
      internalFreeBytes = 41_234_567_168L,
      internalAvailableToAppBytes = 40_967_888_896L,
      cacheFreeBytes = 40_967_888_896L,
      appData = BoundedSize(18_432_000L, capped = false),
      appCache = BoundedSize(268_435_456L, capped = true),
      mediaOutput = BoundedSize(1_048_576_000L, capped = false),
    ),
    memory = MemoryFacts(
      ramTotalBytes = 8_354_197_504L,
      ramAvailableBytes = 2_147_483_648L,
      lowRamDevice = false,
      memoryClassMiB = 512,
      largeMemoryClassMiB = 512,
      heapMaxBytes = 536_870_912L,
      heapUsedBytes = 96_468_992L,
      nativeHeapBytes = 41_943_040L,
    ),
    components = listOf(
      DiagnosticsComponentInfo(
        componentId = "yt-dlp",
        displayName = "yt-dlp",
        installedVersion = "2025.12.01",
        latestKnownVersion = "2025.12.15",
        status = "UPDATE_AVAILABLE",
        strategy = "RUNTIME_UPDATABLE",
        lastCheckedAt = null,
        lastUpdatedAt = null,
        rollbackAvailable = true,
        checksum = "a1b2c3d4e5f69999",
        assetUrl = "https://github.com/yt-dlp/yt-dlp/releases/latest/download/yt-dlp?foo=bar",
        liveProbe = "2025.12.01",
        includeLiveProbe = true,
      ),
      DiagnosticsComponentInfo(
        componentId = "cpython",
        displayName = "CPython",
        installedVersion = "${EngineRuntime.PYTHON_VERSION} (build constant)",
        latestKnownVersion = null,
        status = "UP_TO_DATE",
        strategy = "APP_RELEASE_BUNDLED",
      ),
    ),
    lastFailure = null,
    log = log,
    droppedLogEntries = dropped,
    reportId = "7f3c1a9e",
  )

  @Test
  fun emitsStableHeaderFixedSectionOrderAndEndMarker() {
    val report = DiagnosticsReport.build(
      snapshot = baseSnapshot(),
      nowMillis = 1_766_349_667_000L,
      timeZone = TimeZone.getTimeZone("UTC"),
    )
    val lines = report.lines()
    assertEquals("LOADERS-DIAGNOSTICS v1", lines.first())
    assertEquals("report_id: 7f3c1a9e", lines[2])
    assertEquals("app: 1.1.0 (2) release", lines[3])
    assertEquals("package: com.ziadev.loaders", lines[4])
    assertEquals("[END]", lines.last())

    val expectedOrder = listOf(
      "[APP]",
      "[DEVICE]",
      "[DISPLAY]",
      "[STORAGE]",
      "[MEMORY]",
      "[COMPONENTS]",
      "[LAST_FAILURE]",
      "[LOG]",
      "[END]",
    )
    var prevIndex = -1
    for (section in expectedOrder) {
      val idx = report.indexOf(section)
      assertTrue("Section $section missing or out of order", idx > prevIndex)
      prevIndex = idx
    }

    assertTrue(report.contains("3.8 (build constant)"))
    assertTrue(report.contains("last_checked: never"))
    assertTrue(report.contains("app_cache_bytes: >=268435456"))
    assertTrue(report.contains("# 0 entries, oldest first, 0 older dropped"))
    assertTrue(report.contains("(empty)"))
  }

  @Test
  fun capsReportAtOneMiBByDroppingOldestLogEntries() {
    val lineBody = "log payload word ".repeat(25) // ~425 chars
    val entries = (1..3_000).map { i ->
      LogEntry(
        seq = i.toLong(),
        at = 1_766_349_667_000L + i,
        level = LogLevel.INFO,
        tag = "Download",
        message = "#$i $lineBody",
      )
    }
    val report = DiagnosticsReport.build(
      snapshot = baseSnapshot(log = entries, dropped = 0),
      nowMillis = 1_766_349_667_000L,
      timeZone = TimeZone.getTimeZone("UTC"),
    )
    val bytes = report.toByteArray(Charsets.UTF_8).size
    assertTrue("Expected report <= 1 MiB, got $bytes", bytes <= DiagnosticsReport.MAX_REPORT_BYTES)
    assertTrue(report.endsWith("[END]"))
    assertTrue(report.contains("older dropped"))
    assertTrue(report.contains("[APP]"))
    assertTrue(report.contains("[COMPONENTS]"))
    assertTrue(report.contains("#3000"))
  }

  @Test
  fun formatsIso8601WithOffsetWithoutJavaTime() {
    val formatted = DiagnosticsReport.formatIso8601(
      epochMillis = 1_766_349_667_000L,
      timeZone = TimeZone.getTimeZone("GMT+02:00"),
    )
    assertTrue("Expected +02:00 offset, got $formatted", formatted.endsWith("+02:00"))
    assertTrue(Regex("""\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}\+02:00""").matches(formatted))
  }
}

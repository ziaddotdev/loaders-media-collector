package com.loadz

import com.loadz.core.Redactor
import com.loadz.domain.model.AppFacts
import com.loadz.domain.model.BoundedSize
import com.loadz.domain.model.DeviceFacts
import com.loadz.domain.model.DiagnosticsComponentInfo
import com.loadz.domain.model.DiagnosticsEnvironment
import com.loadz.domain.model.DiagnosticsSnapshot
import com.loadz.domain.model.DisplayFacts
import com.loadz.domain.model.FailurePhase
import com.loadz.domain.model.LogEntry
import com.loadz.domain.model.LogLevel
import com.loadz.domain.model.MemoryFacts
import com.loadz.domain.model.SandboxPaths
import com.loadz.domain.model.StorageFacts
import com.loadz.domain.model.UpdateFailure
import com.loadz.ui.screens.diagnostics.DiagnosticsReport
import org.junit.Assert.fail
import org.junit.Test
import java.util.TimeZone

class ReportLeakGateTest {

  @Test
  fun hostileSnapshotProducesReportMatchingNoForbiddenPatterns() {
    val sandbox = SandboxPaths(
      appDataDir = "/data/user/0/com.ziadev.loaders",
      appDataLegacyDir = "/data/data/com.ziadev.loaders",
      filesDir = "/data/user/0/com.ziadev.loaders/files",
      cacheDir = "/data/user/0/com.ziadev.loaders/cache",
      noBackupDir = "/data/user/0/com.ziadev.loaders/no_backup",
      externalAppDir = "/storage/emulated/0/Android/data/com.ziadev.loaders/files",
      mediaOutputDir = "/storage/emulated/0/Downloads/LOADERS",
    )

    val hostileUrl = "https://rr3---sn-host.googlevideo.com/videoplayback?expire=1739999999&sig=SecretSigValue999999999999999999999&cookie=session123"
    val hostileToken = "Zx9Cv8Bn7Mm6Ll5Kk4Jj3Hh2Gg1Ff0Dd"
    val hostileSnapshot = DiagnosticsSnapshot(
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
        processUptimeSeconds = 120L,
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
        abis = listOf("arm64-v8a"),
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
        internalTotalBytes = 100_000_000_000L,
        internalFreeBytes = 40_000_000_000L,
        internalAvailableToAppBytes = 38_000_000_000L,
        cacheFreeBytes = 38_000_000_000L,
        appData = BoundedSize(1024L, capped = false),
        appCache = BoundedSize(2048L, capped = false),
        mediaOutput = BoundedSize(4096L, capped = false),
      ),
      memory = MemoryFacts(
        ramTotalBytes = 8_000_000_000L,
        ramAvailableBytes = 2_000_000_000L,
        lowRamDevice = false,
        memoryClassMiB = 512,
        largeMemoryClassMiB = 512,
        heapMaxBytes = 536_870_912L,
        heapUsedBytes = 96_000_000L,
        nativeHeapBytes = 40_000_000L,
      ),
      components = listOf(
        DiagnosticsComponentInfo(
          componentId = "yt-dlp",
          displayName = "yt-dlp",
          installedVersion = "2025.12.01",
          latestKnownVersion = "2025.12.15",
          status = "UPDATE_AVAILABLE",
          strategy = "RUNTIME_UPDATABLE",
          lastCheckedAt = 1_765_500_000_000L,
          lastUpdatedAt = 1_765_400_000_000L,
          rollbackAvailable = true,
          checksum = "a1b2c3d4e5f678901234567890abcdef",
          assetUrl = "https://github.com/yt-dlp/yt-dlp/releases/download/2025.12.15/yt-dlp?token=$hostileToken",
          liveProbe = "2025.12.01",
          includeLiveProbe = true,
        ),
      ),
      lastFailure = UpdateFailure(
        at = 1_765_500_000_000L,
        phase = FailurePhase.DOWNLOAD,
        componentId = "yt-dlp",
        taskId = "8f21",
        exceptionType = "java.io.IOException",
        message = "Failed $hostileUrl email=alice@example.com phone=+201099887766 local=01099887766 path=/storage/emulated/0/DCIM/secret.mp4 data=/data/data/other.app/file.db token=$hostileToken",
        frames = listOf(
          "com.example.updates.OfficialComponentUpdateManager.downloadUpdate(OfficialComponentUpdateManager.kt:412) $hostileUrl",
        ),
        causes = listOf(
          "java.io.IOException: Authorization: Bearer $hostileToken Cookie: SID=secret",
        ),
      ),
      log = listOf(
        LogEntry(
          seq = 1L,
          at = 1_765_500_000_000L,
          level = LogLevel.ERROR,
          tag = "Download",
          message = "bad input $hostileUrl token=$hostileToken email=bob@test.org phone=+201122334455 path=/data/data/com.other/x.bin",
          stack = listOf(
            "com.example.download.DownloadQueueManager.failTask(DownloadQueueManager.kt:120) /storage/sdcard0/Movies/x.mp4",
          ),
        ),
      ),
      droppedLogEntries = 0,
      sandboxPaths = sandbox,
      reportId = "7f3c1a9e",
    )

    val report = DiagnosticsReport.build(
      snapshot = hostileSnapshot,
      nowMillis = 1_765_500_000_000L,
      timeZone = TimeZone.getTimeZone("UTC"),
    )

    val violations = mutableListOf<String>()
    for (pattern in Redactor.forbiddenPatterns) {
      val match = pattern.find(report)
      if (match != null) {
        violations.add("Pattern '${pattern.pattern}' matched '${match.value}'")
      }
    }
    if (violations.isNotEmpty()) {
      fail("Report leak gate failed:\n${violations.joinToString("\n")}")
    }
  }
}

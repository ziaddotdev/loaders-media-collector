package com.loadz.ui.screens.diagnostics

import android.app.ActivityManager
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.res.Configuration
import android.os.Build
import android.os.Debug
import android.os.Environment
import android.os.Process
import android.os.StatFs
import android.os.SystemClock
import android.view.WindowManager
import com.loadz.BuildConfig
import com.loadz.LoadersApplication
import com.loadz.core.DiagnosticsLog
import com.loadz.domain.engine.DownloadEngine
import com.loadz.domain.model.AppFacts
import com.loadz.domain.model.BoundedSize
import com.loadz.domain.model.ComponentRecord
import com.loadz.domain.model.DeviceFacts
import com.loadz.domain.model.DiagnosticsComponentInfo
import com.loadz.domain.model.DiagnosticsEnvironment
import com.loadz.domain.model.DisplayFacts
import com.loadz.domain.model.EngineRuntime
import com.loadz.domain.model.MemoryFacts
import com.loadz.domain.model.StorageFacts
import com.loadz.domain.model.UpdateFailure
import com.loadz.domain.updates.ComponentUpdateManager
import com.loadz.domain.updates.UpdateFailureStore
import com.loadz.updates.OfficialComponentUpdateManager
import kotlinx.coroutines.flow.first
import java.io.File
import java.security.MessageDigest
import java.util.Locale

interface DiagnosticsCollector<T> {
  val id: String
  suspend fun collect(): T
}

class EnvironmentCollector(
  private val context: Context,
) : DiagnosticsCollector<DiagnosticsEnvironment> {
  override val id: String = "environment"

  override suspend fun collect(): DiagnosticsEnvironment {
    val isDebuggable = (context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
    return DiagnosticsEnvironment(
      appVersion = BuildConfig.VERSION_NAME,
      appVersionCode = BuildConfig.VERSION_CODE,
      buildType = BuildConfig.BUILD_TYPE,
      packageName = BuildConfig.APPLICATION_ID,
      is64Bit = Process.is64Bit(),
      installer = resolveInstaller(context),
      debuggable = isDebuggable,
    )
  }
}

class AppFactsCollector(
  private val context: Context,
) : DiagnosticsCollector<AppFacts> {
  override val id: String = "app"

  override suspend fun collect(): AppFacts {
    val pkgInfo = runCatching {
      @Suppress("DEPRECATION")
      context.packageManager.getPackageInfo(context.packageName, 0)
    }.getOrNull()
    val config = context.resources.configuration
    val localeTags = buildList {
      val locales = config.locales
      for (i in 0 until locales.size()) {
        add(locales[i].toLanguageTag())
      }
    }
    val isDark = (config.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
    val uptimeSec = ((SystemClock.elapsedRealtime() - LoadersApplication.processStartElapsedMs) / 1000L)
      .coerceAtLeast(0L)
    val isDebuggable = (context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0

    return AppFacts(
      firstInstallTimeMs = pkgInfo?.firstInstallTime,
      lastUpdateTimeMs = pkgInfo?.lastUpdateTime,
      installer = resolveInstaller(context),
      debuggable = isDebuggable,
      processUptimeSeconds = uptimeSec,
      locale = localeTags.firstOrNull() ?: Locale.getDefault().toLanguageTag(),
      localeList = localeTags,
      theme = if (isDark) "dark" else "light",
    )
  }
}

class DeviceCollector : DiagnosticsCollector<DeviceFacts> {
  override val id: String = "device"

  override suspend fun collect(): DeviceFacts {
    val abis = Build.SUPPORTED_ABIS?.toList().orEmpty()
    val manufacturer = Build.MANUFACTURER.orEmpty()
      .replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.US) else it.toString() }
    val securityPatch = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
      Build.VERSION.SECURITY_PATCH.orEmpty().ifBlank { "unknown" }
    } else {
      "unknown"
    }
    val fingerprintHash = sha256Prefix12(Build.FINGERPRINT.orEmpty())
    return DeviceFacts(
      manufacturer = manufacturer.ifBlank { "unknown" },
      model = Build.MODEL.orEmpty().ifBlank { "unknown" },
      device = Build.DEVICE.orEmpty().ifBlank { "unknown" },
      hardware = Build.HARDWARE.orEmpty().ifBlank { "unknown" },
      androidRelease = Build.VERSION.RELEASE.orEmpty().ifBlank { "unknown" },
      apiLevel = Build.VERSION.SDK_INT,
      securityPatch = securityPatch,
      abis = abis,
      primaryAbi = abis.firstOrNull() ?: "unknown",
      is64Bit = Process.is64Bit(),
      deviceFingerprintHash = fingerprintHash,
    )
  }
}

class DisplayCollector(
  private val context: Context,
) : DiagnosticsCollector<DisplayFacts> {
  override val id: String = "display"

  override suspend fun collect(): DisplayFacts {
    val metrics = context.resources.displayMetrics
    val config = context.resources.configuration
    val wm = context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager

    val (widthPx, heightPx) = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && wm != null) {
      val bounds = wm.currentWindowMetrics.bounds
      bounds.width() to bounds.height()
    } else {
      metrics.widthPixels to metrics.heightPixels
    }

    val density = metrics.density.takeIf { it > 0f } ?: 1f
    val widthDp = (widthPx / density).toInt()
    val heightDp = (heightPx / density).toInt()

    val orientation = when (config.orientation) {
      Configuration.ORIENTATION_LANDSCAPE -> "landscape"
      Configuration.ORIENTATION_PORTRAIT -> "portrait"
      else -> "unknown"
    }

    val refreshRate = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && wm != null) {
      runCatching {
        val display = context.display ?: @Suppress("DEPRECATION") wm.defaultDisplay
        String.format(Locale.US, "%.1f", display.refreshRate)
      }.getOrDefault("unknown")
    } else {
      "unknown"
    }

    return DisplayFacts(
      resolutionPx = "${widthPx}x${heightPx}",
      sizeDp = "${widthDp}x${heightDp}",
      densityDpi = metrics.densityDpi,
      density = metrics.density,
      fontScale = config.fontScale,
      smallestWidthDp = config.smallestScreenWidthDp,
      orientation = orientation,
      refreshRate = refreshRate,
    )
  }
}

class StorageCollector(
  private val context: Context,
) : DiagnosticsCollector<StorageFacts> {
  override val id: String = "storage"

  override suspend fun collect(): StorageFacts {
    val internalStats = runCatching { StatFs(context.filesDir.path) }.getOrNull()
    val externalDir = context.getExternalFilesDir(null)
    val externalMounted = Environment.getExternalStorageState() == Environment.MEDIA_MOUNTED && externalDir != null
    val externalStats = if (externalMounted) {
      runCatching { StatFs(externalDir!!.path) }.getOrNull()
    } else {
      null
    }

    val mediaOutputDir = File(
      Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
      "LOADERS",
    )

    return StorageFacts(
      internalTotalBytes = internalStats?.totalBytes,
      internalFreeBytes = internalStats?.freeBytes,
      internalAvailableToAppBytes = runCatching { context.filesDir.usableSpace }.getOrNull(),
      cacheFreeBytes = runCatching { context.cacheDir.usableSpace }.getOrNull(),
      externalAppTotalBytes = externalStats?.totalBytes,
      externalAppFreeBytes = externalStats?.freeBytes,
      appData = boundedDirectorySize(context.filesDir, MAX_WALK_FILES),
      appCache = boundedDirectorySize(context.cacheDir, MAX_WALK_FILES),
      mediaOutput = if (mediaOutputDir.exists()) {
        boundedDirectorySize(mediaOutputDir, MAX_WALK_FILES)
      } else {
        BoundedSize(0L, capped = false)
      },
    )
  }

  companion object {
    const val MAX_WALK_FILES = 10_000

    internal fun boundedDirectorySize(root: File, maxFiles: Int): BoundedSize {
      if (!root.exists()) return BoundedSize(0L, capped = false)
      var totalBytes = 0L
      var seenFiles = 0
      val stack = ArrayDeque<File>()
      stack.addLast(root)
      while (stack.isNotEmpty()) {
        val current = stack.removeLast()
        val children = runCatching { current.listFiles() }.getOrNull() ?: continue
        for (child in children) {
          if (child.isDirectory) {
            stack.addLast(child)
          } else {
            totalBytes += child.length().coerceAtLeast(0L)
            seenFiles++
            if (seenFiles >= maxFiles) {
              return BoundedSize(totalBytes, capped = true)
            }
          }
        }
      }
      return BoundedSize(totalBytes, capped = false)
    }
  }
}

class MemoryCollector(
  private val context: Context,
) : DiagnosticsCollector<MemoryFacts> {
  override val id: String = "memory"

  override suspend fun collect(): MemoryFacts {
    val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
    val memInfo = ActivityManager.MemoryInfo()
    am?.getMemoryInfo(memInfo)
    val runtime = Runtime.getRuntime()
    val heapUsed = (runtime.totalMemory() - runtime.freeMemory()).coerceAtLeast(0L)
    return MemoryFacts(
      ramTotalBytes = if (am != null) memInfo.totalMem else null,
      ramAvailableBytes = if (am != null) memInfo.availMem else null,
      lowRamDevice = am?.isLowRamDevice ?: false,
      memoryClassMiB = am?.memoryClass ?: 0,
      largeMemoryClassMiB = am?.largeMemoryClass ?: 0,
      heapMaxBytes = runtime.maxMemory(),
      heapUsedBytes = heapUsed,
      nativeHeapBytes = Debug.getNativeHeapAllocatedSize().coerceAtLeast(0L),
    )
  }
}

class ComponentCollector(
  private val updateManager: ComponentUpdateManager,
  private val downloadEngine: DownloadEngine,
) : DiagnosticsCollector<List<DiagnosticsComponentInfo>> {
  override val id: String = "components"

  override suspend fun collect(): List<DiagnosticsComponentInfo> {
    val records = updateManager.observeComponents().first()
    val byId = records.associateBy { it.componentId }
    val cachedProbe = downloadEngine.getCachedYtDlpVersion()

    val orderedSpecs = listOf(
      OfficialComponentUpdateManager.ID_YT_DLP to "yt-dlp",
      OfficialComponentUpdateManager.ID_EJS to "yt-dlp-ejs",
      OfficialComponentUpdateManager.ID_WRAPPER to "youtubedl-android",
      OfficialComponentUpdateManager.ID_FFMPEG to "FFmpeg",
      OfficialComponentUpdateManager.ID_FFPROBE to "ffprobe",
      OfficialComponentUpdateManager.ID_JS_RUNTIME to "QuickJS Runtime",
    )

    val rows = mutableListOf<DiagnosticsComponentInfo>()
    for ((id, label) in orderedSpecs) {
      val record = byId[id]
      if (record != null) {
        rows.add(record.toDiagnosticsInfo(displayLabel = label, cachedYtDlpProbe = cachedProbe))
      } else {
        rows.add(
          DiagnosticsComponentInfo(
            componentId = id,
            displayName = label,
            installedVersion = "unknown",
            latestKnownVersion = null,
            status = "UNAVAILABLE",
            strategy = if (id == OfficialComponentUpdateManager.ID_YT_DLP) {
              "RUNTIME_UPDATABLE"
            } else {
              "APP_RELEASE_BUNDLED"
            },
            lastCheckedAt = null,
            lastUpdatedAt = null,
            rollbackAvailable = false,
            checksum = null,
            assetUrl = null,
            liveProbe = if (id == OfficialComponentUpdateManager.ID_YT_DLP) cachedProbe else null,
            includeLiveProbe = id == OfficialComponentUpdateManager.ID_YT_DLP,
          ),
        )
      }
    }

    // Synthesized CPython row (bundled inside youtubedl-android 0.18.1, no runtime probe API)
    rows.add(
      DiagnosticsComponentInfo(
        componentId = "cpython",
        displayName = "CPython",
        installedVersion = "${EngineRuntime.PYTHON_VERSION} (build constant)",
        latestKnownVersion = null,
        status = "UP_TO_DATE",
        strategy = "APP_RELEASE_BUNDLED",
        lastCheckedAt = null,
        lastUpdatedAt = null,
        rollbackAvailable = false,
        checksum = null,
        assetUrl = null,
      ),
    )

    return rows
  }

  private fun ComponentRecord.toDiagnosticsInfo(
    displayLabel: String,
    cachedYtDlpProbe: String?,
  ): DiagnosticsComponentInfo {
    val isYtDlp = componentId == OfficialComponentUpdateManager.ID_YT_DLP
    val installed = if (isYtDlp && !cachedYtDlpProbe.isNullOrBlank()) {
      cachedYtDlpProbe
    } else {
      installedVersion.ifBlank { "unknown" }
    }
    return DiagnosticsComponentInfo(
      componentId = componentId,
      displayName = displayLabel,
      installedVersion = installed,
      latestKnownVersion = latestKnownVersion,
      status = updateStatus.name,
      strategy = updateStrategy.name,
      lastCheckedAt = lastCheckedAt,
      lastUpdatedAt = lastUpdatedAt,
      rollbackAvailable = canRollback,
      checksum = checksum,
      assetUrl = downloadAssetUrl,
      liveProbe = if (isYtDlp) cachedYtDlpProbe else null,
      includeLiveProbe = isYtDlp,
    )
  }
}

class FailureCollector(
  private val failureStore: UpdateFailureStore,
) : DiagnosticsCollector<UpdateFailure?> {
  override val id: String = "last_failure"

  override suspend fun collect(): UpdateFailure? = failureStore.read()
}

class LogCollector(
  private val diagnosticsLog: DiagnosticsLog,
) : DiagnosticsCollector<DiagnosticsLog.Snapshot> {
  override val id: String = "log"

  override suspend fun collect(): DiagnosticsLog.Snapshot = diagnosticsLog.snapshot()
}

private fun resolveInstaller(context: Context): String {
  return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
    runCatching {
      context.packageManager.getInstallSourceInfo(context.packageName).installingPackageName ?: "null"
    }.getOrDefault("unknown")
  } else {
    "unknown"
  }
}

private fun sha256Prefix12(input: String): String {
  if (input.isBlank()) return "unknown"
  return runCatching {
    val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
    val hex = StringBuilder(digest.size * 2)
    for (b in digest) {
      hex.append(String.format(Locale.US, "%02x", b))
    }
    hex.substring(0, 12)
  }.getOrDefault("unknown")
}

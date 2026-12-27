package com.loadz.domain.model

import kotlinx.serialization.Serializable

enum class LogLevel(val short: Char) {
  VERBOSE('V'),
  DEBUG('D'),
  INFO('I'),
  WARN('W'),
  ERROR('E'),
  ASSERT('A'),
}

@Serializable
enum class FailurePhase {
  CHECK,
  DOWNLOAD,
  VERIFY,
  INSTALL,
  ROLLBACK,
  MERGE,
  EXTRACT,
  OTHER,
}

enum class UserEvent {
  OPENED_DIAGNOSTICS,
  COPIED_REPORT,
  SHARED_REPORT_TEXT,
  SHARED_REPORT_FILE,
  CLEARED_LOG,
  TOGGLED_VERBOSE_LOGGING,
  REFRESHED_DIAGNOSTICS,
}

data class LogEntry(
  val seq: Long,
  val at: Long,
  val level: LogLevel,
  val tag: String,
  val message: String,
  val stack: List<String> = emptyList(),
)

@Serializable
data class UpdateFailure(
  val at: Long,
  val phase: FailurePhase,
  val componentId: String? = null,
  val taskId: String? = null,
  val exceptionType: String,
  val message: String,
  val frames: List<String> = emptyList(),
  val causes: List<String> = emptyList(),
)

data class SandboxPaths(
  val appDataDir: String = "",
  val appDataLegacyDir: String = "",
  val filesDir: String = "",
  val cacheDir: String = "",
  val noBackupDir: String = "",
  val externalAppDir: String = "",
  val mediaOutputDir: String = "",
)

data class DiagnosticsEnvironment(
  val appVersion: String = "unknown",
  val appVersionCode: Int = 0,
  val buildType: String = "unknown",
  val packageName: String = "unknown",
  val is64Bit: Boolean = false,
  val installer: String = "unknown",
  val debuggable: Boolean = false,
)

data class AppFacts(
  val firstInstallTimeMs: Long? = null,
  val lastUpdateTimeMs: Long? = null,
  val installer: String = "unknown",
  val debuggable: Boolean = false,
  val processUptimeSeconds: Long = 0L,
  val locale: String = "unknown",
  val localeList: List<String> = emptyList(),
  val theme: String = "unknown",
  val unavailableReason: String? = null,
)

data class DeviceFacts(
  val manufacturer: String = "unknown",
  val model: String = "unknown",
  val device: String = "unknown",
  val hardware: String = "unknown",
  val androidRelease: String = "unknown",
  val apiLevel: Int = 0,
  val securityPatch: String = "unknown",
  val abis: List<String> = emptyList(),
  val primaryAbi: String = "unknown",
  val is64Bit: Boolean = false,
  val deviceFingerprintHash: String = "unknown",
  val unavailableReason: String? = null,
)

data class DisplayFacts(
  val resolutionPx: String = "unknown",
  val sizeDp: String = "unknown",
  val densityDpi: Int = 0,
  val density: Float = 0f,
  val fontScale: Float = 1f,
  val smallestWidthDp: Int = 0,
  val orientation: String = "unknown",
  val refreshRate: String = "unknown",
  val unavailableReason: String? = null,
)

data class BoundedSize(
  val bytes: Long,
  val capped: Boolean = false,
)

data class StorageFacts(
  val internalTotalBytes: Long? = null,
  val internalFreeBytes: Long? = null,
  val internalAvailableToAppBytes: Long? = null,
  val cacheFreeBytes: Long? = null,
  val externalAppTotalBytes: Long? = null,
  val externalAppFreeBytes: Long? = null,
  val appData: BoundedSize? = null,
  val appCache: BoundedSize? = null,
  val mediaOutput: BoundedSize? = null,
  val unavailableReason: String? = null,
)

data class MemoryFacts(
  val ramTotalBytes: Long? = null,
  val ramAvailableBytes: Long? = null,
  val lowRamDevice: Boolean = false,
  val memoryClassMiB: Int = 0,
  val largeMemoryClassMiB: Int = 0,
  val heapMaxBytes: Long = 0L,
  val heapUsedBytes: Long = 0L,
  val nativeHeapBytes: Long = 0L,
  val unavailableReason: String? = null,
)

data class DiagnosticsComponentInfo(
  val componentId: String,
  val displayName: String,
  val installedVersion: String,
  val latestKnownVersion: String? = null,
  val status: String,
  val strategy: String,
  val lastCheckedAt: Long? = null,
  val lastUpdatedAt: Long? = null,
  val rollbackAvailable: Boolean = false,
  val checksum: String? = null,
  val assetUrl: String? = null,
  val liveProbe: String? = null,
  val includeLiveProbe: Boolean = false,
)

data class DiagnosticsSnapshot(
  val environment: DiagnosticsEnvironment,
  val app: AppFacts,
  val device: DeviceFacts,
  val display: DisplayFacts,
  val storage: StorageFacts,
  val memory: MemoryFacts,
  val components: List<DiagnosticsComponentInfo> = emptyList(),
  val componentsUnavailableReason: String? = null,
  val lastFailure: UpdateFailure? = null,
  val log: List<LogEntry> = emptyList(),
  val droppedLogEntries: Int = 0,
  val sandboxPaths: SandboxPaths = SandboxPaths(),
  val reportId: String? = null,
)

object EngineRuntime {
  /** Bundled CPython version recorded next to youtubedl-android 0.18.1 (not probed at runtime). */
  const val PYTHON_VERSION: String = "3.8"
}

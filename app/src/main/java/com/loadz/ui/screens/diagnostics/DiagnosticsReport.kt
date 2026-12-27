package com.loadz.ui.screens.diagnostics

import com.loadz.core.DiagnosticsLog
import com.loadz.core.Redactor
import com.loadz.domain.model.AppFacts
import com.loadz.domain.model.BoundedSize
import com.loadz.domain.model.DeviceFacts
import com.loadz.domain.model.DiagnosticsComponentInfo
import com.loadz.domain.model.DiagnosticsEnvironment
import com.loadz.domain.model.DiagnosticsSnapshot
import com.loadz.domain.model.DisplayFacts
import com.loadz.domain.model.LogEntry
import com.loadz.domain.model.MemoryFacts
import com.loadz.domain.model.SandboxPaths
import com.loadz.domain.model.StorageFacts
import com.loadz.domain.model.UpdateFailure
import java.security.SecureRandom
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs

object DiagnosticsReport {
  const val FORMAT_HEADER = "LOADERS-DIAGNOSTICS v1"
  const val FOOTER_MARKER = "[END]"
  const val MAX_LINE_CHARS = 512
  const val MAX_REPORT_BYTES = 1024 * 1024 // 1 MiB

  private val secureRandom = SecureRandom()

  fun build(
    snapshot: DiagnosticsSnapshot,
    nowMillis: Long = System.currentTimeMillis(),
    timeZone: TimeZone = TimeZone.getDefault(),
  ): String {
    val sandbox = snapshot.sandboxPaths
    val reportId = snapshot.reportId
      ?.lowercase(Locale.US)
      ?.filter { it in '0'..'9' || it in 'a'..'f' }
      ?.take(8)
      ?.takeIf { it.isNotEmpty() }
      ?: generateReportId()

    val prefixSb = StringBuilder(4096)
    renderHeader(prefixSb, snapshot.environment, nowMillis, reportId, sandbox, timeZone)
    renderApp(prefixSb, snapshot.app, sandbox, timeZone)
    renderDevice(prefixSb, snapshot.device, sandbox)
    renderDisplay(prefixSb, snapshot.display, sandbox)
    renderStorage(prefixSb, snapshot.storage, sandbox)
    renderMemory(prefixSb, snapshot.memory, sandbox)
    renderComponents(prefixSb, snapshot.components, snapshot.componentsUnavailableReason, sandbox, timeZone)
    renderLastFailure(prefixSb, snapshot.lastFailure, sandbox, timeZone)

    val prefix = prefixSb.toString()
    val footer = "\n$FOOTER_MARKER"

    val entries = snapshot.log
    val baseDropped = snapshot.droppedLogEntries.coerceAtLeast(0)
    val prefixAndFooterBytes = prefix.toByteArray(Charsets.UTF_8).size +
      footer.toByteArray(Charsets.UTF_8).size

    // First try rendering full log; if over 1 MiB, drop oldest entries until it fits.
    var startIndex = 0
    var renderedLog = renderLogSection(
      entries = entries,
      startIndex = startIndex,
      dropped = baseDropped,
      sandbox = sandbox,
      timeZone = timeZone,
    )
    var totalBytes = prefixAndFooterBytes + renderedLog.toByteArray(Charsets.UTF_8).size

    if (totalBytes > MAX_REPORT_BYTES && entries.isNotEmpty()) {
      // Binary search smallest startIndex that fits within MAX_REPORT_BYTES
      var low = 1
      var high = entries.size
      var best = entries.size
      while (low <= high) {
        val mid = (low + high) ushr 1
        val candidate = renderLogSection(
          entries = entries,
          startIndex = mid,
          dropped = baseDropped + mid,
          sandbox = sandbox,
          timeZone = timeZone,
        )
        val size = prefixAndFooterBytes + candidate.toByteArray(Charsets.UTF_8).size
        if (size <= MAX_REPORT_BYTES) {
          best = mid
          high = mid - 1
        } else {
          low = mid + 1
        }
      }
      startIndex = best
      renderedLog = renderLogSection(
        entries = entries,
        startIndex = startIndex,
        dropped = baseDropped + startIndex,
        sandbox = sandbox,
        timeZone = timeZone,
      )
    }

    return prefix + renderedLog + footer
  }

  fun buildMinimalErrorReport(
    environment: DiagnosticsEnvironment,
    errorType: String,
    nowMillis: Long = System.currentTimeMillis(),
    timeZone: TimeZone = TimeZone.getDefault(),
  ): String {
    val sb = StringBuilder(512)
    val reportId = generateReportId()
    val sandbox = SandboxPaths()
    renderHeader(sb, environment, nowMillis, reportId, sandbox, timeZone)
    sb.appendLine()
    sb.appendLine(capLine("error: report build failed, ${safe(errorType, sandbox)}"))
    sb.appendLine()
    sb.append(FOOTER_MARKER)
    return sb.toString()
  }

  fun formatSummarySize(byteCount: Int): String {
    return when {
      byteCount < 1024 -> "$byteCount B"
      byteCount < 1024 * 1024 -> String.format(Locale.US, "%.1f KiB", byteCount / 1024.0)
      else -> String.format(Locale.US, "%.2f MiB", byteCount / (1024.0 * 1024.0))
    }
  }

  fun formatBytes(bytes: Long): String {
    val human = when {
      bytes < 1024L -> "$bytes B"
      bytes < 1024L * 1024L -> String.format(Locale.US, "%.1f KiB", bytes / 1024.0)
      bytes < 1024L * 1024L * 1024L -> String.format(Locale.US, "%.1f MiB", bytes / (1024.0 * 1024.0))
      else -> String.format(Locale.US, "%.1f GiB", bytes / (1024.0 * 1024.0 * 1024.0))
    }
    return "$bytes ($human)"
  }

  fun formatBoundedBytes(size: BoundedSize?): String {
    if (size == null) return "unknown"
    val formatted = formatBytes(size.bytes)
    return if (size.capped) ">=$formatted" else formatted
  }

  fun formatIso8601(
    epochMillis: Long,
    timeZone: TimeZone = TimeZone.getDefault(),
  ): String {
    val sdf = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US)
    sdf.timeZone = timeZone
    val offsetMillis = timeZone.getOffset(epochMillis)
    val sign = if (offsetMillis >= 0) '+' else '-'
    val totalMinutes = abs(offsetMillis) / 60_000
    val hours = totalMinutes / 60
    val minutes = totalMinutes % 60
    val offset = String.format(Locale.US, "%c%02d:%02d", sign, hours, minutes)
    return "${sdf.format(Date(epochMillis))}$offset"
  }

  fun formatLogTime(
    epochMillis: Long,
    timeZone: TimeZone = TimeZone.getDefault(),
  ): String {
    val sdf = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)
    sdf.timeZone = timeZone
    return sdf.format(Date(epochMillis))
  }

  private fun generateReportId(): String {
    val value = secureRandom.nextInt()
    return String.format(Locale.US, "%08x", value)
  }

  private fun renderHeader(
    sb: StringBuilder,
    env: DiagnosticsEnvironment,
    nowMillis: Long,
    reportId: String,
    sandbox: SandboxPaths,
    timeZone: TimeZone,
  ) {
    sb.appendLine(FORMAT_HEADER)
    sb.appendLine(capLine("generated: ${formatIso8601(nowMillis, timeZone)}"))
    sb.appendLine(capLine("report_id: $reportId"))
    sb.appendLine(
      capLine(
        "app: ${safe(env.appVersion, sandbox)} (${env.appVersionCode}) ${safe(env.buildType, sandbox)}",
      ),
    )
    sb.appendLine(capLine("package: ${safe(env.packageName, sandbox)}"))
    sb.appendLine(capLine("engine: Rocky Engine"))
  }

  private fun renderApp(
    sb: StringBuilder,
    app: AppFacts,
    sandbox: SandboxPaths,
    timeZone: TimeZone,
  ) {
    sb.appendLine()
    sb.appendLine("[APP]")
    val appUnavailable = app.unavailableReason
    if (appUnavailable != null) {
      sb.appendLine(capLine("unavailable: ${safe(appUnavailable, sandbox)}"))
      return
    }
    sb.appendLine(
      capLine("first_install: ${app.firstInstallTimeMs?.let { formatIso8601(it, timeZone) } ?: "unknown"}"),
    )
    sb.appendLine(
      capLine("last_update: ${app.lastUpdateTimeMs?.let { formatIso8601(it, timeZone) } ?: "unknown"}"),
    )
    sb.appendLine(capLine("installer: ${safe(app.installer, sandbox)}"))
    sb.appendLine(capLine("debuggable: ${app.debuggable}"))
    sb.appendLine(capLine("process_uptime_s: ${app.processUptimeSeconds.coerceAtLeast(0L)}"))
    sb.appendLine(capLine("locale: ${safe(app.locale, sandbox)}"))
    val localeListStr = if (app.localeList.isEmpty()) "none" else app.localeList.joinToString(",") { safe(it, sandbox) }
    sb.appendLine(capLine("locale_list: $localeListStr"))
    sb.appendLine(capLine("theme: ${safe(app.theme, sandbox)}"))
  }

  private fun renderDevice(
    sb: StringBuilder,
    device: DeviceFacts,
    sandbox: SandboxPaths,
  ) {
    sb.appendLine()
    sb.appendLine("[DEVICE]")
    val deviceUnavailable = device.unavailableReason
    if (deviceUnavailable != null) {
      sb.appendLine(capLine("unavailable: ${safe(deviceUnavailable, sandbox)}"))
      return
    }
    sb.appendLine(capLine("manufacturer: ${safe(device.manufacturer, sandbox)}"))
    sb.appendLine(capLine("model: ${safe(device.model, sandbox)}"))
    sb.appendLine(capLine("device: ${safe(device.device, sandbox)}"))
    sb.appendLine(capLine("hardware: ${safe(device.hardware, sandbox)}"))
    sb.appendLine(capLine("android_release: ${safe(device.androidRelease, sandbox)}"))
    sb.appendLine(capLine("api_level: ${device.apiLevel}"))
    sb.appendLine(capLine("security_patch: ${safe(device.securityPatch, sandbox)}"))
    val abisStr = if (device.abis.isEmpty()) "none" else device.abis.joinToString(", ") { safe(it, sandbox) }
    sb.appendLine(capLine("abis: $abisStr"))
    sb.appendLine(capLine("primary_abi: ${safe(device.primaryAbi, sandbox)}"))
    sb.appendLine(capLine("is_64_bit: ${device.is64Bit}"))
    sb.appendLine(capLine("device_fingerprint_hash: ${safe(device.deviceFingerprintHash, sandbox)}"))
  }

  private fun renderDisplay(
    sb: StringBuilder,
    display: DisplayFacts,
    sandbox: SandboxPaths,
  ) {
    sb.appendLine()
    sb.appendLine("[DISPLAY]")
    val displayUnavailable = display.unavailableReason
    if (displayUnavailable != null) {
      sb.appendLine(capLine("unavailable: ${safe(displayUnavailable, sandbox)}"))
      return
    }
    sb.appendLine(capLine("resolution_px: ${safe(display.resolutionPx, sandbox)}"))
    sb.appendLine(capLine("size_dp: ${safe(display.sizeDp, sandbox)}"))
    sb.appendLine(capLine("density_dpi: ${display.densityDpi}"))
    sb.appendLine(capLine("density: ${String.format(Locale.US, "%.2f", display.density).trimEnd('0').trimEnd('.')}"))
    sb.appendLine(capLine("font_scale: ${String.format(Locale.US, "%.2f", display.fontScale).trimEnd('0').trimEnd('.').ifEmpty { "0" }}"))
    sb.appendLine(capLine("smallest_width_dp: ${display.smallestWidthDp}"))
    sb.appendLine(capLine("orientation: ${safe(display.orientation, sandbox)}"))
    sb.appendLine(capLine("refresh_rate: ${safe(display.refreshRate, sandbox)}"))
  }

  private fun renderStorage(
    sb: StringBuilder,
    storage: StorageFacts,
    sandbox: SandboxPaths,
  ) {
    sb.appendLine()
    sb.appendLine("[STORAGE]")
    val storageUnavailable = storage.unavailableReason
    if (storageUnavailable != null) {
      sb.appendLine(capLine("unavailable: ${safe(storageUnavailable, sandbox)}"))
      return
    }
    sb.appendLine(capLine("internal_total: ${storage.internalTotalBytes?.let(::formatBytes) ?: "unknown"}"))
    sb.appendLine(capLine("internal_free: ${storage.internalFreeBytes?.let(::formatBytes) ?: "unknown"}"))
    sb.appendLine(capLine("internal_available_to_app: ${storage.internalAvailableToAppBytes?.let(::formatBytes) ?: "unknown"}"))
    sb.appendLine(capLine("cache_free: ${storage.cacheFreeBytes?.let(::formatBytes) ?: "unknown"}"))
    storage.externalAppTotalBytes?.let {
      sb.appendLine(capLine("external_app_total: ${formatBytes(it)}"))
    }
    storage.externalAppFreeBytes?.let {
      sb.appendLine(capLine("external_app_free: ${formatBytes(it)}"))
    }
    sb.appendLine(capLine("app_data_bytes: ${formatBoundedBytes(storage.appData)}"))
    sb.appendLine(capLine("app_cache_bytes: ${formatBoundedBytes(storage.appCache)}"))
    sb.appendLine(capLine("media_output_bytes: ${formatBoundedBytes(storage.mediaOutput)}"))
  }

  private fun renderMemory(
    sb: StringBuilder,
    memory: MemoryFacts,
    sandbox: SandboxPaths,
  ) {
    sb.appendLine()
    sb.appendLine("[MEMORY]")
    val memoryUnavailable = memory.unavailableReason
    if (memoryUnavailable != null) {
      sb.appendLine(capLine("unavailable: ${safe(memoryUnavailable, sandbox)}"))
      return
    }
    sb.appendLine(capLine("ram_total: ${memory.ramTotalBytes?.let(::formatBytes) ?: "unknown"}"))
    sb.appendLine(capLine("ram_available: ${memory.ramAvailableBytes?.let(::formatBytes) ?: "unknown"}"))
    sb.appendLine(capLine("low_ram_device: ${memory.lowRamDevice}"))
    sb.appendLine(capLine("memory_class: ${memory.memoryClassMiB}"))
    sb.appendLine(capLine("large_memory_class: ${memory.largeMemoryClassMiB}"))
    sb.appendLine(capLine("heap_max: ${formatBytes(memory.heapMaxBytes)}"))
    sb.appendLine(capLine("heap_used: ${formatBytes(memory.heapUsedBytes)}"))
    sb.appendLine(capLine("native_heap: ${formatBytes(memory.nativeHeapBytes)}"))
  }

  private fun renderComponents(
    sb: StringBuilder,
    components: List<DiagnosticsComponentInfo>,
    unavailableReason: String?,
    sandbox: SandboxPaths,
    timeZone: TimeZone,
  ) {
    sb.appendLine()
    sb.appendLine("[COMPONENTS]")
    if (unavailableReason != null) {
      sb.appendLine(capLine("unavailable: ${safe(unavailableReason, sandbox)}"))
      return
    }
    if (components.isEmpty()) {
      sb.appendLine("none")
      return
    }
    for (component in components) {
      sb.appendLine(capLine(safe(component.displayName, sandbox)))
      sb.appendLine(capLine("  installed: ${safe(component.installedVersion, sandbox)}"))
      sb.appendLine(capLine("  latest_known: ${component.latestKnownVersion?.takeIf { it.isNotBlank() }?.let { safe(it, sandbox) } ?: "unknown"}"))
      sb.appendLine(capLine("  status: ${safe(component.status, sandbox)}"))
      sb.appendLine(capLine("  strategy: ${safe(component.strategy, sandbox)}"))
      sb.appendLine(capLine("  last_checked: ${component.lastCheckedAt?.let { formatIso8601(it, timeZone) } ?: "never"}"))
      sb.appendLine(capLine("  last_updated: ${component.lastUpdatedAt?.let { formatIso8601(it, timeZone) } ?: "never"}"))
      sb.appendLine(capLine("  rollback: ${if (component.rollbackAvailable) "available" else "unavailable"}"))
      val checksum = component.checksum
        ?.trim()
        ?.takeIf { it.isNotEmpty() }
        ?.take(12)
        ?.let { safe(it, sandbox) }
        ?: "none"
      sb.appendLine(capLine("  checksum: $checksum"))
      val asset = Redactor.stripUrlToHostAndLeaf(component.assetUrl)
      sb.appendLine(capLine("  asset: ${safe(asset, sandbox)}"))
      if (component.includeLiveProbe) {
        val probe = component.liveProbe?.takeIf { it.isNotBlank() }?.let { safe(it, sandbox) } ?: "unknown"
        sb.appendLine(capLine("  live_probe: $probe"))
      }
    }
  }

  private fun renderLastFailure(
    sb: StringBuilder,
    failure: UpdateFailure?,
    sandbox: SandboxPaths,
    timeZone: TimeZone,
  ) {
    sb.appendLine()
    sb.appendLine("[LAST_FAILURE]")
    if (failure == null) {
      sb.appendLine("none")
      return
    }
    sb.appendLine(capLine("when: ${formatIso8601(failure.at, timeZone)}"))
    sb.appendLine(capLine("phase: ${failure.phase.name}"))
    sb.appendLine(capLine("component: ${failure.componentId?.takeIf { it.isNotBlank() }?.let { safe(it, sandbox) } ?: "n/a"}"))
    sb.appendLine(capLine("task_id: ${failure.taskId?.takeIf { it.isNotBlank() }?.let { safe(it, sandbox) } ?: "n/a"}"))
    sb.appendLine(capLine("exception_type: ${safe(failure.exceptionType, sandbox)}"))
    sb.appendLine(capLine("message: ${safe(failure.message, sandbox)}"))
    sb.appendLine("frames:")
    if (failure.frames.isEmpty()) {
      sb.appendLine("  none")
    } else {
      for (frame in failure.frames.take(30)) {
        sb.appendLine(capLine("  at ${safe(frame, sandbox)}"))
      }
    }
    sb.appendLine("cause_chain:")
    if (failure.causes.isEmpty()) {
      sb.appendLine("  none")
    } else {
      for (cause in failure.causes.take(3)) {
        sb.appendLine(capLine("  Caused by: ${safe(cause, sandbox)}"))
      }
    }
  }

  private fun renderLogSection(
    entries: List<LogEntry>,
    startIndex: Int,
    dropped: Int,
    sandbox: SandboxPaths,
    timeZone: TimeZone,
  ): String {
    val sb = StringBuilder()
    val shownCount = (entries.size - startIndex).coerceAtLeast(0)
    sb.appendLine()
    sb.appendLine("[LOG]")
    sb.appendLine("# $shownCount entries, oldest first, $dropped older dropped")
    if (dropped > 0) {
      sb.appendLine("[log] $dropped older entries dropped from a ${DiagnosticsLog.DEFAULT_CAPACITY}-entry buffer")
    }
    if (shownCount == 0) {
      sb.appendLine("(empty)")
      return sb.toString()
    }
    for (i in startIndex until entries.size) {
      val entry = entries[i]
      val time = formatLogTime(entry.at, timeZone)
      val tag = DiagnosticsLog.sanitizeTag(entry.tag)
      val message = safe(entry.message, sandbox)
      sb.appendLine(capLine("$time ${entry.level.short}/$tag $message"))
      for (frame in entry.stack.take(DiagnosticsLog.MAX_STACK_FRAMES)) {
        sb.appendLine(capLine("    at ${safe(frame, sandbox)}"))
      }
    }
    return sb.toString()
  }

  private fun safe(value: String, sandbox: SandboxPaths): String {
    val trimmed = value.ifEmpty { "unknown" }
    val redacted = Redactor.redact(trimmed, sandbox)
    return redacted.ifEmpty { "unknown" }
  }

  private fun capLine(line: String): String {
    return if (line.length <= MAX_LINE_CHARS) line else line.take(MAX_LINE_CHARS - 1) + "…"
  }
}

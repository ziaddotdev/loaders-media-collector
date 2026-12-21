package com.example.ui.screens.diagnostics

import android.os.Build
import com.example.BuildConfig
import com.example.domain.model.ComponentRecord
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Facts about this install that do not change while the screen is open: app version, build type,
 * Android version and device model. These are the first things anyone asks for when a build misbehaves.
 */
data class DiagnosticsEnvironment(
  val appVersion: String,
  val buildType: String,
  val packageName: String,
  val androidRelease: String,
  val androidSdk: Int,
  val device: String,
  val primaryAbi: String,
) {
  companion object {
    fun current(): DiagnosticsEnvironment = DiagnosticsEnvironment(
      appVersion = "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
      buildType = BuildConfig.BUILD_TYPE,
      packageName = BuildConfig.APPLICATION_ID,
      androidRelease = Build.VERSION.RELEASE.orEmpty().ifBlank { "unknown" },
      androidSdk = Build.VERSION.SDK_INT,
      device = listOf(Build.MANUFACTURER, Build.MODEL)
        .filter { it.isNotBlank() }
        .joinToString(" ")
        .replaceFirstChar { it.uppercase() },
      primaryAbi = Build.SUPPORTED_ABIS.firstOrNull().orEmpty(),
    )
  }
}

/**
 * Builds the text that the Diagnostics screen copies to the clipboard and shares.
 *
 * The report is plain text on purpose: it is meant to be pasted into a message or a bug report, so
 * the labels stay in English regardless of the app language.
 */
object DiagnosticsReport {

  private val timestampFormat = SimpleDateFormat("yyyy-MM-dd HH:mm:ss Z", Locale.US)

  fun build(
    environment: DiagnosticsEnvironment,
    components: List<ComponentRecord>,
    logLines: List<String>,
    now: Date = Date(),
  ): String = buildString {
    appendLine("LOADERS diagnostics report")
    appendLine("Generated: ${timestampFormat.format(now)}")
    appendLine("App: ${environment.appVersion} · ${environment.buildType}")
    appendLine("Package: ${environment.packageName}")
    appendLine("Android: ${environment.androidRelease} (API ${environment.androidSdk})")
    appendLine("Device: ${environment.device} · ${environment.primaryAbi}")
    appendLine()
    appendLine("Components")
    if (components.isEmpty()) {
      appendLine("(none recorded yet)")
    } else {
      components.forEach { component ->
        appendLine(
          "${component.displayName} · installed ${component.installedVersion} · " +
            "latest ${component.latestKnownVersion ?: "unknown"} · " +
            "status ${component.updateStatus} · " +
            "rollback ${if (component.canRollback) "available" else "unavailable"}",
        )
      }
    }
    appendLine()
    appendLine("Log (${logLines.size} lines, oldest first)")
    if (logLines.isEmpty()) {
      appendLine("(empty)")
    } else {
      logLines.forEach { line -> appendLine(line) }
    }
  }
}

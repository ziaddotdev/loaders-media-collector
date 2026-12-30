package com.loadz.support

/**
 * Where a report is mailed, and what the mail says.
 *
 * The address lives here and nowhere else: it is the one line to change when the support mailbox
 * changes.
 */
object SupportEmail {

  /** The support mailbox every report is addressed to. */
  const val ADDRESS = "ZIAdyru@gmail.com"

  fun subject(report: SupportReport): String =
    "LOADERS report ${report.appVersion} — ${report.deviceInfo}"

  fun body(report: SupportReport): String = buildString {
    append(report.description)
    appendLine()
    appendLine()
    appendLine("—")
    appendLine("App: ${report.appVersion}")
    appendLine("Device: ${report.deviceInfo}")
    report.errorSummary?.let { appendLine("Last error: $it") }
    report.contactEmail?.let { appendLine("Contact: $it") }
  }
}

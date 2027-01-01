package com.loadz.support

import com.loadz.core.ErrorCode

/** The stage of the app where a failure happened, as reported to the developer. */
enum class SupportPhase(val wireName: String) {
  DOWNLOAD("download"),
  TRANSCODE("transcode"),
  ENGINE("engine"),
}

/**
 * A support report.
 *
 * Every value here is either typed by the user or built from fixed, non-identifying pieces:
 * version numbers, a device model name, and enum names plus digits. The report therefore
 * cannot carry a link, a media title, a file path, an account name, or any other personal data.
 */
data class SupportReport(
  val description: String,
  val appVersion: String,
  val deviceInfo: String,
  val errorSummary: String?,
  val contactEmail: String?,
)

object SupportReportBuilder {

  const val MAX_DESCRIPTION_LENGTH = 4000

  private val WHITESPACE_REGEX = Regex("\\s+")
  private val EMAIL_REGEX = Regex("^[^\\s@]+@[^\\s@]+\\.[A-Za-z]{2,}$")

  // Only a status code that follows an explicit HTTP/status keyword is accepted, so numbers
  // such as a resolution (480p) or a format id can never be mistaken for a status code.
  private val HTTP_STATUS_REGEX = Regex(
    "(?i)\\b(?:http(?:\\s*error|\\s*status(?:\\s*code)?)?|status(?:\\s*code)?|response\\s*code)\\b[\\s:=#]*([1-5]\\d{2})\\b",
  )

  fun build(
    description: String,
    appVersionName: String,
    appVersionCode: Int,
    manufacturer: String,
    model: String,
    androidRelease: String,
    sdkInt: Int,
    errorCodeName: String?,
    httpStatus: Int?,
    contactEmail: String?,
  ): SupportReport = SupportReport(
    description = description.trim().take(MAX_DESCRIPTION_LENGTH),
    appVersion = appVersionLabel(appVersionName, appVersionCode),
    deviceInfo = deviceLabel(manufacturer, model, androidRelease, sdkInt),
    errorSummary = errorSummary(errorCodeName, httpStatus),
    contactEmail = normalizeEmail(contactEmail),
  )

  /**
   * The block the GitHub form asks for, ready to paste: version, device, the error summary, and the
   * words the user typed. Plain labelled lines so the form's fields can be filled without guessing.
   */
  fun clipboardBlock(
    appVersion: String,
    device: String,
    errorSummary: String?,
    description: String,
  ): String = buildString {
    appendLine("LOADERS $appVersion")
    appendLine("Device: $device")
    errorSummary?.let { appendLine("Error: $it") }
    if (description.isNotBlank()) {
      appendLine()
      appendLine(description.trim())
    }
  }.trimEnd()

  fun appVersionLabel(versionName: String, versionCode: Int): String {
    val name = versionName.trim().ifEmpty { "unknown" }
    return "$name ($versionCode)"
  }

  fun deviceLabel(
    manufacturer: String,
    model: String,
    androidRelease: String,
    sdkInt: Int,
  ): String {
    val hardware = "$manufacturer $model"
      .trim()
      .replace(WHITESPACE_REGEX, " ")
      .take(48)
    val android = "Android ${androidRelease.trim().ifEmpty { "unknown" }} (API $sdkInt)"
    return if (hardware.isBlank()) android else "$hardware, $android"
  }

  fun errorSummaryFromMessage(errorCodeName: String?, rawErrorMessage: String?): String? =
    errorSummary(errorCodeName, httpStatusFrom(rawErrorMessage))

  /**
   * A summary of the last error that keeps only the error type, the stage, and the HTTP status
   * code when one is present. Returns null when nothing safe can be derived, in which case the
   * field is left out of the report entirely.
   */
  fun errorSummary(errorCodeName: String?, httpStatus: Int?): String? {
    val code = errorCodeName?.let { name -> ErrorCode.entries.firstOrNull { it.name == name } }
    val status = httpStatus?.takeIf { it in 400..599 }
    if (code == null && status == null) return null

    val parts = mutableListOf<String>()
    if (code != null) {
      parts += "code=${code.name}"
      parts += "phase=${phaseFor(code).wireName}"
    } else {
      parts += "phase=unknown"
    }
    if (status != null) parts += "http=$status"
    return parts.joinToString("; ")
  }

  fun phaseFor(code: ErrorCode): SupportPhase = when (code) {
    ErrorCode.MERGE_FAILED,
    ErrorCode.MP3_ENCODING_FAILED,
    ErrorCode.STORAGE_SAVE_FAILED,
    ErrorCode.VERIFY_FAILED,
    ErrorCode.SOURCE_NO_AUDIO,
    -> SupportPhase.TRANSCODE

    ErrorCode.INVALID_URL,
    ErrorCode.UNSUPPORTED_SOURCE,
    ErrorCode.PRIVATE_OR_RESTRICTED,
    ErrorCode.LOGIN_REQUIRED,
    ErrorCode.SITE_REJECTED,
    ErrorCode.EXTRACT_FAILED,
    ErrorCode.NO_SUITABLE_FORMAT,
    ErrorCode.ENGINE_INCOMPATIBLE,
    ErrorCode.UPDATE_CHECK_FAILED,
    ErrorCode.CHECKSUM_MISMATCH,
    ErrorCode.PINTEREST_PAUSED,
    -> SupportPhase.ENGINE

    ErrorCode.URL_EXPIRED,
    ErrorCode.INSUFFICIENT_STORAGE,
    ErrorCode.NETWORK_LOST,
    ErrorCode.WIFI_REQUIRED,
    ErrorCode.RESUME_UNSUPPORTED,
    ErrorCode.RATE_LIMITED,
    -> SupportPhase.DOWNLOAD
  }

  fun httpStatusFrom(rawMessage: String?): Int? {
    if (rawMessage.isNullOrBlank()) return null
    return HTTP_STATUS_REGEX.find(rawMessage)
      ?.groupValues
      ?.getOrNull(1)
      ?.toIntOrNull()
      ?.takeIf { it in 400..599 }
  }

  fun isValidEmail(value: String): Boolean = EMAIL_REGEX.matches(value.trim())

  private fun normalizeEmail(value: String?): String? {
    val trimmed = value?.trim().orEmpty()
    return trimmed.takeIf { isValidEmail(it) }
  }
}

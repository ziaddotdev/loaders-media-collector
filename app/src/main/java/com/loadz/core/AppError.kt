package com.loadz.core

enum class ErrorCode {
  INVALID_URL,
  UNSUPPORTED_SOURCE,
  PRIVATE_OR_RESTRICTED,
  EXTRACT_FAILED,
  NO_SUITABLE_FORMAT,
  URL_EXPIRED,
  LOGIN_REQUIRED,
  INSUFFICIENT_STORAGE,
  STORAGE_SAVE_FAILED,
  NETWORK_LOST,
  WIFI_REQUIRED,
  MERGE_FAILED,
  VERIFY_FAILED,
  RESUME_UNSUPPORTED,
  ENGINE_INCOMPATIBLE,
  UPDATE_CHECK_FAILED,
  CHECKSUM_MISMATCH,
  SOURCE_NO_AUDIO,
  MP3_ENCODING_FAILED,
  RATE_LIMITED,
  PINTEREST_PAUSED,
}

data class AppError(
  val code: ErrorCode,
  val technicalDetail: String? = null,
) : Exception(technicalDetail ?: code.name) {

  companion object {
    private val AGE_RESTRICTED_REGEX =
      Regex("""\b(age[- ]?restricted|confirm your age|inappropriate for some users)\b""", RegexOption.IGNORE_CASE)

    fun extractTechnicalSummary(raw: String?): String? {
      if (raw.isNullOrBlank()) return null
      val lines = raw.lineSequence()
        .map { it.trim() }
        .filter { it.isNotEmpty() }
        .toList()
      val preferred = lines.lastOrNull { it.startsWith("ERROR:", ignoreCase = true) }
        ?: lines.lastOrNull()
        ?: return null
      return DiagnosticsLog.redactSensitive(preferred).take(180)
    }

    fun fromEngineThrowable(t: Throwable): AppError {
      if (t is AppError) return t
      val rawMessage = t.message.orEmpty()
      val msg = rawMessage.lowercase()
      val isBotChallenge = "not a bot" in msg || "confirm you're not a bot" in msg ||
        "po token" in msg || "nsig" in msg || "signature extraction" in msg ||
        "solver" in msg || "js challenge" in msg

      val code = when {
        "unsupported url" in msg || "no suitable extractor" in msg -> ErrorCode.UNSUPPORTED_SOURCE
        "no space" in msg || "enospc" in msg -> ErrorCode.INSUFFICIENT_STORAGE
        "http range" in msg || "416" in msg || "cannot resume" in msg -> ErrorCode.RESUME_UNSUPPORTED
        isBotChallenge -> ErrorCode.ENGINE_INCOMPATIBLE
        "429" in msg || "too many requests" in msg || "rate limit" in msg -> ErrorCode.RATE_LIMITED
        // A refused page is almost always a sign-in wall on these sites, so the message tells the
        // user what to do about it instead of claiming the link expired.
        "403" in msg || "forbidden" in msg || "login required" in msg ||
          "cookies are needed" in msg || "use --cookies" in msg ||
          "sign in" in msg || "logged in" in msg -> ErrorCode.LOGIN_REQUIRED
        "expired" in msg || "410" in msg -> ErrorCode.URL_EXPIRED
        "requested format is not available" in msg || "no video formats" in msg ||
          "requested format not available" in msg || "no video could be found" in msg ||
          "no media could be found" in msg || "there is no video" in msg -> ErrorCode.NO_SUITABLE_FORMAT
        "private video" in msg || "is private" in msg || "members-only" in msg ||
          "drm" in msg || "protected" in msg || AGE_RESTRICTED_REGEX.containsMatchIn(msg) ->
          ErrorCode.PRIVATE_OR_RESTRICTED
        "unable to resolve host" in msg || "network" in msg || "timed out" in msg ||
          "connection" in msg || "eof" in msg || "ssl" in msg -> ErrorCode.NETWORK_LOST
        "libmp3lame" in msg || "mp3 encoding" in msg -> ErrorCode.MP3_ENCODING_FAILED
        "ffmpeg" in msg || "ffprobe" in msg || "postprocessing" in msg || "mux" in msg -> ErrorCode.MERGE_FAILED
        else -> ErrorCode.EXTRACT_FAILED
      }
      return AppError(code = code, technicalDetail = extractTechnicalSummary(rawMessage))
    }
  }
}

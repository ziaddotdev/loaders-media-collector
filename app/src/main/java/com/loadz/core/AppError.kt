package com.loadz.core

import android.content.Context
import com.loadz.R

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

  fun userMessage(context: Context): String {
    val resId = when (code) {
      ErrorCode.INVALID_URL -> R.string.error_invalid_url
      ErrorCode.UNSUPPORTED_SOURCE -> R.string.error_unsupported_source
      ErrorCode.PRIVATE_OR_RESTRICTED -> R.string.error_private_or_restricted
      ErrorCode.EXTRACT_FAILED -> R.string.error_extract_failed
      ErrorCode.NO_SUITABLE_FORMAT -> R.string.error_no_suitable_format
      ErrorCode.URL_EXPIRED -> R.string.error_url_expired
      ErrorCode.LOGIN_REQUIRED -> R.string.error_login_required
      ErrorCode.INSUFFICIENT_STORAGE -> R.string.error_insufficient_storage
      ErrorCode.STORAGE_SAVE_FAILED -> R.string.error_storage_save_failed
      ErrorCode.NETWORK_LOST -> R.string.error_network_lost
      ErrorCode.WIFI_REQUIRED -> R.string.error_wifi_required
      ErrorCode.MERGE_FAILED -> R.string.error_merge_failed
      ErrorCode.VERIFY_FAILED -> R.string.error_verify_failed
      ErrorCode.RESUME_UNSUPPORTED -> R.string.error_resume_unsupported
      ErrorCode.ENGINE_INCOMPATIBLE -> R.string.error_engine_incompatible
      ErrorCode.UPDATE_CHECK_FAILED -> R.string.error_update_check_failed
      ErrorCode.CHECKSUM_MISMATCH -> R.string.error_checksum_mismatch
      ErrorCode.SOURCE_NO_AUDIO -> R.string.error_source_no_audio
      ErrorCode.MP3_ENCODING_FAILED -> R.string.error_mp3_encoding_failed
      ErrorCode.RATE_LIMITED -> R.string.error_rate_limited
      ErrorCode.PINTEREST_PAUSED -> R.string.error_pinterest_paused
    }
    return context.getString(resId)
  }

  companion object {
    /**
     * A throwable's own words, mapped to the app's localized sentence. Nothing raw ever reaches a
     * screen: an unknown failure reads as the app's own extract-failed line.
     */
    fun localizedMessage(context: Context, throwable: Throwable?): String {
      (throwable as? AppError)?.let { return it.userMessage(context) }
      return fromEngineThrowable(throwable ?: Exception("unknown failure")).userMessage(context)
    }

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

      // What the message itself says, before any HTTP status is considered. A refused page can be a
      // sign-in wall, a private post or a plain block, and the three deserve different sentences.
      val saysPrivate = "private video" in msg || "is private" in msg || "private" in msg ||
        "members-only" in msg || "members only" in msg || "drm" in msg ||
        "protected" in msg || AGE_RESTRICTED_REGEX.containsMatchIn(msg)
      val saysSignIn = "login required" in msg || "sign in" in msg || "logged in" in msg ||
        "log in" in msg || "cookies are needed" in msg || "use --cookies" in msg

      val code = when {
        "unsupported url" in msg || "no suitable extractor" in msg -> ErrorCode.UNSUPPORTED_SOURCE
        "no space" in msg || "enospc" in msg -> ErrorCode.INSUFFICIENT_STORAGE
        "http range" in msg || "416" in msg || "cannot resume" in msg -> ErrorCode.RESUME_UNSUPPORTED
        isBotChallenge -> ErrorCode.ENGINE_INCOMPATIBLE
        "429" in msg || "too many requests" in msg || "rate limit" in msg -> ErrorCode.RATE_LIMITED
        // Private is checked before sign-in on purpose: "This story is private. Sign in to
        // continue" is not something signing in would fix, and telling the user to sign in there
        // sends them to a page that will refuse them again.
        saysPrivate -> ErrorCode.PRIVATE_OR_RESTRICTED
        // A stale media URL is fixed by extracting again, so it outranks any wording about logging
        // in that travels with it.
        "expired" in msg || "410" in msg -> ErrorCode.URL_EXPIRED
        saysSignIn -> ErrorCode.LOGIN_REQUIRED
        // A 403 with no other signal is a plain refusal, not a sign-in wall. It falls through to the
        // generic failure, which is the code the YouTube fallback retry accepts.
        "requested format is not available" in msg || "no video formats" in msg ||
          "requested format not available" in msg || "no video could be found" in msg ||
          "no media could be found" in msg || "there is no video" in msg -> ErrorCode.NO_SUITABLE_FORMAT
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

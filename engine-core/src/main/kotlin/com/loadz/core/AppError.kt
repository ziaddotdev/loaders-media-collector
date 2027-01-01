package com.loadz.core

enum class ErrorCode {
  INVALID_URL,
  UNSUPPORTED_SOURCE,
  PRIVATE_OR_RESTRICTED,
  EXTRACT_FAILED,
  NO_SUITABLE_FORMAT,
  URL_EXPIRED,
  LOGIN_REQUIRED,
  SITE_REJECTED,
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
    /** Statuses where the site answered and turned the request down. */
    private val SITE_REJECTED_STATUS_REGEX = Regex("""\b(401|403|406|451)\b""")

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
      // "logged-in" is hyphenated by Instagram, "authentication is required" is Reddit's wording and
      // "web client only works when logged-in" is Vimeo's. All three are the same wall, and a
      // message the user cannot act on is worse than a blunt one.
      val saysSignIn = "login required" in msg || "sign in" in msg || "logged in" in msg ||
        "logged-in" in msg || "log in" in msg || "cookies are needed" in msg ||
        "use --cookies" in msg || "cookies-from-browser" in msg ||
        "authentication is required" in msg || "requires authentication" in msg ||
        "empty media response" in msg

      // The site answered and said no. A region block, a page that refuses this client, a block we
      // could not get past: the app worked and the site turned it down. It gets its own sentence so
      // nobody reinstalls a working app over a site's decision. "not a bot" and the other challenge
      // wordings are caught earlier as ENGINE_INCOMPATIBLE, which says the useful thing instead.
      // The status is matched as a whole number: sites print it as "HTTP Error 403", "(403)" and
      // "403:" depending on where in the chain they refuse.
      val saysSiteRejected = SITE_REJECTED_STATUS_REGEX.containsMatchIn(msg) ||
        "forbidden" in msg || "unauthorized" in msg ||
        "unavailable for legal reasons" in msg || "access denied" in msg ||
        "blocked in your country" in msg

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
        // A 403 with no other signal is the site refusing, not a sign-in wall and not the app
        // failing. Both the YouTube fallback retry and the download re-extract accept this code.
        saysSiteRejected -> ErrorCode.SITE_REJECTED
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

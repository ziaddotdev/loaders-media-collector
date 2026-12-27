package com.loadz.core

import com.loadz.domain.model.SandboxPaths

object Redactor {
  private val CONTROL_CHARS_REGEX = Regex("[\\r\\n\\t\\x00-\\x1F\\x7F]+")

  // 1. Absolute URL with scheme — keep scheme + host, replace rest with /…, strip query & fragment
  private val ABSOLUTE_URL_REGEX =
    Regex("""(https?://[A-Za-z0-9._~:\[\]-]+)(?:/[^\s"'<>)]*)?(?:\?[^\s"'<>)]*)?(?:#[^\s"'<>)]*)?""", RegexOption.IGNORE_CASE)
  private val ABSOLUTE_URL_QUERY_ONLY_REGEX =
    Regex("""(https?://[A-Za-z0-9._~:\[\]-]+)\?[^\s"'<>)]*(?:#[^\s"'<>)]*)?""", RegexOption.IGNORE_CASE)

  // 2. Sensitive query/key parameters
  private val SENSITIVE_QUERY_REGEX =
    Regex(
      """((?:^|[?&\s;,])(?:signature|sig|lsig|token|auth|access_token|key|cookie|expires|expire|policy|hdnts|sparams)=)[^&\s;,"')]+""",
      RegexOption.IGNORE_CASE,
    )

  // 3. Sensitive HTTP headers
  private val HEADER_REGEX =
    Regex(
      """\b(Cookie|Authorization|Set-Cookie|X-Goog-[A-Za-z0-9-]+)\s*[:=]\s*[^\r\n]+""",
      RegexOption.IGNORE_CASE,
    )

  // 4. Bearer / Basic tokens
  private val BEARER_BASIC_REGEX =
    Regex("""\b(Bearer|Basic)\s+[A-Za-z0-9._~+/=-]+""", RegexOption.IGNORE_CASE)

  // 5. Long opaque tokens (32+ chars of [A-Za-z0-9_\-\.=])
  // Avoid matching normal dotted Kotlin/Java class names or file names containing path slashes.
  // A diagnostic code such as "code=PINTEREST_SIGNED_URL_EXPIRED" is long enough to look like a
  // token once its key is counted, but it names a failure rather than carrying a secret, and
  // hiding it removes the one thing the log line exists to say.
  private val LONG_TOKEN_REGEX =
    Regex("""(?<![A-Za-z0-9_/.-])(?<!code=)(?<!error_code=)(?<!errorCode=)(?=[A-Za-z0-9_.-]*[0-9=_-])([A-Za-z0-9_=\-]{32,})(?![A-Za-z0-9_/-])""")
  private val LONG_ALPHA_TOKEN_REGEX =
    Regex("""(?<![A-Za-z0-9_/.-])([A-Za-z0-9_\-]{32,})(?![A-Za-z0-9_/-])""")

  // 6. Email addresses
  private val EMAIL_REGEX =
    Regex("""\b[A-Za-z0-9._%+\-]+@[A-Za-z0-9.\-]+\.[A-Za-z]{2,}\b""")

  // 7. Phone numbers (E.164 and Egyptian local 01[0125]xxxxxxxx)
  private val PHONE_E164_REGEX =
    Regex("""(?<![A-Za-z0-9])\+[1-9][0-9 \-().]{6,16}[0-9](?![A-Za-z0-9])""")
  private val PHONE_EG_LOCAL_REGEX =
    Regex("""(?<![A-Za-z0-9])01[0125][0-9]{8}(?![A-Za-z0-9])""")

  // 8. IPv4 and IPv6 literals
  private val IPV4_REGEX =
    Regex("""(?<![0-9.])(?:(?:25[0-5]|2[0-4][0-9]|[01]?[0-9][0-9]?)\.){3}(?:25[0-5]|2[0-4][0-9]|[01]?[0-9][0-9]?)(?![0-9.])""")
  private val IPV6_REGEX =
    Regex("""(?<![A-Fa-f0-9:])(?:[A-Fa-f0-9]{1,4}:){2,7}[A-Fa-f0-9]{1,4}(?![A-Fa-f0-9:])|(?<![A-Fa-f0-9:])::(?:[A-Fa-f0-9]{1,4}:){0,5}[A-Fa-f0-9]{1,4}(?![A-Fa-f0-9:])|(?<![A-Fa-f0-9:])[A-Fa-f0-9]{1,4}::(?:[A-Fa-f0-9]{1,4}:){0,5}[A-Fa-f0-9]{1,4}(?![A-Fa-f0-9:])""")

  // 9. Well-known Android sandbox paths
  private val APP_DATA_USER_REGEX = Regex("""/data/user/\d+/com\.ziadev\.loaders""")
  private val APP_DATA_DATA_REGEX = Regex("""/data/data/com\.ziadev\.loaders""")
  private val MEDIA_OUTPUT_REGEX = Regex("""(?:/storage/emulated/\d+|/sdcard)/Downloads/LOADERS""")
  private val EXTERNAL_STORAGE_REGEX = Regex("""/storage/emulated/\d+|/sdcard""")

  // 10. Remaining absolute paths under /data/, /storage/, or /home/
  private val GENERIC_ABS_PATH_REGEX =
    Regex("""/(?:data|storage|home|Users)/[^\s"'<>)]+""")

  // Forbidden patterns asserted by ReportLeakGateTest (Requirement P9)
  val forbiddenPatterns: List<Regex> = listOf(
    Regex("""https?://\S+\?"""),
    Regex("""(?<![A-Za-z0-9_./:-])[A-Za-z0-9_\-]{32,}(?![A-Za-z0-9_./:-])"""),
    EMAIL_REGEX,
    PHONE_E164_REGEX,
    PHONE_EG_LOCAL_REGEX,
    Regex("""/storage/"""),
    Regex("""/data/data/"""),
    Regex("""\bIMEI\b""", RegexOption.IGNORE_CASE),
    Regex("""\bandroid_id\b""", RegexOption.IGNORE_CASE),
  )

  private val DEFAULT_SANDBOX = SandboxPaths()

  @Volatile
  private var activeSandbox: SandboxPaths = DEFAULT_SANDBOX

  fun configureSandbox(sandbox: SandboxPaths) {
    activeSandbox = sandbox
  }

  fun redact(input: String): String = redact(input, activeSandbox)

  private val DIAGNOSTIC_CODE_REGEX =
    Regex("""\b(?:code|error_code|errorCode)=[A-Z][A-Z0-9_]{3,}""")

  fun redact(input: String, sandbox: SandboxPaths): String {
    if (input.isEmpty()) return ""
    var out = input

    // A diagnostic code such as "code=PINTEREST_SIGNED_URL_EXPIRED" is 32+ characters once the key
    // is counted, so the token rules below would replace it with <token> and hide the one thing the
    // entry exists to say. Park the codes, run the rules, then put them back.
    val codes = mutableListOf<String>()
    out = DIAGNOSTIC_CODE_REGEX.replace(out) { match ->
      codes += match.value
      "__code${codes.size - 1}__"
    }

    // 11. First normalize newlines/control chars so header regex won't swallow across lines,
    // wait: run header redaction per-line first so single-line headers don't leak past \n.
    out = out.replace(HEADER_REGEX) { match -> "${match.groupValues[1]}: [REDACTED]" }

    // 1. Absolute URLs (strip path, query, fragment — keep scheme and host)
    out = out.replace(ABSOLUTE_URL_QUERY_ONLY_REGEX) { match -> "${match.groupValues[1]}/…" }
    out = out.replace(ABSOLUTE_URL_REGEX) { match ->
      val full = match.value
      val hostPart = match.groupValues[1]
      if (full.length == hostPart.length) hostPart else "$hostPart/…"
    }

    // 2. Sensitive query parameters
    out = out.replace(SENSITIVE_QUERY_REGEX) { match -> "${match.groupValues[1]}[REDACTED]" }

    // 4. Bearer / Basic auth values
    out = out.replace(BEARER_BASIC_REGEX) { match -> "${match.groupValues[1]} [REDACTED]" }

    // 6. Email addresses (before token & path rules)
    out = out.replace(EMAIL_REGEX, "<email>")

    // 7. Phone numbers
    out = out.replace(PHONE_E164_REGEX, "<phone>")
    out = out.replace(PHONE_EG_LOCAL_REGEX, "<phone>")

    // 8. IP literals
    out = out.replace(IPV4_REGEX, "<ip>")
    out = out.replace(IPV6_REGEX, "<ip>")

    // 9 & 10. Sandbox & absolute path normalization
    out = normalisePaths(out, sandbox)

    // 5. Long opaque tokens (32+ chars) — skip safe prefixes like <token>, stack frames with dots
    out = out.replace(LONG_TOKEN_REGEX, "<token>")
    out = out.replace(LONG_ALPHA_TOKEN_REGEX) { match ->
      val value = match.value
      if (value.startsWith("LOADERS-")) value else "<token>"
    }

    codes.forEachIndexed { index, code -> out = out.replace("__code${index}__", code) }

    // 11. Control characters, tabs, newlines -> single space
    out = out.replace(CONTROL_CHARS_REGEX, " ").trim()

    return out
  }

  internal fun normalisePaths(input: String, sandbox: SandboxPaths): String {
    var out = input
    val customReplacements = listOf(
      sandbox.mediaOutputDir to "<media>",
      sandbox.cacheDir to "<cache>",
      sandbox.noBackupDir to "<appdata>",
      sandbox.filesDir to "<appdata>",
      sandbox.externalAppDir to "<external>",
      sandbox.appDataDir to "<appdata>",
      sandbox.appDataLegacyDir to "<appdata>",
    ).filter { (path, _) -> path.isNotBlank() }
      .sortedByDescending { (path, _) -> path.length }

    for ((dir, token) in customReplacements) {
      val cleanDir = dir.trimEnd('/')
      if (cleanDir.isNotEmpty() && out.contains(cleanDir)) {
        out = out.replace(cleanDir, token)
      }
    }

    out = out.replace(MEDIA_OUTPUT_REGEX, "<media>")
    out = out.replace(APP_DATA_USER_REGEX, "<appdata>")
    out = out.replace(APP_DATA_DATA_REGEX, "<appdata>")
    out = out.replace(EXTERNAL_STORAGE_REGEX, "<external>")

    out = out.replace(GENERIC_ABS_PATH_REGEX) { match ->
      val raw = match.value
      val lastSegment = raw.substringAfterLast('/')
      val dotIndex = lastSegment.lastIndexOf('.')
      if (dotIndex > 0 && dotIndex < lastSegment.length - 1) {
        val ext = lastSegment.substring(dotIndex + 1).take(10)
        "<path>/…/.$ext"
      } else {
        "<path>/…"
      }
    }
    return out
  }

  fun redactStackFrame(frame: StackTraceElement): String {
    val fileName = frame.fileName ?: "Unknown"
    val line = if (frame.lineNumber >= 0) ":${frame.lineNumber}" else ""
    return redact("${frame.className}.${frame.methodName}($fileName$line)")
  }

  fun filterStackFrames(
    stackTrace: Array<StackTraceElement>,
    maxFrames: Int = 30,
  ): List<String> {
    val result = ArrayList<String>(minOf(maxFrames, stackTrace.size))
    for ((index, element) in stackTrace.withIndex()) {
      val cls = element.className
      if (cls.startsWith("java.lang.reflect.") || cls.startsWith("android.os.Handler")) {
        continue
      }
      val isAppFrame = cls.startsWith("com.ziadev.loaders") || cls.startsWith("com.loadz")
      if (isAppFrame || index < 3) {
        result.add(redactStackFrame(element))
        if (result.size >= maxFrames) break
      }
    }
    if (result.isEmpty()) {
      stackTrace.take(minOf(3, maxFrames)).forEach { result.add(redactStackFrame(it)) }
    }
    return result
  }

  fun stripUrlToHostAndLeaf(url: String?): String {
    if (url.isNullOrBlank()) return "none"
    val withoutQuery = url.substringBefore('?').substringBefore('#')
    val afterScheme = withoutQuery.substringAfter("://", "")
    if (afterScheme.isEmpty()) return "none"
    val host = afterScheme.substringBefore('/').lowercase()
    val path = afterScheme.substringAfter('/', "")
    if (host.isEmpty()) return "none"
    val leaf = path.substringAfterLast('/').takeIf { it.isNotEmpty() }
    return if (leaf != null) "$host/$leaf" else host
  }
}

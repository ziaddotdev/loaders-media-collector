package com.loadz.engine.process

/**
 * Reads the numbers a running extractor prints.
 *
 * yt-dlp reports progress on one line, `[download]  45.2% of 10.00MiB at 1.20MiB/s ETA 00:05`.
 * The old library parsed that line and handed the engine a percentage and an ETA; this does the
 * same from the process's own output, so the progress a user sees does not depend on the library.
 */
object YtDlpOutput {

  private val PERCENT = Regex("""(\d{1,3}(?:\.\d+)?)%""")
  private val ETA = Regex("""ETA\s+(\d+):(\d{2})""")

  /** The percentage as the extractor printed it, or null when the line carries none. */
  fun percentOf(line: String): String? = PERCENT.find(line)?.groupValues?.get(1)

  /** The ETA in seconds, or null when the line has none. */
  fun etaSecondsOf(line: String): Long? {
    val match = ETA.find(line) ?: return null
    val minutes = match.groupValues[1].toLongOrNull() ?: return null
    val seconds = match.groupValues[2].toLongOrNull() ?: return null
    return minutes * 60 + seconds
  }

  /** True when the line is a progress update rather than a log line. */
  fun isProgressLine(line: String): Boolean = line.contains("[download]") && percentOf(line) != null
}

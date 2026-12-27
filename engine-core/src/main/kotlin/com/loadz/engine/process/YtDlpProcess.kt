package com.loadz.engine.process

import java.io.File

/**
 * Everything the engine needs from the yt-dlp process, expressed without Android.
 *
 * Today the process is started by the youtubedl-android library, which owns the bundled CPython
 * interpreter and hands back one singleton per app. That library needs a Context, so the class
 * that implements this interface lives in the Android module and the core only ever sees the
 * interface. A second implementation that starts the same binary with [ProcessBuilder] is what
 * lets Rocky Engine run on a plain JVM later; the contract is already the shape it needs.
 *
 * The execute paths are deliberately not in this contract yet: they still carry the library's
 * request type, and moving them is the next step, not this one.
 */
interface YtDlpProcess {

  /** Starts the extractor and FFmpeg. Throws when the engine cannot start at all. */
  fun initialize()

  /**
   * Starts FFmpeg on its own. The merger runs the binary directly and only needs this half; it is
   * separate so a merge never depends on the extractor having started first.
   */
  fun initializeFfmpeg()

  /** The version of the yt-dlp binary that is actually on disk, or null when it cannot be read. */
  suspend fun version(): String?

  /** The library's own version name, used in diagnostics when [version] is unavailable. */
  suspend fun versionName(): String?

  /** Where the extractor keeps its scratch files. */
  val cacheDirectory: File

  /** Where the executables the engine runs live. */
  val binaryDirectory: File?
}

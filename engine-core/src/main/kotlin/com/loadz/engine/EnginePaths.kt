package com.loadz.engine

import java.io.File

/**
 * The directories the engine works in, as plain files.
 *
 * The engine used to take a Context just to reach four paths off it, which made every class that
 * touched a file untestable without an Android runtime. The platform builds this once and the
 * engine takes it from there.
 */
data class EnginePaths(
  /** Where the APK's native libraries are unpacked; the bundled executables live here. */
  val nativeLibraryDir: File,
  /** Private storage that is not backed up: the extractor and its packages live here. */
  val noBackupFilesDir: File,
  /** Cache storage, safe for the engine to clear. */
  val cacheDir: File,
  /** Private files directory. */
  val filesDir: File,
) {
  val ffmpegBinary: File get() = File(nativeLibraryDir, "libffmpeg.so")
  val ffprobeBinary: File get() = File(nativeLibraryDir, "libffprobe.so")
  val packagesDir: File get() = File(noBackupFilesDir, "youtubedl-android/packages")

  /** Where the active yt-dlp binary lives once the engine has written it. */
  val ytDlpEngineDir: File get() = File(noBackupFilesDir, "youtubedl-android/yt-dlp")
  val ytDlpBinary: File get() = File(ytDlpEngineDir, YtDlpBinary.FILE_NAME)
  val ytDlpCacheDir: File get() = File(cacheDir, "ytdlp_cache")
}

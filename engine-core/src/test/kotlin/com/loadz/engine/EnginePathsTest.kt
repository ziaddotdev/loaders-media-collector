package com.loadz.engine

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The paths the engine works in, derived from the four directories the platform hands over. These
 * are the only reason the engine used to take a Context, so the derivation is worth a test.
 */
class EnginePathsTest {

  private val paths = EnginePaths(
    nativeLibraryDir = File("/data/app/lib/arm64"),
    noBackupFilesDir = File("/data/user/0/app/no_backup"),
    cacheDir = File("/data/user/0/app/cache"),
    filesDir = File("/data/user/0/app/files"),
  )

  @Test
  fun `executables come from the native library directory`() {
    assertEquals(File("/data/app/lib/arm64/libffmpeg.so"), paths.ffmpegBinary)
    assertEquals(File("/data/app/lib/arm64/libffprobe.so"), paths.ffprobeBinary)
  }

  @Test
  fun `the extractor's packages live where it expects them`() {
    assertEquals(File("/data/user/0/app/no_backup/youtubedl-android/packages"), paths.packagesDir)
  }

  @Test
  fun `the extractor cache sits under the app cache`() {
    assertEquals(File("/data/user/0/app/cache/ytdlp_cache"), paths.ytDlpCacheDir)
  }
}

package com.loadz.engine.process

import com.loadz.engine.EnginePaths

/**
 * The extractor started as a plain process, with no Android and no youtubedl-android behind it.
 *
 * This is the shape that lets Rocky Engine run on a Linux box or in a container: the binary is a
 * file, its arguments are a list, and its output is read line by line. On a phone the binary is the
 * one the APK unpacks into the app's native library directory, which is the only place Android
 * allows an executable to live.
 */
class CliYtDlpProcess(
  private val paths: EnginePaths,
  private val runner: ProcessRunner = CliProcessRunner(),
) : YtDlpProcess {

  override fun initialize() {
    val binary = paths.ytDlpBinary
    if (!binary.isRunnableBinary()) {
      throw IllegalStateException("The extractor binary is missing or not executable at ${binary.absolutePath}")
    }
  }

  /** The merger runs the FFmpeg binary itself, so there is nothing to start here. */
  override fun initializeFfmpeg() = Unit

  override suspend fun version(): String? {
    val outcome = runner.run(ProcessCommand(executable = paths.ytDlpBinary, arguments = listOf("--version")))
    if (!outcome.isSuccess) return null
    return outcome.output.lineSequence().map { it.trim() }.firstOrNull { it.isNotEmpty() }
  }

  override suspend fun versionName(): String? = null

  override val cacheDirectory = paths.ytDlpCacheDir
  override val binaryDirectory = paths.nativeLibraryDir
}

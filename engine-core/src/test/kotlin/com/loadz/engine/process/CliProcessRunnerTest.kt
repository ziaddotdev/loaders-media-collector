package com.loadz.engine.process

import com.loadz.engine.EnginePaths
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The process layer, exercised on a real JVM with a real process: the same code that starts the
 * bundled extractor on a phone starts a shell script here.
 */
class CliProcessRunnerTest {

  private val runner = CliProcessRunner()

  private fun script(body: String): File {
    val file = File.createTempFile("engine-test", ".sh")
    file.writeText("#!/bin/sh\n$body\n")
    file.setExecutable(true)
    file.deleteOnExit()
    return file
  }

  @Test
  fun `collects output and reports the exit code`() = runBlocking {
    val outcome = runner.run(ProcessCommand(executable = script("echo one; echo two; exit 3")))
    assertEquals(3, outcome.exitCode)
    assertFalse(outcome.isSuccess)
    assertEquals("one\ntwo\n", outcome.output)
  }

  @Test
  fun `hands each line to the caller as it arrives`() = runBlocking {
    val seen = mutableListOf<String>()
    val outcome = runner.run(ProcessCommand(executable = script("echo 10.5%; echo 20.0%"))) { seen += it }
    assertTrue(outcome.isSuccess)
    assertEquals(listOf("10.5%", "20.0%"), seen)
  }

  @Test
  fun `passes arguments, working directory and environment`() = runBlocking {
    val dir = File.createTempFile("engine-cwd", "").apply { delete(); mkdirs(); deleteOnExit() }
    val outcome = runner.run(
      ProcessCommand(
        executable = script("pwd; echo \"\$GREETING \$1\""),
        arguments = listOf("there"),
        workingDirectory = dir,
        environment = mapOf("GREETING" to "hello"),
      ),
    )
    assertTrue(outcome.isSuccess)
    val lines = outcome.output.trim().lines()
    assertEquals(dir.canonicalPath, File(lines[0]).canonicalPath)
    assertEquals("hello there", lines[1])
  }

  @Test
  fun `a binary that cannot start is reported, not thrown`() = runBlocking {
    val outcome = runner.run(ProcessCommand(executable = File("/nonexistent/yt-dlp")))
    assertEquals(-1, outcome.exitCode)
    assertTrue(outcome.error.isNotEmpty())
  }

  @Test
  fun `reads the version the extractor prints`() = runBlocking {
    val paths = EnginePaths(
      nativeLibraryDir = File("/tmp"),
      noBackupFilesDir = File("/tmp"),
      cacheDir = File("/tmp"),
      filesDir = File("/tmp"),
    )
    val binary = script("echo 2026.12.27")
    val process = object : YtDlpProcess {
      override fun initialize() = Unit
      override fun initializeFfmpeg() = Unit
      override suspend fun version(): String? =
        runner.run(ProcessCommand(executable = binary)).output.trim().ifEmpty { null }
      override suspend fun versionName(): String? = null
      override val cacheDirectory = paths.ytDlpCacheDir
      override val binaryDirectory: File? = paths.nativeLibraryDir
    }
    assertEquals("2026.12.27", process.version())
    assertNull(process.versionName())
  }
}

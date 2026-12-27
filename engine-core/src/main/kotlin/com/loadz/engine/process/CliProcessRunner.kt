package com.loadz.engine.process

import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * [ProcessRunner] over [ProcessBuilder]: the implementation the engine uses off Android, and the
 * one the Android build moves to once the extractor is started as a plain process.
 *
 * Output is read line by line so a caller can follow a download as it runs. Cancellation kills the
 * process instead of abandoning it: a download that is cancelled must not keep writing a file.
 */
class CliProcessRunner : ProcessRunner {

  override suspend fun run(
    command: ProcessCommand,
    onLine: (line: String) -> Unit,
  ): ProcessOutcome = withContext(Dispatchers.IO) {
    val builder = ProcessBuilder(listOf(command.executable.absolutePath) + command.arguments)
      .redirectErrorStream(true)
    command.workingDirectory?.let { builder.directory(it) }
    if (command.environment.isNotEmpty()) {
      builder.environment().putAll(command.environment)
    }

    val process = try {
      builder.start()
    } catch (t: Throwable) {
      return@withContext ProcessOutcome(exitCode = -1, output = "", error = t.message.orEmpty())
    }

    val collected = StringBuilder()
    try {
      process.inputStream.bufferedReader().useLines { lines ->
        lines.forEach { line ->
          collected.append(line).append('\n')
          onLine(line)
        }
      }
      ProcessOutcome(exitCode = process.waitFor(), output = collected.toString(), error = "")
    } catch (c: CancellationException) {
      process.destroyForcibly()
      throw c
    } finally {
      if (process.isAlive) process.destroyForcibly()
    }
  }
}

/** Whether a file can be started as a process at all; the engine asks before it tries. */
fun File.isRunnableBinary(): Boolean = isFile && canExecute()

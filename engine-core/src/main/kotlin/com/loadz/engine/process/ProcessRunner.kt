package com.loadz.engine.process

import java.io.File

/** One command to run: what to start, with what arguments, where, and with what environment. */
data class ProcessCommand(
  val executable: File,
  val arguments: List<String> = emptyList(),
  val workingDirectory: File? = null,
  val environment: Map<String, String> = emptyMap(),
)

/** What one finished run produced. */
data class ProcessOutcome(
  val exitCode: Int,
  val output: String,
  val error: String,
) {
  val isSuccess: Boolean get() = exitCode == 0
}

/**
 * Runs one process to completion, handing each line to the caller as it arrives.
 *
 * This is the whole of the engine's IO with the outside world, and it has no Android in it: the
 * same contract starts the bundled yt-dlp on a phone, and the same binary on a Linux box. A caller
 * that is cancelled has its process killed rather than left running.
 */
interface ProcessRunner {
  suspend fun run(
    command: ProcessCommand,
    onLine: (line: String) -> Unit = {},
  ): ProcessOutcome
}

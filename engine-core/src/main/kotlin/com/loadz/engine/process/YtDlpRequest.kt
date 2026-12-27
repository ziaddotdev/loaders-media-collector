package com.loadz.engine.process

import java.io.File

/**
 * One extractor invocation: the link and the options in the order they were added.
 *
 * The engine builds these, so the exact command line a download will run is a plain value that can
 * be asserted in a test, with no Android and no library in the way. A request becomes a
 * [ProcessCommand] here, and the same request can still be handed to the old library path while the
 * process path is being proven.
 */
class YtDlpRequest(private val link: String? = null) {

  private val options = mutableListOf<String>()

  /** Adds one option and its values, in the order yt-dlp expects them. */
  fun addOption(vararg values: String) {
    options += values
  }

  /** The options, in the order they were added, without the link. */
  val optionList: List<String>
    get() = options.toList()

  /** The link this request is for, or null when it only asks the extractor a question. */
  val url: String?
    get() = link?.takeIf { it.isNotBlank() }

  /** The arguments this request runs, with the link last, which is where yt-dlp wants it. */
  val arguments: List<String>
    get() = url?.let { options + it } ?: options.toList()

  fun toCommand(
    binary: File,
    workingDirectory: File? = null,
    environment: Map<String, String> = emptyMap(),
  ): ProcessCommand = ProcessCommand(
    executable = binary,
    arguments = arguments,
    workingDirectory = workingDirectory,
    environment = environment,
  )
}

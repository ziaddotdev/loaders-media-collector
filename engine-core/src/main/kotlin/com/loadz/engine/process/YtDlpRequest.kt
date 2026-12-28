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

  /**
   * One entry per option, each holding the option and the values that belong to it. The grouping is
   * kept because the legacy library path needs it: it keys options by name, so handing it a flat
   * list of tokens detaches every value from its option (see [com.loadz.engine.YtDlpDownloadEngine]).
   */
  private val entries = mutableListOf<List<String>>()

  /**
   * Adds one option and its values, in the order yt-dlp expects them.
   *
   * An option whose value is blank is dropped whole. Sending it with an empty argument is how a
   * command line turns into argparse reading the next option as this one's value.
   */
  fun addOption(vararg values: String) {
    if (values.isEmpty() || values.any { it.isBlank() }) return
    entries += values.toList()
  }

  /** The options, in the order they were added, without the link. */
  val optionList: List<String>
    get() = entries.flatten()

  /** The link this request is for, or null when it only asks the extractor a question. */
  val url: String?
    get() = link?.takeIf { it.isNotBlank() }

  /** The arguments this request runs, with the link last, which is where yt-dlp wants it. */
  val arguments: List<String>
    get() = url?.let { optionList + it } ?: optionList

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

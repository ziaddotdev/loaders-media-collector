package com.loadz

import com.yausername.youtubedl_android.YoutubeDLRequest
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The old library path keys options by name in a map and drops empty arguments, so a flat list of
 * tokens fed to it one at a time detaches every value from its option. That is what produced
 * `yt-dlp: error: invalid fragment retry count "--concurrent-fragments" given` on every download.
 */
class LegacyCommandBridgeTest {

  private val url = "https://example.com/v"
  private val tokens = listOf(
    "--retries", "3",
    "--fragment-retries", "3",
    "--concurrent-fragments", "4",
    "--no-playlist",
  )

  private fun neighbours(command: List<String>, option: String): String? =
    command.getOrNull(command.indexOf(option) + 1)

  @Test
  fun `tokens handed over as a command keep every option next to its value`() {
    val request = YoutubeDLRequest(listOf(url)).apply { addCommands(tokens) }
    val command = request.buildCommand()

    assertEquals("3", neighbours(command, "--fragment-retries"))
    assertEquals("4", neighbours(command, "--concurrent-fragments"))
    assertEquals(url, command.last())
  }

  @Test
  fun `one token at a time is what breaks it, and this test exists to keep it that way`() {
    val request = YoutubeDLRequest(listOf(url)).apply { tokens.forEach { addOption(it) } }
    val command = request.buildCommand()

    assertEquals("--concurrent-fragments", neighbours(command, "--fragment-retries"))
  }
}

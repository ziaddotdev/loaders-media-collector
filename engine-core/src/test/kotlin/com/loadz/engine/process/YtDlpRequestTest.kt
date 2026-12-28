package com.loadz.engine.process

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class YtDlpRequestTest {

  @Test
  fun `options keep their values and their order`() {
    val request = YtDlpRequest("https://example.com/v").apply {
      addOption("--retries", "3")
      addOption("--fragment-retries", "3")
      addOption("--concurrent-fragments", "4")
      addOption("--no-playlist")
    }
    assertEquals(
      listOf(
        "--retries", "3",
        "--fragment-retries", "3",
        "--concurrent-fragments", "4",
        "--no-playlist",
      ),
      request.optionList,
    )
    assertEquals("https://example.com/v", request.arguments.last())
  }

  @Test
  fun `an option with a blank value is dropped whole`() {
    val request = YtDlpRequest("https://example.com/v").apply {
      addOption("--retries", "3")
      addOption("--sub-langs", "  ")
      addOption("--concurrent-fragments", "4")
    }
    assertEquals(listOf("--retries", "3", "--concurrent-fragments", "4"), request.optionList)
    assertFalse(request.optionList.contains("--sub-langs"))
    assertTrue(request.optionList.contains("--concurrent-fragments"))
  }

  @Test
  fun `an option with no value at all is not added`() {
    val request = YtDlpRequest().apply { addOption() }
    assertTrue(request.optionList.isEmpty())
    assertEquals(null, request.url)
    assertTrue(request.arguments.isEmpty())
  }

  @Test
  fun `a command carries the options and then the link`() {
    val request = YtDlpRequest("https://example.com/v").apply { addOption("--no-mtime") }
    val command = request.toCommand(java.io.File("/bin/yt-dlp"))
    assertEquals(listOf("--no-mtime", "https://example.com/v"), command.arguments)
  }
}

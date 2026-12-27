package com.loadz.engine.process

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The command line a download will actually run. Every option the engine adds ends up here, in
 * order, with the link last, so this is where a wrong flag is caught.
 */
class YtDlpRequestTest {

  private val binary = File("/data/app/lib/arm64/libytdlp.so")

  @Test
  fun `options keep their order and the link goes last`() {
    val request = YtDlpRequest("https://example.org/video")
    request.addOption("-f", "bestvideo+bestaudio")
    request.addOption("--no-playlist")
    request.addOption("-o", "%(id)s.%(ext)s")

    assertEquals(
      listOf("-f", "bestvideo+bestaudio", "--no-playlist", "-o", "%(id)s.%(ext)s", "https://example.org/video"),
      request.arguments,
    )
  }

  @Test
  fun `a request with no link runs only its options`() {
    val request = YtDlpRequest()
    request.addOption("--version")
    assertEquals(listOf("--version"), request.arguments)
  }

  @Test
  fun `becomes a process command with the binary, directory and environment`() {
    val request = YtDlpRequest("https://example.org/a")
    request.addOption("--newline")
    val command = request.toCommand(
      binary = binary,
      workingDirectory = File("/tmp/work"),
      environment = mapOf("LD_LIBRARY_PATH" to "/data/app/lib"),
    )

    assertEquals(binary, command.executable)
    assertEquals(listOf("--newline", "https://example.org/a"), command.arguments)
    assertEquals(File("/tmp/work"), command.workingDirectory)
    assertEquals("/data/app/lib", command.environment["LD_LIBRARY_PATH"])
  }
}

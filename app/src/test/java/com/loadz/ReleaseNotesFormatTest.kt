package com.loadz

import com.loadz.appupdate.ReleaseNotes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * What the update screen shows. He saw "## LOADERS 2.3.26", a pipe table and literal ** on his own
 * phone, so these tests pin the parts that made it look broken.
 */
class ReleaseNotesFormatTest {

  @Test
  fun `headings lose their hashes and bold loses its markers`() {
    val out = ReleaseNotes.plain("## LOADERS 2.3.26\n\n**A finished download tells you.** The shade went quiet.")
    assertEquals("LOADERS 2.3.26\nA finished download tells you. The shade went quiet.", out)
  }

  @Test
  fun `a markdown table becomes its values, not its syntax`() {
    val table = """
      | File | ABI | For |
      | --- | --- | --- |
      | app-release.apk | arm64-v8a | Every phone |
    """.trimIndent()
    val out = ReleaseNotes.plain(table)
    assertEquals("app-release.apk · arm64-v8a · Every phone", out)
    assertFalse(out.contains("|"))
    assertFalse(out.contains("---"))
  }

  @Test
  fun `code ticks, links and bullets are cleaned`() {
    val out = ReleaseNotes.plain("- see `Settings` and [the site](https://example.com) for more")
    assertEquals("• see Settings and the site for more", out)
  }

  @Test
  fun `a long document is cut to four lines`() {
    val out = ReleaseNotes.plain((1..9).joinToString("\n") { "line $it" })
    assertEquals(4, out.lines().size)
    assertTrue(out.startsWith("line 1"))
  }

  @Test
  fun `empty notes stay empty`() {
    assertEquals("", ReleaseNotes.plain(""))
  }
}

package com.loadz.engine.cookies

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The cookie file is the only thing yt-dlp sees of the browser session, so its shape matters: a
 * wrong separator or a missing header line makes the whole file silently ignored.
 */
class NetscapeCookiesTest {

  @Test
  fun `parses the cookie header the browser hands back`() {
    val cookies = NetscapeCookies.parse("auth_token=abc123; ct0=xyz; guest_id=v%3D1")
    assertEquals(3, cookies.size)
    assertEquals("auth_token", cookies[0].name)
    assertEquals("abc123", cookies[0].value)
    assertEquals("v%3D1", cookies[2].value)
  }

  @Test
  fun `drops parts that are not name equals value`() {
    val cookies = NetscapeCookies.parse("good=1; ; broken; =nokey; also_good=2")
    assertEquals(listOf("good", "also_good"), cookies.map { it.name })
  }

  @Test
  fun `keeps one entry per name`() {
    val cookies = NetscapeCookies.parse("a=1; a=2; b=3")
    assertEquals(listOf("a", "b"), cookies.map { it.name })
    assertEquals("1", cookies.first { it.name == "a" }.value)
  }

  @Test
  fun `an empty header has no cookies`() {
    assertTrue(NetscapeCookies.parse(null).isEmpty())
    assertTrue(NetscapeCookies.parse("").isEmpty())
    assertTrue(NetscapeCookies.parse("   ").isEmpty())
  }

  @Test
  fun `writes the Netscape header and one tab separated line per cookie`() {
    val text = NetscapeCookies.serialize(
      host = "x.com",
      cookies = listOf(NetscapeCookies.Cookie("auth_token", "abc"), NetscapeCookies.Cookie("ct0", "xyz")),
      secure = true,
      savedAt = 1_000L,
    )
    val lines = text.trim().split("\n")
    assertEquals("# Netscape HTTP Cookie File", lines[0])
    assertEquals("# saved: 1000", lines[1])
    assertEquals("x.com\tFALSE\t/\tTRUE\t0\tauth_token\tabc", lines[2])
    assertEquals("x.com\tFALSE\t/\tTRUE\t0\tct0\txyz", lines[3])
  }

  @Test
  fun `counts only cookie lines`() {
    val text = NetscapeCookies.serialize("x.com", listOf(NetscapeCookies.Cookie("a", "1")), secure = true)
    assertEquals(1, NetscapeCookies.count(text))
    assertEquals(0, NetscapeCookies.count("# Netscape HTTP Cookie File\n\n"))
  }

  @Test
  fun `a file with no saved stamp counts as stale`() {
    assertTrue(NetscapeCookies.isStale("# Netscape HTTP Cookie File\n", now = 10L))
  }

  @Test
  fun `a file older than the limit is stale and a fresh one is not`() {
    val now = 1_000_000_000_000L
    val fresh = NetscapeCookies.serialize("x.com", listOf(NetscapeCookies.Cookie("a", "1")), true, savedAt = now)
    assertEquals(now, NetscapeCookies.savedAt(fresh))
    assertFalse(NetscapeCookies.isStale(fresh, now))
    assertTrue(NetscapeCookies.isStale(fresh, now + 31L * 24 * 60 * 60 * 1000))
  }

  @Test
  fun `a link on a subdomain looks for the site it belongs to`() {
    assertEquals(
      listOf("www.x.com", "x.com"),
      NetscapeCookies.candidateHosts("www.x.com"),
    )
    assertEquals(
      listOf("m.youtube.com", "youtube.com"),
      NetscapeCookies.candidateHosts("m.youtube.com"),
    )
    assertEquals(listOf("x.com"), NetscapeCookies.candidateHosts("x.com"))
  }

  @Test
  fun `a deep subdomain walks up to the registrable pair`() {
    val candidates = NetscapeCookies.candidateHosts("a.b.c.example.co.uk")
    assertEquals("a.b.c.example.co.uk", candidates.first())
    assertEquals("co.uk", candidates.last())
    assertTrue("example.co.uk" in candidates)
  }

  @Test
  fun `host keys never carry path or query characters`() {
    assertEquals("x.com", BrowserCookieStore.hostKey("x.com"))
    assertEquals("x.com", BrowserCookieStore.hostKey(" X.COM "))
    assertFalse(BrowserCookieStore.hostKey("../../etc").contains("/"))
    assertEquals("unknown", BrowserCookieStore.hostKey(""))
  }

  @Test
  fun `values with tabs or newlines cannot break the file layout`() {
    val text = NetscapeCookies.serialize(
      "x.com",
      listOf(NetscapeCookies.Cookie("a", "1\t2\n3")),
      secure = true,
    )
    assertEquals(1, NetscapeCookies.count(text))
    assertNull(NetscapeCookies.savedAt(""))
  }
}

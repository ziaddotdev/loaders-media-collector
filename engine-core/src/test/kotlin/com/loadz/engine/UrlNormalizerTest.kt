package com.loadz.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * The rule every provider runs before it decides anything. It is pure, so it runs here on a JVM
 * with no Android runtime at all.
 */
class UrlNormalizerTest {

  @Test
  fun `lowercases scheme and host and keeps the rest of the link`() {
    assertEquals(
      "https://www.example.org/Path/To?A=B&c=D#Frag",
      UrlNormalizer.normalizeUrl("  HTTPS://WWW.Example.ORG/Path/To?A=B&c=D#Frag  "),
    )
  }

  @Test
  fun `drops a default port and keeps a real one`() {
    assertEquals("https://example.org/a", UrlNormalizer.normalizeUrl("https://example.org:443/a"))
    assertEquals("http://example.org/a", UrlNormalizer.normalizeUrl("http://example.org:80/a"))
    assertEquals("https://example.org:8443/a", UrlNormalizer.normalizeUrl("https://example.org:8443/a"))
  }

  @Test
  fun `keeps a bracketed ipv6 host single-bracketed and lowercase`() {
    assertEquals("https://[2001:db8::1]/a", UrlNormalizer.normalizeUrl("https://[2001:DB8::1]/a"))
  }

  @Test
  fun `rejects what is not an http link`() {
    assertNull(UrlNormalizer.normalizeUrl("ftp://example.org/file"))
    assertNull(UrlNormalizer.normalizeUrl(""))
    assertNull(UrlNormalizer.normalizeUrl("not a link"))
    assertNull(UrlNormalizer.normalizeUrl("https://"))
  }
}

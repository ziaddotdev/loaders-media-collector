package com.loadz.engine.policy

import com.loadz.core.ErrorCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ContentPolicyTest {

  private val policy = ContentPolicy()

  @Test
  fun `a listed domain is refused`() {
    assertTrue(policy.isBlocked("https://www.pornhub.com/view_video.php?viewkey=1"))
    val error = policy.rejection("https://xhamster.com/videos/example")
    assertNotNull(error)
    assertEquals(ErrorCode.UNSUPPORTED_SOURCE, error?.code)
  }

  @Test
  fun `a subdomain of a listed domain is refused too`() {
    assertTrue(policy.isBlockedHost("cdn.pornhub.com"))
    assertTrue(policy.isBlocked("https://m.xvideos.com/video123"))
    assertTrue(policy.isBlockedHost("a.b.c.spankbang.com"))
    assertTrue(policy.isBlockedHost("PORNHUB.COM."))
  }

  @Test
  fun `an ordinary link passes`() {
    assertFalse(policy.isBlocked("https://www.youtube.com/watch?v=dQw4w9WgXcQ"))
    assertFalse(policy.isBlocked("https://v1.pinimg.com/videos/mc/720p/stream"))
    assertFalse(policy.isBlockedHost("example.com"))
    assertNull(policy.rejection("https://example.org/page"))
  }

  @Test
  fun `a link that is not a usable url is not treated as blocked`() {
    assertFalse(policy.isBlocked(""))
    assertFalse(policy.isBlocked("not a url at all"))
    assertFalse(policy.isBlocked("file:///sdcard/clip.mp4"))
    assertFalse(policy.isBlocked("mailto:someone@example.com"))
  }

  @Test
  fun `a fork can turn the policy off`() {
    val off = ContentPolicy(ContentPolicyConfig(blockAdultDomains = false))
    assertFalse(off.isBlocked("https://www.pornhub.com/"))
    assertNull(off.rejection("https://www.pornhub.com/"))
  }

  @Test
  fun `extra domains from config are refused`() {
    val extra = ContentPolicy(ContentPolicyConfig(extraBlockedDomains = setOf(" Example.ORG ")))
    assertTrue(extra.isBlockedHost("example.org"))
    assertTrue(extra.isBlockedHost("sub.example.org"))
  }

  @Test
  fun `the shipped list parses comments, blanks and case`() {
    val parsed = AdultDomainBlocklist.parse(
      sequenceOf(
        "# a comment",
        "",
        "Example.COM   # trailing comment",
        "  other.org  ",
        ".",
      ),
    )
    assertEquals(setOf("example.com", "other.org"), parsed)
  }

  @Test
  fun `the shipped list is present and has entries`() {
    val shipped = AdultDomainBlocklist.load()
    assertTrue("the list should not be empty", shipped.size >= 40)
    assertTrue(shipped.contains("pornhub.com"))
  }
}

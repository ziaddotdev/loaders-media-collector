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
  fun `a domain on our own list is refused, and so is anything under it`() {
    assertTrue(policy.isBlocked("https://www.pornhub.com/view_video.php?viewkey=1"))
    assertTrue(policy.isBlockedHost("cdn.pornhub.com"))
    assertTrue(policy.isBlocked("https://m.xvideos.com/video123"))
    assertTrue(policy.isBlockedHost("a.b.c.spankbang.com"))
    assertTrue(policy.isBlockedHost("PORNHUB.COM."))
    val error = policy.rejection("https://xhamster.com/videos/example")
    assertNotNull(error)
    assertEquals(ErrorCode.UNSUPPORTED_SOURCE, error?.code)
  }

  @Test
  fun `the UT1 list is matched exactly, never by suffix`() {
    val ut1 = ContentPolicy(
      adultHosts = setOf("listed.example", "www.listed.example"),
      localDomains = emptySet(),
    )
    assertTrue(ut1.isBlockedHost("listed.example"))
    assertTrue(ut1.isBlockedHost("www.listed.example"))
    // A host the list does not carry stays reachable: suffix matching here would block every blog
    // on a platform the list happens to name one member of.
    assertFalse(ut1.isBlockedHost("cdn.listed.example"))
    assertFalse(ut1.isBlockedHost("someblog.blogspot.com"))
    assertFalse(ut1.isBlockedHost("x.com"))
  }

  @Test
  fun `an ordinary link passes`() {
    assertFalse(policy.isBlocked("https://www.youtube.com/watch?v=dQw4w9WgXcQ"))
    assertFalse(policy.isBlocked("https://v1.pinimg.com/videos/mc/720p/stream"))
    assertFalse(policy.isBlocked("https://www.nhs.uk/conditions/"))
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
  fun `both lists parse comments, blanks and case`() {
    val parsed = LocalBlocklist.parse(
      sequenceOf("# a comment", "", "Example.COM   # trailing comment", "  other.org  ", "."),
    )
    assertEquals(setOf("example.com", "other.org"), parsed)
    assertEquals(parsed, AdultDomainBlocklist.parse(sequenceOf("Example.COM", "other.org")))
  }

  @Test
  fun `our own list is present and has entries`() {
    val shipped = LocalBlocklist.load()
    assertTrue("the list should not be empty", shipped.size >= 40)
    assertTrue(shipped.contains("pornhub.com"))
  }

  @Test
  fun `a missing UT1 file leaves the engine working instead of refusing everything`() {
    val withoutUt1 = ContentPolicy(adultHosts = AdultDomainBlocklist.load("/absent.txt"))
    assertFalse(withoutUt1.isBlocked("https://www.youtube.com/watch?v=1"))
    assertTrue(withoutUt1.isBlocked("https://www.pornhub.com/"))
  }
}

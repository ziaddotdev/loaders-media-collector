package com.loadz.engine.policy

import com.loadz.core.ErrorCode
import kotlinx.serialization.json.Json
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
    assertEquals(ErrorCode.ADULT_CONTENT_BLOCKED, error?.code)
    // The detail is the stable description, not a sentence for a person to read.
    assertEquals("domain matched bundled adult blocklist", error?.technicalDetail)
  }

  @Test
  fun `the UT1 list is matched exactly, never by suffix`() {
    val ut1 = ContentPolicy(
      adultHosts = SortedHostIndex.fromText("listed.example\nwww.listed.example\n"),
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
  fun `a refusal carries the code, the log line and the wire shape the app keys off`() {
    val refusal = policy.refusal("https://www.pornhub.com/watch?v=1")
    assertNotNull(refusal)
    assertEquals("adult_content_blocked", refusal?.code)
    assertEquals("content_policy", refusal?.category)
    assertEquals("domain matched bundled adult blocklist", refusal?.detail)
    assertEquals("www.pornhub.com", refusal?.host)
    assertEquals(
      "reason=adult_content_blocked source=adult_blocklist host=www.pornhub.com",
      refusal?.logLine(),
    )
    // Exactly the payload the app was given, with the host kept out of it.
    assertEquals(
      """{"code":"adult_content_blocked","category":"content_policy","detail":"domain matched bundled adult blocklist"}""",
      Json.encodeToString(ContentRefusal.serializer(), refusal!!),
    )
    assertNull(policy.refusal("https://www.youtube.com/watch?v=1"))
    // A link that never had a host is not a refusal.
    assertNull(policy.refusal("not a url"))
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
  fun `our own list parses comments, blanks and case`() {
    val parsed = LocalBlocklist.parse(
      sequenceOf("# a comment", "", "Example.COM   # trailing comment", "  other.org  ", "."),
    )
    assertEquals(setOf("example.com", "other.org"), parsed)
  }

  @Test
  fun `our own list is present and has entries`() {
    val shipped = LocalBlocklist.load()
    assertTrue("the list should not be empty", shipped.size >= 40)
    assertTrue(shipped.contains("pornhub.com"))
  }

  // The adult list is 800k lines read as bytes and searched in place. These cover the search itself,
  // including the boundaries where an off-by-one would quietly let a blocked host through.

  @Test
  fun `the sorted index finds the first and last line and rejects its neighbours`() {
    val index = SortedHostIndex.fromText("aaa.example\nbbb.example\nccc.example\n")
    assertEquals(3, index.size)
    assertTrue(index.contains("aaa.example"))
    assertTrue(index.contains("bbb.example"))
    assertTrue(index.contains("ccc.example"))
    assertFalse(index.contains("a.example"))
    assertFalse(index.contains("aaaa.example"))
    assertFalse(index.contains("cccc.example"))
    assertFalse(index.contains("zzz.example"))
    assertFalse(index.contains(""))
  }

  @Test
  fun `a host that is only a prefix of a listed host is not a match`() {
    val index = SortedHostIndex.fromText("example.com\nother.example.com\n")
    assertTrue(index.contains("example.com"))
    assertFalse(index.contains("example.co"))
    assertFalse(index.contains("example"))
    assertFalse(index.contains("other.example.co"))
  }

  @Test
  fun `a file without a trailing newline still searches its last line`() {
    val index = SortedHostIndex.fromText("one.example\ntwo.example")
    assertEquals(2, index.size)
    assertTrue(index.contains("two.example"))
    assertFalse(index.contains("three.example"))
  }

  @Test
  fun `an empty or absent list matches nothing`() {
    assertFalse(SortedHostIndex.empty().contains("example.com"))
    assertEquals(0, SortedHostIndex.empty().size)
    val withoutUt1 = ContentPolicy(adultHosts = AdultDomainBlocklist.load("/absent.txt"))
    assertFalse(withoutUt1.isBlocked("https://www.youtube.com/watch?v=1"))
    assertTrue(withoutUt1.isBlocked("https://www.pornhub.com/"))
  }

  @Test
  fun `the shipped adult list is present, sorted and searchable`() {
    val index = AdultDomainBlocklist.load()
    assertTrue("the adult list should be in the resources", index.size > 700_000)
    assertTrue("the binary search requires a sorted file", index.isSorted())
    // Spot checks chosen for their position: an early, a middle and a late entry of the real file.
    assertTrue(index.contains("0-12kids.com"))   // first line
    assertTrue(index.contains("mangahentai.mx"))  // middle
    assertTrue(index.contains("zzzzporn.com"))    // near the end
    assertTrue(index.contains("pornhub.com"))
    assertFalse(index.contains("blogspot.com"))
    assertFalse(index.contains("tumblr.com"))
    assertFalse(index.contains("x.com"))
    assertFalse(index.contains("youtube.com"))
  }
}

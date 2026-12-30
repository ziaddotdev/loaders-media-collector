package com.loadz

import com.loadz.download.HostDelayGate
import org.junit.Assert.assertEquals
import org.junit.Test

class HostDelayGateTest {

  @Test
  fun `no delay configured means no wait`() {
    val gate = HostDelayGate(clock = { 1_000L })
    gate.recordStart("https://example.com/a")
    assertEquals(0L, gate.waitMillis("https://example.com/b", delaySeconds = 0))
  }

  @Test
  fun `the same site waits out the configured gap`() {
    var now = 1_000L
    val gate = HostDelayGate(clock = { now })
    gate.recordStart("https://www.example.com/a", now)

    now += 4_000L
    assertEquals(6_000L, gate.waitMillis("https://example.com/b", delaySeconds = 10))

    // The wait is measured from the start of the last download, not from the last check.
    now += 6_000L
    assertEquals(0L, gate.waitMillis("https://example.com/b", delaySeconds = 10))
  }

  @Test
  fun `a different site does not wait`() {
    var now = 5_000L
    val gate = HostDelayGate(clock = { now })
    gate.recordStart("https://example.com/a", now)
    now += 1_000L
    assertEquals(0L, gate.waitMillis("https://other.example.org/b", delaySeconds = 10))
  }

  @Test
  fun `www is the same site as the bare host`() {
    var now = 0L
    val gate = HostDelayGate(clock = { now })
    gate.recordStart("https://www.example.com/a", now)
    now += 2_000L
    assertEquals(8_000L, gate.waitMillis("https://example.com/b", delaySeconds = 10))
  }

  @Test
  fun `a link with no host never waits`() {
    val gate = HostDelayGate(clock = { 0L })
    assertEquals(0L, gate.waitMillis("not a url", delaySeconds = 30))
    gate.recordStart("not a url")
    assertEquals(0L, gate.waitMillis("not a url", delaySeconds = 30))
  }
}

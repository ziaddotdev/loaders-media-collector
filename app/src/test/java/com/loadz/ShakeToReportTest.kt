package com.loadz

import com.loadz.support.ReportScreenshot
import com.loadz.support.ShakeDetector
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Shake to report: five shakes in a row open the screen, one shake or a phone in a moving hand does
 * not, and the screenshot cache ages out.
 */
class ShakeToReportTest {

  private val rest = 9.81f

  /** One deliberate shake: a burst of alternating movement, the way a hand shake reads. */
  private fun ShakeDetector.shake(startMillis: Long, samples: Int = 6): Pair<Long, Boolean> {
    var t = startMillis
    var fired = false
    onSample(0f, 0f, rest, t)
    t += 20
    var sign = 1f
    repeat(samples) {
      if (onSample(20f * sign, 0f, rest, t)) fired = true
      sign = -sign
      t += 20
    }
    return t to fired
  }

  /** Feeds [count] shakes and returns the index of the one that opened the screen, if any. */
  private fun ShakeDetector.shakeRun(count: Int, spacingMillis: Long, startMillis: Long = 0L): Int? {
    var t = startMillis
    var firedAt: Int? = null
    repeat(count) { index ->
      val (next, fired) = shake(t)
      if (fired && firedAt == null) firedAt = index
      t = next + spacingMillis
    }
    return firedAt
  }

  @Test
  fun aPhoneSittingStillNeverFires() {
    val detector = ShakeDetector()
    var fired = false
    var t = 0L
    while (t <= 3_000L) {
      if (detector.onSample(0.2f, -0.1f, rest, t)) fired = true
      t += 20
    }
    assertFalse(fired)
  }

  @Test
  fun walkingWithThePhoneInHandNeverFires() {
    val detector = ShakeDetector()
    var fired = false
    var t = 0L
    while (t <= 5_000L) {
      // A steady walk moves the phone by a few m/s², well under a deliberate shake.
      val wobble = if ((t / 200) % 2 == 0L) 4.5f else -4.5f
      if (detector.onSample(wobble, wobble / 2f, rest + wobble, t)) fired = true
      t += 20
    }
    assertFalse(fired)
  }

  @Test
  fun oneBumpIsNotAShake() {
    val detector = ShakeDetector()
    assertFalse(detector.onSample(0f, 0f, rest, 0L))
    assertFalse(detector.onSample(20f, 0f, rest, 20L))
    assertFalse(detector.onSample(0f, 0f, rest, 40L))
    assertFalse(detector.onSample(0f, 0f, rest, 60L))
  }

  @Test
  fun oneShakeDoesNotOpenTheScreen() {
    val detector = ShakeDetector()
    val (_, fired) = detector.shake(0L)
    assertFalse(fired)
  }

  @Test
  fun fourShakesDoNotOpenTheScreen() {
    val detector = ShakeDetector()
    assertEquals(null, detector.shakeRun(count = 4, spacingMillis = 500L))
  }

  @Test
  fun fiveShakesInARowOpenTheScreenOnTheFifth() {
    val detector = ShakeDetector()
    // The fifth shake opens it, and the sixth, inside the cooldown, does not open it again.
    assertEquals(4, detector.shakeRun(count = 6, spacingMillis = 500L))
  }

  @Test
  fun aPauseLongerThanTheGapStartsTheCountAgain() {
    val detector = ShakeDetector()
    var t = 0L
    repeat(4) { t = detector.shake(t).first + 400L }
    // A silence longer than the allowed gap: the four shakes before it no longer count.
    t += ShakeDetector.DEFAULT_MAX_GAP_MILLIS + 200L
    var firedAfterPause = false
    repeat(4) {
      val (next, fired) = detector.shake(t)
      if (fired) firedAfterPause = true
      t = next + 400L
    }
    assertFalse(firedAfterPause)
  }

  @Test
  fun shakesSpreadOverMoreThanTheWindowNeverFire() {
    val detector = ShakeDetector()
    // The silence between these is short enough, but five of them take longer than the window.
    assertEquals(null, detector.shakeRun(count = 5, spacingMillis = 1_200L))
  }

  @Test
  fun afterOpeningTheScreenTheCooldownBlocksTheNextRun() {
    val detector = ShakeDetector()
    assertEquals(4, detector.shakeRun(count = 5, spacingMillis = 500L))

    // The fifth shake completed around 2.7 s; five more straight away are inside the cooldown.
    var t = 2_800L
    var firedDuringCooldown = false
    repeat(5) {
      val (next, fired) = detector.shake(t)
      if (fired) firedDuringCooldown = true
      t = next + 500L
    }
    assertFalse(firedDuringCooldown)

    // Once the cooldown has passed, five shakes open it again.
    t = 2_800L + ShakeDetector.DEFAULT_COOLDOWN_MILLIS + 1_000L
    var firedAfterCooldown = false
    repeat(5) {
      val (next, fired) = detector.shake(t)
      if (fired) firedAfterCooldown = true
      t = next + 500L
    }
    assertTrue(firedAfterCooldown)
  }

  @Test
  fun resetForgetsTheRun() {
    val detector = ShakeDetector()
    var t = 0L
    repeat(4) { t = detector.shake(t).first + 400L }
    detector.reset()
    val (_, fired) = detector.shake(t + 1_000L)
    assertFalse(fired)
  }

  @Test
  fun screenshotFilesAreNamedAndDated() {
    val name = ReportScreenshot.fileName(0L)
    assertTrue(name.startsWith("LOADERS-report-"))
    assertTrue(name.endsWith(".jpg"))
  }

  @Test
  fun onlyTheNewestScreenshotsAreKept() {
    val dir = File.createTempFile("report-shots", "").let { file ->
      file.delete()
      file.mkdirs()
      file
    }
    try {
      val now = 1_800_000_000_000L
      val files = (0 until ReportScreenshot.MAX_CACHED_FILES + 3).map { index ->
        File(dir, ReportScreenshot.fileName(now - index * 1_000L)).apply {
          writeText("x")
          setLastModified(now - index * 1_000L)
        }
      }

      ReportScreenshot.prune(dir, now)

      val left = dir.listFiles()?.map { it.name }?.toSet().orEmpty()
      assertEquals(ReportScreenshot.MAX_CACHED_FILES, left.size)
      files.take(ReportScreenshot.MAX_CACHED_FILES).forEach { assertTrue(left.contains(it.name)) }
      files.drop(ReportScreenshot.MAX_CACHED_FILES).forEach { assertFalse(left.contains(it.name)) }
    } finally {
      dir.deleteRecursively()
    }
  }

  @Test
  fun oldScreenshotsAreDroppedEvenWhenFew() {
    val dir = File.createTempFile("report-shots", "").let { file ->
      file.delete()
      file.mkdirs()
      file
    }
    try {
      val now = 1_800_000_000_000L
      val stale = File(dir, ReportScreenshot.fileName(now - ReportScreenshot.MAX_AGE_MILLIS - 1L)).apply {
        writeText("x")
        setLastModified(now - ReportScreenshot.MAX_AGE_MILLIS - 1L)
      }
      val fresh = File(dir, ReportScreenshot.fileName(now - 1_000L)).apply {
        writeText("x")
        setLastModified(now - 1_000L)
      }

      ReportScreenshot.prune(dir, now)

      assertFalse(stale.exists())
      assertTrue(fresh.exists())
    } finally {
      dir.deleteRecursively()
    }
  }
}

package com.loadz

import com.loadz.support.ReportScreenshot
import com.loadz.support.ShakeDetector
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Shake to report: when the accelerometer counts as a shake, and how the screenshot cache ages. */
class ShakeToReportTest {

  private val rest = 9.81f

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
  fun threeMovementsInARowFireOnce() {
    val detector = ShakeDetector()
    assertFalse(detector.onSample(0f, 0f, rest, 0L))
    assertFalse(detector.onSample(20f, 0f, rest, 20L))
    assertFalse(detector.onSample(-20f, 0f, rest, 40L))
    assertTrue(detector.onSample(20f, 0f, rest, 60L))
  }

  @Test
  fun theRestOfOneShakeDoesNotOpenTheScreenTwice() {
    val detector = ShakeDetector()
    assertFalse(detector.onSample(0f, 0f, rest, 0L))
    assertFalse(detector.onSample(20f, 0f, rest, 20L))
    assertFalse(detector.onSample(-20f, 0f, rest, 40L))
    assertTrue(detector.onSample(20f, 0f, rest, 60L))

    // The same shake carrying on, inside the cooldown.
    assertFalse(detector.onSample(-20f, 0f, rest, 100L))
    assertFalse(detector.onSample(20f, 0f, rest, 140L))
    assertFalse(detector.onSample(-20f, 0f, rest, 180L))
  }

  @Test
  fun aSecondShakeAfterTheCooldownFiresAgain() {
    val detector = ShakeDetector()
    assertFalse(detector.onSample(0f, 0f, rest, 0L))
    assertFalse(detector.onSample(20f, 0f, rest, 20L))
    assertFalse(detector.onSample(-20f, 0f, rest, 40L))
    assertTrue(detector.onSample(20f, 0f, rest, 60L))

    val afterCooldown = 60L + ShakeDetector.DEFAULT_COOLDOWN_MILLIS + 100L
    assertFalse(detector.onSample(0f, 0f, rest, afterCooldown))
    assertFalse(detector.onSample(20f, 0f, rest, afterCooldown + 20L))
    assertFalse(detector.onSample(-20f, 0f, rest, afterCooldown + 40L))
    assertTrue(detector.onSample(20f, 0f, rest, afterCooldown + 60L))
  }

  @Test
  fun movementsTooFarApartNeverAddUp() {
    val detector = ShakeDetector()
    assertFalse(detector.onSample(0f, 0f, rest, 0L))
    var fired = false
    var t = 20L
    // One bump every 900 ms: more than the window, so they never count as one shake.
    repeat(5) {
      if (detector.onSample(25f, 0f, rest, t)) fired = true
      if (detector.onSample(0f, 0f, rest, t + 20L)) fired = true
      t += 900L
    }
    assertFalse(fired)
  }

  @Test
  fun resetForgetsThePreviousShake() {
    val detector = ShakeDetector()
    assertFalse(detector.onSample(0f, 0f, rest, 0L))
    assertFalse(detector.onSample(20f, 0f, rest, 20L))
    assertFalse(detector.onSample(-20f, 0f, rest, 40L))
    assertTrue(detector.onSample(20f, 0f, rest, 60L))

    detector.reset()
    assertFalse(detector.onSample(20f, 0f, rest, 80L))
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

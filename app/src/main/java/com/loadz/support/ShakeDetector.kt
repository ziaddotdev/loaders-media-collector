package com.loadz.support

/**
 * Turns accelerometer samples into a shake sequence.
 *
 * Each reading is split into the phone's own gravity, which is tracked with a low-pass filter, and
 * the movement left over. One shake is [requiredImpulses] movements above [thresholdMps2] inside
 * [windowMillis]; a knock, a bumpy walk or picking the phone up never gets there. Impulses that
 * arrive within [burstSeparationMillis] of a finished shake belong to that same shake, so one
 * continuous movement cannot count twice.
 *
 * A report needs [requiredShakes] shakes in a row: a quiet gap longer than [maxGapMillis] starts the
 * count again, and the whole run has to fit inside [totalWindowMillis]. After a report fires,
 * nothing counts for [cooldownMillis].
 *
 * Times are milliseconds from one monotonic clock, which is what the sensor layer hands over.
 */
class ShakeDetector(
  private val thresholdMps2: Float = DEFAULT_THRESHOLD_MPS2,
  private val requiredImpulses: Int = DEFAULT_REQUIRED_IMPULSES,
  private val windowMillis: Long = DEFAULT_WINDOW_MILLIS,
  private val cooldownMillis: Long = DEFAULT_COOLDOWN_MILLIS,
  private val requiredShakes: Int = DEFAULT_REQUIRED_SHAKES,
  private val maxGapMillis: Long = DEFAULT_MAX_GAP_MILLIS,
  private val totalWindowMillis: Long = DEFAULT_TOTAL_WINDOW_MILLIS,
  private val burstSeparationMillis: Long = DEFAULT_BURST_SEPARATION_MILLIS,
) {

  private var gravityX = 0f
  private var gravityY = 0f
  private var gravityZ = 0f
  private var hasGravity = false
  private val impulses = ArrayDeque<Long>()
  private var shakesInRun = 0
  private var firstShakeAtMillis = 0L
  private var previousShakeAtMillis = 0L
  private var lastShakeEndedAtMillis: Long? = null
  private var lastFiredAtMillis: Long? = null
  private var burstStartMillis = 0L

  /** Feeds one sample and returns true when it completes the last shake of a run. */
  fun onSample(x: Float, y: Float, z: Float, timestampMillis: Long): Boolean {
    if (!hasGravity) {
      // The first sample is the phone at rest: take it as gravity instead of comparing against zero.
      gravityX = x
      gravityY = y
      gravityZ = z
      hasGravity = true
      return false
    }

    gravityX = GRAVITY_ALPHA * gravityX + (1f - GRAVITY_ALPHA) * x
    gravityY = GRAVITY_ALPHA * gravityY + (1f - GRAVITY_ALPHA) * y
    gravityZ = GRAVITY_ALPHA * gravityZ + (1f - GRAVITY_ALPHA) * z

    val dx = x - gravityX
    val dy = y - gravityY
    val dz = z - gravityZ
    val magnitude = kotlin.math.sqrt(dx * dx + dy * dy + dz * dz)
    if (magnitude < thresholdMps2) return false

    // Still part of the movement that already counted as a shake.
    val endedAt = lastShakeEndedAtMillis
    if (endedAt != null && timestampMillis - endedAt < burstSeparationMillis) return false

    if (impulses.isEmpty()) burstStartMillis = timestampMillis
    impulses.addLast(timestampMillis)
    while (impulses.isNotEmpty() && timestampMillis - impulses.first() > windowMillis) {
      impulses.removeFirst()
    }
    if (impulses.size < requiredImpulses) return false

    impulses.clear()
    lastShakeEndedAtMillis = timestampMillis

    val firedAt = lastFiredAtMillis
    if (firedAt != null && timestampMillis - firedAt < cooldownMillis) return false

    // The silence is measured from the end of the last shake to the start of this one, so a longer
    // burst does not eat into the pause the person is allowed.
    val silenceSinceLast = burstStartMillis - previousShakeAtMillis
    val runAge = timestampMillis - firstShakeAtMillis
    if (shakesInRun > 0 && silenceSinceLast <= maxGapMillis && runAge <= totalWindowMillis) {
      shakesInRun += 1
    } else {
      shakesInRun = 1
      firstShakeAtMillis = burstStartMillis
    }
    previousShakeAtMillis = timestampMillis

    if (shakesInRun < requiredShakes) return false

    shakesInRun = 0
    lastFiredAtMillis = timestampMillis
    return true
  }

  /** Forgets everything so the next sample starts from rest, as when the app comes back. */
  fun reset() {
    hasGravity = false
    impulses.clear()
    shakesInRun = 0
    firstShakeAtMillis = 0L
    previousShakeAtMillis = 0L
    lastShakeEndedAtMillis = null
    lastFiredAtMillis = null
    burstStartMillis = 0L
  }

  companion object {
    /**
     * A deliberate shake peaks well above this; walking with the phone in a hand stays under it.
     * Values are in m/s², where 9.81 is resting gravity.
     */
    const val DEFAULT_THRESHOLD_MPS2 = 14f

    /** Two crossings can be one bump and its rebound, so one shake needs three. */
    const val DEFAULT_REQUIRED_IMPULSES = 3

    const val DEFAULT_WINDOW_MILLIS = 700L

    /** Long enough that the shakes of the report that just opened cannot open it again. */
    const val DEFAULT_COOLDOWN_MILLIS = 1500L

    /** Five shakes in a row, so a phone held in a moving hand does not open the report screen. */
    const val DEFAULT_REQUIRED_SHAKES = 5

    /** A silence longer than this means the person stopped: the count starts over. */
    const val DEFAULT_MAX_GAP_MILLIS = 1200L

    /** The whole run of five has to happen inside five seconds. */
    const val DEFAULT_TOTAL_WINDOW_MILLIS = 5000L

    /** Movement inside one shake, not a new one. */
    const val DEFAULT_BURST_SEPARATION_MILLIS = 350L

    private const val GRAVITY_ALPHA = 0.8f
  }
}

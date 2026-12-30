package com.loadz.support

/**
 * Turns accelerometer samples into shake events.
 *
 * Each reading is split into the phone's own gravity, which is tracked with a low-pass filter, and
 * the movement left over. A shake is [requiredImpulses] separate movements above [thresholdMps2]
 * inside [windowMillis]: one bump on its own never fires, and a knock or a bumpy walk stays under
 * the threshold. After a shake fires, nothing fires again for [cooldownMillis] so one shake is one
 * report.
 *
 * Times are milliseconds and must come from one monotonic clock, which is what the sensor layer
 * hands over.
 */
class ShakeDetector(
  private val thresholdMps2: Float = DEFAULT_THRESHOLD_MPS2,
  private val requiredImpulses: Int = DEFAULT_REQUIRED_IMPULSES,
  private val windowMillis: Long = DEFAULT_WINDOW_MILLIS,
  private val cooldownMillis: Long = DEFAULT_COOLDOWN_MILLIS,
) {

  private var gravityX = 0f
  private var gravityY = 0f
  private var gravityZ = 0f
  private var hasGravity = false
  private val impulses = ArrayDeque<Long>()
  private var lastShakeAtMillis: Long? = null

  /** Feeds one sample and returns true when it completes a shake. */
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

    impulses.addLast(timestampMillis)
    while (impulses.isNotEmpty() && timestampMillis - impulses.first() > windowMillis) {
      impulses.removeFirst()
    }
    if (impulses.size < requiredImpulses) return false

    val last = lastShakeAtMillis
    if (last != null && timestampMillis - last < cooldownMillis) return false

    lastShakeAtMillis = timestampMillis
    impulses.clear()
    return true
  }

  /** Forgets everything so the next sample starts from rest, as when the app comes back. */
  fun reset() {
    hasGravity = false
    impulses.clear()
    lastShakeAtMillis = null
  }

  companion object {
    /**
     * A deliberate shake peaks well above this; walking with the phone in a hand stays under it.
     * Values are in m/s², where 9.81 is resting gravity.
     */
    const val DEFAULT_THRESHOLD_MPS2 = 14f

    /** Two crossings can be one bump and its rebound, so a shake needs three. */
    const val DEFAULT_REQUIRED_IMPULSES = 3

    const val DEFAULT_WINDOW_MILLIS = 700L

    /** Long enough that the shake's own rebounds cannot open the screen twice. */
    const val DEFAULT_COOLDOWN_MILLIS = 1500L

    private const val GRAVITY_ALPHA = 0.8f
  }
}

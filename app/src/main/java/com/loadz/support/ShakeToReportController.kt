package com.loadz.support

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Handler
import android.os.Looper

/**
 * Listens to the accelerometer between [start] and [stop] and calls [onShake] on the main thread
 * when the phone is shaken.
 *
 * Nothing is registered until the caller starts it, so no sensor is held while the app is in the
 * background or while the feature is switched off. A phone without an accelerometer reports
 * [isAvailable] false and simply never fires.
 */
class ShakeToReportController(
  context: Context,
  private val detector: ShakeDetector = ShakeDetector(),
  private val onShake: () -> Unit,
) : SensorEventListener {

  private val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
  private val accelerometer = sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
  private val mainHandler = Handler(Looper.getMainLooper())
  private var started = false
  private var lastSampleMillis = 0L

  val isAvailable: Boolean get() = accelerometer != null

  fun start() {
    if (started) return
    val manager = sensorManager ?: return
    val sensor = accelerometer ?: return
    detector.reset()
    lastSampleMillis = 0L
    started = manager.registerListener(this, sensor, SensorManager.SENSOR_DELAY_GAME)
  }

  fun stop() {
    if (!started) return
    sensorManager?.unregisterListener(this)
    started = false
  }

  override fun onSensorChanged(event: SensorEvent) {
    val values = event.values
    if (values.size < 3) return
    // Sensor timestamps are nanoseconds on a clock that restarts on some drivers, so the detector
    // is fed a value that never goes backwards.
    val nowMillis = event.timestamp / 1_000_000L
    val monotonic = if (nowMillis < lastSampleMillis) lastSampleMillis else nowMillis
    lastSampleMillis = monotonic

    if (!detector.onSample(values[0], values[1], values[2], monotonic)) return
    mainHandler.post {
      if (started) onShake()
    }
  }

  override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
}

package com.loadz

/**
 * The switches that decide which engine path a build runs.
 *
 * They are constants on purpose: a build that is meant to exercise the new extractor path differs
 * from the shipped one by this file, and nothing at runtime can flip it. The old library path stays
 * in the engine until a real download has been proven on a device.
 */
object EngineFeatureFlags {

  /**
   * Runs yt-dlp as Rocky Engine's own process instead of through youtubedl-android.
   *
   * Off in the shipped build. A build that sets it to true is a test build, and it is the only
   * thing standing between the two paths.
   */
  const val USE_PROCESS_EXTRACTOR: Boolean = false
}

package com.loadz

import com.loadz.appupdate.AppUpdateChecker
import com.loadz.core.DiagnosticsLog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * The release now carries two APKs: the arm64 build under the name the updater knows, and an
 * x86_64 build for an emulator. If the updater ever picked the second one, a phone would download
 * an APK it cannot install, so the pick is pinned here.
 */
class ReleaseAssetSelectionTest {

  private val checker = AppUpdateChecker(DiagnosticsLog())

  private fun releaseBody(vararg assets: Pair<String, Long>): String {
    val assetJson = assets.joinToString(",") { (name, size) ->
      """
      {
        "name": "$name",
        "size": $size,
        "browser_download_url": "https://github.com/ziaddotdev/loaders-media-collector/releases/download/v2.3.2/$name",
        "digest": "sha256:${"a".repeat(64)}"
      }
      """.trimIndent()
    }
    return """
      {
        "tag_name": "v2.3.2",
        "body": "notes",
        "assets": [$assetJson]
      }
    """.trimIndent()
  }

  @Test
  fun `the phone build is the one the updater downloads`() {
    val release = checker.parseRelease(
      releaseBody(
        "app-release.apk" to 78_000_000L,
        "app-release-x86_64-emulator-only.apk" to 51_000_000L,
      ),
    )
    assertEquals("2.3.2", release?.versionName)
    assertEquals(78_000_000L, release?.apkSizeBytes)
    assertEquals(
      "https://github.com/ziaddotdev/loaders-media-collector/releases/download/v2.3.2/app-release.apk",
      release?.apkUrl,
    )
  }

  @Test
  fun `an emulator-only asset is never offered as an update`() {
    val release = checker.parseRelease(
      releaseBody("app-release-x86_64-emulator-only.apk" to 51_000_000L),
    )
    assertNull(release)
  }
}

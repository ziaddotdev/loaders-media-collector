package com.loadz

import com.loadz.engine.YtDlpBinary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.File

/**
 * The bundled yt-dlp restore path: a corrupt active binary must be replaced by the copy that ships
 * in the APK, and a broken bundled payload must never destroy a file that is already there.
 */
class BundledEngineRestoreTest {

  @get:Rule
  val tempFolder = TemporaryFolder()

  private fun validPayload(): ByteArray =
    byteArrayOf('#'.code.toByte(), '!'.code.toByte()) + ByteArray(120_000) { 0x41 }

  private fun activeBinary(dir: File): File = File(dir, YtDlpBinary.FILE_NAME)

  @Test
  fun `restore replaces a corrupt active binary with the bundled payload`() {
    val dir = tempFolder.newFolder("engine")
    val active = activeBinary(dir)
    active.writeBytes(byteArrayOf(0x00, 0x01, 0x02))
    assertTrue("garbage is not a valid payload", YtDlpBinary.isValidPayload(active).not())

    val payload = validPayload()
    val result = YtDlpBinary.installBundled({ ByteArrayInputStream(payload) }, active)

    assertTrue(result.isSuccess)
    assertEquals(payload.size.toLong(), result.getOrNull())
    assertEquals(payload.size.toLong(), active.length())
    assertTrue(YtDlpBinary.isValidPayload(active))
    assertTrue(active.canExecute())
    assertFalse("scratch file must not survive", File(dir, YtDlpBinary.RESTORE_TEMP_NAME).exists())
  }

  @Test
  fun `restore writes the binary when the active copy is missing`() {
    val dir = tempFolder.newFolder("engine_missing")
    val active = activeBinary(dir)

    val result = YtDlpBinary.installBundled({ ByteArrayInputStream(validPayload()) }, active)

    assertTrue(result.isSuccess)
    assertTrue(YtDlpBinary.isValidPayload(active))
  }

  @Test
  fun `restore refuses an unusable bundled payload and keeps the active file as it was`() {
    val dir = tempFolder.newFolder("engine_bad_bundle")
    val active = activeBinary(dir)
    val truncated = byteArrayOf('#'.code.toByte(), '!'.code.toByte())
    active.writeBytes(truncated)

    val result = YtDlpBinary.installBundled({ ByteArrayInputStream(byteArrayOf(0x01, 0x02, 0x03)) }, active)

    assertTrue(result.isFailure)
    assertEquals(truncated.size.toLong(), active.length())
    assertTrue(active.readBytes().contentEquals(truncated))
    assertFalse(File(dir, YtDlpBinary.RESTORE_TEMP_NAME).exists())
  }

  @Test
  fun `restore replaces a truncated yt-dlp that still starts with a shebang`() {
    val dir = tempFolder.newFolder("engine_truncated")
    val active = activeBinary(dir)
    active.writeBytes(byteArrayOf('#'.code.toByte(), '!'.code.toByte()) + ByteArray(512) { 0x42 })
    assertFalse(YtDlpBinary.isValidPayload(active))

    val payload = validPayload()
    val result = YtDlpBinary.installBundled({ ByteArrayInputStream(payload) }, active)

    assertTrue(result.isSuccess)
    assertEquals(payload.size.toLong(), active.length())
  }

  @Test
  fun `payload validation accepts zipapp and shebang headers and rejects anything else`() {
    val dir = tempFolder.newFolder("payload_rules")

    val shebang = File(dir, "shebang").apply {
      writeBytes(byteArrayOf('#'.code.toByte(), '!'.code.toByte()) + ByteArray(120_000) { 0x41 })
    }
    val zipapp = File(dir, "zipapp").apply {
      writeBytes(byteArrayOf(0x50, 0x4B, 0x03, 0x04) + ByteArray(120_000) { 0x41 })
    }
    val tooSmall = File(dir, "small").apply {
      writeBytes(byteArrayOf('#'.code.toByte(), '!'.code.toByte()) + ByteArray(100) { 0x41 })
    }
    val wrongHeader = File(dir, "wrong").apply {
      writeBytes(byteArrayOf(0x7F, 0x45) + ByteArray(120_000) { 0x41 })
    }
    val empty = File(dir, "empty").apply { writeBytes(ByteArray(0)) }

    assertTrue(YtDlpBinary.isValidPayload(shebang))
    assertTrue(YtDlpBinary.isValidPayload(zipapp))
    assertFalse(YtDlpBinary.isValidPayload(tooSmall))
    assertFalse(YtDlpBinary.isValidPayload(wrongHeader))
    assertFalse(YtDlpBinary.isValidPayload(empty))
    assertFalse(YtDlpBinary.isValidPayload(File(dir, "does-not-exist")))
  }
}

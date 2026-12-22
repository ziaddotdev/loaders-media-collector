package com.loadz

import com.loadz.domain.media.MediaInspectionResult
import com.loadz.media.FfmpegMediaMerger
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class WhatsAppCompatibilityTest {

  @get:Rule
  val tempFolder = TemporaryFolder()

  private fun baseH264AacInspection(
    videoCodec: String? = "h264",
    pixelFormat: String? = "yuv420p",
    audioCodec: String? = "aac",
    audioChannels: Int? = 2,
    containerFormat: String? = "mov,mp4,m4a,3gp,3g2,mj2",
    hasAudioTrack: Boolean = true,
  ) = MediaInspectionResult(
    isValid = true,
    hasVideoTrack = true,
    hasAudioTrack = hasAudioTrack,
    durationMillis = 12_000L,
    mimeType = "video/mp4",
    width = 1280,
    height = 720,
    audioCodec = audioCodec,
    audioBitrateKbps = 128,
    sampleRateHz = 44100,
    audioChannels = audioChannels,
    videoCodec = videoCodec,
    pixelFormat = pixelFormat,
    containerFormat = containerFormat,
  )

  private fun atom(type: String, payloadSize: Int = 8): ByteArray {
    val totalSize = 8 + payloadSize
    val out = ByteArrayOutputStream(totalSize)
    val lenBuf = ByteBuffer.allocate(4).order(ByteOrder.BIG_ENDIAN).putInt(totalSize).array()
    out.write(lenBuf)
    out.write(type.toByteArray(Charsets.US_ASCII))
    out.write(ByteArray(payloadSize))
    return out.toByteArray()
  }

  @Test
  fun `whatsapp inspection accepts h264 8bit yuv420p with stereo aac in mp4`() {
    assertTrue(
      FfmpegMediaMerger.isWhatsAppCompatibleInspection(
        inspection = baseH264AacInspection(videoCodec = "avc1.640028", audioCodec = "mp4a.40.2", audioChannels = 2),
        fileExtension = "mp4",
        hasMp4Signature = true,
      ),
    )
    assertTrue(
      FfmpegMediaMerger.isWhatsAppCompatibleInspection(
        inspection = baseH264AacInspection(hasAudioTrack = false, audioCodec = null, audioChannels = null),
        fileExtension = "mp4",
        hasMp4Signature = true,
      ),
    )
  }

  @Test
  fun `whatsapp inspection rejects vp9 av1 hevc 10bit opus surround and webm or mkv containers`() {
    assertFalse(
      FfmpegMediaMerger.isWhatsAppCompatibleInspection(
        inspection = baseH264AacInspection(videoCodec = "vp9"),
        fileExtension = "mp4",
        hasMp4Signature = true,
      ),
    )
    assertFalse(
      FfmpegMediaMerger.isWhatsAppCompatibleInspection(
        inspection = baseH264AacInspection(videoCodec = "av1"),
        fileExtension = "mp4",
        hasMp4Signature = true,
      ),
    )
    assertFalse(
      FfmpegMediaMerger.isWhatsAppCompatibleInspection(
        inspection = baseH264AacInspection(videoCodec = "hevc"),
        fileExtension = "mp4",
        hasMp4Signature = true,
      ),
    )
    assertFalse(
      FfmpegMediaMerger.isWhatsAppCompatibleInspection(
        inspection = baseH264AacInspection(pixelFormat = "yuv420p10le"),
        fileExtension = "mp4",
        hasMp4Signature = true,
      ),
    )
    assertFalse(
      FfmpegMediaMerger.isWhatsAppCompatibleInspection(
        inspection = baseH264AacInspection(audioCodec = "opus"),
        fileExtension = "mp4",
        hasMp4Signature = true,
      ),
    )
    assertFalse(
      FfmpegMediaMerger.isWhatsAppCompatibleInspection(
        inspection = baseH264AacInspection(audioChannels = 6),
        fileExtension = "mp4",
        hasMp4Signature = true,
      ),
    )
    assertFalse(
      FfmpegMediaMerger.isWhatsAppCompatibleInspection(
        inspection = baseH264AacInspection(containerFormat = "matroska,webm"),
        fileExtension = "mp4",
        hasMp4Signature = true,
      ),
    )
    assertFalse(
      FfmpegMediaMerger.isWhatsAppCompatibleInspection(
        inspection = baseH264AacInspection(),
        fileExtension = "webm",
        hasMp4Signature = true,
      ),
    )
    assertFalse(
      FfmpegMediaMerger.isWhatsAppCompatibleInspection(
        inspection = baseH264AacInspection(),
        fileExtension = "mp4",
        hasMp4Signature = false,
      ),
    )
  }

  @Test
  fun `mp4 signature and moov faststart detection distinguish faststart from mdat-first and webm`() {
    val faststartMp4 = File(tempFolder.root, "faststart.mp4").apply {
      writeBytes(atom("ftyp", 16) + atom("moov", 24) + atom("mdat", 32))
    }
    assertTrue(FfmpegMediaMerger.hasMp4Signature(faststartMp4))
    assertTrue(FfmpegMediaMerger.hasMoovBeforeMdat(faststartMp4))

    val mdatFirstMp4 = File(tempFolder.root, "mdat_first.mp4").apply {
      writeBytes(atom("ftyp", 16) + atom("mdat", 64) + atom("moov", 24))
    }
    assertTrue(FfmpegMediaMerger.hasMp4Signature(mdatFirstMp4))
    assertFalse(FfmpegMediaMerger.hasMoovBeforeMdat(mdatFirstMp4))

    val disguisedWebm = File(tempFolder.root, "fake.mp4").apply {
      writeBytes(byteArrayOf(0x1A, 0x45, 0xDF.toByte(), 0xA3.toByte(), 0x9F.toByte(), 0x42, 0x86.toByte(), 0x81.toByte(), 0x01, 0x42, 0xF7.toByte(), 0x81.toByte()))
    }
    assertFalse(FfmpegMediaMerger.hasMp4Signature(disguisedWebm))
    assertFalse(FfmpegMediaMerger.hasMoovBeforeMdat(disguisedWebm))
  }

  @Test
  fun `computeEvenBoundedDimensions caps above 1920 and enforces even pixels`() {
    assertEquals(1920 to 1080, FfmpegMediaMerger.computeEvenBoundedDimensions(3840, 2160, maxDimension = 1920))
    assertEquals(1080 to 1920, FfmpegMediaMerger.computeEvenBoundedDimensions(2160, 3840, maxDimension = 1920))
    val (oddW, oddH) = FfmpegMediaMerger.computeEvenBoundedDimensions(853, 481, maxDimension = 1920)
    assertEquals(0, oddW % 2)
    assertEquals(0, oddH % 2)
    assertEquals(852 to 480, oddW to oddH)
  }

  @Test
  fun `codec normalization maps android media mimes cleanly`() {
    assertEquals("h264", FfmpegMediaMerger.normalizeVideoCodecFromMime("video/avc"))
    assertEquals("hevc", FfmpegMediaMerger.normalizeVideoCodecFromMime("video/hevc"))
    assertEquals("vp9", FfmpegMediaMerger.normalizeVideoCodecFromMime("video/x-vnd.on2.vp9"))
    assertEquals("av1", FfmpegMediaMerger.normalizeVideoCodecFromMime("video/av01"))
    assertTrue(FfmpegMediaMerger.isH264VideoCodec("avc1.4d401f"))
    assertTrue(FfmpegMediaMerger.isAacAudioCodec("mp4a.40.2"))
    assertFalse(FfmpegMediaMerger.isH264VideoCodec("vp09.00.10.08"))
    assertFalse(FfmpegMediaMerger.isAacAudioCodec("opus"))
  }
}

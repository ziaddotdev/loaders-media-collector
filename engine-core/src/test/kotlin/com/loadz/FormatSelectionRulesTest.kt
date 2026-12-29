package com.loadz

import com.loadz.domain.format.FormatSelectionRules
import com.loadz.domain.model.AudioOutputFormat
import com.loadz.domain.model.ContainerPreference
import com.loadz.domain.model.FormatKind
import com.loadz.domain.model.MediaFormatItem
import com.loadz.domain.model.MediaInfoResult
import com.loadz.domain.model.QualityPreset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FormatSelectionRulesTest {

  private val sampleFormats = listOf(
    MediaFormatItem("248", "webm", "1080p", 1080, 1920, 30, "vp9", null, 2800.0, 50_000_000L, FormatKind.VIDEO_ONLY, "1080p"),
    MediaFormatItem("137", "mp4", "1080p", 1080, 1920, 60, "avc1", null, 4200.0, 80_000_000L, FormatKind.VIDEO_ONLY, "1080p60"),
    MediaFormatItem("22", "mp4", "720p", 720, 1280, 30, "avc1", "mp4a", 1500.0, 35_000_000L, FormatKind.VIDEO_WITH_AUDIO, "720p"),
    MediaFormatItem("251", "webm", "Audio", null, null, null, null, "opus", 160.0, 5_000_000L, FormatKind.AUDIO_ONLY, "high"),
    MediaFormatItem("140", "m4a", "Audio", null, null, null, null, "mp4a", 128.0, 4_000_000L, FormatKind.AUDIO_ONLY, "medium"),
  )

  private val sampleMedia = MediaInfoResult(
    sourceUrl = "https://example.org/watch?v=abc",
    extractorKey = "youtube",
    title = "Test Video",
    uploader = "Tester",
    thumbnailUrl = null,
    durationSeconds = 120L,
    formats = sampleFormats,
  )

  @Test
  fun `classifyFormat distinguishes muxed video-only audio-only and storyboard`() {
    assertEquals(FormatKind.VIDEO_WITH_AUDIO, FormatSelectionRules.classifyFormat("avc1", "mp4a"))
    assertEquals(FormatKind.VIDEO_ONLY, FormatSelectionRules.classifyFormat("vp9", "none"))
    assertEquals(FormatKind.AUDIO_ONLY, FormatSelectionRules.classifyFormat("none", "opus"))
    assertNull(FormatSelectionRules.classifyFormat("none", "none"))
  }

  @Test
  fun `maxHeight cap picks the tallest stream at or below the cap`() {
    val tall = sampleFormats + MediaFormatItem(
      "266", "mp4", "2160p", 2160, 3840, 30, "avc1", null, 9000.0, 200_000_000L,
      FormatKind.VIDEO_ONLY, "2160p",
    )
    val media = sampleMedia.copy(formats = tall)

    val uncapped = FormatSelectionRules.resolvePreset(
      mediaInfo = media,
      preset = QualityPreset.BEST_AVAILABLE,
      preferredContainer = ContainerPreference.AUTO,
    )
    assertEquals("266+140", uncapped!!.selectedFormatId)

    val capped = FormatSelectionRules.resolvePreset(
      mediaInfo = media,
      preset = QualityPreset.BEST_AVAILABLE,
      preferredContainer = ContainerPreference.AUTO,
      maxHeight = 1080,
    )
    assertNotNull(capped)
    assertEquals("137+140", capped!!.selectedFormatId)
    assertEquals(1080, tall.first { it.formatId == capped.videoFormatId }.height)
  }

  @Test
  fun `maxHeight cap falls back to the uncapped media when nothing fits`() {
    val onlyTall = listOf(
      MediaFormatItem("266", "mp4", "2160p", 2160, 3840, 30, "avc1", null, 9000.0, 200_000_000L, FormatKind.VIDEO_ONLY, "2160p"),
      MediaFormatItem("140", "m4a", "Audio", null, null, null, null, "mp4a", 128.0, 4_000_000L, FormatKind.AUDIO_ONLY, "medium"),
    )
    val resolved = FormatSelectionRules.resolvePreset(
      mediaInfo = sampleMedia.copy(formats = onlyTall),
      preset = QualityPreset.BEST_AVAILABLE,
      preferredContainer = ContainerPreference.AUTO,
      maxHeight = 1080,
    )
    assertNotNull(resolved)
    assertEquals("266+140", resolved!!.selectedFormatId)
  }

  @Test
  fun `best available pairs highest video-only stream with compatible audio and requests merge`() {
    val resolved = FormatSelectionRules.resolvePreset(
      mediaInfo = sampleMedia,
      preset = QualityPreset.BEST_AVAILABLE,
      preferredContainer = ContainerPreference.AUTO,
    )
    assertNotNull(resolved)
    assertEquals("137+140", resolved!!.selectedFormatId)
    assertEquals("137", resolved.videoFormatId)
    assertEquals("140", resolved.audioFormatId)
    assertTrue(resolved.requiresMerge)
    assertFalse(resolved.isAudioOnly)
    assertEquals(84_000_000L, resolved.estimatedTotalBytes)
  }

  @Test
  fun `audio only preset picks highest bitrate audio without video`() {
    val resolved = FormatSelectionRules.resolvePreset(
      mediaInfo = sampleMedia,
      preset = QualityPreset.AUDIO_ONLY,
      preferredContainer = ContainerPreference.AUTO,
      audioOutputFormat = AudioOutputFormat.M4A,
    )
    assertNotNull(resolved)
    assertEquals("251", resolved!!.selectedFormatId)
    assertNull(resolved.videoFormatId)
    assertEquals("251", resolved.audioFormatId)
    assertTrue(resolved.isAudioOnly)
    // webm/opus stream converted to requested M4A container requires merge/transcode
    assertTrue(resolved.requiresMerge)
    assertEquals("m4a", resolved.container)

    // Matching native M4A stream in ORIGINAL quality avoids unnecessary transcode
    val nativeM4a = FormatSelectionRules.resolvePreset(
      mediaInfo = sampleMedia,
      preset = QualityPreset.AUDIO_ONLY,
      preferredContainer = ContainerPreference.MP4,
      audioOutputFormat = AudioOutputFormat.M4A,
    )!!
    assertEquals("140", nativeM4a.audioFormatId)
    assertFalse(nativeM4a.requiresMerge)
  }

  @Test
  fun `muxed format selection does not require merge when container matches`() {
    val muxed = sampleFormats.first { it.formatId == "22" }
    val resolved = FormatSelectionRules.resolveManual(
      mediaInfo = sampleMedia,
      chosen = muxed,
      preferredContainer = ContainerPreference.AUTO,
    )
    assertEquals("22", resolved.selectedFormatId)
    assertFalse(resolved.requiresMerge)
    assertEquals("mp4", resolved.container)
  }

  @Test
  fun `classifyFormat rescues omitted-codec audio and muxed formats while filtering images`() {
    assertEquals(
      FormatKind.AUDIO_ONLY,
      FormatSelectionRules.classifyFormat(vcodec = null, acodec = null, ext = "m4a"),
    )
    assertEquals(
      FormatKind.AUDIO_ONLY,
      FormatSelectionRules.classifyFormat(vcodec = "none", acodec = null, ext = "ts", asr = 44100),
    )
    assertEquals(
      FormatKind.VIDEO_WITH_AUDIO,
      FormatSelectionRules.classifyFormat(vcodec = null, acodec = null, ext = "mp4", height = 720, width = 1280),
    )
    assertNull(
      FormatSelectionRules.classifyFormat(vcodec = "images", acodec = null, ext = "mhtml"),
    )
  }

  @Test
  fun `dash mp4 audio-only stream remuxes to m4a container`() {
    val dashMp4Audio = MediaFormatItem(
      formatId = "audio-mp4",
      ext = "mp4",
      resolutionLabel = "Audio",
      height = null,
      width = null,
      fps = null,
      vcodec = null,
      acodec = "mp4a.40.2",
      tbrKbps = 128.0,
      estimatedBytes = 3_000_000L,
      kind = FormatKind.AUDIO_ONLY,
      formatNote = "DASH audio",
    )
    val media = sampleMedia.copy(formats = listOf(dashMp4Audio))
    val resolvedPreset = FormatSelectionRules.resolvePreset(media, QualityPreset.AUDIO_ONLY, ContainerPreference.AUTO)
    assertNotNull(resolvedPreset)
    assertEquals("m4a", resolvedPreset!!.container)
    assertTrue(resolvedPreset.requiresMerge)
    assertTrue(resolvedPreset.isAudioOnly)

    val resolvedManual = FormatSelectionRules.resolveManual(media, dashMp4Audio, ContainerPreference.AUTO)
    assertEquals("m4a", resolvedManual.container)
    assertTrue(resolvedManual.requiresMerge)
  }

  @Test
  fun `webm video-only format pairs with webm audio under AUTO container preference`() {
    val vp9 = sampleFormats.first { it.formatId == "248" }
    val resolved = FormatSelectionRules.resolveManual(sampleMedia, vp9, ContainerPreference.AUTO)
    assertEquals("248+251", resolved.selectedFormatId)
    assertEquals("webm", resolved.container)
    assertTrue(resolved.requiresMerge)
  }

  @Test
  fun `best available and best mp4 prefer avc1 mp4 over higher-bitrate vp9 av01 and hev1`() {
    val formatsWithCodecs = listOf(
      MediaFormatItem("vp9-1080", "webm", "1080p", 1080, 1920, 30, "vp9", null, 5200.0, 90_000_000L, FormatKind.VIDEO_ONLY, "1080p"),
      MediaFormatItem("av1-1080", "mp4", "1080p", 1080, 1920, 30, "av01.0.08M.08", null, 4800.0, 82_000_000L, FormatKind.VIDEO_ONLY, "1080p"),
      MediaFormatItem("hevc-1080", "mp4", "1080p", 1080, 1920, 30, "hev1.1.6.L93", null, 4600.0, 81_000_000L, FormatKind.VIDEO_ONLY, "1080p"),
      MediaFormatItem("avc-1080", "mp4", "1080p", 1080, 1920, 30, "avc1.640028", null, 3600.0, 70_000_000L, FormatKind.VIDEO_ONLY, "1080p"),
      MediaFormatItem("opus-hi", "webm", "Audio", null, null, null, null, "opus", 192.0, 6_000_000L, FormatKind.AUDIO_ONLY, "high"),
      MediaFormatItem("aac-128", "m4a", "Audio", null, null, null, null, "mp4a.40.2", 128.0, 4_000_000L, FormatKind.AUDIO_ONLY, "medium"),
    )
    val media = sampleMedia.copy(formats = formatsWithCodecs)

    val autoBest = FormatSelectionRules.resolvePreset(media, QualityPreset.BEST_AVAILABLE, ContainerPreference.AUTO)
    assertNotNull(autoBest)
    assertEquals("avc-1080+aac-128", autoBest!!.selectedFormatId)
    assertEquals("mp4", autoBest.container)
    assertTrue(autoBest.requiresMerge)

    val bestMp4 = FormatSelectionRules.resolvePreset(media, QualityPreset.BEST_MP4, ContainerPreference.AUTO)
    assertNotNull(bestMp4)
    assertEquals("avc-1080+aac-128", bestMp4!!.selectedFormatId)
    assertEquals("mp4", bestMp4.container)
  }

  @Test
  fun `best available targets mp4 under AUTO even when source only offers vp9 webm unless WEBM is requested`() {
    val webmOnly = listOf(
      MediaFormatItem("vp9-720", "webm", "720p", 720, 1280, 30, "vp9", null, 1800.0, 25_000_000L, FormatKind.VIDEO_ONLY, "720p"),
      MediaFormatItem("opus-128", "webm", "Audio", null, null, null, null, "opus", 128.0, 2_500_000L, FormatKind.AUDIO_ONLY, "audio"),
    )
    val media = sampleMedia.copy(formats = webmOnly)

    val resolvedAuto = FormatSelectionRules.resolvePreset(media, QualityPreset.BEST_AVAILABLE, ContainerPreference.AUTO)
    assertNotNull(resolvedAuto)
    assertEquals("mp4", resolvedAuto!!.container)
    assertTrue(resolvedAuto.requiresMerge)

    val resolvedWebm = FormatSelectionRules.resolvePreset(media, QualityPreset.BEST_AVAILABLE, ContainerPreference.WEBM)
    assertNotNull(resolvedWebm)
    assertEquals("webm", resolvedWebm!!.container)
  }
  @Test
  fun `a stream with vcodec none is audio even without a bitrate or an audio note`() {
    // Pinterest publishes V_HLSV3_MOBILE-audio1-1 exactly like this: vcodec "none", no acodec, no
    // abr/asr, and a note that is only a quality level. It used to be dropped, which made a pin with
    // separate video and audio look like a silent video.
    val kind = FormatSelectionRules.classifyFormat(
      vcodec = "none",
      acodec = null,
      ext = "mp4",
      height = null,
      width = null,
      asr = null,
      abr = null,
      formatNote = "1",
    )
    assertEquals(FormatKind.AUDIO_ONLY, kind)
  }

  @Test
  fun `a pin with separate video and audio streams resolves to a video plus audio selection`() {
    val pinFormats = listOf(
      MediaFormatItem("V_HLSV3_MOBILE-132", "mp4", "240p", 240, 240, 30, "avc1.64080D", null, 133.0, null, FormatKind.VIDEO_ONLY, null),
      MediaFormatItem("V_HLSV3_MOBILE-182", "mp4", "360p", 360, 360, 30, "avc1.640815", null, 183.0, null, FormatKind.VIDEO_ONLY, null),
      MediaFormatItem("V_HLSV3_MOBILE-255", "mp4", "540p", 540, 540, 30, "avc1.64081E", null, 255.0, null, FormatKind.VIDEO_ONLY, null),
      MediaFormatItem("V_HLSV3_MOBILE-278", "mp4", "576p", 576, 576, 30, "avc1.64081E", null, 279.0, null, FormatKind.VIDEO_ONLY, null),
      MediaFormatItem("V_HLSV3_MOBILE-audio1-1", "mp4", "Audio", null, null, null, null, null, null, null, FormatKind.AUDIO_ONLY, "1"),
    )
    val pinMedia = MediaInfoResult(
      sourceUrl = "https://www.pinterest.com/pin/1109855901951227578/",
      extractorKey = "Pinterest",
      title = "Pin",
      uploader = null,
      thumbnailUrl = null,
      durationSeconds = 10,
      formats = pinFormats,
    )

    val resolved = FormatSelectionRules.resolvePreset(
      mediaInfo = pinMedia,
      preset = QualityPreset.BEST_AVAILABLE,
      preferredContainer = ContainerPreference.MP4,
    )

    assertNotNull(resolved)
    assertEquals("V_HLSV3_MOBILE-278+V_HLSV3_MOBILE-audio1-1", resolved!!.selectedFormatId)
    assertTrue(resolved.requiresMerge)
  }
}

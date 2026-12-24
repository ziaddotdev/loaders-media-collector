package com.loadz

import com.loadz.core.ErrorCode
import com.loadz.support.SupportPhase
import com.loadz.support.SupportReportBuilder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SupportReportBuilderTest {

  @Test
  fun `error summary keeps only code, phase and status code`() {
    val raw = "ERROR: [youtube] dQw4w9WgXcQ: Unable to download webpage: HTTP Error 403: Forbidden " +
      "(caused by HTTPError); url=https://www.youtube.com/watch?v=dQw4w9WgXcQ " +
      "dest=/storage/emulated/0/Download/My Holiday Video.mp4"

    val summary = SupportReportBuilder.errorSummaryFromMessage(ErrorCode.URL_EXPIRED.name, raw)

    assertEquals("code=URL_EXPIRED; phase=download; http=403", summary)
  }

  @Test
  fun `error summary never carries links, paths, titles or account names`() {
    val raw = "ERROR: [youtube] @somecreator: Video 'Secret Project Teaser' is private; " +
      "sign in to confirm you are not a bot. GET https://www.youtube.com/watch?v=abc123def45 " +
      "cookie: SID=secret-value /data/user/0/com.example/cache/file.tmp"

    val summary = SupportReportBuilder.errorSummaryFromMessage(ErrorCode.PRIVATE_OR_RESTRICTED.name, raw).orEmpty()

    assertFalse(summary.contains("http", ignoreCase = true))
    assertFalse(summary.contains("youtube"))
    assertFalse(summary.contains("Secret"))
    assertFalse(summary.contains("somecreator"))
    assertFalse(summary.contains("/data/"))
    assertFalse(summary.contains("SID"))
    assertTrue(summary.startsWith("code=PRIVATE_OR_RESTRICTED; phase=engine"))
  }

  @Test
  fun `resolution and format numbers are not mistaken for status codes`() {
    val raw = "Requested format 480p not available, formats 137 and 1080 exist"
    assertNull(SupportReportBuilder.httpStatusFrom(raw))
  }

  @Test
  fun `error summary is omitted when nothing safe can be derived`() {
    assertNull(SupportReportBuilder.errorSummary(null, null))
    assertNull(SupportReportBuilder.errorSummaryFromMessage("NOT_A_REAL_CODE", "some plain failure text"))
    assertNull(SupportReportBuilder.errorSummaryFromMessage(null, "plain failure without a status"))
  }

  @Test
  fun `status code alone still produces a summary`() {
    assertEquals("phase=unknown; http=429", SupportReportBuilder.errorSummaryFromMessage(null, "status code 429"))
  }

  @Test
  fun `phases map to the three reported stages`() {
    assertEquals(SupportPhase.DOWNLOAD, SupportReportBuilder.phaseFor(ErrorCode.NETWORK_LOST))
    assertEquals(SupportPhase.TRANSCODE, SupportReportBuilder.phaseFor(ErrorCode.MERGE_FAILED))
    assertEquals(SupportPhase.ENGINE, SupportReportBuilder.phaseFor(ErrorCode.EXTRACT_FAILED))
  }

  @Test
  fun `report builds version device and email safely`() {
    val report = SupportReportBuilder.build(
      description = "  The download stops at 40%.  ",
      appVersionName = "1.0.0",
      appVersionCode = 1,
      manufacturer = "samsung",
      model = "SM-A525F",
      androidRelease = "14",
      sdkInt = 34,
      errorCodeName = ErrorCode.NETWORK_LOST.name,
      httpStatus = null,
      contactEmail = "  User@Example.com ",
    )

    assertEquals("The download stops at 40%.", report.description)
    assertEquals("1.0.0 (1)", report.appVersion)
    assertEquals("samsung SM-A525F, Android 14 (API 34)", report.deviceInfo)
    assertEquals("code=NETWORK_LOST; phase=download", report.errorSummary)
    assertEquals("User@Example.com", report.contactEmail)
  }

  @Test
  fun `invalid optional email is dropped instead of sent`() {
    val report = SupportReportBuilder.build(
      description = "Something broke",
      appVersionName = "1.0.0",
      appVersionCode = 1,
      manufacturer = "samsung",
      model = "SM-A525F",
      androidRelease = "14",
      sdkInt = 34,
      errorCodeName = null,
      httpStatus = null,
      contactEmail = "not an email",
    )

    assertNull(report.contactEmail)
    assertNull(report.errorSummary)
  }

  @Test
  fun `description is capped at the maximum length`() {
    val long = "a".repeat(SupportReportBuilder.MAX_DESCRIPTION_LENGTH + 500)
    val report = SupportReportBuilder.build(
      description = long,
      appVersionName = "1.0.0",
      appVersionCode = 1,
      manufacturer = "samsung",
      model = "SM-A525F",
      androidRelease = "14",
      sdkInt = 34,
      errorCodeName = null,
      httpStatus = null,
      contactEmail = null,
    )

    assertEquals(SupportReportBuilder.MAX_DESCRIPTION_LENGTH, report.description.length)
  }
}

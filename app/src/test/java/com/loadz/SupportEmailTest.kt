package com.loadz

import com.loadz.support.SupportEmail
import com.loadz.support.SupportReport
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The mail a report becomes: who it goes to, and what the subject and body carry. */
class SupportEmailTest {

  private val report = SupportReport(
    description = "التحميل بيقف عند 90% وبعدين يفشل",
    appVersion = "2.3.10 (49)",
    deviceInfo = "samsung SM-A525F, Android 14 (API 34)",
    errorSummary = "code=EXTRACT_FAILED; phase=engine; http=403",
    contactEmail = "someone@example.com",
  )

  @Test
  fun reportsGoToTheSupportMailbox() {
    assertEquals("ZIAdyru@gmail.com", SupportEmail.ADDRESS)
  }

  @Test
  fun theSubjectNamesTheVersionAndTheDevice() {
    val subject = SupportEmail.subject(report)
    assertTrue(subject.contains("2.3.10 (49)"))
    assertTrue(subject.contains("samsung SM-A525F"))
    assertTrue(subject.contains("Android 14 (API 34)"))
  }

  @Test
  fun theBodyCarriesTheDescriptionAndTheDetails() {
    val body = SupportEmail.body(report)
    assertTrue(body.contains("التحميل بيقف عند 90%"))
    assertTrue(body.contains("App: 2.3.10 (49)"))
    assertTrue(body.contains("Device: samsung SM-A525F, Android 14 (API 34)"))
    assertTrue(body.contains("Last error: code=EXTRACT_FAILED"))
    assertTrue(body.contains("Contact: someone@example.com"))
  }

  @Test
  fun aReportWithoutAnErrorOrContactLeavesThoseLinesOut() {
    val body = SupportEmail.body(report.copy(errorSummary = null, contactEmail = null))
    assertTrue(!body.contains("Last error:"))
    assertTrue(!body.contains("Contact:"))
  }
}

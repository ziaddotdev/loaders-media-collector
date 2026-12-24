package com.loadz.support

import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * Posts a support report to the published Google Form endpoint.
 *
 * The endpoint accepts an anonymous `application/x-www-form-urlencoded` POST, so no account is
 * involved on either side. Nothing here runs on its own: a report leaves the device only when
 * [submit] is called from an explicit user action.
 */
class SupportFormClient(
  private val httpClient: OkHttpClient = defaultClient(),
) {

  suspend fun submit(report: SupportReport): Result<Unit> = withContext(Dispatchers.IO) {
    runCatching {
      val form = FormBody.Builder()
        .add(FIELD_DESCRIPTION, report.description)
        .apply {
          report.appVersion.takeIf { it.isNotBlank() }?.let { add(FIELD_APP_VERSION, it) }
          report.deviceInfo.takeIf { it.isNotBlank() }?.let { add(FIELD_DEVICE, it) }
          report.errorSummary?.takeIf { it.isNotBlank() }?.let { add(FIELD_ERROR_SUMMARY, it) }
          report.contactEmail?.takeIf { it.isNotBlank() }?.let { add(FIELD_CONTACT_EMAIL, it) }
        }
        .build()

      val request = Request.Builder()
        .url(FORM_RESPONSE_URL)
        .post(form)
        .header("Accept", "text/html")
        .build()

      httpClient.newCall(request).execute().use { response ->
        if (!response.isSuccessful) {
          throw IOException("Support form responded with HTTP ${response.code}")
        }
      }
    }
  }

  companion object {
    /** Published support form. Respondents need no Google account and no sign-in. */
    const val FORM_RESPONSE_URL =
      "https://docs.google.com/forms/d/e/1FAIpQLScm97Pgg9Uax5vN6RYhN-8_1snu0HFxP1FECcV20Wjee5GQcg/formResponse"

    const val FIELD_DESCRIPTION = "entry.1252026526"
    const val FIELD_APP_VERSION = "entry.1575879192"
    const val FIELD_DEVICE = "entry.1822313894"
    const val FIELD_ERROR_SUMMARY = "entry.1867772857"
    const val FIELD_CONTACT_EMAIL = "entry.784860377"

    private fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
      .connectTimeout(20, TimeUnit.SECONDS)
      .writeTimeout(30, TimeUnit.SECONDS)
      .readTimeout(30, TimeUnit.SECONDS)
      .retryOnConnectionFailure(true)
      .build()
  }
}

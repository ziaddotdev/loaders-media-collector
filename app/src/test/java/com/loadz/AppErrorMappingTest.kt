package com.loadz

import com.loadz.core.AppError
import com.loadz.core.ErrorCode
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * What the app tells a user when the extractor fails. Two of these were wrong in a way that cost
 * the user something real: a plain refusal was reported as "sign in", and a private post was too,
 * which sends someone to a sign-in page that refuses them again.
 */
class AppErrorMappingTest {

  private fun code(message: String): ErrorCode =
    AppError.fromEngineThrowable(Exception(message)).code

  @Test
  fun `a bare 403 is a plain failure, not a sign-in wall`() {
    // EXTRACT_FAILED is the code the YouTube fallback retry accepts, so a block keeps its retry.
    assertEquals(ErrorCode.EXTRACT_FAILED, code("ERROR: unable to download video data: HTTP Error 403: Forbidden"))
  }

  @Test
  fun `a 403 that asks for cookies is a sign-in wall`() {
    assertEquals(ErrorCode.LOGIN_REQUIRED, code("ERROR: HTTP Error 403: Forbidden. Use --cookies"))
  }

  // These are the exact lines yt-dlp 2026.12.12 prints today, copied from a run against the live
  // sites. Before this, all of them fell through to "Could not read this link", which told the user
  // nothing and hid a wall they could actually get past by signing in.

  @Test
  fun `the instagram empty-media message is a sign-in wall`() {
    assertEquals(
      ErrorCode.LOGIN_REQUIRED,
      code(
        "ERROR: [Instagram] CyQ8XyPtBvN: Instagram sent an empty media response. Check if this post " +
          "is accessible in your browser without being logged-in. If it is not, then use " +
          "--cookies-from-browser or --cookies for the authentication.",
      ),
    )
  }

  @Test
  fun `the vimeo and reddit sign-in messages are sign-in walls`() {
    assertEquals(
      ErrorCode.LOGIN_REQUIRED,
      code("ERROR: [vimeo] 76979871: The web client only works when logged-in. Use --cookies, --cookies-from-browser"),
    )
    assertEquals(
      ErrorCode.LOGIN_REQUIRED,
      code("ERROR: [Reddit] 1c0z0zt: Account authentication is required. Use --cookies-from-browser"),
    )
  }

  @Test
  fun `a tiktok photo link is an unsupported link, not a failure`() {
    assertEquals(
      ErrorCode.UNSUPPORTED_SOURCE,
      code("ERROR: Unsupported URL: https://www.tiktok.com/@scout2015/photo/7240000000000000000"),
    )
  }

  @Test
  fun `the provider's own line survives as the technical detail`() {
    val error = AppError.fromEngineThrowable(
      Exception(
        "ERROR: [Instagram] CyQ8XyPtBvN: Instagram sent an empty media response. Check if this post " +
          "is accessible in your browser without being logged-in.",
      ),
    )
    assertEquals(ErrorCode.LOGIN_REQUIRED, error.code)
    assertEquals(true, error.technicalDetail?.contains("empty media response"))
  }

  @Test
  fun `a private post is private even when the page says sign in`() {
    assertEquals(
      ErrorCode.PRIVATE_OR_RESTRICTED,
      code("ERROR: This story is private. Sign in to continue"),
    )
  }

  @Test
  fun `a members-only video is private, not a sign-in problem`() {
    assertEquals(ErrorCode.PRIVATE_OR_RESTRICTED, code("ERROR: This video is members-only"))
  }

  @Test
  fun `an expired link stays expired even when the message mentions logging in`() {
    assertEquals(ErrorCode.URL_EXPIRED, code("ERROR: Signed media URL expired; log in again"))
  }

  @Test
  fun `a plain sign-in request is a sign-in wall`() {
    assertEquals(ErrorCode.LOGIN_REQUIRED, code("ERROR: Sign in to view this video"))
  }
}

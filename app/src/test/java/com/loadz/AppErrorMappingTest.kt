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

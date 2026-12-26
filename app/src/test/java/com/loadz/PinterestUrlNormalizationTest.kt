package com.loadz

import com.loadz.core.AppError
import com.loadz.core.DiagnosticsLog
import com.loadz.core.ErrorCode
import com.loadz.engine.pinterest.PinterestMediaResolver
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The redirect chain Pinterest actually answers with, measured on 26 Dec 2026:
 *   https://pin.it/<code>                                  -> 308 -> api.pinterest.com/url_shortener/<code>/redirect/
 *   https://api.pinterest.com/url_shortener/<code>/redirect/ -> 302 -> the pin page, or the home page for a dead code
 *
 * The old resolver stopped at the api.pinterest.com hop because it was already a Pinterest host, so the
 * engine received a url_shortener URL, matched it as a board (PinterestCollection) and answered 404.
 */
class PinterestUrlNormalizationTest {

  private fun resolverWith(handler: (String) -> String?): PinterestMediaResolver {
    val client = OkHttpClient.Builder()
      .addInterceptor(
        Interceptor { chain ->
          val url = chain.request().url.toString()
          val location = handler(url)
          if (location == null) {
            Response.Builder()
              .request(chain.request())
              .protocol(Protocol.HTTP_1_1)
              .code(200)
              .message("OK")
              .body("".toResponseBody("text/html".toMediaType()))
              .build()
          } else {
            Response.Builder()
              .request(chain.request())
              .protocol(Protocol.HTTP_1_1)
              .code(if (url.startsWith("https://pin.it/")) 308 else 302)
              .message("Redirect")
              .header("Location", location)
              .body("".toResponseBody("text/plain".toMediaType()))
              .build()
          }
        },
      )
      .build()
    return PinterestMediaResolver(diagnosticsLog = DiagnosticsLog(), customHttpClient = client)
  }

  @Test
  fun `short link follows the url_shortener hop and returns the canonical pin url`() = runBlocking {
    val resolver = resolverWith { url ->
      when {
        url.startsWith("https://pin.it/") -> "https://api.pinterest.com/url_shortener/AbC123/redirect/"
        url.contains("/url_shortener/") -> "https://www.pinterest.com/pin/664281013778109217/?nic=1"
        else -> null
      }
    }

    val resolved = resolver.resolve("https://pin.it/AbC123")

    assertTrue(resolved.wasShortened)
    assertEquals(2, resolved.hops)
    assertEquals("https://www.pinterest.com/pin/664281013778109217/", resolved.canonicalUrl)
  }

  @Test
  fun `a dead short code that lands on the home page is reported as such`() = runBlocking {
    val resolver = resolverWith { url ->
      when {
        url.startsWith("https://pin.it/") -> "https://api.pinterest.com/url_shortener/yudtKZc7v/redirect/"
        url.contains("/url_shortener/") -> "https://www.pinterest.com"
        else -> null
      }
    }

    val error = runCatching { resolver.resolve("https://pin.it/yudtKZc7v") }.exceptionOrNull()

    assertTrue(error is AppError)
    assertEquals(ErrorCode.INVALID_URL, (error as AppError).code)
  }

  @Test
  fun `a normal pin url keeps its id and loses the share parameters`() {
    val resolver = PinterestMediaResolver(DiagnosticsLog())

    assertEquals(
      "https://www.pinterest.com/pin/664281013778109217/",
      resolver.canonicalPinUrl("https://www.pinterest.com/pin/664281013778109217/?n=1&epik=dj0y"),
    )
    assertEquals(
      "https://www.pinterest.com/pin/664281013778109217/",
      resolver.canonicalPinUrl("https://www.pinterest.com/pin/664281013778109217"),
    )
    assertEquals(
      "https://www.pinterest.com/pin/664281013778109217/",
      resolver.canonicalPinUrl("https://www.pinterest.com/pin/some-slug--664281013778109217/"),
    )
    assertEquals(
      "https://www.pinterest.com/pin/664281013778109217/",
      resolver.canonicalPinUrl("https://de.pinterest.com/pin/664281013778109217/"),
    )
  }

  @Test
  fun `boards, home and non numeric pin ids are left alone`() {
    val resolver = PinterestMediaResolver(DiagnosticsLog())

    assertNull(resolver.canonicalPinUrl("https://www.pinterest.com/SustainableIdeas/nature-bathing/"))
    assertNull(resolver.canonicalPinUrl("https://www.pinterest.com/"))
    // Newer opaque pin ids are not something the engine's Pinterest extractor can take, so they are
    // not rewritten into a form that would only fail later.
    assertNull(resolver.canonicalPinUrl("https://www.pinterest.com/pin/e1_AfqPShwxzrsXoWGv8p5B_TF6B/"))
  }

  @Test
  fun `only pinterest short hops are treated as short links`() {
    val resolver = PinterestMediaResolver(DiagnosticsLog())

    assertTrue(resolver.isShortLinkUrl("https://pin.it/yudtKZc7v"))
    assertTrue(resolver.isShortLinkUrl("https://api.pinterest.com/url_shortener/yudtKZc7v/redirect/"))
    assertTrue(!resolver.isShortLinkUrl("https://www.pinterest.com/pin/664281013778109217/"))
    assertTrue(!resolver.isShortLinkUrl("https://www.pinterest.com/SustainableIdeas/nature-bathing/"))
    assertTrue(!resolver.isShortLinkUrl("https://example.com/url_shortener/x/redirect/"))
  }
}

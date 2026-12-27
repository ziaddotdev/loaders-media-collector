package com.loadz.engine.process

import java.io.File

/**
 * The cookies the extractor is allowed to carry for a link, as the engine needs them: a Netscape
 * cookie file for one host, the browser's user agent, and a way to drop files that have gone stale.
 *
 * The browser owns the cookies, so the implementation lives on the Android side; the engine only
 * ever asks for a file.
 */
interface CookieProvider {
  /** Drops cookie files that are empty or older than the provider's own limit. */
  fun purgeStale(): Int
  fun cookieFileForUrl(url: String): File?
  fun browserUserAgent(): String?
}

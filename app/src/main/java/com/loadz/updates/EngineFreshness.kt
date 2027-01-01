package com.loadz.updates

import java.util.Calendar
import java.util.GregorianCalendar
import java.util.TimeZone

/**
 * How old the engine is. yt-dlp versions carry their release date (2026.10.21), so the age of the
 * engine needs no network call and no stored timestamp. An engine months old is the usual reason a
 * site that used to work starts refusing: the site changed and the bundled extractor did not.
 *
 * Unknown or non-dated versions ("bundled", "unavailable") return null and are never called old:
 * guessing here would nag the user about something the app cannot see.
 */
object EngineFreshness {

  /** Past this, a site's own changes are the likelier cause of a failure than anything local. */
  const val STALE_AFTER_DAYS = 90

  private val VERSION_DATE = Regex("""^(\d{4})\.(\d{1,2})\.(\d{1,2})""")
  private const val DAY_MS = 86_400_000L

  /** Whole days since the release date in the version string, or null when there is no date. */
  fun ageInDays(version: String?, nowMs: Long = System.currentTimeMillis()): Long? {
    val match = VERSION_DATE.find(version?.trim().orEmpty()) ?: return null
    val (year, month, day) = match.destructured
    val calendar = GregorianCalendar(TimeZone.getTimeZone("UTC"))
    calendar.clear()
    calendar.set(year.toInt(), month.toInt() - 1, day.toInt())
    if (calendar.get(Calendar.YEAR) != year.toInt() ||
      calendar.get(Calendar.MONTH) != month.toInt() - 1 ||
      calendar.get(Calendar.DAY_OF_MONTH) != day.toInt()
    ) {
      return null
    }
    val releasedDay = calendar.timeInMillis / DAY_MS
    val today = nowMs / DAY_MS
    return (today - releasedDay).coerceAtLeast(0L)
  }

  fun isStale(version: String?, nowMs: Long = System.currentTimeMillis()): Boolean =
    (ageInDays(version, nowMs) ?: return false) > STALE_AFTER_DAYS
}

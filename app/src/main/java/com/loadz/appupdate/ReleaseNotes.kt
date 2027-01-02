package com.loadz.appupdate

import android.content.Context
import org.json.JSONObject

/**
 * What the update screen shows under "الجديد في النسخة".
 *
 * The release body on GitHub is written for the releases page: headings, tables, bold markers. A
 * phone shows two or three lines, so the app carries its own short summary per version (in
 * assets/release_notes.json) and falls back to a cleaned-up version of the body. Raw markdown never
 * reaches the screen: a user who updates should read what changed, not syntax.
 */
object ReleaseNotes {

  private const val ASSET_NAME = "release_notes.json"
  private const val MAX_LINES = 4

  /** The notes for [versionName], already fit for a phone screen. */
  fun display(context: Context, versionName: String, rawNotes: String, language: String): String {
    bundled(context, versionName, language)?.let { return it }
    return plain(rawNotes)
  }

  private fun bundled(context: Context, versionName: String, language: String): String? = runCatching {
    val json = context.assets.open(ASSET_NAME).bufferedReader().use { it.readText() }
    val root = JSONObject(json)
    val entry = root.optJSONObject(versionName) ?: return null
    // Russian readers get English rather than nothing: a short line they can read beats a blank.
    val text = when (language.lowercase().take(2)) {
      "ar" -> entry.optString("ar")
      "ru" -> entry.optString("ru").ifBlank { entry.optString("en") }
      else -> entry.optString("en")
    }
    text.takeIf { it.isNotBlank() }?.trim()
  }.getOrNull()

  /**
   * Markdown to something a Text can show: table rows become "a · b · c" (the header row and the
   * |---| separator carry nothing a reader wants), headings lose their #, bold and code lose their
   * markers, and links keep their words. Capped at [MAX_LINES] lines.
   */
  fun plain(markdown: String): String {
    if (markdown.isBlank()) return ""
    val lines = markdown.lines().map { it.trim() }
    val kept = mutableListOf<String>()
    var headerRow: String? = null
    for (raw in lines) {
      if (raw.isEmpty()) {
        headerRow = null
        continue
      }
      if (raw.startsWith("|---") || raw.startsWith("| ---") || raw.startsWith("|:--")) continue
      if (raw.startsWith("|") && raw.endsWith("|")) {
        val cells = raw.trim('|').split('|').map { clean(it) }.filter { it.isNotEmpty() }
        if (cells.isEmpty()) continue
        if (headerRow == null) {
          // The first row of a table names the columns; a reader needs the values, not the names.
          headerRow = raw
          continue
        }
        kept += cells.joinToString(" · ")
        continue
      }
      headerRow = null
      kept += clean(raw)
    }
    return kept.filter { it.isNotBlank() }.take(MAX_LINES).joinToString("\n")
  }

  private fun clean(line: String): String = line
    .replace(Regex("^#{1,6}\\s*"), "")
    .replace(Regex("^[-*+]\\s+"), "• ")
    .replace(Regex("^>\\s*"), "")
    .replace(Regex("!\\[([^]]*)]\\([^)]*\\)"), "$1")
    .replace(Regex("\\[([^]]*)]\\([^)]*\\)"), "$1")
    .replace("**", "")
    .replace("__", "")
    .replace("`", "")
    .replace(Regex("\\s+"), " ")
    .trim()
}

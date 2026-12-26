package com.loadz.domain.format

import com.loadz.domain.model.DownloadStatus
import com.loadz.domain.model.DownloadTaskRecord
import com.loadz.domain.model.MediaFormatItem
import com.loadz.domain.model.MediaInfoResult
import com.loadz.domain.model.PlaylistEntry
import com.loadz.domain.model.PlaylistInfoResult
import com.loadz.domain.model.PlaylistProgressSummary
import com.loadz.domain.model.SubtitleInfo
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull
import java.net.URI
import java.util.Locale

object PlaylistAndSubtitleRules {

  private val json = Json {
    ignoreUnknownKeys = true
    isLenient = true
  }

  private val IGNORED_SUBTITLE_KEYS = setOf("live_chat", "rechat")
  private val SKIPPED_ENTRY_TITLES = setOf("[deleted video]", "[private video]")

  fun parseQueryParams(rawUrl: String): Map<String, String> {
    val parsed = runCatching { URI(rawUrl.trim()) }.getOrNull() ?: return emptyMap()
    val query = parsed.rawQuery ?: return emptyMap()
    if (query.isBlank()) return emptyMap()
    val result = LinkedHashMap<String, String>()
    for (pair in query.split('&')) {
      val idx = pair.indexOf('=')
      if (idx > 0) {
        val key = pair.substring(0, idx).lowercase(Locale.US)
        val value = pair.substring(idx + 1)
        if (value.isNotBlank() && key !in result) {
          result[key] = value
        }
      }
    }
    return result
  }

  fun extractPlaylistIdFromUrl(rawUrl: String): String? {
    val params = parseQueryParams(rawUrl)
    return params["list"]?.takeIf { it.isNotBlank() }
  }

  fun hasPlaylistParam(rawUrl: String): Boolean {
    val listId = extractPlaylistIdFromUrl(rawUrl) ?: return false
    // Skip dynamic YouTube Mix radio seeds ("RD...") which have infinite changing entries
    if (listId.startsWith("RD") && listId.length >= 10) return false
    return true
  }

  fun isDedicatedPlaylistUrl(rawUrl: String): Boolean {
    val parsed = runCatching { URI(rawUrl.trim()) }.getOrNull() ?: return false
    val path = parsed.rawPath.orEmpty().lowercase(Locale.US)
    val host = parsed.host.orEmpty().lowercase(Locale.US)
    val params = parseQueryParams(rawUrl)
    val listId = params["list"]?.takeIf { it.isNotBlank() } ?: return false
    if (listId.startsWith("RD") && listId.length >= 10) return false

    if (path.endsWith("/playlist") || path.contains("/playlist/")) return true
    if (host.endsWith("youtu.be") && path.length > 1) return false
    if (path.contains("/shorts/") || path.contains("/watch")) {
      return params["v"].isNullOrBlank()
    }
    return params["v"].isNullOrBlank()
  }

  fun isArabicTag(tag: String): Boolean {
    val lower = tag.trim().lowercase(Locale.US)
    return lower == "ar" || lower.startsWith("ar-") || lower.startsWith("ar_")
  }

  fun isEnglishTag(tag: String): Boolean {
    val lower = tag.trim().lowercase(Locale.US)
    return lower == "en" || lower.startsWith("en-") || lower.startsWith("en_")
  }

  fun resolveSubtitleInfo(
    manualKeys: Collection<String>,
    autoKeys: Collection<String>,
  ): SubtitleInfo {
    val cleanManual = manualKeys
      .map { it.trim() }
      .filter { it.isNotEmpty() && it.lowercase(Locale.US) !in IGNORED_SUBTITLE_KEYS }
      .distinct()
    val cleanAuto = autoKeys
      .map { it.trim() }
      .filter { it.isNotEmpty() && it.lowercase(Locale.US) !in IGNORED_SUBTITLE_KEYS }
      .distinct()

    val manualArabic = cleanManual.filter(::isArabicTag).sortedBy { tagSortPriority(it, "ar") }
    val autoArabic = cleanAuto.filter(::isArabicTag).sortedBy { tagSortPriority(it, "ar") }
    val manualEnglish = cleanManual.filter(::isEnglishTag).sortedBy { tagSortPriority(it, "en") }
    val autoEnglish = cleanAuto.filter(::isEnglishTag).sortedBy { tagSortPriority(it, "en") }

    val hasArabic = manualArabic.isNotEmpty() || autoArabic.isNotEmpty()
    val hasEnglish = manualEnglish.isNotEmpty() || autoEnglish.isNotEmpty()

    val preferredTag = manualArabic.firstOrNull()
      ?: autoArabic.firstOrNull()
      ?: manualEnglish.firstOrNull()
      ?: autoEnglish.firstOrNull()

    val all = (cleanManual + cleanAuto).distinct()
    return SubtitleInfo(
      availableLanguages = all,
      manualLanguages = cleanManual,
      autoLanguages = cleanAuto,
      hasArabic = hasArabic,
      hasEnglish = hasEnglish,
      isArabicAutoOnly = manualArabic.isEmpty() && autoArabic.isNotEmpty(),
      isEnglishAutoOnly = manualEnglish.isEmpty() && autoEnglish.isNotEmpty(),
      preferredLanguageTag = preferredTag,
    )
  }

  private fun tagSortPriority(tag: String, base: String): Int {
    val lower = tag.lowercase(Locale.US)
    return when {
      lower == base -> 0
      lower == "$base-orig" -> 1
      lower.startsWith("$base-") -> 2
      else -> 3
    } * 100 + lower.length
  }

  fun parseSubtitleInfoFromJson(rawJson: String): SubtitleInfo {
    val root = runCatching { json.parseToJsonElement(rawJson).jsonObject }.getOrNull() ?: return SubtitleInfo()
    return extractSubtitleInfoFromObject(root)
  }

  fun extractSubtitleInfoFromObject(obj: JsonObject): SubtitleInfo {
    val manualKeys = (obj["subtitles"] as? JsonObject)?.keys.orEmpty()
    val autoKeys = (obj["automatic_captions"] as? JsonObject)?.keys.orEmpty()
    return resolveSubtitleInfo(manualKeys, autoKeys)
  }

  fun parseSingleVideoJson(rawJson: String, normalizedUrl: String): MediaInfoResult? {
    val jsonLine = findLastJsonObjectLine(rawJson) ?: return null
    val root = runCatching { json.parseToJsonElement(jsonLine).jsonObject }.getOrNull() ?: return null
    val target = if (root["entries"] is JsonArray) {
      val firstEntry = root["entries"]?.jsonArray?.firstOrNull() as? JsonObject ?: return null
      firstEntry
    } else {
      root
    }

    val formatsArray = target["formats"] as? JsonArray ?: JsonArray(emptyList())
    val mappedFormats = formatsArray.mapNotNull { elem ->
      val fmt = elem as? JsonObject ?: return@mapNotNull null
      val formatId = fmt.stringOrNull("format_id")?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
      val ext = fmt.stringOrNull("ext")?.takeIf { it.isNotBlank() } ?: "mp4"
      val height = fmt.intOrNull("height")?.takeIf { it > 0 }
      val width = fmt.intOrNull("width")?.takeIf { it > 0 }
      val asr = fmt.intOrNull("asr")?.takeIf { it > 0 }
      val abr = fmt.doubleOrNull("abr")?.takeIf { it > 0.0 }
      val vcodec = fmt.stringOrNull("vcodec")
      val acodec = fmt.stringOrNull("acodec")
      val formatNote = fmt.stringOrNull("format_note")
      val kind = FormatSelectionRules.classifyFormat(
        vcodec = vcodec,
        acodec = acodec,
        ext = ext,
        height = height,
        width = width,
        asr = asr,
        abr = abr?.toInt(),
        formatNote = formatNote,
      ) ?: return@mapNotNull null
      val fps = fmt.doubleOrNull("fps")?.toInt()?.takeIf { it > 0 }
      val bytes = fmt.longOrNull("filesize")?.takeIf { it > 0L }
        ?: fmt.longOrNull("filesize_approx")?.takeIf { it > 0L }
      val tbr = fmt.doubleOrNull("tbr")?.takeIf { it > 0.0 } ?: abr
      MediaFormatItem(
        formatId = formatId,
        ext = ext,
        resolutionLabel = FormatSelectionRules.resolutionLabelFor(height, width, kind, formatNote),
        height = height,
        width = width,
        fps = fps,
        vcodec = vcodec?.takeIf { it.isNotBlank() && !it.equals("none", true) },
        acodec = acodec?.takeIf { it.isNotBlank() && !it.equals("none", true) },
        tbrKbps = tbr,
        estimatedBytes = bytes,
        kind = kind,
        formatNote = formatNote?.takeIf { it.isNotBlank() },
        directUrl = fmt.stringOrNull("url")?.takeIf { it.isNotBlank() },
        abrKbps = abr,
        asrHz = asr,
      )
    }.sortedWith(
      compareByDescending<MediaFormatItem> { it.height ?: 0 }
        .thenByDescending { it.fps ?: 0 }
        .thenByDescending { it.tbrKbps ?: 0.0 },
    )

    val extractorKey = target.stringOrNull("extractor_key")?.takeIf { it.isNotBlank() }
      ?: target.stringOrNull("extractor")?.takeIf { it.isNotBlank() }
      ?: "generic"
    val title = target.stringOrNull("title")?.takeIf { it.isNotBlank() }
      ?: "media_${System.currentTimeMillis()}"
    val thumbnail = target.stringOrNull("thumbnail")?.takeIf { it.isNotBlank() }
      ?: pickBestThumbnail(target["thumbnails"] as? JsonArray)
    val duration = target.doubleOrNull("duration")?.toLong()?.takeIf { it > 0L }
    val subtitleInfo = extractSubtitleInfoFromObject(target)

    return MediaInfoResult(
      sourceUrl = normalizedUrl,
      extractorKey = extractorKey,
      title = title,
      uploader = target.stringOrNull("uploader")?.takeIf { it.isNotBlank() }
        ?: target.stringOrNull("channel")?.takeIf { it.isNotBlank() },
      thumbnailUrl = thumbnail,
      durationSeconds = duration,
      formats = mappedFormats,
      subtitleInfo = subtitleInfo,
    )
  }

  fun parsePlaylistJson(
    rawJson: String,
    sourceUrl: String,
    keepEntriesWithoutUrl: Boolean = false,
  ): PlaylistInfoResult {
    val jsonLine = findLastJsonObjectLine(rawJson)
      ?: return PlaylistInfoResult(
        playlistId = extractPlaylistIdFromUrl(sourceUrl) ?: sourceUrl.hashCode().toString(),
        title = "",
        sourceUrl = sourceUrl,
        entries = emptyList(),
      )
    val root = runCatching { json.parseToJsonElement(jsonLine).jsonObject }.getOrNull()
      ?: return PlaylistInfoResult(
        playlistId = extractPlaylistIdFromUrl(sourceUrl) ?: sourceUrl.hashCode().toString(),
        title = "",
        sourceUrl = sourceUrl,
        entries = emptyList(),
      )

    val playlistId = root.stringOrNull("id")?.takeIf { it.isNotBlank() }
      ?: extractPlaylistIdFromUrl(sourceUrl)
      ?: sourceUrl.hashCode().toString()
    val playlistTitle = root.stringOrNull("title")?.takeIf { it.isNotBlank() }.orEmpty()
    val playlistUploader = root.stringOrNull("uploader")?.takeIf { it.isNotBlank() }
      ?: root.stringOrNull("channel")?.takeIf { it.isNotBlank() }
    val rootExtractor = root.stringOrNull("extractor_key")?.lowercase(Locale.US)
      ?: root.stringOrNull("extractor")?.lowercase(Locale.US).orEmpty()

    val entriesArray = root["entries"] as? JsonArray ?: JsonArray(emptyList())
    val entries = ArrayList<PlaylistEntry>(entriesArray.size)
    var index = 1
    for (elem in entriesArray) {
      val obj = elem as? JsonObject ?: continue
      val rawTitle = obj.stringOrNull("title")?.trim().orEmpty()
      if (rawTitle.lowercase(Locale.US) in SKIPPED_ENTRY_TITLES) continue

      val entryId = obj.stringOrNull("id")?.takeIf { it.isNotBlank() }
      val entryExtractor = obj.stringOrNull("ie_key")?.lowercase(Locale.US)
        ?: obj.stringOrNull("extractor")?.lowercase(Locale.US)
        ?: rootExtractor

      val candidateUrl = obj.stringOrNull("webpage_url")?.takeIf { it.startsWith("http") }
        ?: obj.stringOrNull("url")?.takeIf { it.startsWith("http") }
        ?: if (entryId != null && "youtube" in entryExtractor) {
          "https://www.youtube.com/watch?v=$entryId"
        } else {
          null
        }
        ?: if (keepEntriesWithoutUrl) "" else continue

      val title = rawTitle.ifBlank { entryId.orEmpty() }
      val thumb = obj.stringOrNull("thumbnail")?.takeIf { it.isNotBlank() }
        ?: pickBestThumbnail(obj["thumbnails"] as? JsonArray)
        ?: if (entryId != null && "youtube" in entryExtractor) {
          "https://i.ytimg.com/vi/$entryId/hqdefault.jpg"
        } else {
          null
        }
      entries.add(
        PlaylistEntry(
          id = entryId ?: "${playlistId}_$index",
          url = candidateUrl,
          title = title,
          uploader = obj.stringOrNull("uploader")?.takeIf { it.isNotBlank() }
            ?: obj.stringOrNull("channel")?.takeIf { it.isNotBlank() }
            ?: playlistUploader,
          durationSeconds = obj.doubleOrNull("duration")?.toLong()?.takeIf { it > 0L },
          thumbnailUrl = thumb,
          index = index,
        ),
      )
      index++
    }

    return PlaylistInfoResult(
      playlistId = playlistId,
      title = playlistTitle,
      uploader = playlistUploader,
      sourceUrl = sourceUrl,
      entries = entries,
    )
  }

  fun computePlaylistSummaries(tasks: List<DownloadTaskRecord>): List<PlaylistProgressSummary> {
    val grouped = tasks
      .filter { !it.playlistId.isNullOrBlank() }
      .groupBy { it.playlistId!! }

    return grouped.map { (playlistId, groupTasks) ->
      val total = groupTasks.size
      val completed = groupTasks.count { it.status == DownloadStatus.COMPLETED }
      val active = groupTasks.count { it.status.isActiveWork }
      val pausedOrStopped = groupTasks.count {
        it.status == DownloadStatus.PAUSED ||
          it.status == DownloadStatus.FAILED ||
          it.status == DownloadStatus.CANCELLED ||
          it.status == DownloadStatus.RESUME_UNSUPPORTED
      }
      val remaining = (total - completed).coerceAtLeast(0)
      val avgPercent = if (total == 0) {
        0f
      } else {
        groupTasks.sumOf { task ->
          if (task.status == DownloadStatus.COMPLETED) 100.0 else task.progressPercent.coerceIn(0f, 100f).toDouble()
        }.toFloat() / total.toFloat()
      }
      val title = groupTasks.firstNotNullOfOrNull { it.playlistTitle?.takeIf(String::isNotBlank) } ?: playlistId
      val updatedAt = groupTasks.maxOfOrNull { it.updatedAt } ?: 0L
      val canPauseAll = active > 0
      val canResumeAll = pausedOrStopped > 0
      PlaylistProgressSummary(
        playlistId = playlistId,
        title = title,
        total = total,
        completed = completed,
        remaining = remaining,
        pausedOrStopped = pausedOrStopped,
        active = active,
        isAnyActive = active > 0,
        canPauseAll = canPauseAll,
        canResumeAll = canResumeAll,
        progressPercent = avgPercent.coerceIn(0f, 100f),
        updatedAt = updatedAt,
      )
    }.sortedByDescending { it.updatedAt }
  }

  private fun findLastJsonObjectLine(raw: String): String? {
    val trimmed = raw.trim()
    if (trimmed.startsWith("{") && trimmed.endsWith("}")) return trimmed
    return trimmed.lineSequence()
      .map { it.trim() }
      .lastOrNull { it.startsWith("{") && it.endsWith("}") }
  }

  private fun pickBestThumbnail(thumbnails: JsonArray?): String? {
    if (thumbnails == null || thumbnails.isEmpty()) return null
    return thumbnails
      .mapNotNull { it as? JsonObject }
      .lastOrNull { !it.stringOrNull("url").isNullOrBlank() }
      ?.stringOrNull("url")
  }

  private fun JsonObject.stringOrNull(key: String): String? {
    val elem: JsonElement = this[key] ?: return null
    return (elem as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull
  }

  private fun JsonObject.intOrNull(key: String): Int? {
    val elem = this[key] as? JsonPrimitive ?: return null
    return elem.intOrNull ?: elem.doubleOrNull?.toInt()
  }

  private fun JsonObject.longOrNull(key: String): Long? {
    val elem = this[key] as? JsonPrimitive ?: return null
    return elem.longOrNull ?: elem.doubleOrNull?.toLong()
  }

  private fun JsonObject.doubleOrNull(key: String): Double? {
    val elem = this[key] as? JsonPrimitive ?: return null
    return elem.doubleOrNull
  }
}

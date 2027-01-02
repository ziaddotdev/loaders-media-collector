package com.loadz.media

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import androidx.annotation.RequiresApi
import androidx.core.content.FileProvider
import com.loadz.core.Formatters
import com.loadz.domain.model.AppSettings
import com.loadz.domain.model.SaveFolderLayout
import com.loadz.domain.model.SaveFolders
import com.loadz.domain.model.SaveKind
import com.loadz.domain.model.SaveLocationMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream

data class LocalUriMetadata(
  val uri: Uri,
  val displayName: String,
  val mimeType: String,
  val sizeBytes: Long?,
  val extension: String,
)

class MediaStoreSaver(private val context: Context) {

  private val appContext = context.applicationContext

  suspend fun saveToDestination(
    sourceFile: File,
    desiredBaseName: String,
    containerExt: String,
    isAudioOnly: Boolean,
    settings: AppSettings,
  ): Result<String> = withContext(Dispatchers.IO) {
    if (!sourceFile.exists() || sourceFile.length() == 0L) {
      return@withContext Result.failure(IllegalStateException("Source media file is missing or empty"))
    }
    val safeBase = Formatters.sanitizeFileName(desiredBaseName)
    val ext = containerExt.lowercase().ifBlank { if (isAudioOnly) "m4a" else "mp4" }
    val mimeType = mimeTypeForExtension(ext, isAudioOnly)

    return@withContext try {
      when {
        settings.saveLocationMode == SaveLocationMode.CUSTOM_SAF && !settings.customSafTreeUri.isNullOrBlank() -> {
          saveToSafTree(sourceFile, Uri.parse(settings.customSafTreeUri), safeBase, ext, mimeType)
        }
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q -> {
          val primary = saveViaMediaStore(sourceFile, safeBase, ext, mimeType, isAudioOnly, settings.saveLocationMode, settings.saveFolderLayout)
          if (primary.isSuccess || settings.saveLocationMode == SaveLocationMode.DOWNLOADS) {
            primary
          } else {
            // MediaStore.Video.Media / Audio.Media can reject .mkv/.webm/.opus on some Android builds; fall back to Downloads/LOADERS
            saveViaMediaStore(sourceFile, safeBase, ext, mimeType, isAudioOnly, SaveLocationMode.DOWNLOADS, settings.saveFolderLayout)
          }
        }
        else -> {
          saveToLegacyPublicOrAppDir(sourceFile, safeBase, ext, mimeType, isAudioOnly, settings.saveLocationMode, settings.saveFolderLayout)
        }
      }
    } catch (t: Throwable) {
      Result.failure(t)
    }
  }

  suspend fun saveSidecarSubtitle(
    sourceFile: File,
    desiredBaseName: String,
    languageTag: String?,
    subtitleExt: String,
    settings: AppSettings,
  ): Result<String> = withContext(Dispatchers.IO) {
    if (!sourceFile.exists() || sourceFile.length() == 0L) {
      return@withContext Result.failure(IllegalStateException("Subtitle file is missing or empty"))
    }
    val ext = subtitleExt.lowercase().trimStart('.').ifBlank { "srt" }
    val cleanLang = languageTag?.trim()?.replace(Regex("[^a-zA-Z0-9_-]"), "")?.takeIf { it.isNotEmpty() }
    val baseWithLang = if (cleanLang != null) {
      "${Formatters.sanitizeFileName(desiredBaseName)}.$cleanLang"
    } else {
      Formatters.sanitizeFileName(desiredBaseName)
    }
    val mimeType = mimeTypeForExtension(ext, isAudioOnly = false)

    return@withContext try {
      when {
        settings.saveLocationMode == SaveLocationMode.CUSTOM_SAF && !settings.customSafTreeUri.isNullOrBlank() -> {
          saveToSafTree(sourceFile, Uri.parse(settings.customSafTreeUri), baseWithLang, ext, mimeType)
        }
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q -> {
          saveSubtitleViaMediaStore(sourceFile, baseWithLang, ext, mimeType, settings.saveLocationMode, settings.saveFolderLayout, isAudioOnly)
        }
        else -> {
          saveToLegacyPublicOrAppDir(sourceFile, baseWithLang, ext, mimeType, isAudioOnly = false, mode = settings.saveLocationMode, layout = settings.saveFolderLayout)
        }
      }
    } catch (t: Throwable) {
      Result.failure(t)
    }
  }

  @RequiresApi(Build.VERSION_CODES.Q)
  private fun saveSubtitleViaMediaStore(
    sourceFile: File,
    baseName: String,
    ext: String,
    mimeType: String,
    mode: SaveLocationMode,
    layout: SaveFolderLayout,
    isAudioOnly: Boolean,
  ): Result<String> {
    val resolver = appContext.contentResolver
    val kind = SaveFolders.kindOf(isAudioOnly)
    val candidates = if (mode == SaveLocationMode.MOVIES) {
      listOf(
        MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY) to
          SaveFolders.relativePath("${Environment.DIRECTORY_MOVIES}/" + SaveFolders.ROOT, layout, kind),
        MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY) to
          SaveFolders.relativePath("${Environment.DIRECTORY_DOWNLOADS}/" + SaveFolders.ROOT, layout, kind),
      )
    } else {
      listOf(
        MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY) to
          SaveFolders.relativePath("${Environment.DIRECTORY_DOWNLOADS}/" + SaveFolders.ROOT, layout, kind),
      )
    }

    var lastErr: Throwable? = null
    for ((collection, relativePath) in candidates) {
      val nowSeconds = System.currentTimeMillis() / 1000L
      var insertedUri: Uri? = null
      for (attempt in 0..5) {
        val candidateName = if (attempt == 0) "$baseName.$ext" else "$baseName ($attempt).$ext"
        val values = ContentValues().apply {
          put(MediaStore.MediaColumns.DISPLAY_NAME, candidateName)
          put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
          put(MediaStore.MediaColumns.DATE_ADDED, nowSeconds)
          put(MediaStore.MediaColumns.DATE_MODIFIED, nowSeconds)
          put(MediaStore.MediaColumns.RELATIVE_PATH, relativePath)
          put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        insertedUri = runCatching { resolver.insert(collection, values) }.getOrNull()
        if (insertedUri != null) break
      }
      val itemUri = insertedUri ?: continue
      try {
        resolver.openOutputStream(itemUri)?.use { out ->
          FileInputStream(sourceFile).use { input ->
            input.copyTo(out, bufferSize = 32 * 1024)
          }
          out.flush()
        } ?: error("Cannot open MediaStore output stream")
        val completeValues = ContentValues().apply {
          put(MediaStore.MediaColumns.IS_PENDING, 0)
          put(MediaStore.MediaColumns.DATE_MODIFIED, System.currentTimeMillis() / 1000L)
        }
        resolver.update(itemUri, completeValues, null, null)
        return Result.success(itemUri.toString())
      } catch (t: Throwable) {
        runCatching { resolver.delete(itemUri, null, null) }
        lastErr = t
      }
    }
    return Result.failure(lastErr ?: IllegalStateException("Could not save sidecar subtitle"))
  }

  fun inspectLocalUriMetadata(sourceUri: Uri, fallbackMimeType: String? = null): LocalUriMetadata? {
    if (!sourceUri.scheme.equals("content", ignoreCase = true)) return null
    val resolver = appContext.contentResolver
    val resolvedMime = runCatching { resolver.getType(sourceUri) }.getOrNull()
      ?.takeIf { it.isNotBlank() }
      ?: fallbackMimeType?.takeIf { it.isNotBlank() }
      ?: "video/mp4"

    var rawName: String? = null
    var rawSize: Long? = null
    runCatching {
      resolver.query(
        sourceUri,
        arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
        null,
        null,
        null,
      )?.use { cursor ->
        if (cursor.moveToFirst()) {
          val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
          val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
          if (nameIdx >= 0) rawName = cursor.getString(nameIdx)
          if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
            rawSize = cursor.getLong(sizeIdx).takeIf { it > 0L }
          }
        }
      }
    }

    val fallbackExt = MimeTypeMap.getSingleton().getExtensionFromMimeType(resolvedMime)?.lowercase()
      ?: "mp4"
    val cleanName = rawName?.trim()?.takeIf { it.isNotEmpty() } ?: "shared_video.$fallbackExt"
    val ext = cleanName.substringAfterLast('.', missingDelimiterValue = fallbackExt)
      .lowercase()
      .takeIf { it.isNotBlank() && it.length <= 8 }
      ?: fallbackExt

    return LocalUriMetadata(
      uri = sourceUri,
      displayName = Formatters.sanitizeFileName(cleanName, fallback = "shared_video.$ext"),
      mimeType = resolvedMime,
      sizeBytes = rawSize,
      extension = ext,
    )
  }

  suspend fun saveStreamToDestination(
    sourceUri: Uri,
    desiredBaseName: String,
    containerExt: String,
    mimeType: String,
    settings: AppSettings,
  ): Result<String> = withContext(Dispatchers.IO) {
    if (!sourceUri.scheme.equals("content", ignoreCase = true)) {
      return@withContext Result.failure(SecurityException("Only content:// URIs can be imported"))
    }
    val resolver = appContext.contentResolver
    val safeBase = Formatters.sanitizeFileName(desiredBaseName.substringBeforeLast('.', desiredBaseName))
    val ext = containerExt.lowercase().ifBlank { "mp4" }
    val resolvedMime = mimeType.ifBlank { mimeTypeForExtension(ext, isAudioOnly = false) }

    val openInput: () -> InputStream = {
      resolver.openInputStream(sourceUri)
        ?: throw IllegalStateException("Shared file could not be opened")
    }

    return@withContext try {
      when {
        settings.saveLocationMode == SaveLocationMode.CUSTOM_SAF && !settings.customSafTreeUri.isNullOrBlank() -> {
          saveStreamToSafTree(openInput, Uri.parse(settings.customSafTreeUri), safeBase, ext, resolvedMime)
        }
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q -> {
          val primary = saveStreamViaMediaStore(openInput, safeBase, ext, resolvedMime, settings.saveLocationMode, settings.saveFolderLayout)
          if (primary.isSuccess || settings.saveLocationMode == SaveLocationMode.DOWNLOADS) {
            primary
          } else {
            saveStreamViaMediaStore(openInput, safeBase, ext, resolvedMime, SaveLocationMode.DOWNLOADS, settings.saveFolderLayout)
          }
        }
        else -> {
          saveStreamToLegacyPublicOrAppDir(openInput, safeBase, ext, resolvedMime, settings.saveLocationMode, settings.saveFolderLayout)
        }
      }
    } catch (t: Throwable) {
      Result.failure(t)
    }
  }

  @RequiresApi(Build.VERSION_CODES.Q)
  private fun saveStreamViaMediaStore(
    openInput: () -> InputStream,
    baseName: String,
    ext: String,
    mimeType: String,
    mode: SaveLocationMode,
    layout: SaveFolderLayout,
  ): Result<String> {
    val resolver = appContext.contentResolver
    val kind = SaveFolders.kindOf(isAudioOnly = false, mimeType = mimeType)
    val (collection, relativePath) = if (mode == SaveLocationMode.MOVIES) {
      MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY) to
        SaveFolders.relativePath("${Environment.DIRECTORY_MOVIES}/" + SaveFolders.ROOT, layout, kind)
    } else {
      MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY) to
        SaveFolders.relativePath("${Environment.DIRECTORY_DOWNLOADS}/" + SaveFolders.ROOT, layout, kind)
    }
    val nowMillis = System.currentTimeMillis()
    val nowSeconds = nowMillis / 1000L

    var insertedUri: Uri? = null
    for (attempt in 0..5) {
      val candidateName = if (attempt == 0) "$baseName.$ext" else "$baseName ($attempt).$ext"
      val values = ContentValues().apply {
        put(MediaStore.MediaColumns.DISPLAY_NAME, candidateName)
        put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
        put(MediaStore.MediaColumns.DATE_ADDED, nowSeconds)
        put(MediaStore.MediaColumns.DATE_MODIFIED, nowSeconds)
        if (mode == SaveLocationMode.MOVIES) {
          put(MediaStore.MediaColumns.TITLE, baseName)
          put(MediaStore.Video.VideoColumns.DATE_TAKEN, nowMillis)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
          put(MediaStore.MediaColumns.RELATIVE_PATH, relativePath)
          put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
      }
      insertedUri = runCatching { resolver.insert(collection, values) }.getOrNull()
      if (insertedUri != null) break
    }
    val itemUri = insertedUri
      ?: return Result.failure(IllegalStateException("MediaStore insert rejected ($mimeType in $relativePath)"))

    return try {
      resolver.openOutputStream(itemUri)?.use { out ->
        openInput().use { input ->
          input.copyTo(out, bufferSize = 64 * 1024)
        }
        out.flush()
      } ?: error("Cannot open MediaStore output stream")

      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        val completeValues = ContentValues().apply {
          put(MediaStore.MediaColumns.IS_PENDING, 0)
          put(MediaStore.MediaColumns.DATE_MODIFIED, System.currentTimeMillis() / 1000L)
        }
        resolver.update(itemUri, completeValues, null, null)
      }
      queryDiskPath(itemUri)?.let { diskPath ->
        MediaScannerConnection.scanFile(appContext, arrayOf(diskPath), arrayOf(mimeType), null)
      }
      Result.success(itemUri.toString())
    } catch (t: Throwable) {
      runCatching { resolver.delete(itemUri, null, null) }
      Result.failure(t)
    }
  }

  private fun saveStreamToSafTree(
    openInput: () -> InputStream,
    treeUri: Uri,
    baseName: String,
    ext: String,
    mimeType: String,
  ): Result<String> {
    val resolver = appContext.contentResolver
    val parentDocId = DocumentsContract.getTreeDocumentId(treeUri)
    val parentDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, parentDocId)

    var createdUri: Uri? = null
    for (attempt in 0..5) {
      val candidateName = if (attempt == 0) "$baseName.$ext" else "$baseName ($attempt).$ext"
      createdUri = runCatching {
        DocumentsContract.createDocument(resolver, parentDocUri, mimeType, candidateName)
      }.getOrNull()
      if (createdUri != null) break
    }
    val targetUri = createdUri
      ?: return Result.failure(SecurityException("SAF destination folder is inaccessible or permission expired"))

    return try {
      resolver.openOutputStream(targetUri)?.use { out ->
        openInput().use { input ->
          input.copyTo(out, bufferSize = 64 * 1024)
        }
        out.flush()
      } ?: error("Cannot open SAF output stream")
      Result.success(targetUri.toString())
    } catch (t: Throwable) {
      runCatching { DocumentsContract.deleteDocument(resolver, targetUri) }
      Result.failure(t)
    }
  }

  @Suppress("DEPRECATION")
  private fun saveStreamToLegacyPublicOrAppDir(
    openInput: () -> InputStream,
    baseName: String,
    ext: String,
    mimeType: String,
    mode: SaveLocationMode,
    layout: SaveFolderLayout,
  ): Result<String> {
    val publicRoot = if (mode == SaveLocationMode.MOVIES) {
      Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES)
    } else {
      Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
    }
    val folder = SaveFolders.relativePath(
      SaveFolders.ROOT,
      layout,
      SaveFolders.kindOf(isAudioOnly = false, mimeType = mimeType),
    )
    val publicDir = File(publicRoot, folder)
    val canWritePublic = runCatching {
      (publicDir.exists() || publicDir.mkdirs()) && publicDir.canWrite()
    }.getOrDefault(false)

    val dir = if (canWritePublic) {
      publicDir
    } else {
      appContext.getExternalFilesDir(
        if (mode == SaveLocationMode.MOVIES) Environment.DIRECTORY_MOVIES else Environment.DIRECTORY_DOWNLOADS,
      )?.let { File(it, folder) } ?: File(appContext.filesDir, "downloads/$folder")
    }
    if (!dir.exists()) dir.mkdirs()

    var target = File(dir, "$baseName.$ext")
    var counter = 1
    while (target.exists()) {
      target = File(dir, "$baseName ($counter).$ext")
      counter++
    }
    FileOutputStream(target).use { out ->
      openInput().use { input ->
        input.copyTo(out, bufferSize = 64 * 1024)
      }
      out.flush()
    }
    if (canWritePublic) {
      MediaScannerConnection.scanFile(appContext, arrayOf(target.absolutePath), arrayOf(mimeType), null)
    }
    val providerUri = FileProvider.getUriForFile(
      appContext,
      "${appContext.packageName}.fileprovider",
      target,
    )
    return Result.success(providerUri.toString())
  }

  @RequiresApi(Build.VERSION_CODES.Q)
  private fun saveViaMediaStore(
    sourceFile: File,
    baseName: String,
    ext: String,
    mimeType: String,
    isAudioOnly: Boolean,
    mode: SaveLocationMode,
    layout: SaveFolderLayout,
  ): Result<String> {
    val resolver = appContext.contentResolver
    val collection: Uri
    val relativePath: String
    val kind = SaveFolders.kindOf(isAudioOnly, mimeType)

    if (mode == SaveLocationMode.MOVIES) {
      if (isAudioOnly) {
        collection = MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        relativePath = SaveFolders.relativePath("${Environment.DIRECTORY_MUSIC}/" + SaveFolders.ROOT, layout, kind)
      } else {
        collection = MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        relativePath = SaveFolders.relativePath("${Environment.DIRECTORY_MOVIES}/" + SaveFolders.ROOT, layout, kind)
      }
    } else {
      collection = MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
      relativePath = SaveFolders.relativePath("${Environment.DIRECTORY_DOWNLOADS}/" + SaveFolders.ROOT, layout, kind)
    }

    val nowMillis = System.currentTimeMillis()
    val nowSeconds = nowMillis / 1000L

    var insertedUri: Uri? = null
    for (attempt in 0..5) {
      val candidateName = if (attempt == 0) "$baseName.$ext" else "$baseName ($attempt).$ext"
      val values = ContentValues().apply {
        put(MediaStore.MediaColumns.DISPLAY_NAME, candidateName)
        put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
        put(MediaStore.MediaColumns.DATE_ADDED, nowSeconds)
        put(MediaStore.MediaColumns.DATE_MODIFIED, nowSeconds)
        if (mode == SaveLocationMode.MOVIES) {
          put(MediaStore.MediaColumns.TITLE, baseName)
          if (!isAudioOnly) {
            put(MediaStore.Video.VideoColumns.DATE_TAKEN, nowMillis)
          }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
          put(MediaStore.MediaColumns.RELATIVE_PATH, relativePath)
          put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
      }
      insertedUri = runCatching { resolver.insert(collection, values) }.getOrNull()
      if (insertedUri != null) break
    }

    val itemUri = insertedUri
      ?: return Result.failure(IllegalStateException("MediaStore insert rejected ($mimeType in $relativePath)"))

    return try {
      resolver.openOutputStream(itemUri)?.use { out ->
        FileInputStream(sourceFile).use { input ->
          input.copyTo(out, bufferSize = 64 * 1024)
        }
        out.flush()
      } ?: error("Cannot open MediaStore output stream")

      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        val completeValues = ContentValues().apply {
          put(MediaStore.MediaColumns.IS_PENDING, 0)
          put(MediaStore.MediaColumns.DATE_MODIFIED, System.currentTimeMillis() / 1000L)
        }
        resolver.update(itemUri, completeValues, null, null)
      }

      // Prompt OEM media scanners (MIUI/HyperOS, Samsung Gallery, Google Photos) to refresh immediately
      queryDiskPath(itemUri)?.let { diskPath ->
        MediaScannerConnection.scanFile(appContext, arrayOf(diskPath), arrayOf(mimeType), null)
      }

      Result.success(itemUri.toString())
    } catch (t: Throwable) {
      runCatching { resolver.delete(itemUri, null, null) }
      Result.failure(t)
    }
  }

  private fun saveToSafTree(
    sourceFile: File,
    treeUri: Uri,
    baseName: String,
    ext: String,
    mimeType: String,
  ): Result<String> {
    val resolver = appContext.contentResolver
    val parentDocId = DocumentsContract.getTreeDocumentId(treeUri)
    val parentDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, parentDocId)

    var createdUri: Uri? = null
    for (attempt in 0..5) {
      val candidateName = if (attempt == 0) "$baseName.$ext" else "$baseName ($attempt).$ext"
      createdUri = runCatching {
        DocumentsContract.createDocument(resolver, parentDocUri, mimeType, candidateName)
      }.getOrNull()
      if (createdUri != null) break
    }
    val targetUri = createdUri
      ?: return Result.failure(SecurityException("SAF destination folder is inaccessible or permission expired"))

    return try {
      resolver.openOutputStream(targetUri)?.use { out ->
        FileInputStream(sourceFile).use { input ->
          input.copyTo(out, bufferSize = 64 * 1024)
        }
        out.flush()
      } ?: error("Cannot open SAF output stream")
      Result.success(targetUri.toString())
    } catch (t: Throwable) {
      runCatching { DocumentsContract.deleteDocument(resolver, targetUri) }
      Result.failure(t)
    }
  }

  @Suppress("DEPRECATION")
  private fun saveToLegacyPublicOrAppDir(
    sourceFile: File,
    baseName: String,
    ext: String,
    mimeType: String,
    isAudioOnly: Boolean,
    mode: SaveLocationMode,
    layout: SaveFolderLayout,
  ): Result<String> {
    val publicRoot = when {
      mode == SaveLocationMode.MOVIES && isAudioOnly ->
        Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC)
      mode == SaveLocationMode.MOVIES ->
        Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES)
      else ->
        Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
    }
    val folder = SaveFolders.relativePath(SaveFolders.ROOT, layout, SaveFolders.kindOf(isAudioOnly, mimeType))
    val publicDir = File(publicRoot, folder)
    val canWritePublic = runCatching {
      (publicDir.exists() || publicDir.mkdirs()) && publicDir.canWrite()
    }.getOrDefault(false)

    val dir = if (canWritePublic) {
      publicDir
    } else {
      appContext.getExternalFilesDir(
        if (mode == SaveLocationMode.MOVIES && !isAudioOnly) Environment.DIRECTORY_MOVIES else Environment.DIRECTORY_DOWNLOADS,
      )?.let { File(it, folder) } ?: File(appContext.filesDir, "downloads/$folder")
    }
    if (!dir.exists()) dir.mkdirs()

    var target = File(dir, "$baseName.$ext")
    var counter = 1
    while (target.exists()) {
      target = File(dir, "$baseName ($counter).$ext")
      counter++
    }
    sourceFile.copyTo(target, overwrite = false)
    if (canWritePublic) {
      MediaScannerConnection.scanFile(appContext, arrayOf(target.absolutePath), arrayOf(mimeType), null)
    }
    val providerUri = FileProvider.getUriForFile(
      appContext,
      "${appContext.packageName}.fileprovider",
      target,
    )
    return Result.success(providerUri.toString())
  }

  suspend fun copySavedMediaToUri(
    sourceUriString: String,
    targetUri: Uri,
  ): Result<Unit> = withContext(Dispatchers.IO) {
    return@withContext try {
      val sourceUri = Uri.parse(sourceUriString)
      val resolver = appContext.contentResolver
      resolver.openInputStream(sourceUri)?.use { input ->
        resolver.openOutputStream(targetUri)?.use { out ->
          input.copyTo(out, bufferSize = 64 * 1024)
          out.flush()
        } ?: error("Cannot open destination output stream")
      } ?: error("Source file is no longer accessible")
      Result.success(Unit)
    } catch (t: Throwable) {
      Result.failure(t)
    }
  }

  fun describeSavedLocation(uriString: String?): String? {
    if (uriString.isNullOrBlank()) return null
    val uri = Uri.parse(uriString)
    return runCatching {
      val cols = arrayOf(
        MediaStore.MediaColumns.RELATIVE_PATH,
        MediaStore.MediaColumns.DISPLAY_NAME,
      )
      appContext.contentResolver.query(uri, cols, null, null, null)?.use { cursor ->
        if (!cursor.moveToFirst()) return@use null
        val relIdx = cursor.getColumnIndex(MediaStore.MediaColumns.RELATIVE_PATH)
        val nameIdx = cursor.getColumnIndex(MediaStore.MediaColumns.DISPLAY_NAME)
        val rel = if (relIdx >= 0) cursor.getString(relIdx)?.trimEnd('/') else null
        val name = if (nameIdx >= 0) cursor.getString(nameIdx) else null
        when {
          !rel.isNullOrBlank() && !name.isNullOrBlank() -> "$rel/$name"
          !rel.isNullOrBlank() -> rel
          !name.isNullOrBlank() -> name
          else -> null
        }
      } ?: appContext.contentResolver.query(
        uri,
        arrayOf(android.provider.OpenableColumns.DISPLAY_NAME),
        null,
        null,
        null,
      )?.use { cursor ->
        if (cursor.moveToFirst()) cursor.getString(0)?.takeIf { it.isNotBlank() } else null
      }
    }.getOrNull()
  }

  private fun queryDiskPath(uri: Uri): String? {
    return runCatching {
      @Suppress("DEPRECATION")
      appContext.contentResolver.query(uri, arrayOf(MediaStore.MediaColumns.DATA), null, null, null)?.use { c ->
        if (c.moveToFirst()) c.getString(0)?.takeIf { it.isNotBlank() } else null
      }
    }.getOrNull()
  }

  fun exists(uriString: String?): Boolean {
    if (uriString.isNullOrBlank()) return false
    val uri = Uri.parse(uriString)
    return try {
      appContext.contentResolver.openAssetFileDescriptor(uri, "r")?.use { afd ->
        afd.length != 0L
      } ?: false
    } catch (_: Exception) {
      false
    }
  }

  fun delete(uriString: String?): Boolean {
    if (uriString.isNullOrBlank()) return false
    val uri = Uri.parse(uriString)
    return try {
      appContext.contentResolver.delete(uri, null, null) > 0
    } catch (_: Exception) {
      runCatching { DocumentsContract.deleteDocument(appContext.contentResolver, uri) }.getOrDefault(false)
    }
  }

  fun buildOpenIntent(uriString: String, containerExt: String, isAudioOnly: Boolean): Intent {
    val uri = Uri.parse(uriString)
    val mime = resolveIntentMime(uri, containerExt, isAudioOnly)
    return Intent(Intent.ACTION_VIEW).apply {
      setDataAndType(uri, mime)
      addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
    }
  }

  fun openMedia(
    launcherContext: Context,
    uriString: String,
    containerExt: String,
    isAudioOnly: Boolean,
    title: String,
  ): Result<Unit> {
    val uri = Uri.parse(uriString)
    val primary = buildOpenIntent(uriString, containerExt, isAudioOnly)
    return try {
      launcherContext.startActivity(primary)
      Result.success(Unit)
    } catch (_: ActivityNotFoundException) {
      try {
        val wildcard = Intent(Intent.ACTION_VIEW).apply {
          setDataAndType(uri, if (isAudioOnly) "audio/*" else "video/*")
          addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        launcherContext.startActivity(Intent.createChooser(wildcard, title).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        Result.success(Unit)
      } catch (t: Throwable) {
        Result.failure(t)
      }
    } catch (t: Throwable) {
      Result.failure(t)
    }
  }

  fun buildShareIntent(uriString: String, containerExt: String, isAudioOnly: Boolean, title: String): Intent {
    val uri = Uri.parse(uriString)
    val mime = resolveIntentMime(uri, containerExt, isAudioOnly)
    val shareIntent = Intent(Intent.ACTION_SEND).apply {
      type = mime
      putExtra(Intent.EXTRA_STREAM, uri)
      putExtra(Intent.EXTRA_SUBJECT, title)
      clipData = ClipData.newUri(appContext.contentResolver, title.ifBlank { "media" }, uri)
      addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    return Intent.createChooser(shareIntent, title).apply {
      addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
    }
  }

  fun shareMedia(
    launcherContext: Context,
    uriString: String,
    containerExt: String,
    isAudioOnly: Boolean,
    title: String,
  ): Result<Unit> {
    return runCatching {
      launcherContext.startActivity(buildShareIntent(uriString, containerExt, isAudioOnly, title))
    }
  }

  private fun resolveIntentMime(uri: Uri, containerExt: String, isAudioOnly: Boolean): String {
    val extLower = containerExt.lowercase().trimStart('.')
    if (!isAudioOnly && (extLower == "mp4" || extLower == "m4v")) {
      return "video/mp4"
    }
    val resolved = runCatching { appContext.contentResolver.getType(uri) }.getOrNull()
    if (!resolved.isNullOrBlank() && resolved != "application/octet-stream") {
      return resolved
    }
    return mimeTypeForExtension(containerExt, isAudioOnly)
  }

  companion object {
    fun mimeTypeForExtension(ext: String, isAudioOnly: Boolean): String {
      return when (ext.lowercase().trimStart('.')) {
        "mp4", "m4v" -> if (isAudioOnly) "audio/mp4" else "video/mp4"
        "webm" -> if (isAudioOnly) "audio/webm" else "video/webm"
        "mkv" -> "video/x-matroska"
        "3gp" -> "video/3gpp"
        "mov" -> "video/quicktime"
        "m4a" -> "audio/mp4"
        "mp3" -> "audio/mpeg"
        "opus" -> "audio/opus"
        "ogg", "oga" -> "audio/ogg"
        "aac" -> "audio/aac"
        "flac" -> "audio/flac"
        "wav" -> "audio/wav"
        "srt" -> "application/x-subrip"
        "vtt" -> "text/vtt"
        "ass" -> "text/plain"
        else -> MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext.lowercase())
          ?: if (isAudioOnly) "audio/mp4" else "video/mp4"
      }
    }
  }
}

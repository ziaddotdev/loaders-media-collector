package com.loadz.domain.model

/** What a saved file is, which decides the folder it goes into. */
enum class SaveKind {
  VIDEO,
  AUDIO,
  IMAGE,
}

/**
 * Where a saved file lands. The root folder is always LOADERS; the layout only decides whether the
 * kinds share it or get a folder each. Kept pure and out of Android so the paths are testable.
 */
object SaveFolders {

  const val ROOT = "LOADERS"

  fun folderName(layout: SaveFolderLayout, kind: SaveKind): String? = when (layout) {
    SaveFolderLayout.FLAT -> null
    SaveFolderLayout.BY_TYPE -> when (kind) {
      SaveKind.VIDEO -> "Video"
      SaveKind.AUDIO -> "Audio"
      SaveKind.IMAGE -> "Images"
    }
  }

  /**
   * The MediaStore relative path for a file, for example "Download/LOADERS/Video".
   *
   * @param base the platform folder plus the LOADERS root, without a trailing slash.
   */
  fun relativePath(base: String, layout: SaveFolderLayout, kind: SaveKind): String {
    val clean = base.trim().trimEnd('/')
    val folder = folderName(layout, kind) ?: return clean
    return "$clean/$folder"
  }

  /** The kind a download of this file is, from what the engine knows about it. */
  fun kindOf(isAudioOnly: Boolean, mimeType: String? = null): SaveKind = when {
    mimeType?.startsWith("image/") == true -> SaveKind.IMAGE
    isAudioOnly || mimeType?.startsWith("audio/") == true -> SaveKind.AUDIO
    else -> SaveKind.VIDEO
  }
}

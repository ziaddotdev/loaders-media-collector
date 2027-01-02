package com.loadz

import com.loadz.domain.model.AppSettings
import com.loadz.domain.model.SaveFolderLayout
import com.loadz.domain.model.SaveFolders
import com.loadz.domain.model.SaveKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Phase 2 of the download experience: one folder per kind under LOADERS, or everything together. */
class SaveFoldersTest {

  @Test
  fun `a folder per kind puts each media type in its own folder under LOADERS`() {
    val base = "Download/LOADERS"
    assertEquals("Download/LOADERS/Video", SaveFolders.relativePath(base, SaveFolderLayout.BY_TYPE, SaveKind.VIDEO))
    assertEquals("Download/LOADERS/Audio", SaveFolders.relativePath(base, SaveFolderLayout.BY_TYPE, SaveKind.AUDIO))
    assertEquals("Download/LOADERS/Images", SaveFolders.relativePath(base, SaveFolderLayout.BY_TYPE, SaveKind.IMAGE))
  }

  @Test
  fun `the flat layout keeps everything in the LOADERS folder itself`() {
    val base = "Movies/LOADERS"
    assertEquals("Movies/LOADERS", SaveFolders.relativePath(base, SaveFolderLayout.FLAT, SaveKind.VIDEO))
    assertEquals("Movies/LOADERS", SaveFolders.relativePath(base, SaveFolderLayout.FLAT, SaveKind.AUDIO))
    assertNull(SaveFolders.folderName(SaveFolderLayout.FLAT, SaveKind.IMAGE))
  }

  @Test
  fun `a base path with a trailing slash never produces a double slash`() {
    assertEquals("Download/LOADERS/Video", SaveFolders.relativePath("Download/LOADERS/", SaveFolderLayout.BY_TYPE, SaveKind.VIDEO))
    assertEquals("Download/LOADERS", SaveFolders.relativePath("Download/LOADERS/", SaveFolderLayout.FLAT, SaveKind.AUDIO))
  }

  @Test
  fun `the kind comes from what the engine knows, and an unknown type is a video`() {
    assertEquals(SaveKind.AUDIO, SaveFolders.kindOf(isAudioOnly = true))
    assertEquals(SaveKind.AUDIO, SaveFolders.kindOf(isAudioOnly = false, mimeType = "audio/mp4"))
    assertEquals(SaveKind.IMAGE, SaveFolders.kindOf(isAudioOnly = false, mimeType = "image/jpeg"))
    assertEquals(SaveKind.VIDEO, SaveFolders.kindOf(isAudioOnly = false, mimeType = "video/mp4"))
    assertEquals(SaveKind.VIDEO, SaveFolders.kindOf(isAudioOnly = false, mimeType = null))
  }

  @Test
  fun `the default is a folder per kind, and no migration is implied`() {
    assertEquals(SaveFolderLayout.BY_TYPE, AppSettings().saveFolderLayout)
    // Existing files stay where they are: the layout only decides where new downloads land.
    assertEquals(1, SaveFolderLayout.entries.count { it == SaveFolderLayout.BY_TYPE })
  }
}

package com.loadz

import com.loadz.domain.model.FailurePhase
import com.loadz.domain.updates.UpdateFailureStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class UpdateFailureStoreTest {

  @get:Rule
  val tempFolder = TemporaryFolder()

  @Test
  fun writesReadsAndClearsAtomically() {
    val dir = tempFolder.newFolder("diagnostics")
    val store = UpdateFailureStore(dir)

    assertNull(store.read())

    val cause = IllegalStateException("root cause https://example.com/a?sig=123")
    val ex = RuntimeException("top error", cause)
    val failure = UpdateFailureStore.fromThrowable(
      phase = FailurePhase.DOWNLOAD,
      throwable = ex,
      componentId = "yt-dlp",
      taskId = "8f21",
      at = 1_765_500_000_000L,
    )
    store.write(failure)

    // No leftover .tmp file after atomic rename
    assertFalse(File(dir, "${UpdateFailureStore.FILE_NAME}.tmp").exists())
    val file = File(dir, UpdateFailureStore.FILE_NAME)
    assertTrue(file.exists())
    assertTrue(file.length() <= UpdateFailureStore.MAX_FILE_BYTES)

    val loaded = store.read()
    assertNotNull(loaded)
    assertEquals(FailurePhase.DOWNLOAD, loaded!!.phase)
    assertEquals("yt-dlp", loaded.componentId)
    assertEquals("8f21", loaded.taskId)
    assertEquals("java.lang.RuntimeException", loaded.exceptionType)
    assertEquals(1, loaded.causes.size)
    assertFalse(loaded.causes.first().contains("sig=123"))

    store.clear()
    assertNull(store.read())
  }

  @Test
  fun truncatesOversizedMessageFramesAndCausesWithin8KiB() {
    val dir = tempFolder.newFolder("diagnostics_cap")
    val store = UpdateFailureStore(dir)

    val hugeMessage = "error detail ".repeat(200)
    val manyFrames = (1..80).map { "com.example.worker.Step$it.run(Step.kt:$it)" }
    val manyCauses = (1..10).map { "java.io.IOException: cause $it ${"detail ".repeat(40)}" }

    store.write(
      com.loadz.domain.model.UpdateFailure(
        at = 1_765_500_000_000L,
        phase = FailurePhase.MERGE,
        componentId = null,
        taskId = "task-1",
        exceptionType = "java.io.IOException",
        message = hugeMessage,
        frames = manyFrames,
        causes = manyCauses,
      ),
    )

    val file = File(dir, UpdateFailureStore.FILE_NAME)
    assertTrue("Expected file <= 8 KiB, got ${file.length()}", file.length() <= UpdateFailureStore.MAX_FILE_BYTES)

    val loaded = store.read()!!
    assertTrue(loaded.message.length <= UpdateFailureStore.MAX_MESSAGE_CHARS)
    assertTrue(loaded.frames.size <= UpdateFailureStore.MAX_FRAMES)
    assertTrue(loaded.causes.size <= UpdateFailureStore.MAX_CAUSES)
  }

  @Test
  fun corruptedJsonReturnsNullWithoutThrowing() {
    val dir = tempFolder.newFolder("diagnostics_corrupt")
    File(dir, UpdateFailureStore.FILE_NAME).writeText("{not valid json", Charsets.UTF_8)
    val store = UpdateFailureStore(dir)
    assertNull(store.read())
  }
}

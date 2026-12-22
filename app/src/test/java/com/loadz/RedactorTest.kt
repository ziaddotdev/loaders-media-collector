package com.loadz

import com.loadz.core.Redactor
import com.loadz.domain.model.SandboxPaths
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RedactorTest {

  private val sandbox = SandboxPaths(
    appDataDir = "/data/user/0/com.ziadev.loaders",
    appDataLegacyDir = "/data/data/com.ziadev.loaders",
    filesDir = "/data/user/0/com.ziadev.loaders/files",
    cacheDir = "/data/user/0/com.ziadev.loaders/cache",
    noBackupDir = "/data/user/0/com.ziadev.loaders/no_backup",
    externalAppDir = "/storage/emulated/0/Android/data/com.ziadev.loaders/files",
    mediaOutputDir = "/storage/emulated/0/Downloads/LOADERS",
  )

  @Test
  fun redactsSignedMediaUrlsAndQueryParams() {
    val input = "GET https://rr1---sn-abcd.googlevideo.com/videoplayback?expire=1735000000&sig=ABCDEF123456&lsig=xyz&sparams=expire,sig"
    val output = Redactor.redact(input, sandbox)
    assertFalse(output.contains("videoplayback"))
    assertFalse(output.contains("expire="))
    assertFalse(output.contains("sig="))
    assertFalse(output.contains("?"))
    assertTrue(output.contains("https://rr1---sn-abcd.googlevideo.com/…"))
  }

  @Test
  fun redactsPinterestCdnUrlAndStripsHostLeaf() {
    val url = "https://v1.pinimg.com/videos/mc/720p/ab/cd/video.mp4?token=secret123&exp=999"
    val output = Redactor.redact(url, sandbox)
    assertFalse(output.contains("secret123"))
    assertFalse(output.contains("?"))
    assertEquals("https://v1.pinimg.com/…", output)
    assertEquals("v1.pinimg.com/video.mp4", Redactor.stripUrlToHostAndLeaf(url))
  }

  @Test
  fun redactsHeadersAndBearerBasicTokens() {
    val cookie = Redactor.redact("Cookie: SID=abc123; HSID=xyz789", sandbox)
    assertEquals("Cookie: [REDACTED]", cookie)

    val auth = Redactor.redact("Authorization: Bearer eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.aaa.bbb", sandbox)
    assertEquals("Authorization: [REDACTED]", auth)

    val xGoog = Redactor.redact("X-Goog-AuthUser: 0", sandbox)
    assertEquals("X-Goog-AuthUser: [REDACTED]", xGoog)

    val inlineBearer = Redactor.redact("failed with Bearer mySecretTokenValue12345", sandbox)
    assertTrue(inlineBearer.contains("Bearer [REDACTED]"))
    assertFalse(inlineBearer.contains("mySecretTokenValue12345"))

    val inlineBasic = Redactor.redact("Basic dXNlcjpwYXNzMTIzNDU=", sandbox)
    assertEquals("Basic [REDACTED]", inlineBasic)
  }

  @Test
  fun redactsLongOpaqueTokensEmailsPhonesAndIps() {
    val token = "aB3dE5fG7hI9jK1lM3nO5pQ7rS9tU1vW3xY5"
    assertEquals("<token>", Redactor.redact(token, sandbox))

    val email = Redactor.redact("user.test@example.com failed", sandbox)
    assertEquals("<email> failed", email)

    val e164 = Redactor.redact("call +201012345678 now", sandbox)
    assertEquals("call <phone> now", e164)

    val egLocal = Redactor.redact("phone 01234567890 ok", sandbox)
    assertEquals("phone <phone> ok", egLocal)

    val ipv4 = Redactor.redact("connect 192.168.1.42 failed", sandbox)
    assertEquals("connect <ip> failed", ipv4)

    val ipv6 = Redactor.redact("connect 2001:0db8:85a3:0000:0000:8a2e:0370:7334 failed", sandbox)
    assertEquals("connect <ip> failed", ipv6)
  }

  @Test
  fun normalisesSandboxAndOutsidePaths() {
    val internal = Redactor.redact("merge output: /data/user/0/com.ziadev.loaders/cache/merge/out.mkv", sandbox)
    assertEquals("merge output: <cache>/merge/out.mkv", internal)

    val legacy = Redactor.redact("file=/data/data/com.ziadev.loaders/files/state.json", sandbox)
    assertEquals("file=<appdata>/files/state.json", legacy)

    val media = Redactor.redact("saved /storage/emulated/0/Downloads/LOADERS/clip.mp4", sandbox)
    assertEquals("saved <media>/clip.mp4", media)

    val outside = Redactor.redact("open /storage/1234-5678/DCIM/Camera/private.jpg", sandbox)
    assertFalse(outside.contains("/storage/"))
    assertFalse(outside.contains("private"))
    assertTrue(outside.contains("<path>/…/.jpg"))
  }

  @Test
  fun preservesArabicTextAndEmojiWhileFlatteningControlChars() {
    val input = "خطأ في التحميل \uD83D\uDE22\nسطر ثاني\tتفاصيل\r\n"
    val output = Redactor.redact(input, sandbox)
    assertFalse(output.contains('\n'))
    assertFalse(output.contains('\r'))
    assertFalse(output.contains('\t'))
    assertTrue(output.contains("خطأ في التحميل"))
    assertTrue(output.contains("\uD83D\uDE22"))
    assertTrue(output.contains("سطر ثاني"))
  }

  @Test
  fun filtersReflectAndHandlerFramesWhileKeepingAppFrames() {
    val trace = arrayOf(
      StackTraceElement("com.example.updates.OfficialComponentUpdateManager", "downloadUpdate", "OfficialComponentUpdateManager.kt", 412),
      StackTraceElement("java.lang.reflect.Method", "invoke", "Method.java", -2),
      StackTraceElement("android.os.Handler", "dispatchMessage", "Handler.java", 106),
      StackTraceElement("android.app.ActivityThread", "main", "ActivityThread.java", 7000),
      StackTraceElement("com.ziadev.loaders.ui.Main", "render", "Main.kt", 22),
    )
    val filtered = Redactor.filterStackFrames(trace, maxFrames = 30)
    assertTrue(filtered.any { it.contains("OfficialComponentUpdateManager.downloadUpdate") })
    assertTrue(filtered.any { it.contains("com.ziadev.loaders.ui.Main.render") })
    assertFalse(filtered.any { it.contains("java.lang.reflect.Method") })
    assertFalse(filtered.any { it.contains("android.os.Handler") })
    assertFalse(filtered.any { it.contains("ActivityThread") })
  }
}

package com.loadz

import android.content.Context
import com.loadz.core.DiagnosticsLog
import com.loadz.engine.AndroidYtDlpProcess
import com.loadz.engine.EnginePaths
import com.loadz.engine.cookies.BrowserCookieStore
import com.loadz.engine.process.CookieProvider
import com.loadz.engine.process.YtDlpProcess
import java.io.File

/**
 * The two things the engine now takes from the platform instead of a Context, built the same way
 * the app builds them. A test that only exercises rules still needs them because the classes it
 * constructs ask for them, not because the test itself uses Android.
 */
internal fun testEnginePaths(context: Context): EnginePaths = EnginePaths(
  nativeLibraryDir = File(context.applicationInfo.nativeLibraryDir.orEmpty()),
  noBackupFilesDir = context.noBackupFilesDir,
  cacheDir = context.cacheDir,
  filesDir = context.filesDir,
)

internal fun testEngineProcess(context: Context): YtDlpProcess = AndroidYtDlpProcess(context)

internal fun testCookieProvider(context: Context, diagnosticsLog: DiagnosticsLog): CookieProvider =
  BrowserCookieStore(context, diagnosticsLog)

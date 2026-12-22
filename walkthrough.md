# Security Summary

**Reviewed Files**: 22
**Issues Resolved**: 6

### Issues Resolved
| Area | File | Line | What Was Happening | Impact | Status | How It Was Fixed |
|---|---|---|---|---|---|---|
| Cloud & Device Data Backup | `app/src/main/AndroidManifest.xml` | 14 | Application backup rules did not explicitly disable full backup or exclude local download/browser databases and preferences, allowing sensitive history and staging metadata to be backed up off-device. | Medium | Fixed | Set `android:allowBackup="false"` and configured explicit exclusion rules in `backup_rules.xml` and `data_extraction_rules.xml`. |
| Cleartext Network Traffic | `app/src/main/res/xml/network_security_config.xml` | 3 | No app-wide network security configuration blocked cleartext HTTP requests or restricted trusted certificate anchors to system authorities. | Medium | Fixed | Added `network_security_config.xml` with `cleartextTrafficPermitted="false"` trusting system CAs only, linked from `AndroidManifest.xml`. |
| SSRF & Local Network Probing | `loadz` | 70 | Browser direct downloads and redirects could resolve or follow HTTP redirects to loopback, private LAN, or cloud metadata IPs (`127.0.0.1`, `169.254.169.254`, `10.x`). | High | Fixed | Enforced `SafeNetworkGuard.isSafePublicHttpUrl`, custom `publicOnlyDns` DNS filtering, and a network interceptor blocking private/link-local redirects across `DirectFileDownloadManager`, `HomeViewModel`, and `BrowserWebViewClient`. |
| Component Update Origin & Redirects | `loadz` | 49 | Runtime binary update requests needed strict host and HTTPS pinning across HTTP redirects in addition to SHA-256 verification. | High | Fixed | Enforced `publicOnlyDns` and `createUrlGuardInterceptor(requireHttps = true, trustedHostsOnly = true)` allowing only HTTPS requests to official GitHub release hosts. |
| Broad FileProvider & Staging Paths | `app/src/main/res/xml/file_paths.xml` | 2 | `<cache-path name="cache" path="." />` exposed the entire app cache directory via FileProvider, and staging directory cleanup/lookup helpers needed strict path confinement. | Medium | Fixed | Removed `<cache-path>`, narrowed `file_paths.xml` to staging subdirectories, and added `SafeNetworkGuard.resolveConfinedChild` / `confinedTaskTempDir` confinement checks in `DownloadQueueManager` and `DirectFileDownloadManager`. |
| Deep Link, WebView & Self-Redirect Hardening | `loadz` | 37 | Newly added App Links, external scheme intents, and WebView bridges require validation to reject dangerous URIs (`javascript:`, `file:`, `intent:`), internal SSRF payloads, external `EXTRA_OPEN_DOWNLOADS` spoofing, and self-retargeting. | High | Fixed | Added `AppLinkParser` strict validation, restricted `EXTRA_OPEN_DOWNLOADS` to `MAIN` launches, removed legacy WebView JS bridges in `BrowserWebViewFactory`, and blocked self-package or dangerous external `ACTION_VIEW` launches in `BrowserScreen`. |

### Safeguards Verified
| Area | File | How It's Protected |
|---|---|---|
| Production Release Hardening | `app/build.gradle.kts` | Enables R8 minification (`isMinifyEnabled = true`) and resource shrinking (`isShrinkResources = true`) with release ProGuard log stripping in `app/proguard-rules.pro`. |
| Binary Update Integrity | `loadz` | Requires a valid official SHA-256 checksum (`SHA2-256SUMS` or GitHub release digest), verifies binary header signatures, and auto-rolls back on health-check failure. |
| Browser Sandbox & SSL | `loadz` | Disables file/content access (`allowFileAccess = false`, `allowContentAccess = false`), blocks mixed content (`MIXED_CONTENT_NEVER_ALLOW`), isolates incognito cookies/storage, and cancels all SSL errors without override UI. |
| Query & Log Redaction | `loadz` | Redacts bearer tokens, secrets, passwords, and sensitive query parameters before persisting diagnostics or displaying failure text. |
| Direct Download Filename Safety | `loadz` | Strips directory separators, traversal segments (`..`), and unsafe characters from server-supplied `Content-Disposition` filenames. |

---

## PoC Verification

### Cloud & Device Data Backup Exposure

#### Summary
| Field | Value |
|---|---|
| Issue Type | Unprotected Application Backup Configuration |
| Impact | Medium |
| Affected File | `app/src/main/AndroidManifest.xml:14` |
| Test Scenario | Device backup agent or ADB backup invokes backup against `com.ziadev.loaders` to extract Room database (`loaders_db`), SharedPreferences, and staged downloads. |

#### How It Was Fixed
Disabled backups in `AndroidManifest.xml` (`android:allowBackup="false"`) and added explicit database, preference, file, and external storage exclusion rules in `backup_rules.xml` and `data_extraction_rules.xml`.

#### Step-by-Step Trace
| Step | What Happens in the Code | Outcome |
|---|---|---|
| 1 | Backup manager reads `<application>` attributes in `app/src/main/AndroidManifest.xml:14` | Sees `android:allowBackup="false"` |
| 2 | Even on OS-managed extraction checks (`fullBackupContent` / `dataExtractionRules`), rules files are consulted | All database, sharedpref, file, and external paths match `<exclude>` rules |
| 3 | Backup agent requests app data | **Handled Safely — Backup Denied** |

#### Conclusion
**Fix Verified** - Local databases, browsing history, and temporary download artifacts are excluded from device and cloud backups.

---

### Cleartext Network Traffic & Non-System Trust

#### Summary
| Field | Value |
|---|---|
| Issue Type | Unencrypted HTTP Fallback Configuration |
| Impact | Medium |
| Affected File | `app/src/main/res/xml/network_security_config.xml:3` |
| Test Scenario | An embedded library or link attempts an unencrypted `http://example.org/file.mp4` network request. |

#### How It Was Fixed
Configured `app/src/main/res/xml/network_security_config.xml` with `<base-config cleartextTrafficPermitted="false">` and system trust anchors only, referenced by `android:networkSecurityConfig="@xml/network_security_config"` in `AndroidManifest.xml:20`.

#### Step-by-Step Trace
| Step | What Happens in the Code | Outcome |
|---|---|---|
| 1 | Application initializes network stack reading `AndroidManifest.xml:20` | Loads `@xml/network_security_config` |
| 2 | Outbound socket attempts plaintext HTTP connection | Android Network Security framework checks `cleartextTrafficPermitted="false"` |
| 3 | Connection execution | **Handled Safely — Cleartext Traffic Rejected** |

#### Conclusion
**Fix Verified** - All app-initiated connections require HTTPS with system-trusted certificates at the platform level.

---

### SSRF & Private Network Probing via Redirects and Downloads

#### Summary
| Field | Value |
|---|---|
| Issue Type | Server-Side Request Forgery / Local Network Probing |
| Impact | High |
| Affected File | `loadz` |
| Test Scenario | Submitting `http://169.254.169.254/latest/meta-data/` or a public HTTPS URL redirecting (`302 Location`) to `http://127.0.0.1:8080/admin` or a hostname resolving to `10.0.0.1`. |

#### How It Was Fixed
Enforced `SafeNetworkGuard.isSafePublicHttpUrl` at entry points (`DirectFileDownloadManager.startDownload`, `HomeViewModel.analyzeUrl`, `BrowserWebViewClient.shouldOverrideUrlLoading`) plus `SafeNetworkGuard.publicOnlyDns` and `createUrlGuardInterceptor` on `OkHttpClient` to validate both initial URLs and post-redirect / DNS-resolved targets.

#### Step-by-Step Trace
| Step | What Happens in the Code | Outcome |
|---|---|---|
| 1 | URL enters `DirectFileDownloadManager.startDownload` (`line 89`) or `BrowserWebViewClient.shouldOverrideUrlLoading` (`line 33`) | `SafeNetworkGuard.isSafePublicHttpUrl` rejects loopback/link-local/private literals immediately |
| 2 | If a public domain redirects or resolves via DNS to a private IP | `SafeNetworkGuard.publicOnlyDns` (`SafeNetworkGuard.kt:117`) filters resolved `InetAddress` objects with `isPublicRoutableAddress` and throws `IOException` |
| 3 | Interceptor re-checks hop host in `createUrlGuardInterceptor` (`SafeNetworkGuard.kt:132`) | **Handled Safely — Private/Loopback Transfer Blocked** |

#### Conclusion
**Fix Verified** - Neither direct requests, DNS rebinding, nor HTTP redirects can reach loopback, private LAN, or link-local metadata endpoints.

---

### Component Update Origin & Redirect Spoofing

#### Summary
| Field | Value |
|---|---|
| Issue Type | Untrusted Software Update Host or Redirect |
| Impact | High |
| Affected File | `loadz` |
| Test Scenario | Update metadata or HTTP redirect points to `https://evil.example.com/yt-dlp` or `http://github.com/...`. |

#### How It Was Fixed
Configured `OfficialComponentUpdateManager.httpClient` with `SafeNetworkGuard.publicOnlyDns` and `SafeNetworkGuard.createUrlGuardInterceptor(requireHttps = true, trustedHostsOnly = true)` alongside explicit `SafeNetworkGuard.isTrustedOfficialUpdateUrl` checks before storing or downloading asset URLs.

#### Step-by-Step Trace
| Step | What Happens in the Code | Outcome |
|---|---|---|
| 1 | Candidate asset URL is evaluated in `checkYtDlpOfficialRelease` (`line 281`) and `downloadUpdate` (`line 380`) | `SafeNetworkGuard.isTrustedOfficialUpdateUrl` rejects non-HTTPS or non-GitHub hosts |
| 2 | Even across HTTP redirects during download | Network interceptor `isTrustedOfficialUpdateHttpUrl` (`SafeNetworkGuard.kt:138`) validates every hop against `TRUSTED_UPDATE_HOSTS` and `isHttps` |
| 3 | Payload verification after download | Mandatory SHA-256 checksum match & health check run before activation |

#### Conclusion
**Fix Verified** - Update binaries can only be fetched over HTTPS from trusted GitHub release hosts and must match official SHA-256 digests.

---

### Overbroad FileProvider Directory Scope & Staging Path Confinement

#### Summary
| Field | Value |
|---|---|
| Issue Type | Path Traversal & Overbroad File Sharing Scope |
| Impact | Medium |
| Affected File | `app/src/main/res/xml/file_paths.xml:2` |
| Test Scenario | Malicious task identifier or path value such as `../../shared_prefs/secret` passed into staging path resolution or cleanup. |

#### How It Was Fixed
Removed broad `<cache-path name="cache" path="." />` from `file_paths.xml`, leaving only scoped subdirectories (`downloads_temp/` and `browser_direct_downloads/`), and enforced `SafeNetworkGuard.resolveConfinedChild` and `isPathConfined` in `DirectFileDownloadManager` and `DownloadQueueManager`.

#### Step-by-Step Trace
| Step | What Happens in the Code | Outcome |
|---|---|---|
| 1 | Path segment `"../../shared_prefs/secret"` passes to `SafeNetworkGuard.resolveConfinedChild` (`SafeNetworkGuard.kt:161`) | `sanitizeSinglePathSegment` strips slashes and checks `..` containment |
| 2 | `DownloadQueueManager.confinedTaskTempDir` (`DownloadQueueManager.kt:401`) validates canonical path prefix against `filesDir/downloads_temp` | Outside paths return `null` instead of operating on files |
| 3 | `FileProvider` queries `@xml/file_paths` | **Handled Safely — Outside Cache & Internal Prefs Unreachable** |

#### Conclusion
**Fix Verified** - Staging file operations and `FileProvider` URI resolution are strictly confined to dedicated download subdirectories.

---

### Unsafe Deep Links, WebView Interfaces & Self-Redirect Handling

#### Summary
| Field | Value |
|---|---|
| Issue Type | Unsafe Deep Link / Intent Spoofing / Legacy WebView Bridge |
| Impact | High |
| Affected File | `loadz` |
| Test Scenario | External app sends `loaders://open?url=javascript:alert(1)`, `loaders://open?url=http://127.0.0.1:8080/admin`, spoofed `ACTION_VIEW` with `EXTRA_OPEN_DOWNLOADS=true`, or web page links back to an internal intent targeting `com.ziadev.loaders`. |

#### How It Was Fixed
Added `AppLinkParser` to validate App Link and custom scheme URIs (including nested `url` parameters), restricted `EXTRA_OPEN_DOWNLOADS` handling in `MainActivity.consumeIncomingIntent` to `ACTION_MAIN`/null actions, removed legacy WebView JavaScript interfaces in `BrowserWebViewFactory`, and checked resolved package identity in `BrowserScreen` before launching external apps.

#### Step-by-Step Trace
| Step | What Happens in the Code | Outcome |
|---|---|---|
| 1 | Incoming `ACTION_VIEW` or `ACTION_SEND` enters `MainActivity.consumeIncomingIntent` (`MainActivity.kt:205`) | Routed through `AppLinkParser.parseIncomingIntent` (`AppLinkParser.kt:19`) |
| 2 | `parseAppLinkUri` checks top-level scheme and nested `url` query param via `isBlockedDangerousScheme` and `isSafePublicHttpUrl` (`AppLinkParser.kt:50`) | Rejects `javascript:`, `intent:`, and `127.0.0.1` URLs by returning `null`; ignores `EXTRA_OPEN_DOWNLOADS` on external intents |
| 3 | External scheme confirmation in `BrowserScreen.kt:480` checks `targetPackage == context.packageName` | **Handled Safely — Blocks Self-Targeting & Unsafe Intents** |

#### Conclusion
**Fix Verified** - External intents, App Links, and WebView bridges reject unsafe schemes, local SSRF parameters, and self-retargeting attacks.

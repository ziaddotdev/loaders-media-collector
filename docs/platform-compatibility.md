# LOADERS Platform Compatibility & Verification Matrix

- **App version:** `2.3.17` (`versionCode = 56`)
- **Engine stack:** `youtubedl-android 0.18.1` + `yt-dlp` (runtime-updatable via SHA-256 verified official GitHub releases) + bundled `FFmpeg 0.18.1-ffmpeg` (a GPL build) + `ffprobe` + `QuickJS 0.18.1-quickjs` + `yt-dlp-ejs`
- **Architecture principle:** No hardcoded domain allowlists. Any valid `http://` or `https://` URL is passed directly to `yt-dlp` to extract real metadata and formats, with explicit localized mapping for unsupported URLs, private/age-restricted/auth-required items, expired stream URLs, and missing video formats. A page opened in the in-app browser takes the same path when it is handed to the extractor.

> **Verification Honesty Note:**
> Automated JVM/Robolectric tests verify URL extraction/validation, `FormatSelectionRules` (including muted single-stream and dual-track merge selection), error code mapping, `FfmpegMediaMerger` track inspection, update SHA-256 enforcement/rollback, and the browser's URL policy, tab, history and bookmark rules. Live network extraction and playback against external platform servers require **manual real-device verification** (this build environment has no emulator/ADB hardware access).

---

## Priority Platforms Matrix (11 Platforms)

| # | Platform | Supported URL & Short-Link Forms | Automated JVM/Unit Status | Live Device Verification Status | Known Notes & Limitations |
|---|----------|----------------------------------|-----------------------------|----------------------------------|---------------------------|
| 1 | **TikTok** | `tiktok.com/@user/video/...`, `vm.tiktok.com/...`, `vt.tiktok.com/...` | Verified (URL + format rules + error map) | Device verified (30 Dec 2026) | Private or region-locked posts return `PRIVATE_OR_RESTRICTED`. Watermark-free streams depend on live extractor response. |
| 2 | **Pinterest** | `pinterest.com/pin/...`, `pin.it/...` | Verified (URL + single-stream muted MP4 rule) | Engine verified (26 Dec 2026) | Image-only pins with no video track return `NO_SUITABLE_FORMAT`; silent video pins pass verification without requiring audio track. |
| 3 | **Instagram** | `instagram.com/reel/...`, `instagram.com/p/...`, `instagram.com/tv/...` | Verified (URL + muted reel fix + error map) | Pending real-device run | Public posts/reels only; stories/private accounts requiring login map to `PRIVATE_OR_RESTRICTED`. |
| 4 | **Facebook** | `facebook.com/.../videos/...`, `facebook.com/reel/...`, `fb.watch/...` | Verified (URL + HD/SD mux & merge rules) | Engine verified (30 Dec 2026) | HD feeds often split video + audio and require FFmpeg merge (`FfmpegMediaMerger`); private groups require login and are rejected cleanly. |
| 5 | **YouTube** | `youtube.com/watch?v=...`, `youtube.com/shorts/...`, `youtu.be/...` | Verified (URL + 1080p+audio merge + bot/age error map) | Engine verified (30 Dec 2026) | High-resolution formats (`1080p+`) merge via `FfmpegMediaMerger` with MKV fallback; JS challenges use bundled QuickJS/EJS + updatable `yt-dlp`. |
| 6 | **X (Twitter)** | `x.com/.../status/...`, `twitter.com/.../status/...`, `t.co/...` | Verified (URL + single/HLS stream rules) | Engine verified (30 Dec 2026) | Text-only/image-only posts map to `NO_SUITABLE_FORMAT`; protected/NSFW logged-in posts map cleanly without crashes. |
| 7 | **Reddit** | `reddit.com/r/.../comments/...`, `v.redd.it/...` | Verified (URL + separated video/audio merge rule) | Device verified (30 Dec 2026) | `v.redd.it` commonly serves separate DASH video + audio tracks and silent GIF-style MP4s; fixed `FormatSelectionRules` handles both. |
| 8 | **Vimeo** | `vimeo.com/<id>`, `player.vimeo.com/video/...` | Verified (URL + container/preset rules) | Device verified (30 Dec 2026) | Publicly shared clips extract directly; password-protected/private embeds map cleanly to restricted error. |
| 9 | **Twitch** | `twitch.tv/videos/...`, `clips.twitch.tv/...` | Verified (URL + format rules) | Pending real-device run | VODs and clips are supported; live streams with non-finite streams or subscriber-only VODs report appropriate failure states. |
| 10 | **Telegram** | `t.me/<channel>/<post_id>` | Verified (URL + MP4 extraction rules) | Pending real-device run | Public channel media posts work when web preview exposes video; private channels/invite-only groups cannot be accessed without auth. |
| 11 | **Dailymotion** | `dailymotion.com/video/...`, `dai.ly/...` | Verified (URL + HLS/MP4 rules) | Pending real-device run | Geo-blocked or private videos surface localized error details. |

---

## Not supported: Snapchat

Snapchat is out of the matrix above. The engine's `SnapchatSpotlight` extractor still reads the
page format Snapchat used before it moved to the Next.js app router, so extraction fails before any
media is found.

- Reproduced on 30 December 2026 with the bundled engine (`yt-dlp 2025.11.12`, inside
  `youtubedl-android 0.18.1`) and with the newest release (`yt-dlp 2026.10.21`). Both stop at the
  webpage request with `HTTP Error 403 Forbidden`, for `snapchat.com/spotlight/...`,
  `snapchat.com/@user` and `t.snapchat.com/...` (the short link is not recognised as Snapchat at
  all and goes to the generic extractor).
- Upstream: yt-dlp issues
  [#18052](https://github.com/yt-dlp/yt-dlp/issues/18052) and
  [#18233](https://github.com/yt-dlp/yt-dlp/issues/18233); the fix in
  [PR #18266](https://github.com/yt-dlp/yt-dlp/pull/18266) is open and unmerged.
- The app has no Snapchat-specific code. The only automated coverage is that a Snapchat URL is
  accepted as a valid `http(s)` link.
- What a user sees today: a generic extraction failure, because a bare `403` maps to
  `EXTRACT_FAILED` by design.

---

## Verification log

What has actually been seen working, with the date and who saw it. "Engine" means extraction was
run against the live site with yt-dlp itself; it is not a full download on a phone. A platform
moves to "Device" only after a real link was downloaded on a phone with a published build.

| Platform | Verified on | Date | Result |
| --- | --- | --- | --- |
| TikTok | Device (user, 2.3.x) | 30 Dec 2026 | Works |
| Vimeo | Device (user, 2.3.x) | 30 Dec 2026 | Works |
| Reddit | Device (user, 2.3.x) | 30 Dec 2026 | Works |
| YouTube | Engine | 30 Dec 2026 | Extraction returns real metadata and formats |
| Facebook | Engine | 30 Dec 2026 | Extraction returns real metadata and formats |
| X | Engine | 30 Dec 2026 | Extraction returns real metadata and formats |
| Pinterest | Engine (public Pins, `yt-dlp 2025.11.12`) | 26 Dec 2026 | Real formats listed; full file with video and audio downloaded |
| Snapchat | Engine, both versions | 30 Dec 2026 | Broken: `HTTP 403`, extractor reads the pre-Next.js page |
| Instagram | — | — | Not verified |
| Twitch | — | — | Not verified |
| Telegram | — | — | Not verified |
| Dailymotion | — | — | Not verified |

Two notes from the same round, so nobody reads a desktop failure as a device failure:

- `vimeo.com/<id>` refuses an anonymous client ("The web client only works when logged-in"), while
  `player.vimeo.com/video/<id>` extracts the same video with no cookies at all. Both were checked on
  the bundled and the newest engine.
- TikTok, Vimeo and Reddit fail from a datacenter IP without cookies and work on a phone, where the
  app supplies the in-app browser's cookies. A server-side check of those three proves nothing.

---

## General Video Sites & Media URLs
- Any other valid `http://` or `https://` page or direct media link supported by `yt-dlp` (e.g., Archive.org, Wikimedia Commons, PeerTube, generic HTML5 video embeds) is forwarded cleanly without a hardcoded domain whitelist.
- Post-download output verification (`FfmpegMediaMerger.inspect` + `DownloadQueueManager`) confirms valid playable container headers and dimensions/duration while avoiding false failures on legitimate muted/silent clips (`FormatKind.VIDEO_WITH_AUDIO`).

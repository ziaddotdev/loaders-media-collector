# Platform support

The engine is yt-dlp, so the list of sites that work is the list yt-dlp supports, and it changes as yt-dlp changes. Nothing in the app hardcodes a domain allowlist: any valid `http` or `https` URL is passed to yt-dlp, which decides whether it can extract it.

On top of that generic path, URL handling, format selection and error mapping are tuned and unit tested for the eleven platforms below. Where a platform needs something the generic path gets wrong, it has its own provider. A page opened in the in-app browser goes through the same path when it is handed to the extractor, so the limits below apply there too.

## How to read the status column

- **Unit tested**: the URL forms, format rules and error mapping for that platform are covered by automated tests in `app/src/test`.
- **Device verified**: a real link was extracted and downloaded on a phone with that build.

A platform can be unit tested without being device verified. Live extraction depends on the site, the region and the account state, so it is verified by hand, not in CI. The table records what has actually been done.

| Platform | URL forms | Status | Notes and limits |
| --- | --- | --- | --- |
| TikTok | `tiktok.com/@user/video/...`, `vm.tiktok.com/...`, `vt.tiktok.com/...` | Unit tested · device verified 30 Dec 2026 | Private and region-locked posts are reported as private or restricted. Whether a watermark-free stream is available depends on what the extractor returns for that post |
| Pinterest | `pinterest.com/pin/...`, `pin.it/...` | Unit tested · engine verified 26 Dec 2026 | Has its own provider, because a pin can resolve to an image, a muted video, or a redirect to another host. Image-only pins report no suitable format; silent video pins are accepted as video without audio |
| Instagram | `instagram.com/reel/...`, `instagram.com/p/...`, `instagram.com/tv/...` | Unit tested | Public posts and reels only. Stories and private accounts need a login the app does not provide, and are reported as restricted |
| Facebook | `facebook.com/.../videos/...`, `facebook.com/reel/...`, `fb.watch/...` | Unit tested · engine verified 30 Dec 2026 | HD feeds usually arrive as separate video and audio tracks and go through the FFmpeg merge. Private groups are reported as restricted |
| YouTube | `youtube.com/watch?v=...`, `youtube.com/shorts/...`, `youtu.be/...` | Unit tested · engine verified 30 Dec 2026 | High resolutions merge video and audio. Signature challenges are solved with the bundled QuickJS runtime and the yt-dlp challenge components. Age-restricted and bot-checked requests surface as an error that suggests checking for updates |
| X | `x.com/.../status/...`, `twitter.com/.../status/...`, `t.co/...` | Unit tested · engine verified 30 Dec 2026 | Text-only and image-only posts report no suitable format. Protected posts are reported as restricted |
| Reddit | `reddit.com/r/.../comments/...`, `v.redd.it/...` | Unit tested · device verified 30 Dec 2026 | `v.redd.it` often serves separate DASH video and audio, and sometimes a silent MP4. Both cases are handled by the format rules |
| Vimeo | `vimeo.com/<id>`, `player.vimeo.com/video/...` | Unit tested · device verified 30 Dec 2026 | Public clips extract directly. Password-protected and private embeds are reported as restricted |
| Twitch | `twitch.tv/videos/...`, `clips.twitch.tv/...` | Unit tested | VODs and clips. Live streams are not a download target; subscriber-only VODs report a failure rather than a broken file |
| Telegram | `t.me/<channel>/<post_id>` | Unit tested | Public channel posts where the web preview exposes the video. Invite-only and private channels cannot be read without an account |
| Dailymotion | `dailymotion.com/video/...`, `dai.ly/...` | Unit tested | Geo-blocked and private videos surface the reason |

## Not supported: Snapchat

Snapchat links do not work, and nothing in the app can make them work right now. The engine's
`SnapchatSpotlight` extractor still reads the page format Snapchat used before it moved to the
Next.js app router, so extraction fails before any media is found. It fails the same way on the
bundled engine and on the newest yt-dlp: both stop at the webpage request with `HTTP Error 403`
(checked on 30 December 2026 against `snapchat.com/spotlight/...`, `snapchat.com/@user` and
`t.snapchat.com/...`).

Upstream this is tracked in yt-dlp issues
[#18052](https://github.com/yt-dlp/yt-dlp/issues/18052) and
[#18233](https://github.com/yt-dlp/yt-dlp/issues/18233), and the fix in
[PR #18266](https://github.com/yt-dlp/yt-dlp/pull/18266) is still open and unmerged. If it lands,
the next engine update in Settings should pick it up with no app change, and Snapchat can come back
to the table above. Until then a Snapchat link fails as a generic extraction error.

## Verified on a device

The table above says what the app is built to handle, not what has been seen working on a phone.
`docs/platform-compatibility.md` carries the verification log with dates: which platforms were
confirmed on a real device, which only on the engine, and which are still untested.

## Everything else

Any other page or direct media link yt-dlp can handle works through the generic provider: archive sites, Wikimedia Commons, PeerTube, plain HTML5 video embeds, and so on. If a site works in yt-dlp on a desktop, it is worth trying here.

## When a link fails

The app maps failures to a small set of messages instead of showing an engine trace: private or restricted content, no suitable format, expired media URL, rate limited, insufficient storage, network lost, merge failed, verification failed, resume not supported. If a site changed how it serves media, the usual fix is an engine update in Settings, because yt-dlp ships extractor fixes far more often than this app ships releases.

# Privacy

LOADERS works on the device. There is no account, no sign-in, no server belonging to the app, no analytics and no crash reporting. Nothing you paste, download or search is sent anywhere except the site you asked for.

## What the app stores, and where

- Settings in app-private storage through DataStore: theme, language, save folder, default quality, container and audio format, concurrency, Wi-Fi-only switches, notification preference, and the browser's search engine, home page, JavaScript, cookie, Safe Browsing and external-link settings.
- Download tasks, the library index, browser history and bookmarks, and the engine update history in a local Room database, also app-private.
- The WebView's own cache and cookies, in app-private storage. A private tab uses a separate WebView profile, and its history and cookies are cleared when that tab goes away.
- The diagnostics log, which records engine events such as "runtime ready", extraction timings and error codes. It stays on the device, is never uploaded, and has a clear button in Settings.
- Downloaded files, either in app storage until you save them, or in the folder you chose.

Uninstalling the app removes everything in app-private storage. Files you already saved to `Downloads`, the gallery or a folder you picked are yours and stay until you delete them.

## Network requests the app makes

1. The link you paste, the page you open in the in-app browser, the files you download from it, and the media behind them. These requests go from your device to that site, the same as a browser would.
2. Official release endpoints for engine updates: the GitHub release API and release downloads for yt-dlp. Only the version check happens in the background; a download only happens when an update exists and you accept it.
3. The search engine you pick in the browser, when you search from the address bar instead of typing an address.

Nothing else. There is no telemetry endpoint to send anything to.

## Permissions, and why each one exists

| Permission | Why |
| --- | --- |
| `INTERNET` | Read the link, download the media, check for engine updates |
| `ACCESS_NETWORK_STATE` | Detect whether you are on Wi-Fi or mobile data, for the Wi-Fi-only settings, and notice when the connection drops |
| `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_DATA_SYNC` | Keep a download running while the app is in the background, with a notification you can see and control. Android requires the service type to be declared |
| `POST_NOTIFICATIONS` | Show download progress and the pause and cancel controls. Asked for at runtime, and the app works without it |
| `RECEIVE_BOOT_COMPLETED` | Restore the download queue after a restart, when there is unfinished work |

The in-app browser adds no permission of its own: it reaches the network with the same `INTERNET` access the downloads use.

The app asks for no storage permission: files are written through MediaStore or the system folder picker, which do not need one. It does not request location, contacts, camera, microphone or the advertising identifier.

## Clipboard

On the home screen the app can check the clipboard for a link and offer to paste it. That check happens on the device, and a clipboard link is only ever used if you tap paste.

## Your responsibility

Whether a particular download is allowed depends on the law where you are and on the terms of the site you are using. The app does not bypass DRM, paywalls or access controls, and it cannot read private or login-only content.

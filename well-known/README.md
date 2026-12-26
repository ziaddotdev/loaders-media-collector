# assetlinks.json

This is the file Android fetches to confirm that LOADERS may open links on its own site.

It is already served at:

```
https://loaders.ziad.devs.li/.well-known/assetlinks.json
```

(checked: HTTP 200, `application/json`, fingerprint matching the release certificate below)

Keep this copy in the repo so the fingerprint that ships with the app and the one published on
the site can be compared at a glance.

Notes:

- The fingerprint is the SHA-256 of the **release signing certificate** — the same value the
  release workflow verifies before it publishes an APK. If the app is ever signed with a different
  key (for example Play App Signing), both this file and the one on the site must be updated.
- The site is served by GitHub Pages, so the file on the site comes from that Pages repository's
  `.well-known/assetlinks.json`. Editing it here does not change the live site.
- `ziadev.com` and `loaders.ziadev.com` are not claimed by the app: they are not Ziad's domains.

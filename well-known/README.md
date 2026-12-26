# assetlinks.json

This is the file Android fetches to confirm that LOADERS may open links on **ziadev.com**.

To make app links work, upload this exact file so it is served at:

```
https://ziadev.com/.well-known/assetlinks.json
```

with `Content-Type: application/json` and no redirect to another host.

Notes:

- The site is on Hostinger/WordPress. Create a folder named `.well-known` in `public_html`
  (the leading dot matters) and put `assetlinks.json` inside it. A real file is served even
  though WordPress does not know the path; a missing file returns the theme's 404 page.
- The fingerprint is the SHA-256 of the release signing certificate, the same one the release
  workflow checks before it publishes. If the app is ever signed with a different key (for
  example with Play App Signing), this file has to be updated with the new fingerprint.
- `loaders.ziadev.com` is not in the manifest because it has no DNS record. If that subdomain is
  created later, it needs the same file at `https://loaders.ziadev.com/.well-known/assetlinks.json`
  before it can be added back.

# Contributing

Bug reports and pull requests are welcome. This is a small project maintained by one person, so a clear report is worth more than a big patch.

## Reporting a bug

Open an issue and include:

- what you did, step by step, and what you expected
- what happened instead, including the error text the app showed
- the app version, the Android version, the device model and the ABI (Settings shows the engine information)
- if a link failed, the site it came from. Do not paste private or login-only URLs
- the diagnostics log from Settings, if the problem is about extraction, merging or an update

If a site broke, say which one and what the failure said. Often the fix is an engine update rather than a code change, and knowing that saves a round trip.

## Reporting a security problem

Do not open a public issue. Use the Security tab on this repository to open a private advisory. See [SECURITY.md](SECURITY.md).

## Pull requests

- Keep a change to one subject. A bug fix and a refactor in the same pull request are hard to review.
- Match the existing style. Kotlin, four-space indent, no wildcard imports, Compose functions named in the same shape as the ones already there.
- Add or update a unit test when the change touches format selection, error mapping, URL routing or the update path. Those are the parts with tests, and they exist because they have broken before.
- Run `./gradlew :app:testDebugUnitTest` before you open the pull request.
- Describe what changed and why. If it fixes an issue, link it.

Nothing needs to be signed off, and there is no CLA.

## Licence of contributions

By opening a pull request you agree that your contribution is licensed under the GNU General Public License v3, the same licence as the project. See [LICENSE](LICENSE).

## What the project will not take

- Code that gets around DRM, paywalls or access controls
- Bundled copies of media, or anything that ships other people's content
- A dependency that cannot be credited in [NOTICE.md](NOTICE.md) with a licence that is compatible with GPL-3.0

# Releasing

A release is a signed APK on GitHub. The app's updater finds it there and offers it to everyone who has
Zenith.

## Before you release

- Run the tests: `./gradlew :sky:test testDebugUnitTest`.
- Build a release (`./gradlew assembleRelease`) and use it on your own phone for a day. Debug builds
  can hide problems, because releases are optimised.
- Try updating: install it over the version you have, and check that your settings are still there.
- If you changed a screen, look at the pictures on the `screenshots` branch.

## Making a release

1. Add a section for the new version at the top of `CHANGELOG.md`: `## 1.7.0`, then what's different, in
   words that make sense to someone who only uses the app. The updater shows it to them.
2. In `app/build.gradle.kts`, raise `versionCode` by one and set `versionName`. The code is for Android
   and has to go up every time. The name is for people: the last number for fixes, the middle one for
   new things.
3. Commit and push to `main`.
4. Publish it, in one of the two ways below.

**From your computer.** Set the signing variables ([below](#signing)) and run `tools/drop-release.sh`. It
builds the signed APK and pushes it to the `apk-drop` branch. The **Publish APK** workflow there makes
the release: the tag `v<version>`, the changelog section, the APK, its SHA-256 and the line-number map
for [crash reports](Fixing-problems.md#reading-a-bug-report). Then it rebuilds the website. The script
is written for Linux and macOS; on Windows, use Git Bash.

**On GitHub.** If the signing key is in the repository's secrets, the **Release** workflow does all of it
whenever `versionName` changes on `main`. Without the secrets it does nothing.

A version that already has a release is never published twice.

Then check it: open the [releases page](https://github.com/lionblaze55/zenith/releases), then
   **Settings › App updates › Check for updates now** in Zenith.

## The built-in updater

`update/AppUpdater.kt` checks `api.github.com/repos/lionblaze55/zenith/releases/latest` and offers
the first `.apk` on it. For that to keep working:

- tag releases `v<versionName>`, like `v1.1.0`;
- attach exactly one APK, signed with the same key as before (other files don't matter);
- the release text becomes the popup's notes (the `**Install:**` footer is dropped).

It checks when the app opens (at most every 6 hours) if Settings › App updates › Check when the
app opens is on, and whenever you tap Check for updates now. This is the only time Zenith uses
the internet. Downloads go to the app's cache and are handed to Android's installer.

## Signing

Every release must be signed with the same key, or Android refuses to install it as an update. **If the
key is lost, nobody who has Zenith can ever update it.** Keep the key file and its passwords in two
places that won't be lost together, and never commit them.

To sign on your computer, set these before building:

```
export ZENITH_KEYSTORE=/path/to/zenith.keystore
export ZENITH_KEYSTORE_PASSWORD=...
export ZENITH_KEY_ALIAS=...
export ZENITH_KEY_PASSWORD=...
```

Without them, release builds are signed with your computer's debug key. They work, but can't update the
real Zenith.

To let GitHub sign, go to **Settings › Secrets and variables › Actions** in the repository and add
`ZENITH_KEYSTORE_BASE64` (the file as text: `base64 -w0 zenith.keystore`) and the same
`ZENITH_KEYSTORE_PASSWORD`, `ZENITH_KEY_ALIAS` and `ZENITH_KEY_PASSWORD`.

To check who signed an APK, use `apksigner` from the Android SDK's `build-tools`:

```
apksigner verify --print-certs Zenith-1.7.0.apk
```

## The website

`site/build.py` builds the site. The **Website** workflow runs it whenever `site/`, `docs/`, the changelog
or the README change, and after each release, and publishes the result to the `gh-pages` branch, which
GitHub Pages serves.

- Landing page: `site/pages/index.html`; shared header and footer: `site/template.html`.
- Styles: `site/assets/style.css`. Screenshots: `site/assets/shots/`. The big sky picture at the
  top of the landing page is `site/assets/hero.jpg`, rendered by `./gradlew :sky:test -Psky`.
- Wiki pages are the files in `docs/`. Their order and headings in the sidebar are in `site/wiki.py`; add
  new pages there.

Preview locally:

```
pip install markdown
python site/build.py
python -m http.server -d _site
```

To refresh the screenshots, take the PNGs from the `screenshots` branch and save them into
`site/assets/shots/` as WebP (`cwebp -q 85 in.png -o out.webp`).

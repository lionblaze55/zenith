# Releasing

Releases work the same way as Vigil's and Aquilo's: built from a commit, published on GitHub, picked up by
the app's built-in updater.

## Making a release

1. Add a section for the new version at the top of `CHANGELOG.md` (`## 1.1.0`, then the notes).
2. Bump `versionCode` and `versionName` in `app/build.gradle.kts` and push to `main`.
3. Publish it, in one of two ways:

**From a signed build on your computer.** Run `tools/drop-release.sh`. It builds the signed
release APK and force-pushes it to the `apk-drop` branch together with its version and the
`main` commit it was built from. The **Publish APK** workflow on that branch
(`.github/workflows/publish-apk.yml`, copied there by the script) creates the tag `v<version>` and a GitHub
release with that version's changelog section, the APK and its SHA-256, then rebuilds the website.

**Fully on GitHub.** If the signing key is in the repository secrets (below), the **Release**
workflow does all of it whenever `versionName` changes on `main`. Without the secrets it skips
quietly.

A version that already has a release is never published twice.

## The built-in updater

`update/AppUpdater.kt` checks `api.github.com/repos/lionblaze55/zenith/releases/latest` and offers
the first `.apk` on it. For that to keep working:

- tag releases `v<versionName>`, like `v1.1.0`;
- attach exactly one APK, signed with the same key as before;
- the release text becomes the popup's notes (the `**Install:**` footer is dropped).

It checks when the app opens (at most every 6 hours) if Settings › App updates › Check when the
app opens is on, and whenever you tap Check for updates now. This is the only time Zenith uses
the internet. Downloads go to the app's cache and
are handed to Android's installer through the FileProvider.

## Signing

Every release must be signed with the same key, or Android refuses to install it as an update.
Keep a backup of the keystore.

| Secret / variable | What it is |
|---|---|
| `ZENITH_KEYSTORE_BASE64` (secret) | The keystore, base64-encoded |
| `ZENITH_KEYSTORE_PASSWORD` | Keystore password |
| `ZENITH_KEY_ALIAS` | Key alias |
| `ZENITH_KEY_PASSWORD` | Key password |

Locally, `./gradlew assembleRelease` reads the same names from environment variables, with
`ZENITH_KEYSTORE` as the path to the file. Without them, release builds use the debug key.

## The website

`site/build.py` builds the site and the **Website** workflow publishes it to the `gh-pages` branch, which GitHub Pages serves,
whenever `site/`, `docs/`, `CHANGELOG.md` or `README.md` change, and after each release.

- Landing page: `site/pages/index.html`; shared header and footer: `site/template.html`.
- Styles: `site/assets/style.css`. Screenshots: `site/assets/shots/`. The big sky picture at the
  top of the landing page is `site/assets/hero.jpg`, rendered by `./gradlew :sky:test -Psky`.
- Wiki pages are the files in `docs/`; add new ones to the `WIKI` list in `site/build.py`.

Preview locally:

```
pip install markdown
python site/build.py
python -m http.server -d _site
```

To refresh the screenshots, take the PNGs from the `screenshots` branch and save them into
`site/assets/shots/` as WebP (`cwebp -q 85 in.png -o out.webp`).

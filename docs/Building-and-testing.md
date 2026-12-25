# Building and testing

You need JDK 17 or newer and the Android SDK (`local.properties` with `sdk.dir`, or
`ANDROID_HOME`).

```
./gradlew assembleDebug          # app/build/outputs/apk/debug/app-debug.apk
./gradlew :sky:test              # astronomy, catalog, search and renderer tests
./gradlew testDebugUnitTest      # camera motion, time and saved settings
./gradlew assembleRelease        # signed if the ZENITH_KEYSTORE variables are set (see Releasing)
```

Library versions are in `gradle/libs.versions.toml` (see [Keeping up to date](Keeping-up-to-date.md)).
The Build workflow also fails if a line of Kotlin is over 140 characters, so diffs stay readable.

## Astronomy tests

`sky/src/test/.../AstroTest.kt` checks:

- the Moon, sidereal time and precession against worked examples in Meeus;
- positions, altitudes and magnitudes of the Sun, Moon and all planets for three places and five
  dates against PyEphem;
- rising, transit and setting, twilight and Moon phases against PyEphem.

The PyEphem numbers are in `sky/src/test/resources/ephem.txt`. To regenerate them:

```
pip install ephem
python tools/test/make_fixtures.py
```

`ObjectsTest.kt` checks the catalog loads, search finds things by name, designation and catalog
number, and the Tonight report makes sense.

## Renderer and camera tests

`RendererTest.kt` runs the renderer with a pretend GPU (`RecordingGl.kt`) that remembers each draw
call. It needs no graphics support. It checks that the ground covers the sky in every direction,
that no pass depends on blending left over from the one before, and that a picture that can't be
read is left out instead of stopping the sky. It also checks that every star and constellation name
can be shown at any screen sharpness and label size.

`app/src/test/` has `SkyCameraTest.kt` (flights land on their target and never jump, pinching keeps
what's under your fingers in place, flings stop), `SkyClockTest.kt`, and `SettingsTest.kt` (settings saved by older versions still load).

## Sky renders

```
./gradlew :sky:test -Psky
```

This runs the real renderer on your computer through Mesa's OpenGL ES (software rendering, no
display needed: on Debian or Ubuntu, `apt install libegl1 libgles2 libegl-mesa0`). It writes:

- `sky/build/screens/sky-*.png`: phone-sized views (Orion, the Milky Way, twilight, the Moon,
  Saturn, Jupiter, Mars, daytime, night vision) for checking the look after changing shaders;
- `app/src/screens/resources/scene-*.png` and `.json`: stills used behind the app screenshots.

## App screenshots

```
./gradlew testDebugUnitTest -Pscreens --tests '*ScreenshotTest*'
```

Robolectric draws each screen (sky, object cards, time, layers, search, Tonight, settings) over
the matching still and saves it in `app/build/screens/`. Robolectric's native graphics are a
large download from Maven Central, so the **Screenshots** workflow on GitHub runs this and
publishes the pictures to the `screenshots` branch.

## Continuous integration

| Workflow | When | What |
|---|---|---|
| Build | every push to `main` and every pull request | builds the debug APK and runs all tests |
| Screenshots | changes to the app | renders the screens to the `screenshots` branch |
| Release | `versionName` changes on `main` | builds, signs and publishes a release, if the signing secrets are set |
| Publish APK | push to `apk-drop` | publishes a release from an APK signed elsewhere |
| Website | changes to `site/`, `docs/`, the changelog or README, and after releases | builds and publishes this site |

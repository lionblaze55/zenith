# Building and testing

Android Studio's **Run** button is all you need day to day (see [Setting up](Setting-up.md)). This page is
about the commands, what the tests cover, and what GitHub does after a push.

## Commands

Type these in the Terminal in Android Studio. On Windows, leave out the `./`.

| Command | What it does |
|---|---|
| `./gradlew assembleDebug` | builds `app/build/outputs/apk/debug/app-debug.apk` |
| `./gradlew installDebug` | builds it and puts it on the phone that's plugged in |
| `./gradlew :sky:test` | tests positions, the catalog, search and the renderer |
| `./gradlew testDebugUnitTest` | tests camera motion, time and saved settings |
| `./gradlew assembleRelease` | builds a release, signed if the `ZENITH_KEYSTORE` variables are set (see [Releasing](Releasing.md)) |
| `python tools/docs.py` | checks this wiki against the code |

To run one test: `./gradlew :sky:test --tests "*Perseids*"`, or press the green arrow beside it in Android
Studio.

Outside Android Studio you need JDK 17 or newer and the Android SDK, with its folder in
`local.properties` (`sdk.dir=...`) or in `ANDROID_HOME`. Library versions are in
`gradle/libs.versions.toml` (see [Keeping up to date](Keeping-up-to-date.md)).

## Astronomy tests

`AstroTest.kt` checks:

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

## Lesson tests

`LessonsTest.kt` plays every lesson to the end from ten places between Tromsø and Ushuaia, on four dates
each: it taps, slides and answers as you would, and gets things wrong first. It checks that what you have
to find is up and on screen, and that the words fit on the card. It also prints all of them, which is a
quick way to read them through.

`LessonFlowTest.kt` does the same on the app's real screen, with the real buttons. It's one of the
[screen tests](#app-screenshots).

## Renderer and camera tests

`RendererTest.kt` runs the renderer with a pretend GPU (`RecordingGl.kt`) that remembers each draw call,
so it needs no graphics support. It checks that:

- the ground covers the sky in every direction;
- no pass depends on blending left over from the one before;
- every uniform has the same name in Kotlin and in the shader, and gets a value;
- a lesson can hide every name;
- a picture that can't be read is left out instead of stopping the sky;
- every star and constellation name can be shown, at any screen sharpness and label size.

In `app/src/test/`:

- `SkyCameraTest.kt`: flights land on their target and never jump, pinching keeps what's under your
  fingers in place, flings stop;
- `SkyClockTest.kt`: time runs, stops and jumps as it should;
- `SettingsTest.kt`: settings saved by older versions still load;
- `TonightPageTest.kt`: the line on the Tonight page shows the hours the Moon is up.

## The wiki check

`tools/docs.py` compares these pages with the code. It fails if a page mentions a file, class or function
that's gone, if a link leads nowhere, or if one of the examples in
[How to change things](How-to-change-things.md) no longer fits. Run it after renaming or removing
something, and fix the pages it lists.

## Sky renders

```
./gradlew :sky:test -Psky
```

This runs the real renderer on your computer through Mesa's OpenGL ES, without a phone or a display. It
needs Linux (Ubuntu in WSL will do on Windows) and
`sudo apt install libegl1 libgles2 libegl-mesa0 libgl1-mesa-dri`. It checks that Saturn's rings pass in
front of it on the right side, and writes:

- `sky/build/screens/sky-*.png`: phone-sized views (Orion, the Milky Way, twilight, the Moon,
  Saturn, Jupiter, Mars, daytime, night vision) for checking the look after changing shaders;
- `app/src/screens/resources/scene-*.png` and `.json`: stills used behind the app screenshots.

## App screenshots

```
./gradlew testDebugUnitTest -Pscreens
```

Robolectric draws each screen (sky, object cards, time, layers, search, Tonight, lessons, settings)
over the matching still and saves it in `app/build/screens/`. It also plays the lessons on the real screen. It's a large download the first time, so
usually it's easier to let the **Screenshots** workflow on GitHub do it. Look at the pictures on the
`screenshots` branch after changing a screen.

To add a screen, add a line to `ScreenshotTest.kt` like the ones at the bottom.

## What GitHub does

These run by themselves. Their files are in `.github/workflows/`, and their results under **Actions** on
GitHub.

| Workflow | When | What |
|---|---|---|
| Build | every push to `main` and every pull request | builds the debug APK, runs all tests, checks the wiki and that no line is over 140 characters |
| Screenshots | changes to the app | renders the screens to the `screenshots` branch |
| Release | `versionName` changes on `main` | builds, signs and publishes a release, if the signing secrets are set |
| Publish APK | push to `apk-drop` | publishes a release from an APK signed elsewhere |
| Website | changes to `site/`, `docs/`, the changelog or README, and after releases | builds and publishes this site |

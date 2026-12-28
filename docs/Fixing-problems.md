# Fixing problems

What to check when something goes wrong while you're working on Zenith, and how to read a report from
someone else. For problems with using the app, see [Troubleshooting](Troubleshooting.md).

## How to go about it

1. **Make it happen again**, the same way every time. If you can't, you won't know when it's fixed.
2. **Find out when it started.** If an older version was fine, git can find the commit that broke it
   (see [below](#finding-the-change-that-broke-it)). That's nearly always quicker than guessing.
3. **Look at what the code really does**, rather than thinking about what it should do. Print things.
   `Log.d("Zenith", "fov $fov")` in `app/` and `println` anywhere show up in Logcat (at the bottom of
   Android Studio, with the phone plugged in). Type `package:mine` in its filter.
4. **Change one thing at a time**, and undo it if it didn't help.
5. **Add a test** that fails before the fix and passes after, if you can. Then it stays fixed.

Android Studio's debugger works too: click beside a line number to set a breakpoint and press the
green bug instead of Run.

## It won't build

| Message | What to do |
|---|---|
| *SDK location not found* | Open the project in Android Studio once. It writes `local.properties`. |
| *Failed to find target* or *requires compileSdk* | **Tools › SDK Manager**, and install the version it names. |
| *Unresolved reference* | A name that's misspelled or not imported. Alt+Enter on it adds the import. |
| *'when' expression must be exhaustive* | You've added a kind of something. Add the missing case. |
| *Could not resolve* or *Could not GET* | No internet, or a server is down. Try later; `--offline` works with what's downloaded already. |
| It worked yesterday, and nothing makes sense | **Build › Clean Project**, then **File › Invalidate Caches**. |
| The Build workflow fails and your computer doesn't | A line over 140 characters, or the wiki check. The log says which. |

## It won't install

*App not installed*, or a message about signatures: there's an app with the same ID signed with
another key. Remove that one first. It loses its settings.

## Something doesn't show on the sky

[Graphics](Graphics-guide.md#when-it-doesnt-show-up) has a list to work through.

## Something shows in the wrong place

- **Everything is off, but only while pointing**: it's the compass. Drag the sky and it's fine? Then
  the code is too.
- **Names or taps are off, but the drawing is right**: `Projector.kt` and `ShaderParts.kt` no longer do
  the same.
- **One planet is off**: compare it with Stellarium and see
  [Astronomy](Astronomy-guide.md#common-mistakes).
- **Only near the horizon**: refraction. Turn it off in Layers to see.

## Something on screen doesn't change when it should

- The value isn't one Compose watches. See [Compose in short](App-guide.md#compose-in-short).
- It's inside a `remember` without the right key: `remember(obj) { ... }` is worked out again only when
  `obj` changes.
- The sky follows up to a second late: something is missing an `onChange()`. See
  [When the sky is drawn](App-guide.md#when-the-sky-is-drawn).

## The app stutters

Try a release build first (**Build › Select Build Variant**, `release`), because debug builds always
do, a little. Then turn layers off one by one until it stops. See
[Keeping it fast](Graphics-guide.md#keeping-it-fast).

If it uses a lot of battery while nothing moves, something keeps `SkyController.animating` true, or
the renderer keeps asking for another frame (`SkyRenderer.loadingDetail`).

## A test fails

The report is at `sky/build/reports/tests/test/index.html` or
`app/build/reports/tests/testDebugUnitTest/index.html`. Open it in a browser. Read what the test is
called and what it expected: either you've broken something, or you've changed something on purpose,
and then the test has to change too.

| Test | It usually means |
|---|---|
| `AstroTest` | positions or times changed |
| `ObjectsTest` | the catalog, search or cards changed |
| `RendererTest`, *each shader always blends the same way* | a pass doesn't call `paint.blend` |
| `RendererTest`, *every uniform is spelled the same* | a uniform's name differs between Kotlin and the shader, or one is never set |
| `RendererTest`, *every name can be shown* | the label texture is too small for some screens |
| `SkyCameraTest` | flights, pinches or flings behave differently |
| `SettingsTest` | settings saved by older versions no longer load |

## Reading a bug report

**Settings › Report a problem** gives people this to send you:

```
Zenith 1.6.2
Google Pixel 8, Android 16 (API 36)
Graphics: Mali-G715, OpenGL ES 3.2 v1.r44p1

Last crash:
2026-12-28T18:03:11Z, thread main
java.lang.IllegalStateException: ...
	at io.github.lionblaze55.zenith.sky.SkyCamera.flyTo(SkyCamera.kt:12)
```

- **The version**: is it the latest? It may be fixed already.
- **Graphics**: problems with drawing often belong to one make of chip. Look for other reports with the
  same one.
- **Problem**: what was on screen when they copied it, like a shader that doesn't compile.
- **Last crash**: the first line says what went wrong. Then come the functions it was in, innermost
  first. Go down to the first one in `io.github.lionblaze55.zenith`.
- **Closed by Android**: crashes that never reached Zenith's own code. *native crash* is usually the
  graphics driver; *stopped responding* means something slow ran on the main thread.
- **Also failed**: things Zenith could do without, like one picture.

In reports from a release the names are right but the **line numbers aren't**, because the build
rearranges the code. To get the real ones, download `Zenith-<version>-mapping.txt.gz` from that
release, unpack it, save the report as a text file, and run:

```
retrace Zenith-1.6.2-mapping.txt report.txt
```

`retrace` is in the Android SDK, in `cmdline-tools/latest/bin/` (**Tools › SDK Manager › SDK Tools ›
Android SDK Command-line Tools** installs it). Releases before 1.6.2 don't have the file, and their
reports only show shortened names.

## Finding the change that broke it

Git can search the history for you. Tell it one version that's broken and one that was fine:

```
git bisect start
git bisect bad
git bisect good v1.6.0
```

It picks a commit in the middle. Build it, try it, and say `git bisect good` or `git bisect bad`. After
a few rounds it names the commit. `git bisect reset` takes you back.

## Something's wrong with a release

Make a new one with the fix. Phones only update to a higher version, so taking the bad one down doesn't
help anyone who has it. If you don't have a fix yet, `git revert` the change that broke it and release
that.

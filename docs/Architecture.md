# How the code is laid out

Zenith is two Gradle modules.

| Module | What's in it | Needs Android? |
|---|---|---|
| `sky/` | Astronomy, the catalogs, drawing the sky, search, object cards and the Tonight report | No, it's plain Kotlin |
| `app/` | The Android app: screens, gestures, sensors, location, settings and the updater | Yes |

`app` uses `sky`, never the other way round. Because `sky` doesn't know about Android, it can be tested
on a computer, without a phone. It can even draw real pictures of the sky there, which is how the ones
on the website are made.

## How they work together

```
 app/   fingers, buttons, sensors
              |
              v
        SkyController     what's selected, where you look, what time it is
              |
              |  FrameInput: view, time, place, settings, selection
              v
 sky/   SkyRenderer       works out where everything is, and draws it
              |
              |  FrameOutput: what was drawn where
              v
 app/   SkyController     finds the star under a tap
```

This goes round for every frame. `FrameInput` and `FrameOutput` are the only things that pass
between the two halves, and they never change once made. So to understand or change one half you can
leave the other alone.

## sky/

In `sky/src/main/kotlin/io/github/lionblaze55/zenith/`.

**`astro/`: where things are.** [Astronomy](Astronomy-guide.md) explains the ideas.

| File | What it does |
|---|---|
| `Vec.kt` | Vectors and 3×3 matrices, which stand for directions and turns |
| `Time.kt` | Julian days, ΔT and sidereal time |
| `Frames.kt` | Turning directions from one frame to another; refraction |
| `Body.kt` | The Sun, Moon and planets: their fixed facts, and what's known about one at a moment |
| `Ephemeris.kt` | Where they are and how they look, from where you stand |
| `Moon.kt`, `Planets.kt` | The formulas for the Moon and for the planets |
| `Events.kt` | Rising, setting, twilight and the Moon's phases |

**`data/`: the catalog.**

| File | What it does |
|---|---|
| `SkyCatalog.kt` | Reads the stars, constellations, drawings and deep-sky objects from the app's files |

**`objects/`: the things you can tap.**

| File | What it does |
|---|---|
| `SkyObject.kt` | The kinds of object there are |
| `SkyObjects.kt` | What's under a tap, where an object is, what it's called |
| `Search.kt` | Finding objects by name |
| `Describe.kt` | What an object's card says |
| `AboutText.kt` | The sentences about planets and types of deep-sky object |
| `FactText.kt` | Numbers as words: "638×", "24.8 light minutes", "SSW" |
| `StarPhysics.kt` | A star's temperature, size and kind, worked out from the catalog |
| `Tonight.kt` | The Tonight report |
| `MeteorShowers.kt` | The meteor showers and their dates |

**`learn/`: the lessons.** [The app](App-guide.md#lessons) explains how they run.

| File | What it does |
|---|---|
| `Lessons.kt` | The lessons and quizzes, with all their words |
| `Lesson.kt` | What a lesson, a step and a goal are; what the sky shows during a step |
| `Script.kt` | What you can use to write a lesson: stars by name, views, steps |
| `Evenings.kt` | The next evening when something is well up |
| `LessonRun.kt` | A lesson under way: whether a step has been done, and what to say |

**`render/`: drawing.** [Graphics](Graphics-guide.md) explains the ideas.

| File | What it does |
|---|---|
| `SkyRenderer.kt` | Draws a frame: the list of passes, back to front |
| `FrameInput.kt` | What a frame needs, including `Layers` and `Look`, the settings for drawing |
| `Frame.kt` | What the passes share: how dark it is, how faint the stars go, how far in you are |
| `Projector.kt` | From a direction to a place on the screen, and back |
| `Camera.kt` | The view matrix, from azimuth and altitude |
| `Framing.kt` | How large stars and planets appear, and the zoom that fits them |
| `StarColour.kt` | One scale from temperature to colour, for every star drawn anywhere |
| `BodyLighting.kt` | How planets and the Moon are lit |
| `Textures.kt` | Pictures on the graphics chip, and the large maps that load when you zoom in |
| `LabelAtlas.kt` | The text of names, drawn once each and kept in one texture |
| `Gl.kt`, `GlKit.kt` | The OpenGL calls, and helpers that make them pleasant to use |
| `SkyPlatform.kt` | What the renderer needs from the phone: files, pictures, text |

**`render/pass/`: one file for each part of the picture**, in the order they're drawn.

| File | What it draws |
|---|---|
| `SkyPass.kt` | The colour of the sky, and the Milky Way |
| `ArtPass.kt` | Constellation drawings |
| `LinePass.kt` | Constellation figures and borders, grids, the ecliptic |
| `MarkerPass.kt` | Deep-sky symbols; at the end, the selection ring, the arrow, and what a lesson points out |
| `StarPass.kt` | Stars, and planets too small to show a disc |
| `StreakPass.kt` | Stars streaming past while flying to something |
| `StarSpherePass.kt` | A star up close, and the Sun |
| `BodyPass.kt` | The Moon and planets, Saturn's rings |
| `GroundPass.kt` | The ground |
| `LabelPass.kt` | Names |
| `Painter.kt`, `ShaderParts.kt` | What the passes share |

## app/

In `app/src/main/java/io/github/lionblaze55/zenith/`. [The app](App-guide.md) explains how the parts
work together.

| File | What it does |
|---|---|
| `ZenithApp.kt` | Lives as long as the app: settings and catalog |
| `MainActivity.kt` | Waits for the catalog, then shows the sky, or says what's wrong |

**`sky/`: the state of the sky, and the phone's side of drawing it.**

| File | What it does |
|---|---|
| `SkyController.kt` | What's selected, whether the phone aims the view, what gestures and buttons do |
| `SkyCamera.kt` | Where you're looking and how that moves: drags, flings, pinches, flights, following |
| `Motion.kt` | The curves and times of those movements |
| `SkyClock.kt` | What time the sky shows |
| `LessonPlayer.kt` | Moves the sky for a lesson, and tells it what you do |
| `Orientation.kt` | Which way the phone points, from its sensors |
| `CameraFov.kt` | The field of view of the phone's camera, for the opening zoom |
| `SkySurfaceView.kt` | The view the sky is drawn in |
| `AndroidGl.kt`, `AndroidSkyPlatform.kt` | OpenGL, files, pictures and text on Android |

**`ui/`: the screens.**

| File | What it does |
|---|---|
| `SkyScreen.kt` | The main screen: puts everything together, and keeps the sky drawn |
| `SkyOverlay.kt` | The controls floating over the sky |
| `SkyGestures.kt` | Telling drags, pinches and taps apart |
| `ObjectCard.kt` | The card for the selected object |
| `ObjectPictures.kt` | Small pictures of planets and stars |
| `LessonCard.kt` | What a lesson looks like: its card, the fingertips that show a gesture, glowing buttons |
| `TimePanel.kt`, `LayersSheet.kt` | The panels that slide up |
| `SearchPage.kt`, `TonightPage.kt`, `LearnPage.kt`, `SettingsPage.kt`, `LocationPage.kt`, `HelpPage.kt`, `AboutPage.kt`, `ProblemPage.kt` | The full pages |
| `Welcome.kt`, `UpdateDialog.kt` | The first screen and the offer of a lesson, and the update popup |
| `PhoneLocation.kt` | Asking for your location and keeping it fresh |
| `Components.kt`, `Theme.kt`, `Format.kt` | Buttons, rows and panels; colours and text styles; dates and times |

**The rest.**

| File | What it does |
|---|---|
| `data/Settings.kt` | Every setting, and saving them |
| `data/Locator.kt` | Finding your location and naming places |
| `update/AppUpdater.kt` | Checking for, downloading and installing updates |
| `report/BugReport.kt` | What goes in a bug report, and writing down crashes |

## Where new things go

- Does it need Android? Then `app/`. If it doesn't, put it in `sky/`, where it's easier to test.
- A number two passes need goes in `Frame.kt`. One only a single pass needs stays in that pass.
- A setting that changes the picture goes in `Layers` or `Look`. Any other goes in `AppSettings`.
- Words about an object go in `Describe.kt`, whatever shows them.

## How the code is written

- Each file starts with a comment that says what it's for. Read that first.
- Comments say why, or what a number means. If the code already says it, there's no comment.
- Angles are in degrees when a name ends in `Deg` or the comment says so, and radians otherwise.
  `x * DEG` turns degrees into radians.
- Names say what something is in full, apart from a few that are used everywhere: `f` is the
  `Frame`, `p` in a screen is the palette, `obs` the observer, `fov` the field of view.
- Lines are at most 140 characters. The Build workflow checks.
- When you change how something works, change the comment above it too. `python tools/docs.py` finds
  pages in this wiki that mention something you've renamed or removed.

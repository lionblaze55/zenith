# The app

How the Android side works: what happens when it starts, where the state is kept, and what to know
before changing a screen. For which file does what, see
[How the code is laid out](Architecture.md#app).

## Starting up

1. Android makes `ZenithApp`. It loads the settings and starts reading the star catalog in the
   background.
2. `MainActivity` shows the splash until the catalog is ready, then `SkyScreen`.
3. `SkyScreen` makes a `SkyController` (the state) and a `SkySurfaceView` (where the sky is drawn),
   finds out where you are, and starts drawing.

## Where the state is

| What | Where | Kept when the app closes? |
|---|---|---|
| Settings | `SettingsStore`, as one `AppSettings` | yes |
| What's selected, pointing, lining up | `SkyController` | no |
| Where you're looking, the zoom, what's moving | `SkyCamera` | no |
| The sky's time | `SkyClock` | no |
| How a lesson is going | `LessonPlayer` | no, only which ones you've finished (`AppSettings.lessons`) |
| Which page or panel is open | `page` and `panel` in `SkyScreen` | no |

There's one of each. Screens read from them and call their functions; they don't keep copies.

## Compose in short

The screens are written with [Jetpack Compose](https://developer.android.com/develop/ui/compose/tutorial).
A screen is a function marked `@Composable` that says what should be there now. When something it
read changes, Compose runs it again.

For that to work, a value has to be one Compose watches. That's what these are:

```
var pointing by mutableStateOf(false)
```

If you change a plain `var` and the screen doesn't follow, this is why.

Three others you'll see:

- `remember { ... }` keeps a value while the screen is open, instead of making it again each time.
- `LaunchedEffect(key) { ... }` starts something once, and again whenever the key changes.
- `rememberCoroutineScope()` is for starting something slow when a button is pressed.

## From a finger to the screen

What happens when you drag:

1. `SkyGestures.kt` sees a finger move and calls `sky.drag(dx, dy)`.
2. `SkyController.drag` stops pointing if that was on, and passes it to `SkyCamera.drag`.
3. `SkyCamera` turns pixels into degrees and changes `azimuth` and `altitude`.
4. On the next screen refresh, `drawLoop` in `SkyScreen.kt` calls `SkyController.frame`. That lets
   the camera move on (`SkyCamera.advance`) and makes a `FrameInput`.
5. `SkySurfaceView.submit` hands it to the GL thread, where `SkyRenderer` draws it.
6. The renderer's `FrameOutput` comes back as `SkyController.lastFrame`.

## When the sky is drawn

Drawing uses battery, so a still sky is only drawn once a second. `drawLoop` draws every frame while
`SkyController.animating` is true: while pointing, moving, time-travelling, or with something
selected.

So if you add something that changes the sky while nothing else moves, call `onChange()` after it,
as the buttons in `SkyOverlay.kt` do. If you add something that keeps moving by itself, make
`animating` true while it does. A change of settings is noticed by itself.

## Threads

| Thread | What runs there | Rule |
|---|---|---|
| Main | Compose, gestures, `SkyController`, `SkyCamera` | Never do anything slow here, or the screen stutters |
| GL | `SkyRenderer` and the passes | The only one that may call OpenGL |
| Background | reading files, cards, search, network | Hand the result back; don't touch the screen from here |

Slow work goes in `withContext(Dispatchers.Default)` (sums) or `withContext(Dispatchers.IO)` (files
and network), inside a coroutine. `SkyController.refreshInfo` is a short example.

`FrameInput` and `FrameOutput` are safe to pass between threads because nothing changes them once
they're made. Keep it that way.

## Pages and panels

- A **page** covers the sky: Search, Tonight, Learn, Settings. Each is a value of `Page` and a `FullPage`
  line in `SkyScreen`.
- A **panel** slides up over it: Time, Layers. Each is a value of `Panel` and uses `BottomSheet`.
- The **object card** shows whenever something is selected.

`BackHandler` in `SkyScreen` decides what the back button closes.

Build pages from what's in `Components.kt` (`PageHeader`, `SectionLabel`, `SettingRow`, `SwitchRow`,
`SliderRow`, `Glass`, `RoundButton`, `Pill`, `Fact`) and take colours from `LocalPalette.current`.
Then they look like the rest and turn red with night vision without any extra work.

## Lessons

A lesson is a list of steps, and each step has something to say and a `Goal`. What happens when you
start one:

1. `writeFor` runs the lesson's function in `Lessons.kt`, which writes the steps for your place and
   the present moment. `evening` finds a time when everything it needs is up. If there's never one, the
   lesson can't be started.
2. `LessonPlayer` turns the sky to the step's `Scene`. `SkyController` asks it what to draw (`Show`) and
   what to point out (`Guide`), and passes your taps on to it.
3. `LessonRun` decides whether you've done it. Its `LessonState` is what `LessonCard` shows.
4. At the end, `LessonPlayer.putBack` returns the sky to now.

The settings are never touched, so nothing can be left changed if the app closes half way.

Lessons about the app (`aboutTheApp`) sit at the top and leave the buttons working. The button to press
glows, because it has `Modifier.glows` on it. The others take the place of everything else on the screen.

To write a lesson, see [A new lesson](How-to-change-things.md#a-new-lesson). For a new kind of thing to
do, add it to `Goal` in `Lesson.kt`. The compiler then points at `LessonRun.watch`, which checks goals once
per frame, and at the two tests that play the lessons. If it needs something on the card, like the
slider does, that goes in `StepContent` in `LessonCard.kt`.

## Moving around

`SkyCamera` holds the azimuth, the altitude and the field of view, and everything that moves them.
Gestures only note down what should happen; `advance` does the moving, once per frame. Several things
can move at once: you can pinch while it's following a planet.

A flight (`flyTo`) goes in three parts: turn towards the target, pulling back first if it's far off;
dive in; settle. It asks for the target's position again in every frame, so it arrives in the right
place even during a time-lapse. The curves and times are in `Motion.kt`.

## Pointing the phone

`Orientation` listens to Android's rotation-vector sensor, which combines the gyroscope,
accelerometer and compass. It smooths the readings, turns magnetic north into true north, and gives
a view matrix that replaces the camera's own.

Zenith is locked to portrait, and `Orientation` counts on that. Supporting landscape means turning
the sensor's axes to match the screen (`SensorManager.remapCoordinateSystem`).

## Location

`PhoneLocation` decides which place to use: the phone's, one you picked, or a guess from the time
zone. `Locator` talks to Android. Neither uses Google Play Services, so Zenith works on phones
without them. It only asks for the approximate location.

## Settings

`AppSettings` is a plain class turned into JSON and kept in Android's SharedPreferences. Every
property has a default. A setting that isn't in the saved text gets its default, and one that no
longer exists is ignored, so adding and removing them is safe. Renaming one isn't.

## Permissions

They're in `app/src/main/AndroidManifest.xml`, each with its reason. If you add one, say why there and
on the privacy page (`site/pages/privacy.md`), which promises what Zenith does and doesn't do.

## Libraries

Only a few, and all of them common: Compose for the screens, kotlinx.serialization for the settings,
coroutines for background work. Their versions are in `gradle/libs.versions.toml`. Every library you
add has to be kept up to date for years, so it's worth writing a few lines yourself instead when you
can.

## When something fails

- **The sky can't be drawn** (no OpenGL ES 3, a shader the phone won't compile, out of memory):
  `SkySurfaceView` catches it and `SkyScreen` shows `ProblemScreen`.
- **The star data can't be read**: `MainActivity` shows the same screen.
- **One picture can't be read**: the sky goes on without it, and it's noted for the bug report
  (`BugReport.note`).
- **Anything else** crashes as usual, but `BugReport` writes down where first. The next start shows
  it before trying the sky again.

Nothing is sent anywhere. The screen has a button to copy the details.

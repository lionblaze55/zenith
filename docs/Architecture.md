# Architecture

Zenith is two Gradle modules.

| Module | What's in it | Depends on Android? |
|---|---|---|
| `sky/` | Astronomy, the catalogs, the OpenGL ES renderer, search, object cards and the Tonight report | No: plain Kotlin |
| `app/` | The Android app: GL view, sensors, location, settings, updater and the Compose UI | Yes |

Keeping the engine free of Android means its tests run on any computer. That includes drawing
real frames of the sky through Mesa's software OpenGL, which is how the website's sky pictures
are made (see [Building and testing](Building-and-testing.md)).

## sky/

```
astro/     Vec.kt        vectors and 3x3 rotations
           Time.kt       Julian days, ΔT, sidereal time
           Frames.kt     precession, nutation, horizon frame, refraction
           Ephemeris.kt  Sun, Moon and planets
           Events.kt     rising, setting, twilight, Moon phases
data/      SkyCatalog.kt loads stars.bin, constellations.json, art.json, dso.json
render/    Gl.kt         the GL calls the renderer needs (an interface)
           SkyRenderer.kt draws a frame: the list of passes, back to front
           pass/         one file for each layer of the sky (see below)
           Frame.kt      everything the passes need to know about the frame being drawn
           Framing.kt    how large stars and planets appear, and the zoom that frames them
           Textures.kt   pictures on the GPU, and the large maps loaded when you zoom in
           GlKit.kt      small helpers over Gl: shaders, meshes, textures
           Projector.kt  the same projection on the CPU (labels, tapping)
           Camera.kt     view matrices from azimuth and altitude
           LabelAtlas.kt the text of labels, drawn when first needed and kept in one texture
           FrameInput.kt what a frame needs: view, time, place, layers, look, selection
           StarColour.kt one temperature-to-colour scale for every star drawn anywhere
           BodyLighting.kt how planets and the Moon are lit (GLSL for the body shader)
objects/   StarPhysics.kt temperature, luminosity, radius and kind of star from the catalog
           Objects.kt    tapping, search, names
           Describe.kt   the object card's facts
           Tonight.kt    the Tonight report and meteor showers
```

## app/

```
ZenithApp.kt        starts loading the catalog when the app starts
MainActivity.kt     edge-to-edge, theme, splash until the catalog is ready
sky/AndroidGl.kt    Gl over android.opengl.GLES30
sky/AndroidSkyPlatform.kt  assets, images, label text in Inter
sky/SkySurfaceView.kt      the GLSurfaceView, drawing only when asked
sky/Orientation.kt  rotation-vector sensor, smoothing, true north
sky/SkyController.kt  what's selected, pointing, and what gestures and buttons do
sky/SkyCamera.kt    where you're looking, and every way that moves: drags, flings, pinches,
                    flights, following
sky/SkyClock.kt     what time the sky shows
data/Settings.kt    every setting, saved as JSON in SharedPreferences
data/Locator.kt     location without Play Services, Geocoder names, time-zone guess
report/BugReport.kt what goes in a bug report, and writing down crashes
update/AppUpdater.kt  the updater shared with Aquilo and Vigil
ui/SkyScreen.kt     the main screen: the sky, and which page or panel is open
ui/SkyOverlay.kt    the controls floating over the sky
ui/SkyGestures.kt   what fingers do on the sky
ui/PhoneLocation.kt asking for the location and keeping it fresh
ui/                 the rest: ObjectCard, TimePanel, LayersSheet, the full pages (Search, Tonight,
                    Settings, Location, Help, About, Report a problem), Welcome, UpdateDialog, Theme, Components
```

## Coordinate frames

Everything on the sky is stored as a unit vector in the **J2000 equatorial** frame: stars,
constellation lines and drawings, deep-sky objects and the Milky Way. The Sun, Moon and planets
are converted into the same frame each frame. So the GPU needs just two matrices:

1. `uWorld`: J2000 → horizon (east, north, up). This is precession and nutation, then the
   rotation for your latitude and sidereal time. It changes with time and place.
2. `uView`: horizon → camera. This comes from the sensors, or from where you've dragged to.

Between the two, the shaders lift directions by refraction. Then comes the **stereographic
projection**, which planetarium software uses because it keeps shapes true across very wide
views. `Projector.kt` repeats exactly the same steps on the CPU.

## A frame

`SkyScreen` runs a loop on the display's frame clock. When something is moving (pointing,
a fling, time-lapse, an animation) it asks `SkyController` for a `FrameInput` every frame;
otherwise, or while a full page covers the sky, once a second, so it costs little battery. The
GL thread draws it:

1. **Sky**: one full-screen pass. For each pixel it works out the direction, its altitude and
   angle from the Sun and Moon, and colours it (night, moonlight, twilight, day, light
   pollution). It then adds the Milky Way photograph, faded by haze, moonlight and twilight.
2. **Drawings and lines**: drawings are textured meshes from a one-channel atlas. Lines are
   screen-space quads, so they're anti-aliased at any width and stop short of the stars.
3. **Deep-sky symbols**: drawn by the fragment shader from signed distances, so they're crisp.
4. **Stars**: one draw call. Stars are sorted brightest first, so the renderer draws only the
   first N, where N is set by the zoom and how bright the sky is. Each point sprite has a sharp
   core and a soft halo, sized by magnitude and coloured by temperature.
5. **Sun, Moon, planets**: a quad each. The fragment shader ray-casts a sphere, looks up the
   surface map by planetographic longitude and latitude, and lights it from the Sun. For Saturn
   it also intersects the ring plane, with the planet's shadow on the rings and the rings'
   shadow on the planet.
6. **Ground**: a full-screen pass that keeps pixels below a gently uneven skyline.
7. **Selection, arrow and labels**: labels are chosen and placed on the CPU each frame
   (selection first, then planets, compass points, constellations, stars and deep-sky objects,
   skipping any that would overlap), then drawn from the label atlas.

Each of these is a class in `render/pass/`, with its shader, its buffers and its colours in one
file. To change how something looks, open its pass. To add a layer, write a pass and add it to the
list in `SkyRenderer`.

OpenGL keeps its settings from one draw to the next, so a pass must call `Painter.blend` itself
just before it draws, and never count on what the last one left behind. `RendererTest` checks
this.

## When something fails

- **The sky can't be drawn** (no OpenGL ES 3, a shader the driver won't compile, out of memory):
  `SkySurfaceView` catches it on the GL thread and `SkyScreen` shows `ProblemScreen`.
- **The star data can't be read**: `MainActivity` shows the same screen.
- **One picture can't be read** (a drawing, a large map): the sky goes on without it, and it's
  noted for the bug report.
- **Anything else** crashes as usual, but `BugReport` writes down where first, and the next start
  shows it before trying the sky again.

Nothing is sent anywhere. The screen has a button to copy the details.

## Adding a setting

Add a property with a default to `AppSettings` (or `Layers` or `Look`) and a row for it in
`SettingsPage` or `LayersSheet`. Saving and loading need nothing more.

## Zooming into a star

When a selected star is near the middle of the screen and the field of view drops below 0.4°,
the rest of the sky starts fading (sky glow, Milky Way, other stars,
lines, labels; see `Frame.closeUp`) and `StarSpherePass` draws the star as a sphere: cellular-noise granulation, starspots, limb darkening and reddening,
a corona and prominences, all set from `StarPhysics`. By 0.02° only the star is left. The
disc's size follows `Framing.starDiscFraction`. The Zoom button frames a star at
`Framing.starFrameFov` and a planet at `Framing.bodyFrameFov`, which leave larger objects
larger on screen, growing with the
object's real radius. The Sun, zoomed in, is drawn by
the same star shader.

The Milky Way photograph is only 2048×1024. `milkyWay()` in `SkyPass` sharpens it against a
blurrier mip level and, where it's magnified, adds fine dust and faint-star grain that follow
its own brightness.

The star's dot, its card picture and its sphere all take their colour from `StarColour`, and
the card's description, temperature and size come from the same `StarPhysics` numbers.

## Flights

`SkyCamera.flyTo` makes a `Flight`: pull back while turning (if the target is far off),
then a dive (cubic speed-up, cubic braking) to a little past the target zoom, then a settle.
The target is re-aimed every frame. During the dive the camera sets `FrameInput.warp`, and
the renderer draws the brightest stars as streaks towards the centre (`StreakPass`).

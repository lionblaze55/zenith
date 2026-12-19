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
           Shaders.kt    every GLSL shader
           SkyRenderer.kt draws a frame
           Projector.kt  the same projection on the CPU (labels, tapping)
           Camera.kt     view matrices from azimuth and altitude
           LabelAtlas.kt all labels packed into one texture
           FrameInput.kt what a frame needs: view, time, place, layers, look, selection
           StarColour.kt one temperature-to-colour scale for every star drawn anywhere
           BodyLighting.kt how planets and the Moon are lit (GLSL shared with the close-ups)
closeup/   StarPhysics.kt  temperature, luminosity, radius and kind of star from the catalog
           CloseUpShaders.kt  the ray-traced sphere: generated star surfaces, lit planet maps
           CloseUpRenderer.kt the orbit camera, opening fly-in and uniforms
           CloseUpFacts.kt the numbers and size comparison under a close-up
objects/   Objects.kt    tapping, search, names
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
sky/SkyController.kt  view, time, selection, gestures and animations
data/Settings.kt    settings as one JSON object in SharedPreferences
data/Locator.kt     location without Play Services, Geocoder names, time-zone guess
update/AppUpdater.kt  the updater shared with Aquilo and Vigil
ui/                 Compose screens: SkyScreen, ObjectCard, CloseUpScreen, TimePanel,
                    LayersSheet, SearchPage, TonightPage, SettingsPage, UpdateDialog, Theme,
                    Components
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
otherwise once a second, so a still sky costs almost no battery. The GL thread draws it:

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

## One look for the sky and the close-ups

A star or planet is drawn in three places: as a dot or disc in the sky, as the small picture on
its card, and in its close-up. They share their sources so they always agree:

- **Colour.** `StarColour` turns a temperature into a colour. The sky's star dots, the Sun's
  disc, the card picture and the close-up's surface all use it (the sky's dots a little paler,
  as a point of light looks to the eye).
- **Numbers.** `SkyObjects.starPhysics` works out a star's temperature and size once. The card's
  "Red supergiant", temperature and size are the same numbers the close-up is drawn from.
- **Planets.** Both shaders include `BodyLighting.GLSL` (sunlight, limb darkening, earthshine
  and a soft roll-off for bright cloud tops), and both use the same maps, including the large
  ones in `textures/hd/`.
- **Orientation.** The close-up opens from the direction of the Earth, so its first frame shows
  the phase and tilt you saw in the sky.


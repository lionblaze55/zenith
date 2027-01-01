# How to change things

Each section below is one change you might want to make, with the lines to change. They're real:
every one has been applied to the code, compiled and tried, and the Build workflow checks that they
still fit.

If you haven't built Zenith yet, start with [Setting up](Setting-up.md).

## Reading the examples

The examples look like this. The first line names a file. In Android Studio, press Shift twice and
type the name to open it.

```
@@ GroundPass.kt @@
     a line that's already there, so you can find the place
-    a line to take out
+    a line to put in
```

Leave out the `+` and `-` when you type. `import` lines aren't shown: Android Studio adds them when
you press Alt+Enter on a name it marks in red.

You can also have a change made for you, then look at what it did with `git diff`. Give it the
section's heading:

```
python tools/docs.py apply "Desert ground"
```

To undo it, `git restore .` puts every file back to the last commit.

## Where to look

| To change | Open |
|---|---|
| the ground | `GroundPass.kt` |
| the colour of the sky, twilight, the Milky Way | `SkyPass.kt` |
| how stars look | `STAR_VS` and `STAR_FS` in `StarPass.kt` |
| star colours | `StarColour.kt` |
| constellation lines, borders, grids | `LinePass.kt` |
| names: colours, sizes, which show when | `LabelPass.kt` |
| planets and the Moon | `BodyPass.kt`, `BodyLighting.kt` |
| stars up close and the Sun | `StarSpherePass.kt` |
| deep-sky symbols, the selection ring | `MarkerPass.kt` |
| how many stars show | `limitingMagnitude` in `Frame.kt` |
| the app's colours and text sizes | `Theme.kt` |
| what a card says | `Describe.kt`, `AboutText.kt` |
| what search finds | `Search.kt` |
| the Tonight page | `TonightPage.kt` (what it looks like), `Tonight.kt` (what it knows) |
| how moving around feels | `Motion.kt`, `SkyCamera.kt` |
| what fingers do | `SkyGestures.kt` |
| what a lesson says and asks | `Lessons.kt` |

[How the code is laid out](Architecture.md) has the full list.

## Looks

### Desert ground

The ground has one colour for the day and one for the night, near the start of `main()` in the
shader. Colours are red, green and blue from 0 to 1.

```diff
@@ GroundPass.kt @@
     vec3 night = vec3(0.0045, 0.0060, 0.0095) + uMoonGlow * vec3(0.008, 0.011, 0.018);
-    vec3 dayc = vec3(0.10, 0.115, 0.105);
+    vec3 dayc = vec3(0.30, 0.20, 0.12);
```

The hills are `skyline()` just above: each `sin` is one size of hill, and the number in front of it
is its height in degrees.

### Green constellation lines

Colours of lines, symbols and names are at the bottom of the class that draws them. They're written
as in web pages, `0xRRGGBB`, then how solid they are from 0 to 1.

```diff
@@ LinePass.kt @@
-        val FIGURE = Rgba.hex(0x86A9E6, 0.42f)
+        val FIGURE = Rgba.hex(0x7FD6A0, 0.42f)
```

### A blue accent colour

`Theme.kt` has two palettes: `DayPalette`, and `NightPalette` for night vision. Every button and
panel takes its colours from them. These are written `0xAARRGGBB`, with how solid it is first.

```diff
@@ Theme.kt @@
-    accent = Color(0xFFFFD27A),
-    accentSoft = Color(0x29FFD27A),
-    onAccent = Color(0xFF1C1305),
+    accent = Color(0xFF7AB8FF),
+    accentSoft = Color(0x297AB8FF),
+    onAccent = Color(0xFF04121F),
```

The selection ring on the sky is `SELECTED` in `MarkerPass.kt`, and the highlighted name `SELECTED`
in `LabelPass.kt`.

### Larger star names

Sizes in `LabelPass.kt` are in dp, so they come out the same on every phone. The second number is
the weight: 400 is regular, 700 bold.

```diff
@@ LabelPass.kt @@
-        val star = LabelStyle(12f * px, 430)
+        val star = LabelStyle(14f * px, 500)
```

### Words on screen

The words are in the code, next to where they're shown. The quickest way to find some is to search
the whole project (Ctrl+Shift+F, or Cmd+Shift+F on a Mac) for a few of them.

- The help page is a list at the bottom of `HelpPage.kt`, and the credits one in `AboutPage.kt`.
- Everything the lessons say is in `Lessons.kt`.
- The sentences about planets and types of deep-sky object are in `AboutText.kt`.
- The constellations' stories are in `app/src/main/assets/constellations.json`, which is made by a
  script. [Sky data](Sky-data.md) says how to change them so that they stay changed.

There are no translations. If you want them, the usual way is to move the words into
`app/src/main/res/values/strings.xml` and read them with `stringResource`.

## Settings and layers

### A different default

Every setting has its default next to it in `Settings.kt`, or in `Layers` and `Look` in
`FrameInput.kt`.

```diff
@@ FrameInput.kt @@
-    val twinkle: Boolean = false,
+    val twinkle: Boolean = true,
```

It only applies to people who install Zenith fresh. Everyone else keeps the settings they have.

### A new setting

This one hides the compass direction at the top of the screen. A setting needs three things.

**1. Somewhere to keep it.** Add a property to `AppSettings`. Saving and loading it needs nothing
more, and people who already have Zenith get the default.

```diff
@@ Settings.kt @@
     val keepScreenOn: Boolean = true,
+    /** Show which way the middle of the screen points, at the top right. */
+    val showHeading: Boolean = true,
```

**2. A switch**, on the Settings page.

```diff
@@ SettingsPage.kt @@
     SwitchRow("Keep the screen on", "While Zenith is open", s.keepScreenOn, Icons.Rounded.LightMode) { v ->
         store.update { it.copy(keepScreenOn = v) }
     }
+    SwitchRow("Show direction and height", "At the top right of the sky", s.showHeading, Icons.Rounded.Explore) { v ->
+        store.update { it.copy(showHeading = v) }
+    }
```

**3. Something that uses it.** `TopBar` draws the direction, so it has to be told.

```diff
@@ SkyOverlay.kt @@
-    sky: SkyController, location: PhoneLocation, timeOpen: Boolean, onPlace: () -> Unit, onTime: () -> Unit, onChange: () -> Unit,
+    sky: SkyController, location: PhoneLocation, showHeading: Boolean, timeOpen: Boolean,
+    onPlace: () -> Unit, onTime: () -> Unit, onChange: () -> Unit,
     modifier: Modifier = Modifier,
@@ SkyOverlay.kt @@
-            Heading(sky.readout)
+            if (showHeading) Heading(sky.readout)
@@ SkyScreen.kt @@
-            sky, location, timeOpen = panel == Panel.TIME, onPlace = { openLocation(Page.NONE) }, onTime = { panel = Panel.TIME },
+            sky, location, store.value.showHeading, timeOpen = panel == Panel.TIME,
+            onPlace = { openLocation(Page.NONE) }, onTime = { panel = Panel.TIME },
```

Settings that change how the sky is drawn go in `Look` (for sliders and switches) or `Layers` (for
the tiles) instead, because the renderer gets those with every frame. The next section has one.

Don't rename a setting once it's released, or people lose what they chose. If you must, put
`@JsonNames("oldName")` above it.

### A new layer

This adds the celestial equator, the line above the Earth's own equator, with a tile in Layers to
turn it on.

```diff
@@ FrameInput.kt @@
     val ecliptic: Boolean = false,
+    /** The line above the Earth's equator. */
+    val equator: Boolean = false,
@@ LayersSheet.kt @@
         Tile("Ecliptic", Icons.Rounded.Timeline, Layers::ecliptic) { copy(ecliptic = !ecliptic) },
+        Tile("Equator", Icons.Rounded.Remove, Layers::equator) { copy(equator = !equator) },
```
<!-- imports LayersSheet.kt: androidx.compose.material.icons.rounded.Remove -->

Then the line itself. A `mesh` is the shape, made once when the app starts: here points every 4
degrees of right ascension, joined into a circle. `lines` draws it.

```diff
@@ LinePass.kt @@
+    private val equator = mesh { v ->
+        curve(v, chain((0..360 step 4).map { Vec3.fromRaDecDeg(it.toDouble(), 0.0) }), 2.0)
+    }
+
     fun draw(f: Frame) {
@@ LinePass.kt @@
         if (layers.ecliptic) lines(f, ecliptic, ECLIPTIC, 1.2f)
+        if (layers.equator) lines(f, equator, EQUATOR, 1.2f)
@@ LinePass.kt @@
         val ECLIPTIC = Rgba.hex(0xE0A848, 0.55f)
+        val EQUATOR = Rgba.hex(0x5FC8D8, 0.55f)
```

Icons come from [Google's icon list](https://fonts.google.com/icons?icon.set=Material+Icons&icon.style=Rounded).

## The sky

### Something new to draw

Everything you see on the sky is drawn by a *pass*: a class in `render/pass/` with its own shader.
This one adds the zodiacal light, a faint cone of sunlit dust that you can see from dark places
after dusk and before dawn. [Graphics](Graphics-guide.md) explains each step.

First the pass, in a file of its own:

```kotlin
// New file: sky/src/main/kotlin/io/github/lionblaze55/zenith/render/pass/ZodiacalLightPass.kt
/*
 * The zodiacal light: sunlight on dust between the planets. A faint cone along the ecliptic, widest
 * and brightest near the Sun, so it stands on the horizon after dusk and before dawn.
 */
package io.github.lionblaze55.zenith.render.pass

import io.github.lionblaze55.zenith.astro.Frames
import io.github.lionblaze55.zenith.astro.Vec3
import io.github.lionblaze55.zenith.render.Frame
import io.github.lionblaze55.zenith.render.Gl
import io.github.lionblaze55.zenith.render.Program
import io.github.lionblaze55.zenith.render.smoothstep

internal class ZodiacalLightPass(private val paint: Painter) {
    private val program = Program(paint.gl, FULLSCREEN_VS, ZODIACAL_FS)

    fun draw(f: Frame) {
        // Only in a dark sky: fades in as the Sun sinks from 14 to 18 degrees below the horizon.
        val dark = 1 - smoothstep(-18.0, -14.0, f.skySunAlt)
        val strength = 0.3 * dark * (1 - f.pollution) * (1 - f.moonGlow) * f.keep
        if (!f.layers.zodiacalLight || strength < 0.005) return
        paint.blend(Blend.ADD)
        program.begin(f)
        program.projectScreen(f)
        program.set("uWorld", f.world)
        program.set("uSun", f.sun.dir)
        program.set("uEclipticPole", Frames.ECLIPTIC_TO_EQUATORIAL * Vec3(0.0, 0.0, 1.0))
        program.set("uStrength", strength.toFloat())
        paint.fullscreen.draw(Gl.TRIANGLES)
    }
}

private const val ZODIACAL_FS = GLSL_HEADER + GLSL_SCREEN_TO_SKY + GLSL_NIGHT_VISION + """
in vec2 vNdc;
out vec4 fragColor;
uniform mat3 uWorld;           // J2000 -> horizon
uniform vec3 uSun;             // J2000
uniform vec3 uEclipticPole;    // J2000
uniform float uStrength;

void main() {
    vec3 h = horizonDir(vNdc);
    if (h.z < 0.0) discard;                    // below the horizon
    vec3 j = transpose(uWorld) * h;            // the same direction among the stars
    float fromSun = degrees(acos(clamp(dot(j, uSun), -1.0, 1.0)));
    float fromEcliptic = degrees(asin(abs(dot(j, uEclipticPole))));
    float width = 8.0 + 10.0 * exp(-fromSun / 40.0);
    float light = exp(-fromSun / 28.0) * exp(-pow(fromEcliptic / width, 2.0));
    light *= smoothstep(0.0, 0.12, h.z);       // haze hides it at the horizon
    vec3 col = vec3(1.0, 0.92, 0.80) * light * uStrength;
    col += dither(gl_FragCoord.xy) / 255.0 * step(0.001, light);
    fragColor = vec4(applyMode(col), 0.0);
}
"""
```

Then add it to the renderer. The order in `draw` is back to front, so it goes right after the sky
and behind the stars.

```diff
@@ SkyRenderer.kt @@
         val sky = SkyPass(paint, textures)
+        val zodiacalLight = ZodiacalLightPass(paint)
@@ SkyRenderer.kt @@
         p.sky.draw(f)
+        p.zodiacalLight.draw(f)
```
<!-- imports SkyRenderer.kt: io.github.lionblaze55.zenith.render.pass.ZodiacalLightPass -->

And a layer to turn it on and off:

```diff
@@ FrameInput.kt @@
     val milkyWay: Boolean = true,
+    val zodiacalLight: Boolean = true,
@@ LayersSheet.kt @@
         Tile("Milky Way", Icons.Rounded.BubbleChart, Layers::milkyWay) { copy(milkyWay = !milkyWay) },
+        Tile("Zodiacal light", Icons.Rounded.WbTwilight, Layers::zodiacalLight) { copy(zodiacalLight = !zodiacalLight) },
```
<!-- imports LayersSheet.kt: androidx.compose.material.icons.rounded.WbTwilight -->

To take something off the sky for good, do the same backwards: remove its line from `draw`, then
follow the compiler's errors until nothing mentions it.

### A meteor shower

One line in the table in `MeteorShowers.kt`. The dates are month-day. The International Meteor
Organization's [calendar](https://www.imo.net/resources/calendar/) has the rate (ZHR) and the
position of the radiant.

```diff
@@ MeteorShowers.kt @@
         Shower("Leonids",                  day("11-6"),  day("11-17"), day("11-30"),  15, 152.0,  22.0, "comet Tempel-Tuttle"),
+        Shower("Northern Taurids",         day("10-20"), day("11-12"), day("12-10"),   5,  58.0,  22.0, "comet Encke"),
```

### A fact on the card

Each kind of object has a function in `Describe.kt`. Facts show in the order they're added, two to
a row.

```diff
@@ Describe.kt @@
         if (s.spectral.isNotEmpty()) facts += "Spectral type" to s.spectral
+        facts += "Colour index" to "B−V ${FactText.decimals(catalog.stars.bv[obj.index].toDouble(), 2)}"
```

`catalog` has what's in the catalog files, `physics` what's worked out from it. For the Sun, Moon
and planets, `BodyState` lists everything that's known.

### The name of a star or nebula

Names of deep-sky objects are fixed in `NAME_FIXES`, and names of stars come from the catalogs
`tools/data/build_assets.py` reads. [Sky data](Sky-data.md#changing-things) says how to change
either.

### A planet's picture

Surface maps are in `app/src/main/assets/textures/`, one per body, and `Body.kt` says which is
whose. A map has to be twice as wide as it's high, with north at the top and longitude 0 in the
middle, which is how nearly every planet map you'll find is laid out. Keep it at 1024×512 or so,
because these are all loaded when the app starts.

The large ones in `textures/hd/` are JPEGs that are only loaded while you're zoomed in. To add one
for Mars, put it there as `mars.jpg` and name it in the list of bodies that have one:

```diff
@@ Textures.kt @@
-        val BODIES = setOf(Body.MOON, Body.JUPITER, Body.SATURN, Body.NEPTUNE)
+        val BODIES = setOf(Body.MOON, Body.MARS, Body.JUPITER, Body.SATURN, Body.NEPTUNE)
```

Add whoever made the picture to `Credits.md` and `AboutPage.kt`, and check that its license allows
using it.

## Moving around

### The opening zoom

Zenith opens at the field of view of the phone's camera, so the sky lines up with the real one. To
open wider or closer whatever the camera, pass a number of degrees instead:

```diff
@@ SkyScreen.kt @@
-    val sky = remember { SkyController(catalog, store, Orientation(ctx), scope, CameraFov.backCamera(ctx)).also(setup) }
+    val sky = remember { SkyController(catalog, store, Orientation(ctx), scope, defaultFov = 75.0).also(setup) }
```

How far you can pinch either way is `MIN_FOV` and `MAX_FOV` in `SkyCamera.kt`.

### Flings that glide further

Movements fade by a "friction": smaller glides further.

```diff
@@ SkyCamera.kt @@
-        private const val FLING_FRICTION = 3.2
+        private const val FLING_FRICTION = 1.8
```

How long flights take is worked out in `flyTo` in the same file, and how they speed up and slow
down is `dive` in `Motion.kt`.

## Screens and buttons

### A new page

This adds a calendar of the Moon's phases, opened from the Tonight page. First the page:

```kotlin
// New file: app/src/main/java/io/github/lionblaze55/zenith/ui/MoonPage.kt
/*
 * The Moon's phases for the coming year, one row each.
 */
package io.github.lionblaze55.zenith.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import io.github.lionblaze55.zenith.astro.Events
import io.github.lionblaze55.zenith.astro.MoonPhase
import io.github.lionblaze55.zenith.astro.Time
import io.github.lionblaze55.zenith.sky.SkyController

@Composable
fun MoonPage(sky: SkyController, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val phases = remember { phasesForAYear(Time.jdUt(sky.clock.now())) }
    Column(Modifier.fillMaxSize().statusBarsPadding().padding(horizontal = 16.dp)) {
        PageHeader("Moon calendar", null, onClose)
        LazyColumn {
            items(phases) { (phase, jd) ->
                val time = Time.epochMs(jd)
                SettingRow(phase.label, "${Format.dayLong(time)}, ${Format.time(ctx, time)}")
            }
        }
    }
}

/** The next 50 phases, which is a little over a year. */
private fun phasesForAYear(from: Double): List<Pair<MoonPhase, Double>> {
    val phases = Events.nextPhases(from).toMutableList()
    while (phases.size < 50) phases += Events.nextPhases(phases.last().second + 0.5).first()
    return phases
}
```

Then give it a name, a place on screen, and a way to open it:

```diff
@@ SkyScreen.kt @@
-enum class Page { NONE, SEARCH, TONIGHT, LEARN, SETTINGS, LOCATION, ABOUT, HELP, REPORT }
+enum class Page { NONE, SEARCH, TONIGHT, LEARN, SETTINGS, LOCATION, ABOUT, HELP, REPORT, MOON }
@@ SkyScreen.kt @@
-        FullPage(page == Page.TONIGHT) { TonightPage(sky, close, onShow = show) }
+        FullPage(page == Page.TONIGHT) { TonightPage(sky, close, onShow = show, onMoonCalendar = { page = Page.MOON }) }
+        FullPage(page == Page.MOON) { MoonPage(sky, onClose = { page = Page.TONIGHT }) }
@@ SkyScreen.kt @@
                 page == Page.LOCATION -> page = locationFrom
+                page == Page.MOON -> page = Page.TONIGHT
@@ TonightPage.kt @@
-fun TonightPage(sky: SkyController, onClose: () -> Unit, onShow: (SkyObject) -> Unit) {
+fun TonightPage(sky: SkyController, onClose: () -> Unit, onShow: (SkyObject) -> Unit, onMoonCalendar: () -> Unit) {
@@ TonightPage.kt @@
             MoonCard(r, onClick = { onShow(SkyObject.Planet(Body.MOON)) })
+            SettingRow("Moon calendar", "Every phase for the coming year", onClick = onMoonCalendar)
```

The `when` in `BackHandler` decides what the back button does. Without the line above it would close
the page and go straight to the sky.

### A new button

Buttons over the sky are in `SkyOverlay.kt`: `FloatingButtons` has the round ones, `BottomBar` the
ones at the bottom. This adds one that looks straight up.

```diff
@@ SkyOverlay.kt @@
         Spacer(Modifier.weight(1f))
+        if (!sky.pointing) RoundButton(Icons.Rounded.KeyboardArrowUp, "Look straight up", size = 46.dp) {
+            sky.camera.zoomInOn(Vec3(0.0, 0.0, 1.0), factor = 1.0)
+            onChange()
+        }
         // Back to the natural zoom, from zoomed in or from the wide fisheye view.
```
<!-- imports SkyOverlay.kt: androidx.compose.material.icons.rounded.KeyboardArrowUp io.github.lionblaze55.zenith.astro.Vec3 -->

`onChange` asks for the sky to be drawn again. While nothing moves it's only drawn once a second,
so anything that changes the sky has to call it.

### A city for the first guess

Before Zenith knows where you are it guesses a big city from the phone's time zone.

```diff
@@ Locator.kt @@
             "Asia/Kolkata" to Place(28.61, 77.21, "New Delhi"),
+            "Asia/Karachi" to Place(24.86, 67.01, "Karachi"),
```

The [time zone's name](https://en.wikipedia.org/wiki/List_of_tz_database_time_zones) is on the left.

## Lessons

### A new lesson

Lessons are in `Lessons.kt`: a list of them at the top, and a function with the steps of each. This adds
one that goes from the Big Dipper to the Lion.

```diff
@@ Lessons.kt @@
         "planets", "Stars that wander", "How to tell a planet from a star", Group.SKY, Picture.Globe(Body.JUPITER), write = Script::planets,
     ),
+    Lesson("lion", "The Lion", "A hole in the Big Dipper", Group.SKY, Picture.Figure("Leo"), write = Script::lion),
@@ Lessons.kt @@
+private fun Script.lion() {
+    val megrez = star("Megrez")
+    val phecda = star("Phecda")
+    val regulus = star("Regulus")
+    val at = evening(listOf(megrez, regulus))
+    val line = path(megrez, phecda, regulus)
+
+    step(
+        "If the pan of the Big Dipper had a hole in it, the water would fall on a Lion. Tap his brightest star, at the end of the dots.",
+        tap(regulus), scene = view(listOf(megrez, regulus), at, roomier = 1.3), path = line, showAfter = Show.PICTURES,
+        then = "Regulus, which means little king. It's the Lion's heart.",
+    )
+    step(
+        "How long has its light been on its way?", choose("About as long as a person lives", "A few hours", "Since the dinosaurs"),
+        then = "It's ${distance(regulus)} away, and a light year is how far light gets in a year.",
+    )
+    step("Double-tap Regulus to fly there.", flyTo(regulus), marks = listOf(regulus))
+    ending = "Next time you see the Dipper, look for the Lion underneath."
+    outside = regulus
+}
+
 private fun Script.moon() {
```

- The first word, `"lion"`, is how Zenith remembers who has finished it. Don't change it later.
- `evening` finds the next time all of those are up, and `view` a view they fit in.
- Each `step` has what to do, a goal, and optionally what to say afterwards (`then`). The goals are `tap`,
  `tapAll`, `choose`, `flyTo` and the ones in `Goal`, like a slider that moves time.
- `Show` is what the sky shows. It starts with just the stars, so the names don't give the answer away.
- Words in `${ }` are worked out when the lesson starts, like the distance here.

Then run the tests, which play the lesson from all over the world and print what it says:

```
./gradlew :sky:test --tests "*LessonsTest*"
```

## Bigger changes

- [Adding a kind of object](Adding-an-object.md) follows one change through every part of Zenith.
- [Making your own version](Making-your-own-version.md): another name, icon and update address.

# Adding a kind of object

This follows one change through every part of Zenith: making the **radiants** of meteor showers, the
points the meteors seem to come from, into objects you can see, tap, search for and fly to. Comets,
satellites or anything else would go the same way.

It's about 110 lines in 15 files. The examples work as in
[How to change things](How-to-change-things.md#reading-the-examples), and you can have the whole
lot applied with:

```
python tools/docs.py apply "Radiants from start to finish"
```

## The plan

An object needs these things, and it's easiest to do them in this order:

1. a name for the kind (`SkyObject`), and somewhere its facts come from;
2. answers to the questions every object has to answer: where is it, what's it called, what does its
   card say;
3. a symbol and a name on the sky;
4. ways to get to it: tapping and search;
5. a switch in Layers.

After step 1 the project stops compiling. That's useful. Every `when` over the kinds of object has to
cover all of them, so the compiler lists the places from step 2 for you. Press **Build › Make
Project** and it names four in `sky/`. Fix those, and it names two more in `app/`.

## Radiants from start to finish

### 1. The kind, and its facts

A radiant is known by the name of its shower:

```diff
@@ SkyObject.kt @@
     data class ConstellationObj(val abbr: String) : SkyObject
+    /** The point a meteor shower's meteors seem to come from, by the shower's name. */
+    data class Radiant(val shower: String) : SkyObject
```

The facts are in `MeteorShowers.kt` already. These get at them: one shower by its name, the ones that
are active at a moment, and where they all are.

```diff
@@ MeteorShowers.kt @@
 object MeteorShowers {
+    /** The next (or current) return of a shower, by name. */
+    fun named(name: String, today: LocalDate): MeteorShower? =
+        between(today, today.plusYears(1)).firstOrNull { it.name == name }
+
+    /** Showers active at a moment (Unix milliseconds). */
+    fun activeAt(epochMs: Long): List<MeteorShower> = day(epochMs).let { between(it, it) }
+
+    /** The date (UTC) of a moment. */
+    fun day(epochMs: Long): LocalDate = Instant.ofEpochMilli(epochMs).atZone(ZoneOffset.UTC).toLocalDate()
+
+    /** Every shower's name and radiant. */
+    val radiants: Map<String, Vec3> by lazy { YEARLY.associate { it.name to Vec3.fromRaDecDeg(it.ra, it.dec) } }
+
```
<!-- imports MeteorShowers.kt: java.time.Instant java.time.ZoneOffset -->

### 2. The questions every object answers

Where it is and what it's called:

```diff
@@ SkyObjects.kt @@
         is SkyObject.ConstellationObj -> catalog.constellation(obj.abbr)?.label
+        is SkyObject.Radiant -> MeteorShowers.radiants[obj.shower]
@@ SkyObjects.kt @@
         is SkyObject.ConstellationObj -> catalog.constellation(obj.abbr)?.name ?: obj.abbr
+        is SkyObject.Radiant -> obj.shower
```

What its card says:

```diff
@@ Describe.kt @@
             is SkyObject.ConstellationObj -> describeConstellation(obj, obs, searchFrom)
+            is SkyObject.Radiant -> describeRadiant(obj, epochMs, obs, searchFrom)
@@ Describe.kt @@
+    private fun describeRadiant(obj: SkyObject.Radiant, epochMs: Long, obs: Observer, searchFrom: Double): ObjectInfo {
+        val shower = MeteorShowers.named(obj.shower, MeteorShowers.day(epochMs))!!
+        val constellation = constellationName(shower.radiant)
+        val facts = ArrayList<Pair<String, String>>()
+        facts += "Peak" to shower.peak.toString()
+        facts += "Active" to "${shower.start} to ${shower.end}"
+        facts += "Best rate" to "${shower.zhr} an hour"
+        facts += "Comes from" to shower.parent
+        facts += position(shower.radiant)
+        return ObjectInfo(
+            obj = obj,
+            title = shower.name,
+            subtitle = if (constellation != null) "Meteor shower in $constellation" else "Meteor shower",
+            facts = facts,
+            about = "The point the meteors seem to come from. They can appear anywhere in the sky, and the higher this point is, " +
+                "the more of them you'll see.",
+            riseSet = Events.riseSet(searchFrom, obs) { shower.radiant },
+            dir = shower.radiant,
+        )
+    }
+
     private fun constellationName(dir: Vec3): String? = objects.constellationAt(dir)?.let { catalog.constellation(it)?.name }
```

And how large the ring around it is when it's selected, in pixels:

```diff
@@ MarkerPass.kt @@
             is SkyObject.Star -> (f.closeUp?.radius ?: 0.0) * 1.18 + 6 * f.density
+            is SkyObject.Radiant -> 20.0 * f.density
```

Now `sky/` compiles. In `app/`, it's how far to zoom in for it, and its picture on the card:

```diff
@@ SkyController.kt @@
         is SkyObject.ConstellationObj -> ((catalog.constellation(obj.abbr)?.reach ?: 10.0) * 2.6).coerceIn(18.0, 120.0)
+        is SkyObject.Radiant -> 60.0
@@ ObjectPictures.kt @@
         is SkyObject.ConstellationObj -> Symbol(Icons.Rounded.Hub, size)
+        is SkyObject.Radiant -> Symbol(Icons.Rounded.Flare, size)
```
<!-- imports ObjectPictures.kt: androidx.compose.material.icons.rounded.Flare -->

Now everything compiles again, but nothing shows yet. The compiler can't know about the rest.

### 3. On the sky

First the layer, because the drawing asks whether it's on:

```diff
@@ FrameInput.kt @@
     val deepSky: Boolean = true,
+    /** Where the meteor showers that are active come from. */
+    val radiants: Boolean = true,
@@ LayersSheet.kt @@
         Tile("Deep sky", Icons.Rounded.Grain, Layers::deepSky) { copy(deepSky = !deepSky) },
+        Tile("Meteors", Icons.Rounded.Flare, Layers::radiants) { copy(radiants = !radiants) },
```
<!-- imports LayersSheet.kt: androidx.compose.material.icons.rounded.Flare -->

Which ones to show is needed for the symbol, the name and for tapping, so it goes in `Frame`:

```diff
@@ Frame.kt @@
     val selectedStar = (input.selection as? SkyObject.Star)?.index
+    /** The meteor showers whose radiants are marked: the active ones. */
+    val showers = if (layers.radiants) MeteorShowers.activeAt(input.epochMs) else emptyList()
```
<!-- imports Frame.kt: io.github.lionblaze55.zenith.objects.MeteorShowers -->

The symbol is a number, and a few lines in the shader that say which pixels it covers. This one is
eight rays around an empty middle.

```diff
@@ MarkerPass.kt @@
 private const val OTHER = 5
+private const val RADIANT = 6
@@ MarkerPass.kt @@
+    } else if (t == $RADIANT) {            // eight rays
+        float ang = atan(vLocal.y, vLocal.x);
+        float fromRay = abs(sin(ang * 4.0)) / 4.0 * d;   // how far to the nearest one
+        a = clamp(1.4 - fromRay * vSize, 0.0, 1.0) * step(0.35, d) * step(d, 0.95);
     } else if (t == $RING) {               // the selection: four arcs that slowly turn
@@ MarkerPass.kt @@
+    /** The radiants of the showers that are active. */
+    fun drawRadiants(f: Frame) {
+        vertices.clear()
+        for (shower in f.showers) {
+            val at = f.proj.screen(shower.radiant) ?: continue
+            symbol(at.x, f.height - at.y, RADIANT, sizeDp = 9.0, alpha = f.lineFade.toDouble())
+        }
+        if (vertices.size == 0) return
+        onScreen.update(vertices)
+        begin(f, onSky = false)
+        program.set("uColor", METEORS)
+        onScreen.draw(Gl.TRIANGLES)
+    }
+
     /** The ring around the selection, or an arrow at the screen's edge if it's out of view. */
@@ MarkerPass.kt @@
         val DEEP_SKY = Rgba.hex(0xB39DF0, 0.75f)
+        val METEORS = Rgba.hex(0x8FE3C8, 0.8f)
@@ SkyRenderer.kt @@
         p.markers.drawDeepSky(f)
+        p.markers.drawRadiants(f)
```

Its name, under the symbol:

```diff
@@ LabelPass.kt @@
             if (f.layers.deepSky) deepSky(f, fade)
+        radiants(f, fade)
@@ LabelPass.kt @@
+    /** The meteor showers that are active. */
+    private fun radiants(f: Frame, fade: Float) {
+        for (shower in f.showers) {
+            if (hidden(f, shower.radiant)) continue
+            val p = f.proj.screen(shower.radiant) ?: continue
+            val colour = if (f.input.selection == SkyObject.Radiant(shower.name)) SELECTED else METEORS.withAlpha(METEORS.a * fade)
+            place(f, Label(shower.name, styles.deepSky), p.x, p.y + 18 * f.density, Align.CENTRE, colour)
+        }
+    }
+
     private companion object {
@@ LabelPass.kt @@
         val DEEP_SKY = Rgba.hex(0xC4B4F2, 0.72f)
+        val METEORS = Rgba.hex(0x9FE8D0, 0.8f)
```

### 4. Getting to it

Tapping looks at what was drawn, so `FrameOutput` has to say which radiants there were:

```diff
@@ Frame.kt @@
     /** Faintest star magnitude drawn. */
     val limitMag: Double,
+    /** Meteor showers whose radiants are marked. */
+    val showers: List<MeteorShower> = emptyList(),
@@ SkyRenderer.kt @@
-        lastFrame = FrameOutput(f.proj, bodies, f.starLimit)
+        lastFrame = FrameOutput(f.proj, bodies, f.starLimit, f.showers)
@@ SkyObjects.kt @@
         if (deepSkyShown) catalog.deepSky.forEachIndexed { i, d ->
+        for (shower in frame.showers) {
+            val at = p.screen(shower.radiant) ?: continue
+            val distance = hypot(at.x - x, at.y - y)
+            if (distance < reach) offer(SkyObject.Radiant(shower.name), distance - PLANET_HEAD_START * density)
+        }
+
```
<!-- imports Frame.kt: io.github.lionblaze55.zenith.objects.MeteorShower -->

And search:

```diff
@@ Search.kt @@
-    private val index: List<Entry> by lazy { bodies() + constellations() + stars() + deepSky() }
+    private val index: List<Entry> by lazy { bodies() + constellations() + stars() + deepSky() + radiants() }
+
+    private fun radiants() = MeteorShowers.radiants.keys.map { name ->
+        Entry(SkyObject.Radiant(name), name, "Meteor shower", listOf(name, "$name meteor shower"), 2)
+    }
```

Flying to it, following it and the arrow that points the way need nothing, because they only ask
where an object is.

### 5. A test

Tests for objects go in `ObjectsTest.kt`. This one goes the whole way round: a shower is found, has a
card, and is active when it should be.

```diff
@@ ObjectsTest.kt @@
+    @Test fun meteorShowersCanBeFoundAndDescribed() {
+        val perseids = objects.search("perseid").first().obj
+        assertEquals(SkyObject.Radiant("Perseids"), perseids)
+        val august = Instant.parse("2026-08-12T00:00:00Z").toEpochMilli()
+        val card = Describer(objects).describe(perseids, august, Observer(40.7, -74.0), emptyList())
+        assertEquals("Meteor shower in Perseus", card.subtitle)
+        assertTrue(MeteorShowers.activeAt(august).any { it.name == "Perseids" })
+    }
+
     @Test fun constellationOfAStar() {
```
<!-- imports ObjectsTest.kt: java.time.Instant io.github.lionblaze55.zenith.objects.Describer io.github.lionblaze55.zenith.objects.MeteorShowers -->

Run it with `./gradlew :sky:test`, then try it on your phone. In the middle of August, or with the
clock set there in **Time**, there's a mark beside Perseus.

## Things that move

A radiant stays put among the stars. For something that moves, like a comet or a satellite, step 1 is
the hard part: a function that gives its direction at a time, from where you are. Then follow what
`Body` does instead: worked out once per frame in `SkyRenderer.updatePositions`, kept in `Frame`, and
exact in `SkyController.appears` so that following it is smooth. If the numbers it needs go out of
date, as satellites' do within days, think about where new ones will come from before you start.

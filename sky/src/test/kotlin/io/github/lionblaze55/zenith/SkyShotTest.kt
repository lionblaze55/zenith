package io.github.lionblaze55.zenith

import io.github.lionblaze55.zenith.astro.Body
import io.github.lionblaze55.zenith.astro.DEG
import io.github.lionblaze55.zenith.astro.Ephemeris
import io.github.lionblaze55.zenith.astro.Events
import io.github.lionblaze55.zenith.astro.Frames
import io.github.lionblaze55.zenith.astro.Observer
import io.github.lionblaze55.zenith.astro.Time
import io.github.lionblaze55.zenith.data.SkyCatalog
import io.github.lionblaze55.zenith.learn.Classroom
import io.github.lionblaze55.zenith.learn.Goal
import io.github.lionblaze55.zenith.learn.LESSONS
import io.github.lionblaze55.zenith.learn.writeFor
import io.github.lionblaze55.zenith.objects.SkyObject
import io.github.lionblaze55.zenith.objects.SkyObjects
import io.github.lionblaze55.zenith.render.Camera
import io.github.lionblaze55.zenith.render.FrameInput
import io.github.lionblaze55.zenith.render.Framing
import io.github.lionblaze55.zenith.render.Guide
import io.github.lionblaze55.zenith.render.Layers
import io.github.lionblaze55.zenith.render.Look
import io.github.lionblaze55.zenith.render.SkyRenderer
import java.awt.Color
import java.io.File
import java.time.Instant
import javax.imageio.ImageIO
import kotlin.random.Random
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Renders the sky with the real renderer into sky/build/screens/sky-*.png, for checking the
 * look and for the website. Run with: ./gradlew :sky:test -Psky --tests "*SkyShotTest*"
 */
class SkyShotTest {
    private val w = 1080
    private val h = 2340
    private val density = 2.75f

    private val newYork = Observer(40.71, -74.01, 10.0)
    private val arizona = Observer(34.0, -111.5, 1500.0)

    @Test fun renderScenes() {
        val ctx = DesktopContext(w, h)
        val platform = DesktopPlatform()
        val catalog = SkyCatalog.load { platform.open(it) }
        catalog.readNames()
        val r = SkyRenderer(DesktopGl(), platform, catalog, density)
        r.init()
        r.resize(w, h)
        val out = File(System.getProperty("zenith.screens") ?: "build/screens").apply { mkdirs() }
        fun shot(name: String, input: FrameInput, frames: Int = 6) {
            repeat(frames) { r.draw(input) }   // the first frames load the drawings
            var n = 0
            while (r.loadingDetail && n++ < 300) { Thread.sleep(20); r.draw(input) }   // large planet maps
            ImageIO.write(ctx.read(), "png", File(out, "sky-$name.png"))
            println("rendered $name")
        }
        val orion = Instant.parse("2026-01-16T02:30:00Z").toEpochMilli()
        shot("orion", FrameInput(Camera.lookAt(165.0, 38.0), 85.0, orion, newYork, Layers(), Look()))
        // Star colours, and Jupiter's large map at high zoom.
        val onlyStars = Layers(constellationArt = false, constellationLines = false)
        shot("orion-stars", FrameInput(Camera.lookAt(170.0, 35.0), 32.0, orion, newYork, onlyStars, Look()))
        run {
            val jup = Ephemeris.of(Body.JUPITER, Time.jdUt(orion), newYork)
            val (jaz, jalt) = Camera.azAlt(Frames.worldMatrix(Time.jdUt(orion), newYork.lat, newYork.lon) * jup.dir)
            val close = jup.radiusDeg * 2 / 0.42
            val jupiter = SkyObject.Planet(Body.JUPITER)
            shot("jupiter-zoom", FrameInput(Camera.lookAt(jaz, jalt), close, orion, newYork, Layers(), Look(), jupiter))
        }
        shot("orion-selected", FrameInput(Camera.lookAt(165.0, 38.0), 60.0, orion, newYork, Layers(), Look(),
            SkyObject.ConstellationObj("Ori")))
        val summer = Instant.parse("2026-07-18T05:00:00Z").toEpochMilli()
        shot(
            "milkyway",
            FrameInput(Camera.lookAt(185.0, 28.0), 110.0, summer, arizona, Layers(constellationArt = false), Look(lightPollution = 0f)),
        )
        shot("milkyway-zenith", FrameInput(Camera.lookAt(180.0, 89.0), 140.0, summer, arizona, Layers(), Look(lightPollution = 0f)))

        // An evening with a young Moon low in the west.
        val crescent = findCrescentEvening(newYork)
        shot("twilight", FrameInput(Camera.lookAt(250.0, 12.0), 75.0, crescent, newYork, Layers(), Look()))
        val moonDir = Ephemeris.of(Body.MOON, Time.jdUt(crescent), newYork).dir
        val (maz, malt) = Camera.azAlt(Frames.worldMatrix(Time.jdUt(crescent), newYork.lat, newYork.lon) * moonDir)
        shot("moon-zoom", FrameInput(Camera.lookAt(maz, malt), 1.6, crescent, newYork, Layers(), Look(), SkyObject.Planet(Body.MOON)))

        for (b in listOf(Body.SATURN, Body.JUPITER, Body.MARS)) {
            val t = Instant.parse("2026-10-05T04:00:00Z").toEpochMilli()
            val d = Ephemeris.of(b, Time.jdUt(t), newYork).dir
            val (az, alt) = Camera.azAlt(Frames.refract(Frames.worldMatrix(Time.jdUt(t), newYork.lat, newYork.lon) * d))
            shot("${b.name.lowercase()}-zoom", FrameInput(Camera.lookAt(az, alt), if (b == Body.MARS) 0.012 else 0.03, t, newYork,
                Layers(ground = false), Look()))
        }
        val day = Instant.parse("2026-06-10T17:00:00Z").toEpochMilli()
        shot("day", FrameInput(Camera.lookAt(200.0, 20.0), 90.0, day, newYork, Layers(), Look()))
        shot("night-mode", FrameInput(Camera.lookAt(165.0, 38.0), 85.0, orion, newYork, Layers(), Look(nightMode = true)))
    }

    /**
     * Saturn's north pole was tipped towards us in 2017 and its south pole in 2003. Either way the
     * pole nearer us is clear of the rings, because their near side passes on the other side of the
     * middle. (This was once the wrong way round, and easy to miss.)
     */
    @Test fun theNearSideOfSaturnsRingsIsInFront() {
        val size = 400
        val ctx = DesktopContext(size, size)
        val platform = DesktopPlatform()
        val r = SkyRenderer(DesktopGl(), platform, SkyCatalog.load { platform.open(it) }, 1f)
        r.init()
        r.resize(size, size)
        for ((date, clearPole) in listOf("2017-06-15T00:00:00Z" to 1.0, "2003-12-31T00:00:00Z" to -1.0)) {
            // At its highest, so north is up.
            val jd = Events.riseSet(Body.SATURN, Time.jdUt(Instant.parse(date).toEpochMilli()), newYork).transit!!
            val saturn = Ephemeris.of(Body.SATURN, jd, newYork)
            val (az, alt) = Camera.azAlt(Frames.worldMatrix(jd, newYork.lat, newYork.lon) * saturn.dir)
            val plain = Layers(ground = false, atmosphere = false, refraction = false)
            val input = FrameInput(Camera.lookAt(az, alt), 0.014, Time.epochMs(jd), newYork, plain, Look())
            repeat(3) { r.draw(input) }
            val picture = ctx.read()
            val projector = r.lastFrame!!.projector

            /** Brightness 0..255 in the picture, a share of the way from Saturn's centre to one of its poles as we see it. */
            fun brightness(towardsNorth: Double): Int {
                val radius = saturn.radiusDeg * DEG
                val at = projector.screen((saturn.dir + saturn.body.pole * (radius * towardsNorth)).normalized())!!
                return Color(picture.getRGB(at.x.toInt(), at.y.toInt())).green
            }
            val near = brightness(0.8 * clearPole)
            val far = brightness(-0.8 * clearPole)
            assertTrue("$date: the clear pole ($near) is brighter than where the rings cross ($far)", near > far * 1.3)
        }
    }

    /**
     * Stills of the sky at the size of the screenshot tests' phone (400 x 860 dp at 2x), saved with
     * the view that made them into app/src/screens/resources/, so the app's screens can be drawn
     * over them on a computer (see app/src/screens/).
     */
    @Test fun renderBackdrops() {
        val bw = 800; val bh = 1720
        val ctx = DesktopContext(bw, bh)
        val platform = DesktopPlatform()
        val catalog = SkyCatalog.load { platform.open(it) }
        val r = SkyRenderer(DesktopGl(), platform, catalog, 2f)
        r.init(); r.resize(bw, bh)
        val out = File(System.getProperty("zenith.assets")!!).resolve("../../screens/resources").canonicalFile.apply { mkdirs() }
        fun scene(
            name: String, t: Long, az: Double, alt: Double, fov: Double, selection: String = "", night: Boolean = false,
            obs: Observer = newYork,
        ) {
            val sel = when {
                selection.startsWith("con:") -> SkyObject.ConstellationObj(selection.drop(4))
                selection.startsWith("planet:") -> SkyObject.Planet(Body.valueOf(selection.drop(7)))
                selection.startsWith("star:") -> SkyObject.Star(catalog.starInfo.indexOfFirst { it.name == selection.drop(5) })
                else -> null
            }
            val input = FrameInput(Camera.lookAt(az, alt), fov, t, obs, Layers(), Look(nightMode = night), sel, 0.6)
            repeat(6) { r.draw(input) }
            ImageIO.write(ctx.read(), "png", File(out, "scene-$name.png"))
            File(out, "scene-$name.json").writeText(
                """{"epochMs":$t,"lat":${obs.lat},"lon":${obs.lon},"az":$az,"alt":$alt,"fov":$fov,""" +
                    """"selection":"$selection","night":$night}""")
            println("backdrop $name")
        }
        val orion = Instant.parse("2026-01-16T02:30:00Z").toEpochMilli()
        for ((lesson, step, done) in LESSON_PICTURES) {
            val objects = SkyObjects(catalog)
            val room = Classroom(objects, newYork, orion, canPoint = true, normalFov = 55.0, Random(3))
            val written = LESSONS.first { it.id == lesson }.writeFor(room)!!
            val at = written.steps.take(step + 1).last { it.scene != null }.scene!!
            val now = written.steps[step]
            val show = if (done) now.showAfter else now.show
            val t = at.epochMs ?: orion
            val fov = at.fovDeg ?: 55.0
            val (az, alt) = Camera.azAlt(Frames.worldMatrix(Time.jdUt(t), newYork.lat, newYork.lon) * at.lookAt!!)
            // The card pushes the middle of the view up by about 90 of the 400 dp the screen is wide.
            val aim = (alt - fov * 90 / 400).coerceIn(-89.0, 89.0)
            val guide = if (done) now.guideAfter else Guide(now.guide.marks + now.hint.marks, now.hint.paths)
            val found = (now.goal as? Goal.Tap)?.targets?.last()?.takeIf { done }
            val input = FrameInput(
                Camera.lookAt(az, aim), fov, t, newYork, show.layers(Layers()), show.look(Look()), found, 0.6, guide = guide,
                names = show.names,
            )
            repeat(6) { r.draw(input) }
            val name = "lesson-$lesson-$step${if (done) "-done" else ""}"
            ImageIO.write(ctx.read(), "png", File(out, "scene-$name.png"))
            File(out, "scene-$name.json").writeText(
                """{"epochMs":$orion,"lat":${newYork.lat},"lon":${newYork.lon},"az":$az,"alt":$aim,"fov":$fov,"selection":"",""" +
                    """"night":false,"lesson":"$lesson","step":$step,"done":$done}""")
            println("backdrop $name")
        }
        scene("home", orion, 168.0, 40.0, 82.0)
        scene("night", orion, 168.0, 40.0, 82.0, night = true)
        scene("orion", orion, 165.0, 36.0, 58.0, "con:Ori")
        for (b in listOf(Body.JUPITER, Body.MOON)) {
            val t = if (b == Body.MOON) findMoonNight(newYork) else orion
            val d = Ephemeris.of(b, Time.jdUt(t), newYork).dir
            val (az, alt) = Camera.azAlt(Frames.refract(Frames.worldMatrix(Time.jdUt(t), newYork.lat, newYork.lon) * d))
            scene(b.name.lowercase(), t, az, alt, if (b == Body.MOON) 1.4 else 0.022, "planet:${b.name}")
        }
        val summer = Instant.parse("2026-07-18T05:00:00Z").toEpochMilli()
        scene("milkyway", summer, 185.0, 30.0, 100.0, obs = arizona)

        // Zoomed into Betelgeuse, framed the way the Zoom button frames it, sitting above the card.
        run {
            val i = catalog.starInfo.indexOfFirst { it.name == "Betelgeuse" }
            val objs = SkyObjects(catalog)
            val fov = Framing.starFrameFov(objs.starPhysics(i).radius, 0.2)
            val world = Frames.worldMatrix(Time.jdUt(orion), newYork.lat, newYork.lon)
            val (az, alt) = Camera.azAlt(Frames.refract(world * catalog.stars.dir(i)))
            // Aim a little below the star so it sits in the clear sky above the card.
            val offsetDeg = fov * 0.24
            scene("star", orion, az, alt - offsetDeg, fov, "star:Betelgeuse")
        }

    }

    /** Lesson, step (from 0), and whether it's been done. The screenshot tests have a picture of each. */
    private val LESSON_PICTURES = listOf(
        Triple("around", 4, false), Triple("north", 2, false), Triple("orion", 3, true), Triple("quiz-constellations", 1, false),
    )

    /** The wide pictures on the website: the Milky Way rising, and the winter constellations. */
    @Test fun renderSitePictures() {
        val site = File(System.getProperty("zenith.assets")!!).resolve("../../../../site/assets").canonicalFile
        fun wide(name: String, w: Int, h: Int, input: FrameInput) {
            val ctx = DesktopContext(w, h)
            val platform = DesktopPlatform()
            val catalog = SkyCatalog.load { platform.open(it) }
            catalog.readNames()
            val r = SkyRenderer(DesktopGl(), platform, catalog, 2f)
            r.init(); r.resize(w, h)
            repeat(6) { r.draw(input) }
            val img = ctx.read()
            val writer = ImageIO.getImageWritersByFormatName("jpg").next()
            val params = writer.defaultWriteParam.apply {
                compressionMode = javax.imageio.ImageWriteParam.MODE_EXPLICIT
                compressionQuality = 0.86f
            }
            javax.imageio.stream.FileImageOutputStream(File(site, name)).use { out ->
                writer.output = out; writer.write(null, javax.imageio.IIOImage(img, null, null), params)
            }
            println("site picture $name")
        }
        val bare = Layers(
            constellationLines = false, constellationArt = false, constellationNames = false, starNames = false, deepSky = false,
            planets = false, compass = false,
        )
        val summer = Instant.parse("2026-07-18T05:00:00Z").toEpochMilli()
        val dark = Look(lightPollution = 0f, milkyWay = 1.15f, groundOpacity = 1f)
        wide("hero.jpg", 2400, 1200, FrameInput(Camera.lookAt(170.0, 24.0), 62.0, summer, arizona, bare, dark))
        val orion = Instant.parse("2026-01-16T02:30:00Z").toEpochMilli()
        wide(
            "band.jpg", 2400, 1000,
            FrameInput(Camera.lookAt(150.0, 38.0), 56.0, orion, newYork, Layers(deepSky = false), Look(artOpacity = 0.65f)),
        )
    }

    /** Zooming into a star until its surface fills the view, a dive in progress, and Saturn framed. */
    @Test fun renderZoomIn() {
        val ctx = DesktopContext(w, h)
        val platform = DesktopPlatform()
        val catalog = SkyCatalog.load { platform.open(it) }
        val objects = SkyObjects(catalog)
        val r = SkyRenderer(DesktopGl(), platform, catalog, density)
        r.init(); r.resize(w, h)
        val out = File(System.getProperty("zenith.screens") ?: "build/screens").apply { mkdirs() }
        val t = Instant.parse("2026-01-16T02:30:00Z").toEpochMilli()
        val world = Frames.worldMatrix(Time.jdUt(t), newYork.lat, newYork.lon)
        fun shot(name: String, input: FrameInput) {
            repeat(4) { r.draw(input) }
            var n = 0
            while (r.loadingDetail && n++ < 300) { Thread.sleep(20); r.draw(input) }
            ImageIO.write(ctx.read(), "png", File(out, "zoom-$name.png"))
            println("zoom $name")
        }
        for (name in listOf("Betelgeuse", "Rigel", "Capella", "Sirius")) {
            val i = catalog.starInfo.indexOfFirst { it.name == name }
            val (az, alt) = Camera.azAlt(Frames.refract(world * catalog.stars.dir(i)))
            val rad = objects.starPhysics(i).radius
            val frame = Framing.starFrameFov(rad, Framing.starFrameFraction(rad))
            val fovs = if (name == "Betelgeuse") listOf(0.1, frame, frame / 5) else listOf(frame)
            for (f in fovs) shot(
                "${name.lowercase()}-${"%.4f".format(f)}",
                FrameInput(Camera.lookAt(az, alt), f, t, newYork, Layers(), Look(), SkyObject.Star(i), 0.6),
            )
        }
        val bi = catalog.starInfo.indexOfFirst { it.name == "Betelgeuse" }
        val (baz, balt) = Camera.azAlt(Frames.refract(world * catalog.stars.dir(bi)))
        shot("dive", FrameInput(Camera.lookAt(baz, balt), 8.0, t, newYork, Layers(), Look(), SkyObject.Star(bi), 0.6, warp = 0.9f))
        val sat = Ephemeris.of(Body.SATURN, Time.jdUt(t), newYork)
        val (saz, salt) = Camera.azAlt(Frames.refract(world * sat.dir))
        for (b in listOf(Body.SATURN, Body.JUPITER, Body.MARS, Body.MOON, Body.SUN)) {
            val st = Ephemeris.of(b, Time.jdUt(t), newYork)
            val (pz, pa) = Camera.azAlt(Frames.refract(world * st.dir))
            val view = Camera.lookAt(pz, pa)
            val body = SkyObject.Planet(b)
            shot(b.name.lowercase(),
                FrameInput(view, Framing.bodyFrameFov(st), t, newYork, Layers(ground = false), Look(), body, 0.6))
        }
    }

    /** A night in early 2026 with a bright gibbous Moon high in the sky. */
    private fun findMoonNight(obs: Observer): Long {
        var t = Instant.parse("2026-01-20T02:00:00Z").toEpochMilli()
        while (true) {
            val jd = Time.jdUt(t)
            val world = Frames.worldMatrix(jd, obs.lat, obs.lon)
            val moon = Ephemeris.of(Body.MOON, jd, obs)
            val sun = world * Ephemeris.of(Body.SUN, jd, obs).dir
            if (moon.illuminated in 0.62..0.8 && (world * moon.dir).lat() * 57.3 > 40 && sun.lat() * 57.3 < -18) return t
            t += 30 * 60_000L
        }
    }

    private fun findCrescentEvening(obs: Observer): Long {
        var t = Instant.parse("2027-01-01T00:00:00Z").toEpochMilli()
        while (true) {
            val jd = Time.jdUt(t)
            val world = Frames.worldMatrix(jd, obs.lat, obs.lon)
            val sun = world * Ephemeris.of(Body.SUN, jd, obs).dir
            val moon = Ephemeris.of(Body.MOON, jd, obs)
            val moonAlt = (world * moon.dir).lat() * 57.2958
            if (sun.lat() * 57.2958 in -9.0..-7.0 && moon.elongation in 30.0..50.0 && moonAlt > 8 && sun.x < 0) return t
            t += 10 * 60_000L
        }
    }
}

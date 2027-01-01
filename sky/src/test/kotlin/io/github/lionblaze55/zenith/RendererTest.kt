/*
 * Checks how the renderer drives the GPU, with a pretend one (RecordingGl), so it runs anywhere.
 */
package io.github.lionblaze55.zenith

import io.github.lionblaze55.zenith.astro.Body
import io.github.lionblaze55.zenith.astro.Ephemeris
import io.github.lionblaze55.zenith.astro.Frames
import io.github.lionblaze55.zenith.astro.Observer
import io.github.lionblaze55.zenith.astro.Time
import io.github.lionblaze55.zenith.astro.Vec3
import io.github.lionblaze55.zenith.data.SkyCatalog
import io.github.lionblaze55.zenith.objects.SkyObject
import io.github.lionblaze55.zenith.render.Camera
import io.github.lionblaze55.zenith.render.DecodedImage
import io.github.lionblaze55.zenith.render.FrameInput
import io.github.lionblaze55.zenith.render.Gl
import io.github.lionblaze55.zenith.render.Guide
import io.github.lionblaze55.zenith.render.Layers
import io.github.lionblaze55.zenith.render.Look
import io.github.lionblaze55.zenith.render.SkyRenderer
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RendererTest {
    private val platform = DesktopPlatform()
    private val catalog = SkyCatalog.load { platform.open(it) }
    private val gl = RecordingGl()
    private val renderer = SkyRenderer(gl, platform, catalog, density = 2f).apply { init(); resize(1080, 2340) }
    private val newYork = Observer(40.71, -74.01)
    private val night = Instant.parse("2026-12-23T05:00:00Z").toEpochMilli()
    private val jd = Time.jdUt(night)

    /** Azimuth and altitude where a direction among the stars appears. */
    private fun placeOf(dir: Vec3) = Camera.azAlt(Frames.refract(Frames.worldMatrix(jd, newYork.lat, newYork.lon) * dir))

    /** The draw calls of one frame. */
    private fun draws(
        azimuth: Double = 170.0, altitude: Double = 20.0, fov: Double = 55.0,
        layers: Layers = Layers(), selection: SkyObject? = null, warp: Float = 0f, guide: Guide? = null, names: Boolean = true,
    ): List<RecordingGl.Draw> {
        gl.draws.clear()
        renderer.draw(
            FrameInput(
                Camera.lookAt(azimuth, altitude), fov, night, newYork, layers, Look(), selection, 0.6, warp, guide = guide, names = names,
            ),
        )
        return gl.draws.toList()
    }

    private fun isGround(d: RecordingGl.Draw) = "skyline(" in d.fragmentShader

    @Test fun `the ground covers the sky wherever you look`() {
        for (altitude in -85..85 step 5) for (azimuth in 0..330 step 30) {
            val ground = draws(azimuth.toDouble(), altitude.toDouble()).filter(::isGround)
            if (altitude <= 40) assertEquals("ground drawn at azimuth $azimuth, altitude $altitude", 1, ground.size)
            for (d in ground) {
                val covers = d.blend && d.blendSrc == Gl.ONE && d.blendDst == Gl.ONE_MINUS_SRC_ALPHA
                assertTrue("ground is see-through at azimuth $azimuth, altitude $altitude", covers)
            }
        }
    }

    /** Frames that between them use every pass and every kind of object. */
    private fun variedDraws(): List<RecordingGl.Draw> {
        val everything = Layers(boundaries = true, equatorialGrid = true, horizonGrid = true, ecliptic = true)
        val all = ArrayList<RecordingGl.Draw>()
        for (altitude in listOf(-60.0, 0.0, 30.0, 85.0)) for (azimuth in 0..315 step 45) {
            all += draws(azimuth.toDouble(), altitude)
            all += draws(azimuth.toDouble(), altitude, fov = 130.0, layers = everything, warp = 0.7f)
            all += draws(azimuth.toDouble(), altitude, layers = Layers(atmosphere = false, ground = false))
        }
        for (body in Body.entries) {
            val (az, alt) = placeOf(Ephemeris.of(body, jd, newYork).dir)
            for (fov in listOf(30.0, 1.0, 0.02)) all += draws(az, alt, fov, selection = SkyObject.Planet(body))
        }
        val star = SkyObject.Star(catalog.starInfo.indexOfFirst { it.name == "Betelgeuse" })
        val (az, alt) = placeOf(catalog.stars.dir(star.index))
        for (fov in listOf(20.0, 1.0, 0.03)) all += draws(az, alt, fov, selection = star, warp = 0.5f)
        val constellation = SkyObject.ConstellationObj("Ori")
        val path = listOf(catalog.stars.dir(star.index), catalog.constellation("Ori")!!.label, catalog.constellation("Tau")!!.label)
        all += draws(az, alt, guide = Guide(listOf(star, constellation), listOf(path)))
        all += draws(az + 180, -alt, guide = Guide(listOf(star)))   // behind you: an arrow
        return all
    }

    /** A pass that forgets to set its blending inherits it from whatever happened to be drawn before. */
    @Test fun `each shader always blends the same way`() {
        for ((shader, uses) in variedDraws().groupBy { it.fragmentShader }) {
            val ways = uses.map { if (it.blend) it.blendSrc to it.blendDst else null }.toSet()
            assertEquals("ways of blending used with this shader:\n$shader\n", 1, ways.size)
        }
    }

    /** OpenGL says nothing about a value for a uniform that isn't there, or a uniform that never gets one. */
    @Test fun `every uniform is spelled the same in the shader and in Kotlin`() {
        variedDraws()
        // Program.begin sends every shader the size of the screen, whether it needs it or not.
        assertEquals("sent to a uniform the shader doesn't have", emptySet<String>(), gl.unknownUniforms - "uViewport")
        assertEquals("never set from Kotlin", emptyList<String>(), gl.unsetUniforms)
    }

    @Test fun `a picture that can't be read doesn't stop the sky or keep it redrawing`() {
        val broken = object : DesktopPlatform() {
            override fun decodeImage(path: String): DecodedImage {
                if ("constellation_art" in path || "hd/" in path) error("broken picture")
                return super.decodeImage(path)
            }
        }
        val renderer = SkyRenderer(gl, broken, catalog, density = 2f).apply { init(); resize(1080, 2340) }
        val (az, alt) = placeOf(Ephemeris.of(Body.JUPITER, jd, newYork).dir)
        val closeUp = FrameInput(Camera.lookAt(az, alt), 0.02, night, newYork, Layers(), Look())
        val giveUpAt = System.nanoTime() + 5_000_000_000L
        do { renderer.draw(closeUp); Thread.sleep(10) } while (renderer.loadingDetail && System.nanoTime() < giveUpAt)
        assertFalse("still loading", renderer.loadingDetail)
        repeat(20) { renderer.draw(closeUp) }
        assertFalse("tries the same picture again", renderer.loadingDetail)
        assertEquals("one note for each picture: ${broken.notes}", catalog.artPages + 1, broken.notes.size)
    }

    /**
     * Names take up more room the sharper the screen is. They used to be fitted into a texture all
     * together, and on many phones the constellations' names were left out.
     */
    @Test fun `every name can be shown on any screen`() {
        for ((density, labelScale) in listOf(1.5f to 0.8f, 2f to 1f, 2.625f to 1f, 2.8125f to 1f, 3.5f to 1f, 4f to 1.4f)) {
            val r = SkyRenderer(gl, platform, catalog, density, labelScale)
            r.init()
            r.resize((400 * density).toInt(), (860 * density).toInt())
            fun namesAt(dir: Vec3, fov: Double, selection: SkyObject? = null): Set<String> {
                val (az, alt) = placeOf(dir)
                val layers = Layers(ground = false, compass = false)
                val input = FrameInput(Camera.lookAt(az, alt), fov, night, newYork, layers, Look(labelScale = labelScale), selection)
                r.draw(input)
                if (r.namesWaiting) r.draw(input)   // it filled up, and starts over
                return r.namesShown
            }
            val on = "at density $density and label size $labelScale"
            val constellations = catalog.constellations.filter { it.name !in namesAt(it.label, 20.0) }
            assertEquals("constellations without a name $on", emptyList<String>(), constellations.map { it.name })
            val stars = catalog.namedStars.filter { (i, name) -> name !in namesAt(catalog.stars.dir(i), 3.0, SkyObject.Star(i)) }
            assertEquals("stars without a name $on", emptyList<String>(), stars.map { it.second })
        }
    }

    @Test fun `a constellation in view has its name on screen`() {
        for (fov in listOf(45.0, 55.0, 70.0)) {
            var visible = 0
            var named = 0
            for (hours in 0..21 step 3) for (altitude in listOf(10.0, 35.0, 60.0)) for (azimuth in 0..315 step 45) {
                val time = night + hours * 3_600_000L
                val view = Camera.lookAt(azimuth.toDouble(), altitude)
                renderer.draw(FrameInput(view, fov, time, newYork, Layers(starNames = false, deepSky = false), Look()))
                val p = renderer.lastFrame!!.projector
                for (c in catalog.constellations) {
                    val inView = c.points.count { point ->
                        val at = p.screen(point)
                        at != null && at.x in 80.0..1000.0 && at.y in 270.0..2000.0 && p.horizon(point).z > 0
                    }
                    if (inView < 2 || inView < c.points.size * 0.5) continue
                    visible++
                    if (c.name in renderer.namesShown) named++
                }
            }
            // A few are too close to others, or have their middle below the horizon.
            assertTrue("$named of $visible constellations named at $fov degrees", named > visible * 0.97)
        }
    }

    /** A quiz isn't much of one if the sky has the answers next to the stars. */
    @Test fun `a lesson can hide every name but what you found`() {
        val compass = setOf("N", "NE", "E", "SE", "S", "SW", "W", "NW")
        val sirius = SkyObject.Star(0)
        for (azimuth in 0..315 step 45) for (selection in listOf(null, sirius, SkyObject.Planet(Body.JUPITER))) {
            draws(azimuth.toDouble(), 30.0, fov = 70.0, selection = selection, names = false)
            val found = when (selection) {
                null -> emptySet()
                sirius -> setOf("Sirius")
                else -> setOf("Jupiter")
            }
            assertEquals("names towards $azimuth", emptySet<String>(), renderer.namesShown - compass - found)
        }
    }

    @Test fun `no ground is drawn when it is off or out of view`() {
        assertTrue(draws(layers = Layers(ground = false)).none(::isGround))
        assertTrue(draws(altitude = 85.0).none(::isGround))
    }
}

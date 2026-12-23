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
import io.github.lionblaze55.zenith.render.Camera
import io.github.lionblaze55.zenith.render.DecodedImage
import io.github.lionblaze55.zenith.render.FrameInput
import io.github.lionblaze55.zenith.render.Gl
import io.github.lionblaze55.zenith.render.Layers
import io.github.lionblaze55.zenith.render.Look
import io.github.lionblaze55.zenith.render.SkyObject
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
        layers: Layers = Layers(), selection: SkyObject? = null, warp: Float = 0f,
    ): List<RecordingGl.Draw> {
        gl.draws.clear()
        renderer.draw(FrameInput(Camera.lookAt(azimuth, altitude), fov, night, newYork, layers, Look(), selection, 0.6, warp))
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

    /** A pass that forgets to set its blending inherits it from whatever happened to be drawn before. */
    @Test fun `each shader always blends the same way`() {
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

        for ((shader, uses) in all.groupBy { it.fragmentShader }) {
            val ways = uses.map { if (it.blend) it.blendSrc to it.blendDst else null }.toSet()
            assertEquals("ways of blending used with this shader:\n$shader\n", 1, ways.size)
        }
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

    @Test fun `no ground is drawn when it is off or out of view`() {
        assertTrue(draws(layers = Layers(ground = false)).none(::isGround))
        assertTrue(draws(altitude = 85.0).none(::isGround))
    }
}

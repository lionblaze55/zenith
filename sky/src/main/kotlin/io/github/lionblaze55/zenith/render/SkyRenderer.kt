/*
 * Draws the sky. One instance lives on the GL thread; [SkyRenderer.draw] is called with a
 * FrameInput each frame and publishes a FrameOutput the UI uses for tapping and markers.
 *
 * Each part of the sky is a "pass": a class in pass/ that owns its shader, its buffers and its
 * colours. [SkyRenderer.draw] is the list of them, back to front. To change how something looks,
 * open its pass; to add something, write a pass and put it in the list (docs/How-to-change-things.md
 * has a worked example).
 *
 * Everything static is uploaded once in [SkyRenderer.init]; per frame only a few settings, the
 * planets and the labels change, which keeps it smooth on modest phones.
 */
package io.github.lionblaze55.zenith.render

import io.github.lionblaze55.zenith.astro.BodyState
import io.github.lionblaze55.zenith.astro.Ephemeris
import io.github.lionblaze55.zenith.astro.Frames
import io.github.lionblaze55.zenith.astro.Mat3
import io.github.lionblaze55.zenith.astro.Observer
import io.github.lionblaze55.zenith.astro.Time
import io.github.lionblaze55.zenith.data.SkyCatalog
import io.github.lionblaze55.zenith.objects.SkyObjects
import io.github.lionblaze55.zenith.render.pass.ArtPass
import io.github.lionblaze55.zenith.render.pass.BodyPass
import io.github.lionblaze55.zenith.render.pass.GroundPass
import io.github.lionblaze55.zenith.render.pass.LabelPass
import io.github.lionblaze55.zenith.render.pass.LinePass
import io.github.lionblaze55.zenith.render.pass.MarkerPass
import io.github.lionblaze55.zenith.render.pass.Painter
import io.github.lionblaze55.zenith.render.pass.SkyPass
import io.github.lionblaze55.zenith.render.pass.StarPass
import io.github.lionblaze55.zenith.render.pass.StarSpherePass
import io.github.lionblaze55.zenith.render.pass.StreakPass
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** Draws frames with [gl]. Call [init], then [resize], then [draw] for every frame, all on the GL thread. */
class SkyRenderer(
    private val gl: Gl,
    private val platform: SkyPlatform,
    private val catalog: SkyCatalog,
    /** Screen density: pixels per dp. */
    private val density: Float,
    /** Label size to start with; later changes come in with Look.labelScale. */
    private val labelScale: Float = 1f,
) {
    /** What the last frame showed. May be read from any thread. */
    @Volatile var lastFrame: FrameOutput? = null
        private set

    private val objects = SkyObjects(catalog)
    private var passes: Passes? = null
    private var width = 1
    private var height = 1

    /** Everything that lives on the GPU. */
    private inner class Passes {
        private val paint = Painter(gl, density)
        private val textures = Textures(gl, platform)
        val detail = DetailMaps(gl, platform, textures)
        val sky = SkyPass(paint, textures)
        val art = ArtPass(paint, textures, catalog, platform)
        val lines = LinePass(paint, catalog)
        val markers = MarkerPass(paint, catalog, objects)
        val stars = StarPass(paint, catalog)
        val streaks = StreakPass(paint, catalog)
        val spheres = StarSpherePass(paint)
        val bodies = BodyPass(paint, textures, detail, stars, spheres)
        val ground = GroundPass(paint)
        val labels = LabelPass(paint, textures, catalog, platform, labelScale)
    }

    /** Builds everything. Call on the GL thread once a context exists (and again after it's lost). */
    fun init() {
        passes = Passes()
    }

    /** The size of the screen in pixels. Call whenever it changes. */
    fun resize(w: Int, h: Int) {
        width = max(w, 1)
        height = max(h, 1)
    }

    /** True while something is still loading or settling, so the next frame will look different. */
    val loadingDetail: Boolean get() = passes?.run { art.loading || detail.busy || labels.waiting } ?: false

    /** The names in the last frame, for tests. */
    internal val namesShown: Set<String> get() = passes?.labels?.shown.orEmpty()
    internal val namesWaiting: Boolean get() = passes?.labels?.waiting == true

    /** Draws one frame. Call on the GL thread. */
    fun draw(input: FrameInput) {
        val p = passes ?: return
        p.art.update()
        p.detail.update()
        p.labels.resize(input.look.labelScale)

        updatePositions(input)
        val f = Frame(input, world, bodies, width, height, density, objects)

        gl.viewport(0, 0, width, height)
        p.sky.draw(f)
        p.art.draw(f)
        p.lines.draw(f)
        p.markers.drawDeepSky(f)
        p.stars.draw(f)
        p.streaks.draw(f)
        p.spheres.drawCloseUp(f)
        p.bodies.draw(f)
        p.ground.draw(f)
        p.markers.drawGuide(f)
        p.markers.drawSelection(f)
        p.labels.draw(f)

        lastFrame = FrameOutput(f.proj, bodies, f.starLimit)
    }

    // ---- Where things are ----

    /** J2000 -> horizon, for this frame. */
    private var world = Mat3.IDENTITY
    private var bodies: List<BodyState> = emptyList()
    /** The time and place [bodies] was worked out for. */
    private var bodiesAt = 0L
    private var bodiesFrom: Observer? = null

    private fun updatePositions(input: FrameInput) {
        world = Frames.worldMatrix(Time.jdUt(input.epochMs), input.observer.lat, input.observer.lon)
        // The sky turns every frame, but the Sun, Moon and planets barely move against the stars
        // (the Moon, the fastest, half an arcsecond a second). Working them out is the slow part,
        // so only do it when the Moon could have moved a fifth of a pixel, or once a second.
        val arcsecPerPixel = input.fovDeg * 3600 / min(width, height)
        val goodForMs = min(0.2 * arcsecPerPixel / 0.5 * 1000, 1000.0)
        if (bodies.isEmpty() || input.observer != bodiesFrom || abs(input.epochMs - bodiesAt) > goodForMs) {
            bodies = Ephemeris.all(Time.jdUt(input.epochMs), input.observer)
            bodiesAt = input.epochMs
            bodiesFrom = input.observer
        }
    }
}

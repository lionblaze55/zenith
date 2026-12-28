/*
 * Everything the passes need to know about one frame, worked out once from the FrameInput: where
 * the Sun, Moon and planets are, how bright the sky is, how faint the stars go. Every pass's draw
 * function gets one, called f.
 *
 * If two passes need the same number, it belongs here.
 */
package io.github.lionblaze55.zenith.render

import io.github.lionblaze55.zenith.astro.Body
import io.github.lionblaze55.zenith.astro.BodyState
import io.github.lionblaze55.zenith.astro.Mat3
import io.github.lionblaze55.zenith.astro.RAD
import io.github.lionblaze55.zenith.objects.SkyObject
import io.github.lionblaze55.zenith.objects.SkyObjects
import io.github.lionblaze55.zenith.objects.StarPhysics
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min

/** What the last frame showed, for the UI: tapping, markers and readouts. */
class FrameOutput(
    /** From sky to screen and back, exactly as it was drawn. */
    val projector: Projector,
    /** The Sun, Moon and planets as they were drawn. */
    val bodies: List<BodyState>,
    /** Faintest star magnitude drawn. */
    val limitMag: Double,
)

/** [width] and [height] are in pixels, [density] is pixels per dp. */
internal class Frame(
    val input: FrameInput,
    /** J2000 -> horizon. */
    val world: Mat3,
    val bodies: List<BodyState>,
    val width: Int,
    val height: Int,
    val density: Float,
    objects: SkyObjects,
) {
    val layers = input.layers
    val look = input.look
    val fov = input.fovDeg
    /** The shorter side of the screen, pixels. */
    val short = min(width, height)
    /** From sky to screen and back. */
    val proj = Projector(world, input.view, fov, width, height, layers.refraction)
    /** 1 in night vision, for the uNight uniform. */
    val night = if (look.nightMode) 1f else 0f

    val sun = bodies.first { it.body == Body.SUN }
    val moon = bodies.first { it.body == Body.MOON }
    /** Directions in the horizon frame (without refraction). */
    val sunHorizon = world * sun.dir
    val moonHorizon = world * moon.dir
    /** The Sun's real altitude, degrees. */
    val sunAlt = sunHorizon.lat() * RAD
    /** The Sun's altitude as far as the sky's brightness goes: without an atmosphere it's always night. */
    val skySunAlt = if (layers.atmosphere) sunAlt else -90.0
    /** How much moonlight there is, 0..1: a full Moon well up is 1. */
    val moonGlow = if (layers.atmosphere) moon.illuminated * smoothstep(-4.0, 12.0, moonHorizon.lat() * RAD) else 0.0
    /** Town light, 0..1. */
    val pollution = if (layers.atmosphere) look.lightPollution else 0f
    /** 0 at night, 1 in full daylight. */
    val day = smoothstep(-6.0, 6.0, skySunAlt)

    /** Faintest star magnitude shown. */
    val starLimit = limitingMagnitude()
    /** Faintest deep-sky object marked: only the showpieces in a wide view, many more zoomed in. */
    val deepSkyLimit = min(starLimit - 1.0, 4.6 + 4.2 * log10((90.0 / fov).coerceAtLeast(0.5)))

    val selectedStar = (input.selection as? SkyObject.Star)?.index
    val selectedConstellation = (input.selection as? SkyObject.ConstellationObj)?.abbr

    // ---- Zoomed in on a star ----

    /** The star we're zoomed in on, if any. The rest of the sky fades away around it. */
    val closeUp: CloseUp? = selectedStar?.let { closeUp(it, objects) }
    /** How much of the rest of the sky is left, 1..0. */
    val keep = 1 - (closeUp?.amount ?: 0.0)
    /** Lines and drawings: fainter by day and near a close-up. */
    val lineFade = ((1 - 0.65 * day) * keep * keep).toFloat()

    /** A star seen as a sphere: [amount] 0..1 how far in we are, [at] and [radius] in pixels. */
    class CloseUp(val physics: StarPhysics, val amount: Double, val at: Pt, val radius: Double)

    private fun closeUp(star: Int, objects: SkyObjects): CloseUp? {
        val start = Framing.STAR_SPHERE_FOV
        val complete = Framing.STAR_FULL_FOV
        if (fov >= start) return null
        val at = proj.screen(objects.catalog.stars.dir(star)) ?: return null
        // Zooming feels steady when the field of view shrinks by the same factor each second, hence ln.
        val zoom = smoothstep(0.0, 1.0, (ln(start) - ln(fov)) / (ln(start) - ln(complete)))
        val offCentre = hypot(at.x - width / 2.0, at.y - height / 2.0)
        val amount = zoom * (1 - smoothstep(short * 0.45, short * 0.7, offCentre))   // allows for sitting above the card
        if (amount <= 0.0) return null
        val physics = objects.starPhysics(star)
        return CloseUp(physics, amount, at, max(short * Framing.starDiscFraction(physics.radius, fov), 4.0 * density))
    }

    // ---- How faint the stars go ----

    /**
     * About 6.4 for a wide view of a dark sky (what eyes see), deeper as you zoom (like
     * binoculars), and much less in twilight, moonlight and town light.
     */
    private fun limitingMagnitude(): Double {
        // The catalog ends at 9.5, so there's no point going deeper than 6.4 + 3.4.
        val zoom = min(2.6 * log10((100.0 / fov).coerceAtLeast(1.0)), 3.4)
        val night = 6.4 + zoom - 2.2 * pollution - 1.1 * moonGlow
        // By the time the Sun is 4 degrees down, only stars to about magnitude 1.7 are left.
        val dusk = smoothstep(-18.0, -4.0, skySunAlt)
        val twilight = night - dusk * (night - 1.2) * 0.9
        // In daylight: -1.2, which leaves Venus and Jupiter.
        val daylight = smoothstep(-4.0, 4.0, skySunAlt)
        return twilight * (1 - daylight) - 1.2 * daylight
    }
}

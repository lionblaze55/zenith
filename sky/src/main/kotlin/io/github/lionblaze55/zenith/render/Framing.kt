/*
 * How big things are shown when you zoom in on them. Zoom uses these to pick a field of view,
 * and the renderer to size a star's sphere, so what you fly to always fits the screen.
 *
 * "Fraction" here is always a radius as a share of the screen's shorter side: at 0.5 the object
 * would touch both edges.
 */
package io.github.lionblaze55.zenith.render

import io.github.lionblaze55.zenith.astro.Body
import io.github.lionblaze55.zenith.astro.BodyState
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

object Framing {
    /** Zooming in on a star, its sphere starts to show at this field of view (degrees)... */
    const val STAR_SPHERE_FOV = 0.4
    /** ...and here there's nothing else left on screen. */
    const val STAR_FULL_FOV = 0.02

    private const val EARTH_RADIUS_KM = 6371.0
    /** Fraction the sphere of a star of [starSize] 1 has at [STAR_FULL_FOV]. */
    private const val STAR_FULL_FRACTION = 0.28
    /** How fast the sphere grows: at 1 it would double each time the field of view halves. */
    private const val STAR_GROWTH = 0.8

    /**
     * The fraction a star's sphere has at a field of view of [fovDeg]. It grows as you zoom in, and
     * giants come out bigger than dwarfs. (Real stars are far too small to see as discs; this is a
     * picture of the star, scaled so you can look at it.) [radiusSun]: the star's radius in Suns.
     */
    fun starDiscFraction(radiusSun: Double, fovDeg: Double): Double =
        STAR_FULL_FRACTION * (STAR_FULL_FOV / fovDeg).pow(STAR_GROWTH) * starSize(radiusSun)

    /** The fraction a star has when Zoom frames it: more for bigger stars, so Betelgeuse lands far bigger than Sirius. */
    fun starFrameFraction(radiusSun: Double): Double = (0.10 + 0.045 * log10(max(radiusSun, 0.01))).coerceIn(0.07, 0.24)

    /** The field of view at which a star's sphere has [fraction]: [starDiscFraction] solved for the field of view. */
    fun starFrameFov(radiusSun: Double, fraction: Double = starFrameFraction(radiusSun)): Double =
        STAR_FULL_FOV / (fraction / (STAR_FULL_FRACTION * starSize(radiusSun))).pow(1 / STAR_GROWTH)

    /** The field of view that frames the Sun, Moon or a planet, by its real radius: Jupiter lands bigger than Mercury. */
    fun bodyFrameFov(b: BodyState): Double {
        val bySize = (0.12 + 0.07 * log10(b.body.radiusKm / EARTH_RADIUS_KM)).coerceIn(0.07, 0.28)
        // Saturn's rings reach 2.35 times its radius and must fit too.
        val fraction = if (b.body == Body.SATURN) min(bySize, 0.42 / 2.35) else bySize
        return b.radiusDeg / fraction
    }

    /** Real stars range from a hundredth of the Sun to a thousand Suns; this squeezes that into 0.35..1.25. */
    private fun starSize(radiusSun: Double) = (0.55 + 0.22 * log10(max(radiusSun, 0.01))).coerceIn(0.35, 1.25)
}

/*
 * How big things are shown when you zoom in on them. Zoom uses these to pick a field of view,
 * and the renderer to size a star's sphere, so what you fly to always fits the screen.
 */
package io.github.lionblaze55.zenith.render

import io.github.lionblaze55.zenith.astro.Body
import io.github.lionblaze55.zenith.astro.BodyState
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

object Framing {
    private const val EARTH_RADIUS_KM = 6371.0

    /**
     * Radius of a star's sphere as a fraction of the screen's shorter side, at a field of view of
     * [fovDeg]. It grows as you zoom in, and giants come out bigger than dwarfs. (Real stars are
     * far too small to see as discs; this is a picture of the star, scaled so you can look at it.)
     */
    fun starDiscFraction(radiusSun: Double, fovDeg: Double): Double = 0.28 * (0.02 / fovDeg).pow(0.8) * starSize(radiusSun)

    /**
     * How much of the screen (radius, as a fraction of the shorter side) a star fills when Zoom
     * frames it: more for bigger stars, so Betelgeuse lands far bigger than Sirius.
     */
    fun starFrameFraction(radiusSun: Double): Double = (0.10 + 0.045 * log10(max(radiusSun, 0.01))).coerceIn(0.07, 0.24)

    /** The field of view at which a star's sphere is [fraction] of the shorter side in radius. */
    fun starFrameFov(radiusSun: Double, fraction: Double = starFrameFraction(radiusSun)): Double =
        0.02 / (fraction / (0.28 * starSize(radiusSun))).pow(1.25)

    /** The field of view that frames the Sun, Moon or a planet, by its real radius: Jupiter lands bigger than Mercury. */
    fun bodyFrameFov(b: BodyState): Double {
        val bySize = (0.12 + 0.07 * log10(b.body.radiusKm / EARTH_RADIUS_KM)).coerceIn(0.07, 0.28)
        // Saturn's rings reach 2.3 times its radius and must fit too.
        return b.radiusDeg / if (b.body == Body.SATURN) min(bySize, 0.42 / 2.35) else bySize
    }

    private fun starSize(radiusSun: Double) = (0.55 + 0.22 * log10(max(radiusSun, 0.01))).coerceIn(0.35, 1.25)
}

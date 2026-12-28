/*
 * One colour scale for stars, used everywhere a star is drawn: the dots in the sky, the Sun's
 * disc and the little picture on the object card. So Betelgeuse is the same orange in all of
 * them.
 */
package io.github.lionblaze55.zenith.render

import io.github.lionblaze55.zenith.objects.StarPhysics

object StarColour {
    // Temperature in kelvin to red, green, blue. Richer than true black-body colours (which look nearly white for anything
    // between 4,500 and 8,000 K), the way photographs and space art show stars.
    private val SCALE = listOf(
        2400.0 to floatArrayOf(1f, 0.32f, 0.10f), 3200.0 to floatArrayOf(1f, 0.45f, 0.16f),
        4000.0 to floatArrayOf(1f, 0.58f, 0.22f), 5000.0 to floatArrayOf(1f, 0.68f, 0.28f),
        5800.0 to floatArrayOf(1f, 0.79f, 0.38f), 6800.0 to floatArrayOf(1f, 0.90f, 0.66f),
        8000.0 to floatArrayOf(0.95f, 0.95f, 1f), 10000.0 to floatArrayOf(0.80f, 0.87f, 1f),
        15000.0 to floatArrayOf(0.66f, 0.77f, 1f), 30000.0 to floatArrayOf(0.55f, 0.67f, 1f),
    )

    /** Red, green and blue for a surface at [kelvin], each 0..1 with the brightest at 1. */
    fun of(kelvin: Double): FloatArray {
        if (kelvin <= SCALE.first().first) return SCALE.first().second.copyOf()
        for (i in 1 until SCALE.size) {
            val (hotter, hotterColour) = SCALE[i]
            if (kelvin <= hotter) {
                val (cooler, coolerColour) = SCALE[i - 1]
                val between = ((kelvin - cooler) / (hotter - cooler)).toFloat()
                return FloatArray(3) { coolerColour[it] + (hotterColour[it] - coolerColour[it]) * between }
            }
        }
        return SCALE.last().second.copyOf()
    }

    /**
     * The colour of a point of light in the sky: the same hue as [of], a little paler, since a
     * star seen with the eye is a tiny bright point. The star shader gives bright stars back
     * more of their colour.
     */
    private fun point(kelvin: Double): FloatArray {
        val colour = of(kelvin)
        val keep = 0.72f   // the rest is white
        return FloatArray(3) { 1 - keep + keep * colour[it] }
    }

    /** The colour of a star's dot, for its catalog B-V colour index. */
    fun ofBv(bv: Float): FloatArray = point(StarPhysics.temperatureFromBv(bv.coerceIn(-0.4f, 2.0f).toDouble()))
}

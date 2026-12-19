/*
 * One colour scale for stars, used everywhere a star is drawn: the dots in the sky, the Sun's
 * disc, the little picture on the object card and the close-up. So Betelgeuse is the same
 * orange in all of them.
 */
package io.github.lionblaze55.zenith.render

import io.github.lionblaze55.zenith.closeup.StarPhysics

object StarColour {
    // By temperature. Richer than true black-body colours (which look nearly white for anything
    // between 4,500 and 8,000 K), the way photographs and space art show stars.
    private val SCALE = listOf(
        2400.0 to floatArrayOf(1f, 0.32f, 0.10f), 3200.0 to floatArrayOf(1f, 0.45f, 0.16f),
        4000.0 to floatArrayOf(1f, 0.58f, 0.22f), 5000.0 to floatArrayOf(1f, 0.68f, 0.28f),
        5800.0 to floatArrayOf(1f, 0.79f, 0.38f), 6800.0 to floatArrayOf(1f, 0.90f, 0.66f),
        8000.0 to floatArrayOf(0.95f, 0.95f, 1f), 10000.0 to floatArrayOf(0.80f, 0.87f, 1f),
        15000.0 to floatArrayOf(0.66f, 0.77f, 1f), 30000.0 to floatArrayOf(0.55f, 0.67f, 1f),
    )

    /** Full colour for a surface at [kelvin], each channel 0..1 with the brightest at 1. */
    fun of(kelvin: Double): FloatArray {
        if (kelvin <= SCALE.first().first) return SCALE.first().second.copyOf()
        for (i in 1 until SCALE.size) {
            val (t1, c1) = SCALE[i]
            if (kelvin <= t1) {
                val (t0, c0) = SCALE[i - 1]
                val f = ((kelvin - t0) / (t1 - t0)).toFloat()
                return FloatArray(3) { c0[it] + (c1[it] - c0[it]) * f }
            }
        }
        return SCALE.last().second.copyOf()
    }

    /**
     * The colour of a point of light in the sky: the same hue as [of], a little paler, since a
     * star seen with the eye is a tiny bright point. The star shader gives bright stars back
     * more of their colour.
     */
    fun point(kelvin: Double, keep: Float = 0.72f): FloatArray {
        val c = of(kelvin)
        return FloatArray(3) { 1 - keep + keep * c[it] }
    }

    /** Temperature for a catalogue B-V colour index. */
    fun kelvinFromBv(bv: Float): Double = StarPhysics.temperatureFromBv(bv.coerceIn(-0.4f, 2.0f).toDouble())

    /** sRGB 0xRRGGBB for UI drawing. */
    fun argb(kelvin: Double): Int {
        val c = of(kelvin)
        return (0xFF shl 24) or ((c[0] * 255).toInt() shl 16) or ((c[1] * 255).toInt() shl 8) or (c[2] * 255).toInt()
    }
}

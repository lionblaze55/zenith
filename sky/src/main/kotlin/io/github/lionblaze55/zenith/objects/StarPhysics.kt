/*
 * What a star is physically like, worked out from what the catalog tells us: its apparent
 * brightness, distance, colour (B-V) and spectral type. The object card's description,
 * temperature and size come from here, and so does the star's colour in the sky.
 *
 *   temperature   from B-V (Ballesteros 2012), or the spectral class if there's no colour
 *   luminosity    absolute magnitude from brightness and distance, plus the bolometric
 *                 correction for its temperature (Flower 1996, as corrected by Torres 2010)
 *   radius        Stefan-Boltzmann: L = 4πR²σT⁴, so R/R☉ = √(L/L☉) · (T☉/T)²
 *   mass          rough, from the luminosity class (only shown as "about")
 *
 * Without a distance, the luminosity class's typical values are used instead.
 */
package io.github.lionblaze55.zenith.objects

import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sqrt

/** How a star's light is made, which decides how its surface looks. */
enum class StarClass(val label: String) {
    MAIN_SEQUENCE("main-sequence star"),
    SUBGIANT("subgiant"),
    GIANT("giant"),
    BRIGHT_GIANT("bright giant"),
    SUPERGIANT("supergiant"),
    WHITE_DWARF("white dwarf"),
}

data class StarPhysics(
    /** Surface temperature, kelvin. */
    val temperature: Double,
    /** Luminosity in Suns. */
    val luminosity: Double,
    /** Radius in Suns. */
    val radius: Double,
    /** Very rough mass in Suns. */
    val mass: Double,
    val starClass: StarClass,
    /** True if worked out from a measured distance; false if typical values were assumed. */
    val measured: Boolean,
    /** Seed for the surface pattern, so each star always looks the same. */
    val seed: Int,
) {
    companion object {
        const val SUN_TEMPERATURE = 5772.0
        /** Absolute bolometric magnitude of the Sun (IAU 2015). */
        const val SUN_MBOL = 4.74

        val SUN = StarPhysics(SUN_TEMPERATURE, 1.0, 1.0, 1.0, StarClass.MAIN_SEQUENCE, true, 1)

        /** Temperature from B-V (Ballesteros 2012). */
        fun temperatureFromBv(bv: Double): Double {
            val b = bv.coerceIn(-0.4, 2.2)
            return 4600.0 * (1 / (0.92 * b + 1.7) + 1 / (0.92 * b + 0.62))
        }

        /** Typical temperature for a spectral class letter and subclass digit. */
        fun temperatureFromSpectral(spectral: String): Double? {
            val s = spectral.trim().uppercase()
            if (s.isEmpty()) return null
            val sub = s.drop(1).takeWhile { it.isDigit() || it == '.' }.toDoubleOrNull() ?: 5.0
            val (hot, cool) = when (s[0]) {
                'O' -> 45000.0 to 31000.0
                'B' -> 30000.0 to 10500.0
                'A' -> 10000.0 to 7500.0
                'F' -> 7300.0 to 6100.0
                'G' -> 6000.0 to 5300.0
                'K' -> 5200.0 to 3900.0
                'M' -> 3800.0 to 2400.0
                else -> return null
            }
            return hot + (cool - hot) * (sub / 10).coerceIn(0.0, 1.0)
        }

        /** The class a spectral type like "M2Ib" gives, or null if it doesn't say. */
        fun classOf(spectral: String): StarClass? {
            val s = spectral.trim()
            if (s.startsWith("D")) return StarClass.WHITE_DWARF
            val rest = s.drop(1).dropWhile { it.isDigit() || it == '.' || it == ' ' || it == '-' || it == '/' }
            return when {
                rest.startsWith("III") -> StarClass.GIANT
                rest.startsWith("II") -> StarClass.BRIGHT_GIANT
                rest.startsWith("IV") -> StarClass.SUBGIANT
                rest.startsWith("I") -> StarClass.SUPERGIANT   // Ia, Ib, Iab
                rest.startsWith("V") -> StarClass.MAIN_SEQUENCE
                else -> null
            }
        }

        /**
         * Bolometric correction for a temperature (Flower 1996 with the coefficients corrected by
         * Torres 2010). Adds the light a V-band magnitude misses: infrared for cool stars,
         * ultraviolet for hot ones.
         */
        fun bolometricCorrection(t: Double): Double {
            val x = log10(t.coerceIn(2000.0, 60000.0))
            return when {
                x < 3.70 -> -0.190537291496456e5 + 0.155144866764412e5 * x - 0.421278819301717e4 * x * x +
                    0.381476328422343e3 * x * x * x
                x < 3.90 -> -0.370510203809015e5 + 0.385672629965804e5 * x - 0.150651486316025e5 * x * x +
                    0.261724637119416e4 * x * x * x - 0.170623810323864e3 * x * x * x * x
                else -> -0.118115450538963e6 + 0.137145973583929e6 * x - 0.636233812100225e5 * x * x +
                    0.147412923562646e5 * x * x * x - 0.170587278406872e4 * x * x * x * x +
                    0.788731721804990e2 * x * x * x * x * x
            }
        }

        /**
         * A star from catalog values: apparent magnitude [mag], B-V [bv] (NaN if unknown),
         * distance in parsecs (null if unknown) and spectral type.
         */
        fun fromCatalog(mag: Double, bv: Double, distancePc: Double?, spectral: String, seed: Int): StarPhysics {
            val cls = classOf(spectral) ?: StarClass.MAIN_SEQUENCE
            // Colour and spectral type both measure temperature; where we have both, use their
        // geometric mean (a single B-V can be thrown off by dust or variability).
        val tBv = if (!bv.isNaN()) temperatureFromBv(bv) else null
        val tSp = temperatureFromSpectral(spectral)
        var t = when {
            tBv != null && tSp != null -> sqrt(tBv * tSp)
            else -> tBv ?: tSp ?: 5800.0
        }
            if (cls == StarClass.WHITE_DWARF) {
            // White dwarf types carry the temperature: DA2 means about 50,400 / 2 K.
            val n = spectral.drop(2).takeWhile { it.isDigit() || it == '.' }.toDoubleOrNull()
            if (n != null && n > 0) t = 50400.0 / n
        }
            val measured = distancePc != null && distancePc > 0 && distancePc < 20000
            val lum = if (measured) {
                val absMag = mag + 5 - 5 * log10(distancePc)
                val mbol = absMag + bolometricCorrection(t)
                10.0.pow(-0.4 * (mbol - SUN_MBOL))
            } else typicalLuminosity(cls, t)
            var r = sqrt(lum) * (SUN_TEMPERATURE / t).pow(2)
            r = r.coerceIn(0.005, 2500.0)
            val mass = when (cls) {
                StarClass.WHITE_DWARF -> 0.6
                StarClass.MAIN_SEQUENCE -> lum.pow(1 / 3.5).coerceIn(0.08, 120.0)
                StarClass.SUBGIANT -> (lum.pow(1 / 3.5) * 0.9).coerceIn(0.8, 8.0)
                StarClass.GIANT -> (1.5 + log10(maxOf(lum, 1.0))).coerceIn(0.8, 8.0)
                StarClass.BRIGHT_GIANT -> (3 + 2 * log10(maxOf(lum, 1.0))).coerceIn(3.0, 15.0)
                StarClass.SUPERGIANT -> (5 + 3 * log10(maxOf(lum, 1.0))).coerceIn(8.0, 60.0)
            }
            return StarPhysics(t, lum, r, mass, cls, measured, seed)
        }

        /** A rough luminosity for a class and temperature when the distance is unknown. */
        private fun typicalLuminosity(cls: StarClass, t: Double): Double {
            val ms = (t / SUN_TEMPERATURE).pow(6.5)   // main sequence, roughly
            return when (cls) {
                StarClass.MAIN_SEQUENCE -> ms
                StarClass.SUBGIANT -> ms * 3
                StarClass.GIANT -> maxOf(50.0, ms * 30)
                StarClass.BRIGHT_GIANT -> maxOf(800.0, ms * 300)
                StarClass.SUPERGIANT -> maxOf(20000.0, ms * 3000)
                StarClass.WHITE_DWARF -> 0.003
            }
        }

        /** "Red", "Orange", "Yellow", "Yellow-white", "White", "Blue-white", "Blue" for a temperature. */
        fun colourName(t: Double): String = when {
            t < 3700 -> "Red"
            t < 5200 -> "Orange"
            t < 6000 -> "Yellow"
            t < 7500 -> "Yellow-white"
            t < 10000 -> "White"
            t < 30000 -> "Blue-white"
            else -> "Blue"
        }
    }

    /** A short description, like "Red supergiant". */
    val description: String get() = "${colourName(temperature)} ${starClass.label}"
}

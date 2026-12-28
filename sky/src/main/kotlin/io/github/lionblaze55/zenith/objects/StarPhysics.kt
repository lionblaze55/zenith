/*
 * What a star is physically like, worked out from what the catalog tells us: its apparent
 * brightness, distance, colour (B-V) and spectral type. The object card's description,
 * temperature and size come from here, and so does the star's colour in the sky.
 *
 *   temperature   from B-V (Ballesteros 2012), or the spectral class if there's no colour
 *   luminosity    absolute magnitude from brightness and distance, plus the bolometric
 *                 correction for its temperature (Flower 1996, as corrected by Torres 2010)
 *   radius        Stefan-Boltzmann: L = 4πR²σT⁴, so R/R☉ = √(L/L☉) · (T☉/T)²
 *
 * Without a distance, the luminosity class's typical values are used instead.
 */
package io.github.lionblaze55.zenith.objects

import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * A star's stage of life, from the Roman numeral in its spectral type. Decides what its card calls
 * it and how the sphere you see when you zoom in looks.
 */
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
    val starClass: StarClass,
    /** Seed for the surface pattern, so each star always looks the same. */
    val seed: Int,
) {
    companion object {
        const val SUN_TEMPERATURE = 5772.0
        /** Absolute bolometric magnitude of the Sun (IAU 2015). */
        const val SUN_MBOL = 4.74

        val SUN = StarPhysics(SUN_TEMPERATURE, 1.0, 1.0, StarClass.MAIN_SEQUENCE, 1)

        /** Temperature from B-V (Ballesteros 2012). */
        fun temperatureFromBv(bv: Double): Double {
            val b = bv.coerceIn(-0.4, 2.2)
            return 4600.0 * (1 / (0.92 * b + 1.7) + 1 / (0.92 * b + 0.62))
        }

        /** Typical temperature for a spectral class letter and subclass digit. */
        fun temperatureFromSpectral(spectral: String): Double? {
            val s = spectral.trim().uppercase()
            // "K1.5III": letter K, subclass 1.5 (0 is the hot end of the letter, 9 the cool end).
            val subclass = s.drop(1).takeWhile { it.isDigit() || it == '.' }.toDoubleOrNull() ?: 5.0
            val (hot, cool) = when (s.firstOrNull()) {
                'O' -> 45000.0 to 31000.0
                'B' -> 30000.0 to 10500.0
                'A' -> 10000.0 to 7500.0
                'F' -> 7300.0 to 6100.0
                'G' -> 6000.0 to 5300.0
                'K' -> 5200.0 to 3900.0
                'M' -> 3800.0 to 2400.0
                else -> return null
            }
            return hot + (cool - hot) * (subclass / 10).coerceIn(0.0, 1.0)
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
            val x = log10(t.coerceIn(2000.0, 60_000.0))
            // The coefficients as published.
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
         * distance in parsecs (null if unknown) and spectral type ("" if unknown).
         */
        fun fromCatalog(mag: Double, bv: Double, distancePc: Double?, spectral: String, seed: Int): StarPhysics {
            val starClass = classOf(spectral) ?: StarClass.MAIN_SEQUENCE
            val temperature = temperature(bv, spectral, starClass)
            // Distances beyond 20,000 parsecs are the catalog's way of saying "too far to measure".
            val luminosity = if (distancePc != null && distancePc > 0 && distancePc < 20_000) {
                val absoluteMag = mag + 5 - 5 * log10(distancePc)
                val bolometricMag = absoluteMag + bolometricCorrection(temperature)
                10.0.pow(-0.4 * (bolometricMag - SUN_MBOL))
            } else typicalLuminosity(starClass, temperature)
            val radius = sqrt(luminosity) * (SUN_TEMPERATURE / temperature).pow(2)
            return StarPhysics(temperature, luminosity, radius.coerceIn(0.005, 2500.0), starClass, seed)
        }

        private fun temperature(bv: Double, spectral: String, starClass: StarClass): Double {
            if (starClass == StarClass.WHITE_DWARF) {
                // White dwarf types carry the temperature: DA2 means 50,400 / 2 K.
                val n = spectral.drop(2).takeWhile { it.isDigit() || it == '.' }.toDoubleOrNull()
                if (n != null && n > 0) return 50_400.0 / n
            }
            // Colour and spectral type both measure temperature; where we have both, use their
            // geometric mean (a single B-V can be thrown off by dust or variability).
            val byColour = if (!bv.isNaN()) temperatureFromBv(bv) else null
            val byType = temperatureFromSpectral(spectral)
            return if (byColour != null && byType != null) sqrt(byColour * byType) else byColour ?: byType ?: 5800.0
        }

        /** A rough luminosity for a class and temperature when the distance is unknown. */
        private fun typicalLuminosity(starClass: StarClass, temperature: Double): Double {
            val mainSequence = (temperature / SUN_TEMPERATURE).pow(6.5)
            return when (starClass) {
                StarClass.MAIN_SEQUENCE -> mainSequence
                StarClass.SUBGIANT -> mainSequence * 3
                StarClass.GIANT -> maxOf(50.0, mainSequence * 30)
                StarClass.BRIGHT_GIANT -> maxOf(800.0, mainSequence * 300)
                StarClass.SUPERGIANT -> maxOf(20_000.0, mainSequence * 3000)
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

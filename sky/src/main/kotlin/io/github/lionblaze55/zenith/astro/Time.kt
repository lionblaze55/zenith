/*
 * Time scales. The app works in Unix milliseconds; the formulas want Julian days.
 *
 *   UT  (Universal Time)    follows the Earth's rotation; used for sidereal time.
 *   TT  (Terrestrial Time)  the smooth time the planet and Moon theories use. TT = UT + ΔT.
 *
 * ΔT is about 69 seconds today. It only matters for the Moon (it moves its own width in about
 * an hour) and for dates far in the past or future, where it grows to hours.
 */
package io.github.lionblaze55.zenith.astro

import kotlin.math.floor

object Time {
    /** Julian day of the Unix epoch (1970-01-01 00:00 UT). */
    const val JD_UNIX_EPOCH = 2440587.5

    /** Julian day of J2000.0 (2000-01-01 12:00 TT), the reference epoch for star positions. */
    const val J2000 = 2451545.0

    const val MS_PER_DAY = 86_400_000.0

    /** Julian day (UT) for a time in Unix milliseconds. */
    fun jdUt(epochMs: Long): Double = epochMs / MS_PER_DAY + JD_UNIX_EPOCH

    /** Unix milliseconds for a Julian day (UT). */
    fun epochMs(jdUt: Double): Long = Math.round((jdUt - JD_UNIX_EPOCH) * MS_PER_DAY)

    /** Decimal year for a Julian day, close enough for ΔT. */
    fun decimalYear(jd: Double): Double = 2000.0 + (jd - J2000) / 365.25

    /**
     * ΔT = TT - UT in seconds, from the polynomials of Espenak and Meeus (NASA eclipse pages),
     * with the long-term parabola outside 1860-2150.
     */
    fun deltaT(jdUt: Double): Double {
        val y = decimalYear(jdUt)
        return when {
            y < 1860 || y >= 2150 -> { val u = (y - 1820) / 100; -20 + 32 * u * u }
            y < 1900 -> {
                val t = y - 1860
                7.62 + 0.5737 * t - 0.251754 * t * t + 0.01680668 * t * t * t - 0.0004473624 * t * t * t * t + t * t * t * t * t / 233174
            }
            y < 1920 -> { val t = y - 1900; -2.79 + 1.494119 * t - 0.0598939 * t * t + 0.0061966 * t * t * t - 0.000197 * t * t * t * t }
            y < 1941 -> { val t = y - 1920; 21.20 + 0.84493 * t - 0.076100 * t * t + 0.0020936 * t * t * t }
            y < 1961 -> { val t = y - 1950; 29.07 + 0.407 * t - t * t / 233 + t * t * t / 2547 }
            y < 1986 -> { val t = y - 1975; 45.45 + 1.067 * t - t * t / 260 - t * t * t / 718 }
            y < 2005 -> {
                val t = y - 2000
                63.86 + 0.3345 * t - 0.060374 * t * t + 0.0017275 * t * t * t + 0.000651814 * t * t * t * t +
                    0.00002373599 * t * t * t * t * t
            }
            y < 2050 -> { val t = y - 2000; 62.92 + 0.32217 * t + 0.005589 * t * t }
            else -> { val u = (y - 1820) / 100; -20 + 32 * u * u - 0.5628 * (2150 - y) }
        }
    }

    /** Julian day in TT for a Julian day in UT. */
    fun jdTt(jdUt: Double): Double = jdUt + deltaT(jdUt) / 86400.0

    /** Julian centuries of TT since J2000, the "T" in most formulas. */
    fun centuries(jdTt: Double): Double = (jdTt - J2000) / 36525.0

    /** Greenwich mean sidereal time in degrees (IAU 1982), for a Julian day in UT. */
    fun gmst(jdUt: Double): Double {
        val t = (jdUt - J2000) / 36525.0
        return norm360(280.46061837 + 360.98564736629 * (jdUt - J2000) + 0.000387933 * t * t - t * t * t / 38710000.0)
    }

    /** Greenwich apparent sidereal time in degrees: mean sidereal time plus the equation of the equinoxes. */
    fun gast(jdUt: Double): Double {
        val tt = centuries(jdTt(jdUt))
        val n = Frames.nutation(tt)
        return norm360(gmst(jdUt) + n.dPsi * kotlin.math.cos(Frames.meanObliquity(tt) * DEG))
    }

    /** Local apparent sidereal time in degrees for an east longitude in degrees. */
    fun last(jdUt: Double, lonDeg: Double): Double = norm360(gast(jdUt) + lonDeg)

    /** Julian day of the midnight (0h UT) at or before [jd]. */
    fun startOfUtDay(jd: Double): Double = floor(jd - 0.5) + 0.5
}

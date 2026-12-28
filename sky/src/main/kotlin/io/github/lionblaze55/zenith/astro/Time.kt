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

import kotlin.math.cos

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
     * ΔT = TT - UT in seconds, from the polynomials of Espenak and Meeus
     * (https://eclipse.gsfc.nasa.gov/SEhelp/deltatpoly2004.html). Measured values up to 2005, a
     * forecast after that. Outside 1860-2150 it's their long-term parabola.
     */
    fun deltaT(jdUt: Double): Double {
        val year = decimalYear(jdUt)
        fun longTerm() = ((year - 1820) / 100).let { u -> -20 + 32 * u * u }
        return when {
            year < 1860 || year >= 2150 -> longTerm()
            year < 1900 -> polynomial(year - 1860, 7.62, 0.5737, -0.251754, 0.01680668, -0.0004473624, 1 / 233174.0)
            year < 1920 -> polynomial(year - 1900, -2.79, 1.494119, -0.0598939, 0.0061966, -0.000197)
            year < 1941 -> polynomial(year - 1920, 21.20, 0.84493, -0.076100, 0.0020936)
            year < 1961 -> polynomial(year - 1950, 29.07, 0.407, -1 / 233.0, 1 / 2547.0)
            year < 1986 -> polynomial(year - 1975, 45.45, 1.067, -1 / 260.0, -1 / 718.0)
            year < 2005 -> polynomial(year - 2000, 63.86, 0.3345, -0.060374, 0.0017275, 0.000651814, 0.00002373599)
            year < 2050 -> polynomial(year - 2000, 62.92, 0.32217, 0.005589)
            else -> longTerm() - 0.5628 * (2150 - year)
        }
    }

    /** c0 + c1 x + c2 x² + ... */
    private fun polynomial(x: Double, vararg c: Double): Double = c.foldRight(0.0) { coefficient, sum -> sum * x + coefficient }

    /** Julian day in TT for a Julian day in UT. */
    fun jdTt(jdUt: Double): Double = jdUt + deltaT(jdUt) / 86400.0

    /** Julian centuries of TT since J2000, the "T" in most formulas. */
    fun centuries(jdTt: Double): Double = (jdTt - J2000) / 36525.0

    /**
     * Greenwich mean sidereal time in degrees (IAU 1982), for a Julian day in UT: which way the
     * Earth has turned against the stars. It gains about 4 minutes a day on the clock.
     */
    fun gmst(jdUt: Double): Double {
        val t = (jdUt - J2000) / 36525.0
        return norm360(280.46061837 + 360.98564736629 * (jdUt - J2000) + 0.000387933 * t * t - t * t * t / 38710000.0)
    }

    /** Greenwich apparent sidereal time in degrees: mean sidereal time plus the equation of the equinoxes. */
    fun gast(jdUt: Double): Double {
        val tt = centuries(jdTt(jdUt))
        val n = Frames.nutation(tt)
        return norm360(gmst(jdUt) + n.dPsi * cos(Frames.meanObliquity(tt) * DEG))
    }

    /** Local apparent sidereal time in degrees for an east longitude in degrees. */
    fun last(jdUt: Double, lonDeg: Double): Double = norm360(gast(jdUt) + lonDeg)
}

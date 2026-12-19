/*
 * Rotations between the sky frames Zenith uses.
 *
 *   J2000 equatorial   the catalog frame. Stars, the Milky Way and the drawings are stored in it,
 *                      and the planets and Moon are converted into it, so the GPU only ever
 *                      needs one matrix per frame to place everything.
 *   true of date       equatorial frame of the moment: J2000 turned by precession (the slow
 *                      wobble of Earth's axis, 50" a year) and nutation (a small 18.6-year nod).
 *   horizon (ENU)      x = east, y = north, z = up, for an observer at a latitude and a sidereal time.
 *
 * worldMatrix() chains them: J2000 -> horizon. Formulas from Meeus, "Astronomical Algorithms"
 * (2nd ed.), chapters 21, 22 and 13.
 */
package io.github.lionblaze55.zenith.astro

import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.tan

object Frames {
    /** Obliquity of the ecliptic at J2000, degrees. */
    const val OBLIQUITY_J2000 = 23.4392911

    /** Ecliptic (J2000) to equatorial (J2000). */
    val ECLIPTIC_TO_EQUATORIAL: Mat3 = Mat3.rotX(OBLIQUITY_J2000 * DEG)

    /**
     * Equatorial (J2000) to galactic coordinates (Hipparcos definition). Rows are the galactic
     * x (towards the centre), y (direction of rotation) and z (north galactic pole).
     */
    val EQUATORIAL_TO_GALACTIC = Mat3(doubleArrayOf(
        -0.0548755604, -0.8734370902, -0.4838350155,
        0.4941094279, -0.4448296300, 0.7469822445,
        -0.8676661490, -0.1980763734, 0.4559837762,
    ))

    /** Mean obliquity of the ecliptic in degrees, [t] in Julian centuries of TT (Meeus 22.2). */
    fun meanObliquity(t: Double): Double =
        23.0 + 26.0 / 60 + 21.448 / 3600 - (46.8150 * t + 0.00059 * t * t - 0.001813 * t * t * t) / 3600

    /** Nutation in longitude and obliquity, in degrees. */
    data class Nutation(val dPsi: Double, val dEps: Double)

    /** Nutation from its four largest terms (Meeus ch. 22): good to about half an arcsecond. */
    fun nutation(t: Double): Nutation {
        val omega = (125.04452 - 1934.136261 * t) * DEG
        val ls = (280.4665 + 36000.7698 * t) * DEG
        val lm = (218.3165 + 481267.8813 * t) * DEG
        val dPsi = -17.20 * sin(omega) - 1.32 * sin(2 * ls) - 0.23 * sin(2 * lm) + 0.21 * sin(2 * omega)
        val dEps = 9.20 * cos(omega) + 0.57 * cos(2 * ls) + 0.10 * cos(2 * lm) - 0.09 * cos(2 * omega)
        return Nutation(dPsi / 3600, dEps / 3600)
    }

    /** Precession from J2000 to the mean equator and equinox of date (IAU 1976, Meeus 21.2-21.4). */
    fun precession(t: Double): Mat3 {
        val zeta = (2306.2181 * t + 0.30188 * t * t + 0.017998 * t * t * t) / 3600 * DEG
        val z = (2306.2181 * t + 1.09468 * t * t + 0.018203 * t * t * t) / 3600 * DEG
        val theta = (2004.3109 * t - 0.42665 * t * t - 0.041833 * t * t * t) / 3600 * DEG
        return Mat3.rotZ(z) * Mat3.rotY(-theta) * Mat3.rotZ(zeta)
    }

    /** Mean equator of date to true equator of date. */
    fun nutationMatrix(t: Double): Mat3 {
        val eps = meanObliquity(t) * DEG
        val n = nutation(t)
        // Turn into the ecliptic, add dPsi to every longitude, turn back with the true obliquity.
        return Mat3.rotX(eps + n.dEps * DEG) * Mat3.rotZ(n.dPsi * DEG) * Mat3.rotX(-eps)
    }

    /** J2000 equatorial to true equatorial of date. */
    fun j2000ToDate(t: Double): Mat3 = nutationMatrix(t) * precession(t)

    /**
     * True equatorial of date to the observer's horizon frame (east, north, up), for latitude
     * [latDeg] and local apparent sidereal time [lastDeg].
     */
    fun dateToHorizon(latDeg: Double, lastDeg: Double): Mat3 {
        val p = latDeg * DEG; val l = lastDeg * DEG
        val sp = sin(p); val cp = cos(p); val sl = sin(l); val cl = cos(l)
        return Mat3(doubleArrayOf(
            -sl, cl, 0.0,
            -sp * cl, -sp * sl, cp,
            cp * cl, cp * sl, sp,
        ))
    }

    /** J2000 equatorial straight to the horizon frame at [jdUt] for [lat], [lon] (degrees). */
    fun worldMatrix(jdUt: Double, lat: Double, lon: Double): Mat3 {
        val t = Time.centuries(Time.jdTt(jdUt))
        return dateToHorizon(lat, Time.last(jdUt, lon)) * j2000ToDate(t)
    }

    /** Altitude (degrees) of a horizon-frame direction. */
    fun altitude(h: Vec3): Double = h.lat() * RAD

    /** Azimuth (degrees from north through east) of a horizon-frame direction. */
    fun azimuth(h: Vec3): Double = norm360(kotlin.math.atan2(h.x, h.y) * RAD)

    /**
     * Atmospheric refraction in degrees for a true (airless) altitude in degrees, at sea level
     * and 10 °C (Sæmundsson, Meeus 16.4). Lifts objects at the horizon by about 0.57°.
     */
    fun refraction(trueAltDeg: Double): Double {
        if (trueAltDeg < -2.0) return 0.0
        val h = trueAltDeg.coerceAtLeast(-1.9)
        return 1.02 / tan((h + 10.3 / (h + 5.11)) * DEG) / 60.0
    }

    /**
     * A horizon-frame direction as it appears through the atmosphere: lifted by [refraction],
     * fading out just below the horizon. Exactly what the shaders do.
     */
    fun refract(h: Vec3): Vec3 {
        val alt = kotlin.math.asin(h.z.coerceIn(-1.0, 1.0)) * RAD
        if (alt < -4) return h
        val t = ((alt + 4.0) / 3.0).coerceIn(0.0, 1.0)
        val r = refraction(alt.coerceAtLeast(-1.0)) * t * t * (3 - 2 * t)
        val na = kotlin.math.min(alt + r, 90.0) * DEG
        val horiz = kotlin.math.sqrt(h.x * h.x + h.y * h.y)
        val dx = if (horiz > 1e-9) h.x / horiz else 0.0
        val dy = if (horiz > 1e-9) h.y / horiz else 1.0
        return Vec3(dx * cos(na), dy * cos(na), sin(na))
    }
}

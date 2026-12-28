/*
 * Rotations between the sky frames Zenith uses.
 *
 *   J2000 equatorial   the catalog frame. Stars, the Milky Way and the drawings are stored in it,
 *                      and the planets and Moon are converted into it, so the GPU only ever
 *                      needs one matrix per frame to place everything.
 *   true of date       equatorial frame of the moment: J2000 turned by precession (the slow
 *                      wobble of Earth's axis, 50" a year) and nutation (a small 18.6-year nod).
 *   ecliptic           the plane of the Earth's orbit. The Sun, Moon and planet formulas work in
 *                      it, and their results are turned into J2000 equatorial straight away.
 *   horizon (ENU)      x = east, y = north, z = up, for an observer at a latitude and a sidereal time.
 *
 * [Frames.worldMatrix] chains them: J2000 -> horizon. Formulas from Meeus, "Astronomical
 * Algorithms" (2nd ed.), chapters 13, 16, 21 and 22. In all of them, t is Julian centuries of TT
 * since J2000 (Time.centuries).
 */
package io.github.lionblaze55.zenith.astro

import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.tan

object Frames {
    /** Obliquity (the tilt of the Earth's axis) at J2000, degrees. */
    private const val OBLIQUITY_J2000 = 23.4392911

    /** Ecliptic (J2000) to equatorial (J2000). */
    val ECLIPTIC_TO_EQUATORIAL: Mat3 = Mat3.rotX(OBLIQUITY_J2000 * DEG)

    /** An ecliptic longitude and latitude of date (degrees) as a J2000 equatorial unit vector. */
    fun eclipticOfDateToJ2000(lonDeg: Double, latDeg: Double, t: Double): Vec3 {
        val ecliptic = Vec3.fromSpherical(lonDeg * DEG, latDeg * DEG)
        val equatorialOfDate = Mat3.rotX(meanObliquity(t) * DEG) * ecliptic
        return precession(t).transposed() * equatorialOfDate
    }

    /** Mean obliquity at [t], degrees (Meeus 22.2). It shrinks by 47" a century. */
    fun meanObliquity(t: Double): Double =
        23.0 + 26.0 / 60 + 21.448 / 3600 - (46.8150 * t + 0.00059 * t * t - 0.001813 * t * t * t) / 3600

    /** The nod of the Earth's axis: added to ecliptic longitudes ([dPsi]) and to the obliquity ([dEps]), degrees. */
    data class Nutation(val dPsi: Double, val dEps: Double)

    /** Nutation from its four largest terms (Meeus ch. 22): good to about half an arcsecond. */
    fun nutation(t: Double): Nutation {
        // The Moon's node, and the mean longitudes of the Sun and Moon.
        val node = (125.04452 - 1934.136261 * t) * DEG
        val sun = (280.4665 + 36000.7698 * t) * DEG
        val moon = (218.3165 + 481267.8813 * t) * DEG
        // Arcseconds.
        val dPsi = -17.20 * sin(node) - 1.32 * sin(2 * sun) - 0.23 * sin(2 * moon) + 0.21 * sin(2 * node)
        val dEps = 9.20 * cos(node) + 0.57 * cos(2 * sun) + 0.10 * cos(2 * moon) - 0.09 * cos(2 * node)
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
        val lat = latDeg * DEG
        val last = lastDeg * DEG
        // Each row is one horizon direction, written in the equatorial frame.
        return Mat3.rows(
            Vec3(-sin(last), cos(last), 0.0),                                               // east
            Vec3(-sin(lat) * cos(last), -sin(lat) * sin(last), cos(lat)),                   // north
            Vec3(cos(lat) * cos(last), cos(lat) * sin(last), sin(lat)),                     // up
        )
    }

    /** J2000 equatorial straight to the horizon frame at [jdUt] for [lat], [lon] (degrees). */
    fun worldMatrix(jdUt: Double, lat: Double, lon: Double): Mat3 {
        val t = Time.centuries(Time.jdTt(jdUt))
        return dateToHorizon(lat, Time.last(jdUt, lon)) * j2000ToDate(t)
    }

    /** Altitude (degrees) of a horizon-frame direction. */
    fun altitude(h: Vec3): Double = h.lat() * RAD

    /** Azimuth (degrees from north through east) of a horizon-frame direction. */
    fun azimuth(h: Vec3): Double = norm360(atan2(h.x, h.y) * RAD)

    /**
     * Atmospheric refraction in degrees for a true (airless) altitude in degrees, at sea level
     * and 10 °C (Sæmundsson, Meeus 16.4). Lifts objects at the horizon by about 0.57°.
     */
    fun refraction(trueAltDeg: Double): Double {
        if (trueAltDeg < -2.0) return 0.0
        val h = trueAltDeg.coerceAtLeast(-1.9)   // the formula blows up a little further down
        return 1.02 / tan((h + 10.3 / (h + 5.11)) * DEG) / 60.0
    }

    /**
     * A horizon-frame direction as it appears through the atmosphere: lifted by [refraction],
     * fading out between 1 and 4 degrees below the horizon. `refractEnu` in ShaderParts.kt does
     * exactly the same on the GPU: change both together, or taps and labels miss their stars.
     */
    fun refract(h: Vec3): Vec3 {
        val alt = asin(h.z.coerceIn(-1.0, 1.0)) * RAD
        if (alt < -4) return h
        val t = ((alt + 4.0) / 3.0).coerceIn(0.0, 1.0)
        val fade = t * t * (3 - 2 * t)
        val lifted = min(alt + refraction(alt.coerceAtLeast(-1.0)) * fade, 90.0) * DEG
        // Same compass direction, new altitude. (Straight up has no direction; north will do.)
        val horizontal = hypot(h.x, h.y)
        val east = if (horizontal > 1e-9) h.x / horizontal else 0.0
        val north = if (horizontal > 1e-9) h.y / horizontal else 1.0
        return Vec3(east * cos(lifted), north * cos(lifted), sin(lifted))
    }
}

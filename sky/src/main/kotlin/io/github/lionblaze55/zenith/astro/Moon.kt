/*
 * Where the Moon is, as seen from the centre of the Earth: Meeus, "Astronomical Algorithms" (2nd
 * ed.), chapter 47, a 120-term cut of the ELP-2000/82 theory. Good to about 10" in longitude and
 * 4" in latitude.
 *
 * The Moon's path is an ellipse pulled about by the Sun, the Earth's bulge and the planets. The
 * theory writes it as an average position plus a long list of small sine waves, one per row of the
 * tables below. Each wave's angle is a whole-number mix of four slowly turning angles:
 *
 *   D   how far the Moon is ahead of the Sun (0 at new Moon, 180 at full)
 *   M   the Sun's mean anomaly: how far the Earth is round its orbit since it was closest
 *   M'  the Moon's mean anomaly, the same for the Moon's own orbit
 *   F   how far the Moon is from the point where its orbit crosses the ecliptic
 *
 * Ephemeris.kt turns the result into a direction from where the observer stands.
 */
package io.github.lionblaze55.zenith.astro

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

object Moon {
    /** Geocentric ecliptic longitude and latitude (mean equinox of date), degrees, and distance in km. */
    data class Ecliptic(val lon: Double, val lat: Double, val distanceKm: Double)

    /** Geocentric position in the ecliptic frame of date. [t] is Julian centuries of TT since J2000. */
    fun ecliptic(t: Double): Ecliptic {
        val t2 = t * t
        val t3 = t2 * t
        val t4 = t3 * t
        // The Moon's mean longitude, degrees; then the four angles above, radians (Meeus 47.1-47.5).
        val meanLon = norm360(218.3164477 + 481267.88123421 * t - 0.0015786 * t2 + t3 / 538841 - t4 / 65194000)
        val d = norm360(297.8501921 + 445267.1114034 * t - 0.0018819 * t2 + t3 / 545868 - t4 / 113065000) * DEG
        val m = norm360(357.5291092 + 35999.0502909 * t - 0.0001536 * t2 + t3 / 24490000) * DEG
        val mp = norm360(134.9633964 + 477198.8675055 * t + 0.0087414 * t2 + t3 / 69699 - t4 / 14712000) * DEG
        val f = norm360(93.2720950 + 483202.0175233 * t - 0.0036539 * t2 - t3 / 3526000 + t4 / 863310000) * DEG
        // Corrections from Venus (a1), Jupiter (a2) and the Earth's flattening (a3).
        val a1 = norm360(119.75 + 131.849 * t) * DEG
        val a2 = norm360(53.09 + 479264.290 * t) * DEG
        val a3 = norm360(313.45 + 481266.484 * t) * DEG
        // The Earth's orbit is slowly getting rounder, which weakens every term with M in it (47.6).
        val e = 1 - 0.002516 * t - 0.0000074 * t2
        fun weaken(multipleOfM: Int) = when (abs(multipleOfM)) { 1 -> e; 2 -> e * e; else -> 1.0 }

        var sumLon = 0.0        // 1e-6 degrees
        var sumDistance = 0.0   // metres
        for (i in LON_DISTANCE.indices step 6) {
            val angle = LON_DISTANCE[i] * d + LON_DISTANCE[i + 1] * m + LON_DISTANCE[i + 2] * mp + LON_DISTANCE[i + 3] * f
            val weight = weaken(LON_DISTANCE[i + 1])
            sumLon += LON_DISTANCE[i + 4] * weight * sin(angle)
            sumDistance += LON_DISTANCE[i + 5] * weight * cos(angle)
        }
        var sumLat = 0.0        // 1e-6 degrees
        for (i in LAT.indices step 5) {
            val angle = LAT[i] * d + LAT[i + 1] * m + LAT[i + 2] * mp + LAT[i + 3] * f
            sumLat += LAT[i + 4] * weaken(LAT[i + 1]) * sin(angle)
        }
        val lp = meanLon * DEG
        sumLon += 3958 * sin(a1) + 1962 * sin(lp - f) + 318 * sin(a2)
        sumLat += -2235 * sin(lp) + 382 * sin(a3) + 175 * sin(a1 - f) + 175 * sin(a1 + f) +
            127 * sin(lp - mp) - 115 * sin(lp + mp)
        return Ecliptic(norm360(meanLon + sumLon / 1e6), sumLat / 1e6, 385000.56 + sumDistance / 1000)
    }

    /** Geocentric J2000 position in km. */
    fun geocentricKm(t: Double): Vec3 {
        val moon = ecliptic(t)
        return Frames.eclipticOfDateToJ2000(moon.lon, moon.lat, t) * moon.distanceKm
    }

    /** Meeus table 47.A, one wave per row, for longitude and distance. */
    private val LON_DISTANCE = intArrayOf(
        // D  M  M'  F  longitude (sine, 1e-6 deg)  distance (cosine, metres)
         0,  0,  1,  0,  6288774, -20905355,
         2,  0, -1,  0,  1274027,  -3699111,
         2,  0,  0,  0,   658314,  -2955968,
         0,  0,  2,  0,   213618,   -569925,
         0,  1,  0,  0,  -185116,     48888,
         0,  0,  0,  2,  -114332,     -3149,
         2,  0, -2,  0,    58793,    246158,
         2, -1, -1,  0,    57066,   -152138,
         2,  0,  1,  0,    53322,   -170733,
         2, -1,  0,  0,    45758,   -204586,
         0,  1, -1,  0,   -40923,   -129620,
         1,  0,  0,  0,   -34720,    108743,
         0,  1,  1,  0,   -30383,    104755,
         2,  0,  0, -2,    15327,     10321,
         0,  0,  1,  2,   -12528,         0,
         0,  0,  1, -2,    10980,     79661,
         4,  0, -1,  0,    10675,    -34782,
         0,  0,  3,  0,    10034,    -23210,
         4,  0, -2,  0,     8548,    -21636,
         2,  1, -1,  0,    -7888,     24208,
         2,  1,  0,  0,    -6766,     30824,
         1,  0, -1,  0,    -5163,     -8379,
         1,  1,  0,  0,     4987,    -16675,
         2, -1,  1,  0,     4036,    -12831,
         2,  0,  2,  0,     3994,    -10445,
         4,  0,  0,  0,     3861,    -11650,
         2,  0, -3,  0,     3665,     14403,
         0,  1, -2,  0,    -2689,     -7003,
         2,  0, -1,  2,    -2602,         0,
         2, -1, -2,  0,     2390,     10056,
         1,  0,  1,  0,    -2348,      6322,
         2, -2,  0,  0,     2236,     -9884,
         0,  1,  2,  0,    -2120,      5751,
         0,  2,  0,  0,    -2069,         0,
         2, -2, -1,  0,     2048,     -4950,
         2,  0,  1, -2,    -1773,      4130,
         2,  0,  0,  2,    -1595,         0,
         4, -1, -1,  0,     1215,     -3958,
         0,  0,  2,  2,    -1110,         0,
         3,  0, -1,  0,     -892,      3258,
         2,  1,  1,  0,     -810,      2616,
         4, -1, -2,  0,      759,     -1897,
         0,  2, -1,  0,     -713,     -2117,
         2,  2, -1,  0,     -700,      2354,
         2,  1, -2,  0,      691,         0,
         2, -1,  0, -2,      596,         0,
         4,  0,  1,  0,      549,     -1423,
         0,  0,  4,  0,      537,     -1117,
         4, -1,  0,  0,      520,     -1571,
         1,  0, -2,  0,     -487,     -1739,
         2,  1,  0, -2,     -399,         0,
         0,  0,  2, -2,     -381,     -4421,
         1,  1,  1,  0,      351,         0,
         3,  0, -2,  0,     -340,         0,
         4,  0, -3,  0,      330,         0,
         2, -1,  2,  0,      327,         0,
         0,  2,  1,  0,     -323,      1165,
         1,  1, -1,  0,      299,         0,
         2,  0,  3,  0,      294,         0,
         2,  0, -1, -2,        0,      8752,
    )

    /** Meeus table 47.B, one wave per row, for latitude. */
    private val LAT = intArrayOf(
        // D  M  M'  F  latitude (sine, 1e-6 deg)
         0,  0,  0,  1,  5128122,
         0,  0,  1,  1,   280602,
         0,  0,  1, -1,   277693,
         2,  0,  0, -1,   173237,
         2,  0, -1,  1,    55413,
         2,  0, -1, -1,    46271,
         2,  0,  0,  1,    32573,
         0,  0,  2,  1,    17198,
         2,  0,  1, -1,     9266,
         0,  0,  2, -1,     8822,
         2, -1,  0, -1,     8216,
         2,  0, -2, -1,     4324,
         2,  0,  1,  1,     4200,
         2,  1,  0, -1,    -3359,
         2, -1, -1,  1,     2463,
         2, -1,  0,  1,     2211,
         2, -1, -1, -1,     2065,
         0,  1, -1, -1,    -1870,
         4,  0, -1, -1,     1828,
         0,  1,  0,  1,    -1794,
         0,  0,  0,  3,    -1749,
         0,  1, -1,  1,    -1565,
         1,  0,  0,  1,    -1491,
         0,  1,  1,  1,    -1475,
         0,  1,  1, -1,    -1410,
         0,  1,  0, -1,    -1344,
         1,  0,  0, -1,    -1335,
         0,  0,  3,  1,     1107,
         4,  0,  0, -1,     1021,
         4,  0, -1,  1,      833,
         0,  0,  1, -3,      777,
         4,  0, -2,  1,      671,
         2,  0,  0, -3,      607,
         2,  0,  2, -1,      596,
         2, -1,  1, -1,      491,
         2,  0, -2,  1,     -451,
         0,  0,  3, -1,      439,
         2,  0,  2,  1,      422,
         2,  0, -3, -1,      421,
         2,  1, -1,  1,     -366,
         2,  1,  0,  1,     -351,
         4,  0,  0,  1,      331,
         2, -1,  1,  1,      315,
         2, -2,  0, -1,      302,
         0,  0,  1,  3,     -283,
         2,  1,  1, -1,     -229,
         1,  1,  0, -1,      223,
         1,  1,  0,  1,      223,
         0,  1, -2, -1,     -220,
         2,  1, -1, -1,     -220,
         1,  0,  1,  1,     -185,
         2, -1, -2, -1,      181,
         0,  1,  2,  1,     -177,
         4,  0, -2, -1,      176,
         4, -1, -1, -1,      166,
         1,  0,  1, -1,     -164,
         4,  0,  1, -1,      132,
         1,  0, -1, -1,     -119,
         4, -1,  0, -1,      115,
         2, -2,  0,  1,      107,
    )
}

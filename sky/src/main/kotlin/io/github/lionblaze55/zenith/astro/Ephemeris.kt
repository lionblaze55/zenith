/*
 * Where the Sun, Moon and planets are.
 *
 *   Sun      Meeus ch. 25 (low accuracy, about 0.01°).
 *   Moon     Meeus ch. 47, the 120-term ELP-2000/82 abridgement (about 10" in longitude),
 *            then shifted to the observer's position (the Moon moves up to a degree between a
 *            place on the horizon and the Earth's centre).
 *   Planets  JPL's Keplerian elements for approximate positions (Standish, table 1), with
 *            light-time. Good to well under an arcminute for the inner planets between 1800
 *            and 2050, a few arcminutes for Jupiter and Saturn. Pluto is included.
 *
 * Every result is a direction in the J2000 equatorial frame, like the stars, so the renderer
 * places everything with the same matrix. Distances are in AU unless noted.
 */
package io.github.lionblaze55.zenith.astro

import kotlin.math.abs
import kotlin.math.atan
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/** Kilometres in an astronomical unit. */
const val AU_KM = 149_597_870.7

/** The bodies Zenith tracks, with the facts the renderer and info cards need. */
enum class Body(
    val label: String,
    /** Equatorial radius in km. */
    val radiusKm: Double,
    /** North pole direction, J2000 RA and Dec in degrees (IAU). */
    val poleRa: Double, val poleDec: Double,
    /** Prime meridian angle at J2000 and its daily rate, degrees (IAU). */
    val w0: Double, val wRate: Double,
    /** Name of the surface texture in assets/textures/. */
    val texture: String,
) {
    SUN("Sun", 695_700.0, 286.13, 63.87, 84.176, 14.1844, "sun"),
    MOON("Moon", 1_737.4, 269.99, 66.54, 0.0, 0.0, "moon"),
    MERCURY("Mercury", 2_440.5, 281.01, 61.42, 329.548, 6.1385025, "mercury"),
    VENUS("Venus", 6_051.8, 272.76, 67.16, 160.20, -1.4813688, "venus"),
    MARS("Mars", 3_396.2, 317.681, 52.887, 176.630, 350.89198226, "mars"),
    JUPITER("Jupiter", 71_492.0, 268.057, 64.495, 284.95, 870.536, "jupiter"),
    SATURN("Saturn", 60_268.0, 40.589, 83.537, 38.90, 810.7939024, "saturn"),
    URANUS("Uranus", 25_559.0, 257.311, -15.175, 203.81, -501.1600928, "uranus"),
    NEPTUNE("Neptune", 24_764.0, 299.36, 43.46, 253.18, 536.3128492, "neptune"),
    PLUTO("Pluto", 1_188.3, 132.993, -6.163, 302.695, 56.3625225, "pluto");

    val pole: Vec3 get() = Vec3.fromRaDecDeg(poleRa, poleDec)
    val isPlanet get() = this != SUN && this != MOON
}

/** Where an observer stands. Latitude and east longitude in degrees, elevation in metres. */
data class Observer(val lat: Double, val lon: Double, val elevation: Double = 0.0)

/**
 * A body as seen by an observer at one moment.
 *
 * @property dir direction in the J2000 equatorial frame, as seen from the observer
 * @property distance distance from the observer in AU
 * @property helioDistance distance from the Sun in AU (0 for the Sun)
 * @property magnitude visual magnitude
 * @property radiusDeg apparent radius in degrees
 * @property phaseAngle Sun-body-observer angle in degrees (0 = fully lit)
 * @property illuminated lit fraction of the disc, 0..1
 * @property elongation angle from the Sun in degrees
 * @property primeMeridian direction of the body's prime meridian in J2000 (for drawing its surface)
 * @property ringTilt Saturn's ring opening angle as seen from here, degrees (0 for others)
 */
data class BodyState(
    val body: Body,
    val dir: Vec3,
    val distance: Double,
    val helioDistance: Double,
    val magnitude: Double,
    val radiusDeg: Double,
    val phaseAngle: Double,
    val illuminated: Double,
    val elongation: Double,
    val primeMeridian: Vec3,
    val ringTilt: Double,
)

object Ephemeris {

    // -----------------------------------------------------------------------------------------
    // Sun

    /** Geometric ecliptic longitude of the Sun (mean equinox of date), degrees, and distance in AU. */
    fun sunEcliptic(t: Double): Pair<Double, Double> {
        val l0 = 280.46646 + 36000.76983 * t + 0.0003032 * t * t
        val m = (357.52911 + 35999.05029 * t - 0.0001537 * t * t) * DEG
        val c = (1.914602 - 0.004817 * t - 0.000014 * t * t) * sin(m) +
            (0.019993 - 0.000101 * t) * sin(2 * m) + 0.000289 * sin(3 * m)
        val e = 0.016708634 - 0.000042037 * t - 0.0000001267 * t * t
        val nu = m + c * DEG
        val r = 1.000001018 * (1 - e * e) / (1 + e * cos(nu))
        // Annual aberration (-20.5") so the Sun sits where it's seen.
        return norm360(l0 + c - 0.00569) to r
    }

    /** Geocentric J2000 position of the Sun in AU. */
    fun sunGeocentric(t: Double): Vec3 {
        val (lon, r) = sunEcliptic(t)
        return ofDateEclipticToJ2000(lon, 0.0, t) * r
    }

    // -----------------------------------------------------------------------------------------
    // Moon (Meeus ch. 47)

    // Table 47.A: multiples of D, M, M', F; then the sine coefficient for longitude (1e-6 degrees)
    // and the cosine coefficient for distance (metres).
    private val LR = intArrayOf(
        0, 0, 1, 0, 6288774, -20905355, 2, 0, -1, 0, 1274027, -3699111, 2, 0, 0, 0, 658314, -2955968,
        0, 0, 2, 0, 213618, -569925, 0, 1, 0, 0, -185116, 48888, 0, 0, 0, 2, -114332, -3149,
        2, 0, -2, 0, 58793, 246158, 2, -1, -1, 0, 57066, -152138, 2, 0, 1, 0, 53322, -170733,
        2, -1, 0, 0, 45758, -204586, 0, 1, -1, 0, -40923, -129620, 1, 0, 0, 0, -34720, 108743,
        0, 1, 1, 0, -30383, 104755, 2, 0, 0, -2, 15327, 10321, 0, 0, 1, 2, -12528, 0,
        0, 0, 1, -2, 10980, 79661, 4, 0, -1, 0, 10675, -34782, 0, 0, 3, 0, 10034, -23210,
        4, 0, -2, 0, 8548, -21636, 2, 1, -1, 0, -7888, 24208, 2, 1, 0, 0, -6766, 30824,
        1, 0, -1, 0, -5163, -8379, 1, 1, 0, 0, 4987, -16675, 2, -1, 1, 0, 4036, -12831,
        2, 0, 2, 0, 3994, -10445, 4, 0, 0, 0, 3861, -11650, 2, 0, -3, 0, 3665, 14403,
        0, 1, -2, 0, -2689, -7003, 2, 0, -1, 2, -2602, 0, 2, -1, -2, 0, 2390, 10056,
        1, 0, 1, 0, -2348, 6322, 2, -2, 0, 0, 2236, -9884, 0, 1, 2, 0, -2120, 5751,
        0, 2, 0, 0, -2069, 0, 2, -2, -1, 0, 2048, -4950, 2, 0, 1, -2, -1773, 4130,
        2, 0, 0, 2, -1595, 0, 4, -1, -1, 0, 1215, -3958, 0, 0, 2, 2, -1110, 0,
        3, 0, -1, 0, -892, 3258, 2, 1, 1, 0, -810, 2616, 4, -1, -2, 0, 759, -1897,
        0, 2, -1, 0, -713, -2117, 2, 2, -1, 0, -700, 2354, 2, 1, -2, 0, 691, 0,
        2, -1, 0, -2, 596, 0, 4, 0, 1, 0, 549, -1423, 0, 0, 4, 0, 537, -1117,
        4, -1, 0, 0, 520, -1571, 1, 0, -2, 0, -487, -1739, 2, 1, 0, -2, -399, 0,
        0, 0, 2, -2, -381, -4421, 1, 1, 1, 0, 351, 0, 3, 0, -2, 0, -340, 0,
        4, 0, -3, 0, 330, 0, 2, -1, 2, 0, 327, 0, 0, 2, 1, 0, -323, 1165,
        1, 1, -1, 0, 299, 0, 2, 0, 3, 0, 294, 0, 2, 0, -1, -2, 0, 8752,
    )

    // Table 47.B: multiples of D, M, M', F and the sine coefficient for latitude (1e-6 degrees).
    private val B = intArrayOf(
        0, 0, 0, 1, 5128122, 0, 0, 1, 1, 280602, 0, 0, 1, -1, 277693, 2, 0, 0, -1, 173237,
        2, 0, -1, 1, 55413, 2, 0, -1, -1, 46271, 2, 0, 0, 1, 32573, 0, 0, 2, 1, 17198,
        2, 0, 1, -1, 9266, 0, 0, 2, -1, 8822, 2, -1, 0, -1, 8216, 2, 0, -2, -1, 4324,
        2, 0, 1, 1, 4200, 2, 1, 0, -1, -3359, 2, -1, -1, 1, 2463, 2, -1, 0, 1, 2211,
        2, -1, -1, -1, 2065, 0, 1, -1, -1, -1870, 4, 0, -1, -1, 1828, 0, 1, 0, 1, -1794,
        0, 0, 0, 3, -1749, 0, 1, -1, 1, -1565, 1, 0, 0, 1, -1491, 0, 1, 1, 1, -1475,
        0, 1, 1, -1, -1410, 0, 1, 0, -1, -1344, 1, 0, 0, -1, -1335, 0, 0, 3, 1, 1107,
        4, 0, 0, -1, 1021, 4, 0, -1, 1, 833, 0, 0, 1, -3, 777, 4, 0, -2, 1, 671,
        2, 0, 0, -3, 607, 2, 0, 2, -1, 596, 2, -1, 1, -1, 491, 2, 0, -2, 1, -451,
        0, 0, 3, -1, 439, 2, 0, 2, 1, 422, 2, 0, -3, -1, 421, 2, 1, -1, 1, -366,
        2, 1, 0, 1, -351, 4, 0, 0, 1, 331, 2, -1, 1, 1, 315, 2, -2, 0, -1, 302,
        0, 0, 1, 3, -283, 2, 1, 1, -1, -229, 1, 1, 0, -1, 223, 1, 1, 0, 1, 223,
        0, 1, -2, -1, -220, 2, 1, -1, -1, -220, 1, 0, 1, 1, -185, 2, -1, -2, -1, 181,
        0, 1, 2, 1, -177, 4, 0, -2, -1, 176, 4, -1, -1, -1, 166, 1, 0, 1, -1, -164,
        4, 0, 1, -1, 132, 1, 0, -1, -1, -119, 4, -1, 0, -1, 115, 2, -2, 0, 1, 107,
    )

    /** The Moon's geocentric ecliptic longitude and latitude (mean equinox of date, degrees) and distance (km). */
    data class MoonEcliptic(val lon: Double, val lat: Double, val distanceKm: Double)

    fun moonEcliptic(t: Double): MoonEcliptic {
        val t2 = t * t; val t3 = t2 * t; val t4 = t3 * t
        val lp = norm360(218.3164477 + 481267.88123421 * t - 0.0015786 * t2 + t3 / 538841 - t4 / 65194000)
        val d = norm360(297.8501921 + 445267.1114034 * t - 0.0018819 * t2 + t3 / 545868 - t4 / 113065000) * DEG
        val m = norm360(357.5291092 + 35999.0502909 * t - 0.0001536 * t2 + t3 / 24490000) * DEG
        val mp = norm360(134.9633964 + 477198.8675055 * t + 0.0087414 * t2 + t3 / 69699 - t4 / 14712000) * DEG
        val f = norm360(93.2720950 + 483202.0175233 * t - 0.0036539 * t2 - t3 / 3526000 + t4 / 863310000) * DEG
        val a1 = norm360(119.75 + 131.849 * t) * DEG
        val a2 = norm360(53.09 + 479264.290 * t) * DEG
        val a3 = norm360(313.45 + 481266.484 * t) * DEG
        val e = 1 - 0.002516 * t - 0.0000074 * t2

        var sl = 0.0; var sr = 0.0; var sb = 0.0
        var i = 0
        while (i < LR.size) {
            val arg = LR[i] * d + LR[i + 1] * m + LR[i + 2] * mp + LR[i + 3] * f
            val ef = when (abs(LR[i + 1])) { 1 -> e; 2 -> e * e; else -> 1.0 }
            sl += LR[i + 4] * ef * sin(arg)
            sr += LR[i + 5] * ef * cos(arg)
            i += 6
        }
        i = 0
        while (i < B.size) {
            val arg = B[i] * d + B[i + 1] * m + B[i + 2] * mp + B[i + 3] * f
            val ef = when (abs(B[i + 1])) { 1 -> e; 2 -> e * e; else -> 1.0 }
            sb += B[i + 4] * ef * sin(arg)
            i += 5
        }
        val lpr = lp * DEG
        sl += 3958 * sin(a1) + 1962 * sin(lpr - f) + 318 * sin(a2)
        sb += -2235 * sin(lpr) + 382 * sin(a3) + 175 * sin(a1 - f) + 175 * sin(a1 + f) +
            127 * sin(lpr - mp) - 115 * sin(lpr + mp)
        return MoonEcliptic(norm360(lp + sl / 1e6), sb / 1e6, 385000.56 + sr / 1000)
    }

    /** Geocentric J2000 position of the Moon in km. */
    fun moonGeocentricKm(t: Double): Vec3 {
        val me = moonEcliptic(t)
        return ofDateEclipticToJ2000(me.lon, me.lat, t) * me.distanceKm
    }

    // -----------------------------------------------------------------------------------------
    // Planets (JPL Keplerian elements, table 1, valid 1800-2050)

    // a (AU), e, I, L, long. perihelion, long. node (degrees), then the same per Julian century.
    private val ELEMENTS: Map<Body, DoubleArray> = mapOf(
        Body.MERCURY to doubleArrayOf(0.38709927, 0.20563593, 7.00497902, 252.25032350, 77.45779628, 48.33076593,
            0.00000037, 0.00001906, -0.00594749, 149472.67411175, 0.16047689, -0.12534081),
        Body.VENUS to doubleArrayOf(0.72333566, 0.00677672, 3.39467605, 181.97909950, 131.60246718, 76.67984255,
            0.00000390, -0.00004107, -0.00078890, 58517.81538729, 0.00268329, -0.27769418),
        Body.MARS to doubleArrayOf(1.52371034, 0.09339410, 1.84969142, -4.55343205, -23.94362959, 49.55953891,
            0.00001847, 0.00007882, -0.00813131, 19140.30268499, 0.44441088, -0.29257343),
        Body.JUPITER to doubleArrayOf(5.20288700, 0.04838624, 1.30439695, 34.39644051, 14.72847983, 100.47390909,
            -0.00011607, -0.00013253, -0.00183714, 3034.74612775, 0.21252668, 0.20469106),
        Body.SATURN to doubleArrayOf(9.53667594, 0.05386179, 2.48599187, 49.95424423, 92.59887831, 113.66242448,
            -0.00125060, -0.00050991, 0.00193609, 1222.49362201, -0.41897216, -0.28867794),
        Body.URANUS to doubleArrayOf(19.18916464, 0.04725744, 0.77263783, 313.23810451, 170.95427630, 74.01692503,
            -0.00196176, -0.00004397, -0.00242939, 428.48202785, 0.40805281, 0.04240589),
        Body.NEPTUNE to doubleArrayOf(30.06992276, 0.00859048, 1.77004347, -55.12002969, 44.96476227, 131.78422574,
            0.00026291, 0.00005105, 0.00035372, 218.45945325, -0.32241464, -0.00508664),
        Body.PLUTO to doubleArrayOf(39.48211675, 0.24882730, 17.14001206, 238.92903833, 224.06891629, 110.30393684,
            -0.00031596, 0.00005170, 0.00004818, 145.20780515, -0.04062942, -0.01183482),
    )

    // The Earth-Moon barycentre, which stands in for the Earth.
    private val EARTH = doubleArrayOf(1.00000261, 0.01671123, -0.00001531, 100.46457166, 102.93768193, 0.0,
        0.00000562, -0.00004392, -0.01294668, 35999.37244981, 0.32327364, 0.0)

    /** Heliocentric J2000 equatorial position (AU) from a set of elements at [t] centuries. */
    private fun heliocentric(el: DoubleArray, t: Double): Vec3 {
        val a = el[0] + el[6] * t
        val e = el[1] + el[7] * t
        val inc = (el[2] + el[8] * t) * DEG
        val l = el[3] + el[9] * t
        val peri = el[4] + el[10] * t
        val node = el[5] + el[11] * t
        val w = (peri - node) * DEG
        val mAnom = norm180(l - peri) * DEG
        // Kepler's equation by Newton's method.
        var ecc = mAnom + e * sin(mAnom)
        repeat(8) {
            val d = (ecc - e * sin(ecc) - mAnom) / (1 - e * cos(ecc))
            ecc -= d
            if (abs(d) < 1e-12) return@repeat
        }
        val xp = a * (cos(ecc) - e)
        val yp = a * sqrt(1 - e * e) * sin(ecc)
        val o = node * DEG
        val cw = cos(w); val sw = sin(w); val co = cos(o); val so = sin(o); val ci = cos(inc); val si = sin(inc)
        val ecl = Vec3(
            (cw * co - sw * so * ci) * xp + (-sw * co - cw * so * ci) * yp,
            (cw * so + sw * co * ci) * xp + (-sw * so + cw * co * ci) * yp,
            (sw * si) * xp + (cw * si) * yp,
        )
        return Frames.ECLIPTIC_TO_EQUATORIAL * ecl
    }

    /** Heliocentric J2000 equatorial position of the Earth (AU). */
    fun earthHeliocentric(t: Double): Vec3 = heliocentric(EARTH, t)

    /** Heliocentric J2000 equatorial position of a planet (AU). */
    fun planetHeliocentric(body: Body, t: Double): Vec3 = heliocentric(ELEMENTS.getValue(body), t)

    /** Geocentric J2000 position of a planet (AU), corrected for light-time. */
    fun planetGeocentric(body: Body, t: Double): Vec3 {
        val earth = earthHeliocentric(t)
        var p = planetHeliocentric(body, t) - earth
        repeat(2) {
            val tau = p.length() * 0.0057755183 / 36525.0   // light-time in centuries
            p = planetHeliocentric(body, t - tau) - earth
        }
        return p
    }

    // -----------------------------------------------------------------------------------------
    // Frames and the observer

    /** A direction given as ecliptic longitude and latitude of date (degrees) as a J2000 unit vector. */
    fun ofDateEclipticToJ2000(lonDeg: Double, latDeg: Double, t: Double): Vec3 {
        val ecl = Vec3.fromSpherical(lonDeg * DEG, latDeg * DEG)
        val eqDate = Mat3.rotX(Frames.meanObliquity(t) * DEG) * ecl
        return Frames.precession(t).transposed() * eqDate
    }

    /**
     * The observer's position relative to the Earth's centre, in km, in the J2000 frame.
     * Uses the Earth's flattening (Meeus ch. 11).
     */
    fun observerJ2000Km(obs: Observer, jdUt: Double, t: Double): Vec3 {
        val phi = obs.lat * DEG
        val u = atan(0.99664719 * tan(phi))
        val h = obs.elevation / 6378140.0
        val rhoSin = 0.99664719 * sin(u) + h * sin(phi)
        val rhoCos = cos(u) + h * cos(phi)
        val last = Time.last(jdUt, obs.lon) * DEG
        val ofDate = Vec3(rhoCos * cos(last), rhoCos * sin(last), rhoSin) * 6378.14
        return Frames.j2000ToDate(t).transposed() * ofDate
    }

    // -----------------------------------------------------------------------------------------
    // Everything at once

    /** All bodies as seen by [obs] at [jdUt]. */
    fun all(jdUt: Double, obs: Observer): List<BodyState> {
        val t = Time.centuries(Time.jdTt(jdUt))
        val obsKm = observerJ2000Km(obs, jdUt, t)
        val obsAu = obsKm * (1 / AU_KM)
        val sunGeo = sunGeocentric(t)
        val sunTopo = sunGeo - obsAu
        val d = Time.jdTt(jdUt) - Time.J2000
        return Body.entries.map { body -> state(body, t, d, obsAu, obsKm, sunGeo, sunTopo) }
    }

    /** One body as seen by [obs] at [jdUt]. */
    fun of(body: Body, jdUt: Double, obs: Observer): BodyState {
        val t = Time.centuries(Time.jdTt(jdUt))
        val obsKm = observerJ2000Km(obs, jdUt, t)
        val obsAu = obsKm * (1 / AU_KM)
        val sunGeo = sunGeocentric(t)
        return state(body, t, Time.jdTt(jdUt) - Time.J2000, obsAu, obsKm, sunGeo, sunGeo - obsAu)
    }

    private fun state(body: Body, t: Double, days: Double, obsAu: Vec3, obsKm: Vec3, sunGeo: Vec3, sunTopo: Vec3): BodyState {
        val topo: Vec3          // body relative to the observer, AU
        val helio: Vec3         // body relative to the Sun, AU
        when (body) {
            Body.SUN -> { topo = sunTopo; helio = Vec3.ZERO }
            Body.MOON -> {
                val geoKm = moonGeocentricKm(t)
                topo = (geoKm - obsKm) * (1 / AU_KM)
                helio = geoKm * (1 / AU_KM) - sunGeo
            }
            else -> {
                val geo = planetGeocentric(body, t)
                topo = geo - obsAu
                helio = geo - sunGeo
            }
        }
        val dist = topo.length()
        val dir = topo * (1 / dist)
        val r = helio.length()
        val sunDir = sunTopo.normalized()
        val elongation = if (body == Body.SUN) 0.0 else angleBetween(dir, sunDir) * RAD
        // Phase angle: at the body, between the directions to the Sun and to the observer.
        val phase = if (body == Body.SUN) 0.0 else angleBetween(-helio, -topo) * RAD
        val illuminated = (1 + cos(phase * DEG)) / 2
        val radiusDeg = atan2(body.radiusKm, dist * AU_KM) * RAD
        val pole = body.pole
        val ringTilt = if (body == Body.SATURN) (kotlin.math.asin((-dir dot pole).coerceIn(-1.0, 1.0)) * RAD) else 0.0
        val mag = magnitude(body, r, dist, phase, ringTilt)
        return BodyState(body, dir, dist, r, mag, radiusDeg, phase, illuminated, elongation,
            primeMeridian(body, pole, dir, days), ringTilt)
    }

    /**
     * Direction of the body's prime meridian in J2000, used to turn its texture. For the Moon
     * it's simply the point facing us (the Moon always shows the same face, give or take libration).
     */
    private fun primeMeridian(body: Body, pole: Vec3, dir: Vec3, days: Double): Vec3 {
        if (body == Body.MOON) {
            val toEarth = -dir
            return (toEarth - pole * (toEarth dot pole)).normalized()
        }
        // The node: where the body's equator crosses the Earth's (J2000) equator.
        val node = (Vec3(0.0, 0.0, 1.0) cross pole).normalized()
        val w = norm360(body.w0 + body.wRate * days) * DEG
        val east = pole cross node
        return node * cos(w) + east * sin(w)
    }

    /** Visual magnitude (Meeus ch. 41, "Astronomical Almanac 1984" formulas). */
    private fun magnitude(body: Body, r: Double, delta: Double, phaseDeg: Double, ringTilt: Double): Double {
        val i = phaseDeg
        val base = if (body.isPlanet) 5 * log10(r * delta) else 0.0
        return when (body) {
            Body.SUN -> -26.74 + 5 * log10(delta)
            Body.MOON -> {
                // Allen's approximation: -12.7 at full, fading with phase angle.
                -12.73 + 0.026 * i + 4e-9 * i * i * i * i + 5 * log10(delta * AU_KM / 384400.0)
            }
            Body.MERCURY -> -0.42 + base + 0.0380 * i - 0.000273 * i * i + 0.000002 * i * i * i
            Body.VENUS -> -4.40 + base + 0.0009 * i + 0.000239 * i * i - 0.00000065 * i * i * i
            Body.MARS -> -1.52 + base + 0.016 * i
            Body.JUPITER -> -9.40 + base + 0.005 * i
            Body.SATURN -> { val b = abs(ringTilt) * DEG; -8.88 + base - 2.60 * sin(b) + 1.25 * sin(b) * sin(b) }
            Body.URANUS -> -7.19 + base
            Body.NEPTUNE -> -6.87 + base
            Body.PLUTO -> -1.00 + base
        }
    }
}

/*
 * Where the planets are: JPL's "Keplerian elements for approximate positions of the major planets"
 * (Standish, table 1, https://ssd.jpl.nasa.gov/planets/approx_pos.html).
 *
 * Each planet's orbit is an ellipse, described by six numbers that change slowly and steadily
 * ([Orbit]). For a date, work out the six numbers, find how far round the ellipse the planet is
 * (Kepler's equation), and turn the ellipse to lie the right way in space. That leaves out the
 * planets pulling on each other, so it's good to well under an arcminute for the inner planets
 * between 1800 and 2050, and a few arcminutes for Jupiter and Saturn.
 */
package io.github.lionblaze55.zenith.astro

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

object Planets {
    /**
     * An orbit round the Sun. Angles are in degrees, in the ecliptic frame of J2000.
     *
     * @property a half the long axis of the ellipse, AU
     * @property e how stretched it is: 0 is a circle
     * @property inclination tilt against the ecliptic
     * @property meanLon mean longitude: where the planet would be if it moved at a steady speed
     * @property perihelion longitude of the point closest to the Sun
     * @property node longitude where the orbit rises through the ecliptic
     */
    private class Orbit(
        val a: Double, val e: Double, val inclination: Double,
        val meanLon: Double, val perihelion: Double, val node: Double,
    )

    /** An orbit at J2000 ([now]) and how much each number changes in a century. */
    private class Elements(val now: Orbit, val perCentury: Orbit) {
        fun at(t: Double) = Orbit(
            now.a + perCentury.a * t, now.e + perCentury.e * t, now.inclination + perCentury.inclination * t,
            now.meanLon + perCentury.meanLon * t, now.perihelion + perCentury.perihelion * t, now.node + perCentury.node * t,
        )
    }

    /** Light takes this many days to cross one AU (499.005 seconds). */
    private const val LIGHT_DAYS_PER_AU = 0.0057755183

    /**
     * Position seen from the centre of the Earth (J2000 equatorial, AU), corrected for light-time:
     * we see a planet where it was when the light left it. [t] is Julian centuries of TT since J2000.
     */
    fun geocentric(body: Body, t: Double): Vec3 {
        val earth = heliocentric(EARTH, t)
        val elements = ELEMENTS.getValue(body)
        var fromEarth = heliocentric(elements, t) - earth
        // How far back to look depends on the distance, which depends on how far back we look. Two
        // rounds settle it.
        repeat(2) {
            val lightCenturies = fromEarth.length() * LIGHT_DAYS_PER_AU / 36525.0
            fromEarth = heliocentric(elements, t - lightCenturies) - earth
        }
        return fromEarth
    }

    /** Position seen from the Sun (J2000 equatorial, AU). */
    private fun heliocentric(elements: Elements, t: Double): Vec3 {
        val o = elements.at(t)
        val meanAnomaly = norm180(o.meanLon - o.perihelion) * DEG
        val anomaly = eccentricAnomaly(meanAnomaly, o.e)
        // Position in the plane of the orbit, x towards perihelion.
        val x = o.a * (cos(anomaly) - o.e)
        val y = o.a * sqrt(1 - o.e * o.e) * sin(anomaly)
        // Turn the orbit: first within its plane, then tilt it, then swing the node round.
        val w = (o.perihelion - o.node) * DEG
        val node = o.node * DEG
        val tilt = o.inclination * DEG
        val ecliptic = Vec3(
            (cos(w) * cos(node) - sin(w) * sin(node) * cos(tilt)) * x + (-sin(w) * cos(node) - cos(w) * sin(node) * cos(tilt)) * y,
            (cos(w) * sin(node) + sin(w) * cos(node) * cos(tilt)) * x + (-sin(w) * sin(node) + cos(w) * cos(node) * cos(tilt)) * y,
            (sin(w) * sin(tilt)) * x + (cos(w) * sin(tilt)) * y,
        )
        return Frames.ECLIPTIC_TO_EQUATORIAL * ecliptic
    }

    /** Solves Kepler's equation, E - e sin E = M, for E by Newton's method. Radians. */
    private fun eccentricAnomaly(meanAnomaly: Double, e: Double): Double {
        var ecc = meanAnomaly + e * sin(meanAnomaly)
        repeat(8) {
            val step = (ecc - e * sin(ecc) - meanAnomaly) / (1 - e * cos(ecc))
            ecc -= step
            if (abs(step) < 1e-12) return ecc
        }
        return ecc
    }

    // The numbers in each row, in order: a, e, inclination, meanLon, perihelion, node.
    private val ELEMENTS: Map<Body, Elements> = mapOf(
        Body.MERCURY to Elements(
            now = Orbit(0.38709927, 0.20563593, 7.00497902, 252.25032350, 77.45779628, 48.33076593),
            perCentury = Orbit(0.00000037, 0.00001906, -0.00594749, 149472.67411175, 0.16047689, -0.12534081),
        ),
        Body.VENUS to Elements(
            now = Orbit(0.72333566, 0.00677672, 3.39467605, 181.97909950, 131.60246718, 76.67984255),
            perCentury = Orbit(0.00000390, -0.00004107, -0.00078890, 58517.81538729, 0.00268329, -0.27769418),
        ),
        Body.MARS to Elements(
            now = Orbit(1.52371034, 0.09339410, 1.84969142, -4.55343205, -23.94362959, 49.55953891),
            perCentury = Orbit(0.00001847, 0.00007882, -0.00813131, 19140.30268499, 0.44441088, -0.29257343),
        ),
        Body.JUPITER to Elements(
            now = Orbit(5.20288700, 0.04838624, 1.30439695, 34.39644051, 14.72847983, 100.47390909),
            perCentury = Orbit(-0.00011607, -0.00013253, -0.00183714, 3034.74612775, 0.21252668, 0.20469106),
        ),
        Body.SATURN to Elements(
            now = Orbit(9.53667594, 0.05386179, 2.48599187, 49.95424423, 92.59887831, 113.66242448),
            perCentury = Orbit(-0.00125060, -0.00050991, 0.00193609, 1222.49362201, -0.41897216, -0.28867794),
        ),
        Body.URANUS to Elements(
            now = Orbit(19.18916464, 0.04725744, 0.77263783, 313.23810451, 170.95427630, 74.01692503),
            perCentury = Orbit(-0.00196176, -0.00004397, -0.00242939, 428.48202785, 0.40805281, 0.04240589),
        ),
        Body.NEPTUNE to Elements(
            now = Orbit(30.06992276, 0.00859048, 1.77004347, -55.12002969, 44.96476227, 131.78422574),
            perCentury = Orbit(0.00026291, 0.00005105, 0.00035372, 218.45945325, -0.32241464, -0.00508664),
        ),
        Body.PLUTO to Elements(
            now = Orbit(39.48211675, 0.24882730, 17.14001206, 238.92903833, 224.06891629, 110.30393684),
            perCentury = Orbit(-0.00031596, 0.00005170, 0.00004818, 145.20780515, -0.04062942, -0.01183482),
        ),
    )

    /** The centre of mass of the Earth and Moon, which stands in for the Earth (it is about 4,700 km from the Earth's own centre). */
    private val EARTH = Elements(
        now = Orbit(1.00000261, 0.01671123, -0.00001531, 100.46457166, 102.93768193, 0.0),
        perCentury = Orbit(0.00000562, -0.00004392, -0.01294668, 35999.37244981, 0.32327364, 0.0),
    )
}

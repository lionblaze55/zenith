/*
 * When things happen: rising, setting, highest point, twilight and the Moon's phases.
 *
 * Everything is found the same simple way: step through the day watching a quantity (an
 * altitude, an hour angle, the Moon's distance from the Sun along the ecliptic), and when it
 * crosses the value we want, close in on the exact moment by halving the interval. It's robust
 * for the Moon (which moves fast) and for objects that never set or never rise.
 */
package io.github.lionblaze55.zenith.astro

/** Rise, highest point and set within one day. Times are Julian days (UT); null if it doesn't happen. */
data class RiseSet(
    val rise: Double?,
    val transit: Double?,
    val set: Double?,
    /** Altitude in degrees at [transit]. */
    val transitAlt: Double?,
    /** True if it stays above the horizon all day, false if below all day, null if it rises or sets. */
    val alwaysUp: Boolean?,
)

/** The Sun's turning points for one night. Julian days (UT). */
data class Twilight(
    val sunset: Double?, val civilDusk: Double?, val nauticalDusk: Double?, val astroDusk: Double?,
    val astroDawn: Double?, val nauticalDawn: Double?, val civilDawn: Double?, val sunrise: Double?,
)

/** The four named moments of the Moon's month. [elongation]: how far it is ahead of the Sun, degrees. */
enum class MoonPhase(val label: String, val elongation: Double) {
    NEW("New Moon", 0.0),
    FIRST_QUARTER("First quarter", 90.0),
    FULL("Full Moon", 180.0),
    LAST_QUARTER("Last quarter", 270.0),
}

object Events {
    // The altitude (degrees, without refraction) at which something counts as rising or setting.
    // It's below zero because the air bends light over the horizon.
    /** A star or planet. */
    const val H0_POINT = -0.5667
    /** The Sun: when its top edge shows, so its radius of 0.2667 counts too. */
    private const val H0_SUN = -0.8333
    /** The Moon, by its average radius. */
    private const val H0_MOON = H0_POINT - 0.259

    /** Sampling step, in days (10 minutes). */
    private const val STEP = 10.0 / 1440

    /** Days from one new Moon to the next, on average. */
    private const val SYNODIC_MONTH = 29.530589

    /**
     * Rising, transit and setting of whatever [dirAt] points to, within 24 hours from [startJd].
     * [dirAt] gives a J2000 direction (as seen by [obs]) for a Julian day; [h0] is the altitude
     * (degrees) that counts as rising, usually [H0_POINT] minus the object's radius.
     */
    fun riseSet(startJd: Double, obs: Observer, h0: Double = H0_POINT, dirAt: (Double) -> Vec3): RiseSet {
        fun alt(jd: Double) = Frames.altitude(Frames.worldMatrix(jd, obs.lat, obs.lon) * dirAt(jd))
        // Hour angle in degrees, -180..180: zero when the object crosses the meridian (south).
        fun hourAngle(jd: Double): Double {
            val t = Time.centuries(Time.jdTt(jd))
            val d = Frames.j2000ToDate(t) * dirAt(jd)
            return norm180(Time.last(jd, obs.lon) - d.lon() * RAD)
        }

        var rise: Double? = null
        var set: Double? = null
        var transit: Double? = null
        var prevJd = startJd
        var prevAlt = alt(startJd) - h0
        var prevHa = hourAngle(startJd)
        var anyUp = prevAlt > 0
        var anyDown = prevAlt <= 0
        val steps = (1.0 / STEP).toInt()
        for (i in 1..steps) {
            val jd = startJd + i * STEP
            val a = alt(jd) - h0
            val ha = hourAngle(jd)
            if (a > 0) anyUp = true else anyDown = true
            if (rise == null && prevAlt <= 0 && a > 0) rise = bisect(prevJd, jd) { alt(it) - h0 }
            if (set == null && prevAlt > 0 && a <= 0) set = bisect(prevJd, jd) { -(alt(it) - h0) }
            // Hour angle goes from negative (east) to positive (west) at transit; a jump from
            // +180 to -180 is the lower crossing, not a transit.
            if (transit == null && prevHa < 0 && ha >= 0 && ha - prevHa < 90) transit = bisect(prevJd, jd) { hourAngle(it) }
            prevJd = jd
            prevAlt = a
            prevHa = ha
        }
        val alwaysUp = when {
            rise != null || set != null -> null
            !anyDown -> true
            !anyUp -> false
            else -> null
        }
        return RiseSet(rise, transit, set, transit?.let { alt(it) }, alwaysUp)
    }

    /** Rise and set of a body, using its apparent radius for the Sun and Moon. */
    fun riseSet(body: Body, startJd: Double, obs: Observer): RiseSet {
        val h0 = when (body) {
            Body.SUN -> H0_SUN
            Body.MOON -> H0_MOON
            else -> H0_POINT
        }
        return riseSet(startJd, obs, h0) { Ephemeris.of(body, it, obs).dir }
    }

    /**
     * Sunset, dusk, dawn and sunrise around the night that starts on the evening after [noonJd]
     * (pass local noon). Each is null if the Sun doesn't get there (summer at high latitudes).
     */
    fun twilight(noonJd: Double, obs: Observer): Twilight {
        fun sun(jd: Double) = Ephemeris.of(Body.SUN, jd, obs).dir
        // Settings are the first after noon; risings the first after the evening, so dawn always
        // follows dusk even if "noon" is a few hours off.
        val evening = riseSet(noonJd, obs, H0_SUN) { sun(it) }.set ?: (noonJd + 0.25)
        fun crossing(h: Double, falling: Boolean): Double? {
            val r = riseSet(if (falling) noonJd else evening, obs, h) { sun(it) }
            return if (falling) r.set else r.rise
        }
        return Twilight(
            sunset = crossing(H0_SUN, true), civilDusk = crossing(-6.0, true),
            nauticalDusk = crossing(-12.0, true), astroDusk = crossing(-18.0, true),
            astroDawn = crossing(-18.0, false), nauticalDawn = crossing(-12.0, false),
            civilDawn = crossing(-6.0, false), sunrise = crossing(H0_SUN, false),
        )
    }

    /** The Moon's elongation along the ecliptic, 0..360 degrees (0 new, 180 full). */
    fun moonElongation(jdUt: Double): Double {
        val t = Time.centuries(Time.jdTt(jdUt))
        return norm360(Moon.ecliptic(t).lon - Ephemeris.sunEcliptic(t).first)
    }

    /** Days since the last new Moon, from the elongation. */
    fun moonAge(jdUt: Double): Double = moonElongation(jdUt) / 360.0 * SYNODIC_MONTH

    /** The next time after [jdUt] the Moon reaches [phase]. */
    fun nextPhase(jdUt: Double, phase: MoonPhase): Double {
        fun f(jd: Double) = norm180(moonElongation(jd) - phase.elongation)
        var a = jdUt
        var fa = f(a)
        while (true) {
            val b = a + 1.0
            val fb = f(b)
            if (fa < 0 && fb >= 0 && fb - fa < 90) return bisect(a, b) { f(it) }
            a = b
            fa = fb
        }
    }

    /** The next four phases after [jdUt], in date order. */
    fun nextPhases(jdUt: Double): List<Pair<MoonPhase, Double>> =
        MoonPhase.entries.map { it to nextPhase(jdUt, it) }.sortedBy { it.second }

    /** Name of the phase for an elongation in degrees, like "Waxing gibbous". */
    fun phaseName(elongation: Double): String = when (norm360(elongation)) {
        in 0.0..6.0, in 354.0..360.0 -> "New Moon"
        in 6.0..84.0 -> "Waxing crescent"
        in 84.0..96.0 -> "First quarter"
        in 96.0..174.0 -> "Waxing gibbous"
        in 174.0..186.0 -> "Full Moon"
        in 186.0..264.0 -> "Waning gibbous"
        in 264.0..276.0 -> "Last quarter"
        else -> "Waning crescent"
    }

    /** The Julian day between [start] (where f < 0) and [end] (where f >= 0) at which [f] crosses zero, to about a second. */
    private fun bisect(start: Double, end: Double, f: (Double) -> Double): Double {
        val second = 1.0 / 86400
        var before = start
        var after = end
        while (after - before >= second) {
            val middle = (before + after) / 2
            if (f(middle) < 0) before = middle else after = middle
        }
        return (before + after) / 2
    }
}

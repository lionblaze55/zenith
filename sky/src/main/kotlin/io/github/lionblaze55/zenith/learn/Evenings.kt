/*
 * Finds a good evening to look at something, so a lesson about Orion works in June too: it shows
 * the sky as it will be on the next evening when Orion is well up.
 */
package io.github.lionblaze55.zenith.learn

import io.github.lionblaze55.zenith.astro.Body
import io.github.lionblaze55.zenith.astro.Ephemeris
import io.github.lionblaze55.zenith.astro.Frames
import io.github.lionblaze55.zenith.astro.Observer
import io.github.lionblaze55.zenith.astro.Time
import io.github.lionblaze55.zenith.astro.Vec3
import kotlin.math.floor
import kotlin.math.min

/** Evenings at [place], from [now] (Unix milliseconds) to just over a year later. */
class Evenings(private val place: Observer, private val now: Long) {

    /**
     * The next time it's dark and everything [up] points to is well above the horizon: right now if
     * it is, otherwise the best moment of the first evening that will do. Settles for lower down if
     * that's all there is; null if it never gets up at all.
     *
     * [up] gives J2000 directions for a Julian day. [also] is anything else that has to be true.
     */
    fun next(also: (jd: Double) -> Boolean = { true }, up: (jd: Double) -> List<Vec3>): Long? {
        for (lowest in listOf(25.0, 15.0, 8.0)) {
            val jdNow = Time.jdUt(now)
            if (height(jdNow, up(jdNow)) >= lowest && dark(jdNow) && also(jdNow)) return now
            // In Greenwich the Sun is highest when the Julian day is a whole number, and a degree further
            // east 1/360 of a day sooner. This evening follows the last time that happened.
            val east = place.lon / 360.0
            val today = floor(jdNow + east) - east
            var day = 0
            while (day <= 370) {
                evening(today + day, lowest, jdNow, up, also)?.let { return Time.epochMs(it) }
                day += if (day < 10) 1 else 4
            }
        }
        return null
    }

    /** The best moment of the evening after [noon], or null if there isn't one. */
    private fun evening(
        noon: Double, lowest: Double, earliest: Double, up: (Double) -> List<Vec3>, also: (Double) -> Boolean,
    ): Double? {
        var best: Double? = null
        var bestHeight = lowest
        for (step in 0..24) {
            val jd = noon + (4 + step / 3.0) / 24   // every 20 minutes from 4 in the afternoon to midnight, by the Sun
            if (jd < earliest) continue
            // (The Sun is the slowest to work out, so that's checked last.)
            val height = height(jd, up(jd))
            if (height >= bestHeight && dark(jd) && also(jd)) {
                best = jd
                bestHeight = height + 1   // only later if it's clearly better
            }
        }
        return best
    }

    /**
     * How high the lowest of [directions] is, in degrees. Less if the highest is close to straight up,
     * where it's hard to look.
     */
    private fun height(jd: Double, directions: List<Vec3>): Double {
        if (directions.isEmpty()) return 90.0
        val world = Frames.worldMatrix(jd, place.lat, place.lon)
        val heights = directions.map { Frames.altitude(world * it) }
        return min(heights.min(), 110 - heights.max())
    }

    /** True once the brighter stars are out. */
    private fun dark(jd: Double) =
        Frames.altitude(Frames.worldMatrix(jd, place.lat, place.lon) * Ephemeris.of(Body.SUN, jd, place).dir) < -12
}

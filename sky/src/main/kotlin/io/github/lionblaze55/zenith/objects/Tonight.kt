/*
 * The "Tonight" summary: when it gets dark, the Moon, which planets are up and when, and the
 * meteor showers coming up (from MeteorShowers.kt).
 */
package io.github.lionblaze55.zenith.objects

import io.github.lionblaze55.zenith.astro.Body
import io.github.lionblaze55.zenith.astro.Ephemeris
import io.github.lionblaze55.zenith.astro.Events
import io.github.lionblaze55.zenith.astro.Frames
import io.github.lionblaze55.zenith.astro.MoonPhase
import io.github.lionblaze55.zenith.astro.Observer
import io.github.lionblaze55.zenith.astro.RiseSet
import io.github.lionblaze55.zenith.astro.Time
import io.github.lionblaze55.zenith.astro.Twilight
import java.time.LocalDate
import java.time.ZoneOffset

/** How a planet does through one night. */
data class PlanetTonight(
    val body: Body,
    val magnitude: Double,
    val riseSet: RiseSet,
    /** Start and end (Julian days) of the time it's above 10° in a dark-ish sky, or null. */
    val visible: Pair<Double, Double>?,
    /** Highest altitude during the night, and its azimuth then. Degrees. */
    val bestAlt: Double,
    val bestAz: Double,
    /** Name of the constellation it's in. */
    val constellation: String?,
)

/** Everything the Tonight page shows. The Moon's numbers are for the middle of the night. */
data class TonightReport(
    val twilight: Twilight,
    val moonRiseSet: RiseSet,
    /** Lit fraction, 0..1. */
    val moonIllumination: Double,
    /** Degrees ahead of the Sun: 0 new, 180 full. */
    val moonElongation: Double,
    /** Like "Waxing gibbous". */
    val moonPhaseName: String,
    /** The next four phases with their Julian days, in date order. */
    val nextPhases: List<Pair<MoonPhase, Double>>,
    val planets: List<PlanetTonight>,
    val showers: List<MeteorShower>,
)

class Tonight(private val objects: SkyObjects) {

    /** The night that begins on the evening of [date] at the place in [obs]. */
    fun report(date: LocalDate, obs: Observer): TonightReport {
        // Solar noon at the place: the Sun crosses the meridian at 12:00 UT in Greenwich and 4
        // minutes earlier for every degree east. (Not the phone's noon, which may be elsewhere.)
        val midnightUt = date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        val noonJd = Time.jdUt(midnightUt) + 0.5 - obs.lon / 360.0
        val twilight = Events.twilight(noonJd, obs)
        // "Tonight" runs from dusk (or 18:00 if there isn't one) to dawn (or 06:00).
        val nightStart = twilight.civilDusk ?: twilight.sunset ?: (noonJd + 0.25)
        val nightEnd = twilight.civilDawn ?: twilight.sunrise ?: (noonJd + 0.75)
        val midnight = (nightStart + nightEnd) / 2
        val moonElongation = Events.moonElongation(midnight)
        val planets = Body.entries.filter { it.isPlanet && it != Body.PLUTO }.map { planet(it, noonJd, nightStart, nightEnd, obs) }
        return TonightReport(
            twilight = twilight,
            moonRiseSet = Events.riseSet(Body.MOON, noonJd, obs),
            moonIllumination = Ephemeris.of(Body.MOON, midnight, obs).illuminated,
            moonElongation = moonElongation,
            moonPhaseName = Events.phaseName(moonElongation),
            nextPhases = Events.nextPhases(noonJd),
            // The ones you can see first, brightest first.
            planets = planets.sortedWith(compareBy({ it.visible == null }, { it.magnitude })),
            showers = MeteorShowers.between(date, date.plusDays(60)),
        )
    }

    /** Follows a planet through the night in 48 steps, to see when it's up and where it's best. */
    private fun planet(body: Body, noonJd: Double, start: Double, end: Double, obs: Observer): PlanetTonight {
        val steps = 48
        var firstUp: Double? = null
        var lastUp: Double? = null
        var bestAlt = -90.0
        var bestAz = 0.0
        for (i in 0..steps) {
            val jd = start + (end - start) * i / steps
            val h = Frames.worldMatrix(jd, obs.lat, obs.lon) * Ephemeris.of(body, jd, obs).dir
            val alt = Frames.altitude(h)
            if (alt > bestAlt) {
                bestAlt = alt
                bestAz = Frames.azimuth(h)
            }
            if (alt > 10) {
                if (firstUp == null) firstUp = jd
                lastUp = jd
            }
        }
        val midnight = Ephemeris.of(body, (start + end) / 2, obs)
        val brightEnough = midnight.magnitude < 7
        return PlanetTonight(
            body = body,
            magnitude = midnight.magnitude,
            riseSet = Events.riseSet(body, noonJd, obs),
            visible = if (firstUp != null && lastUp != null && brightEnough) firstUp to lastUp else null,
            bestAlt = bestAlt,
            bestAz = bestAz,
            constellation = objects.constellationAt(midnight.dir)?.let { objects.catalog.constellation(it)?.name },
        )
    }
}

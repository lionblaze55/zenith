/*
 * The "Tonight" summary: when it gets dark, the Moon, which planets are up and when, and the
 * meteor showers coming up.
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
import io.github.lionblaze55.zenith.astro.Vec3
import java.time.LocalDate
import java.time.MonthDay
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

/** A meteor shower in one particular year. */
data class MeteorShower(
    val name: String,
    val peak: LocalDate,
    val start: LocalDate,
    val end: LocalDate,
    /** Zenithal hourly rate: meteors per hour under ideal skies at the peak. */
    val zhr: Int,
    /** Where on the sky the meteors seem to come from (J2000). */
    val radiant: Vec3,
    /** The comet or asteroid that left the dust, like "comet Halley". */
    val parent: String,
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
            showers = upcomingShowers(date),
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

    /** Showers whose activity overlaps the next 60 days. */
    fun upcomingShowers(from: LocalDate): List<MeteorShower> =
        listOf(from.year, from.year + 1)
            .flatMap { year -> SHOWERS.map { it.inYear(year) } }
            .filter { it.end >= from && it.start <= from.plusDays(60) }
            .distinctBy { it.name }
            .sortedBy { it.peak }

    /** A shower's usual dates, as month and day. [ra] and [dec]: its radiant, degrees. */
    private class Shower(
        val name: String, val start: MonthDay, val peak: MonthDay, val end: MonthDay,
        val zhr: Int, val ra: Double, val dec: Double, val parent: String,
    ) {
        /** The dates for the shower that peaks in [year]. Around New Year it may start or end in another. */
        fun inYear(year: Int) = MeteorShower(
            name = name,
            peak = peak.atYear(year),
            start = start.atYear(if (start > peak) year - 1 else year),
            end = end.atYear(if (end < peak) year + 1 else year),
            zhr = zhr, radiant = Vec3.fromRaDecDeg(ra, dec), parent = parent,
        )
    }

    private companion object {
        /** A date like "8-12" for August 12. */
        fun day(monthAndDay: String): MonthDay = monthAndDay.split('-').let { (m, d) -> MonthDay.of(m.toInt(), d.toInt()) }

        // The major annual showers (International Meteor Organization calendar, typical dates).
        val SHOWERS = listOf(
            //     name                        starts        peaks         ends          ZHR  radiant RA, Dec  from
            Shower("Quadrantids",              day("12-28"), day("1-3"),   day("1-12"),  110, 230.0,  49.0, "asteroid 2003 EH1"),
            Shower("Lyrids",                   day("4-14"),  day("4-22"),  day("4-30"),   18, 271.0,  34.0, "comet Thatcher"),
            Shower("Eta Aquariids",            day("4-19"),  day("5-6"),   day("5-28"),   50, 338.0,  -1.0, "comet Halley"),
            Shower("Southern Delta Aquariids", day("7-12"),  day("7-31"),  day("8-23"),   25, 340.0, -16.0, "comet 96P/Machholz"),
            Shower("Perseids",                 day("7-17"),  day("8-12"),  day("8-24"),  100,  48.0,  58.0, "comet Swift-Tuttle"),
            Shower("Draconids",                day("10-6"),  day("10-8"),  day("10-10"),  10, 262.0,  54.0, "comet Giacobini-Zinner"),
            Shower("Orionids",                 day("10-2"),  day("10-21"), day("11-7"),   20,  95.0,  16.0, "comet Halley"),
            Shower("Leonids",                  day("11-6"),  day("11-17"), day("11-30"),  15, 152.0,  22.0, "comet Tempel-Tuttle"),
            Shower("Geminids",                 day("12-4"),  day("12-14"), day("12-20"), 150, 112.0,  33.0, "asteroid 3200 Phaethon"),
            Shower("Ursids",                   day("12-17"), day("12-22"), day("12-26"),  10, 217.0,  76.0, "comet Tuttle"),
        )
    }
}

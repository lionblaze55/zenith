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
import java.time.ZoneId

data class PlanetTonight(
    val body: Body,
    val magnitude: Double,
    val riseSet: RiseSet,
    /** Start and end (Julian days) of the time it's above 10° in a dark-ish sky, or null. */
    val visible: Pair<Double, Double>?,
    /** Highest altitude while visible, and its azimuth then. */
    val bestAlt: Double, val bestAz: Double,
    val constellation: String?,
)

data class MeteorShower(
    val name: String, val peak: LocalDate, val start: LocalDate, val end: LocalDate,
    /** Meteors per hour under ideal skies at the peak. */
    val zhr: Int, val radiant: Vec3, val parent: String,
)

data class TonightReport(
    val date: LocalDate,
    val twilight: Twilight,
    val moonRiseSet: RiseSet,
    val moonIllumination: Double,
    val moonElongation: Double,
    val moonPhaseName: String,
    val nextPhases: List<Pair<MoonPhase, Double>>,
    val planets: List<PlanetTonight>,
    val showers: List<MeteorShower>,
)

class Tonight(private val objects: SkyObjects) {

    /** The night that begins on the evening of [date] (local time in [zone]). */
    fun report(date: LocalDate, zone: ZoneId, obs: Observer): TonightReport {
        // Local solar noon at the place (not the phone's time zone, which may be elsewhere).
        val noonJd = Time.jdUt(date.atStartOfDay(java.time.ZoneOffset.UTC).toInstant().toEpochMilli()) + 0.5 - obs.lon / 360.0
        val tw = Events.twilight(noonJd, obs)
        // "Evening" runs from sunset (or 18:00 if there isn't one) to sunrise (or 06:00).
        val nightStart = tw.civilDusk ?: tw.sunset ?: (noonJd + 0.25)
        val nightEnd = tw.civilDawn ?: tw.sunrise ?: (noonJd + 0.75)
        val moonJd = (nightStart + nightEnd) / 2
        val moon = Ephemeris.of(Body.MOON, moonJd, obs)
        val el = Events.moonElongation(moonJd)
        val planets = Body.entries.filter { it.isPlanet && it != Body.PLUTO }.map { planetTonight(it, noonJd, nightStart, nightEnd, obs) }
        return TonightReport(
            date, tw, Events.riseSet(Body.MOON, noonJd, obs), moon.illuminated, el, Events.phaseName(el),
            Events.nextPhases(noonJd), planets.sortedWith(compareBy({ it.visible == null }, { it.magnitude })),
            upcomingShowers(date),
        )
    }

    private fun planetTonight(body: Body, noonJd: Double, start: Double, end: Double, obs: Observer): PlanetTonight {
        val rs = Events.riseSet(body, noonJd, obs)
        var first: Double? = null; var last: Double? = null
        var bestAlt = -90.0; var bestAz = 0.0
        val steps = 48
        for (i in 0..steps) {
            val jd = start + (end - start) * i / steps
            val s = Ephemeris.of(body, jd, obs)
            val h = Frames.worldMatrix(jd, obs.lat, obs.lon) * s.dir
            val alt = Frames.altitude(h)
            if (alt > bestAlt) { bestAlt = alt; bestAz = Frames.azimuth(h) }
            if (alt > 10) { if (first == null) first = jd; last = jd }
        }
        val mag = Ephemeris.of(body, (start + end) / 2, obs).magnitude
        val dir = Ephemeris.of(body, (start + end) / 2, obs).dir
        val con = objects.constellationAt(dir)?.let { objects.catalog.constellation(it)?.name }
        val visible = if (first != null && last != null && mag < 7) first to last else null
        return PlanetTonight(body, mag, rs, visible, bestAlt, bestAz, con)
    }

    /** Showers whose activity overlaps the next 60 days. */
    fun upcomingShowers(from: LocalDate): List<MeteorShower> {
        val out = ArrayList<MeteorShower>()
        for (year in listOf(from.year, from.year + 1)) {
            for (s in SHOWERS) {
                val peak = LocalDate.of(year, s.peakMonth, s.peakDay)
                val start = LocalDate.of(if (s.startMonth > s.peakMonth) year - 1 else year, s.startMonth, s.startDay)
                val end = LocalDate.of(if (s.endMonth < s.peakMonth) year + 1 else year, s.endMonth, s.endDay)
                if (end >= from && start <= from.plusDays(60)) {
                    out += MeteorShower(s.name, peak, start, end, s.zhr, Vec3.fromRaDecDeg(s.ra, s.dec), s.parent)
                }
            }
        }
        return out.distinctBy { it.name }.sortedBy { it.peak }
    }

    private class Shower(
        val name: String, val startMonth: Int, val startDay: Int, val peakMonth: Int, val peakDay: Int,
        val endMonth: Int, val endDay: Int, val zhr: Int, val ra: Double, val dec: Double, val parent: String,
    )

    companion object {
        // The major annual showers (International Meteor Organization calendar, typical dates).
        private val SHOWERS = listOf(
            Shower("Quadrantids", 12, 28, 1, 3, 1, 12, 110, 230.0, 49.0, "asteroid 2003 EH1"),
            Shower("Lyrids", 4, 14, 4, 22, 4, 30, 18, 271.0, 34.0, "comet Thatcher"),
            Shower("Eta Aquariids", 4, 19, 5, 6, 5, 28, 50, 338.0, -1.0, "comet Halley"),
            Shower("Southern Delta Aquariids", 7, 12, 7, 31, 8, 23, 25, 340.0, -16.0, "comet 96P/Machholz"),
            Shower("Perseids", 7, 17, 8, 12, 8, 24, 100, 48.0, 58.0, "comet Swift-Tuttle"),
            Shower("Draconids", 10, 6, 10, 8, 10, 10, 10, 262.0, 54.0, "comet Giacobini-Zinner"),
            Shower("Orionids", 10, 2, 10, 21, 11, 7, 20, 95.0, 16.0, "comet Halley"),
            Shower("Leonids", 11, 6, 11, 17, 11, 30, 15, 152.0, 22.0, "comet Tempel-Tuttle"),
            Shower("Geminids", 12, 4, 12, 14, 12, 20, 150, 112.0, 33.0, "asteroid 3200 Phaethon"),
            Shower("Ursids", 12, 17, 12, 22, 12, 26, 10, 217.0, 76.0, "comet Tuttle"),
        )
    }
}

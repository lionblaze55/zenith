/*
 * The yearly meteor showers. To add one, add a line to the table at the bottom.
 */
package io.github.lionblaze55.zenith.objects

import io.github.lionblaze55.zenith.astro.Vec3
import java.time.LocalDate
import java.time.MonthDay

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

object MeteorShowers {
    /** Showers active on any day from [first] to [last], in order of their peak. */
    fun between(first: LocalDate, last: LocalDate): List<MeteorShower> =
        // A shower that peaks just after New Year starts in December, so look a year further.
        (first.year..last.year + 1)
            .flatMap { year -> YEARLY.map { it.inYear(year) } }
            .filter { it.start <= last && it.end >= first }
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
            zhr = zhr,
            radiant = Vec3.fromRaDecDeg(ra, dec),
            parent = parent,
        )
    }

    /** A date like "8-12" for August 12. */
    private fun day(monthAndDay: String): MonthDay = monthAndDay.split('-').let { (m, d) -> MonthDay.of(m.toInt(), d.toInt()) }

    // The major annual showers, from the International Meteor Organization's calendar. The dates are
    // the usual ones; the exact peak moves by a day or so from year to year.
    private val YEARLY = listOf(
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

/*
 * Numbers turned into the words shown on cards and lists: "638×", "24.8 light minutes",
 * "5h 55m 10s", "SSW". Dates and times are formatted in the app (ui/Format.kt), because they follow
 * the phone's settings.
 */
package io.github.lionblaze55.zenith.objects

import io.github.lionblaze55.zenith.astro.RAD
import io.github.lionblaze55.zenith.astro.Vec3
import io.github.lionblaze55.zenith.astro.norm360
import kotlin.math.abs
import kotlin.math.roundToLong

object FactText {
    /** [x] with a fixed number of decimals, in the phone's style ("1.50" or "1,50"). */
    fun decimals(x: Double, digits: Int): String = "%.${digits}f".format(x)

    /** A whole number with separators: "12,345". */
    fun whole(n: Long): String = "%,d".format(n)

    /** "638×", "1.7×", "0.27×" style multipliers. */
    fun times(x: Double): String = when {
        x >= 100 -> "${whole(x.roundToLong())}×"
        x >= 10 -> "${x.roundToLong()}×"
        x >= 1 -> "${decimals(x, 1)}×"
        x >= 0.01 -> "${decimals(x, 2)}×"
        else -> "${decimals(x, 3)}×"
    }

    /** An angle in degrees as °, ′ or ″, whichever reads best. */
    fun angle(deg: Double): String = when {
        deg >= 1 -> "${decimals(deg, 1)}°"
        deg * 60 >= 1 -> "${decimals(deg * 60, 1)}′"
        else -> "${decimals(deg * 3600, 1)}″"
    }

    /** How long light takes to cover [au], like "43 light minutes". */
    fun lightTime(au: Double): String {
        val minutes = au * 8.3167
        return if (minutes < 60) "${minutes.toInt()} light minutes" else "${decimals(minutes / 60, 1)} light hours"
    }

    /** Parsecs in light years. */
    fun lightYears(parsecs: Double): Long = (parsecs * 3.26156).roundToLong()

    /** Right ascension of a J2000 direction, as "5h 55m 10s". */
    fun rightAscension(dir: Vec3): String {
        val hours = dir.lon() * RAD / 15
        val h = hours.toInt()
        val minutes = (hours - h) * 60
        val m = minutes.toInt()
        val s = ((minutes - m) * 60).toInt()
        return "${h}h ${m}m ${s}s"
    }

    /** Declination of a J2000 direction, as "+7° 24′". */
    fun declination(dir: Vec3): String {
        val degrees = dir.lat() * RAD
        val sign = if (degrees < 0) "−" else "+"
        val d = abs(degrees).toInt()
        val m = ((abs(degrees) - d) * 60).toInt()
        return "$sign$d° $m′"
    }

    private val COMPASS =
        listOf("N", "NNE", "NE", "ENE", "E", "ESE", "SE", "SSE", "S", "SSW", "SW", "WSW", "W", "WNW", "NW", "NNW")

    /** Compass name for an azimuth in degrees, like "NE" or "SSW". */
    fun compass(azimuth: Double): String = COMPASS[((norm360(azimuth) + 11.25) / 22.5).toInt() % 16]
}

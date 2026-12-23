/*
 * Times and dates in the phone's own format (12 or 24 hour, local language).
 */
package io.github.lionblaze55.zenith.ui

import android.content.Context
import android.text.format.DateFormat
import io.github.lionblaze55.zenith.astro.Time
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import kotlin.math.abs

object Format {
    private fun zone() = ZoneId.systemDefault()

    fun time(ctx: Context, epochMs: Long): String {
        val pattern = if (DateFormat.is24HourFormat(ctx)) "HH:mm" else "h:mm a"
        return DateTimeFormatter.ofPattern(pattern, Locale.getDefault()).format(Instant.ofEpochMilli(epochMs).atZone(zone()))
    }

    fun timeJd(ctx: Context, jd: Double?): String = jd?.let { time(ctx, Time.epochMs(it)) } ?: "—"

    /** "Fri, Dec 19". */
    fun dayShort(epochMs: Long): String =
        DateTimeFormatter.ofPattern("EEE, MMM d", Locale.getDefault()).format(Instant.ofEpochMilli(epochMs).atZone(zone()))

    /** "Friday, December 19, 2026". */
    fun dayLong(epochMs: Long): String =
        DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL).withLocale(Locale.getDefault())
            .format(Instant.ofEpochMilli(epochMs).atZone(zone()))

    fun year(epochMs: Long): Int = Instant.ofEpochMilli(epochMs).atZone(zone()).year

    /** "+3 h 20 min", "−2 days", or "" when within a minute. */
    fun offset(deltaMs: Long): String {
        val a = abs(deltaMs)
        val sign = if (deltaMs < 0) "−" else "+"
        val min = a / 60_000
        return when {
            min < 1 -> ""
            min < 60 -> "$sign$min min"
            min < 48 * 60 -> "$sign${min / 60} h${if (min % 60 != 0L) " ${min % 60} min" else ""}"
            min < 60L * 24 * 400 -> "$sign${min / 1440} days"
            else -> "$sign${"%.1f".format(min / 1440 / 365.25)} years"
        }
    }

    fun degrees(x: Double) = "${Math.round(x)}°"

    /** "85%" for 0.85. */
    fun percent(x: Float) = "${(x * 100).toInt()}%"
}

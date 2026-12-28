/*
 * Times and dates in the phone's own format (12 or 24 hour, local language).
 */
package io.github.lionblaze55.zenith.ui

import android.content.Context
import android.text.format.DateFormat
import io.github.lionblaze55.zenith.astro.Time
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.temporal.TemporalAccessor
import java.util.Locale
import kotlin.math.abs

object Format {
    private fun local(epochMs: Long): ZonedDateTime = Instant.ofEpochMilli(epochMs).atZone(ZoneId.systemDefault())
    private fun pattern(p: String) = DateTimeFormatter.ofPattern(p, Locale.getDefault())

    // ---- Times and dates. epochMs is Unix milliseconds ----

    /** "21:40" or "9:40 PM", whichever the phone uses. */
    fun time(ctx: Context, epochMs: Long): String =
        pattern(if (DateFormat.is24HourFormat(ctx)) "HH:mm" else "h:mm a").format(local(epochMs))

    /** The same for a Julian day; "—" for null. */
    fun timeJd(ctx: Context, jd: Double?): String = jd?.let { time(ctx, Time.epochMs(it)) } ?: "—"

    /** "Fri, Dec 19". */
    fun dayShort(epochMs: Long): String = pattern("EEE, MMM d").format(local(epochMs))

    /** "Friday, December 19, 2026". */
    fun dayLong(epochMs: Long): String =
        DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL).withLocale(Locale.getDefault()).format(local(epochMs))

    /** "Dec 19". */
    fun monthAndDay(date: TemporalAccessor): String = pattern("MMM d").format(date)

    fun year(epochMs: Long): Int = local(epochMs).year

    /** "+3 h 20 min", "−2 days", or "" when within a minute. */
    fun offset(deltaMs: Long): String {
        val sign = if (deltaMs < 0) "−" else "+"
        val minutes = abs(deltaMs) / 60_000
        val days = minutes / (24 * 60)
        return when {
            minutes < 1 -> ""
            minutes < 60 -> "$sign$minutes min"
            days < 2 -> "$sign${minutes / 60} h${if (minutes % 60 != 0L) " ${minutes % 60} min" else ""}"
            days < 400 -> "$sign$days days"
            else -> "$sign${"%.1f".format(days / 365.25)} years"
        }
    }

    // ---- Numbers ----

    /** "42°". */
    fun degrees(x: Double) = "${Math.round(x)}°"

    /** "85%" for 0.85. */
    fun percent(x: Float) = "${(x * 100).toInt()}%"
}

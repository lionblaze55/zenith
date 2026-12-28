/*
 * Tonight: when it gets properly dark, the Moon, which planets you can see and when, the
 * Moon's next phases and the meteor showers coming up.
 */
package io.github.lionblaze55.zenith.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import io.github.lionblaze55.zenith.astro.Body
import io.github.lionblaze55.zenith.astro.RiseSet
import io.github.lionblaze55.zenith.astro.Time
import io.github.lionblaze55.zenith.objects.FactText
import io.github.lionblaze55.zenith.objects.MeteorShower
import io.github.lionblaze55.zenith.objects.PlanetTonight
import io.github.lionblaze55.zenith.objects.SkyObject
import io.github.lionblaze55.zenith.objects.Tonight
import io.github.lionblaze55.zenith.objects.TonightReport
import io.github.lionblaze55.zenith.sky.SkyController
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** [onShow] turns the sky to something that was tapped. */
@Composable
fun TonightPage(sky: SkyController, onClose: () -> Unit, onShow: (SkyObject) -> Unit) {
    val zone = ZoneId.systemDefault()
    // The night that's coming (or under way): before noon, that's last night.
    val now = Instant.ofEpochMilli(sky.clock.now()).atZone(zone)
    val date = if (now.hour < 12) now.toLocalDate().minusDays(1) else now.toLocalDate()
    val evening = date.atTime(20, 0).atZone(zone).toInstant().toEpochMilli()
    val report by produceState<TonightReport?>(null, date, sky.place) {
        value = withContext(Dispatchers.Default) { Tonight(sky.objects).report(date, sky.observer()) }
    }
    Column(Modifier.fillMaxSize().statusBarsPadding().padding(horizontal = 16.dp)) {
        PageHeader("Tonight", "${Format.dayLong(evening)} · ${sky.place.name}", onClose)
        val r = report
        if (r == null) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = LocalPalette.current.accent)
            }
            return
        }
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).widthIn(max = 640.dp)) {
            DarknessCard(r)
            MoonCard(r, onClick = { onShow(SkyObject.Planet(Body.MOON)) })
            SectionLabel("Planets")
            r.planets.forEach { PlanetCard(it, onClick = { onShow(SkyObject.Planet(it.body)) }) }
            if (r.showers.isNotEmpty()) {
                SectionLabel("Meteor showers")
                r.showers.forEach { ShowerCard(it) }
                Text(
                    "Rates are for a perfectly dark sky with the radiant overhead; expect fewer.",
                    style = MaterialTheme.typography.bodySmall, color = LocalPalette.current.textFaint,
                    modifier = Modifier.padding(top = 4.dp, start = 4.dp),
                )
            }
            Spacer(Modifier.navigationBarsPadding().height(32.dp))
        }
    }
}

/** When the Sun sets, when it's dark, and a picture of the night. */
@Composable
private fun DarknessCard(r: TonightReport) = Card {
    val ctx = LocalContext.current
    val tw = r.twilight
    val summary = when {
        tw.astroDusk != null && tw.astroDawn != null ->
            "Fully dark from ${Format.timeJd(ctx, tw.astroDusk)} to ${Format.timeJd(ctx, tw.astroDawn)}"
        tw.sunset == null -> "The Sun doesn't set tonight"
        else -> "Twilight lasts all night: it never gets fully dark"
    }
    Text("Darkness", style = MaterialTheme.typography.titleMedium)
    Spacer(Modifier.height(4.dp))
    Text(summary, style = MaterialTheme.typography.bodyMedium, color = LocalPalette.current.textDim)
    Spacer(Modifier.height(16.dp))
    NightBar(r)
    Spacer(Modifier.height(12.dp))
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Fact("Sunset", Format.timeJd(ctx, tw.sunset))
        Fact("Dark", Format.timeJd(ctx, tw.astroDusk ?: tw.nauticalDusk))
        Fact("Dawn", Format.timeJd(ctx, tw.astroDawn ?: tw.nauticalDawn))
        Fact("Sunrise", Format.timeJd(ctx, tw.sunrise))
    }
}

@Composable
private fun MoonCard(r: TonightReport, onClick: () -> Unit) = Card(onClick) {
    val p = LocalPalette.current
    val ctx = LocalContext.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        BodyPicture(Body.MOON, 76.dp, r.moonIllumination, r.moonElongation)
        Spacer(Modifier.width(18.dp))
        Column(Modifier.weight(1f)) {
            Text(r.moonPhaseName, style = MaterialTheme.typography.titleLarge)
            Text("${(r.moonIllumination * 100).toInt()}% lit", style = MaterialTheme.typography.bodyMedium, color = p.textDim)
            Spacer(Modifier.height(8.dp))
            Text(
                "Rises ${Format.timeJd(ctx, r.moonRiseSet.rise)} · Sets ${Format.timeJd(ctx, r.moonRiseSet.set)}",
                style = MaterialTheme.typography.bodySmall, color = p.textDim,
            )
        }
    }
    Spacer(Modifier.height(14.dp))
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        r.nextPhases.forEach { (phase, jd) ->
            val day = Instant.ofEpochMilli(Time.epochMs(jd)).atZone(ZoneId.systemDefault())
            Fact(phase.label.replace(" Moon", ""), Format.monthAndDay(day))
        }
    }
}

@Composable
private fun PlanetCard(planet: PlanetTonight, onClick: () -> Unit) = Card(onClick) {
    val p = LocalPalette.current
    val ctx = LocalContext.current
    val seen = planet.visible
    val summary = when {
        seen != null -> "Visible ${Format.timeJd(ctx, seen.first)} – ${Format.timeJd(ctx, seen.second)} · " +
            "best ${Format.degrees(planet.bestAlt)} up in the ${FactText.compass(planet.bestAz)}"
        planet.magnitude >= 7 -> "Too faint to see without a telescope"
        else -> "Not well placed tonight"
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        BodyPicture(planet.body, 44.dp)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(planet.body.label, style = MaterialTheme.typography.titleMedium)
            Text(summary, style = MaterialTheme.typography.bodySmall, color = if (seen != null) p.good else p.textDim)
        }
        Column(horizontalAlignment = Alignment.End) {
            Text("mag ${FactText.decimals(planet.magnitude, 1)}", style = MaterialTheme.typography.labelMedium, color = p.textDim)
            planet.constellation?.let { Text(it, style = MaterialTheme.typography.labelMedium, color = p.textFaint) }
        }
    }
}

@Composable
private fun ShowerCard(s: MeteorShower) = Card {
    val p = LocalPalette.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(s.name, style = MaterialTheme.typography.titleMedium)
            Text(
                "Peaks ${Format.monthAndDay(s.peak)} · active ${Format.monthAndDay(s.start)} – ${Format.monthAndDay(s.end)}",
                style = MaterialTheme.typography.bodySmall, color = p.textDim,
            )
            Text("From ${s.parent}", style = MaterialTheme.typography.bodySmall, color = p.textFaint)
        }
        Column(horizontalAlignment = Alignment.End) {
            Text("${s.zhr}", style = MaterialTheme.typography.titleLarge, color = p.accent)
            Text("per hour", style = MaterialTheme.typography.labelMedium, color = p.textDim)
        }
    }
}

/** A panel on this page. With [onClick] it can be tapped. */
@Composable
private fun Card(onClick: (() -> Unit)? = null, content: @Composable () -> Unit) {
    Glass(
        Modifier.fillMaxWidth().padding(vertical = 6.dp).clip(RoundedCornerShape(24.dp))
            .let { if (onClick != null) it.clickable(onClick = onClick) else it },
    ) {
        Column(Modifier.padding(18.dp)) { content() }
    }
}

/**
 * The night from sunset to sunrise as a band: day blue fading through twilight to dark and back, with
 * a line for when the Moon is up.
 */
@Composable
private fun NightBar(r: TonightReport) {
    val p = LocalPalette.current
    val tw = r.twilight
    val start = tw.sunset ?: return
    val end = tw.sunrise ?: return
    /** How far through the night a moment is, 0..1. */
    fun share(jd: Double?) = jd?.let { ((it - start) / (end - start)).toFloat().coerceIn(0f, 1f) }
    val sky = listOfNotNull(
        0f to SUNSET_BLUE,
        share(tw.civilDusk)?.let { it to CIVIL_BLUE },
        share(tw.nauticalDusk)?.let { it to NAUTICAL_BLUE },
        share(tw.astroDusk)?.let { it to DARK },
        share(tw.astroDawn)?.let { it to DARK },
        share(tw.nauticalDawn)?.let { it to NAUTICAL_BLUE },
        share(tw.civilDawn)?.let { it to CIVIL_BLUE },
        1f to SUNSET_BLUE,
    ).sortedBy { it.first }.toTypedArray()
    val nightVision = p === NightPalette
    val moonColour = (if (nightVision) p.text else Color(0xFFDCE4F5)).copy(alpha = 0.55f)
    Canvas(Modifier.fillMaxWidth().height(34.dp)) {
        val corners = CornerRadius(14f, 14f)
        drawRoundRect(Brush.horizontalGradient(*sky), cornerRadius = corners)
        if (nightVision) drawRoundRect(Color(0xAA200000), cornerRadius = corners)

        // The Moon's time above the horizon, as a pale line along the bottom.
        for ((from, to) in moonUp(r.moonRiseSet, start, end)) {
            val left = (share(from)!! * size.width).coerceAtLeast(8f)
            val right = (share(to)!! * size.width).coerceAtMost(size.width - 8f)
            if (right > left) drawLine(moonColour, Offset(left, size.height - 7f), Offset(right, size.height - 7f), strokeWidth = 4f)
        }
        drawRoundRect(p.stroke, cornerRadius = corners, style = Stroke(2f))
    }
}

/** The times between [start] and [end] (Julian days) when the Moon is up: none, one stretch, or two if it sets and rises again. */
internal fun moonUp(moon: RiseSet, start: Double, end: Double): List<Pair<Double, Double>> {
    val rise = moon.rise
    val set = moon.set
    val up = when {
        rise == null && set == null -> if (moon.alwaysUp == true) listOf(start to end) else emptyList()
        rise == null -> listOf(start to set!!)
        set == null -> listOf(rise to end)
        rise < set -> listOf(rise to set)
        else -> listOf(start to set, rise to end)
    }
    return up.map { (from, to) -> maxOf(from, start) to minOf(to, end) }.filter { (from, to) -> to > from }
}

private val SUNSET_BLUE = Color(0xFF3A5A8C)
private val CIVIL_BLUE = Color(0xFF1C2C52)
private val NAUTICAL_BLUE = Color(0xFF0C1430)
private val DARK = Color(0xFF03050C)

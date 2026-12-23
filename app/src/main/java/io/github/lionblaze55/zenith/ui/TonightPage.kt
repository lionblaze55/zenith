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
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import io.github.lionblaze55.zenith.astro.Body
import io.github.lionblaze55.zenith.astro.Time
import io.github.lionblaze55.zenith.objects.SkyObjects
import io.github.lionblaze55.zenith.objects.Tonight
import io.github.lionblaze55.zenith.objects.TonightReport
import io.github.lionblaze55.zenith.render.SkyObject
import io.github.lionblaze55.zenith.sky.SkyController
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun TonightPage(sky: SkyController, onClose: () -> Unit, onShow: (SkyObject) -> Unit) {
    val p = LocalPalette.current
    val ctx = LocalContext.current
    val zone = ZoneId.systemDefault()
    // The night that's coming (or under way): before noon, that's last night.
    val t = sky.clock.now()
    val local = Instant.ofEpochMilli(t).atZone(zone)
    val date = if (local.hour < 12) local.toLocalDate().minusDays(1) else local.toLocalDate()
    val report by produceState<TonightReport?>(null, date, sky.place) {
        value = withContext(Dispatchers.Default) { Tonight(sky.objects).report(date, zone, sky.observer()) }
    }
    Column(Modifier.fillMaxSize().statusBarsPadding().padding(horizontal = 16.dp)) {
        PageHeader("Tonight", "${Format.dayLong(date.atTime(20, 0).atZone(zone).toInstant().toEpochMilli())} · ${sky.place.name}", onClose)
        val r = report
        if (r == null) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = p.accent) }
            return
        }
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).widthIn(max = 640.dp)) {
            Card {
                Text("Darkness", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(4.dp))
                val tw = r.twilight
                Text(
                    when {
                        tw.astroDusk != null && tw.astroDawn != null ->
                            "Fully dark from ${Format.timeJd(ctx, tw.astroDusk)} to ${Format.timeJd(ctx, tw.astroDawn)}"
                        tw.sunset == null -> "The Sun doesn't set tonight"
                        else -> "Twilight lasts all night: it never gets fully dark"
                    },
                    style = MaterialTheme.typography.bodyMedium, color = p.textDim,
                )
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

            Card(onClick = { onShow(SkyObject.Planet(Body.MOON)) }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    BodyPicture(Body.MOON, 76.dp, r.moonIllumination, r.moonElongation)
                    Spacer(Modifier.width(18.dp))
                    Column(Modifier.weight(1f)) {
                        Text(r.moonPhaseName, style = MaterialTheme.typography.titleLarge)
                        Text("${(r.moonIllumination * 100).toInt()}% lit", style = MaterialTheme.typography.bodyMedium, color = p.textDim)
                        Spacer(Modifier.height(8.dp))
                        Text("Rises ${Format.timeJd(ctx, r.moonRiseSet.rise)} · Sets ${Format.timeJd(ctx, r.moonRiseSet.set)}",
                            style = MaterialTheme.typography.bodySmall, color = p.textDim)
                    }
                }
                Spacer(Modifier.height(14.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    val fmt = DateTimeFormatter.ofPattern("MMM d", Locale.getDefault())
                    r.nextPhases.forEach { (phase, jd) ->
                        Fact(phase.label.replace(" Moon", ""), fmt.format(Instant.ofEpochMilli(Time.epochMs(jd)).atZone(zone)))
                    }
                }
            }

            SectionLabel("Planets")
            r.planets.forEach { pl ->
                Card(onClick = { onShow(SkyObject.Planet(pl.body)) }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        BodyPicture(pl.body, 44.dp)
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text(pl.body.label, style = MaterialTheme.typography.titleMedium)
                            val v = pl.visible
                            Text(
                                if (v != null) "Visible ${Format.timeJd(ctx, v.first)} – ${Format.timeJd(ctx, v.second)} · " +
                                    "best ${Format.degrees(pl.bestAlt)} up in the ${SkyObjects.compass(pl.bestAz)}"
                                else if (pl.magnitude >= 7) "Too faint to see without a telescope"
                                else "Not well placed tonight",
                                style = MaterialTheme.typography.bodySmall, color = if (v != null) p.good else p.textDim,
                            )
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text("mag ${"%.1f".format(pl.magnitude)}", style = MaterialTheme.typography.labelMedium, color = p.textDim)
                            pl.constellation?.let { Text(it, style = MaterialTheme.typography.labelMedium, color = p.textFaint) }
                        }
                    }
                }
            }

            if (r.showers.isNotEmpty()) {
                SectionLabel("Meteor showers")
                val fmt = DateTimeFormatter.ofPattern("MMM d", Locale.getDefault())
                r.showers.forEach { s ->
                    Card {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(s.name, style = MaterialTheme.typography.titleMedium)
                                Text(
                                    "Peaks ${fmt.format(s.peak)} · active ${fmt.format(s.start)} – ${fmt.format(s.end)}",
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
                }
                Text("Rates are for a perfectly dark sky with the radiant overhead; expect fewer.",
                    style = MaterialTheme.typography.bodySmall, color = p.textFaint, modifier = Modifier.padding(top = 4.dp, start = 4.dp))
            }
            Spacer(Modifier.navigationBarsPadding().height(32.dp))
        }
    }
}

@Composable
private fun Card(onClick: (() -> Unit)? = null, content: @Composable () -> Unit) {
    Glass(
        Modifier.fillMaxWidth().padding(vertical = 6.dp).clip(RoundedCornerShape(24.dp))
            .let { if (onClick != null) it.clickable(onClick = onClick) else it },
    ) {
        Column(Modifier.padding(18.dp)) { content() }
    }
}

/** The night from sunset to sunrise as a band: day blue fading through twilight to dark and back. */
@Composable
private fun NightBar(r: TonightReport) {
    val p = LocalPalette.current
    val tw = r.twilight
    val start = tw.sunset ?: return
    val end = tw.sunrise ?: return
    fun frac(jd: Double?) = jd?.let { ((it - start) / (end - start)).toFloat().coerceIn(0f, 1f) }
    val stops = listOfNotNull(
        0f to Color(0xFF3A5A8C),
        frac(tw.civilDusk)?.let { it to Color(0xFF1C2C52) },
        frac(tw.nauticalDusk)?.let { it to Color(0xFF0C1430) },
        frac(tw.astroDusk)?.let { it to Color(0xFF03050C) },
        frac(tw.astroDawn)?.let { it to Color(0xFF03050C) },
        frac(tw.nauticalDawn)?.let { it to Color(0xFF0C1430) },
        frac(tw.civilDawn)?.let { it to Color(0xFF1C2C52) },
        1f to Color(0xFF3A5A8C),
    ).sortedBy { it.first }.toTypedArray()
    val night = p === NightPalette
    Canvas(Modifier.fillMaxWidth().height(34.dp)) {
        drawRoundRect(Brush.horizontalGradient(*stops), cornerRadius = CornerRadius(14f, 14f))
        if (night) drawRoundRect(Color(0xAA200000), cornerRadius = CornerRadius(14f, 14f))
        // The Moon's time above the horizon, as a pale band along the bottom.
        val mr = r.moonRiseSet
        val a = frac(mr.rise) ?: 0f
        val b = frac(mr.set) ?: 1f
        val col = (if (night) p.text else Color(0xFFDCE4F5)).copy(alpha = 0.55f)
        val y = size.height - 7f
        if (mr.alwaysUp == true || (mr.rise == null && mr.set == null && mr.alwaysUp != false)) {
            drawLine(col, Offset(8f, y), Offset(size.width - 8f, y), strokeWidth = 4f)
        } else if (a < b) drawLine(col, Offset(a * size.width + 8f, y), Offset(b * size.width - 8f, y), strokeWidth = 4f)
        else {
            drawLine(col, Offset(8f, y), Offset(b * size.width, y), strokeWidth = 4f)
            drawLine(col, Offset(a * size.width, y), Offset(size.width - 8f, y), strokeWidth = 4f)
        }
        drawRoundRect(
            p.stroke, size = Size(size.width, size.height), cornerRadius = CornerRadius(14f, 14f),
            style = Stroke(2f),
        )
    }
}

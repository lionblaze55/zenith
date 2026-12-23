/*
 * Search. Empty, it suggests what's up right now: the Moon and planets, the brightest stars
 * and the constellations overhead. Picking a result turns the sky to it (or, while pointing,
 * shows an arrow to follow).
 */
package io.github.lionblaze55.zenith.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.lionblaze55.zenith.astro.Body
import io.github.lionblaze55.zenith.astro.Frames
import io.github.lionblaze55.zenith.astro.Time
import io.github.lionblaze55.zenith.objects.SkyObjects
import io.github.lionblaze55.zenith.render.SkyObject
import io.github.lionblaze55.zenith.sky.SkyController
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun SearchPage(sky: SkyController, onClose: () -> Unit, onPick: (SkyObject) -> Unit) {
    val p = LocalPalette.current
    var query by remember { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    val results by produceState(emptyList<SkyObjects.Hit>(), query) {
        value = withContext(Dispatchers.Default) { if (query.isBlank()) suggestions(sky) else sky.objects.search(query) }
    }
    Column(Modifier.fillMaxSize().statusBarsPadding().padding(horizontal = 16.dp).imePadding()) {
        Row(Modifier.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            RoundButton(Icons.AutoMirrored.Rounded.ArrowBack, "Back", size = 48.dp, onClick = onClose)
            Spacer(Modifier.width(10.dp))
            Glass(Modifier.weight(1f), CircleShape) {
                Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Search, null, tint = p.textDim, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(10.dp))
                    Box(Modifier.weight(1f)) {
                        if (query.isEmpty()) Text("Search the sky", style = MaterialTheme.typography.bodyLarge, color = p.textFaint)
                        BasicTextField(
                            query, { query = it }, singleLine = true,
                            textStyle = MaterialTheme.typography.bodyLarge.copy(color = p.text),
                            cursorBrush = SolidColor(p.accent),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search, autoCorrectEnabled = false),
                            // The keyboard's search key opens the best match.
                            keyboardActions = KeyboardActions { if (query.isNotBlank()) sky.objects.search(query, 1).firstOrNull()?.let { onPick(it.obj) } },
                            modifier = Modifier.fillMaxWidth().focusRequester(focus),
                        )
                    }
                    if (query.isNotEmpty()) Icon(Icons.Rounded.Close, "Clear", tint = p.textDim, modifier = Modifier.clip(CircleShape).clickable { query = ""; runCatching { focus.requestFocus() } }.padding(6.dp).size(20.dp))
                }
            }
        }
        LazyColumn(Modifier.fillMaxSize()) {
            if (query.isBlank()) item { SectionLabel("Up now") }
            if (query.isNotBlank() && results.isEmpty()) item {
                Text("Nothing called “$query”. Try a star (Vega), a constellation (Orion), a planet or a catalog number like M31.",
                    style = MaterialTheme.typography.bodyMedium, color = p.textDim, modifier = Modifier.padding(top = 24.dp))
            }
            items(results, key = { it.obj.toString() }) { hit -> ResultRow(sky, hit) { onPick(hit.obj) } }
            item { Spacer(Modifier.navigationBarsPadding().padding(bottom = 24.dp)) }
        }
    }
}

@Composable
private fun ResultRow(sky: SkyController, hit: SkyObjects.Hit, onClick: () -> Unit) {
    val p = LocalPalette.current
    val h = remember(hit.obj) { sky.horizonOf(hit.obj) }
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).clickable(onClick = onClick).padding(vertical = 10.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val obj = hit.obj
        // Each star in its own colour, and the Moon with its phase.
        val kelvin = remember(obj) { (obj as? SkyObject.Star)?.let { sky.objects.starPhysics(it.index).temperature } }
        val moon = if (obj == SkyObject.Planet(Body.MOON)) sky.lastFrame?.bodies?.firstOrNull { it.body == Body.MOON } else null
        ObjectIcon(obj, null, 40.dp, kelvin, moon?.let { it.illuminated to moonElongation(sky, it) })
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(hit.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(hit.subtitle, style = MaterialTheme.typography.bodySmall, color = p.textDim, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (h != null) {
            val alt = Math.toDegrees(kotlin.math.asin(h.z.coerceIn(-1.0, 1.0)))
            val az = (Math.toDegrees(kotlin.math.atan2(h.x, h.y)) + 360) % 360
            Box(
                Modifier.clip(CircleShape).background(if (alt > 0) p.chip else p.page).border(1.dp, p.stroke, CircleShape)
                    .padding(horizontal = 10.dp, vertical = 5.dp),
            ) {
                Text(if (alt > 0) "${Format.degrees(alt)} ${SkyObjects.compass(az)}" else "Below", style = MaterialTheme.typography.labelMedium,
                    color = if (alt > 0) p.good else p.textFaint)
            }
        }
    }
}

/** Degrees the Moon is ahead of the Sun (under 180: waxing), for drawing its phase. */
private fun moonElongation(sky: SkyController, moon: io.github.lionblaze55.zenith.astro.BodyState): Double {
    val sun = sky.lastFrame?.bodies?.firstOrNull { it.body == Body.SUN } ?: return moon.elongation
    // East of the Sun means waxing: the Moon's right ascension is larger.
    val ahead = io.github.lionblaze55.zenith.astro.norm180(Math.toDegrees(moon.dir.lon() - sun.dir.lon())) > 0
    return if (ahead) 90.0 else 270.0
}

/** What's worth looking at right now: the Moon and planets above the horizon, then bright stars and constellations. */
private fun suggestions(sky: SkyController): List<SkyObjects.Hit> {
    val out = ArrayList<SkyObjects.Hit>()
    val jd = Time.jdUt(sky.clock.now())
    val bodies = sky.lastFrame?.bodies ?: io.github.lionblaze55.zenith.astro.Ephemeris.all(jd, sky.observer())
    val world = Frames.worldMatrix(jd, sky.place.lat, sky.place.lon)
    fun up(d: io.github.lionblaze55.zenith.astro.Vec3) = (world * d).z > 0.02
    for (b in bodies.sortedBy { it.magnitude }) {
        if (b.body == Body.SUN || b.body == Body.PLUTO || !up(b.dir) || b.magnitude > 6.5) continue
        out += SkyObjects.Hit(SkyObject.Planet(b.body), b.body.label, if (b.body == Body.MOON) "Moon" else "Planet · mag ${"%.1f".format(b.magnitude)}", 0)
    }
    var stars = 0
    for ((i, name) in sky.catalog.namedStars) {
        if (stars >= 8) break
        if (up(sky.catalog.stars.dir(i))) {
            out += SkyObjects.Hit(SkyObject.Star(i), name, "Star · mag ${"%.1f".format(sky.catalog.stars.mag[i])}", 1); stars++
        }
    }
    sky.catalog.constellations.filter { it.rank == 1 && up(it.label) }.sortedByDescending { (world * it.label).z }.take(8).forEach {
        out += SkyObjects.Hit(SkyObject.ConstellationObj(it.abbr), it.name, "Constellation · ${it.english}", 2)
    }
    sky.catalog.deepSky.withIndex().filter { it.value.isMessier && (it.value.mag ?: 99.0) < 5 && up(it.value.dir) }.take(5).forEach {
        out += SkyObjects.Hit(SkyObject.DeepSkyObj(it.index), it.value.title, it.value.type.replaceFirstChar { c -> c.uppercase() }, 3)
    }
    return out
}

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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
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
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.lionblaze55.zenith.astro.Body
import io.github.lionblaze55.zenith.astro.Ephemeris
import io.github.lionblaze55.zenith.astro.Events
import io.github.lionblaze55.zenith.astro.Frames
import io.github.lionblaze55.zenith.astro.Time
import io.github.lionblaze55.zenith.astro.Vec3
import io.github.lionblaze55.zenith.objects.FactText
import io.github.lionblaze55.zenith.objects.SearchHit
import io.github.lionblaze55.zenith.objects.SkyObject
import io.github.lionblaze55.zenith.sky.SkyController
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun SearchPage(sky: SkyController, onClose: () -> Unit, onPick: (SkyObject) -> Unit) {
    val p = LocalPalette.current
    val typed = rememberTextFieldState()
    val query = typed.text.toString()
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    val results by produceState(emptyList<SearchHit>(), query) {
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
                    val keyboard = KeyboardOptions(imeAction = ImeAction.Search, autoCorrectEnabled = false)
                    InputLine(typed, "Search the sky", keyboard, Modifier.weight(1f).focusRequester(focus)) {
                        // The keyboard's search key opens the best match.
                        if (query.isNotBlank()) sky.objects.search(query, 1).firstOrNull()?.let { onPick(it.obj) }
                    }
                    if (query.isNotEmpty()) Icon(
                        Icons.Rounded.Close, "Clear", tint = p.textDim,
                        modifier = Modifier.clip(CircleShape).clickable {
                            typed.clearText()
                            focus.requestFocus()
                        }.padding(6.dp).size(20.dp),
                    )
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
private fun ResultRow(sky: SkyController, hit: SearchHit, onClick: () -> Unit) {
    val p = LocalPalette.current
    val azAlt = remember(hit.obj) { sky.azAltOf(hit.obj) }
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).clickable(onClick = onClick).padding(vertical = 10.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val obj = hit.obj
        // Each star in its own colour, and the Moon with its phase.
        val kelvin = remember(obj) { (obj as? SkyObject.Star)?.let { sky.objects.starPhysics(it.index).temperature } }
        val moonPhase = remember(obj) { if (obj == SkyObject.Planet(Body.MOON)) moonPhase(sky) else null }
        ObjectIcon(obj, 40.dp, kelvin, moonPhase)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(hit.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                hit.subtitle, style = MaterialTheme.typography.bodySmall, color = p.textDim, maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (azAlt != null) {
            // How high it is and in which direction, or that it's below the horizon.
            val (az, alt) = azAlt
            val up = alt > 0
            Box(
                Modifier.clip(CircleShape).background(if (up) p.chip else p.page).border(1.dp, p.stroke, CircleShape)
                    .padding(horizontal = 10.dp, vertical = 5.dp),
            ) {
                Text(
                    if (up) "${Format.degrees(alt)} ${FactText.compass(az)}" else "Below",
                    style = MaterialTheme.typography.labelMedium, color = if (up) p.good else p.textFaint,
                )
            }
        }
    }
}

/** The Moon's lit fraction and how far it is ahead of the Sun, for drawing its phase. */
private fun moonPhase(sky: SkyController): Pair<Double, Double> {
    val jd = Time.jdUt(sky.clock.now())
    return Ephemeris.of(Body.MOON, jd, sky.observer()).illuminated to Events.moonElongation(jd)
}

/** What's worth looking at right now: the Moon and planets above the horizon, then bright stars and constellations. */
private fun suggestions(sky: SkyController): List<SearchHit> {
    val catalog = sky.catalog
    val jd = Time.jdUt(sky.clock.now())
    val world = Frames.worldMatrix(jd, sky.place.lat, sky.place.lon)
    fun height(dir: Vec3) = (world * dir).z
    fun isUp(dir: Vec3) = height(dir) > 0.02   // a degree or more

    val bodies = Ephemeris.all(jd, sky.observer())
        .filter { it.body != Body.SUN && it.body != Body.PLUTO && it.magnitude < 6.5 && isUp(it.dir) }
        .sortedBy { it.magnitude }
        .map {
            val kind = if (it.body == Body.MOON) "Moon" else "Planet · mag ${FactText.decimals(it.magnitude, 1)}"
            SearchHit(SkyObject.Planet(it.body), it.body.label, kind, 0)
        }
    val stars = catalog.namedStars.asSequence().filter { (i, _) -> isUp(catalog.stars.dir(i)) }.take(8)
        .map { (i, name) ->
            SearchHit(SkyObject.Star(i), name, "Star · mag ${FactText.decimals(catalog.stars.mag[i].toDouble(), 1)}", 1)
        }
    val constellations = catalog.constellations.filter { it.rank == 1 && isUp(it.label) }
        .sortedByDescending { height(it.label) }.take(8)
        .map { SearchHit(SkyObject.ConstellationObj(it.abbr), it.name, "Constellation · ${it.english}", 2) }
    val deepSky = catalog.deepSky.withIndex()
        .filter { (_, d) -> d.isMessier && (d.mag ?: 99.0) < 5 && isUp(d.dir) }.take(5)
        .map { (i, d) -> SearchHit(SkyObject.DeepSkyObj(i), d.title, d.type.replaceFirstChar { it.uppercase() }, 3) }
    return bodies + stars + constellations + deepSky
}

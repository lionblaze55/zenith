/*
 * What's drawn on the sky, and how strongly. Changes show immediately behind the sheet.
 *
 * A tile is one line in [TILES] and one property in Layers (sky/.../render/FrameInput.kt); a slider
 * is one SliderRow below and one property in Look. docs/How-to-change-things.md shows how.
 */
package io.github.lionblaze55.zenith.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Air
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Brush
import androidx.compose.material.icons.rounded.BubbleChart
import androidx.compose.material.icons.rounded.CropFree
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Grain
import androidx.compose.material.icons.rounded.GridOn
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Landscape
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.RemoveRedEye
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Timeline
import androidx.compose.material.icons.rounded.Title
import androidx.compose.material.icons.rounded.Waves
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.dp
import io.github.lionblaze55.zenith.data.SettingsStore
import io.github.lionblaze55.zenith.render.Layers
import io.github.lionblaze55.zenith.render.Look
import kotlin.math.min

/** A tile that turns one layer on or off. */
private class Tile(val label: String, val icon: ImageVector, val isOn: (Layers) -> Boolean, val flip: Layers.() -> Layers)

/** By heading. Shown three to a row. */
private val TILES = mapOf(
    "Constellations" to listOf(
        Tile("Lines", Icons.Rounded.Hub, Layers::constellationLines) { copy(constellationLines = !constellationLines) },
        Tile("Artwork", Icons.Rounded.Brush, Layers::constellationArt) { copy(constellationArt = !constellationArt) },
        Tile("Names", Icons.Rounded.Title, Layers::constellationNames) { copy(constellationNames = !constellationNames) },
    ),
    "Sky" to listOf(
        Tile("Star names", Icons.Rounded.AutoAwesome, Layers::starNames) { copy(starNames = !starNames) },
        Tile("Planets", Icons.Rounded.Public, Layers::planets) { copy(planets = !planets) },
        Tile("Deep sky", Icons.Rounded.Grain, Layers::deepSky) { copy(deepSky = !deepSky) },
        Tile("Milky Way", Icons.Rounded.BubbleChart, Layers::milkyWay) { copy(milkyWay = !milkyWay) },
        Tile("Atmosphere", Icons.Rounded.Air, Layers::atmosphere) { copy(atmosphere = !atmosphere) },
        Tile("Refraction", Icons.Rounded.Waves, Layers::refraction) { copy(refraction = !refraction) },
    ),
    "Ground and grids" to listOf(
        Tile("Ground", Icons.Rounded.Landscape, Layers::ground) { copy(ground = !ground) },
        Tile("Compass", Icons.Rounded.Explore, Layers::compass) { copy(compass = !compass) },
        Tile("Boundaries", Icons.Rounded.CropFree, Layers::boundaries) { copy(boundaries = !boundaries) },
        Tile("RA/Dec grid", Icons.Rounded.Language, Layers::equatorialGrid) { copy(equatorialGrid = !equatorialGrid) },
        Tile("Alt/Az grid", Icons.Rounded.GridOn, Layers::horizonGrid) { copy(horizonGrid = !horizonGrid) },
        Tile("Ecliptic", Icons.Rounded.Timeline, Layers::ecliptic) { copy(ecliptic = !ecliptic) },
    ),
)

@Composable
fun LayersSheet(visible: Boolean, store: SettingsStore, onDismiss: () -> Unit) {
    val s = store.value
    val l = s.layers
    val k = s.look
    BottomSheet(visible, onDismiss, dim = 0.1f) {
        Text("Sky layers", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(bottom = 2.dp))
        val height = min(560, (LocalConfiguration.current.screenHeightDp * 0.66f).toInt()).dp
        Column(Modifier.heightIn(max = height).verticalScroll(rememberScrollState())) {
            for ((heading, tiles) in TILES) {
                SectionLabel(heading)
                for (row in tiles.chunked(3)) Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), Arrangement.spacedBy(8.dp)) {
                    for (t in row) ToggleTile(t.label, t.icon, t.isOn(l), Modifier.weight(1f)) { store.updateLayers { t.flip(it) } }
                    repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
            SectionLabel("Look")
            SwitchRow("Night vision", "Turns everything red to keep your eyes dark-adapted", k.nightMode, Icons.Rounded.RemoveRedEye) { v ->
                store.updateLook { it.copy(nightMode = v) }
            }
            SliderRow("Star brightness", k.starBrightness, 0.5f..1.6f, Format.percent(k.starBrightness)) { v ->
                store.updateLook { it.copy(starBrightness = v) }
            }
            SliderRow("Milky Way", k.milkyWay, 0f..2f, Format.percent(k.milkyWay)) { v -> store.updateLook { it.copy(milkyWay = v) } }
            SliderRow("Artwork", k.artOpacity, 0f..1f, Format.percent(k.artOpacity)) { v ->
                store.updateLook { it.copy(artOpacity = v) }
            }
            val ground = if (k.groundOpacity < 0.05f) "See-through" else Format.percent(k.groundOpacity)
            SliderRow("Ground", k.groundOpacity, 0f..1f, ground) { v -> store.updateLook { it.copy(groundOpacity = v) } }
            SliderRow("Light pollution", k.lightPollution, 0f..1f, pollutionLabel(k.lightPollution)) { v ->
                store.updateLook { it.copy(lightPollution = v) }
            }
            SwitchRow("Star spikes", "Faint four-pointed rays on the brightest stars, like a telescope photo", k.spikes) { v ->
                store.updateLook { it.copy(spikes = v) }
            }
            SwitchRow("Twinkling stars", "A gentle shimmer, strongest near the horizon. Uses a little more battery", k.twinkle) { v ->
                store.updateLook { it.copy(twinkle = v) }
            }
            // Two taps, so a stray one doesn't undo your choices. Night vision and label size stay.
            var sure by remember(visible) { mutableStateOf(false) }
            val reset = if (sure) "Tap again to reset" else "Reset layers and look"
            SettingRow(reset, "Back to how Zenith came", Icons.Rounded.Restore, onClick = {
                if (sure) {
                    store.updateLayers { Layers() }
                    store.updateLook { Look(nightMode = it.nightMode, labelScale = it.labelScale) }
                }
                sure = !sure
            })
        }
    }
}

/** The Light pollution slider in words. */
private fun pollutionLabel(x: Float) = when {
    x < 0.1f -> "Dark site"
    x < 0.3f -> "Rural"
    x < 0.55f -> "Suburban"
    x < 0.8f -> "Town"
    else -> "City"
}

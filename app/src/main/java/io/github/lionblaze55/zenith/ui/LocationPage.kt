/*
 * Choosing where the sky is seen from: the phone's location, a town, or coordinates.
 */
package io.github.lionblaze55.zenith.ui

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import io.github.lionblaze55.zenith.data.Place
import io.github.lionblaze55.zenith.data.SettingsStore
import kotlinx.coroutines.launch

@Composable
fun LocationPage(store: SettingsStore, location: PhoneLocation, onClose: () -> Unit) {
    val locator = location.locator
    val current = remember { location.place }
    val p = LocalPalette.current
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var searching by remember { mutableStateOf(false) }
    val query = rememberTextFieldState()
    var results by remember { mutableStateOf(emptyList<Place>()) }
    var searched by remember { mutableStateOf(false) }
    val lat = rememberTextFieldState("%.4f".format(current.lat))
    val lon = rememberTextFieldState("%.4f".format(current.lon))
    fun choose(place: Place) {
        store.update { it.copy(autoLocation = false, manualPlace = place) }
        onClose()
    }
    Column(Modifier.fillMaxSize().statusBarsPadding().padding(horizontal = 16.dp).imePadding()) {
        PageHeader("Location", current.name, onClose)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            SettingRow("Use my location",
                if (locator.hasPermission()) "Approximate, from your phone" else "Zenith asks for your approximate location",
                Icons.Rounded.MyLocation, onClick = {
                    onClose()
                    location.use()
                })
            // After a refusal Android may stop asking, so offer the way to change your mind.
            if (location.refused && !locator.hasPermission()) {
                SettingRow("Allow it in Android's settings", "Open Permissions, then Location", Icons.Rounded.LocationOn, onClick = {
                    ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${ctx.packageName}")))
                })
            }

            SectionLabel("Search for a place")
            Field(query, "City or town", ImeAction.Search, icon = Icons.Rounded.Search) {
                val name = query.text.toString()
                if (name.isNotBlank() && !searching) scope.launch {
                    searching = true
                    results = locator.search(name)
                    searching = false
                    searched = true
                }
            }
            val status = when {
                searching -> "Searching…"
                searched && results.isEmpty() -> "No places found. Searching needs an internet connection; coordinates always work."
                else -> null
            }
            if (status != null) Text(status, Modifier.padding(8.dp), style = MaterialTheme.typography.bodySmall, color = p.textDim)
            if (!searching) results.forEach { r ->
                SettingRow(r.name, "%.3f°, %.3f°".format(r.lat, r.lon), Icons.Rounded.LocationOn, onClick = { choose(r) })
            }

            SectionLabel("Coordinates")
            // The full keyboard, because many number pads have no minus sign.
            Row {
                Box(Modifier.weight(1f)) { Field(lat, "Latitude", ImeAction.Next, KeyboardType.Ascii) }
                Spacer(Modifier.width(8.dp))
                Box(Modifier.weight(1f)) { Field(lon, "Longitude", ImeAction.Done, KeyboardType.Ascii) }
            }
            Text(
                "North and east are positive: New York is 40.71, −74.01.", style = MaterialTheme.typography.bodySmall,
                color = p.textFaint, modifier = Modifier.padding(6.dp),
            )
            val latitude = coordinate(lat.text)?.takeIf { it in -90.0..90.0 }
            val longitude = coordinate(lon.text)?.takeIf { it in -180.0..180.0 }
            val typed = if (latitude == null || longitude == null) null
                else Place(latitude, longitude, "%.2f°, %.2f°".format(latitude, longitude))
            Box(
                Modifier.padding(top = 8.dp).clip(CircleShape).background(if (typed != null) p.accent else p.chip)
                    .clickable(enabled = typed != null) { typed?.let { choose(it) } }
                    .padding(horizontal = 22.dp, vertical = 12.dp),
            ) {
                Text(
                    "Use these coordinates", style = MaterialTheme.typography.labelLarge,
                    color = if (typed != null) p.onAccent else p.textFaint,
                )
            }
            Spacer(Modifier.navigationBarsPadding().height(32.dp))
        }
    }
}

/** Reads "-74.01", "−74,01" and " 40.71 " alike. */
private fun coordinate(typed: CharSequence): Double? = typed.trim().toString().replace('−', '-').replace(',', '.').toDoubleOrNull()

/** An [InputLine] in a rounded box. */
@Composable
private fun Field(
    state: TextFieldState, hint: String, action: ImeAction, type: KeyboardType = KeyboardType.Text,
    icon: ImageVector? = null, onDone: () -> Unit = {},
) {
    val p = LocalPalette.current
    val shape = RoundedCornerShape(16.dp)
    Row(
        Modifier.fillMaxWidth().clip(shape).background(p.chip).border(1.dp, p.stroke, shape).padding(horizontal = 14.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(icon, null, tint = p.textDim, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(10.dp))
        }
        InputLine(state, hint, KeyboardOptions(keyboardType = type, imeAction = action), Modifier.weight(1f), onDone)
    }
}

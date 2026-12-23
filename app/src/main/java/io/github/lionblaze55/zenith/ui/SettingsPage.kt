/*
 * Settings, the location picker and the about/credits page.
 */
package io.github.lionblaze55.zenith.ui

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.text.format.DateUtils
import android.widget.Toast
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
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Brightness3
import androidx.compose.material.icons.rounded.BatterySaver
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import io.github.lionblaze55.zenith.data.Locator
import io.github.lionblaze55.zenith.data.Place
import io.github.lionblaze55.zenith.data.SettingsStore
import io.github.lionblaze55.zenith.sky.SkyController
import io.github.lionblaze55.zenith.update.AppUpdater
import kotlinx.coroutines.launch

@Composable
fun SettingsPage(store: SettingsStore, sky: SkyController, onClose: () -> Unit, onLocation: () -> Unit, onAbout: () -> Unit, onHelp: () -> Unit) {
    val ctx = LocalContext.current
    val s = store.value
    val scope = rememberCoroutineScope()
    var checking by remember { mutableStateOf(false) }
    var release by remember { mutableStateOf<AppUpdater.Release?>(null) }
    var tick by remember { mutableIntStateOf(0) }
    fun open(url: String) = ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
    Column(Modifier.fillMaxSize().statusBarsPadding().padding(horizontal = 16.dp)) {
        PageHeader("Settings", null, onClose)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            SectionLabel("Location")
            SettingRow(sky.place.name.ifEmpty { "Not set" },
                when {
                    s.autoLocation && s.lastPlace != null -> "From your phone · ${"%.2f".format(sky.place.lat)}°, ${"%.2f".format(sky.place.lon)}°"
                    !s.autoLocation && s.manualPlace != null -> "Chosen by hand"
                    else -> "Guessed from your time zone. Tap to set it"
                },
                Icons.Rounded.LocationOn, onClick = onLocation)

            SectionLabel("Viewing")
            SwitchRow("Night vision", "Red sky and controls, to keep your eyes adjusted to the dark", s.look.nightMode, Icons.Rounded.Brightness3) { v -> store.updateLook { it.copy(nightMode = v) } }
            if (sky.canPoint) SwitchRow("Start by pointing", "Follow the phone's movement when Zenith opens", s.startPointing, Icons.Rounded.Explore) { v -> store.update { it.copy(startPointing = v) } }
            SwitchRow("Keep the screen on", "While Zenith is open", s.keepScreenOn, Icons.Rounded.LightMode) { v -> store.update { it.copy(keepScreenOn = v) } }
            SwitchRow("Battery saver", "Draws at half the frame rate", s.batterySaver, Icons.Rounded.BatterySaver) { v -> store.update { it.copy(batterySaver = v) } }
            SliderRow("Label size", s.look.labelScale, 0.8f..1.4f, "${(s.look.labelScale * 100).toInt()}%") { v -> store.updateLook { it.copy(labelScale = v) } }

            SectionLabel("App updates")
            SwitchRow("Check when the app opens", "At most every 6 hours, from GitHub releases", s.checkUpdates, Icons.Rounded.SystemUpdate) { v -> store.update { it.copy(checkUpdates = v) } }
            val last = remember(tick) { AppUpdater.lastChecked(ctx) }
            SettingRow(if (checking) "Checking…" else "Check for updates now",
                "You have ${AppUpdater.installedVersion(ctx)}" + if (last > 0) " · last checked ${DateUtils.getRelativeTimeSpanString(last)}" else "",
                Icons.Rounded.Download, onClick = {
                    if (checking) return@SettingRow
                    checking = true
                    scope.launch {
                        val res = runCatching { AppUpdater.latest(ctx) }
                        checking = false; tick++
                        val rel = res.getOrNull()
                        when {
                            res.isFailure -> Toast.makeText(ctx, "Couldn't reach GitHub. Check your connection.", Toast.LENGTH_LONG).show()
                            rel == null || !AppUpdater.isNewer(rel.version, AppUpdater.installedVersion(ctx)) ->
                                Toast.makeText(ctx, "You have the latest version", Toast.LENGTH_SHORT).show()
                            else -> release = rel
                        }
                    }
                })
            if (!AppUpdater.canInstall(ctx)) {
                SettingRow("Allow Zenith to install updates", "Android asks once. Needed for the one-tap update", onClick = {
                    ctx.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${ctx.packageName}")))
                })
            }
            SettingRow("All releases and changelog", "github.com/${AppUpdater.REPO}/releases", onClick = { open("https://github.com/${AppUpdater.REPO}/releases") })

            SectionLabel("About")
            SettingRow("Gestures and tips", "How to get around the sky", Icons.Rounded.TouchApp, onClick = onHelp)
            SettingRow("Zenith ${AppUpdater.installedVersion(ctx)}", "Free and open source (GPL-3.0). Works offline; no accounts, no tracking.", Icons.Rounded.Info, onClick = onAbout)
            SettingRow("Website and guide", "lionblaze55.github.io/zenith", Icons.Rounded.Language, onClick = { open("https://lionblaze55.github.io/zenith/") })
            SettingRow("Support on Ko-fi", "ko-fi.com/lionblaze55", Icons.Rounded.Favorite, onClick = { open("https://ko-fi.com/lionblaze55") })
            Spacer(Modifier.navigationBarsPadding().height(32.dp))
        }
    }
    release?.let { UpdateDialog(it, showNever = false, onDismiss = { release = null }) }
}

@Composable
fun LocationPage(store: SettingsStore, locator: Locator, current: Place, denied: Boolean, onClose: () -> Unit, onUseDevice: () -> Unit) {
    val p = LocalPalette.current
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var searching by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf(emptyList<Place>()) }
    var searched by remember { mutableStateOf(false) }
    var lat by remember { mutableStateOf("%.4f".format(current.lat)) }
    var lon by remember { mutableStateOf("%.4f".format(current.lon)) }
    fun choose(pl: Place) { store.update { it.copy(autoLocation = false, manualPlace = pl) }; onClose() }
    Column(Modifier.fillMaxSize().statusBarsPadding().padding(horizontal = 16.dp).imePadding()) {
        PageHeader("Location", current.name, onClose)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            SettingRow("Use my location", if (locator.hasPermission()) "Approximate, from your phone" else "Zenith asks for your approximate location",
                Icons.Rounded.MyLocation, onClick = { onUseDevice(); onClose() })
            // After a refusal Android may stop asking, so offer the way to change your mind.
            if (denied && !locator.hasPermission()) SettingRow("Allow it in Android's settings", "Open Permissions, then Location", Icons.Rounded.LocationOn, onClick = {
                ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${ctx.packageName}")))
            })

            SectionLabel("Search for a place")
            Field(query, { query = it }, "City or town", Icons.Rounded.Search, ImeAction.Search) {
                if (query.isNotBlank() && !searching) scope.launch {
                    searching = true; results = locator.search(query); searching = false; searched = true
                }
            }
            if (searching) Text("Searching…", style = MaterialTheme.typography.bodySmall, color = p.textDim, modifier = Modifier.padding(8.dp))
            else if (searched && results.isEmpty()) Text("No places found. Searching needs an internet connection; coordinates always work.",
                style = MaterialTheme.typography.bodySmall, color = p.textDim, modifier = Modifier.padding(8.dp))
            if (!searching) results.forEach { r ->
                SettingRow(r.name, "%.3f°, %.3f°".format(r.lat, r.lon), Icons.Rounded.LocationOn, onClick = { choose(r) })
            }

            SectionLabel("Coordinates")
            // The full keyboard, because many number pads have no minus sign.
            Row {
                Box(Modifier.weight(1f)) { Field(lat, { lat = it }, "Latitude", null, ImeAction.Next, KeyboardType.Ascii) {} }
                Spacer(Modifier.width(8.dp))
                Box(Modifier.weight(1f)) { Field(lon, { lon = it }, "Longitude", null, ImeAction.Done, KeyboardType.Ascii) {} }
            }
            Text("North and east are positive: New York is 40.71, −74.01.", style = MaterialTheme.typography.bodySmall, color = p.textFaint, modifier = Modifier.padding(6.dp))
            val la = coordinate(lat)
            val lo = coordinate(lon)
            val ok = la != null && lo != null && la in -90.0..90.0 && lo in -180.0..180.0
            Box(
                Modifier.padding(top = 8.dp).clip(CircleShape).background(if (ok) p.accent else p.chip)
                    .clickable(enabled = ok) { choose(Place(la!!, lo!!, "%.2f°, %.2f°".format(la, lo))) }.padding(horizontal = 22.dp, vertical = 12.dp),
            ) { Text("Use these coordinates", style = MaterialTheme.typography.labelLarge, color = if (ok) p.onAccent else p.textFaint) }
            Spacer(Modifier.navigationBarsPadding().height(32.dp))
        }
    }
}

/** Reads "-74.01", "−74,01" and " 40.71 " alike. */
private fun coordinate(s: String): Double? = s.trim().replace('−', '-').replace(',', '.').toDoubleOrNull()

/** The gestures, on one page that works offline. */
@Composable
fun HelpPage(canPoint: Boolean, onClose: () -> Unit) {
    val p = LocalPalette.current
    Column(Modifier.fillMaxSize().statusBarsPadding().padding(horizontal = 16.dp)) {
        PageHeader("Gestures and tips", null, onClose)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            HELP.forEach { (section, tips) ->
                if (section == "Pointing" && !canPoint) return@forEach
                SectionLabel(section)
                tips.forEach { (title, body) ->
                    Column(Modifier.padding(vertical = 7.dp, horizontal = 4.dp)) {
                        Text(title, style = MaterialTheme.typography.titleSmall)
                        Text(body, style = MaterialTheme.typography.bodyMedium, color = p.textDim)
                    }
                }
            }
            Spacer(Modifier.navigationBarsPadding().height(32.dp))
        }
    }
}

private val HELP = listOf(
    "Looking around" to listOf(
        "Drag" to "Moves the sky.",
        "Pinch" to "Zooms. Pinch out for a fisheye view of the whole sky. The button at the bottom right goes back to the normal zoom.",
        "Tap" to "Opens a card for the star, planet, nebula or constellation under your finger.",
        "Double-tap" to "Flies to an object and zooms in on it. On empty sky, zooms in there.",
    ),
    "On a card" to listOf(
        "Follow" to "Keeps the object in view as the sky turns. Drag the sky to let go.",
        "Zoom" to "Flies in close. Keep pinching into a star to see it as a sphere.",
        "Rises, Highest and Sets" to "Tap a time to see the sky at that moment. Now, at the top, brings you back.",
    ),
    "Pointing" to listOf(
        "The compass button" to "Hold the phone up and the sky on screen follows it. Dragging turns pointing off.",
        "Line up" to "If the sky is turned to one side, wave the phone in a figure 8. If it's still off, tap Line up and drag the sky into place.",
        "Finding something" to "Pick it in Search, then follow the arrow. The card says which way to turn.",
    ),
    "Time" to listOf(
        "The dial" to "Drag it to move through time, or tap the date or the clock to choose one.",
        "Play" to "Runs time forwards or backwards. The pause button stays at the top when you close the panel.",
    ),
    "In the dark" to listOf(
        "The eye button" to "Turns everything red, so your eyes stay used to the dark.",
    ),
)

@Composable
private fun Field(value: String, onChange: (String) -> Unit, hint: String, icon: androidx.compose.ui.graphics.vector.ImageVector?, action: ImeAction,
                  type: KeyboardType = KeyboardType.Text, onAction: () -> Unit) {
    val p = LocalPalette.current
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(p.chip).border(1.dp, p.stroke, RoundedCornerShape(16.dp))
            .padding(horizontal = 14.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) { Icon(icon, null, tint = p.textDim, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(10.dp)) }
        Box(Modifier.weight(1f)) {
            if (value.isEmpty()) Text(hint, style = MaterialTheme.typography.bodyLarge, color = p.textFaint)
            BasicTextField(value, onChange, singleLine = true, textStyle = MaterialTheme.typography.bodyLarge.copy(color = p.text),
                cursorBrush = SolidColor(p.accent), keyboardOptions = KeyboardOptions(keyboardType = type, imeAction = action),
                keyboardActions = KeyboardActions(onAny = { onAction(); defaultKeyboardAction(action) }), modifier = Modifier.fillMaxWidth())
        }
    }
}

@Composable
fun AboutPage(onClose: () -> Unit) {
    val p = LocalPalette.current
    val ctx = LocalContext.current
    Column(Modifier.fillMaxSize().statusBarsPadding().padding(horizontal = 16.dp)) {
        PageHeader("About Zenith", null, onClose)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            Text("Zenith is a free, open-source night sky guide. It draws about 99,000 stars, the Milky Way, the planets and the Moon, " +
                "88 constellations with their traditional figures and 1,500 galaxies, clusters and nebulae, all on your phone, without an internet connection.",
                style = MaterialTheme.typography.bodyMedium, color = p.text.copy(alpha = 0.9f))
            SectionLabel("Made with")
            CREDITS.forEach { (title, body) ->
                Column(Modifier.padding(vertical = 7.dp)) {
                    Text(title, style = MaterialTheme.typography.titleSmall)
                    Text(body, style = MaterialTheme.typography.bodySmall, color = p.textDim)
                }
            }
            SectionLabel("License")
            Text("Zenith's code is licensed under the GNU General Public License, version 3. The data and pictures keep their own licenses listed above.",
                style = MaterialTheme.typography.bodySmall, color = p.textDim)
            SettingRow("Full credits on the website", "lionblaze55.github.io/zenith/wiki/Credits.html", onClick = {
                ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://lionblaze55.github.io/zenith/wiki/Credits.html")))
            })
            Spacer(Modifier.navigationBarsPadding().height(32.dp))
        }
    }
}

private val CREDITS = listOf(
    "HYG star database v4.1" to "David Nash (astronexus), CC BY-SA 4.0. Built from Hipparcos, Yale Bright Star and Gliese catalogs.",
    "Constellation figures, names and stories" to "Stellarium's \"modern\" sky culture, CC BY-SA 4.0.",
    "Constellation artwork" to "Johan Meuris, from Stellarium, Free Art License 1.3.",
    "Boundaries and deep-sky catalog" to "d3-celestial by Olaf Frohn, BSD 3-Clause.",
    "Milky Way panorama" to "Axel Mellinger, University of Potsdam, used with credit as permitted.",
    "Moon and Sun maps" to "Ruslan Kabatsayev from LROC WAC and SDO HMI data, CC BY-SA 4.0 (via Stellarium).",
    "Planet maps" to "Jupiter and Saturn by Askaniy Anpilogov and Björn Jónsson from NASA/JPL data, CC BY 3.0; Neptune by ItzImcool, CC BY 4.0 (via Celestia). Mars courtesy NASA/JPL-Caltech; Mercury, Venus, Uranus and Pluto by Oleg Pluton and Kexitt, CC BY 4.0 (via Stellarium).",
    "Astronomy" to "Jean Meeus, \"Astronomical Algorithms\"; E. M. Standish (JPL), \"Keplerian Elements for Approximate Positions of the Major Planets\".",
    "Inter typeface" to "Rasmus Andersson and the Inter project authors, SIL Open Font License 1.1.",
)

@Composable
fun SplashScreen() {
    val p = LocalPalette.current
    Box(Modifier.fillMaxSize().background(p.page), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            ZenithMark(Modifier.size(84.dp))
            Spacer(Modifier.height(18.dp))
            Text("Zenith", style = MaterialTheme.typography.displaySmall)
        }
    }
}

@Composable
fun Welcome(canPoint: Boolean, onLocation: () -> Unit, onSkip: () -> Unit) {
    val p = LocalPalette.current
    Box(Modifier.fillMaxSize().background(p.page.copy(alpha = 0.72f)).quietClick {}, contentAlignment = Alignment.BottomCenter) {
        Glass(Modifier.fillMaxWidth().padding(12.dp).navigationBarsPadding(), RoundedCornerShape(32.dp), strong = true) {
            Column(Modifier.padding(24.dp)) {
                ZenithMark(Modifier.size(56.dp))
                Spacer(Modifier.height(16.dp))
                Text("Welcome to Zenith", style = MaterialTheme.typography.headlineSmall)
                Spacer(Modifier.height(8.dp))
                Text(
                    (if (canPoint) "Hold your phone up to the sky and Zenith shows you what you're looking at. " else "Drag to look around and pinch to zoom. ") +
                        "To show your sky, it needs to know roughly where you are. Your location never leaves your phone.",
                    style = MaterialTheme.typography.bodyMedium, color = p.textDim,
                )
                Spacer(Modifier.height(20.dp))
                Box(Modifier.fillMaxWidth().clip(CircleShape).background(p.accent).clickable(onClick = onLocation).padding(vertical = 15.dp),
                    contentAlignment = Alignment.Center) {
                    Text("Use my location", style = MaterialTheme.typography.titleSmall, color = p.onAccent)
                }
                Spacer(Modifier.height(8.dp))
                Box(Modifier.fillMaxWidth().clip(CircleShape).clickable(onClick = onSkip).padding(vertical = 13.dp), contentAlignment = Alignment.Center) {
                    Text("Choose a place instead", style = MaterialTheme.typography.titleSmall, color = p.text)
                }
            }
        }
    }
}

/** Zenith's star mark, drawn in code so it's sharp at any size and follows night vision. */
@Composable
fun ZenithMark(modifier: Modifier = Modifier) {
    val p = LocalPalette.current
    androidx.compose.foundation.Canvas(modifier) {
        val c = center
        val r = size.minDimension / 2
        drawCircle(androidx.compose.ui.graphics.Brush.radialGradient(listOf(p.accent.copy(alpha = 0.35f), p.accent.copy(alpha = 0f)), c, r), r, c)
        val star = androidx.compose.ui.graphics.Path().apply {
            val long = r * 0.92f; val short = r * 0.16f
            moveTo(c.x, c.y - long)
            quadraticTo(c.x + short * 0.35f, c.y - short * 0.35f, c.x + long, c.y)
            quadraticTo(c.x + short * 0.35f, c.y + short * 0.35f, c.x, c.y + long)
            quadraticTo(c.x - short * 0.35f, c.y + short * 0.35f, c.x - long, c.y)
            quadraticTo(c.x - short * 0.35f, c.y - short * 0.35f, c.x, c.y - long)
            close()
        }
        drawPath(star, p.accent)
        drawCircle(androidx.compose.ui.graphics.Color.White.copy(alpha = if (p === NightPalette) 0f else 0.9f), r * 0.1f, c)
    }
}

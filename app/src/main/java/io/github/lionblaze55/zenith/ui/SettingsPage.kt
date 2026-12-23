/*
 * Settings.
 */
package io.github.lionblaze55.zenith.ui

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.text.format.DateUtils
import android.widget.Toast
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BatterySaver
import androidx.compose.material.icons.rounded.Brightness3
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import io.github.lionblaze55.zenith.data.SettingsStore
import io.github.lionblaze55.zenith.sky.SkyController
import io.github.lionblaze55.zenith.update.AppUpdater
import kotlinx.coroutines.launch

@Composable
fun SettingsPage(
    store: SettingsStore, sky: SkyController,
    onClose: () -> Unit, onLocation: () -> Unit, onAbout: () -> Unit, onHelp: () -> Unit, onReport: () -> Unit,
) {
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
                    s.autoLocation && s.lastPlace != null -> "From your phone · " + "%.2f°, %.2f°".format(sky.place.lat, sky.place.lon)
                    !s.autoLocation && s.manualPlace != null -> "Chosen by hand"
                    else -> "Guessed from your time zone. Tap to set it"
                },
                Icons.Rounded.LocationOn, onClick = onLocation)

            SectionLabel("Viewing")
            SwitchRow(
                "Night vision", "Red sky and controls, to keep your eyes adjusted to the dark", s.look.nightMode,
                Icons.Rounded.Brightness3,
            ) { v -> store.updateLook { it.copy(nightMode = v) } }
            if (sky.canPoint) SwitchRow(
                "Start by pointing", "Follow the phone's movement when Zenith opens", s.startPointing, Icons.Rounded.Explore,
            ) { v -> store.update { it.copy(startPointing = v) } }
            SwitchRow("Keep the screen on", "While Zenith is open", s.keepScreenOn, Icons.Rounded.LightMode) { v ->
                store.update { it.copy(keepScreenOn = v) }
            }
            SwitchRow("Battery saver", "Draws at half the frame rate", s.batterySaver, Icons.Rounded.BatterySaver) { v ->
                store.update { it.copy(batterySaver = v) }
            }
            SliderRow("Label size", s.look.labelScale, 0.8f..1.4f, Format.percent(s.look.labelScale)) { v ->
                store.updateLook { it.copy(labelScale = v) }
            }

            SectionLabel("App updates")
            SwitchRow(
                "Check when the app opens", "At most every 6 hours, from GitHub releases", s.checkUpdates,
                Icons.Rounded.SystemUpdate,
            ) { v -> store.update { it.copy(checkUpdates = v) } }
            val last = remember(tick) { AppUpdater.lastChecked(ctx) }
            SettingRow(if (checking) "Checking…" else "Check for updates now",
                "You have ${AppUpdater.installedVersion(ctx)}" +
                    if (last > 0) " · last checked ${DateUtils.getRelativeTimeSpanString(last)}" else "",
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
            SettingRow(
                "All releases and changelog", "github.com/${AppUpdater.REPO}/releases",
                onClick = { open("https://github.com/${AppUpdater.REPO}/releases") },
            )

            SectionLabel("About")
            SettingRow("Gestures and tips", "How to get around the sky", Icons.Rounded.TouchApp, onClick = onHelp)
            SettingRow(
                "Zenith ${AppUpdater.installedVersion(ctx)}",
                "Free and open source (GPL-3.0). Works offline; no accounts, no tracking.", Icons.Rounded.Info, onClick = onAbout,
            )
            SettingRow("Report a problem", "Copies the details that help with fixing it", Icons.Rounded.BugReport, onClick = onReport)
            SettingRow(
                "Website and guide", "lionblaze55.github.io/zenith", Icons.Rounded.Language,
                onClick = { open("https://lionblaze55.github.io/zenith/") },
            )
            SettingRow(
                "Support on Ko-fi", "ko-fi.com/lionblaze55", Icons.Rounded.Favorite,
                onClick = { open("https://ko-fi.com/lionblaze55") },
            )
            Spacer(Modifier.navigationBarsPadding().height(32.dp))
        }
    }
    release?.let { UpdateDialog(it, showNever = false, onDismiss = { release = null }) }
}

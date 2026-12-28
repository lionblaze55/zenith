/*
 * Where the sky is seen from: the phone's location, a place you picked, or a guess from the time
 * zone. Keeps the phone's location fresh and asks for permission when it's needed.
 */
package io.github.lionblaze55.zenith.ui

import android.Manifest
import android.content.Context
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import io.github.lionblaze55.zenith.data.Locator
import io.github.lionblaze55.zenith.data.Place
import io.github.lionblaze55.zenith.data.SettingsStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

class PhoneLocation(private val ctx: Context, private val store: SettingsStore, private val scope: CoroutineScope) {
    /** For looking places up. */
    val locator = Locator(ctx)
    /** Opens Android's permission dialog. */
    internal var ask: () -> Unit = {}

    var searching by mutableStateOf(false)
        private set
    /** True after permission was refused, when Android may not ask again. */
    var refused by mutableStateOf(false)
        internal set
    /** When the phone last said where it is (Unix milliseconds). */
    private var foundAt = 0L

    /** Where the sky is seen from: the place you chose, or the phone's last known one, or a guess. */
    val place: Place
        get() = store.value.let { s -> (if (s.autoLocation) s.lastPlace else s.manualPlace) ?: s.lastPlace } ?: timeZoneGuess
    /** True while [place] is only a guess from the time zone. */
    val guessed get() = store.value.let { it.lastPlace == null && (it.autoLocation || it.manualPlace == null) }
    private val timeZoneGuess = Locator.guessFromTimeZone()

    /** You pressed "Use my location". */
    fun use() {
        if (locator.hasPermission()) find(asked = true) else ask()
    }

    /** On opening, and on coming back after an hour, maybe somewhere else. */
    fun refresh() {
        if (store.value.autoLocation && System.currentTimeMillis() - foundAt > 3_600_000L) find(asked = false)
    }

    /** [asked]: switch to the phone's location, and say so if it can't be found. */
    internal fun find(asked: Boolean) {
        if (searching || !locator.hasPermission()) return
        searching = true
        scope.launch {
            val loc = locator.current()
            if (loc != null) {
                foundAt = System.currentTimeMillis()
                val name = locator.nameOf(loc.latitude, loc.longitude) ?: "%.2f°, %.2f°".format(loc.latitude, loc.longitude)
                store.update { it.copy(lastPlace = Place(loc.latitude, loc.longitude, name), autoLocation = it.autoLocation || asked) }
            } else if (asked) {
                Toast.makeText(ctx, "Couldn't find your location. Is location turned on?", Toast.LENGTH_LONG).show()
            }
            searching = false
        }
    }
}

/** [onRefused] runs when you say no to sharing the phone's location. */
@Composable
fun rememberPhoneLocation(store: SettingsStore, onRefused: () -> Unit): PhoneLocation {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val location = remember { PhoneLocation(ctx, store, scope) }
    val dialog = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        location.refused = !granted
        if (granted) {
            location.find(asked = true)
        } else {
            Toast.makeText(ctx, "Without your location, pick a place instead", Toast.LENGTH_LONG).show()
            onRefused()
        }
    }
    location.ask = { dialog.launch(Manifest.permission.ACCESS_COARSE_LOCATION) }
    return location
}

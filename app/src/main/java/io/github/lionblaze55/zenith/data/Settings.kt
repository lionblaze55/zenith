/*
 * Everything Zenith remembers between launches, kept as JSON in SharedPreferences.
 *
 * To add a setting, add a property with a default to one of the classes here (or to Layers or Look
 * in sky/.../render/FrameInput.kt), and a row for it in SettingsPage or LayersSheet. That's all:
 * saving and loading follow from the property, and older saves get its default. Renaming one
 * forgets what people had chosen, unless you add @JsonNames("oldName").
 */
package io.github.lionblaze55.zenith.data

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.lionblaze55.zenith.render.Layers
import io.github.lionblaze55.zenith.render.Look
import io.github.lionblaze55.zenith.report.BugReport
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Where the sky is seen from. */
@Serializable
data class Place(val lat: Double, val lon: Double, val name: String = "")

@Serializable
data class AppSettings(
    val layers: Layers = Layers(),
    val look: Look = Look(),
    /** Follow the phone's sensors ("point at the sky") when the app opens. */
    val startPointing: Boolean = true,
    /** Use the phone's location; otherwise [manualPlace]. */
    val autoLocation: Boolean = true,
    val manualPlace: Place? = null,
    /** The last place the phone reported, used until a fresh fix arrives. */
    val lastPlace: Place? = null,
    val keepScreenOn: Boolean = true,
    /** Draw at half the frame rate to save battery. */
    val batterySaver: Boolean = false,
    /** Check GitHub for a new version when the app opens (see AppUpdater). */
    val checkUpdates: Boolean = true,
    val seenWelcome: Boolean = false,
) {
    fun toJson(): String = format.encodeToString(serializer(), this)

    companion object {
        private val format = Json { ignoreUnknownKeys = true; encodeDefaults = true; coerceInputValues = true }
        fun fromJson(json: String): AppSettings = format.decodeFromString(serializer(), json)
    }
}

class SettingsStore(context: Context) {
    private val prefs = context.getSharedPreferences("zenith", Context.MODE_PRIVATE)

    var value by mutableStateOf(load())
        private set

    fun update(block: (AppSettings) -> AppSettings) {
        value = block(value)
        prefs.edit().putString("settings", value.toJson()).apply()
    }

    fun updateLayers(block: (Layers) -> Layers) = update { it.copy(layers = block(it.layers)) }
    fun updateLook(block: (Look) -> Look) = update { it.copy(look = block(it.look)) }

    private fun load(): AppSettings {
        val saved = prefs.getString("settings", null) ?: return AppSettings()
        return runCatching { AppSettings.fromJson(saved) }
            .onFailure { BugReport.note("saved settings couldn't be read, starting over", it) }
            .getOrDefault(AppSettings())
    }
}

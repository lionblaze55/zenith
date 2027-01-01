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

/** All of them. Every change makes a new one, so comparing old and new is enough to see that something changed. */
@Serializable
data class AppSettings(
    /** Which parts of the sky are drawn: the tiles in the Layers sheet. */
    val layers: Layers = Layers(),
    /** How things look: the sliders under them, and night vision. */
    val look: Look = Look(),
    /** Follow the phone's sensors ("point at the sky") when the app opens. */
    val startPointing: Boolean = true,
    /** Use the phone's location; otherwise [manualPlace]. */
    val autoLocation: Boolean = true,
    /** The place picked by hand, if one ever was. */
    val manualPlace: Place? = null,
    /** The last place the phone reported, used until a fresh fix arrives. */
    val lastPlace: Place? = null,
    val keepScreenOn: Boolean = true,
    /** Draw at half the frame rate to save battery. */
    val batterySaver: Boolean = false,
    /** Check GitHub for a new version when the app opens (see AppUpdater). */
    val checkUpdates: Boolean = true,
    /** The welcome only shows the first time. */
    val seenWelcome: Boolean = false,
    /** The offer of a first lesson only shows once too. */
    val offeredLessons: Boolean = false,
    /** Lessons that have been finished: Lesson.id, and the most points scored (0 for those without). */
    val lessons: Map<String, Int> = emptyMap(),
) {
    fun toJson(): String = format.encodeToString(serializer(), this)

    companion object {
        private val format = Json {
            ignoreUnknownKeys = true     // settings that no longer exist
            coerceInputValues = true     // values that no longer make sense get the default
            encodeDefaults = true        // so changing a default later doesn't change what people have now
        }

        fun fromJson(json: String): AppSettings = format.decodeFromString(serializer(), json)
    }
}

/** Holds the current settings and saves every change. Reading [value] in a composable redraws it when they change. */
class SettingsStore(context: Context) {
    private val prefs = context.getSharedPreferences("zenith", Context.MODE_PRIVATE)

    var value by mutableStateOf(load())
        private set

    /** Changes settings: `store.update { it.copy(keepScreenOn = false) }`. */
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

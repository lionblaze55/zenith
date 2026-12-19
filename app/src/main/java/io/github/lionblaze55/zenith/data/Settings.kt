/*
 * Everything Zenith remembers between launches, kept as one JSON object in SharedPreferences.
 * Missing values fall back to the defaults in the data classes, so adding a setting never
 * breaks older saves.
 */
package io.github.lionblaze55.zenith.data

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.lionblaze55.zenith.render.Layers
import io.github.lionblaze55.zenith.render.Look
import org.json.JSONObject

/** Where the sky is seen from. */
data class Place(val lat: Double, val lon: Double, val name: String)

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
    /** Draw at a lower resolution and frame rate to save battery. */
    val batterySaver: Boolean = false,
    /** Check GitHub for a new version when the app opens (see AppUpdater). */
    val checkUpdates: Boolean = true,
    val seenWelcome: Boolean = false,
)

class SettingsStore(context: Context) {
    private val prefs = context.getSharedPreferences("zenith", Context.MODE_PRIVATE)

    var value by mutableStateOf(load())
        private set

    fun update(block: (AppSettings) -> AppSettings) {
        value = block(value)
        prefs.edit().putString("settings", toJson(value).toString()).apply()
    }

    fun updateLayers(block: (Layers) -> Layers) = update { it.copy(layers = block(it.layers)) }
    fun updateLook(block: (Look) -> Look) = update { it.copy(look = block(it.look)) }

    private fun load(): AppSettings = runCatching {
        prefs.getString("settings", null)?.let { fromJson(JSONObject(it)) }
    }.getOrNull() ?: AppSettings()

    companion object {
        private fun placeJson(p: Place?) = p?.let { JSONObject().put("lat", it.lat).put("lon", it.lon).put("name", it.name) }
        private fun place(o: JSONObject?) = o?.let { Place(it.getDouble("lat"), it.getDouble("lon"), it.optString("name")) }

        fun toJson(s: AppSettings): JSONObject = JSONObject().apply {
            val l = s.layers
            put("layers", JSONObject()
                .put("constellationLines", l.constellationLines).put("constellationArt", l.constellationArt)
                .put("constellationNames", l.constellationNames).put("boundaries", l.boundaries)
                .put("starNames", l.starNames).put("planets", l.planets).put("deepSky", l.deepSky)
                .put("milkyWay", l.milkyWay).put("equatorialGrid", l.equatorialGrid).put("horizonGrid", l.horizonGrid)
                .put("ecliptic", l.ecliptic).put("ground", l.ground).put("compass", l.compass).put("atmosphere", l.atmosphere).put("refraction", l.refraction))
            val k = s.look
            put("look", JSONObject()
                .put("starBrightness", k.starBrightness.toDouble()).put("milkyWay", k.milkyWay.toDouble())
                .put("groundOpacity", k.groundOpacity.toDouble()).put("lightPollution", k.lightPollution.toDouble())
                .put("artOpacity", k.artOpacity.toDouble()).put("twinkle", k.twinkle).put("spikes", k.spikes).put("nightMode", k.nightMode)
                .put("labelScale", k.labelScale.toDouble()))
            put("startPointing", s.startPointing)
            put("autoLocation", s.autoLocation)
            putOpt("manualPlace", placeJson(s.manualPlace))
            putOpt("lastPlace", placeJson(s.lastPlace))
            put("keepScreenOn", s.keepScreenOn)
            put("batterySaver", s.batterySaver)
            put("checkUpdates", s.checkUpdates)
            put("seenWelcome", s.seenWelcome)
        }

        fun fromJson(o: JSONObject): AppSettings {
            val d = AppSettings()
            val l = o.optJSONObject("layers")
            val dl = d.layers
            val layers = if (l == null) dl else Layers(
                constellationLines = l.optBoolean("constellationLines", dl.constellationLines),
                constellationArt = l.optBoolean("constellationArt", dl.constellationArt),
                constellationNames = l.optBoolean("constellationNames", dl.constellationNames),
                boundaries = l.optBoolean("boundaries", dl.boundaries),
                starNames = l.optBoolean("starNames", dl.starNames),
                planets = l.optBoolean("planets", dl.planets),
                deepSky = l.optBoolean("deepSky", dl.deepSky),
                milkyWay = l.optBoolean("milkyWay", dl.milkyWay),
                equatorialGrid = l.optBoolean("equatorialGrid", dl.equatorialGrid),
                horizonGrid = l.optBoolean("horizonGrid", dl.horizonGrid),
                ecliptic = l.optBoolean("ecliptic", dl.ecliptic),
                ground = l.optBoolean("ground", dl.ground),
                compass = l.optBoolean("compass", dl.compass),
                atmosphere = l.optBoolean("atmosphere", dl.atmosphere),
                refraction = l.optBoolean("refraction", dl.refraction),
            )
            val k = o.optJSONObject("look")
            val dk = d.look
            val look = if (k == null) dk else Look(
                starBrightness = k.optDouble("starBrightness", dk.starBrightness.toDouble()).toFloat(),
                milkyWay = k.optDouble("milkyWay", dk.milkyWay.toDouble()).toFloat(),
                groundOpacity = k.optDouble("groundOpacity", dk.groundOpacity.toDouble()).toFloat(),
                lightPollution = k.optDouble("lightPollution", dk.lightPollution.toDouble()).toFloat(),
                artOpacity = k.optDouble("artOpacity", dk.artOpacity.toDouble()).toFloat(),
                twinkle = k.optBoolean("twinkle", dk.twinkle),
                spikes = k.optBoolean("spikes", dk.spikes),
                nightMode = k.optBoolean("nightMode", dk.nightMode),
                labelScale = k.optDouble("labelScale", dk.labelScale.toDouble()).toFloat(),
            )
            return AppSettings(
                layers = layers, look = look,
                startPointing = o.optBoolean("startPointing", d.startPointing),
                autoLocation = o.optBoolean("autoLocation", d.autoLocation),
                manualPlace = place(o.optJSONObject("manualPlace")),
                lastPlace = place(o.optJSONObject("lastPlace")),
                keepScreenOn = o.optBoolean("keepScreenOn", d.keepScreenOn),
                batterySaver = o.optBoolean("batterySaver", d.batterySaver),
                checkUpdates = o.optBoolean("checkUpdates", d.checkUpdates),
                seenWelcome = o.optBoolean("seenWelcome", d.seenWelcome),
            )
        }
    }
}

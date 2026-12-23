/*
 * What the renderer needs to draw one frame. The UI builds one of these whenever something
 * changes (you move the phone, scrub time, toggle a layer) and hands it to the renderer, which
 * runs on its own thread; nothing else is shared between them.
 */
package io.github.lionblaze55.zenith.render

import io.github.lionblaze55.zenith.astro.Body
import io.github.lionblaze55.zenith.astro.Mat3
import io.github.lionblaze55.zenith.astro.Observer
import kotlinx.serialization.Serializable

/** Something on the sky that can be selected, searched for and pointed at. */
sealed interface SkyObject {
    data class Star(val index: Int) : SkyObject
    data class Planet(val body: Body) : SkyObject
    data class DeepSkyObj(val index: Int) : SkyObject
    data class ConstellationObj(val abbr: String) : SkyObject
}

/** Which parts of the sky are drawn. Saved with the settings (see Settings.kt). */
@Serializable
data class Layers(
    val constellationLines: Boolean = true,
    val constellationArt: Boolean = true,
    val constellationNames: Boolean = true,
    val boundaries: Boolean = false,
    val starNames: Boolean = true,
    val planets: Boolean = true,
    val deepSky: Boolean = true,
    val milkyWay: Boolean = true,
    val equatorialGrid: Boolean = false,
    val horizonGrid: Boolean = false,
    val ecliptic: Boolean = false,
    val ground: Boolean = true,
    /** Compass points (N, NE, E, ...) along the horizon. */
    val compass: Boolean = true,
    val atmosphere: Boolean = true,
    val refraction: Boolean = true,
)

/** How things look. Saved with the settings too. */
@Serializable
data class Look(
    /** Star size and brightness, 0.5..1.6. */
    val starBrightness: Float = 1f,
    /** Milky Way strength, 0..2. */
    val milkyWay: Float = 1f,
    /** 0 = see-through ground, 1 = solid. */
    val groundOpacity: Float = 0.92f,
    /** 0 = dark countryside, 1 = city centre. */
    val lightPollution: Float = 0.1f,
    /** Drawings' strength, 0..1. */
    val artOpacity: Float = 0.5f,
    val twinkle: Boolean = false,
    /** Faint four-pointed spikes on the brightest stars, like in telescope photos. */
    val spikes: Boolean = true,
    val nightMode: Boolean = false,
    /** Label size multiplier. */
    val labelScale: Float = 1f,
)

data class FrameInput(
    /** Horizon (east, north, up) -> camera. */
    val view: Mat3,
    val fovDeg: Double,
    /** The sky's time (may be in the past or future when time travelling). */
    val epochMs: Long,
    val observer: Observer,
    val layers: Layers,
    val look: Look,
    val selection: SkyObject? = null,
    /** Seconds since start, for animations (selection ring, twinkling). */
    val animSeconds: Double = 0.0,
    /** 0..1: how fast the view is diving in on something (stars stream past). */
    val warp: Float = 0f,
    /** 0..1: how far the selection ring has locked on (it closes in when something is picked). */
    val lock: Float = 1f,
)

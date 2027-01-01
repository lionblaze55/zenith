/*
 * What the renderer needs to draw one frame. The UI builds one of these whenever something
 * changes (you move the phone, scrub time, toggle a layer) and hands it to the renderer, which
 * runs on its own thread; nothing else is shared between them.
 */
package io.github.lionblaze55.zenith.render

import io.github.lionblaze55.zenith.astro.Mat3
import io.github.lionblaze55.zenith.astro.Observer
import io.github.lionblaze55.zenith.astro.Vec3
import io.github.lionblaze55.zenith.objects.SkyObject
import kotlinx.serialization.Serializable

/** Which parts of the sky are drawn. Saved with the settings (see Settings.kt). */
@Serializable
data class Layers(
    /** The stick figures. */
    val constellationLines: Boolean = true,
    /** The drawings. */
    val constellationArt: Boolean = true,
    val constellationNames: Boolean = true,
    /** The official borders between constellations. */
    val boundaries: Boolean = false,
    val starNames: Boolean = true,
    /** Planets (the Sun and Moon are always drawn). */
    val planets: Boolean = true,
    /** Markers and names of galaxies, clusters and nebulae. */
    val deepSky: Boolean = true,
    val milkyWay: Boolean = true,
    /** Right ascension and declination. */
    val equatorialGrid: Boolean = false,
    /** Altitude and azimuth. */
    val horizonGrid: Boolean = false,
    /** The Sun's yearly path. */
    val ecliptic: Boolean = false,
    val ground: Boolean = true,
    /** Compass points (N, NE, E, ...) along the horizon. */
    val compass: Boolean = true,
    /** Daylight, twilight, moonlight and dimming near the horizon. Off: always a dark night. */
    val atmosphere: Boolean = true,
    /** Lifts things near the horizon by up to half a degree, as real air does. */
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
    /** Night vision: everything red. */
    val nightMode: Boolean = false,
    /** Label size multiplier. */
    val labelScale: Float = 1f,
)

/** What a lesson points out (see learn/). */
data class Guide(
    /** Each gets a pulsing circle; when it's out of view, an arrow at the edge of the screen. */
    val marks: List<SkyObject> = emptyList(),
    /** Dots that run along each of these chains of J2000 directions, from the first to the last. */
    val paths: List<List<Vec3>> = emptyList(),
)

/** One frame to draw. */
data class FrameInput(
    /** Horizon (east, north, up) -> camera. */
    val view: Mat3,
    /** Field of view across the shorter side of the screen, degrees. */
    val fovDeg: Double,
    /** The sky's time (may be in the past or future when time travelling). */
    val epochMs: Long,
    val observer: Observer,
    val layers: Layers,
    val look: Look,
    /** Gets a ring and a highlighted name. */
    val selection: SkyObject? = null,
    /** Seconds since start, for animations (selection ring, twinkling). */
    val animSeconds: Double = 0.0,
    /** 0..1: how fast the view is diving in on something (stars stream past). */
    val warp: Float = 0f,
    /** 0..1: how far the selection ring has locked on (it closes in when something is picked). */
    val lock: Float = 1f,
    /** What to point out during a lesson. */
    val guide: Guide? = null,
    /** False: nothing in the sky has its name next to it (during a lesson). The compass points stay. */
    val names: Boolean = true,
)

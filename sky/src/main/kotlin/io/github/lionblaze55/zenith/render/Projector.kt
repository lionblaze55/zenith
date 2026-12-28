/*
 * From a direction on the sky to a place on the screen, and back. The shaders do the same sums for
 * everything they draw (ShaderParts.kt); this is the CPU's copy, used to place labels, to find what
 * was tapped, and to put the UI's markers where the GPU drew things. Change one and you must change
 * the other.
 *
 * The projection is stereographic. Imagine the sky as a ball of radius 1 with the camera at its
 * centre, a flat screen touching the ball where you're looking, and a lamp on the ball directly
 * behind you: the shadow each star throws on the screen is where it's drawn. For a camera-space
 * direction (x, y, z) with -z ahead, that comes to (x, y) * 2 / (1 - z).
 *
 * Screen coordinates here are pixels with y pointing DOWN (like Android views); the shaders
 * work with y up, so the renderer flips when it hands positions to the GPU.
 */
package io.github.lionblaze55.zenith.render

import io.github.lionblaze55.zenith.astro.DEG
import io.github.lionblaze55.zenith.astro.Frames
import io.github.lionblaze55.zenith.astro.Mat3
import io.github.lionblaze55.zenith.astro.Vec3
import kotlin.math.atan
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.tan

class Projector(
    /** J2000 -> horizon (east, north, up). */
    val world: Mat3,
    /** Horizon -> camera. */
    val view: Mat3,
    /** Field of view across the shorter side of the screen, degrees. */
    val fovDeg: Double,
    val width: Int,
    val height: Int,
    /** Whether the atmosphere lifts things near the horizon. */
    val refraction: Boolean,
) {
    /** The shorter side of the screen, pixels. */
    val short = min(width, height).coerceAtLeast(1)
    /** Something half the field of view from the middle lands on the screen's edge, which is at 1 in OpenGL. */
    val scale = 1.0 / (2.0 * tan(fovDeg * DEG / 4))

    /** Pixels per radian at the centre of the screen. */
    val pxPerRadian = scale * short / 2

    // For rotations, the transpose turns the other way.
    private val worldBack = world.transposed()
    private val viewBack = view.transposed()

    // ---- From the sky to the screen ----

    /** Horizon-frame direction of a J2000 direction, with refraction if it's on. */
    fun horizon(j2000: Vec3): Vec3 = refract(world * j2000)

    /** Camera-space direction of a J2000 direction: x right, y up, -z ahead. */
    fun camera(j2000: Vec3): Vec3 = view * horizon(j2000)

    /**
     * Screen position (x, y down) of a camera-space direction, or null if it's behind the viewer.
     * Positions may be off screen.
     */
    fun screenOfCamera(c: Vec3): Pt? {
        val ahead = -c.z
        if (ahead < BEHIND) return null
        val k = 2.0 / (1.0 + ahead) * pxPerRadian
        return Pt(width / 2.0 + c.x * k, height / 2.0 - c.y * k)
    }

    /** Screen position of a J2000 direction, or null if it's behind the viewer. */
    fun screen(j2000: Vec3): Pt? = screenOfCamera(camera(j2000))

    /** Screen position of a horizon-frame direction (which refraction still has to lift). */
    fun screenOfHorizon(h: Vec3): Pt? = screenOfCamera(view * refract(h))

    /** True if a point is on screen, allowing [margin] pixels outside. */
    fun onScreen(p: Pt, margin: Double = 0.0) = p.x >= -margin && p.x <= width + margin && p.y >= -margin && p.y <= height + margin

    /** Pixels per radian at a camera-space direction (the projection magnifies towards the edges). */
    fun pxPerRadianAt(c: Vec3): Double = pxPerRadian * 2.0 / (1.0 - c.z).coerceAtLeast(1e-6)

    // ---- From the screen to the sky ----

    /** Camera-space direction under a screen point. */
    fun cameraAt(x: Double, y: Double): Vec3 {
        val px = (x - width / 2.0) / pxPerRadian
        val py = (height / 2.0 - y) / pxPerRadian
        val r = hypot(px, py)
        val fromCentre = 2 * atan(r / 2)   // angle from the middle of the screen
        val s = if (r > 1e-12) sin(fromCentre) / r else 1.0
        return Vec3(px * s, py * s, -cos(fromCentre))
    }

    /** Horizon-frame direction under a screen point (refraction ignored: under 0.6°, at the horizon only). */
    fun horizonAt(x: Double, y: Double): Vec3 = viewBack * cameraAt(x, y)

    /** J2000 direction under a screen point. */
    fun j2000At(x: Double, y: Double): Vec3 = worldBack * horizonAt(x, y)

    /** J2000 direction of a horizon-frame direction. */
    fun j2000Of(h: Vec3): Vec3 = worldBack * h

    private fun refract(h: Vec3): Vec3 = if (refraction) Frames.refract(h) else h

    private companion object {
        /** Things more than 123 degrees from where you're looking (cosine under this) aren't projected. */
        const val BEHIND = -0.55
    }
}

/** 0 below [e0], 1 above [e1], a smooth ramp between (as in GLSL). */
internal fun smoothstep(e0: Double, e1: Double, x: Double): Double {
    val t = ((x - e0) / (e1 - e0)).coerceIn(0.0, 1.0)
    return t * t * (3 - 2 * t)
}

/** A screen point in pixels, y down. */
data class Pt(val x: Double, val y: Double)

/*
 * The same projection the shaders use, on the CPU. Used to place labels, to find what was
 * tapped, and to put the UI's markers where the GPU drew things.
 *
 * Screen coordinates here are pixels with y pointing DOWN (like Android views); the shaders
 * work with y up, so the renderer flips when it hands positions to the GPU.
 */
package io.github.lionblaze55.zenith.render

import io.github.lionblaze55.zenith.astro.Frames
import io.github.lionblaze55.zenith.astro.Mat3
import io.github.lionblaze55.zenith.astro.Vec3
import kotlin.math.atan
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

class Projector(
    /** J2000 -> horizon (east, north, up). */
    val world: Mat3,
    /** Horizon -> camera. */
    val view: Mat3,
    val fovDeg: Double,
    val width: Int,
    val height: Int,
    val refraction: Boolean,
) {
    val short = min(width, height).coerceAtLeast(1)
    val scale = 1.0 / (2.0 * tan(Math.toRadians(fovDeg) / 4))

    /** Pixels per radian at the centre of the screen. */
    val pxPerRadian = scale * short / 2

    private val worldT = world.transposed()
    private val viewT = view.transposed()

    /** Horizon-frame direction of a J2000 direction, with refraction if it's on. */
    fun horizon(j2000: Vec3): Vec3 = refract(world * j2000)

    fun camera(j2000: Vec3): Vec3 = view * horizon(j2000)

    /**
     * Screen position (x, y down) of a camera-space direction, or null if it's behind the viewer.
     * Positions may be off screen.
     */
    fun screenOfCamera(c: Vec3): Pt? {
        val f = -c.z
        if (f < -0.55) return null
        val k = 2.0 / (1.0 + f) * pxPerRadian
        return Pt(width / 2.0 + c.x * k, height / 2.0 - c.y * k)
    }

    fun screen(j2000: Vec3): Pt? = screenOfCamera(camera(j2000))
    fun screenOfHorizon(h: Vec3): Pt? = screenOfCamera(view * refract(h))

    /** True if a point is on screen, allowing [margin] pixels outside. */
    fun onScreen(p: Pt, margin: Double = 0.0) = p.x >= -margin && p.x <= width + margin && p.y >= -margin && p.y <= height + margin

    /** Camera-space direction under a screen point. */
    fun cameraAt(x: Double, y: Double): Vec3 {
        val px = (x - width / 2.0) / pxPerRadian
        val py = (height / 2.0 - y) / pxPerRadian
        val r = sqrt(px * px + py * py)
        val th = 2 * atan(r / 2)
        val s = if (r > 1e-12) sin(th) / r else 1.0
        return Vec3(px * s, py * s, -cos(th))
    }

    /** Horizon-frame direction under a screen point (refraction ignored: under 0.6°, at the horizon only). */
    fun horizonAt(x: Double, y: Double): Vec3 = viewT * cameraAt(x, y)

    /** J2000 direction under a screen point. */
    fun j2000At(x: Double, y: Double): Vec3 = worldT * horizonAt(x, y)

    /** J2000 direction of a horizon-frame direction. */
    fun j2000Of(h: Vec3): Vec3 = worldT * h

    /** Pixels per radian at a camera-space direction (the projection magnifies towards the edges). */
    fun pxPerRadianAt(c: Vec3): Double = pxPerRadian * 2.0 / (1.0 - c.z).coerceAtLeast(1e-6)

    private fun refract(h: Vec3): Vec3 = if (refraction) Frames.refract(h) else h
}

/** 0 below [e0], 1 above [e1], a smooth ramp between (as in GLSL). */
internal fun smoothstep(e0: Double, e1: Double, x: Double): Double {
    val t = ((x - e0) / (e1 - e0)).coerceIn(0.0, 1.0)
    return t * t * (3 - 2 * t)
}

/** A screen point in pixels, y down. */
data class Pt(val x: Double, val y: Double)

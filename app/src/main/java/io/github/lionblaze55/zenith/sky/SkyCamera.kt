/*
 * Where you're looking and how far in, and every way that moves: dragging, flings, pinches and
 * their momentum, flights to an object, following it, and the blend in and out of pointing mode.
 *
 * It knows nothing about stars or planets. Something to look at is a [Target]: a function that
 * says where it is right now, so moving things are met exactly and followed smoothly.
 */
package io.github.lionblaze55.zenith.sky

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.lionblaze55.zenith.astro.DEG
import io.github.lionblaze55.zenith.astro.Mat3
import io.github.lionblaze55.zenith.astro.RAD
import io.github.lionblaze55.zenith.astro.Vec3
import io.github.lionblaze55.zenith.astro.angleBetween
import io.github.lionblaze55.zenith.astro.norm180
import io.github.lionblaze55.zenith.render.Camera
import io.github.lionblaze55.zenith.render.Projector
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.atan
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.tan

/** Direction of something in the horizon frame right now, or null if it's gone. */
typealias Target = () -> Vec3?

class SkyCamera(
    /**
     * The zoom Zenith opens at and Reset returns to: the back camera's field of view, so the sky
     * lines up with the real one at a natural size. Pinch out for the whole-sky fisheye view.
     */
    val defaultFov: Double,
) {
    /** Degrees across the screen's shorter side. */
    var fov = defaultFov
        private set
    /** Degrees from north through east, and above the horizon. */
    var azimuth = 180.0
        private set
    var altitude = 35.0
        private set
    /** Horizon -> camera. */
    var view: Mat3 = Camera.lookAt(azimuth, altitude)
        private set

    /** The last frame's projection, for turning pixels into angles. */
    var projector: Projector? = null

    /** True while the phone's sensors aim the view. Set with [setPointing]. */
    private var pointing = false

    /** True while the view keeps its target centred as the sky turns (and through time travel). */
    var following by mutableStateOf(false)
        private set
    /** True when the zoom is noticeably away from [defaultFov] (the Reset button shows). */
    var zoomedAway by mutableStateOf(false)
        private set

    /** How fast the stars stream past (0..1), during a dive. */
    var warp = 0.0
        private set

    /**
     * How far above the screen's centre (pixels) a target sits, so it's in the middle of the sky
     * that the object card leaves visible. Set by the screen; the view glides to it.
     */
    var centreOffsetPx = 0f
    private var offsetNow = 0.0

    // ---- What's moving ----

    private var target: Target? = null
    private var flight: Flight? = null
    private var glide: Glide? = null
    private var zoom: Zoom? = null
    // Fling velocity, degrees per second.
    private var flingAz = 0.0
    private var flingAlt = 0.0
    private val pinch = Pinch()
    private var blend: Blend? = null

    val moving get() = pointing || following || flight != null || glide != null || zoom != null || blend != null ||
        flingAz != 0.0 || flingAlt != 0.0 || pinch.speed != 0.0

    /** A finger came down: stop drifting. */
    fun hold() { flingAz = 0.0; flingAlt = 0.0; pinch.speed = 0.0 }

    /** Stops following or flying to anything. */
    fun letGo() { following = false; flight = null }

    /** Points the view somewhere at once. */
    fun lookAt(azDeg: Double, altDeg: Double, fovDeg: Double) {
        hold(); letGo(); glide = null; zoom = null
        azimuth = azDeg; altitude = altDeg; fov = clampFov(fovDeg)
        view = Camera.lookAt(azimuth, altitude)
    }

    fun setPointing(on: Boolean) {
        pointing = on
        blend = Blend(view)
        if (!on) return
        hold(); letGo(); glide = null
        // Pointing from a wide view: come back to the natural zoom, so the sky lines up.
        if (fov > defaultFov * 1.2) zoomTo(defaultFov)
    }

    // ---- Fingers ----

    /** How many degrees a pixel is, sideways and up. Near the zenith a sideways pixel turns further. */
    private fun degreesPerPx() = RAD / (projector?.pxPerRadian ?: 600.0)
    fun sidewaysDegrees(px: Float) = px * degreesPerPx() / max(cos(altitude * DEG), 0.25)

    /** The finger moved by (dx, dy) pixels: the sky follows it. */
    fun drag(dx: Float, dy: Float) {
        letGo(); glide = null
        turn(-sidewaysDegrees(dx), dy * degreesPerPx())
    }

    /** The finger let go moving at (vx, vy) pixels per second. */
    fun fling(vx: Float, vy: Float) {
        flingAz = -sidewaysDegrees(vx)
        flingAlt = vy * degreesPerPx()
    }

    private fun turn(dAz: Double, dAlt: Double) {
        azimuth = (azimuth + dAz + 360) % 360
        altitude = (altitude + dAlt).coerceIn(-89.9, 89.9)
    }

    /** Zoom speed in ln(fov) per second while and after pinching, and the point it zooms about. */
    private class Pinch { var speed = 0.0; var x = 0f; var y = 0f; var lastNanos = 0L }

    /** Pinching by [factor] (over 1 zooms in) with the fingers around ([x], [y]) pixels. */
    fun pinch(factor: Float, x: Float, y: Float) {
        zoom = null
        flight = null
        // Track how fast the fingers are zooming, for momentum when they let go.
        val now = System.nanoTime()
        val gap = (now - pinch.lastNanos) / 1e9
        if (gap in 0.004..0.1) pinch.speed = pinch.speed * 0.6 + 0.4 * (ln(factor.toDouble()) / gap)
        else if (gap > 0.1) pinch.speed = 0.0
        pinch.lastNanos = now; pinch.x = x; pinch.y = y
        zoomAbout(factor.toDouble(), x, y)
    }

    /** The fingers let go: keep zooming for a moment, slowing down. */
    fun endPinch() {
        val stopped = (System.nanoTime() - pinch.lastNanos) / 1e9 > 0.08 || abs(pinch.speed) < 0.6
        pinch.speed = if (stopped) 0.0 else pinch.speed.coerceIn(-6.0, 6.0)
    }

    /**
     * Zooms so that what's at ([x], [y]) stays there, unless the view is aimed at something (by
     * pointing or following), in which case it stays centred.
     */
    private fun zoomAbout(factor: Double, x: Float, y: Float) {
        val before = fov
        fov = clampFov(fov / factor)
        val p = projector
        if (p == null || pointing || following || glide != null || fov == before) return
        aimSoThat(p.horizonAt(x.toDouble(), y.toDouble()), isAtX = x - p.width / 2.0, andY = p.height / 2.0 - y, p)
    }

    /**
     * Aims so [direction] appears ([isAtX], [andY]) pixels right of and above the screen's centre at
     * the current zoom, with the horizon still level.
     */
    private fun aimSoThat(direction: Vec3, isAtX: Double, andY: Double, p: Projector) {
        val fromCentre = hypot(isAtX, andY)
        if (fromCentre < 2) return
        // The direction as the camera should see it: how far right, up and forward.
        val angle = angleAt(fromCentre, p)
        val right = sin(angle) * isAtX / fromCentre
        val up = sin(angle) * andY / fromCentre
        val forward = cos(angle)
        // Tilting by an altitude mixes up and forward: direction.z = up cos(alt) + forward sin(alt).
        val sine = direction.z / hypot(up, forward)
        if (abs(sine) > 1) return
        val lean = atan2(up, forward)
        // Two altitudes do that (one of them over the top): take the one nearest to now.
        val alt = listOf(asin(sine) - lean, PI - asin(sine) - lean).minBy { abs(it - altitude * DEG) }
            .coerceIn(-89.9 * DEG, 89.9 * DEG)   // no going over the top: near the zenith, get as close as that allows
        val aside = atan2(right, forward * cos(alt) - up * sin(alt))
        azimuth = (Camera.azAlt(direction).first - aside * RAD + 360) % 360
        altitude = alt * RAD
    }

    /** Angle from the centre of the screen (radians) of something [px] pixels away from it at the current zoom. */
    private fun angleAt(px: Double, p: Projector): Double = 2 * atan(px * 2 * tan(fov * DEG / 4) / p.short)

    // ---- Animated moves ----

    private class Zoom(val from: Double, val to: Double) { var t = 0.0 }

    /** Smoothly zooms to [degrees]. */
    fun zoomTo(degrees: Double) { zoom = Zoom(fov, clampFov(degrees)) }

    /** Glides back to the default zoom. If it was flying to or following something, it follows it. */
    fun resetZoom() {
        pinch.speed = 0.0
        glide = null
        if (flight != null) { flight = null; following = true }
        zoomTo(defaultFov)
    }

    /** A short turn towards a fixed point while zooming in on it. */
    private class Glide(
        val fromAz: Double, val fromAlt: Double, val toAz: Double, val toAlt: Double, val fromFov: Double, val toFov: Double,
    ) { var t = 0.0 }

    /** Turns to a point on the sky and zooms in [factor] times. */
    fun zoomInOn(direction: Vec3, factor: Double) {
        letGo()
        val (az, alt) = Camera.azAlt(direction)
        glide = Glide(azimuth, altitude, az, alt, fov, clampFov(fov / factor))
    }

    /**
     * A flight to a target: pull back (if it's far off) while turning to it, then dive in towards
     * it, fast at first and braking at the end, overshooting a touch and settling. The stars
     * stream past during the dive (see [warp]). The target is re-aimed every frame, so it lands
     * exactly even if it moves or time is running fast.
     */
    private class Flight(
        val fromAz: Double, val fromAlt: Double, val fromFov: Double, val cruiseFov: Double, val toFov: Double,
        val turnTime: Double, val diveTime: Double, val onArrival: () -> Unit,
    ) {
        var t = 0.0
        private val divesIn = toFov < cruiseFov
        val settleTime = if (divesIn) 0.4 else 0.0
        /** Where the dive aims: a little past the target zoom, for the settle. */
        val diveFov = if (divesIn) toFov * 0.9 else toFov
    }

    /** Flies to [to], zooming to [toFov], and follows it from then on. */
    fun flyTo(to: Target, toFov: Double, onArrival: () -> Unit = {}) {
        val direction = to() ?: return
        // (If it's being followed already, it still is: a pinch part way keeps it centred.)
        hold(); glide = null; zoom = null
        target = to
        val distance = angleBetween(
            Camera.forward(view), withOffset(direction).let { (az, alt) -> Camera.forward(Camera.lookAt(az, alt)) },
        ) * RAD
        // Far off screen: pull back while turning, so you see where you're going.
        val offScreen = distance > fov * 0.45
        val cruise = if (offScreen) max(fov, min(100.0, distance * 1.2 + 25.0)) else fov
        val turn = if (offScreen) 0.4 + 0.5 * (distance / 180.0) + (if (cruise > fov * 1.5) 0.15 else 0.0) else 0.2
        val depth = ln(cruise / toFov)
        val dive = if (depth > 0) (0.35 + 0.14 * depth).coerceIn(0.35, 1.5) else 0.45
        flight = Flight(azimuth, altitude, fov, cruise, clampFov(toFov), turn, dive, onArrival)
    }

    /**
     * Azimuth and altitude to look at so [direction] appears [offsetNow] pixels above the centre
     * of the screen. With a level horizon, that's the same azimuth and a slightly lower altitude.
     */
    private fun withOffset(direction: Vec3): Pair<Double, Double> {
        val (az, alt) = Camera.azAlt(direction)
        val p = projector ?: return az to alt
        return az to (alt - angleAt(offsetNow, p) * RAD).coerceIn(-89.9, 89.9)
    }

    // ---- Every frame ----

    /** Moves everything on by [dt] seconds. [sensor] is the phone's own view while pointing. */
    fun advance(dt: Double, sensor: Mat3?) {
        warp = 0.0
        if (!pointing) advancePinch(dt)
        zoom?.let {
            it.t = min(it.t + dt / 0.5, 1.0)
            fov = lerpLog(it.from, it.to, ease(it.t))
            if (it.t >= 1.0) zoom = null
        }
        if (pointing) {
            if (sensor != null) { view = sensor; azimuth = Camera.azimuth(sensor); altitude = Camera.altitude(sensor) }
        } else {
            offsetNow += (centreOffsetPx - offsetNow) * (1 - exp(-dt * 8))
            glide?.let { advanceGlide(it, dt) }
            flight?.let { advanceFlight(it, dt) }
            if (following && flight == null) {
                val direction = target?.invoke()
                if (direction == null) following = false
                else withOffset(direction).let { (az, alt) -> azimuth = az; altitude = alt }
            }
            advanceFling(dt)
            view = Camera.lookAt(azimuth, altitude)
        }
        blend?.let {
            it.t = min(it.t + dt / 0.45, 1.0)
            view = it.towards(view)
            if (it.t >= 1.0) blend = null
        }
        zoomedAway = abs(ln(fov / defaultFov)) > 0.12
    }

    private fun advancePinch(dt: Double) {
        if (pinch.speed == 0.0) return
        zoomAbout(exp(pinch.speed * dt), pinch.x, pinch.y)
        pinch.speed *= exp(-dt * 5.5)
        if (fov <= MIN_FOV || fov >= MAX_FOV || abs(pinch.speed) < 0.05) pinch.speed = 0.0
    }

    private fun advanceFling(dt: Double) {
        if (flingAz == 0.0 && flingAlt == 0.0) return
        turn(flingAz * dt, flingAlt * dt)
        val decay = exp(-dt * 3.2)
        flingAz *= decay; flingAlt *= decay
        if (abs(flingAz) < 0.05 && abs(flingAlt) < 0.05) { flingAz = 0.0; flingAlt = 0.0 }
    }

    private fun advanceGlide(g: Glide, dt: Double) {
        g.t = min(g.t + dt / 0.5, 1.0)
        val e = ease(g.t)
        fov = lerpLog(g.fromFov, g.toFov, e)
        turnFrom(g.fromAz, g.fromAlt, g.toAz, g.toAlt, e)
        if (g.t >= 1.0) glide = null
    }

    private fun advanceFlight(f: Flight, dt: Double) {
        f.t += dt
        // Zoom first: where the target should sit on screen depends on the zoom.
        val sinceTurn = f.t - f.turnTime
        val sinceDive = sinceTurn - f.diveTime
        fov = clampFov(when {
            sinceTurn < 0 -> lerpLog(f.fromFov, f.cruiseFov, ease(f.t / f.turnTime))
            sinceDive < 0 -> {
                val u = sinceTurn / f.diveTime
                val depth = ln(f.cruiseFov / f.diveFov)
                // Stars stream past in proportion to how fast we're diving in.
                if (depth > 0) warp = (diveSpeed(u) * depth / f.diveTime / 10.0).coerceIn(0.0, 1.0)
                lerpLog(f.cruiseFov, f.diveFov, dive(u))
            }
            else -> lerpLog(f.diveFov, f.toFov, 1 - (1 - (sinceDive / max(f.settleTime, 1e-6)).coerceAtMost(1.0)).pow(3))
        })
        val direction = target?.invoke()
        if (direction == null) { flight = null; return }
        // Turned just after the dive starts, so the dive is straight at the target.
        val (az, alt) = withOffset(direction)
        turnFrom(f.fromAz, f.fromAlt, az, alt, ease((f.t / (f.turnTime + f.diveTime * 0.2)).coerceAtMost(1.0)))
        if (sinceDive >= f.settleTime) {
            flight = null
            fov = f.toFov
            following = true
            f.onArrival()
        }
    }

    private fun turnFrom(fromAz: Double, fromAlt: Double, toAz: Double, toAlt: Double, e: Double) {
        azimuth = (fromAz + norm180(toAz - fromAz) * e + 360) % 360
        altitude = fromAlt + (toAlt - fromAlt) * e
    }

    /** A short blend away from the view [from], so switching to or from pointing doesn't jump. */
    private class Blend(val from: Mat3) {
        var t = 0.0
        fun towards(to: Mat3): Mat3 {
            val e = ease(t)
            val f = (Camera.forward(from) * (1 - e) + Camera.forward(to) * e).normalized()
            val r = (f cross (Camera.up(from) * (1 - e) + Camera.up(to) * e)).normalized()
            return Mat3.rows(r, r cross f, -f)
        }
    }

    companion object {
        /** Deep enough for Jupiter, Saturn or Mars to fill several screens and show the large maps' detail. */
        const val MIN_FOV = 0.002
        const val MAX_FOV = 150.0
        private fun clampFov(x: Double) = x.coerceIn(MIN_FOV, MAX_FOV)

        /** Zooming feels even when it's even in ratio, not in degrees. */
        private fun lerpLog(from: Double, to: Double, e: Double) = exp(ln(from) + (ln(to) - ln(from)) * e)

        /** Slow, fast, slow. */
        private fun ease(t: Double) = if (t < 0.5) 4 * t * t * t else 1 - (-2 * t + 2).pow(3) / 2

        // The dive: speeds up (cubic) for the first 40%, then brakes (cubic) into the target. The
        // two halves meet at the same speed, so there's no jolt; top speed is 3x the average.
        private const val PEAK = 0.4
        private fun dive(u: Double) =
            if (u < PEAK) PEAK * (u / PEAK).pow(3) else PEAK + (1 - PEAK) * (1 - (1 - (u - PEAK) / (1 - PEAK)).pow(3))
        private fun diveSpeed(u: Double) = if (u < PEAK) 3 * (u / PEAK).pow(2) else 3 * (1 - (u - PEAK) / (1 - PEAK)).pow(2)
    }
}

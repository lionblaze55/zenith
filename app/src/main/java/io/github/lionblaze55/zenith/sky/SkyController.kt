/*
 * The state behind the sky screen: where you're looking, what time the sky shows, what's
 * selected, and the gestures and animations that change them. The screen asks it for a
 * FrameInput once per display frame and hands that to the GL view.
 *
 * Two ways to look around:
 *   pointing  the phone's sensors aim the view (hold it up to the sky)
 *   manual    drag to look around, pinch to zoom; flings coast to a stop
 */
package io.github.lionblaze55.zenith.sky

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.lionblaze55.zenith.astro.Body
import io.github.lionblaze55.zenith.astro.BodyState
import io.github.lionblaze55.zenith.astro.DEG
import io.github.lionblaze55.zenith.astro.Ephemeris
import io.github.lionblaze55.zenith.astro.Frames
import io.github.lionblaze55.zenith.astro.Mat3
import io.github.lionblaze55.zenith.astro.Observer
import io.github.lionblaze55.zenith.astro.RAD
import io.github.lionblaze55.zenith.astro.Time
import io.github.lionblaze55.zenith.astro.Vec3
import io.github.lionblaze55.zenith.astro.angleBetween
import io.github.lionblaze55.zenith.astro.norm180
import io.github.lionblaze55.zenith.data.Place
import io.github.lionblaze55.zenith.data.SettingsStore
import io.github.lionblaze55.zenith.data.SkyCatalog
import io.github.lionblaze55.zenith.objects.Describer
import io.github.lionblaze55.zenith.objects.ObjectInfo
import io.github.lionblaze55.zenith.objects.SkyObjects
import io.github.lionblaze55.zenith.render.Camera
import io.github.lionblaze55.zenith.render.FrameInput
import io.github.lionblaze55.zenith.render.FrameOutput
import io.github.lionblaze55.zenith.render.SkyObject
import io.github.lionblaze55.zenith.render.SkyRenderer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/** Low-rate facts about the view, for the overlay (updated a few times a second). */
data class Readout(
    val heading: Double = 0.0,
    val altitude: Double = 0.0,
    val fov: Double = 75.0,
    /** What's near the middle of the screen while pointing, and its kind. */
    val centre: SkyObject? = null,
    val centreName: String = "",
    val centreKind: String = "",
    val epochMs: Long = System.currentTimeMillis(),
    val sunAlt: Double = 0.0,
    /** While pointing: the phone says its compass needs calibrating. */
    val compassOff: Boolean = false,
)

class SkyController(
    val catalog: SkyCatalog,
    private val settings: SettingsStore,
    private val orientation: Orientation,
    private val scope: CoroutineScope,
    /**
     * The zoom Zenith opens at and Reset returns to: the back camera's field of view, so the sky
     * lines up with the real one at a natural size. Pinch out for the whole-sky fisheye view.
     */
    val defaultFov: Double = CameraFov.FALLBACK,
) {
    val objects = SkyObjects(catalog)
    val describer = Describer(objects)

    // ---- State the UI reads -----------------------------------------------------------------

    var pointing by mutableStateOf(false)
        private set
    var selection by mutableStateOf<SkyObject?>(null)
        private set
    /** True while the view keeps the selection centred as the sky turns (and through time travel). */
    var following by mutableStateOf(false)
        private set
    /**
     * How far above the screen's centre (pixels) a followed object sits, so it's in the middle of
     * the sky that the object card leaves visible. Set by the screen.
     */
    var focusOffsetPx = 0f
    private var focusNow = 0.0
    var info by mutableStateOf<ObjectInfo?>(null)
        private set
    var place by mutableStateOf(Place(0.0, 0.0, ""))
    var readout by mutableStateOf(Readout())
        private set
    /** Time-lapse speed: 1 = real time, 0 = stopped. */
    var timeRate by mutableStateOf(1.0)
        private set
    /** Bumped whenever the sky's time is changed by hand, so time-dependent panels refresh. */
    var timeVersion by mutableStateOf(0)
        private set

    @Volatile var lastFrame: FrameOutput? = null

    // ---- View -----------------------------------------------------------------------------

    private var az = 180.0
    private var alt = 35.0
    var fov = defaultFov
        private set
    private var vAz = 0.0     // fling velocity, degrees per second
    private var vAlt = 0.0
    private var lastNanos = 0L
    private var goto: Goto? = null
    private var zoomAnim: Pair<Double, Double>? = null   // from, to
    private var zoomT = 1.0
    private var view: Mat3 = Camera.lookAt(az, alt)
    private var readoutAt = 0L
    private val startNanos = System.nanoTime()

    /**
     * An animated turn to [target] (or to a fixed az/alt if it's null). The target's position is
     * looked up every frame, so a moving object (or time running fast) is still met exactly.
     */
    private class Goto(val fromAz: Double, val fromAlt: Double, val toAz: Double, val toAlt: Double,
                       val fromFov: Double, val toFov: Double, var t: Double = 0.0, val duration: Double,
                       val target: SkyObject? = null, val thenFollow: Boolean = false)

    /**
     * A flight to an object: pull back (if it's far off) while turning to it, then dive in
     * towards it, fast at first and braking at the end, overshooting a touch and settling.
     * The stars stream past during the dive (see [warp]). The target is re-aimed every frame,
     * so it lands exactly even if it moves or time is running fast.
     */
    private class Flight(
        val target: SkyObject, val fromAz: Double, val fromAlt: Double, val fromFov: Double,
        val cruiseFov: Double, val toFov: Double, val turnTime: Double, val diveTime: Double,
    ) {
        var t = 0.0
        val settleTime = if (toFov < cruiseFov) 0.4 else 0.0
        val total get() = turnTime + diveTime + settleTime
        /** Where the dive aims: a little past the target zoom, for the settle. */
        val diveFov = if (toFov < cruiseFov) toFov * 0.9 else toFov
    }
    private var flight: Flight? = null

    /** How fast the stars stream past (0..1), during a dive. */
    private var warp = 0.0

    /** When the selection ring started locking on (seconds of animation time). */
    private var lockStart = -10.0

    // Pinch momentum: zoom speed in ln(fov) per second, and the point it zooms about.
    private var vZoom = 0.0
    private var zoomFocus = Float.NaN to Float.NaN
    private var lastPinchNanos = 0L

    /** A short blend from one view to another, so switching to or from pointing doesn't jump. */
    private var blendFrom: Mat3? = null
    private var blendT = 1.0

    // ---- Time ------------------------------------------------------------------------------

    /** The real time. Screenshot tests replace it with a fixed moment. */
    var clock: () -> Long = { System.currentTimeMillis() }
        set(value) { field = value; goLive() }

    fun now(): Long = clock()

    private var anchorReal = System.currentTimeMillis()
    private var anchorSky = anchorReal

    fun skyTime(): Long = anchorSky + ((now() - anchorReal) * timeRate).toLong()

    /** True when the sky shows the present moment. */
    val isLive: Boolean get() = timeRate == 1.0 && abs(skyTime() - now()) < 60_000

    fun setSkyTime(ms: Long) {
        anchorSky = ms; anchorReal = now()
        timeVersion++
    }

    fun shiftTime(deltaMs: Long) = setSkyTime(skyTime() + deltaMs)

    fun setRate(rate: Double) {
        val current = skyTime()
        timeRate = rate
        anchorSky = current; anchorReal = now()
        timeVersion++
    }

    fun goLive() {
        timeRate = 1.0
        anchorReal = now(); anchorSky = anchorReal
        timeVersion++
    }

    // ---- Modes -----------------------------------------------------------------------------

    val canPoint get() = orientation.available

    /** While pointing: dragging turns the sky to line it up with the real one, instead of leaving pointing. */
    var aligning by mutableStateOf(false)
        private set
    /** True if the heading has been corrected by hand. */
    var aligned by mutableStateOf(false)
        private set

    fun startAligning() { if (pointing) aligning = true }
    fun stopAligning() { aligning = false }
    fun resetAlignment() { orientation.headingOffset = 0.0; aligned = false }

    fun switchPointing(on: Boolean) {
        if (on == pointing) return
        if (on && !orientation.available) return
        pointing = on
        aligning = false
        blendFrom = view; blendT = 0.0
        if (on) following = false
        if (on) { orientation.start(); goto = null; flight = null; vAz = 0.0; vAlt = 0.0; vZoom = 0.0 } else orientation.stop()
        // Pointing from a wide view: come back to the natural zoom, so the sky lines up.
        if (on && fov > defaultFov * 1.2) zoomTo(defaultFov)
    }

    fun onPause() = orientation.stop()
    fun onResume() { if (pointing) orientation.start() }

    fun observer() = Observer(place.lat, place.lon)

    fun setLocation(p: Place) {
        place = p
        orientation.setLocation(p.lat, p.lon)
        refreshInfo()
    }

    // ---- Gestures --------------------------------------------------------------------------

    private fun pxPerRadian() = lastFrame?.projector?.pxPerRadian ?: 600.0

    /** Finger moved by (dx, dy) pixels: the sky follows it. */
    fun drag(dx: Float, dy: Float) {
        if (pointing && aligning) {
            // Sideways only: gravity already gets the height right, it's the compass that's off.
            val turn = dx * RAD / pxPerRadian() / max(cos(alt * DEG), 0.25)
            orientation.headingOffset = norm180(orientation.headingOffset - turn)
            aligned = true
            return
        }
        if (pointing) switchPointing(false)
        goto = null
        flight = null
        following = false
        val k = RAD / pxPerRadian()
        az = (az - dx * k / max(cos(alt * DEG), 0.25) + 360) % 360
        alt = (alt + dy * k).coerceIn(-89.9, 89.9)
    }

    /** Finger let go moving at (vx, vy) pixels per second. */
    fun fling(vx: Float, vy: Float) {
        if (pointing) return
        val k = RAD / pxPerRadian()
        vAz = -vx * k / max(cos(alt * DEG), 0.25)
        vAlt = vy * k
    }

    fun stopMotion() { vAz = 0.0; vAlt = 0.0; vZoom = 0.0 }

    /** Points the view at an azimuth and altitude (degrees) with a field of view. */
    fun lookAt(azDeg: Double, altDeg: Double, fovDeg: Double) {
        az = azDeg; alt = altDeg; fov = fovDeg.coerceIn(MIN_FOV, MAX_FOV)
        goto = null; flight = null; vAz = 0.0; vAlt = 0.0; vZoom = 0.0
        view = Camera.lookAt(az, alt)
    }

    /**
     * Pinch: [factor] > 1 zooms in. Zooms about the fingers at ([fx], [fy]) pixels, so what's under
     * them stays put, unless the view is following something (then it stays centred on that).
     */
    fun zoomBy(factor: Float, fx: Float = Float.NaN, fy: Float = Float.NaN) {
        zoomAnim = null
        flight = null
        // Track how fast the fingers are zooming, for momentum when they let go.
        val now = System.nanoTime()
        val gap = (now - lastPinchNanos) / 1e9
        if (gap in 0.004..0.1) vZoom = vZoom * 0.6 + 0.4 * (ln(factor.toDouble()) / gap)
        else if (gap > 0.1) vZoom = 0.0
        lastPinchNanos = now
        zoomFocus = fx to fy
        zoomAbout(factor.toDouble(), fx, fy)
    }

    /** The fingers let go: keep zooming for a moment, slowing down. */
    fun endPinch() {
        if ((System.nanoTime() - lastPinchNanos) / 1e9 > 0.08 || abs(vZoom) < 0.6) vZoom = 0.0
        vZoom = vZoom.coerceIn(-6.0, 6.0)
    }

    private fun zoomAbout(factor: Double, fx: Float, fy: Float) {
        val old = fov
        fov = (fov / factor).coerceIn(MIN_FOV, MAX_FOV)
        val p = lastFrame?.projector
        if (p == null || pointing || following || fx.isNaN() || goto != null) return
        // Direction under the fingers, and how far from the centre it should be at the new zoom.
        val d = p.horizonAt(fx.toDouble(), fy.toDouble())
        val r = kotlin.math.hypot(fx - p.width / 2.0, fy - p.height / 2.0)
        if (r < 2) return
        val newScale = 1.0 / (2.0 * kotlin.math.tan(Math.toRadians(fov) / 4))
        val alpha = 2 * kotlin.math.atan(r / (2 * newScale * p.short / 2))
        val f = Camera.forward(view)
        val u = (f - d * (d dot f))
        if (u.length() < 1e-9 || old == fov) return
        val nf = d * kotlin.math.cos(alpha) + u.normalized() * kotlin.math.sin(alpha)
        val (naz, nalt) = Camera.azAlt(nf)
        az = naz; alt = nalt.coerceIn(-89.9, 89.9)
    }

    /** True when the zoom is noticeably away from [defaultFov] (the Reset button shows). */
    val zoomedAway: Boolean get() = abs(ln(fov / defaultFov)) > 0.12

    /** Glides back to the default zoom. The view keeps following whatever it was following. */
    fun resetZoom() {
        vZoom = 0.0
        goto = null
        // Reset during a flight: stop zooming in, but still end up following the object.
        flight?.let { if (selection == it.target) following = true }
        flight = null
        zoomTo(defaultFov)
    }

    /** Smoothly zooms to [target] degrees. */
    fun zoomTo(target: Double) {
        zoomAnim = fov to target.coerceIn(MIN_FOV, MAX_FOV)
        zoomT = 0.0
    }

    private fun pick(f: FrameOutput, x: Float, y: Float, density: Float) = settings.value.layers.let {
        objects.pick(f, x.toDouble(), y.toDouble(), density, it.deepSky, it.planets)
    }

    /** True when zoomed so far into the selected star that the rest of the sky has faded. */
    private val inStarCloseUp get() = selection is SkyObject.Star && !pointing && fov < 0.4

    /** Closes the object card. From deep inside a star, also zooms back out to the sky. */
    fun close() {
        if (inStarCloseUp) resetZoom()
        select(null)
    }

    /** Selects whatever is under a tap at (x, y) pixels, or clears the selection. */
    fun tap(x: Float, y: Float, density: Float) {
        val f = lastFrame ?: return
        // Right up close to a star, there's nothing else to tap: keep it.
        if (inStarCloseUp && following) return
        val hit = pick(f, x, y, density)
        // Tapping the selected thing again keeps it (it may be the first half of a double tap).
        if (hit != selection) select(hit)
    }

    /**
     * Double tap: on an object, follow it and zoom in on it; on empty sky, zoom in there.
     */
    fun doubleTap(x: Float, y: Float, density: Float) {
        val f = lastFrame ?: return
        val hit = if (inStarCloseUp && following) selection else pick(f, x, y, density)
        if (hit != null && hit !is SkyObject.ConstellationObj) {
            if (selection != hit) select(hit)
            follow(hit, zoom = true)
        } else {
            following = false
            val h = f.projector.horizonAt(x.toDouble(), y.toDouble())
            val (taz, talt) = Camera.azAlt(h)
            goto = Goto(az, alt, taz, talt, fov, (fov / 2.5).coerceAtLeast(MIN_FOV), duration = 0.5)
        }
    }

    fun select(obj: SkyObject?) {
        if (obj != selection) { following = false; flight = null; if (obj != null) lockStart = animNow() }
        selection = obj
        info = null
        refreshInfo()
    }

    /** Stops following (the selection stays). */
    fun unfollow() { following = false }

    /**
     * Turns to [obj] and keeps it centred from then on. With [zoom], also zooms to frame it:
     * a planet or the Moon fills part of the screen, a constellation fits, a star or deep-sky
     * object gets a close view. While pointing, this just selects it and the arrow shows the way.
     */
    fun follow(obj: SkyObject, zoom: Boolean, fromAfar: Boolean = false) {
        if (selection != obj) select(obj)
        if (pointing) return
        zoomAnim = null
        val bodies = lastFrame?.bodies ?: Ephemeris.all(Time.jdUt(skyTime()), observer())
        val dir = objects.directionOf(obj, bodies) ?: return
        val (taz, talt) = aimFor(apparent(dir))
        val toFov = if (zoom) frameFov(obj, bodies) else when (obj) {
            is SkyObject.ConstellationObj -> frameFov(obj, bodies)
            // Coming from somewhere else in the sky (Search, Tonight): don't arrive at the deep
            // zoom left over from the last thing you looked at.
            else -> if (fov > 100 || (fromAfar && fov < 20)) defaultFov else fov
        }
        val dist = angleBetween(Camera.forward(view), Camera.forward(Camera.lookAt(taz, talt))) * RAD
        // Far off screen: pull back while turning, so you see where you're going.
        val offScreen = dist > fov * 0.45
        val cruise = if (offScreen) max(fov, min(100.0, dist * 1.2 + 25.0)) else fov
        val turn = if (offScreen) 0.4 + 0.5 * (dist / 180.0) + if (cruise > fov * 1.5) 0.15 else 0.0 else 0.2
        val ratio = ln(cruise / toFov)
        val dive = if (ratio > 0) (0.35 + 0.14 * ratio).coerceIn(0.35, 1.5) else 0.45
        goto = null
        flight = Flight(obj, az, alt, fov, cruise, toFov.coerceIn(MIN_FOV, MAX_FOV), turn, dive)
        vAz = 0.0; vAlt = 0.0; vZoom = 0.0
    }

    /** A field of view that frames [obj] nicely. */
    private fun frameFov(obj: SkyObject, bodies: List<BodyState>): Double = when (obj) {
        // The whole thing in view with room around it; pinch further to go closer.
        is SkyObject.Planet -> bodies.firstOrNull { it.body == obj.body }?.let { SkyRenderer.bodyFrameFov(it).coerceIn(MIN_FOV, 30.0) } ?: 1.0
        is SkyObject.DeepSkyObj -> (catalog.deepSky[obj.index].sizeArcmin / 60 * 3.2).coerceIn(0.4, 30.0)
        is SkyObject.Star -> objects.starPhysics(obj.index).radius.let { SkyRenderer.starFrameFov(it, SkyRenderer.starFrameFraction(it)) }.coerceIn(MIN_FOV, 2.5)
        is SkyObject.ConstellationObj -> {
            val c = catalog.constellation(obj.abbr)
            var maxAng = 5.0
            if (c != null) for (chain in c.lines) for (i in 0 until chain.size / 3) {
                val v = Vec3(chain[i * 3].toDouble(), chain[i * 3 + 1].toDouble(), chain[i * 3 + 2].toDouble())
                maxAng = maxOf(maxAng, angleBetween(v, c.label) * RAD)
            }
            (maxAng * 2.6).coerceIn(18.0, 120.0)
        }
    }

    /**
     * Where to aim the camera so a horizon-frame direction [h] appears [focusOffsetPx] above the
     * centre of the screen. With a level horizon, that's the same azimuth and a slightly lower
     * altitude.
     */
    private fun aimFor(h: Vec3, offsetPx: Double = focusNow): Pair<Double, Double> {
        val (taz, talt) = Camera.azAlt(h)
        val p = lastFrame?.projector
        if (p == null || offsetPx == 0.0) return taz to talt
        val scale = 1.0 / (2.0 * kotlin.math.tan(Math.toRadians(fov) / 4))
        val theta = 2 * kotlin.math.atan(offsetPx / (2 * scale * p.short / 2)) * RAD
        return taz to (talt - theta).coerceIn(-89.9, 89.9)
    }

    /** Selects [obj] and turns the view to it, then follows it (while pointing, an arrow shows the way). */
    fun findAndShow(obj: SkyObject) = follow(obj, zoom = false, fromAfar = true)

    /** Leaves pointing mode and flies to the selection. */
    fun flyToSelection() {
        val obj = selection ?: return
        switchPointing(false)
        follow(obj, zoom = false)
    }

    /** Moves the sky to [epochMs] and turns to the selection, to see it rise, set or at its highest. */
    fun showSelectionAt(epochMs: Long) {
        if (timeRate != 1.0) setRate(1.0)
        setSkyTime(epochMs)
        refreshInfo()
        selection?.let { follow(it, zoom = false) }
    }

    /**
     * While pointing: how to turn the phone to reach the selection, like "Turn left 40° and tilt
     * up 10°". Null when it's already in view (or there's nothing to find).
     */
    fun guidance(): String? {
        val obj = selection ?: return null
        val h = horizonOf(obj) ?: return null
        if (angleBetween(Camera.forward(view), h) * RAD < fov * 0.3) return null
        val (taz, talt) = Camera.azAlt(h)
        val dAz = norm180(taz - az); val dAlt = talt - alt
        fun round5(x: Double) = (Math.round(abs(x) / 5) * 5).toInt()
        val turn = round5(dAz).takeIf { it > 0 }?.let { "turn ${if (dAz < 0) "left" else "right"} $it°" }
        val tilt = round5(dAlt).takeIf { it > 0 }?.let { "tilt ${if (dAlt < 0) "down" else "up"} $it°" }
        return listOfNotNull(turn, tilt).joinToString(" and ").replaceFirstChar { it.uppercase() }.ifEmpty { null }
    }

    /** Zooms in on the selection and follows it. */
    fun zoomOnSelection() { selection?.let { follow(it, zoom = true) } }

    // ---- Per frame -------------------------------------------------------------------------

    /** Advances motion and builds this frame's input. Call once per display frame. */
    fun frame(nanos: Long): FrameInput {
        val dt = if (lastNanos == 0L) 0.0 else ((nanos - lastNanos) / 1e9).coerceIn(0.0, 0.1)
        lastNanos = nanos

        warp = 0.0
        if (abs(vZoom) > 0.02 && !pointing) {
            zoomAbout(exp(vZoom * dt), zoomFocus.first, zoomFocus.second)
            vZoom *= exp(-dt * 5.5)
            if (fov <= MIN_FOV || fov >= MAX_FOV || abs(vZoom) < 0.05) vZoom = 0.0
        }
        zoomAnim?.let { (from, to) ->
            zoomT = (zoomT + dt / 0.5).coerceAtMost(1.0)
            fov = exp(ln(from) + (ln(to) - ln(from)) * ease(zoomT))
            if (zoomT >= 1.0) zoomAnim = null
        }

        if (pointing) {
            orientation.view()?.let { v ->
                view = v
                az = Camera.azimuth(v); alt = Camera.altitude(v)
            }
        } else {
            // Ease the card offset so the followed object glides when the card grows or shrinks.
            focusNow += (focusOffsetPx - focusNow) * (1 - exp(-dt * 8))
            goto?.let { g ->
                g.t = (g.t + dt / g.duration).coerceAtMost(1.0)
                val e = ease(g.t)
                // A moving target is re-aimed every frame.
                val (toAz, toAlt) = g.target?.let { targetAim(it) } ?: (g.toAz to g.toAlt)
                fov = exp(ln(g.fromFov) + (ln(g.toFov) - ln(g.fromFov)) * e)
                az = (g.fromAz + norm180(toAz - g.fromAz) * e + 360) % 360
                alt = g.fromAlt + (toAlt - g.fromAlt) * e
                if (g.t >= 1.0) {
                    goto = null
                    if (g.thenFollow && selection == g.target) following = true
                }
            }
            flight?.let { f -> fly(f, dt) }
            if (following && goto == null && flight == null) {
                val sel = selection
                val aim = sel?.let { targetAim(it) }
                if (aim == null) following = false else { az = aim.first; alt = aim.second }
            }
            if (abs(vAz) > 0.01 || abs(vAlt) > 0.01) {
                az = (az + vAz * dt + 360) % 360
                alt = (alt + vAlt * dt).coerceIn(-89.9, 89.9)
                val decay = exp(-dt * 3.2)
                vAz *= decay; vAlt *= decay
                if (abs(vAz) < 0.05 && abs(vAlt) < 0.05) { vAz = 0.0; vAlt = 0.0 }
            }
            view = Camera.lookAt(az, alt)
        }
        // Blend away from the previous view after switching to or from pointing.
        blendFrom?.let { from ->
            blendT = (blendT + dt / 0.45).coerceAtMost(1.0)
            view = blendViews(from, view, ease(blendT))
            if (blendT >= 1.0) blendFrom = null
        }
        val s = settings.value
        if (nanos - readoutAt > 200_000_000L) { readoutAt = nanos; updateReadout() }
        return FrameInput(
            view = view, fovDeg = fov, epochMs = skyTime(), observer = observer(),
            layers = s.layers, look = s.look, selection = selection,
            animSeconds = (nanos - startNanos) / 1e9,
            warp = warp.toFloat(),
            lock = ((animNow() - lockStart) / 0.55).coerceIn(0.0, 1.0).toFloat(),
        )
    }

    private fun animNow() = (System.nanoTime() - startNanos) / 1e9

    /** One frame of a flight. */
    private fun fly(f: Flight, dt: Double) {
        f.t += dt
        // Zoom first: where the target should sit on screen depends on the zoom.
        val lnCruise = ln(f.cruiseFov)
        when {
            f.t < f.turnTime -> fov = exp(ln(f.fromFov) + (lnCruise - ln(f.fromFov)) * ease(f.t / f.turnTime))
            f.t < f.turnTime + f.diveTime -> {
                val u = (f.t - f.turnTime) / f.diveTime
                val span = ln(f.diveFov) - lnCruise
                fov = exp(lnCruise + span * dive(u))
                // Stars stream past in proportion to how fast we're diving in.
                if (span < 0) warp = (diveSpeed(u) * -span / f.diveTime / 10.0).coerceIn(0.0, 1.0)
            }
            else -> {
                val u = ((f.t - f.turnTime - f.diveTime) / max(f.settleTime, 1e-6)).coerceIn(0.0, 1.0)
                fov = exp(ln(f.diveFov) + (ln(f.toFov) - ln(f.diveFov)) * (1 - (1 - u).pow(3)))
            }
        }
        fov = fov.coerceIn(MIN_FOV, MAX_FOV)
        val aim = targetAim(f.target)
        if (aim == null) { flight = null; return }
        val (taz, talt) = aim
        // Direction: arrives just after the turn, so the dive is straight at the target.
        val d = ease((f.t / (f.turnTime + f.diveTime * 0.2)).coerceIn(0.0, 1.0))
        az = (f.fromAz + norm180(taz - f.fromAz) * d + 360) % 360
        alt = f.fromAlt + (talt - f.fromAlt) * d
        if (f.t >= f.total) {
            flight = null
            fov = f.toFov
            if (selection == f.target) { following = true; lockStart = animNow() }
        }
    }

    // The dive: speeds up (cubic) for the first 40%, then brakes (cubic) into the target. The
    // two halves meet with the same speed, so there's no jolt; top speed is 3x the average.
    private fun dive(u: Double): Double {
        val p = 0.4
        return if (u < p) p * (u / p).pow(3) else p + (1 - p) * (1 - (1 - (u - p) / (1 - p)).pow(3))
    }
    private fun diveSpeed(u: Double): Double {
        val p = 0.4
        return if (u < p) 3 * (u / p).pow(2) else 3 * (1 - (u - p) / (1 - p)).pow(2)
    }

    /** A view part way between [a] and [b]. */
    private fun blendViews(a: Mat3, b: Mat3, t: Double): Mat3 {
        val f = (Camera.forward(a) * (1 - t) + Camera.forward(b) * t).normalized()
        val u0 = Camera.up(a) * (1 - t) + Camera.up(b) * t
        val r = (f cross u0).normalized()
        val u = r cross f
        return Mat3.rows(r, u, -f)
    }

    /** Camera az/alt that puts [obj] where it should be on screen right now. */
    private fun targetAim(obj: SkyObject): Pair<Double, Double>? {
        val jd = Time.jdUt(skyTime())
        val bodies = if (obj is SkyObject.Planet) {
            // Planets move: use this moment's position (the last frame's is a frame old).
            listOf(Ephemeris.of(obj.body, jd, observer()))
        } else lastFrame?.bodies ?: emptyList()
        val dir = objects.directionOf(obj, bodies) ?: return null
        return aimFor(apparent(dir))
    }

    /** True while something is moving and the sky must be redrawn every frame. */
    val animating: Boolean
        get() = pointing || goto != null || flight != null || zoomAnim != null || abs(vAz) > 0 || abs(vAlt) > 0 || following ||
            vZoom != 0.0 || blendFrom != null ||
            timeRate != 1.0 || selection != null || settings.value.look.twinkle

    private fun ease(t: Double) = if (t < 0.5) 4 * t * t * t else 1 - Math.pow(-2 * t + 2, 3.0) / 2

    private var infoJob: Job? = null
    private var infoTime = 0L

    /** Recomputes the selected object's card (rise and set take a few milliseconds). */
    fun refreshInfo() {
        val obj = selection ?: return
        infoJob?.cancel()
        val t = skyTime()
        infoTime = t
        infoJob = scope.launch {
            val obs = observer()
            val result = withContext(Dispatchers.Default) {
                val bodies = Ephemeris.all(Time.jdUt(t), obs)
                runCatching { describer.describe(obj, t, obs, bodies) }.getOrNull()
            }
            if (selection == obj) info = result
        }
    }

    private fun updateReadout() {
        val f = lastFrame
        var centre: SkyObject? = null
        var name = ""
        var kind = ""
        if (pointing && f != null) {
            val (c, n, k) = centreObject(f)
            centre = c; name = n; kind = k
        }
        readout = Readout(az, alt, fov, centre, name, kind, skyTime(), f?.sunAlt ?: 0.0,
            compassOff = pointing && orientation.accuracy <= 1)
        // Keep the card's rise/set and altitude current while time runs on.
        if (selection != null && abs(skyTime() - infoTime) > (if (timeRate == 1.0) 60_000 else 5 * 60_000)) refreshInfo()
    }

    /** The most notable thing within a few degrees of the screen's centre. */
    private fun centreObject(f: FrameOutput): Triple<SkyObject?, String, String> {
        val p = f.projector
        val centre = p.j2000At(p.width / 2.0, p.height / 2.0)
        val radius = (fov * 0.06).coerceIn(0.3, 6.0) * DEG
        var best: BodyState? = null
        for (b in f.bodies) if (angleBetween(b.dir, centre) < radius + b.radiusDeg * DEG && b.magnitude < f.limitMag + 1) best = b
        if (best != null) return Triple(SkyObject.Planet(best.body), best.body.label, if (best.body == Body.MOON) "Moon" else if (best.body == Body.SUN) "Star" else "Planet")
        val named = catalog.namedStars
        for ((i, n) in named) {
            if (catalog.stars.mag[i] > minOf(f.limitMag, 4.5)) break
            if (angleBetween(catalog.stars.dir(i), centre) < radius) return Triple(SkyObject.Star(i), n, "Star")
        }
        val con = objects.constellationAt(centre) ?: return Triple(null, "", "")
        val c = catalog.constellation(con) ?: return Triple(null, "", "")
        return Triple(SkyObject.ConstellationObj(con), c.name, "Constellation")
    }

    /** Where a J2000 direction appears in the sky now (horizon frame, with refraction if it's on). */
    private fun apparent(dir: Vec3): Vec3 {
        val h = Frames.worldMatrix(Time.jdUt(skyTime()), place.lat, place.lon) * dir
        return if (settings.value.layers.refraction) Frames.refract(h) else h
    }

    /** Where an object is right now (horizon frame), for the arrow and the search list. */
    fun horizonOf(obj: SkyObject): Vec3? {
        val bodies = lastFrame?.bodies ?: Ephemeris.all(Time.jdUt(skyTime()), observer())
        val dir = objects.directionOf(obj, bodies) ?: return null
        return Frames.worldMatrix(Time.jdUt(skyTime()), place.lat, place.lon) * dir
    }

    companion object {
        // Deep enough for Jupiter, Saturn or Mars to fill several screens and show the large maps' detail.
        const val MIN_FOV = 0.002
        const val MAX_FOV = 150.0
    }
}

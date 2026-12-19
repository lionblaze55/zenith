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
)

class SkyController(
    val catalog: SkyCatalog,
    private val settings: SettingsStore,
    private val orientation: Orientation,
    private val scope: CoroutineScope,
) {
    val objects = SkyObjects(catalog)
    val describer = Describer(objects)

    // ---- State the UI reads -----------------------------------------------------------------

    var pointing by mutableStateOf(false)
        private set
    var selection by mutableStateOf<SkyObject?>(null)
        private set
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
    var fov = 75.0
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

    private class Goto(val fromAz: Double, val fromAlt: Double, val toAz: Double, val toAlt: Double,
                       val fromFov: Double, val toFov: Double, var t: Double = 0.0, val duration: Double)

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

    fun switchPointing(on: Boolean) {
        if (on == pointing) return
        if (on && !orientation.available) return
        pointing = on
        if (on) { orientation.start(); goto = null; vAz = 0.0; vAlt = 0.0 } else orientation.stop()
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
        if (pointing) switchPointing(false)
        goto = null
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

    fun stopMotion() { vAz = 0.0; vAlt = 0.0 }

    /** Points the view at an azimuth and altitude (degrees) with a field of view. */
    fun lookAt(azDeg: Double, altDeg: Double, fovDeg: Double) {
        az = azDeg; alt = altDeg; fov = fovDeg.coerceIn(MIN_FOV, MAX_FOV)
        goto = null; vAz = 0.0; vAlt = 0.0
        view = Camera.lookAt(az, alt)
    }

    /** Pinch: [factor] > 1 zooms in. */
    fun zoomBy(factor: Float) {
        zoomAnim = null
        fov = (fov / factor).coerceIn(MIN_FOV, MAX_FOV)
    }

    /** Smoothly zooms to [target] degrees. */
    fun zoomTo(target: Double) {
        zoomAnim = fov to target.coerceIn(MIN_FOV, MAX_FOV)
        zoomT = 0.0
    }

    /** Selects whatever is under a tap at (x, y) pixels, or clears the selection. */
    fun tap(x: Float, y: Float, density: Float) {
        val f = lastFrame ?: return
        val hit = objects.pick(f, x.toDouble(), y.toDouble(), density, settings.value.layers.deepSky)
        select(if (hit == selection) null else hit)
    }

    fun select(obj: SkyObject?) {
        selection = obj
        info = null
        refreshInfo()
    }

    /** Selects [obj] and turns the view to it (or, while pointing, shows the way with an arrow). */
    fun findAndShow(obj: SkyObject) {
        select(obj)
        if (pointing) return
        val bodies = lastFrame?.bodies ?: Ephemeris.all(Time.jdUt(skyTime()), observer())
        val dir = objects.directionOf(obj, bodies) ?: return
        val h = apparent(dir)
        val (taz, talt) = Camera.azAlt(h)
        val toFov = when (obj) {
            is SkyObject.ConstellationObj -> 70.0
            else -> if (fov > 100) 70.0 else fov
        }
        val dist = angleBetween(Camera.forward(view), h) * RAD
        goto = Goto(az, alt, taz, talt, fov, toFov, duration = (0.55 + dist / 180.0 * 0.6))
        vAz = 0.0; vAlt = 0.0
    }

    /** Fills the screen with a planet or the Moon, or zooms to a deep-sky object's size. */
    fun zoomOnSelection() {
        val obj = selection ?: return
        val target = when (obj) {
            is SkyObject.Planet -> {
                val b = lastFrame?.bodies?.firstOrNull { it.body == obj.body } ?: return
                (b.radiusDeg * 2 * 4).coerceAtLeast(MIN_FOV)
            }
            is SkyObject.DeepSkyObj -> (catalog.deepSky[obj.index].sizeArcmin / 60 * 4).coerceIn(0.5, 20.0)
            is SkyObject.Star -> 2.0
            is SkyObject.ConstellationObj -> 60.0
        }
        if (!pointing) {
            val bodies = lastFrame?.bodies ?: return
            val dir = objects.directionOf(obj, bodies) ?: return
            val (taz, talt) = Camera.azAlt(apparent(dir))
            goto = Goto(az, alt, taz, talt, fov, target, duration = 1.1)
        } else zoomTo(target)
    }

    // ---- Per frame -------------------------------------------------------------------------

    /** Advances motion and builds this frame's input. Call once per display frame. */
    fun frame(nanos: Long): FrameInput {
        val dt = if (lastNanos == 0L) 0.0 else ((nanos - lastNanos) / 1e9).coerceIn(0.0, 0.1)
        lastNanos = nanos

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
            goto?.let { g ->
                g.t = (g.t + dt / g.duration).coerceAtMost(1.0)
                val e = ease(g.t)
                az = (g.fromAz + norm180(g.toAz - g.fromAz) * e + 360) % 360
                alt = g.fromAlt + (g.toAlt - g.fromAlt) * e
                fov = exp(ln(g.fromFov) + (ln(g.toFov) - ln(g.fromFov)) * e)
                if (g.t >= 1.0) goto = null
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
        val s = settings.value
        if (nanos - readoutAt > 200_000_000L) { readoutAt = nanos; updateReadout() }
        return FrameInput(
            view = view, fovDeg = fov, epochMs = skyTime(), observer = observer(),
            layers = s.layers, look = s.look, selection = selection,
            animSeconds = (nanos - startNanos) / 1e9,
        )
    }

    /** True while something is moving and the sky must be redrawn every frame. */
    val animating: Boolean
        get() = pointing || goto != null || zoomAnim != null || abs(vAz) > 0 || abs(vAlt) > 0 ||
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
        readout = Readout(az, alt, fov, centre, name, kind, skyTime(), f?.sunAlt ?: 0.0)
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
        const val MIN_FOV = 0.01
        const val MAX_FOV = 150.0
    }
}

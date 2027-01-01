/*
 * The state behind the sky screen: what's selected, whether the phone's sensors aim the view, and
 * what gestures and buttons do. The screen asks it for a FrameInput once per display frame and
 * hands that to the GL view.
 *
 * Three parts of it are classes of their own: [SkyClock] (what time the sky shows), [SkyCamera]
 * (where you're looking, and all the motion) and [LessonPlayer] (a lesson that's running).
 *
 * Everything here runs on the UI thread, apart from [SkyController.lastFrame], which the GL thread
 * fills in. Properties made with mutableStateOf redraw whatever part of the screen reads them.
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
import io.github.lionblaze55.zenith.astro.Observer
import io.github.lionblaze55.zenith.astro.RAD
import io.github.lionblaze55.zenith.astro.Time
import io.github.lionblaze55.zenith.astro.Vec3
import io.github.lionblaze55.zenith.astro.angleBetween
import io.github.lionblaze55.zenith.astro.norm180
import io.github.lionblaze55.zenith.data.Place
import io.github.lionblaze55.zenith.data.SettingsStore
import io.github.lionblaze55.zenith.data.SkyCatalog
import io.github.lionblaze55.zenith.learn.Classroom
import io.github.lionblaze55.zenith.learn.WrittenLesson
import io.github.lionblaze55.zenith.objects.Describer
import io.github.lionblaze55.zenith.objects.ObjectInfo
import io.github.lionblaze55.zenith.objects.SkyObject
import io.github.lionblaze55.zenith.objects.SkyObjects
import io.github.lionblaze55.zenith.render.Camera
import io.github.lionblaze55.zenith.render.FrameInput
import io.github.lionblaze55.zenith.render.FrameOutput
import io.github.lionblaze55.zenith.render.Framing
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Facts about the view for the overlay, updated a few times a second. */
data class Readout(
    /** Azimuth and altitude of the middle of the screen, degrees. */
    val heading: Double = 0.0,
    val altitude: Double = 0.0,
    /** The time the sky shows. */
    val epochMs: Long = System.currentTimeMillis(),
    /** While pointing: what's in the ring, if anything. */
    val centre: Centre? = null,
    /** While pointing: the phone says its compass needs calibrating. */
    val compassOff: Boolean = false,
) {
    /** [kind]: a word or two for under the name, like "Star". */
    data class Centre(val obj: SkyObject, val name: String, val kind: String)
}

/** [defaultFov]: the zoom to open at, degrees (see CameraFov). */
class SkyController(
    val catalog: SkyCatalog,
    private val settings: SettingsStore,
    private val orientation: Orientation,
    private val scope: CoroutineScope,
    defaultFov: Double = CameraFov.FALLBACK,
) {
    /** Answers questions about objects: names, search, what's under a finger. */
    val objects = SkyObjects(catalog)
    private val describer = Describer(objects)
    /** What time the sky shows. */
    val clock = SkyClock()
    /** Where you're looking and how far in. */
    val camera = SkyCamera(defaultFov)

    /** What's on screen now: for tapping, and for the readout. Set after each frame. */
    @Volatile var lastFrame: FrameOutput? = null

    var readout by mutableStateOf(Readout())
        private set

    // ---- Where the sky is seen from ----

    var place by mutableStateOf(Place(0.0, 0.0, ""))
        private set

    /** Call whenever the place changes. */
    fun setLocation(p: Place) {
        place = p
        orientation.setLocation(p.lat, p.lon)
        refreshInfo()
    }

    fun observer() = Observer(place.lat, place.lon)
    /** The sky's time as a Julian day. */
    private fun jd() = Time.jdUt(clock.now())
    private fun bodies(): List<BodyState> = lastFrame?.bodies ?: Ephemeris.all(jd(), observer())

    /** J2000 direction of an object right now. */
    fun directionOf(obj: SkyObject): Vec3? = objects.directionOf(obj, bodies())

    /** Where a J2000 direction is right now in the horizon frame (without refraction). */
    fun horizonOf(direction: Vec3): Vec3 = Frames.worldMatrix(jd(), place.lat, place.lon) * direction

    /** Where an object is right now in the horizon frame (without refraction). */
    fun horizonOf(obj: SkyObject): Vec3? = directionOf(obj)?.let { horizonOf(it) }

    /** Azimuth and altitude of an object right now, degrees. */
    fun azAltOf(obj: SkyObject): Pair<Double, Double>? = horizonOf(obj)?.let { Camera.azAlt(it) }

    /** Where an object appears right now, for aiming at it: exact for planets, lifted by refraction if that's on. */
    private fun appears(obj: SkyObject): Vec3? {
        val dir = if (obj is SkyObject.Planet) Ephemeris.of(obj.body, jd(), observer()).dir else objects.directionOf(obj, emptyList())
        val h = Frames.worldMatrix(jd(), place.lat, place.lon) * (dir ?: return null)
        return if (settings.value.layers.refraction) Frames.refract(h) else h
    }

    // ---- Pointing the phone at the sky ----

    /** False on a phone without the sensors for it. */
    val canPoint get() = orientation.available
    /** True while the view follows the phone. */
    var pointing by mutableStateOf(false)
        private set

    fun switchPointing(on: Boolean) {
        if (on == pointing || on && !canPoint) return
        pointing = on
        aligning = false
        camera.setPointing(on)
        if (on) orientation.start() else orientation.stop()
    }

    fun onPause() = orientation.stop()

    fun onResume() {
        if (pointing) orientation.start()
    }

    /** While pointing: dragging turns the sky to line it up with the real one, instead of leaving pointing. */
    var aligning by mutableStateOf(false)
        private set
    /** True if the heading has been corrected by hand. */
    var aligned by mutableStateOf(false)
        private set

    fun startAligning() {
        if (pointing) aligning = true
    }

    fun stopAligning() {
        aligning = false
    }

    fun resetAlignment() {
        orientation.headingOffset = 0.0
        aligned = false
    }

    // ---- Gestures ----

    /** The finger moved by (dx, dy) pixels. */
    fun drag(dx: Float, dy: Float) {
        if (pointing && aligning) {
            // Sideways only: gravity already gets the height right, it's the compass that's off.
            orientation.headingOffset = norm180(orientation.headingOffset - camera.sidewaysDegrees(dx))
            aligned = true
        } else {
            switchPointing(false)
            camera.drag(dx, dy)
        }
    }

    /** The finger let go moving at (vx, vy) pixels per second. */
    fun fling(vx: Float, vy: Float) {
        if (!pointing) camera.fling(vx, vy)
    }

    /** Selects whatever is under a tap at (x, y) pixels, or clears the selection. */
    fun tap(x: Float, y: Float, density: Float) {
        // Right up close to a star, there's nothing else to tap: keep it.
        if (inStar && camera.following) return
        val hit = objectAt(x, y, density)
        if (lesson?.tapped(hit, x, y, density, lastFrame ?: return) == true) return
        // Tapping the selected thing again keeps it (it may be the first half of a double tap).
        if (hit != selection) select(hit)
    }

    /** On an object, flies to it and zooms in. On empty sky, zooms in there. */
    fun doubleTap(x: Float, y: Float, density: Float) {
        val p = lastFrame?.projector ?: return
        val under = if (inStar && camera.following) selection else objectAt(x, y, density)
        val hit = lesson?.aimedAt(under, x, y, density, lastFrame ?: return) ?: under
        if (hit != null && hit !is SkyObject.ConstellationObj) goTo(hit, Arrive.ZOOMED)
        else if (!pointing) camera.zoomInOn(p.horizonAt(x.toDouble(), y.toDouble()), 2.5)
    }

    private fun objectAt(x: Float, y: Float, density: Float): SkyObject? {
        val l = layers
        return objects.pick(lastFrame ?: return null, x.toDouble(), y.toDouble(), density, l.deepSky, l.planets)
    }

    // ---- The selected object ----

    var selection by mutableStateOf<SkyObject?>(null)
        private set
    /** The selected object's card, worked out in the background. */
    var info by mutableStateOf<ObjectInfo?>(null)
        private set

    /** Selects something, or nothing. The view stays where it is; [goTo] also turns to it. */
    fun select(obj: SkyObject?) {
        if (obj != selection) {
            camera.letGo()
            if (obj != null) ringSince = System.nanoTime()
        }
        selection = obj
        info = null
        refreshInfo()
    }

    /** True when zoomed so far into the selected star that the rest of the sky has faded. */
    private val inStar get() = selection is SkyObject.Star && !pointing && camera.fov < Framing.STAR_SPHERE_FOV

    /** Closes the object card. From deep inside a star, also zooms back out to the sky. */
    fun close() {
        if (inStar) camera.resetZoom()
        select(null)
    }

    /** When the selection ring started locking on. */
    private var ringSince = 0L

    /** What the zoom should be on arriving at something. */
    enum class Arrive {
        /** As it is now (a fisheye view zooms in to the normal one). */
        SAME_ZOOM,
        /** The same, but a deep zoom left over from the last thing you looked at goes back to normal too. */
        FROM_AFAR,
        /** Close enough to fill part of the screen. */
        ZOOMED,
    }

    /**
     * Selects [obj], turns to it and follows it from then on. While pointing, it's only selected:
     * an arrow and the card show which way to turn.
     */
    fun goTo(obj: SkyObject, arrive: Arrive) {
        if (selection != obj) select(obj)
        if (pointing) return
        val fov = camera.fov
        val fisheye = fov > 100
        val deep = fov < 20
        val toFov = when {
            arrive == Arrive.ZOOMED || obj is SkyObject.ConstellationObj -> closeUpFov(obj)
            fisheye || arrive == Arrive.FROM_AFAR && deep -> camera.defaultFov
            else -> fov
        }
        camera.flyTo({ appears(obj) }, toFov, onArrival = { ringSince = System.nanoTime() })
    }

    /** Leaves pointing mode and flies to the selection. */
    fun flyToSelection() {
        val obj = selection ?: return
        switchPointing(false)
        goTo(obj, Arrive.SAME_ZOOM)
    }

    /** Turns to an object and follows it, without selecting it. */
    fun turnTo(obj: SkyObject, fovDeg: Double) = camera.flyTo({ appears(obj) }, fovDeg)

    /** Turns to a J2000 direction, and stays there. */
    fun turnTo(direction: Vec3, fovDeg: Double) = camera.flyTo({ horizonOf(direction) }, fovDeg, onArrival = { camera.letGo() })

    /** Moves the sky to [epochMs] and turns to the selection, to see it rise, set or at its highest. */
    fun showSelectionAt(epochMs: Long) {
        if (clock.rate != 1.0) clock.runAt(1.0)
        clock.jumpTo(epochMs)
        refreshInfo()
        selection?.let { goTo(it, Arrive.SAME_ZOOM) }
    }

    /** The field of view that shows the whole of [obj] with room around it. */
    private fun closeUpFov(obj: SkyObject): Double = when (obj) {
        is SkyObject.Planet -> Framing.bodyFrameFov(Ephemeris.of(obj.body, jd(), observer())).coerceAtMost(30.0)
        is SkyObject.Star -> Framing.starFrameFov(objects.starPhysics(obj.index).radius).coerceAtMost(2.5)
        is SkyObject.DeepSkyObj -> (catalog.deepSky[obj.index].sizeArcmin / 60 * 3.2).coerceIn(0.4, 30.0)
        is SkyObject.ConstellationObj -> ((catalog.constellation(obj.abbr)?.reach ?: 10.0) * 2.6).coerceIn(18.0, 120.0)
    }

    /**
     * While pointing: how to turn the phone to reach the selection, like "Turn left 40° and tilt
     * up 10°". Null when it's already in view (or there's nothing to find).
     */
    fun guidance(): String? {
        val direction = horizonOf(selection ?: return null) ?: return null
        if (angleBetween(Camera.forward(camera.view), direction) * RAD < camera.fov * 0.3) return null
        val (az, alt) = Camera.azAlt(direction)
        /** "turn left 40°", to the nearest 5 degrees; null if that's 0. */
        fun step(verb: String, by: Double, negative: String, positive: String): String? {
            val rounded = (abs(by) / 5).roundToInt() * 5
            return if (rounded == 0) null else "$verb ${if (by < 0) negative else positive} $rounded°"
        }
        val turn = step("turn", norm180(az - camera.azimuth), "left", "right")
        val tilt = step("tilt", alt - camera.altitude, "down", "up")
        return listOfNotNull(turn, tilt).joinToString(" and ").replaceFirstChar { it.uppercase() }.ifEmpty { null }
    }

    // ---- Lessons ----

    /** The lesson that's running, if any. */
    var lesson by mutableStateOf<LessonPlayer?>(null)
        private set

    /** Where lessons are written for: here and now. */
    fun classroom() = Classroom(objects, observer(), clock.realNow(), canPoint, camera.defaultFov)

    /** Starts a lesson. [onFinished] gets the points scored, if it's played to the end. */
    fun startLesson(written: WrittenLesson, onFinished: (points: Int) -> Unit) {
        leaveLesson()
        lesson = LessonPlayer(written, this, onFinished).also { it.start() }
    }

    fun leaveLesson() {
        lesson?.putBack()
        lesson = null
    }

    /** Ends the lesson and helps you find what it was about in the real sky. */
    fun findOutside() {
        val target = lesson?.written?.outside
        leaveLesson()
        if (target == null) return
        switchPointing(true)
        goTo(target, Arrive.FROM_AFAR)
    }

    /** True if [obj] is well up in a dark sky at this moment, whatever time the sky on screen shows. */
    fun isUpNow(obj: SkyObject): Boolean {
        val jd = Time.jdUt(clock.realNow())
        val world = Frames.worldMatrix(jd, place.lat, place.lon)
        val bodies = Ephemeris.all(jd, observer())
        val direction = objects.directionOf(obj, bodies) ?: return false
        return Frames.altitude(world * direction) > 10 && Frames.altitude(world * bodies.first { it.body == Body.SUN }.dir) < -8
    }

    /** True if a J2000 direction is on screen and clear of the buttons and the card. */
    fun inClearView(direction: Vec3): Boolean {
        val p = lastFrame?.projector ?: return false
        val at = p.screen(direction) ?: return false
        val edge = p.width * 0.08
        // The card covers the bottom, by twice as much as it pushes the middle up.
        return at.x in edge..p.width - edge && at.y in p.height * 0.1..p.height * 0.94 - 2 * camera.centreOffsetPx
    }

    /** Which parts of the sky are drawn: your settings, unless a lesson needs others. */
    private val layers get() = settings.value.layers.let { lesson?.show?.layers?.invoke(it) ?: it }

    private var infoJob: Job? = null
    /** The sky time [info] was worked out for. */
    private var infoFor = 0L

    /** Works out the card again (rise and set take a few milliseconds). */
    private fun refreshInfo() {
        val obj = selection ?: return
        infoJob?.cancel()
        val t = clock.now()
        infoFor = t
        infoJob = scope.launch {
            val obs = observer()
            val result = withContext(Dispatchers.Default) {
                runCatching { describer.describe(obj, t, obs, Ephemeris.all(Time.jdUt(t), obs)) }.getOrNull()
            }
            if (selection == obj) info = result
        }
    }

    // ---- Every frame ----

    private var lastNanos = 0L
    private var readoutAt = 0L
    private val startNanos = System.nanoTime()

    /** True while something is moving and the sky must be redrawn every frame. */
    val animating
        get() = camera.moving || clock.rate != 1.0 || selection != null || lesson != null || settings.value.look.twinkle

    /** Moves everything on and says what to draw. Call once per display frame. */
    fun frame(nanos: Long): FrameInput {
        val dt = if (lastNanos == 0L) 0.0 else ((nanos - lastNanos) / 1e9).coerceIn(0.0, 0.1)
        lastNanos = nanos
        camera.projector = lastFrame?.projector
        camera.advance(dt, if (pointing) orientation.view() else null)
        lesson?.watch(nanos)
        if (nanos - readoutAt > 200_000_000L) {   // 5 times a second is plenty to read
            readoutAt = nanos
            updateReadout()
        }
        val s = settings.value
        return FrameInput(
            view = camera.view,
            fovDeg = camera.fov,
            epochMs = clock.now(),
            observer = observer(),
            layers = layers,
            look = lesson?.show?.look(s.look) ?: s.look,
            selection = selection,
            animSeconds = (nanos - startNanos) / 1e9,
            warp = camera.warp.toFloat(),
            lock = ((System.nanoTime() - ringSince) / 0.55e9).coerceIn(0.0, 1.0).toFloat(),
            guide = lesson?.guide,
            names = lesson?.show?.names ?: true,
        )
    }

    private fun updateReadout() {
        readout = Readout(
            heading = camera.azimuth,
            altitude = camera.altitude,
            epochMs = clock.now(),
            centre = if (pointing) lastFrame?.let { inTheRing(it) } else null,
            compassOff = pointing && orientation.accuracy <= 1,
        )
        // Keep the card's times current while time runs on: every minute, or every 5 in a time-lapse.
        val goodForMs = if (clock.rate == 1.0) 60_000 else 5 * 60_000
        if (selection != null && abs(clock.now() - infoFor) > goodForMs) refreshInfo()
    }

    /** The most notable thing within a few degrees of the screen's centre. */
    private fun inTheRing(f: FrameOutput): Readout.Centre? {
        val p = f.projector
        val centre = p.j2000At(p.width / 2.0, p.height / 2.0)
        val radius = (camera.fov * 0.06).coerceIn(0.3, 6.0) * DEG
        val body = f.bodies.lastOrNull { angleBetween(it.dir, centre) < radius + it.radiusDeg * DEG && it.magnitude < f.limitMag + 1 }
        if (body != null) {
            val kind = when (body.body) {
                Body.MOON -> "Moon"
                Body.SUN -> "Star"
                else -> "Planet"
            }
            return Readout.Centre(SkyObject.Planet(body.body), body.body.label, kind)
        }
        for ((i, name) in catalog.namedStars) {
            if (catalog.stars.mag[i] > minOf(f.limitMag, 4.5)) break
            if (angleBetween(catalog.stars.dir(i), centre) < radius) return Readout.Centre(SkyObject.Star(i), name, "Star")
        }
        val constellation = objects.constellationAt(centre)?.let { catalog.constellation(it) } ?: return null
        return Readout.Centre(SkyObject.ConstellationObj(constellation.abbr), constellation.name, "Constellation")
    }
}

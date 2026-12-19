/*
 * Draws the close-up of one star, planet or the Moon, as if you'd flown there.
 *
 * The camera orbits the body: drag to go around it, pinch to come closer. North is kept up.
 * It opens on the view from Earth, far out, so the body looks as it did in the sky (same phase,
 * same way up), then flies in and, for planets and the Moon, swings round to the sunlit side.
 */
package io.github.lionblaze55.zenith.closeup

import io.github.lionblaze55.zenith.astro.Body
import io.github.lionblaze55.zenith.astro.Vec3
import io.github.lionblaze55.zenith.render.Gl
import io.github.lionblaze55.zenith.render.Mesh
import io.github.lionblaze55.zenith.render.Program
import io.github.lionblaze55.zenith.render.SkyPlatform
import kotlin.math.PI
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.tan

/** What the close-up shows. */
sealed interface CloseUpSubject {
    val name: String

    /** A star, built from its [physics]. [towardEarth] is the J2000 direction from the star to us. */
    data class Star(override val name: String, val physics: StarPhysics, val towardEarth: Vec3) : CloseUpSubject

    /**
     * The Sun, Moon or a planet. [towardEarth] and [towardSun] are J2000 directions from the body;
     * [meridian] is its prime meridian direction (from the ephemeris).
     */
    data class Planet(val body: Body, val towardEarth: Vec3, val towardSun: Vec3, val meridian: Vec3) : CloseUpSubject {
        override val name get() = body.label
    }
}

class CloseUpRenderer(private val gl: Gl, private val platform: SkyPlatform, val subject: CloseUpSubject) {
    private var width = 1
    private var height = 1
    private lateinit var prog: Program
    private lateinit var quad: Mesh
    private var tex = 0
    private var ringTex = 0
    private var mwTex = 0

    /** Orbit: angle around the pole, angle above the equator (radians), distance in radii. */
    var yaw = 0.0
    var pitch = 0.0
    var distance = 3.4
    /** True while a finger is on the screen; the view drifts slowly otherwise. */
    @Volatile var touching = false
        set(v) { field = v; if (v) intro = 1.0 }
    var nightMode = false

    // The opening move: from (startYaw, startPitch, startDistance) to the resting view.
    private var intro = 0.0
    private var introSeconds = INTRO_SECONDS
    private var startYaw: Double
    private var startPitch: Double
    private var startDistance: Double
    private val restYaw = 0.0
    private val restPitch: Double
    private val restDistance: Double

    private val pole: Vec3
    private val base: Vec3       // where yaw = 0 points, at right angles to the pole
    private val east: Vec3

    init {
        pole = when (subject) {
            is CloseUpSubject.Planet -> if (subject.body == Body.SUN) Body.SUN.pole else subject.body.pole
            is CloseUpSubject.Star -> starPole(subject.physics.seed)
        }
        // Stars: start from the side facing us. Planets and the Moon: from a little towards the Sun,
        // so the first view is mostly lit (a thin crescent Moon would otherwise be nearly black).
        val e0 = when (subject) {
            is CloseUpSubject.Star -> subject.towardEarth
            is CloseUpSubject.Planet -> {
                val earth = subject.towardEarth.normalized()
                val sun = subject.towardSun.normalized()
                if (subject.body == Body.SUN) earth else (sun * 0.82 + earth * 0.18 + pole * 0.25).normalized()
            }
        }.normalized()
        val perp = (e0 - pole * (e0 dot pole))
        base = if (perp.length() > 1e-6) perp.normalized() else Vec3(1.0, 0.0, 0.0)
        east = pole cross base
        pitch = asin((e0 dot pole).coerceIn(-1.0, 1.0)).coerceIn(-1.2, 1.2)
        if (subject is CloseUpSubject.Planet && subject.body == Body.SATURN) distance = 5.4
        restPitch = pitch; restDistance = distance
        // Where Earth is, in the same orbit coordinates.
        val earth = when (subject) {
            is CloseUpSubject.Star -> subject.towardEarth
            is CloseUpSubject.Planet -> subject.towardEarth
        }.normalized()
        startPitch = asin((earth dot pole).coerceIn(-1.0, 1.0)).coerceIn(-1.2, 1.2)
        startYaw = kotlin.math.atan2(earth dot east, earth dot base)
        startDistance = maxDistance() * 0.9
        yaw = startYaw; pitch = startPitch; distance = startDistance
    }

    fun init() {
        prog = Program(gl, CloseUpShaders.VS, CloseUpShaders.FS)
        quad = Mesh(gl, intArrayOf(2), floatArrayOf(-1f, -1f, 3f, -1f, -1f, 3f))
        mwTex = load("textures/milkyway.webp", repeat = true)
        ringTex = load("textures/saturn_rings.png", repeat = false)
        tex = when (val s = subject) {
            is CloseUpSubject.Planet -> {
                val maxSize = gl.getInteger(Gl.MAX_TEXTURE_SIZE)
                val hd = "textures/hd/${s.body.texture}.jpg"
                if (s.body.texture in HD && maxSize >= 4096) load(hd, repeat = true, mipmaps = true)
                else load("textures/${s.body.texture}.webp", repeat = true, mipmaps = true)
            }
            is CloseUpSubject.Star -> 0
        }
    }

    fun resize(w: Int, h: Int) { width = max(w, 1); height = max(h, 1) }

    private fun load(path: String, repeat: Boolean, mipmaps: Boolean = false): Int {
        val img = platform.decodeImage(path)
        val t = gl.genTexture()
        gl.bindTexture(Gl.TEXTURE_2D, t)
        gl.pixelStorei(Gl.UNPACK_ALIGNMENT, 1)
        gl.texImage2D(Gl.TEXTURE_2D, 0, Gl.RGBA8, img.width, img.height, Gl.RGBA, Gl.UNSIGNED_BYTE, img.rgba)
        gl.texParameteri(Gl.TEXTURE_2D, Gl.TEXTURE_MIN_FILTER, if (mipmaps) Gl.LINEAR_MIPMAP_LINEAR else Gl.LINEAR)
        gl.texParameteri(Gl.TEXTURE_2D, Gl.TEXTURE_MAG_FILTER, Gl.LINEAR)
        gl.texParameteri(Gl.TEXTURE_2D, Gl.TEXTURE_WRAP_S, if (repeat) Gl.REPEAT else Gl.CLAMP_TO_EDGE)
        gl.texParameteri(Gl.TEXTURE_2D, Gl.TEXTURE_WRAP_T, Gl.CLAMP_TO_EDGE)
        if (mipmaps) gl.generateMipmap(Gl.TEXTURE_2D)
        return t
    }

    /** Drag by (dx, dy) pixels: go around the body. */
    fun orbit(dx: Float, dy: Float) {
        val k = 2.6 / min(width, height) * (0.35 + 0.65 * ((distance - 1) / 3).coerceIn(0.0, 1.0))
        yaw -= dx * k
        pitch = (pitch + dy * k).coerceIn(-1.45, 1.45)
    }

    /** Pinch: [factor] > 1 comes closer. */
    fun zoom(factor: Float) {
        val alt = (distance - 1.0) / factor
        distance = (1.0 + alt).coerceIn(MIN_DISTANCE, maxDistance())
    }

    /** Glides back to the starting view (double tap). */
    fun goHome() {
        startYaw = yaw; startPitch = pitch; startDistance = distance
        introSeconds = 0.8; intro = 0.0
    }

    /** Skips the opening move (for still pictures). */
    fun skipIntro() { intro = 1.0; yaw = restYaw; pitch = restPitch; distance = restDistance }

    private fun introEase(t: Double) = if (t < 0.5) 4 * t * t * t else 1 - (-2 * t + 2).pow(3) / 2

    fun maxDistance() = if (subject is CloseUpSubject.Planet && subject.body == Body.SATURN) 14.0 else 10.0

    fun draw(seconds: Double, dt: Double) {
        if (intro < 1.0) {
            intro = (intro + dt / introSeconds).coerceAtMost(1.0)
            val e = introEase(intro)
            // Fly in first, then turn: the turn lags the approach a little.
            val turn = introEase(((intro - 0.15) / 0.85).coerceIn(0.0, 1.0))
            distance = kotlin.math.exp(ln(startDistance) + (ln(restDistance) - ln(startDistance)) * e)
            var dy = restYaw - startYaw
            while (dy > PI) dy -= 2 * PI
            while (dy < -PI) dy += 2 * PI
            yaw = startYaw + dy * turn
            pitch = startPitch + (restPitch - startPitch) * turn
        } else if (!touching) yaw += dt * 0.025   // a slow drift, so the view feels alive
        val cam = (base * (cos(pitch) * cos(yaw)) + east * (cos(pitch) * sin(yaw)) + pole * sin(pitch)) * distance
        val forward = (-cam).normalized()
        var right = forward cross pole
        right = if (right.length() < 1e-6) base else right.normalized()
        val up = right cross forward
        val fovY = 40.0 * PI / 180
        val ty = tan(fovY / 2)
        val tx = ty * width / height

        gl.viewport(0, 0, width, height)
        gl.disable(Gl.BLEND)
        prog.use()
        prog.set("uCam", cam); prog.set("uRight", right); prog.set("uUp", up); prog.set("uForward", forward)
        prog.set("uTan", tx.toFloat(), ty.toFloat())
        prog.set("uTime", (seconds % 3600).toFloat())
        prog.set("uPole", pole)
        prog.set("uNight", if (nightMode) 1f else 0f)
        gl.activeTexture(Gl.TEXTURE0 + 2); gl.bindTexture(Gl.TEXTURE_2D, mwTex); prog.setInt("uMilkyWay", 2)
        gl.activeTexture(Gl.TEXTURE0 + 1); gl.bindTexture(Gl.TEXTURE_2D, ringTex); prog.setInt("uRings", 1)
        gl.activeTexture(Gl.TEXTURE0); gl.bindTexture(Gl.TEXTURE_2D, tex); prog.setInt("uTex", 0)

        when (val s = subject) {
            is CloseUpSubject.Star -> { setStarDefaults(); setStar(s.physics, seconds) }
            is CloseUpSubject.Planet -> if (s.body == Body.SUN) { setStarDefaults(); setStar(StarPhysics.SUN, seconds) } else setPlanet(s, seconds)
        }
        quad.draw(Gl.TRIANGLES)
    }

    private fun setStar(p: StarPhysics, seconds: Double) {
        val t = p.temperature
        gl.uniform1i(prog.loc("uKind"), 0)
        val meridian = (base * 0.6 + east * 0.8).normalized()
        prog.set("uMeridian", meridian)
        prog.set("uSpin", (seconds * 2 * PI / 300).toFloat())
        val c = displayColour(t)
        prog.set("uStarColor", c[0], c[1], c[2])
        val l = displayColour(t * 0.7)
        prog.set("uLimbColor", l[0] * 0.75f, l[1] * 0.75f, l[2] * 0.75f)
        val hot = smooth(7000.0, 12000.0, t)
        prog.set("uHot", hot.toFloat())
        val cell = when (p.starClass) {
            StarClass.SUPERGIANT -> 4.5
            StarClass.BRIGHT_GIANT -> 7.0
            StarClass.GIANT -> 11.0
            StarClass.SUBGIANT -> 26.0
            StarClass.MAIN_SEQUENCE -> 70.0
            StarClass.WHITE_DWARF -> 90.0
        }
        prog.set("uCellScale", cell.toFloat())
        val spots = when {
            t > 7000 -> 0.0
            p.starClass == StarClass.MAIN_SEQUENCE -> 0.12 + 0.6 * smooth(5800.0, 3200.0, t)
            p.starClass == StarClass.SUPERGIANT -> 0.25
            else -> 0.2
        }
        prog.set("uSpots", spots.toFloat())
        prog.set("uLimbDark", (0.78 - 0.4 * hot).toFloat())
        prog.set("uCorona", (if (p.starClass == StarClass.SUPERGIANT || p.starClass == StarClass.GIANT) 0.75 else 1.0 + 0.3 * hot).toFloat())
        prog.set("uSeed", (p.seed % 997).toFloat())
        prog.set("uAtmosphere", 0f, 0f, 0f)
        prog.set("uDetail", 0f)
        prog.set("uLight", base)
    }

    private fun setPlanet(s: CloseUpSubject.Planet, seconds: Double) {
        val kind = when (s.body) { Body.MOON -> 2; Body.SATURN -> 3; else -> 1 }
        gl.uniform1i(prog.loc("uKind"), kind)
        prog.set("uMeridian", s.meridian)
        prog.set("uSpin", if (s.body == Body.MOON) 0f else (seconds * 2 * PI / 240).toFloat())
        prog.set("uLight", s.towardSun.normalized())
        prog.set("uEarth", s.towardEarth.normalized())
        // How full the Earth looks from the Moon: full Earth when the Moon is new.
        val earthLit = (1 - (s.towardSun.normalized() dot s.towardEarth.normalized())) / 2
        prog.set("uEarthshine", if (s.body == Body.MOON) io.github.lionblaze55.zenith.render.BodyLighting.earthshine(earthLit) else 0f)
        val hasHd = s.body.texture in HD
        prog.set("uDetail", when (s.body) {
            Body.MARS, Body.MERCURY, Body.PLUTO -> 0.45f
            Body.VENUS -> 0.15f
            Body.URANUS -> 0f
            else -> if (hasHd) 0f else 0.2f
        })
        val atm = when (s.body) {
            Body.VENUS -> floatArrayOf(0.55f, 0.48f, 0.35f)
            Body.MARS -> floatArrayOf(0.30f, 0.17f, 0.12f)
            Body.JUPITER -> floatArrayOf(0.22f, 0.20f, 0.17f)
            Body.SATURN -> floatArrayOf(0.22f, 0.20f, 0.15f)
            Body.URANUS -> floatArrayOf(0.22f, 0.36f, 0.42f)
            Body.NEPTUNE -> floatArrayOf(0.16f, 0.26f, 0.50f)
            else -> floatArrayOf(0f, 0f, 0f)
        }
        prog.set("uAtmosphere", atm[0], atm[1], atm[2])
        prog.set("uStarColor", 1f, 1f, 1f); prog.set("uLimbColor", 1f, 1f, 1f)
        prog.set("uHot", 0f); prog.set("uCellScale", 1f); prog.set("uSpots", 0f); prog.set("uLimbDark", 0f)
        prog.set("uCorona", 0f); prog.set("uSeed", 0f)
    }

    private fun setStarDefaults() {
        prog.set("uEarth", 0f, 0f, 1f); prog.set("uEarthshine", 0f)
    }

    companion object {
        const val MIN_DISTANCE = 1.08

        /** How long the opening fly-in takes. */
        const val INTRO_SECONDS = 2.6

        /** Bodies with a large map in textures/hd/. */
        val HD = setOf("moon", "jupiter", "saturn", "neptune")

        private fun smooth(e0: Double, e1: Double, x: Double): Double {
            val t = ((x - e0) / (e1 - e0)).coerceIn(0.0, 1.0)
            return t * t * (3 - 2 * t)
        }

        /** Star colour by temperature: the same scale as the dots in the sky. */
        fun displayColour(t: Double): FloatArray = io.github.lionblaze55.zenith.render.StarColour.of(t)

        /**
         * A black-body colour pushed further from white, the way photographs and our eyes show
         * stars: the Sun yellow-orange, Betelgeuse deep orange, Rigel blue.
         */
        fun vivid(c: FloatArray): FloatArray {
            val l = 0.3f * c[0] + 0.59f * c[1] + 0.11f * c[2]
            val s = FloatArray(3) { (l + (c[it] - l) * 2.4f).coerceAtLeast(0.02f) }
            val m = maxOf(s[0], s[1], s[2])
            return FloatArray(3) { s[it] / m }
        }

        /** A tilt for a star's spin axis that's random but always the same for the star. */
        private fun starPole(seed: Int): Vec3 {
            val a = (seed * 2654435761L % 1000) / 1000.0 * 2 * PI
            val tilt = 0.25 + ((seed * 40503L) % 1000) / 1000.0 * 0.5
            return Vec3(sin(tilt) * cos(a), sin(tilt) * sin(a), cos(tilt)).normalized()
        }

        /**
         * The colour of a black body at [t] kelvin, as linear RGB with the brightest channel at 1
         * (after Tanner Helland's fit to the CIE colour matching functions).
         */
        fun blackbody(t: Double): FloatArray {
            val k = t.coerceIn(1000.0, 40000.0) / 100
            val r: Double; val g: Double; val b: Double
            if (k <= 66) {
                r = 255.0
                g = 99.4708025861 * ln(k) - 161.1195681661
                b = if (k <= 19) 0.0 else 138.5177312231 * ln(k - 10) - 305.0447927307
            } else {
                r = 329.698727446 * (k - 60).pow(-0.1332047592)
                g = 288.1221695283 * (k - 60).pow(-0.0755148492)
                b = 255.0
            }
            fun lin(v: Double): Double = v.coerceIn(0.0, 255.0) / 255
            val lr = lin(r); val lg = lin(g); val lb = lin(b)
            val m = max(lr, max(lg, lb))
            return floatArrayOf((lr / m).toFloat(), (lg / m).toFloat(), (lb / m).toFloat())
        }
    }
}

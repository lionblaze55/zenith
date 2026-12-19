/*
 * Draws the sky. One instance lives on the GL thread; [draw] is called with a [FrameInput]
 * each frame and publishes a [FrameOutput] the UI uses for tapping and markers.
 *
 * Drawing order, back to front:
 *   1. sky colour and the Milky Way (one full-screen pass)
 *   2. constellation drawings, then lines, boundaries, grids and the ecliptic
 *   3. deep-sky markers
 *   4. stars (one draw call: the brightest N of ~99,000, N set by the zoom and sky brightness)
 *   5. Sun, Moon and planets (lit spheres, or points when they're too small to show a disc)
 *   6. the ground, which hides (or, if see-through, dims) everything below the horizon
 *   7. selection ring, the arrow towards an off-screen selection, then labels
 *
 * Everything static is uploaded once in [init]; per frame only a few uniforms, the planets and
 * the labels change, which keeps it smooth on modest phones.
 */
package io.github.lionblaze55.zenith.render

import io.github.lionblaze55.zenith.objects.StarPhysics
import kotlin.math.PI
import kotlin.math.hypot
import kotlin.math.abs
import io.github.lionblaze55.zenith.objects.SkyObjects
import io.github.lionblaze55.zenith.objects.StarClass

import io.github.lionblaze55.zenith.astro.Body
import io.github.lionblaze55.zenith.astro.BodyState
import io.github.lionblaze55.zenith.astro.DEG
import io.github.lionblaze55.zenith.astro.Ephemeris
import io.github.lionblaze55.zenith.astro.Frames
import io.github.lionblaze55.zenith.astro.Mat3
import io.github.lionblaze55.zenith.astro.RAD
import io.github.lionblaze55.zenith.astro.Time
import io.github.lionblaze55.zenith.astro.Vec3
import io.github.lionblaze55.zenith.data.SkyCatalog
import kotlin.math.acos
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

/** What the last frame showed, for the UI: tapping, markers and readouts. */
class FrameOutput(
    val projector: Projector,
    val bodies: List<BodyState>,
    /** Faintest star magnitude drawn. */
    val limitMag: Double,
    val sunAlt: Double,
    val epochMs: Long,
)

class SkyRenderer(
    private val gl: Gl,
    private val platform: SkyPlatform,
    private val catalog: SkyCatalog,
    /** Screen density: pixels per dp. */
    private val density: Float,
    /** Label size multiplier (the "Label size" setting). */
    private val labelScale: Float = 1f,
) {
    @Volatile var lastFrame: FrameOutput? = null
        private set

    private var width = 1
    private var height = 1

    private lateinit var skyProg: Program
    private lateinit var discProg: Program
    private lateinit var streakProg: Program
    private lateinit var streakMesh: Mesh
    private val streakVerts = FloatList(6 * 6 * 1024)

    /** 0..1: how far we've zoomed into a single star (the rest of the sky fades away). */
    private var focus = 0.0
    /** The star being looked at up close, its screen position (y down) and disc radius in pixels. */
    private var focusStar = -1
    private var focusPt = Pt(0.0, 0.0)
    private var focusR = 0.0
    private val objects = SkyObjects(catalog)
    private lateinit var groundProg: Program
    private lateinit var starProg: Program
    private lateinit var lineProg: Program
    private lateinit var artProg: Program
    private lateinit var markerProg: Program
    private lateinit var bodyProg: Program
    private lateinit var labelProg: Program

    private lateinit var fullscreen: Mesh
    private lateinit var starMesh: Mesh
    private lateinit var bodyPoints: Mesh
    private lateinit var conLines: Mesh
    private lateinit var boundaryLines: Mesh
    private lateinit var eqGrid: Mesh
    private lateinit var hzGrid: Mesh
    private lateinit var eclipticLine: Mesh
    private lateinit var artMesh: Mesh
    private lateinit var dsoMarkers: Mesh
    private lateinit var screenMarkers: Mesh
    private lateinit var bodyQuad: Mesh
    private lateinit var labelMesh: Mesh

    /** First vertex and count of each constellation's lines in [conLines], by abbreviation. */
    private val conRanges = HashMap<String, IntArray>()
    /** First vertex and count of each drawing in [artMesh]. */
    private val artRanges = ArrayList<IntArray>()

    private var mwTex = 0
    private var ringTex = 0
    private val bodyTex = HashMap<Body, Int>()
    private val artTex = IntArray(catalog.artPages)
    private var nextArtPage = 0
    private lateinit var atlas: LabelAtlas
    private var atlasTex = 0

    private var maxPoint = 64f
    private val labelVerts = FloatList(8192)
    private val tmp = FloatList(1024)

    // Large planet maps (textures/hd/), decoded in the background when you zoom in on a body,
    // uploaded on the GL thread, and freed again a while after you zoom back out.
    private val hdTex = HashMap<Body, Int>()
    private val hdLastUse = HashMap<Body, Long>()
    private val hdLoading = HashSet<Body>()
    private val hdReadyAt = HashMap<Body, Long>()
    private val hdReady = java.util.concurrent.ConcurrentLinkedQueue<Pair<Body, DecodedImage>>()
    private val hdLoader = java.util.concurrent.Executors.newSingleThreadExecutor { r -> Thread(r, "zenith-hd").apply { isDaemon = true } }
    private var maxTexture = 2048

    /** True while a large map is still being loaded (the screenshot tests wait for it). */
    val loadingDetail: Boolean get() = hdLoading.isNotEmpty() || hdReady.isNotEmpty() || nextArtPage < catalog.artPages ||
        hdReadyAt.values.any { System.nanoTime() - it < 600_000_000L }

    // Cached ephemeris, recomputed when the time or place changes.
    private var cacheKey = ""
    private var cacheWorld = Mat3.IDENTITY
    private var cacheBodies: List<BodyState> = emptyList()

    // -----------------------------------------------------------------------------------------
    // Setup

    /** Builds everything. Call on the GL thread once a context exists (and again after it's lost). */
    fun init() {
        skyProg = Program(gl, Shaders.FULLSCREEN_VS, Shaders.SKY_FS)
        discProg = Program(gl, Shaders.STAR_DISC_VS, Shaders.STAR_DISC_FS)
        streakProg = Program(gl, Shaders.STREAK_VS, Shaders.STREAK_FS)
        streakMesh = Mesh(gl, intArrayOf(2, 4), null, 6 * 6 * 1024, dynamic = true)
        groundProg = Program(gl, Shaders.FULLSCREEN_VS, Shaders.GROUND_FS)
        starProg = Program(gl, Shaders.STAR_VS, Shaders.STAR_FS)
        lineProg = Program(gl, Shaders.LINE_VS, Shaders.LINE_FS)
        artProg = Program(gl, Shaders.ART_VS, Shaders.ART_FS)
        markerProg = Program(gl, Shaders.MARKER_VS, Shaders.MARKER_FS)
        bodyProg = Program(gl, Shaders.BODY_VS, Shaders.BODY_FS)
        labelProg = Program(gl, Shaders.LABEL_VS, Shaders.LABEL_FS)

        maxPoint = gl.maxPointSize().takeIf { it >= 1f } ?: 64f
        fullscreen = Mesh(gl, intArrayOf(2), floatArrayOf(-1f, -1f, 3f, -1f, -1f, 3f))
        bodyQuad = Mesh(gl, intArrayOf(2), floatArrayOf(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f))
        starMesh = Mesh(gl, intArrayOf(3, 1, 3), starVertices())
        bodyPoints = Mesh(gl, intArrayOf(3, 1, 3), null, 7 * 16, dynamic = true)
        buildLines()
        buildArt()
        dsoMarkers = Mesh(gl, intArrayOf(3, 2, 4), dsoVertices())
        screenMarkers = Mesh(gl, intArrayOf(3, 2, 4), null, 9 * 6 * 4, dynamic = true)
        labelMesh = Mesh(gl, intArrayOf(2, 2, 4), null, 48 * 256, dynamic = true)

        mwTex = loadTexture("textures/milkyway.webp", repeatS = true, mipmaps = true)
        for (b in Body.entries) bodyTex[b] = loadTexture("textures/${b.texture}.webp", repeatS = true, mipmaps = b == Body.MOON)
        ringTex = loadTexture("textures/saturn_rings.png", repeatS = false, mipmaps = false)
        buildAtlas()
        artTex.fill(0)
        nextArtPage = 0
        cacheKey = ""
        // A new context has none of the old textures.
        hdTex.clear(); hdLastUse.clear(); hdReady.clear(); hdLoading.clear(); hdReadyAt.clear()
        maxTexture = gl.getInteger(Gl.MAX_TEXTURE_SIZE).takeIf { it > 0 } ?: 2048
    }

    fun resize(w: Int, h: Int) { width = max(w, 1); height = max(h, 1) }

    private fun loadTexture(path: String, repeatS: Boolean, mipmaps: Boolean): Int {
        val img = platform.decodeImage(path)
        val t = gl.genTexture()
        gl.bindTexture(Gl.TEXTURE_2D, t)
        gl.pixelStorei(Gl.UNPACK_ALIGNMENT, 1)
        gl.texImage2D(Gl.TEXTURE_2D, 0, Gl.RGBA8, img.width, img.height, Gl.RGBA, Gl.UNSIGNED_BYTE, img.rgba)
        gl.texParameteri(Gl.TEXTURE_2D, Gl.TEXTURE_MIN_FILTER, if (mipmaps) Gl.LINEAR_MIPMAP_LINEAR else Gl.LINEAR)
        gl.texParameteri(Gl.TEXTURE_2D, Gl.TEXTURE_MAG_FILTER, Gl.LINEAR)
        gl.texParameteri(Gl.TEXTURE_2D, Gl.TEXTURE_WRAP_S, if (repeatS) Gl.REPEAT else Gl.CLAMP_TO_EDGE)
        gl.texParameteri(Gl.TEXTURE_2D, Gl.TEXTURE_WRAP_T, Gl.CLAMP_TO_EDGE)
        if (mipmaps) gl.generateMipmap(Gl.TEXTURE_2D)
        return t
    }

    private fun loadR8(bytes: ByteArray, w: Int, h: Int, mipmaps: Boolean): Int {
        val t = gl.genTexture()
        gl.bindTexture(Gl.TEXTURE_2D, t)
        gl.pixelStorei(Gl.UNPACK_ALIGNMENT, 1)
        gl.texImage2D(Gl.TEXTURE_2D, 0, Gl.R8, w, h, Gl.RED, Gl.UNSIGNED_BYTE, byteBuffer(bytes))
        gl.texParameteri(Gl.TEXTURE_2D, Gl.TEXTURE_MIN_FILTER, if (mipmaps) Gl.LINEAR_MIPMAP_LINEAR else Gl.LINEAR)
        gl.texParameteri(Gl.TEXTURE_2D, Gl.TEXTURE_MAG_FILTER, Gl.LINEAR)
        gl.texParameteri(Gl.TEXTURE_2D, Gl.TEXTURE_WRAP_S, Gl.CLAMP_TO_EDGE)
        gl.texParameteri(Gl.TEXTURE_2D, Gl.TEXTURE_WRAP_T, Gl.CLAMP_TO_EDGE)
        if (mipmaps) gl.generateMipmap(Gl.TEXTURE_2D)
        return t
    }

    /** Uploads one constellation drawing page per call, so start-up isn't held up by them. */
    private fun loadNextArtPage() {
        if (nextArtPage >= catalog.artPages) return
        val i = nextArtPage++
        val size = catalog.artPageSize
        val bytes = platform.open("constellation_art/page$i.r8").use { it.readBytes() }
        artTex[i] = loadR8(bytes, size, size, mipmaps = true)
    }

    private fun starVertices(): FloatArray {
        val s = catalog.stars
        val out = FloatArray(s.count * 7)
        for (i in 0 until s.count) {
            val c = starColor(s.bv[i])
            out[i * 7] = s.xyz[i * 3]; out[i * 7 + 1] = s.xyz[i * 3 + 1]; out[i * 7 + 2] = s.xyz[i * 3 + 2]
            out[i * 7 + 3] = s.mag[i]
            out[i * 7 + 4] = c[0]; out[i * 7 + 5] = c[1]; out[i * 7 + 6] = c[2]
        }
        return out
    }

    private fun buildLines() {
        val v = FloatList(1 shl 16)
        for (c in catalog.constellations) {
            val first = v.size / 8
            for (chain in c.lines) for (k in 0 until chain.size / 3 - 1) addSegment(v, chain, k * 3, chain, k * 3 + 3)
            conRanges[c.abbr] = intArrayOf(first, v.size / 8 - first)
        }
        conLines = Mesh(gl, intArrayOf(3, 3, 2), v.toArray())

        v.clear()
        for (chain in catalog.boundaries) tessellate(v, chain, 1.0)
        boundaryLines = Mesh(gl, intArrayOf(3, 3, 2), v.toArray())

        // Equatorial grid: hour circles every 15°, parallels every 10°.
        v.clear()
        for (h in 0 until 24) {
            val ra = h * 15.0
            tessellate(v, chainOf((-88..88 step 4).map { Vec3.fromRaDecDeg(ra, it.toDouble()) }), 2.0)
        }
        for (dec in -80..80 step 10) tessellate(v, chainOf((0..360 step 4).map { Vec3.fromRaDecDeg(it.toDouble(), dec.toDouble()) }), 2.0)
        eqGrid = Mesh(gl, intArrayOf(3, 3, 2), v.toArray())

        // Altitude-azimuth grid, in the horizon frame (x east, y north, z up).
        v.clear()
        fun hz(az: Double, alt: Double) = Vec3(sin(az * DEG) * cos(alt * DEG), cos(az * DEG) * cos(alt * DEG), sin(alt * DEG))
        for (az in 0 until 360 step 15) tessellate(v, chainOf((0..88 step 4).map { hz(az.toDouble(), it.toDouble()) }), 2.0)
        for (alt in 10..80 step 10) tessellate(v, chainOf((0..360 step 4).map { hz(it.toDouble(), alt.toDouble()) }), 2.0)
        hzGrid = Mesh(gl, intArrayOf(3, 3, 2), v.toArray())

        v.clear()
        tessellate(v, chainOf((0..360 step 3).map { Frames.ECLIPTIC_TO_EQUATORIAL * Vec3.fromSpherical(it * DEG, 0.0) }), 2.0)
        eclipticLine = Mesh(gl, intArrayOf(3, 3, 2), v.toArray())
    }

    private fun chainOf(points: List<Vec3>): FloatArray {
        val out = FloatArray(points.size * 3)
        points.forEachIndexed { i, p -> out[i * 3] = p.x.toFloat(); out[i * 3 + 1] = p.y.toFloat(); out[i * 3 + 2] = p.z.toFloat() }
        return out
    }

    /** Adds a chain of directions as segments no longer than [maxDeg], following great circles. */
    private fun tessellate(v: FloatList, chain: FloatArray, maxDeg: Double) {
        for (k in 0 until chain.size / 3 - 1) {
            val a = Vec3(chain[k * 3].toDouble(), chain[k * 3 + 1].toDouble(), chain[k * 3 + 2].toDouble())
            val b = Vec3(chain[k * 3 + 3].toDouble(), chain[k * 3 + 4].toDouble(), chain[k * 3 + 5].toDouble())
            val ang = acos((a dot b).coerceIn(-1.0, 1.0)) * RAD
            val n = max(1, kotlin.math.ceil(ang / maxDeg).toInt())
            var prev = a
            for (i in 1..n) {
                val p = slerp(a, b, i.toDouble() / n)
                val seg = floatArrayOf(prev.x.toFloat(), prev.y.toFloat(), prev.z.toFloat(), p.x.toFloat(), p.y.toFloat(), p.z.toFloat())
                addSegment(v, seg, 0, seg, 3)
                prev = p
            }
        }
    }

    private fun slerp(a: Vec3, b: Vec3, t: Double): Vec3 = (a * (1 - t) + b * t).normalized()

    /** Six vertices (two triangles) for the segment from a[ia..] to b[ib..]. */
    private fun addSegment(v: FloatList, a: FloatArray, ia: Int, b: FloatArray, ib: Int) {
        val corners = floatArrayOf(0f, -1f, 1f, -1f, 1f, 1f, 0f, -1f, 1f, 1f, 0f, 1f)
        for (c in 0 until 6) {
            v.add(a[ia], a[ia + 1], a[ia + 2], b[ib], b[ib + 1], b[ib + 2], corners[c * 2], corners[c * 2 + 1])
        }
    }

    private fun buildArt() {
        val v = FloatList(1 shl 16)
        artRanges.clear()
        for (art in catalog.art) {
            val first = v.size / 5
            val g = art.grid
            fun put(i: Int, j: Int) { val o = (j * g + i) * 5; for (k in 0 until 5) v.add(art.vertices[o + k]) }
            for (j in 0 until g - 1) for (i in 0 until g - 1) {
                put(i, j); put(i + 1, j); put(i + 1, j + 1)
                put(i, j); put(i + 1, j + 1); put(i, j + 1)
            }
            artRanges += intArrayOf(first, v.size / 5 - first)
        }
        artMesh = Mesh(gl, intArrayOf(3, 2), v.toArray())
    }

    private fun dsoVertices(): FloatArray {
        val v = FloatList(catalog.deepSky.size * 54)
        val corners = floatArrayOf(-1f, -1f, 1f, -1f, 1f, 1f, -1f, -1f, 1f, 1f, -1f, 1f)
        for (d in catalog.deepSky) {
            val type = dsoSymbol(d.type)
            val mag = (d.mag ?: if (d.isMessier || d.name.isNotEmpty()) 9.0 else 12.0).toFloat()
            val size = if (d.isMessier) 7.5f else 6f
            for (c in 0 until 6) v.add(d.dir.x.toFloat(), d.dir.y.toFloat(), d.dir.z.toFloat(), corners[c * 2], corners[c * 2 + 1], type, size, mag, 0f)
        }
        return v.toArray()
    }

    private fun buildAtlas() {
        val sp = density * labelScale
        val entries = ArrayList<LabelAtlas.Entry>()
        val cardinal = LabelStyle(14f * sp, 650)
        for (c in CARDINALS) entries += LabelAtlas.Entry("card:$c", c, cardinal)
        for (b in Body.entries) entries += LabelAtlas.Entry("body:${b.name}", b.label, LabelStyle(13.5f * sp, 560))
        val conStyle = LabelStyle(10.5f * sp, 520, letterSpacingEm = 0.16f, uppercase = true)
        for (c in catalog.constellations) entries += LabelAtlas.Entry("con:${c.abbr}", c.name, conStyle)
        val refStyle = LabelStyle(11f * sp, 520)
        entries += LabelAtlas.Entry("ref:sun", "Sun, to scale", refStyle)
        entries += LabelAtlas.Entry("ref:earth", "Earth, to scale", refStyle)
        val starStyle = LabelStyle(12f * sp, 430)
        for ((i, name) in catalog.namedStars) entries += LabelAtlas.Entry("star:$i", name, starStyle)
        val dsoStyle = LabelStyle(11f * sp, 430)
        catalog.deepSky.forEachIndexed { i, d ->
            if (d.isMessier || d.name.isNotEmpty()) entries += LabelAtlas.Entry("dso:$i", if (d.name.isNotEmpty()) d.name else d.id, dsoStyle)
        }
        atlas = LabelAtlas.build(platform, entries, 2048, min(4096, gl.getInteger(Gl.MAX_TEXTURE_SIZE).takeIf { it > 0 } ?: 4096))
        atlasTex = loadR8(atlas.pixels, atlas.width, atlas.height, mipmaps = false)
    }

    // -----------------------------------------------------------------------------------------
    // Per frame

    fun draw(input: FrameInput) {
        if (nextArtPage < catalog.artPages && lastFrame != null) loadNextArtPage()
        uploadDetail()
        val jd = Time.jdUt(input.epochMs)
        val key = "${input.epochMs}/${input.observer}"
        if (key != cacheKey) {
            cacheWorld = Frames.worldMatrix(jd, input.observer.lat, input.observer.lon)
            cacheBodies = Ephemeris.all(jd, input.observer)
            cacheKey = key
        }
        val world = cacheWorld
        val bodies = cacheBodies
        val layers = input.layers
        val look = input.look
        val proj = Projector(world, input.view, input.fovDeg, width, height, layers.refraction)

        val sun = bodies.first { it.body == Body.SUN }
        val moon = bodies.first { it.body == Body.MOON }
        val sunH = world * sun.dir
        val moonH = world * moon.dir
        val sunAlt = sunH.lat() * RAD
        val moonAlt = moonH.lat() * RAD
        val atmosphere = layers.atmosphere
        val skySunAlt = if (atmosphere) sunAlt else -90.0
        val moonGlow = if (atmosphere) moon.illuminated * Projector.smoothstep(-4.0, 12.0, moonAlt) else 0.0
        val day = Projector.smoothstep(-6.0, 6.0, skySunAlt)
        val limit = limitingMagnitude(input.fovDeg, skySunAlt, moonGlow, if (atmosphere) look.lightPollution.toDouble() else 0.0)
        updateFocus(input, proj)
        val keep = (1 - focus).toFloat()   // how much of the rest of the sky stays

        gl.viewport(0, 0, width, height)
        gl.disable(Gl.DEPTH_TEST)
        gl.disable(Gl.CULL_FACE)
        gl.clearColor(0f, 0f, 0f, 1f)
        gl.clear(Gl.COLOR_BUFFER_BIT)
        val nightMode = if (look.nightMode) 1f else 0f

        // 1. Sky and Milky Way.
        gl.disable(Gl.BLEND)
        skyProg.use()
        setProjection(skyProg, proj, world)
        skyProg.set("uSun", sunH); skyProg.set("uSunAlt", skySunAlt.toFloat())
        skyProg.set("uMoon", moonH); skyProg.set("uMoonGlow", moonGlow.toFloat())
        skyProg.set("uPollution", if (atmosphere) look.lightPollution else 0f)
        skyProg.set("uMilkyWay", (if (layers.milkyWay) look.milkyWay else 0f) * keep)
        skyProg.set("uExposure", ((0.85 + 0.35 * Projector.smoothstep(40.0, 120.0, input.fovDeg)) * (1 - 0.96 * focus)).toFloat())
        skyProg.set("uNight", nightMode)
        bindTexture(0, mwTex); skyProg.setInt("uMwTex", 0)
        skyProg.set("uDegPerPx", (input.fovDeg / min(width, height)).toFloat())
        fullscreen.draw(Gl.TRIANGLES)

        gl.enable(Gl.BLEND)
        gl.blendFunc(Gl.ONE, Gl.ONE_MINUS_SRC_ALPHA)
        val lineFade = (1 - 0.65 * day).toFloat() * keep * keep

        // 2. Constellation drawings: strongest near the middle of the view and for the selection.
        val selectedCon = (input.selection as? SkyObject.ConstellationObj)?.abbr
        if (layers.constellationArt && look.artOpacity > 0f) {
            artProg.use()
            setProjection(artProg, proj, world)
            artProg.set("uNight", nightMode)
            artProg.setInt("uTex", 0)
            val centre = proj.j2000Of(proj.horizonAt(width / 2.0, height / 2.0))
            val wide = Projector.smoothstep(70.0, 140.0, input.fovDeg)
            catalog.art.forEachIndexed { i, art ->
                val tex = artTex[art.page]
                if (tex == 0) return@forEachIndexed
                val ang = acos((art.centre dot centre).coerceIn(-1.0, 1.0)) * RAD
                val near = 1 - Projector.smoothstep(input.fovDeg * 0.12, input.fovDeg * 0.55, ang)
                var a = look.artOpacity * (0.22 + 0.5 * near) * (1 - 0.5 * wide)
                if (art.abbr == selectedCon) a = 0.42f + 0.3 * look.artOpacity
                a *= lineFade
                if (a < 0.01) return@forEachIndexed
                bindTexture(0, tex)
                artProg.set("uColor", ART_COLOR.withAlpha(a.toFloat()))
                val r = artRanges[i]
                artMesh.draw(Gl.TRIANGLES, r[0], r[1])
            }
        }

        // Lines.
        lineProg.use()
        setProjection(lineProg, proj, world)
        lineProg.set("uNight", nightMode)
        fun lines(mesh: Mesh, color: Rgba, widthDp: Float, gapDp: Float, horizonFrame: Boolean = false, first: Int = 0, count: Int = mesh.vertexCount) {
            lineProg.set("uColor", color.withAlpha(color.a * lineFade))
            lineProg.set("uWidth", widthDp * density)
            lineProg.set("uGap", gapDp * density)
            lineProg.set("uHorizonFrame", if (horizonFrame) 1f else 0f)
            mesh.draw(Gl.TRIANGLES, first, count)
        }
        if (layers.equatorialGrid) lines(eqGrid, EQ_GRID, 1f, 0f)
        if (layers.horizonGrid) lines(hzGrid, HZ_GRID, 1f, 0f, horizonFrame = true)
        if (layers.boundaries) lines(boundaryLines, BOUNDARY, 1f, 0f)
        if (layers.ecliptic) lines(eclipticLine, ECLIPTIC, 1.2f, 0f)
        if (layers.constellationLines) lines(conLines, CON_LINE, 1.1f, 5.5f)
        selectedCon?.let { abbr -> conRanges[abbr]?.let { r -> lines(conLines, CON_SELECTED, 1.7f, 5.5f, first = r[0], count = r[1]) } }

        // 3. Deep-sky markers (fainter ones appear as you zoom in).
        val dsoLimit = dsoLimit(input.fovDeg, limit)
        if (layers.deepSky) {
            markerProg.use()
            setProjection(markerProg, proj, world)
            markerProg.set("uNight", nightMode)
            markerProg.set("uScreen", 0f)
            markerProg.set("uLimit", dsoLimit.toFloat())
            markerProg.set("uDensity", density)
            markerProg.set("uTime", input.animSeconds.toFloat())
            markerProg.set("uColor", DSO_COLOR.withAlpha(DSO_COLOR.a * lineFade))
            dsoMarkers.draw(Gl.TRIANGLES)
        }

        // 4. Stars, added on top of each other like light.
        gl.blendFunc(Gl.ONE, Gl.ONE)
        starProg.use()
        setProjection(starProg, proj, world)
        setStarUniforms(input, limit, atmosphere)
        starProg.set("uBright", input.look.starBrightness * (1 - 0.88f * focus.toFloat()))
        starMesh.draw(Gl.POINTS, 0, catalog.stars.countBrighterThan((limit + 0.2).toFloat()))
        if (input.warp > 0.01f) drawStreaks(input, proj)
        if (focus > 0.001) drawStarDisc(input)
        gl.blendFunc(Gl.ONE, Gl.ONE)

        // 5. Sun, Moon and planets, furthest first so nearer ones cover them.
        val discs = ArrayList<Pair<BodyState, Pt>>()
        tmp.clear()
        for (b in bodies.sortedByDescending { it.distance }) {
            if (!layers.planets && b.body.isPlanet) continue
            val c = proj.camera(b.dir)
            val p = proj.screenOfCamera(c) ?: continue
            val rPx = b.radiusDeg * DEG * proj.pxPerRadianAt(c)
            val minR = when (b.body) { Body.SUN -> 5.5 * density; Body.MOON -> 8.0 * density; else -> 0.0 }
            if (b.body.isPlanet && rPx < 2.2 * density) {
                val tint = PLANET_TINT.getValue(b.body)
                tmp.add(b.dir.x.toFloat(), b.dir.y.toFloat(), b.dir.z.toFloat(), b.magnitude.toFloat(), tint[0], tint[1], tint[2])
            } else if (proj.onScreen(p, max(rPx, minR) * 3 + 40)) {
                discs += b to p
            }
        }
        if (tmp.size > 0) {
            bodyPoints.update(tmp.data, tmp.size)
            setStarUniforms(input, max(limit, 1.5), atmosphere)
            starProg.set("uExtinction", 0f)
            bodyPoints.draw(Gl.POINTS)
        }
        if (discs.isNotEmpty()) {
            gl.blendFunc(Gl.ONE, Gl.ONE_MINUS_SRC_ALPHA)
            bodyProg.use()
            bodyProg.set("uViewport", width.toFloat(), height.toFloat())
            bodyProg.set("uNight", nightMode)
            bodyProg.setInt("uTex", 0); bodyProg.setInt("uRings", 1); bodyProg.setInt("uTexHd", 2)
            val sunGeo = sun.dir * sun.distance
            for ((b, p) in discs) {
                // Zoomed in on the Sun, it's drawn like any star up close: granulation, spots,
                // darker redder edges and a corona, in its colour from the star scale.
                val rPx = b.radiusDeg * DEG * proj.pxPerRadianAt(proj.camera(b.dir))
                val sunSphere = if (b.body == Body.SUN) Projector.smoothstep(12.0 * density, 28.0 * density, rPx) else 0.0
                if (sunSphere < 1.0) {
                    bodyProg.use()
                    bodyProg.set("uFadeOut", (1 - sunSphere).toFloat())
                    drawBody(b, p, proj, sunGeo, day)
                }
                if (sunSphere > 0.0) {
                    drawStarSphere(input, StarPhysics.SUN, p, rPx, sunSphere, quadR = 2.2)
                    gl.blendFunc(Gl.ONE, Gl.ONE_MINUS_SRC_ALPHA)
                }
            }
        }

        // 6. Ground.
        if (layers.ground) {
            groundProg.use()
            groundProg.set("uView", input.view)
            groundProg.set("uScale", proj.scale.toFloat())
            setAspect(groundProg)
            groundProg.set("uSunAlt", sunAlt.toFloat())
            groundProg.set("uSun", sunH)
            groundProg.set("uMoonGlow", moonGlow.toFloat())
            groundProg.set("uOpacity", look.groundOpacity)
            groundProg.set("uNight", nightMode)
            fullscreen.draw(Gl.TRIANGLES)
        }

        // 7. Selection ring and arrow, the to-scale reference, then labels.
        drawSelection(input, proj, bodies)
        drawReference(input, proj, bodies)
        drawLabels(input, proj, bodies, limit, day)

        lastFrame = FrameOutput(proj, bodies, limit, sunAlt, input.epochMs)
    }

    private fun setProjection(p: Program, proj: Projector, world: Mat3) {
        p.set("uWorld", world)
        p.set("uView", proj.view)
        p.set("uScale", proj.scale.toFloat())
        setAspect(p)
        p.set("uViewport", width.toFloat(), height.toFloat())
        p.set("uRefraction", if (proj.refraction) 1f else 0f)
    }

    private fun setAspect(p: Program) {
        val short = min(width, height).toFloat()
        p.set("uAspect", short / width, short / height)
    }

    private fun setStarUniforms(input: FrameInput, limit: Double, atmosphere: Boolean) {
        starProg.set("uLimit", limit.toFloat())
        starProg.set("uMaxPoint", maxPoint)
        starProg.set("uDensity", density)
        starProg.set("uBright", input.look.starBrightness)
        starProg.set("uExtinction", if (atmosphere) 1f else 0f)
        starProg.set("uTwinkle", if (input.look.twinkle && atmosphere) 1f else 0f)
        starProg.set("uTime", (input.animSeconds % 1000.0).toFloat())
        starProg.set("uNight", if (input.look.nightMode) 1f else 0f)
        starProg.set("uSpikes", if (input.look.spikes) 1f else 0f)
    }

    private fun bindTexture(unit: Int, tex: Int) {
        gl.activeTexture(Gl.TEXTURE0 + unit)
        gl.bindTexture(Gl.TEXTURE_2D, tex)
    }

    /**
     * Faintest magnitude shown. About 6.3 for a wide view of a dark sky (what eyes see),
     * deeper as you zoom (like binoculars), much brighter in twilight, moonlight and town light.
     */
    private fun limitingMagnitude(fov: Double, sunAlt: Double, moonGlow: Double, pollution: Double): Double {
        val zoom = 2.6 * log10((100.0 / fov).coerceAtLeast(1.0))
        var lim = 6.4 + min(zoom, 3.4)
        lim -= 2.2 * pollution + 1.1 * moonGlow
        val dusk = Projector.smoothstep(-18.0, -4.0, sunAlt)
        lim -= dusk * (lim - 1.2) * 0.9
        val day = Projector.smoothstep(-4.0, 4.0, sunAlt)
        lim = lim * (1 - day) + (-1.2) * day
        return lim
    }

    /** Faintest deep-sky object marked: only the showpieces in a wide view, many more zoomed in. */
    private fun dsoLimit(fov: Double, limit: Double): Double =
        min(limit - 1.0, 4.6 + 4.2 * log10((90.0 / fov).coerceAtLeast(0.5)))

    private fun drawBody(b: BodyState, p: Pt, proj: Projector, sunGeo: Vec3, day: Double) {
        val c = proj.camera(b.dir)
        val minR = when (b.body) { Body.SUN -> 5.5 * density; Body.MOON -> 8.0 * density; else -> 2.2 * density }
        val rPx = max(b.radiusDeg * DEG * proj.pxPerRadianAt(c), minR)
        val toward = -b.dir
        val viewT = proj.view.transposed()
        val worldT = proj.world.transposed()
        val rightW = worldT * (viewT * Vec3(1.0, 0.0, 0.0))
        val right = (rightW - toward * (rightW dot toward)).normalized()
        val up = toward cross right
        val light = (sunGeo - b.dir * b.distance).normalized()
        val kind = when (b.body) { Body.SUN -> 2f; Body.MOON -> 1f; Body.SATURN -> 3f; else -> 0f }
        val glowDp = when (b.body) { Body.SUN -> 10.0; Body.MOON -> 5.0 + 9 * b.illuminated; Body.VENUS, Body.JUPITER -> 2.5; else -> 1.2 }
        val glowRadii = 1 + glowDp * density * 8 / rPx
        val quad = max(if (b.body == Body.SATURN) 2.4 else 1.0, min(glowRadii, 60.0))
        bodyProg.set("uCentre", p.x.toFloat(), (height - p.y).toFloat())
        bodyProg.set("uExtent", (quad * rPx).toFloat())
        bodyProg.set("uQuad", quad.toFloat())
        bodyProg.set("uRight", right); bodyProg.set("uUp", up); bodyProg.set("uToward", toward)
        bodyProg.set("uLight", light); bodyProg.set("uPole", b.body.pole); bodyProg.set("uMeridian", b.primeMeridian)
        bodyProg.set("uKind", kind)
        val glow = when (b.body) {
            Body.SUN -> 1.6
            Body.MOON -> 0.35 + 0.55 * b.illuminated
            else -> 0.25
        } * (1 - 0.7 * day)
        // Small discs get relatively more glow, so a planet or a thin Moon stays easy to spot.
        val glowScale = if (b.body == Body.SUN) 1f else (8f * density / rPx.toFloat()).coerceIn(0.08f, 1f)
        bodyProg.set("uGlow", glow.toFloat() * glowScale)
        val gc = when (b.body) { Body.SUN -> StarColour.of(StarPhysics.SUN_TEMPERATURE).let { Rgba(it[0], it[1], it[2]) }; Body.MOON -> Rgba(0.75f, 0.82f, 0.95f); else -> Rgba(1f, 0.95f, 0.85f) }
        bodyProg.set("uGlowColor", gc.r, gc.g, gc.b)
        bodyProg.set("uFade", if (b.body.isPlanet) (1 - 0.6 * day).toFloat() else 1f)
        bodyProg.set("uEarthshine", if (b.body == Body.MOON) BodyLighting.earthshine(1 - b.illuminated) else 0f)
        bindTexture(1, ringTex)
        bindTexture(0, bodyTex.getValue(b.body))
        val hd = detailTexture(b.body, rPx)
        bindTexture(2, hd ?: bodyTex.getValue(b.body))
        // Fade the large map in over half a second once it's ready.
        bodyProg.set("uHdMix", if (hd == null) 0f else ((System.nanoTime() - (hdReadyAt[b.body] ?: 0L)) / 0.5e9).coerceIn(0.0, 1.0).toFloat())
        bodyQuad.draw(Gl.TRIANGLE_STRIP)
    }

    /**
     * The large map for [body] if it's loaded. Asks for it once the disc is more than about
     * 100 dp across, so zooming in on the Moon or Jupiter sharpens it after a moment.
     */
    private fun detailTexture(body: Body, radiusPx: Double): Int? {
        if (body.texture !in HD_MAPS || maxTexture < 4096) return null
        val now = System.nanoTime()
        if (radiusPx > 50 * density) {
            hdLastUse[body] = now
            if (hdTex[body] == null && body !in hdLoading) {
                hdLoading += body
                hdLoader.execute {
                    runCatching { platform.decodeImage("textures/hd/${body.texture}.jpg") }
                        .onSuccess { hdReady.add(body to it) }
                        .onFailure { hdLoading.remove(body) }
                }
            }
        }
        return hdTex[body]
    }

    /** Uploads maps that finished decoding, and frees ones not needed for 20 seconds. */
    private fun uploadDetail() {
        while (true) {
            val (body, img) = hdReady.poll() ?: break
            val t = gl.genTexture()
            gl.bindTexture(Gl.TEXTURE_2D, t)
            gl.pixelStorei(Gl.UNPACK_ALIGNMENT, 1)
            gl.texImage2D(Gl.TEXTURE_2D, 0, Gl.RGBA8, img.width, img.height, Gl.RGBA, Gl.UNSIGNED_BYTE, img.rgba)
            gl.texParameteri(Gl.TEXTURE_2D, Gl.TEXTURE_MIN_FILTER, Gl.LINEAR_MIPMAP_LINEAR)
            gl.texParameteri(Gl.TEXTURE_2D, Gl.TEXTURE_MAG_FILTER, Gl.LINEAR)
            gl.texParameteri(Gl.TEXTURE_2D, Gl.TEXTURE_WRAP_S, Gl.REPEAT)
            gl.texParameteri(Gl.TEXTURE_2D, Gl.TEXTURE_WRAP_T, Gl.CLAMP_TO_EDGE)
            gl.generateMipmap(Gl.TEXTURE_2D)
            hdTex[body] = t
            hdReadyAt[body] = System.nanoTime()
            hdLoading.remove(body)
        }
        val now = System.nanoTime()
        val stale = hdTex.keys.filter { now - (hdLastUse[it] ?: 0L) > 20_000_000_000L }
        for (b in stale) { gl.deleteTexture(hdTex.remove(b)!!); hdLastUse.remove(b); hdReadyAt.remove(b) }
    }

    // -----------------------------------------------------------------------------------------
    // Selection

    /** Where a selected object is on the sky, or null if it isn't drawn. */
    fun directionOf(obj: SkyObject, bodies: List<BodyState>): Vec3? = when (obj) {
        is SkyObject.Star -> catalog.stars.dir(obj.index)
        is SkyObject.Planet -> bodies.firstOrNull { it.body == obj.body }?.dir
        is SkyObject.DeepSkyObj -> catalog.deepSky.getOrNull(obj.index)?.dir
        is SkyObject.ConstellationObj -> catalog.constellation(obj.abbr)?.label
    }

    /** Works out whether we're zoomed in on one star, and how far. */
    private fun updateFocus(input: FrameInput, proj: Projector) {
        focus = 0.0; focusStar = -1
        val sel = input.selection as? SkyObject.Star ?: return
        val c = proj.camera(catalog.stars.dir(sel.index))
        val p = proj.screenOfCamera(c) ?: return
        val off = hypot(p.x - width / 2.0, p.y - height / 2.0)
        val short = min(width, height).toDouble()
        // Starts at 0.4 degrees and is complete by 0.02, for a star near the middle of the screen.
        val z = Projector.smoothstep(0.0, 1.0, (ln(0.4) - ln(input.fovDeg)) / (ln(0.4) - ln(0.02)))
        val near = 1 - Projector.smoothstep(short * 0.45, short * 0.7, off)   // allows for sitting above the card
        focus = z * near
        if (focus <= 0.0) return
        focusStar = sel.index
        focusPt = p
        focusR = max(short * starDiscFraction(objects.starPhysics(sel.index).radius, input.fovDeg), 4.0 * density)
    }

    /** The star we've zoomed in on, as a generated sphere (see Shaders.STAR_DISC_FS). */
    private fun drawStarDisc(input: FrameInput) {
        if (focusStar < 0) return
        drawStarSphere(input, objects.starPhysics(focusStar), focusPt, focusR, Projector.smoothstep(0.0, 0.5, focus))
    }

    /**
     * A star as a generated sphere of [radius] pixels centred at [p] (y down): granulation,
     * spots, limb darkening, corona. Used for a star you've zoomed into and for the Sun.
     */
    private fun drawStarSphere(input: FrameInput, phys: StarPhysics, p: Pt, radius: Double, alpha: Double, quadR: Double = 3.0) {
        val t = phys.temperature
        gl.blendFunc(Gl.ONE, Gl.ONE_MINUS_SRC_ALPHA)
        discProg.use()
        discProg.set("uViewport", width.toFloat(), height.toFloat())
        discProg.set("uCentre", p.x.toFloat(), (height - p.y).toFloat())
        discProg.set("uRadius", radius.toFloat())
        discProg.set("uQuad", (radius * quadR).toFloat())
        discProg.set("uQuadR", quadR.toFloat())
        discProg.set("uAlpha", alpha.toFloat())
        discProg.set("uTime", (input.animSeconds % 3600.0).toFloat())
        discProg.set("uNight", if (input.look.nightMode) 1f else 0f)
        // A rotation axis tilted towards us by an amount that depends on the star.
        val seed = phys.seed
        val a = (seed * 2654435761L % 1000) / 1000.0 * 2 * PI
        val tilt = 0.6 + ((seed * 40503L) % 1000) / 1000.0 * 0.7
        val pole = Vec3(sin(tilt) * cos(a), cos(tilt), sin(tilt) * sin(a)).normalized()
        val meridian = (Vec3(0.0, 0.0, 1.0) - pole * pole.z).normalized()
        discProg.set("uPole", pole); discProg.set("uMeridian", meridian)
        discProg.set("uSpin", (input.animSeconds * 2 * PI / 300 % (2 * PI)).toFloat())
        val c = StarColour.of(t)
        discProg.set("uStarColor", c[0], c[1], c[2])
        val l = StarColour.of(t * 0.7)
        discProg.set("uLimbColor", l[0] * 0.75f, l[1] * 0.75f, l[2] * 0.75f)
        val hot = Projector.smoothstep(7000.0, 12000.0, t)
        discProg.set("uHot", hot.toFloat())
        discProg.set("uCellScale", when (phys.starClass) {
            StarClass.SUPERGIANT -> 4.5f
            StarClass.BRIGHT_GIANT -> 7f
            StarClass.GIANT -> 11f
            StarClass.SUBGIANT -> 26f
            StarClass.MAIN_SEQUENCE -> 70f
            StarClass.WHITE_DWARF -> 90f
        })
        discProg.set("uSpots", when {
            t > 7000 -> 0.0
            // Sun-like and cooler dwarfs have spots; a few sunspot groups make the Sun look like the Sun.
            phys.starClass == StarClass.MAIN_SEQUENCE -> 0.28 + 0.45 * Projector.smoothstep(5800.0, 3200.0, t)
            phys.starClass == StarClass.SUPERGIANT -> 0.25
            else -> 0.12
        }.toFloat())
        discProg.set("uLimbDark", (0.78 - 0.4 * hot).toFloat())
        discProg.set("uCorona", (if (phys.starClass == StarClass.SUPERGIANT || phys.starClass == StarClass.GIANT) 0.75 else 1.0 - 0.15 * hot).toFloat())
        discProg.set("uSeed", (seed % 997).toFloat())
        val dwarf = phys.starClass == StarClass.MAIN_SEQUENCE || phys.starClass == StarClass.SUBGIANT
        discProg.set("uSpotFreq", if (dwarf) 14f else 2.6f)
        discProg.set("uBands", if (dwarf) 1f else 0f)
        bodyQuad.draw(Gl.TRIANGLE_STRIP)
    }

    /**
     * While diving in on something, the brightest stars stream outwards from the middle of the
     * screen: each gets a streak back towards the centre, longer the faster we go.
     */
    private fun drawStreaks(input: FrameInput, proj: Projector) {
        val warp = input.warp.toDouble()
        val cx = width / 2.0; val cy = height / 2.0
        val stars = catalog.stars
        val n = min(stars.countBrighterThan(7.5f), 6000)
        streakVerts.clear()
        var count = 0
        for (i in 0 until n) {
            if (count >= 1024) break
            val p = proj.screen(stars.dir(i)) ?: continue
            if (!proj.onScreen(p, 0.0)) continue
            val dx = p.x - cx; val dy = p.y - cy
            val d = hypot(dx, dy)
            if (d < 8 * density) continue
            val bright = ((7.5 - stars.mag[i]) / 6.0).coerceIn(0.05, 1.0)
            val len = d * 0.5 * warp
            val ux = dx / d; val uy = dy / d
            val w = (0.5 + 1.1 * bright) * density
            val col = starColor(stars.bv[i])
            val a = (warp * (0.25 + 0.75 * bright)).toFloat()
            // Head at the star, tail towards the centre; y flipped to GL's up.
            val hx = p.x; val hy = height - p.y
            val tx = p.x - ux * len; val ty = height - (p.y - uy * len)
            val nx = -(-uy) * w; val ny = ux * w   // perpendicular (in GL's y-up frame)
            fun v(x: Double, y: Double, alpha: Float) = streakVerts.add(x.toFloat(), y.toFloat(), col[0] * alpha, col[1] * alpha, col[2] * alpha, alpha)
            v(hx + nx, hy + ny, a); v(hx - nx, hy - ny, a); v(tx + nx, ty + ny, 0f)
            v(hx - nx, hy - ny, a); v(tx - nx, ty - ny, 0f); v(tx + nx, ty + ny, 0f)
            count++
        }
        if (count == 0) return
        streakMesh.update(streakVerts.data, streakVerts.size)
        gl.blendFunc(Gl.ONE, Gl.ONE)
        streakProg.use()
        streakProg.set("uViewport", width.toFloat(), height.toFloat())
        streakProg.set("uNight", if (input.look.nightMode) 1f else 0f)
        streakMesh.draw(Gl.TRIANGLES)
    }

    // The Sun or Earth drawn to scale beside what you've zoomed to (see drawReference).
    private var refKey: String? = null
    private var refX = 0.0
    private var refY = 0.0
    private var refR = 0.0
    private var refAlpha = 0f
    private var refLeft = true
    private var refEdge = 0.0    // the label mustn't cross this x (the object's edge)

    /**
     * Beside a star or planet that Zoom has framed: the Sun (for stars) or the Earth (for planets,
     * the Moon and the Sun) at the same scale, so you can see how big it really is. It grows in
     * when the flight lands, and fades as you zoom away from that framing.
     */
    private fun drawReference(input: FrameInput, proj: Projector, bodies: List<BodyState>) {
        refKey = null
        val sel = input.selection ?: return
        val short = min(width, height).toDouble()
        val p: Pt
        val objR: Double      // pixels, including rings or glow that the reference mustn't overlap
        val ratio: Double     // reference radius / object radius
        val frameFov: Double
        val colour: Rgba
        when (sel) {
            is SkyObject.Star -> {
                if (sel.index != focusStar) return
                val phys = objects.starPhysics(sel.index)
                p = focusPt
                objR = focusR * 1.3
                ratio = 1 / phys.radius
                frameFov = starFrameFov(phys.radius, starFrameFraction(phys.radius))
                colour = StarColour.of(StarPhysics.SUN_TEMPERATURE).let { Rgba(it[0], it[1], it[2], 0.9f) }
                refKey = "ref:sun"
            }
            is SkyObject.Planet -> {
                val b = bodies.first { it.body == sel.body }
                val c = proj.camera(b.dir)
                p = proj.screenOfCamera(c) ?: return
                if (hypot(p.x - width / 2.0, p.y - height / 2.0) > short * 0.6) return
                val r = b.radiusDeg * DEG * proj.pxPerRadianAt(c)
                objR = r * (if (b.body == Body.SATURN) 2.35 else 1.05) + (if (b.body == Body.SUN) r * 0.15 else 0.0)
                ratio = EARTH_RADIUS_KM / b.body.radiusKm
                frameFov = bodyFrameFov(b)
                colour = REF_EARTH
                refKey = "ref:earth"
            }
            else -> return
        }
        val bodyR = if (sel is SkyObject.Star) focusR else objR / (if ((sel as SkyObject.Planet).body == Body.SATURN) 2.35 else 1.05)
        // Visible near the framing Zoom chose; gone a factor of ~4 either way.
        val away = abs(ln(input.fovDeg / frameFov))
        val near = 1 - Projector.smoothstep(0.6, 1.4, away)
        // Grows in (with a little overshoot) after the flight lands, when the ring locks on.
        val k = input.lock.toDouble()
        val grow = if (k >= 1) 1.0 else 1 + 2.2 * (k - 1).pow(3) + 1.2 * (k - 1).pow(2)
        refAlpha = (near * Projector.smoothstep(0.0, 0.4, k)).toFloat()
        if (refAlpha < 0.02f) { refKey = null; return }
        refR = max(bodyR * ratio, 1.6 * density) * grow
        val gap = 18 * density
        // On the left of the object if it fits, otherwise the right.
        refX = p.x - objR - gap - refR
        if (refX - refR < 8 * density) refX = p.x + objR + gap + refR
        refY = p.y
        refLeft = refX < p.x
        refEdge = if (refLeft) p.x - objR - 10 * density else p.x + objR + 10 * density
        tmp.clear()
        addScreenMarker(refX, height - refY, 11f, (max(refR, 2.0 * density) / 0.86 / density).toFloat(), refAlpha, 0f)
        screenMarkers.update(tmp.data, tmp.size)
        gl.blendFunc(Gl.ONE, Gl.ONE_MINUS_SRC_ALPHA)
        markerProg.use()
        markerProg.set("uScreen", 1f)
        markerProg.set("uViewport", width.toFloat(), height.toFloat())
        markerProg.set("uDensity", density)
        markerProg.set("uTime", input.animSeconds.toFloat())
        markerProg.set("uNight", if (input.look.nightMode) 1f else 0f)
        markerProg.set("uColor", colour)
        screenMarkers.draw(Gl.TRIANGLES)
    }

    private fun drawSelection(input: FrameInput, proj: Projector, bodies: List<BodyState>) {
        val sel = input.selection ?: return
        val dir = directionOf(sel, bodies) ?: return
        val c = proj.camera(dir)
        val p = proj.screenOfCamera(c)
        tmp.clear()
        val margin = 24.0 * density
        if (p != null && proj.onScreen(p, -margin)) {
            if (sel !is SkyObject.ConstellationObj) {
                val r = when (sel) {
                    is SkyObject.Planet -> {
                        val b = bodies.first { it.body == sel.body }
                        max(b.radiusDeg * DEG * proj.pxPerRadianAt(c) * 1.25 + 6 * density, 15.0 * density)
                    }
                    is SkyObject.DeepSkyObj -> max(catalog.deepSky[sel.index].sizeArcmin / 60 * DEG * proj.pxPerRadianAt(c) * 0.6, 15.0 * density)
                    is SkyObject.Star -> if (sel.index == focusStar) max(focusR * 1.18 + 6 * density, 15.0 * density) else 15.0 * density
                    else -> 15.0 * density
                }
                // Lock-on: the ring closes in from wider and fades up when something is picked.
                val e = 1 - (1 - input.lock.toDouble()).pow(3)
                // Zoomed right in on a star, the star itself is the marker: the ring fades away.
                val ringAlpha = e * (1 - Projector.smoothstep(0.25, 0.7, if (sel is SkyObject.Star && sel.index == focusStar) focus else 0.0))
                if (ringAlpha > 0.01) addScreenMarker(p.x, height - p.y, 9f, (r * (1 + 0.9 * (1 - e)) / density).toFloat(), ringAlpha.toFloat(), 0f)
            }
        } else {
            // Off screen or behind: an arrow on an ellipse inside the edges, pointing the way.
            val ang = atan2(c.y, c.x)
            val ax = width / 2.0 + cos(ang) * (width / 2.0 - 34 * density)
            val ay = height / 2.0 + sin(ang) * (height / 2.0 - 96 * density)
            addScreenMarker(ax, ay, 10f, 13f, 1f, ang.toFloat())
        }
        if (tmp.size == 0) return
        screenMarkers.update(tmp.data, tmp.size)
        gl.blendFunc(Gl.ONE, Gl.ONE_MINUS_SRC_ALPHA)
        markerProg.use()
        markerProg.set("uScreen", 1f)
        markerProg.set("uViewport", width.toFloat(), height.toFloat())
        markerProg.set("uDensity", density)
        markerProg.set("uTime", input.animSeconds.toFloat())
        markerProg.set("uNight", if (input.look.nightMode) 1f else 0f)
        markerProg.set("uColor", SELECT_COLOR)
        screenMarkers.draw(Gl.TRIANGLES)
    }

    private fun addScreenMarker(x: Double, yUp: Double, type: Float, sizeDp: Float, alpha: Float, rotation: Float) {
        val corners = floatArrayOf(-1f, -1f, 1f, -1f, 1f, 1f, -1f, -1f, 1f, 1f, -1f, 1f)
        for (c in 0 until 6) tmp.add(x.toFloat(), yUp.toFloat(), 0f, corners[c * 2], corners[c * 2 + 1], type, sizeDp, alpha, rotation)
    }

    // -----------------------------------------------------------------------------------------
    // Labels

    private class Placed(val x0: Double, val y0: Double, val x1: Double, val y1: Double)

    private fun drawLabels(input: FrameInput, proj: Projector, bodies: List<BodyState>, limit: Double, day: Double) {
        val layers = input.layers
        labelVerts.clear()
        val placed = ArrayList<Placed>(128)
        val fov = input.fovDeg
        val fade = (1 - 0.4 * day).toFloat()
        val sel = input.selection

        // With a solid-ish ground, nothing below the horizon gets a label.
        val hideBelow = layers.ground && input.look.groundOpacity > 0.5f
        fun belowHorizon(j2000: Vec3) = hideBelow && proj.horizon(j2000).z < -0.004

        // Places a label if it doesn't collide with one already placed. (x, y) is the anchor in
        // pixels (y down); [align]: 0 = left edge at x, 1 = centred, 2 = centred above.
        fun place(key: String, x: Double, y: Double, align: Int, color: Rgba, force: Boolean = false): Boolean {
            val r = atlas[key] ?: return false
            val w = r.w.toDouble(); val h = r.h.toDouble()
            val left = when (align) { 0 -> x; else -> x - w / 2 }
            val top = when (align) { 2 -> y - h; else -> y - h / 2 }
            if (left > width || top > height || left + w < 0 || top + h < 0) return false
            val box = Placed(left - 3, top - 1, left + w + 3, top + h + 1)
            if (!force && placed.any { it.x0 < box.x1 && box.x0 < it.x1 && it.y0 < box.y1 && box.y0 < it.y1 }) return false
            val color = if (force || focus <= 0.0) color else color.withAlpha(color.a * (1 - focus).toFloat())
            if (color.a < 0.02f) return false
            placed += box
            val x0 = left.roundToInt().toFloat(); val y0 = (height - top).roundToInt().toFloat()
            val x1 = x0 + r.w; val y1 = y0 - r.h
            fun vtx(x: Float, y: Float, u: Float, v: Float) = labelVerts.add(x, y, u, v, color.r, color.g, color.b, color.a)
            vtx(x0, y0, r.u0, r.v0); vtx(x1, y0, r.u1, r.v0); vtx(x1, y1, r.u1, r.v1)
            vtx(x0, y0, r.u0, r.v0); vtx(x1, y1, r.u1, r.v1); vtx(x0, y1, r.u0, r.v1)
            return true
        }

        // The to-scale reference's name, under it.
        refKey?.let { key ->
            // Centred under the reference, but kept clear of the object and on screen.
            val w = (atlas[key]?.w ?: 0).toDouble()
            var x = refX
            x = if (refLeft) min(x, refEdge - w / 2) else max(x, refEdge + w / 2)
            x = x.coerceIn(w / 2 + 6 * density, width - w / 2 - 6 * density)
            place(key, x, refY + max(refR, 2.0 * density) + 14 * density, 1, REF_TEXT.withAlpha(REF_TEXT.a * refAlpha), force = true)
        }

        // The selection first, so it always gets its label.
        when (sel) {
            is SkyObject.Star -> proj.screen(catalog.stars.dir(sel.index))?.let { p ->
                // Zoomed in on it: the name goes under the star instead of beside it.
                if (sel.index == focusStar && focus > 0.3) place("star:${sel.index}", p.x, p.y + focusR * 1.18 + 26 * density, 1, SELECT_TEXT, force = true)
                else place("star:${sel.index}", p.x + 18 * density, p.y, 0, SELECT_TEXT, force = true)
            }
            is SkyObject.DeepSkyObj -> proj.screen(catalog.deepSky[sel.index].dir)?.let { p -> place("dso:${sel.index}", p.x + 18 * density, p.y, 0, SELECT_TEXT, force = true) }
            else -> {}
        }

        // Sun, Moon and planets.
        for (b in bodies) {
            if (!layers.planets && b.body.isPlanet) continue
            val c = proj.camera(b.dir)
            val p = proj.screenOfCamera(c) ?: continue
            if (b.body.isPlanet && b.magnitude > limit + 1.5 && sel != SkyObject.Planet(b.body)) continue
            if (belowHorizon(b.dir) && sel != SkyObject.Planet(b.body)) continue
            val rPx = max(b.radiusDeg * DEG * proj.pxPerRadianAt(c), if (b.body.isPlanet) 3.0 * density else 6.5 * density)
            val col = if (sel == SkyObject.Planet(b.body)) SELECT_TEXT else PLANET_TEXT.withAlpha(PLANET_TEXT.a * fade)
            place("body:${b.body.name}", p.x, p.y + rPx + 6 * density + 8 * density, 1, col)
        }

        // Compass points on the horizon.
        if (layers.compass) {
            CARDINALS.forEachIndexed { i, name ->
                val az = i * 45.0 * DEG
                val p = proj.screenOfHorizon(Vec3(sin(az), cos(az), 0.012)) ?: return@forEachIndexed
                val main = i % 2 == 0
                if (!main && fov > 120) return@forEachIndexed
                place("card:$name", p.x, p.y - 4 * density, 2, if (i == 0) NORTH else CARDINAL.withAlpha(if (main) 0.92f else 0.55f), force = true)
            }
        }

        // Constellation names: only the major ones when zoomed out.
        if (layers.constellationNames) {
            val maxRank = when { fov > 110 -> 1; fov > 60 -> 2; else -> 3 }
            for (c in catalog.constellations) {
                if (c.rank > maxRank && c.abbr != (sel as? SkyObject.ConstellationObj)?.abbr) continue
                if (belowHorizon(c.label) && (sel as? SkyObject.ConstellationObj)?.abbr != c.abbr) continue
                val p = proj.screenOfHorizon(proj.world * c.label) ?: continue
                val selected = (sel as? SkyObject.ConstellationObj)?.abbr == c.abbr
                place("con:${c.abbr}", p.x, p.y, 1, if (selected) SELECT_TEXT else CON_TEXT.withAlpha(CON_TEXT.a * fade), force = selected)
            }
        }

        // Star names, brightest first, more as you zoom in.
        if (layers.starNames) {
            val nameLimit = min(limit - 1.0, 1.6 + 2.4 * log10((120.0 / fov).coerceAtLeast(1.0)) + 1.2 * ln((60.0 / fov).coerceAtLeast(1.0)))
            for ((i, _) in catalog.namedStars) {
                val m = catalog.stars.mag[i]
                if (m > nameLimit) break
                if (sel is SkyObject.Star && sel.index == i) continue   // already labelled
                val p = proj.screen(catalog.stars.dir(i)) ?: continue
                if (!proj.onScreen(p) || belowHorizon(catalog.stars.dir(i))) continue
                val dot = (2.0 + 1.6 * (nameLimit - m).coerceIn(0.0, 3.0)) * density
                val a = (0.55 + 0.35 * ((nameLimit - m) / 2).coerceIn(0.0, 1.0)).toFloat() * fade
                place("star:$i", p.x + dot + 4 * density, p.y, 0, STAR_TEXT.withAlpha(a))
                if (labelVerts.size > 48 * 200) break
            }
        }

        // Deep-sky names, once they're bright enough for the zoom.
        if (layers.deepSky) {
            val dsoLimit = dsoLimit(input.fovDeg, limit) - 0.6
            catalog.deepSky.forEachIndexed { i, d ->
                if (!(d.isMessier || d.name.isNotEmpty())) return@forEachIndexed
                val m = d.mag ?: 9.0
                if (m > dsoLimit) return@forEachIndexed
                val p = proj.screen(d.dir) ?: return@forEachIndexed
                if (!proj.onScreen(p) || belowHorizon(d.dir)) return@forEachIndexed
                place("dso:$i", p.x + 10 * density, p.y, 0, DSO_TEXT.withAlpha(DSO_TEXT.a * fade))
            }
        }

        if (labelVerts.size == 0) return
        labelMesh.update(labelVerts.data, labelVerts.size)
        gl.blendFunc(Gl.ONE, Gl.ONE_MINUS_SRC_ALPHA)
        labelProg.use()
        labelProg.set("uViewport", width.toFloat(), height.toFloat())
        labelProg.set("uNight", if (input.look.nightMode) 1f else 0f)
        bindTexture(0, atlasTex)
        labelProg.setInt("uTex", 0)
        labelMesh.draw(Gl.TRIANGLES)
    }

    companion object {
        val CARDINALS = listOf("N", "NE", "E", "SE", "S", "SW", "W", "NW")

        val ART_COLOR = Rgba(0.60f, 0.72f, 0.98f)
        val CON_LINE = Rgba.hex(0x86A9E6, 0.42f)
        val CON_SELECTED = Rgba.hex(0xC9DBFF, 0.95f)
        val BOUNDARY = Rgba.hex(0x7083B0, 0.26f)
        val EQ_GRID = Rgba.hex(0x4D79C0, 0.30f)
        val HZ_GRID = Rgba.hex(0x6FA07A, 0.30f)
        val ECLIPTIC = Rgba.hex(0xE0A848, 0.55f)
        val DSO_COLOR = Rgba.hex(0xB39DF0, 0.75f)
        val SELECT_COLOR = Rgba.hex(0xFFD27A, 0.95f)
        val SELECT_TEXT = Rgba.hex(0xFFE3A6, 1f)
        val PLANET_TEXT = Rgba.hex(0xFFE7C2, 0.95f)
        val STAR_TEXT = Rgba.hex(0xDCE6FA, 0.8f)
        val CON_TEXT = Rgba.hex(0x9DB6E6, 0.72f)
        val DSO_TEXT = Rgba.hex(0xC4B4F2, 0.72f)
        val CARDINAL = Rgba.hex(0xE9EEF7, 0.92f)
        val NORTH = Rgba.hex(0xFF7A66, 1f)
        val REF_EARTH = Rgba.hex(0x6FA3E8, 0.9f)
        val REF_TEXT = Rgba.hex(0xC9D3E6, 0.85f)

        /**
         * Radius of a star's close-up disc as a fraction of the screen's shorter side, at a field
         * of view of [fovDeg]. It grows as you zoom in, and giants come out bigger than dwarfs.
         * (Real stars are far too small to see as discs; this is a picture of the star, scaled
         * so you can look at it.)
         */
        fun starDiscFraction(radiusSun: Double, fovDeg: Double): Double =
            0.28 * (0.02 / fovDeg).pow(0.8) * starSize(radiusSun)

        /**
         * How much of the screen (radius, as a fraction of the shorter side) a star fills when Zoom
         * frames it: more for bigger stars, so Betelgeuse lands far bigger than Sirius.
         */
        fun starFrameFraction(radiusSun: Double): Double =
            min((0.10 + 0.045 * log10(max(radiusSun, 0.01))).coerceIn(0.07, 0.24), fitsWithReference(1.3, 1 / radiusSun))

        /**
         * The largest frame fraction that leaves room, on one side of an object reaching [extent]
         * times its radius, for a to-scale reference [ratio] times its radius and its label.
         */
        private fun fitsWithReference(extent: Double, ratio: Double) = 0.37 / (extent + 2 * ratio)

        /** The same for the Sun, Moon and planets, by their real radius: Jupiter lands bigger than Mercury. */
        fun bodyFrameFraction(body: Body): Double {
            val f = (0.12 + 0.07 * log10(body.radiusKm / EARTH_RADIUS_KM)).coerceIn(0.07, 0.28)
            // Saturn's rings reach 2.3 times its radius and must fit too, as must the Earth beside it.
            val extent = when (body) { Body.SATURN -> 2.35; Body.SUN -> 1.2; else -> 1.05 }
            return min(f, fitsWithReference(extent, EARTH_RADIUS_KM / body.radiusKm))
        }

        /** The field of view that frames [b] at [bodyFrameFraction]. */
        fun bodyFrameFov(b: BodyState): Double = b.radiusDeg / bodyFrameFraction(b.body)

        const val EARTH_RADIUS_KM = 6371.0
        const val SUN_RADIUS_KM = 695_700.0

        /** The field of view at which a star's disc is [fraction] of the shorter side in radius. */
        fun starFrameFov(radiusSun: Double, fraction: Double): Double =
            0.02 / (fraction / (0.28 * starSize(radiusSun))).pow(1.25)

        private fun starSize(radiusSun: Double) = (0.55 + 0.22 * log10(max(radiusSun, 0.01))).coerceIn(0.35, 1.25)

        /** Bodies with a large map in textures/hd/, loaded when you zoom in close. */
        val HD_MAPS = setOf("moon", "jupiter", "saturn", "neptune")

        /** Colour of a point-like planet. */
        val PLANET_TINT: Map<Body, FloatArray> = mapOf(
            Body.MERCURY to floatArrayOf(0.95f, 0.9f, 0.85f),
            Body.VENUS to floatArrayOf(1f, 0.97f, 0.88f),
            Body.MARS to floatArrayOf(1f, 0.62f, 0.42f),
            Body.JUPITER to floatArrayOf(1f, 0.93f, 0.80f),
            Body.SATURN to floatArrayOf(1f, 0.88f, 0.66f),
            Body.URANUS to floatArrayOf(0.75f, 0.95f, 1f),
            Body.NEPTUNE to floatArrayOf(0.6f, 0.72f, 1f),
            Body.PLUTO to floatArrayOf(0.9f, 0.85f, 0.8f),
        )

        /** Colour of a star's point of light from its B-V index (the same scale as its card picture). */
        fun starColor(bv: Float): FloatArray = StarColour.point(StarColour.kelvinFromBv(bv))

        fun dsoSymbol(type: String): Float = when (type) {
            "galaxy" -> 0f
            "open cluster" -> 1f
            "globular cluster" -> 2f
            "nebula", "supernova remnant", "dark nebula" -> 3f
            "planetary nebula" -> 4f
            else -> 5f
        }
    }
}

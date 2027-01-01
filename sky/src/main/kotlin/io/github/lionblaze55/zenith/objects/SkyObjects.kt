/*
 * Questions about objects on the sky: what's under your finger, where something is, what it's
 * called, what a search finds.
 */
package io.github.lionblaze55.zenith.objects

import io.github.lionblaze55.zenith.astro.BodyState
import io.github.lionblaze55.zenith.astro.DEG
import io.github.lionblaze55.zenith.astro.Vec3
import io.github.lionblaze55.zenith.data.SkyCatalog
import io.github.lionblaze55.zenith.render.FrameOutput
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max

class SkyObjects(val catalog: SkyCatalog) {

    // ---- Tapping ----

    /**
     * What's under a tap at (x, y) pixels in the last frame. Falls back to the constellation there.
     * [density] is pixels per dp.
     *
     * Everything drawn within reach of the finger gets a score, and the lowest wins: its distance
     * from the finger, minus a head start for being bright (you probably meant the bright star, not
     * the faint one a little closer) or for being a planet.
     */
    fun pick(frame: FrameOutput, x: Double, y: Double, density: Float, deepSkyShown: Boolean, planetsShown: Boolean = true): SkyObject? {
        val p = frame.projector
        val reach = TAP_REACH * density
        var best: SkyObject? = null
        var bestScore = Double.MAX_VALUE
        fun offer(obj: SkyObject, score: Double) {
            if (score < bestScore) {
                bestScore = score
                best = obj
            }
        }

        for (b in frame.bodies) {
            if (b.body.isPlanet && !planetsShown) continue
            val inCamera = p.camera(b.dir)
            val at = p.screenOfCamera(inCamera) ?: continue
            val radius = b.radiusDeg * DEG * p.pxPerRadianAt(inCamera)
            // Too faint to be drawn and not zoomed in on: don't pick something you can't see.
            if (b.body.isPlanet && b.magnitude > frame.limitMag + 1.5 && radius < 2 * density) continue
            val fromEdge = max(hypot(at.x - x, at.y - y) - radius, 0.0)
            if (fromEdge < reach) offer(SkyObject.Planet(b.body), fromEdge - PLANET_HEAD_START * density)
        }

        // Up to 99,000 stars: throw out the ones nowhere near with a quick comparison of directions
        // before working out screen positions. The view stretches towards the edges, so allow 1.6
        // times the reach here and measure properly afterwards.
        val tap = p.j2000At(x, y)
        val near = cos(reach / p.pxPerRadian * 1.6)
        val stars = catalog.stars
        for (i in 0 until stars.countBrighterThan(frame.limitMag.toFloat())) {
            if (stars.cosFrom(i, tap) < near) continue
            val at = p.screen(stars.dir(i)) ?: continue
            val distance = hypot(at.x - x, at.y - y)
            if (distance < reach) offer(SkyObject.Star(i), distance - (frame.limitMag - stars.mag[i]) * STAR_HEAD_START * density)
        }

        if (deepSkyShown) catalog.deepSky.forEachIndexed { i, d ->
            val mag = d.mag ?: 9.0
            if (mag > frame.limitMag - 1) return@forEachIndexed
            val at = p.screen(d.dir) ?: return@forEachIndexed
            val distance = hypot(at.x - x, at.y - y)
            // The extra 4 dp settles ties in favour of the star.
            val headStart = (frame.limitMag - mag) * DEEP_SKY_HEAD_START - 4
            if (distance < reach) offer(SkyObject.DeepSkyObj(i), distance - headStart * density)
        }
        return best ?: constellationAt(tap)?.let { SkyObject.ConstellationObj(it) }
    }

    /** The constellation a J2000 direction falls in, judged by its nearest naked-eye star. */
    fun constellationAt(dir: Vec3): String? {
        val stars = catalog.stars
        val info = catalog.starInfo
        return (0 until stars.countBrighterThan(5.5f)).asSequence()
            .filter { info[it].constellation.isNotEmpty() }
            .maxByOrNull { stars.cosFrom(it, dir) }
            ?.let { info[it].constellation }
    }

    /** The constellation whose stick figure passes closest to a J2000 direction. */
    fun nearestFigure(dir: Vec3): String = catalog.constellations.minBy { it.distanceTo(dir) }.abbr

    /** J2000 direction of an object, given the planets' current positions. */
    fun directionOf(obj: SkyObject, bodies: List<BodyState>): Vec3? = when (obj) {
        is SkyObject.Star -> catalog.stars.dir(obj.index)
        is SkyObject.Planet -> bodies.firstOrNull { it.body == obj.body }?.dir
        is SkyObject.DeepSkyObj -> catalog.deepSky.getOrNull(obj.index)?.dir
        is SkyObject.ConstellationObj -> catalog.constellation(obj.abbr)?.label
    }

    // ---- Names ----

    fun name(obj: SkyObject): String = when (obj) {
        is SkyObject.Star -> starName(obj.index)
        is SkyObject.Planet -> obj.body.label
        is SkyObject.DeepSkyObj -> catalog.deepSky[obj.index].title
        is SkyObject.ConstellationObj -> catalog.constellation(obj.abbr)?.name ?: obj.abbr
    }

    /** The best name star [i] has: "Betelgeuse", else "ζ Orionis", else "HIP 26727". */
    fun starName(i: Int): String {
        val s = catalog.starInfo[i]
        return when {
            s.name.isNotEmpty() -> s.name
            s.designation.isNotEmpty() -> s.designation
            s.hip > 0 -> "HIP ${s.hip}"
            else -> "Star"
        }
    }

    // ---- Search ----

    private val searcher = Search(catalog)

    /** Objects matching what was typed, best first. */
    fun search(query: String, limit: Int = 60): List<SearchHit> = searcher.find(query, limit)

    // ---- What stars are like ----

    private val physicsCache = HashMap<Int, StarPhysics>()

    /** What can be worked out about star [i] from its catalog entry. Called from the UI and the GL thread. */
    fun starPhysics(i: Int): StarPhysics = synchronized(physicsCache) {
        physicsCache.getOrPut(i) {
            val s = catalog.starInfo[i]
            StarPhysics.fromCatalog(
                mag = catalog.stars.mag[i].toDouble(), bv = catalog.stars.bv[i].toDouble(),
                distancePc = s.distancePc, spectral = s.spectral, seed = if (s.hip > 0) s.hip else i + 1,
            )
        }
    }

    private companion object {
        /** How far from an object a tap may land, in dp: about a fingertip. */
        const val TAP_REACH = 30.0

        // Head starts in pick(), in dp: for planets, and for stars and deep-sky objects per
        // magnitude they're brighter than the faintest thing drawn.
        const val PLANET_HEAD_START = 14
        const val STAR_HEAD_START = 3.5
        const val DEEP_SKY_HEAD_START = 2.5
    }
}

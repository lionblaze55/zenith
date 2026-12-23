/*
 * Finding things on the sky and describing them: what's under your finger, what a search
 * matches, and the facts shown on an object's card.
 */
package io.github.lionblaze55.zenith.objects

import io.github.lionblaze55.zenith.astro.Body
import io.github.lionblaze55.zenith.astro.BodyState
import io.github.lionblaze55.zenith.astro.DEG
import io.github.lionblaze55.zenith.astro.Frames
import io.github.lionblaze55.zenith.astro.Observer
import io.github.lionblaze55.zenith.astro.RAD
import io.github.lionblaze55.zenith.astro.Time
import io.github.lionblaze55.zenith.astro.Vec3
import io.github.lionblaze55.zenith.data.SkyCatalog
import io.github.lionblaze55.zenith.render.FrameOutput
import io.github.lionblaze55.zenith.render.SkyObject
import java.text.Normalizer
import kotlin.math.hypot

class SkyObjects(val catalog: SkyCatalog) {

    // -----------------------------------------------------------------------------------------
    // Tapping

    /**
     * What's under a tap at (x, y) pixels in the last frame, preferring bright things and
     * planets. Falls back to the constellation there. [density] is pixels per dp.
     */
    fun pick(frame: FrameOutput, x: Double, y: Double, density: Float, deepSkyShown: Boolean, planetsShown: Boolean = true): SkyObject? {
        val p = frame.projector
        val reach = 30.0 * density
        var best: SkyObject? = null
        var bestScore = Double.MAX_VALUE

        for (b in frame.bodies) {
            if (b.body.isPlanet && !planetsShown) continue
            val c = p.camera(b.dir)
            val s = p.screenOfCamera(c) ?: continue
            val r = maxOf(b.radiusDeg * DEG * p.pxPerRadianAt(c), 0.0)
            // Too faint to be drawn and not zoomed in on: don't pick something you can't see.
            if (b.body.isPlanet && b.magnitude > frame.limitMag + 1.5 && r < 2 * density) continue
            val d = hypot(s.x - x, s.y - y)
            if (d < r + reach) {
                val score = (d - r).coerceAtLeast(0.0) - 14 * density     // planets win ties
                if (score < bestScore) { bestScore = score; best = SkyObject.Planet(b.body) }
            }
        }

        val tap = p.j2000At(x, y)
        val cosReach = kotlin.math.cos(reach / p.pxPerRadian * 1.6)
        val stars = catalog.stars
        val n = stars.countBrighterThan(frame.limitMag.toFloat())
        for (i in 0 until n) {
            val ix = i * 3
            val dot = stars.xyz[ix] * tap.x + stars.xyz[ix + 1] * tap.y + stars.xyz[ix + 2] * tap.z
            if (dot < cosReach) continue
            val s = p.screen(stars.dir(i)) ?: continue
            val d = hypot(s.x - x, s.y - y)
            if (d > reach) continue
            val score = d - (frame.limitMag - stars.mag[i]) * 3.5 * density
            if (score < bestScore) { bestScore = score; best = SkyObject.Star(i) }
        }

        if (deepSkyShown) {
            catalog.deepSky.forEachIndexed { i, o ->
                val m = o.mag ?: 9.0
                if (m > frame.limitMag - 1) return@forEachIndexed
                val s = p.screen(o.dir) ?: return@forEachIndexed
                val d = hypot(s.x - x, s.y - y)
                if (d < reach) {
                    val score = d - (frame.limitMag - m) * 2.5 * density + 4 * density
                    if (score < bestScore) { bestScore = score; best = SkyObject.DeepSkyObj(i) }
                }
            }
        }
        return best ?: constellationAt(tap)?.let { SkyObject.ConstellationObj(it) }
    }

    /** The constellation a direction falls in, judged by its nearest naked-eye star. */
    fun constellationAt(dir: Vec3): String? {
        val info = catalog.starInfo
        val stars = catalog.stars
        val n = stars.countBrighterThan(5.5f)
        var best = -2.0; var con: String? = null
        for (i in 0 until n) {
            val ix = i * 3
            val dot = stars.xyz[ix] * dir.x + stars.xyz[ix + 1] * dir.y + stars.xyz[ix + 2] * dir.z
            if (dot > best && info[i].constellation.isNotEmpty()) { best = dot; con = info[i].constellation }
        }
        return con
    }

    /** J2000 direction of an object, given the planets' current positions. */
    fun directionOf(obj: SkyObject, bodies: List<BodyState>): Vec3? = when (obj) {
        is SkyObject.Star -> catalog.stars.dir(obj.index)
        is SkyObject.Planet -> bodies.firstOrNull { it.body == obj.body }?.dir
        is SkyObject.DeepSkyObj -> catalog.deepSky.getOrNull(obj.index)?.dir
        is SkyObject.ConstellationObj -> catalog.constellation(obj.abbr)?.label
    }

    // -----------------------------------------------------------------------------------------
    // Names

    fun name(obj: SkyObject): String = when (obj) {
        is SkyObject.Star -> starName(obj.index)
        is SkyObject.Planet -> obj.body.label
        is SkyObject.DeepSkyObj -> catalog.deepSky[obj.index].title
        is SkyObject.ConstellationObj -> catalog.constellation(obj.abbr)?.name ?: obj.abbr
    }

    private val physicsCache = HashMap<Int, StarPhysics>()

    /** What we can work out about star [i] from its catalogue entry (its card and its colour). */
    fun starPhysics(i: Int): StarPhysics = synchronized(physicsCache) {
        physicsCache.getOrPut(i) {
            val s = catalog.starInfo[i]
            StarPhysics.fromCatalog(
                catalog.stars.mag[i].toDouble(), catalog.stars.bv[i].toDouble(), s.distancePc, s.spectral,
                if (s.hip > 0) s.hip else i + 1)
        }
    }

    fun starName(i: Int): String {
        val s = catalog.starInfo[i]
        return when {
            s.name.isNotEmpty() -> s.name
            s.designation.isNotEmpty() -> s.designation
            s.hip > 0 -> "HIP ${s.hip}"
            else -> "Star"
        }
    }

    // -----------------------------------------------------------------------------------------
    // Search

    data class Hit(val obj: SkyObject, val title: String, val subtitle: String, val rank: Int)

    private class Entry(val obj: SkyObject, val title: String, val subtitle: String, val keys: List<String>, val weight: Int)

    private val index: List<Entry> by lazy { buildIndex() }

    private fun buildIndex(): List<Entry> {
        val out = ArrayList<Entry>()
        for (b in Body.entries) {
            val kind = when (b) { Body.SUN -> "Star"; Body.MOON -> "Moon"; Body.PLUTO -> "Dwarf planet"; else -> "Planet" }
            out += Entry(SkyObject.Planet(b), b.label, kind, listOf(b.label), 0)
        }
        for (c in catalog.constellations) {
            out += Entry(SkyObject.ConstellationObj(c.abbr), c.name, "Constellation · ${c.english}",
                listOf(c.name, c.english, c.abbr, c.genitive), 1)
        }
        val info = catalog.starInfo
        for (i in info.indices) {
            val s = info[i]
            if (s.name.isEmpty() && (s.designation.isEmpty() || catalog.stars.mag[i] > 6)) continue
            val con = catalog.constellation(s.constellation)?.name ?: s.constellation
            val title = s.name.ifEmpty { s.designation }
            val sub = buildString {
                append("Star")
                if (s.name.isNotEmpty() && s.designation.isNotEmpty()) append(" · ").append(s.designation)
                else if (con.isNotEmpty()) append(" in ").append(con)
            }
            out += Entry(SkyObject.Star(i), title, sub, listOfNotNull(s.name, s.designation, if (s.hip > 0) "HIP ${s.hip}" else null), 2)
        }
        catalog.deepSky.forEachIndexed { i, d ->
            if (!d.isMessier && d.name.isEmpty() && (d.mag ?: 99.0) > 10) return@forEachIndexed
            val kind = d.type.replaceFirstChar { it.uppercase() }
            val sub = listOf(kind, if (d.name.isNotEmpty()) d.id else "", d.altId).filter { it.isNotEmpty() }.joinToString(" · ")
            out += Entry(
                SkyObject.DeepSkyObj(i), d.title, sub, listOf(d.id, d.altId, d.name, d.id.replace(" ", "")),
                if (d.isMessier) 2 else 3,
            )
        }
        return out
    }

    /** Objects matching [query], best first. */
    fun search(query: String, limit: Int = 60): List<Hit> {
        val q = fold(query)
        if (q.isEmpty()) return emptyList()
        val hits = ArrayList<Hit>()
        for (e in index) {
            var best = Int.MAX_VALUE
            for (k in e.keys) {
                val f = fold(k)
                val r = when {
                    f == q -> 0
                    f.startsWith(q) -> 1
                    f.split(' ', '-').any { it.startsWith(q) } -> 2
                    q.length >= 3 && f.contains(q) -> 3
                    else -> Int.MAX_VALUE
                }
                if (r < best) best = r
            }
            if (best != Int.MAX_VALUE) hits += Hit(e.obj, e.title, e.subtitle, best * 10 + e.weight)
        }
        return hits.sortedWith(compareBy({ it.rank }, { it.title.length })).take(limit)
    }

    /** Lower-case, accents removed and Greek letters spelled out, so "eps ori" finds "ε Orionis". */
    private fun fold(s: String): String {
        var t = s.lowercase().trim()
        for ((g, word) in GREEK) t = t.replace(g, word)
        t = Normalizer.normalize(t, Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "")
        return t.replace(Regex("\\s+"), " ")
    }

    // -----------------------------------------------------------------------------------------
    // Where an object is now

    /** Altitude and azimuth (degrees) of a J2000 direction for [obs] at [epochMs]. */
    fun altAz(dir: Vec3, epochMs: Long, obs: Observer): Pair<Double, Double> {
        val h = Frames.worldMatrix(Time.jdUt(epochMs), obs.lat, obs.lon) * dir
        return Frames.altitude(h) to Frames.azimuth(h)
    }

    companion object {
        private val GREEK = listOf(
            "α" to "alpha", "β" to "beta", "γ" to "gamma", "δ" to "delta", "ε" to "epsilon", "ζ" to "zeta",
            "η" to "eta", "θ" to "theta", "ι" to "iota", "κ" to "kappa", "λ" to "lambda", "μ" to "mu",
            "ν" to "nu", "ξ" to "xi", "ο" to "omicron", "π" to "pi", "ρ" to "rho", "σ" to "sigma",
            "τ" to "tau", "υ" to "upsilon", "φ" to "phi", "χ" to "chi", "ψ" to "psi", "ω" to "omega",
            "¹" to "1", "²" to "2", "³" to "3",
        )

        /** Compass name for an azimuth, like "NE" or "SSW". */
        fun compass(az: Double): String {
            val names = listOf("N", "NNE", "NE", "ENE", "E", "ESE", "SE", "SSE", "S", "SSW", "SW", "WSW", "W", "WNW", "NW", "NNW")
            return names[(((az % 360 + 360) % 360 + 11.25) / 22.5).toInt() % 16]
        }

        /** Right ascension as "5h 55m 10s" from a J2000 direction. */
        fun raText(dir: Vec3): String {
            val h = dir.lon() * RAD / 15
            val hh = h.toInt(); val mm = ((h - hh) * 60).toInt(); val ss = (((h - hh) * 60 - mm) * 60).toInt()
            return "${hh}h ${mm}m ${ss}s"
        }

        /** Declination as "+7° 24′" from a J2000 direction. */
        fun decText(dir: Vec3): String {
            val d = dir.lat() * RAD
            val sign = if (d < 0) "−" else "+"
            val a = kotlin.math.abs(d)
            val deg = a.toInt(); val min = ((a - deg) * 60).toInt()
            return "$sign$deg° ${min}′"
        }
    }
}

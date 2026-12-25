/*
 * Everything on the sky that doesn't move (much): stars, constellations and their drawings,
 * and deep-sky objects. Loaded once from assets/ (built by tools/data/build_assets.py).
 *
 * Stars are kept in flat arrays sorted brightest first, so "every star brighter than X" is
 * always the first N entries. The renderer uploads them once and just draws a prefix.
 */
package io.github.lionblaze55.zenith.data

import io.github.lionblaze55.zenith.astro.RAD
import io.github.lionblaze55.zenith.astro.Vec3
import io.github.lionblaze55.zenith.astro.angleBetween
import org.json.JSONArray
import org.json.JSONObject
import java.io.DataInputStream
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.max

/** Star positions and brightness, brightest first. */
class Stars(
    val count: Int,
    /** x, y, z per star: J2000 unit vectors. */
    val xyz: FloatArray,
    val mag: FloatArray,
    /** B-V colour index: about -0.3 (blue-white) to 2 (deep orange). */
    val bv: FloatArray,
) {
    fun dir(i: Int) = Vec3(xyz[i * 3].toDouble(), xyz[i * 3 + 1].toDouble(), xyz[i * 3 + 2].toDouble())

    /** How many stars are at least as bright as [limit]. */
    fun countBrighterThan(limit: Float): Int {
        var lo = 0; var hi = count
        while (lo < hi) { val m = (lo + hi) ushr 1; if (mag[m] <= limit) lo = m + 1 else hi = m }
        return lo
    }
}

/** Names and facts for one star, from starinfo.tsv. */
data class StarInfo(
    val hip: Int, val name: String, val designation: String, val constellation: String,
    /** Parsecs, or null if unknown. */
    val distancePc: Double?, val spectral: String,
)

data class Constellation(
    val abbr: String,
    /** Latin name, like "Ursa Major". */
    val name: String,
    /** English name, like "Great Bear". */
    val english: String,
    val genitive: String,
    val label: Vec3,
    /** 1 = major and well known, 3 = faint and obscure. Decides when its name appears. */
    val rank: Int,
    /** Stick figure as chains of J2000 unit vectors (x, y, z, x, y, z, ...). */
    val lines: List<FloatArray>,
    val about: String,
) {
    /** Every point of the stick figure. */
    val points: List<Vec3> by lazy {
        lines.flatMap { l -> (0 until l.size / 3).map { Vec3(l[it * 3].toDouble(), l[it * 3 + 1].toDouble(), l[it * 3 + 2].toDouble()) } }
    }

    /** Degrees from [label] to the furthest end of the figure, at least 5. */
    val reach: Double by lazy { max(5.0, points.maxOfOrNull { angleBetween(it, label) * RAD } ?: 0.0) }
}

/** A constellation drawing: a [grid] x [grid] mesh of (x, y, z, u, v) vertices on atlas [page]. */
class ArtMesh(val abbr: String, val page: Int, val grid: Int, val vertices: FloatArray) {
    /** Middle of the drawing on the sky. */
    val centre: Vec3 by lazy {
        val c = (grid / 2) * grid + grid / 2
        Vec3(vertices[c * 5].toDouble(), vertices[c * 5 + 1].toDouble(), vertices[c * 5 + 2].toDouble())
    }
}

data class DeepSky(
    /** Catalog designation, like "M31" or "NGC 7000". */
    val id: String,
    /** Other designation, like "NGC 224" for M31. */
    val altId: String,
    /** Common name, like "Andromeda Galaxy", or "". */
    val name: String,
    /** "galaxy", "open cluster", "globular cluster", "nebula", "planetary nebula", ... */
    val type: String,
    val mag: Double?,
    /** Largest dimension in arcminutes, 0 if unknown. */
    val sizeArcmin: Double,
    val dir: Vec3,
) {
    val isMessier = id.startsWith("M") && id.drop(1).all { it.isDigit() }
    val title get() = name.ifEmpty { id }
}

class SkyCatalog(
    val stars: Stars,
    val constellations: List<Constellation>,
    /** IAU boundaries as chains of J2000 unit vectors. */
    val boundaries: List<FloatArray>,
    val art: List<ArtMesh>,
    val artPages: Int,
    val artPageSize: Int,
    val deepSky: List<DeepSky>,
    private val openInfo: () -> InputStream,
) {
    /** Star names and facts, read on first use (it's 2 MB of text). */
    val starInfo: List<StarInfo> by lazy { readStarInfo(openInfo()) }

    /** Named stars: index into [stars] and name. Read with [starInfo]. */
    val namedStars: List<Pair<Int, String>> by lazy {
        starInfo.mapIndexedNotNull { i, s -> if (s.name.isNotEmpty()) i to s.name else null }
    }

    /** Reads [starInfo] and [namedStars] now, so the first search or tap doesn't wait for them. */
    fun readNames() = check(namedStars.isNotEmpty()) { "no star names" }

    private val byAbbr = constellations.associateBy { it.abbr }
    fun constellation(abbr: String) = byAbbr[abbr]

    companion object {
        /** Loads everything except star names, which come later on demand. */
        fun load(open: (String) -> InputStream): SkyCatalog {
            val stars = readStars(open("stars.bin"))
            val cj = JSONObject(open("constellations.json").use { it.readBytes().decodeToString() })
            val cons = cj.getJSONArray("constellations").objects().map { c ->
                val label = c.getJSONArray("label")
                Constellation(
                    abbr = c.getString("abbr"), name = c.getString("name"), english = c.getString("english"),
                    genitive = c.getString("genitive"),
                    label = Vec3.fromRaDecDeg(label.getDouble(0), label.getDouble(1)),
                    rank = c.optInt("rank", 2),
                    lines = c.getJSONArray("lines").arrays().map { chain -> raDecChain(chain) },
                    about = c.optString("about"),
                )
            }
            val bounds = cj.getJSONArray("boundaries").arrays().map { raDecChain(it) }

            val aj = JSONObject(open("art.json").use { it.readBytes().decodeToString() })
            val art = aj.getJSONArray("art").objects().map { a ->
                val verts = a.getJSONArray("vertices")
                val f = FloatArray(verts.length() * 5)
                for (i in 0 until verts.length()) {
                    val v = verts.getJSONArray(i)
                    for (k in 0 until 5) f[i * 5 + k] = v.getDouble(k).toFloat()
                }
                ArtMesh(a.getString("abbr"), a.getInt("page"), a.getInt("grid"), f)
            }

            val dj = JSONObject(open("dso.json").use { it.readBytes().decodeToString() })
            val dsos = dj.getJSONArray("objects").objects().map { o ->
                DeepSky(
                    id = o.getString("id").replace("M ", "M"), altId = o.optString("alt"), name = o.optString("name"),
                    type = o.getString("type"), mag = if (o.isNull("mag")) null else o.getDouble("mag"),
                    sizeArcmin = o.optDouble("size", 0.0), dir = Vec3.fromRaDecDeg(o.getDouble("ra"), o.getDouble("dec")),
                )
            }
            return SkyCatalog(stars, cons, bounds, art, aj.getInt("pages"), aj.getInt("pageSize"), dsos) { open("starinfo.tsv") }
        }

        private fun readStars(input: InputStream): Stars {
            val bytes = input.use { DataInputStream(it).readBytes() }
            val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
            require(buf.getInt(0) == 0x3154535A) { "stars.bin: bad header" }   // "ZST1"
            val n = buf.getInt(4)
            val xyz = FloatArray(n * 3); val mag = FloatArray(n); val bv = FloatArray(n)
            buf.position(8)
            for (i in 0 until n) {
                xyz[i * 3] = buf.float; xyz[i * 3 + 1] = buf.float; xyz[i * 3 + 2] = buf.float
                mag[i] = buf.float; bv[i] = buf.float
            }
            return Stars(n, xyz, mag, bv)
        }

        private fun readStarInfo(input: InputStream): List<StarInfo> = input.bufferedReader().useLines { lines ->
            // 99,000 stars share 88 constellations and a few thousand spectral types: keep one copy of each.
            val seen = HashMap<String, String>()
            fun shared(s: String) = seen.getOrPut(s) { s }
            lines.filter { !it.startsWith("#") }.map { line ->
                val f = line.split('\t')
                StarInfo(f[0].toIntOrNull() ?: 0, f[1], f[2], shared(f[3]), f[4].toDoubleOrNull(), shared(f.getOrElse(5) { "" }))
            }.toList()
        }

        /** [[ra, dec], ...] in degrees as a flat array of unit vectors. */
        private fun raDecChain(a: JSONArray): FloatArray {
            val out = FloatArray(a.length() * 3)
            for (i in 0 until a.length()) {
                val p = a.getJSONArray(i)
                val ra = Math.toRadians(p.getDouble(0)); val dec = Math.toRadians(p.getDouble(1))
                out[i * 3] = (cos(dec) * cos(ra)).toFloat()
                out[i * 3 + 1] = (cos(dec) * sin(ra)).toFloat()
                out[i * 3 + 2] = sin(dec).toFloat()
            }
            return out
        }

        private fun JSONArray.objects() = (0 until length()).map { getJSONObject(it) }
        private fun JSONArray.arrays() = (0 until length()).map { getJSONArray(it) }
    }
}

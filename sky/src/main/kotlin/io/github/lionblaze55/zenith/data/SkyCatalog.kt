/*
 * Everything on the sky that doesn't move (much): stars, constellations and their drawings,
 * and deep-sky objects. Loaded once from app/src/main/assets/, where the files are put by
 * tools/data/build_assets.py (see docs/Sky-data.md). After that nothing here ever changes, so it's
 * safe to use from any thread.
 *
 * Stars are kept in flat arrays sorted brightest first, so "every star brighter than X" is
 * always the first N entries. The renderer uploads them once and just draws a prefix.
 */
package io.github.lionblaze55.zenith.data

import io.github.lionblaze55.zenith.astro.RAD
import io.github.lionblaze55.zenith.astro.Vec3
import io.github.lionblaze55.zenith.astro.angleBetween
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.max
import org.json.JSONArray
import org.json.JSONObject

/** Star positions and brightness, brightest first. */
class Stars(
    val count: Int,
    /** x, y, z per star: J2000 unit vectors. */
    val xyz: FloatArray,
    /** Visual magnitude. Smaller is brighter. */
    val mag: FloatArray,
    /** B-V colour index: about -0.3 (blue-white) to 2 (deep orange). */
    val bv: FloatArray,
) {
    /** Direction of star [i]. */
    fun dir(i: Int) = Vec3(xyz[i * 3].toDouble(), xyz[i * 3 + 1].toDouble(), xyz[i * 3 + 2].toDouble())

    /** Cosine of the angle between star [i] and [dir]: 1 is right on it. A quick way to compare distances. */
    fun cosFrom(i: Int, dir: Vec3): Double = xyz[i * 3] * dir.x + xyz[i * 3 + 1] * dir.y + xyz[i * 3 + 2] * dir.z

    /** How many stars are at least as bright as [limit]. They're the first that many. */
    fun countBrighterThan(limit: Float): Int {
        // The list is sorted, so halve the part that could hold the boundary until it's found.
        var low = 0
        var high = count
        while (low < high) {
            val middle = (low + high) / 2
            if (mag[middle] <= limit) low = middle + 1 else high = middle
        }
        return low
    }
}

/** Names and facts for one star, from starinfo.tsv. */
data class StarInfo(
    /** Hipparcos catalog number, 0 if it has none. */
    val hip: Int,
    /** Proper name, like "Betelgeuse", or "". */
    val name: String,
    /** Bayer or Flamsteed designation, like "α Orionis" or "61 Cygni", or "". */
    val designation: String,
    /** Constellation abbreviation, like "Ori". */
    val constellation: String,
    /** Parsecs, or null if unknown. */
    val distancePc: Double?,
    /** Spectral type, like "M2Ib", or "". */
    val spectral: String,
)

data class Constellation(
    /** Three-letter IAU abbreviation, like "UMa". */
    val abbr: String,
    /** Latin name, like "Ursa Major". */
    val name: String,
    /** English name, like "Great Bear". */
    val english: String,
    /** The form used in star names: "Ursae Majoris" in "α Ursae Majoris". */
    val genitive: String,
    /** Where its name goes: the middle of the figure. */
    val label: Vec3,
    /** 1 = major and well known, 3 = faint and obscure. Decides when its name appears. */
    val rank: Int,
    /** Stick figure as chains of J2000 unit vectors (x, y, z, x, y, z, ...). */
    val lines: List<FloatArray>,
    /** The story behind it, for its card. */
    val about: String,
) {
    /** Every point of the stick figure. */
    val points: List<Vec3> by lazy {
        lines.flatMap { chain -> chain.toList().chunked(3) { (x, y, z) -> Vec3(x.toDouble(), y.toDouble(), z.toDouble()) } }
    }

    /** Radians from [dir] to the nearest line of the figure. */
    fun distanceTo(dir: Vec3): Double = lines.minOf { chain ->
        (0 until chain.size / 3 - 1).minOf { i ->
            fun point(k: Int) = Vec3(chain[k * 3].toDouble(), chain[k * 3 + 1].toDouble(), chain[k * 3 + 2].toDouble())
            val a = point(i)
            val along = point(i + 1) - a
            // The closest point of the straight line between two stars, which is near enough to the curve on the sky.
            val t = ((dir - a) dot along) / (along dot along)
            angleBetween((a + along * t.coerceIn(0.0, 1.0)).normalized(), dir)
        }
    }

    /** Degrees from [label] to the furthest end of the figure, at least 5. */
    val reach: Double by lazy { max(5.0, points.maxOfOrNull { angleBetween(it, label) * RAD } ?: 0.0) }
}

/**
 * A constellation drawing: a [grid] x [grid] net of points laid over the sky, with the picture
 * stretched across it. Each vertex is x, y, z (where on the sky) and u, v (where in picture [page]
 * of textures/art/).
 */
class ArtMesh(val abbr: String, val page: Int, val grid: Int, val vertices: FloatArray) {
    /** Middle of the drawing on the sky. */
    val centre: Vec3 by lazy {
        val middle = ((grid / 2) * grid + grid / 2) * 5
        Vec3(vertices[middle].toDouble(), vertices[middle + 1].toDouble(), vertices[middle + 2].toDouble())
    }
}

/** A galaxy, cluster or nebula. */
data class DeepSky(
    /** Catalog designation, like "M31" or "NGC 7000". */
    val id: String,
    /** Other designation, like "NGC 224" for M31. */
    val altId: String,
    /** Common name, like "Andromeda Galaxy", or "". */
    val name: String,
    /** "galaxy", "open cluster", "globular cluster", "nebula", "planetary nebula", ... */
    val type: String,
    /** Visual magnitude, or null if the catalog doesn't say. */
    val mag: Double?,
    /** Largest dimension in arcminutes, 0 if unknown. */
    val sizeArcmin: Double,
    val dir: Vec3,
) {
    val isMessier = id.startsWith("M") && id.drop(1).all { it.isDigit() }
    /** The name to show: its common name, or its designation if it has none. */
    val title get() = name.ifEmpty { id }
}

/** Everything in the catalog files. Get one with [load]. */
class SkyCatalog(
    /** Positions, brightness and colours, which is all it takes to draw them. */
    val stars: Stars,
    val constellations: List<Constellation>,
    /** IAU boundaries as chains of J2000 unit vectors. */
    val boundaries: List<FloatArray>,
    val art: List<ArtMesh>,
    /** The drawings are packed onto this many square pictures, [artPageSize] pixels wide. */
    val artPages: Int,
    val artPageSize: Int,
    val deepSky: List<DeepSky>,
    private val openInfo: () -> InputStream,
) {
    /** Names and facts, in the same order as [stars]. Read on first use (it's 2 MB of text). */
    val starInfo: List<StarInfo> by lazy { readStarInfo(openInfo()) }

    /** Named stars: index into [stars] and name. Read with [starInfo]. */
    val namedStars: List<Pair<Int, String>> by lazy {
        starInfo.mapIndexedNotNull { i, s -> if (s.name.isNotEmpty()) i to s.name else null }
    }

    /** Reads [starInfo] and [namedStars] now, so the first search or tap doesn't wait for them. */
    fun readNames() = check(namedStars.isNotEmpty()) { "no star names" }

    private val byAbbr = constellations.associateBy { it.abbr }

    /** The constellation with an abbreviation like "Ori", or null if there's no such thing. */
    fun constellation(abbr: String) = byAbbr[abbr]

    companion object {
        /**
         * Loads everything except star names, which come later on demand. [open] opens a file from
         * assets/ by name.
         */
        fun load(open: (String) -> InputStream): SkyCatalog {
            val constellations = readJson(open("constellations.json"))
            val art = readJson(open("art.json"))
            val deepSky = readJson(open("dso.json"))
            return SkyCatalog(
                stars = readStars(open("stars.bin")),
                constellations = constellations.getJSONArray("constellations").objects().map(::readConstellation),
                boundaries = constellations.getJSONArray("boundaries").arrays().map(::directions),
                art = art.getJSONArray("art").objects().map(::readArt),
                artPages = art.getInt("pages"),
                artPageSize = art.getInt("pageSize"),
                deepSky = deepSky.getJSONArray("objects").objects().map(::readDeepSky),
                openInfo = { open("starinfo.tsv") },
            )
        }

        // The file formats are written down in docs/Sky-data.md.

        private fun readStars(input: InputStream): Stars {
            val bytes = input.use { it.readBytes() }
            val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
            require(buf.getInt() == 0x3154535A) { "stars.bin: bad header" }   // "ZST1"
            val n = buf.getInt()
            val xyz = FloatArray(n * 3)
            val mag = FloatArray(n)
            val bv = FloatArray(n)
            for (i in 0 until n) {
                for (axis in 0..2) xyz[i * 3 + axis] = buf.getFloat()
                mag[i] = buf.getFloat()
                bv[i] = buf.getFloat()
            }
            return Stars(n, xyz, mag, bv)
        }

        private fun readStarInfo(input: InputStream): List<StarInfo> = input.bufferedReader().useLines { lines ->
            // 99,000 stars share 88 constellations and a few thousand spectral types: keep one copy of each.
            val seen = HashMap<String, String>()
            fun shared(s: String) = seen.getOrPut(s) { s }
            lines.filter { !it.startsWith("#") }.map { line ->
                val column = line.split('\t')
                StarInfo(
                    hip = column[0].toIntOrNull() ?: 0,
                    name = column[1],
                    designation = column[2],
                    constellation = shared(column[3]),
                    distancePc = column[4].toDoubleOrNull(),
                    spectral = shared(column.getOrElse(5) { "" }),
                )
            }.toList()
        }

        private fun readConstellation(c: JSONObject): Constellation {
            val label = c.getJSONArray("label")
            return Constellation(
                abbr = c.getString("abbr"),
                name = c.getString("name"),
                english = c.getString("english"),
                genitive = c.getString("genitive"),
                label = Vec3.fromRaDecDeg(label.getDouble(0), label.getDouble(1)),
                rank = c.optInt("rank", 2),
                lines = c.getJSONArray("lines").arrays().map(::directions),
                about = c.optString("about"),
            )
        }

        private fun readArt(a: JSONObject): ArtMesh {
            val vertices = a.getJSONArray("vertices").arrays()
            val numbers = vertices.flatMap { v -> (0 until 5).map { v.getDouble(it).toFloat() } }
            return ArtMesh(a.getString("abbr"), a.getInt("page"), a.getInt("grid"), numbers.toFloatArray())
        }

        private fun readDeepSky(d: JSONObject) = DeepSky(
            id = d.getString("id").replace("M ", "M"),
            altId = d.optString("alt"),
            name = d.optString("name"),
            type = d.getString("type"),
            mag = if (d.isNull("mag")) null else d.getDouble("mag"),
            sizeArcmin = d.optDouble("size", 0.0),
            dir = Vec3.fromRaDecDeg(d.getDouble("ra"), d.getDouble("dec")),
        )

        /** [[ra, dec], ...] in degrees as a flat array of J2000 unit vectors: x, y, z, x, y, z, ... */
        private fun directions(points: JSONArray): FloatArray {
            val out = FloatArray(points.length() * 3)
            points.arrays().forEachIndexed { i, p ->
                val dir = Vec3.fromRaDecDeg(p.getDouble(0), p.getDouble(1))
                out[i * 3] = dir.x.toFloat()
                out[i * 3 + 1] = dir.y.toFloat()
                out[i * 3 + 2] = dir.z.toFloat()
            }
            return out
        }

        private fun readJson(input: InputStream) = JSONObject(input.use { it.readBytes().decodeToString() })
        private fun JSONArray.objects() = (0 until length()).map { getJSONObject(it) }
        private fun JSONArray.arrays() = (0 until length()).map { getJSONArray(it) }
    }
}

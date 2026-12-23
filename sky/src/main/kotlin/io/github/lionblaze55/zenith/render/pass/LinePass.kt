/*
 * Everything made of lines: constellation figures and borders, the two grids and the ecliptic.
 */
package io.github.lionblaze55.zenith.render.pass

import io.github.lionblaze55.zenith.astro.DEG
import io.github.lionblaze55.zenith.astro.Frames
import io.github.lionblaze55.zenith.astro.RAD
import io.github.lionblaze55.zenith.astro.Vec3
import io.github.lionblaze55.zenith.data.SkyCatalog
import io.github.lionblaze55.zenith.render.FloatList
import io.github.lionblaze55.zenith.render.Frame
import io.github.lionblaze55.zenith.render.Gl
import io.github.lionblaze55.zenith.render.Mesh
import io.github.lionblaze55.zenith.render.Program
import io.github.lionblaze55.zenith.render.Rgba
import kotlin.math.acos
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin


internal class LinePass(private val paint: Painter, private val catalog: SkyCatalog) {
    private val program = Program(paint.gl, LINE_VS, LINE_FS)

    /** First vertex and count of each constellation's lines in [figures], by abbreviation. */
    private val figureRanges = HashMap<String, IntArray>()
    private val figures = mesh {
        for (c in catalog.constellations) {
            val first = it.size / FLOATS
            for (chain in c.lines) for (k in 0 until chain.size / 3 - 1) segment(it, chain, k * 3, chain, k * 3 + 3)
            figureRanges[c.abbr] = intArrayOf(first, it.size / FLOATS - first)
        }
    }
    private val borders = mesh { for (chain in catalog.boundaries) curve(it, chain, 1.0) }

    /** Hour circles every 15°, parallels every 10°. */
    private val equatorialGrid = mesh { v ->
        for (h in 0 until 24) curve(v, chain((-88..88 step 4).map { Vec3.fromRaDecDeg(h * 15.0, it.toDouble()) }), 2.0)
        for (dec in -80..80 step 10) curve(v, chain((0..360 step 4).map { Vec3.fromRaDecDeg(it.toDouble(), dec.toDouble()) }), 2.0)
    }

    /** The altitude-azimuth grid, in the horizon frame (x east, y north, z up). */
    private val horizonGrid = mesh { v ->
        fun at(az: Int, alt: Int) = Vec3(sin(az * DEG) * cos(alt * DEG), cos(az * DEG) * cos(alt * DEG), sin(alt * DEG))
        for (az in 0 until 360 step 15) curve(v, chain((0..88 step 4).map { at(az, it) }), 2.0)
        for (alt in 10..80 step 10) curve(v, chain((0..360 step 4).map { at(it, alt) }), 2.0)
    }

    private val ecliptic = mesh { v ->
        curve(v, chain((0..360 step 3).map { Frames.ECLIPTIC_TO_EQUATORIAL * Vec3.fromSpherical(it * DEG, 0.0) }), 2.0)
    }

    fun draw(f: Frame) {
        paint.blend(Blend.OVER)
        program.begin(f)
        program.projectSky(f)
        val l = f.layers
        if (l.equatorialGrid) lines(f, equatorialGrid, EQUATORIAL_GRID, 1f)
        if (l.horizonGrid) {
            program.set("uHorizonFrame", 1f)
            lines(f, horizonGrid, HORIZON_GRID, 1f)
        }
        program.set("uHorizonFrame", 0f)
        if (l.boundaries) lines(f, borders, BORDER, 1f)
        if (l.ecliptic) lines(f, ecliptic, ECLIPTIC, 1.2f)
        if (l.constellationLines) lines(f, figures, FIGURE, 1.1f, gapDp = 5.5f)
        figureRanges[f.selectedConstellation]?.let { (first, count) ->
            lines(f, figures, FIGURE_SELECTED, 1.7f, gapDp = 5.5f, first, count)
        }
    }

    private fun lines(
        f: Frame, mesh: Mesh, colour: Rgba, widthDp: Float, gapDp: Float = 0f, first: Int = 0, count: Int = mesh.vertexCount,
    ) {
        program.set("uColor", colour.withAlpha(colour.a * f.lineFade))
        program.set("uWidth", widthDp * f.density)
        program.set("uGap", gapDp * f.density)
        mesh.draw(Gl.TRIANGLES, first, count)
    }

    // ---- Building the meshes ----

    private fun mesh(fill: (FloatList) -> Unit) = Mesh(paint.gl, intArrayOf(3, 3, 2), FloatList(1 shl 14).also(fill).toArray())

    private fun chain(points: List<Vec3>) = FloatArray(points.size * 3) {
        val p = points[it / 3]
        when (it % 3) { 0 -> p.x; 1 -> p.y; else -> p.z }.toFloat()
    }

    /** Adds a chain of directions as segments no longer than [maxDeg], following great circles. */
    private fun curve(v: FloatList, chain: FloatArray, maxDeg: Double) {
        for (k in 0 until chain.size / 3 - 1) {
            fun point(i: Int) = Vec3(chain[i * 3].toDouble(), chain[i * 3 + 1].toDouble(), chain[i * 3 + 2].toDouble())
            val a = point(k); val b = point(k + 1)
            val n = max(1, ceil(acos((a dot b).coerceIn(-1.0, 1.0)) * RAD / maxDeg).toInt())
            val steps = chain((0..n).map { i -> val t = i.toDouble() / n; if (i == 0) a else (a * (1 - t) + b * t).normalized() })
            for (i in 0 until n) segment(v, steps, i * 3, steps, i * 3 + 3)
        }
    }

    /** Two triangles for the segment from a[ia..] to b[ib..]; the shader spreads them to the line's width. */
    private fun segment(v: FloatList, a: FloatArray, ia: Int, b: FloatArray, ib: Int) {
        for (c in 0 until 6) v.add(a[ia], a[ia + 1], a[ia + 2], b[ib], b[ib + 1], b[ib + 2], CORNERS[c * 2], CORNERS[c * 2 + 1])
    }

    private companion object {
        const val FLOATS = 8   // per vertex
        /** x: which end of the segment; y: which side of the line. */
        val CORNERS = floatArrayOf(0f, -1f, 1f, -1f, 1f, 1f, 0f, -1f, 1f, 1f, 0f, 1f)

        val FIGURE = Rgba.hex(0x86A9E6, 0.42f)
        val FIGURE_SELECTED = Rgba.hex(0xC9DBFF, 0.95f)
        val BORDER = Rgba.hex(0x7083B0, 0.26f)
        val EQUATORIAL_GRID = Rgba.hex(0x4D79C0, 0.30f)
        val HORIZON_GRID = Rgba.hex(0x6FA07A, 0.30f)
        val ECLIPTIC = Rgba.hex(0xE0A848, 0.55f)
    }
}

/** Anti-aliased lines of any width: each segment is a rectangle spread out on screen. */
private const val LINE_VS = GLSL_HEADER + GLSL_PROJECTION + """
layout(location = 0) in vec3 aA;
layout(location = 1) in vec3 aB;
layout(location = 2) in vec2 aCorner;   // x: 0 at A, 1 at B; y: -1/+1 side
uniform float uWidth;     // pixels
uniform float uHorizonFrame;   // 1: positions are already horizon-frame (alt-az grid)
out float vAlong;
out float vSide;
flat out float vLen;
void main() {
    vec3 ca = uHorizonFrame > 0.5 ? uView * aA : toCamera(aA);
    vec3 cb = uHorizonFrame > 0.5 ? uView * aB : toCamera(aB);
    vec4 pa = projectCam(ca);
    vec4 pb = projectCam(cb);
    if (pa.z > 1.0 || pb.z > 1.0) { gl_Position = vec4(2.0, 2.0, 2.0, 1.0); return; }
    vec2 sa = clipToPixels(pa);
    vec2 sb = clipToPixels(pb);
    vec2 d = sb - sa;
    float len = length(d);
    vec2 dir = len > 1e-4 ? d / len : vec2(1.0, 0.0);
    vec2 n = vec2(-dir.y, dir.x);
    float hw = uWidth * 0.5 + 1.0;
    vec2 p = mix(sa, sb, aCorner.x) + n * aCorner.y * hw;
    vAlong = aCorner.x * len;
    vSide = aCorner.y * hw;
    vLen = len;
    gl_Position = pixelsToClip(p);
}
"""

private const val LINE_FS = GLSL_HEADER + GLSL_NIGHT_VISION + """
in float vAlong;
in float vSide;
flat in float vLen;
uniform vec4 uColor;
uniform float uWidth;
uniform float uGap;      // pixels left empty at each end (so lines don't touch the stars)
out vec4 fragColor;
void main() {
    float edge = clamp(uWidth * 0.5 + 0.5 - abs(vSide), 0.0, 1.0);
    float ends = uGap > 0.0 ? smoothstep(uGap, uGap + 2.5, min(vAlong, vLen - vAlong)) : 1.0;
    float a = uColor.a * edge * ends;
    fragColor = vec4(applyMode(uColor.rgb) * a, a);
}
"""

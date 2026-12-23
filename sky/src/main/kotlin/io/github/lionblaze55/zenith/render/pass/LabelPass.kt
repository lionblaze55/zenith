/*
 * Names on the sky. Each frame, labels are placed in order of importance (the selection, the Sun,
 * Moon and planets, compass points, constellations, stars, deep sky) and one that would overlap an
 * earlier one is left out. The text itself comes from LabelAtlas, drawn once.
 */
package io.github.lionblaze55.zenith.render.pass

import io.github.lionblaze55.zenith.astro.Body
import io.github.lionblaze55.zenith.astro.DEG
import io.github.lionblaze55.zenith.astro.Vec3
import io.github.lionblaze55.zenith.data.SkyCatalog
import io.github.lionblaze55.zenith.render.FloatList
import io.github.lionblaze55.zenith.render.Frame
import io.github.lionblaze55.zenith.render.Gl
import io.github.lionblaze55.zenith.render.LabelAtlas
import io.github.lionblaze55.zenith.render.LabelStyle
import io.github.lionblaze55.zenith.render.Mesh
import io.github.lionblaze55.zenith.render.Program
import io.github.lionblaze55.zenith.render.Rgba
import io.github.lionblaze55.zenith.render.SkyObject
import io.github.lionblaze55.zenith.render.SkyPlatform
import io.github.lionblaze55.zenith.render.Textures
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin


internal class LabelPass(
    private val paint: Painter, private val textures: Textures, private val catalog: SkyCatalog,
    private val platform: SkyPlatform, private var scale: Float,
) {
    private val program = Program(paint.gl, LABEL_VS, LABEL_FS)
    private val mesh = Mesh(paint.gl, intArrayOf(2, 2, 4), null, 48 * 256, dynamic = true)
    private val vertices = FloatList(48 * 256)
    private var atlas = buildAtlas()
    private var texture = upload()

    /** Deep-sky objects that have a label at all: index in the catalog and magnitude. */
    private val namedDeepSky = catalog.deepSky.withIndex().filter { (_, d) -> d.isMessier || d.name.isNotEmpty() }

    // ---- Label size ----

    private var wantedScale = scale
    private var wantedSince = 0L

    /** True while a new label size is waiting to be applied. */
    val resizing get() = wantedScale != scale

    /**
     * Follows the Label size setting. Every name has to be drawn again, so it waits until the
     * slider has been still for a moment.
     */
    fun resize(to: Float) {
        if (to != wantedScale) { wantedScale = to; wantedSince = System.nanoTime() }
        if (!resizing || System.nanoTime() - wantedSince < 250_000_000L) return
        scale = wantedScale
        paint.gl.deleteTexture(texture)
        atlas = buildAtlas()
        texture = upload()
    }

    private fun upload() = textures.uploadGrey(atlas.pixels, atlas.width, atlas.height, mipmaps = false)

    private fun buildAtlas(): LabelAtlas {
        val px = paint.density * scale
        val entries = ArrayList<LabelAtlas.Entry>()
        fun add(key: String, text: String, style: LabelStyle) { entries += LabelAtlas.Entry(key, text, style) }
        val compass = LabelStyle(14f * px, 650)
        val body = LabelStyle(13.5f * px, 560)
        val constellation = LabelStyle(10.5f * px, 520, letterSpacingEm = 0.16f, uppercase = true)
        val star = LabelStyle(12f * px, 430)
        val deepSky = LabelStyle(11f * px, 430)
        for (c in COMPASS) add("card:$c", c, compass)
        for (b in Body.entries) add("body:${b.name}", b.label, body)
        for (c in catalog.constellations) add("con:${c.abbr}", c.name, constellation)
        for ((i, name) in catalog.namedStars) add("star:$i", name, star)
        catalog.deepSky.forEachIndexed { i, d -> if (d.isMessier || d.name.isNotEmpty()) add("dso:$i", d.title, deepSky) }
        return LabelAtlas.build(platform, entries, 2048, min(4096, textures.maxSize))
    }

    // ---- Placing ----

    private enum class Align { LEFT, CENTRE, ABOVE }
    private class Box(val x0: Double, val y0: Double, val x1: Double, val y1: Double) {
        fun overlaps(o: Box) = x0 < o.x1 && o.x0 < x1 && y0 < o.y1 && o.y0 < y1
    }
    private val placed = ArrayList<Box>()

    fun draw(f: Frame) {
        vertices.clear()
        placed.clear()
        val fade = (1 - 0.4 * f.day).toFloat()
        selection(f)
        bodies(f, fade)
        if (f.layers.compass) compass(f)
        if (f.layers.constellationNames) constellations(f, fade)
        if (f.layers.starNames) stars(f, fade)
        if (f.layers.deepSky) deepSky(f, fade)
        if (vertices.size == 0) return
        mesh.update(vertices)
        paint.blend(Blend.OVER)
        program.begin(f)
        program.setInt("uTex", 0); paint.bind(0, texture)
        mesh.draw(Gl.TRIANGLES)
    }

    /**
     * Places a label if it doesn't collide with one already placed. (x, y) is the anchor in
     * pixels, y down. [force] puts it there regardless.
     */
    private fun place(f: Frame, key: String, x: Double, y: Double, align: Align, colour: Rgba, force: Boolean = false) {
        val r = atlas[key] ?: return
        val alpha = if (force) colour.a else colour.a * f.keep.toFloat()
        if (alpha < 0.02f) return
        val left = if (align == Align.LEFT) x else x - r.w / 2.0
        val top = if (align == Align.ABOVE) y - r.h else y - r.h / 2.0
        if (left > f.width || top > f.height || left + r.w < 0 || top + r.h < 0) return
        val box = Box(left - 3, top - 1, left + r.w + 3, top + r.h + 1)
        if (!force && placed.any { it.overlaps(box) }) return
        placed += box
        // Whole pixels, or the text blurs.
        val x0 = left.roundToInt().toFloat(); val y0 = (f.height - top).roundToInt().toFloat()
        val x1 = x0 + r.w; val y1 = y0 - r.h
        fun corner(px: Float, py: Float, u: Float, v: Float) = vertices.add(px, py, u, v, colour.r, colour.g, colour.b, alpha)
        corner(x0, y0, r.u0, r.v0); corner(x1, y0, r.u1, r.v0); corner(x1, y1, r.u1, r.v1)
        corner(x0, y0, r.u0, r.v0); corner(x1, y1, r.u1, r.v1); corner(x0, y1, r.u0, r.v1)
    }

    /** With a solid-ish ground, nothing below the horizon gets a label. */
    private fun hidden(f: Frame, j2000: Vec3) = f.layers.ground && f.look.groundOpacity > 0.5f && f.proj.horizon(j2000).z < -0.004

    /** The selected star or deep-sky object goes first, so it always gets its name. */
    private fun selection(f: Frame) {
        val s = f.input.selection
        val (key, dir) = when (s) {
            is SkyObject.Star -> "star:${s.index}" to catalog.stars.dir(s.index)
            is SkyObject.DeepSkyObj -> "dso:${s.index}" to catalog.deepSky[s.index].dir
            else -> return   // planets and constellations are handled with the others
        }
        val p = f.proj.screen(dir) ?: return
        val c = f.closeUp
        // Zoomed in on a star, its name goes under it instead of beside it.
        if (c != null && c.amount > 0.3) place(f, key, p.x, p.y + c.radius * 1.18 + 26 * f.density, Align.CENTRE, SELECTED, force = true)
        else place(f, key, p.x + 18 * f.density, p.y, Align.LEFT, SELECTED, force = true)
    }

    private fun bodies(f: Frame, fade: Float) {
        for (b in f.bodies) {
            val planet = b.body.isPlanet
            if (planet && !f.layers.planets) continue
            val selected = f.input.selection == SkyObject.Planet(b.body)
            if (!selected && (planet && b.magnitude > f.starLimit + 1.5 || hidden(f, b.dir))) continue
            val c = f.proj.camera(b.dir)
            val p = f.proj.screenOfCamera(c) ?: continue
            val radius = max(b.radiusDeg * DEG * f.proj.pxPerRadianAt(c), (if (planet) 3.0 else 6.5) * f.density)
            place(
                f, "body:${b.body.name}", p.x, p.y + radius + 14 * f.density, Align.CENTRE,
                if (selected) SELECTED else PLANET.withAlpha(PLANET.a * fade),
            )
        }
    }

    /** N, NE, E and so on along the horizon. */
    private fun compass(f: Frame) = COMPASS.forEachIndexed { i, name ->
        val main = i % 2 == 0
        if (!main && f.fov > 120) return@forEachIndexed
        val az = i * 45 * DEG
        val p = f.proj.screenOfHorizon(Vec3(sin(az), cos(az), 0.012)) ?: return@forEachIndexed
        place(
            f, "card:$name", p.x, p.y - 4 * f.density, Align.ABOVE,
            if (i == 0) NORTH else COMPASS_POINT.withAlpha(if (main) 0.92f else 0.55f), force = true,
        )
    }

    /** Only the major constellations when zoomed out. */
    private fun constellations(f: Frame, fade: Float) {
        val maxRank = when { f.fov > 110 -> 1; f.fov > 60 -> 2; else -> 3 }
        for (c in catalog.constellations) {
            val selected = c.abbr == f.selectedConstellation
            if (!selected && (c.rank > maxRank || hidden(f, c.label))) continue
            val p = f.proj.screen(c.label) ?: continue
            place(
                f, "con:${c.abbr}", p.x, p.y, Align.CENTRE,
                if (selected) SELECTED else CONSTELLATION.withAlpha(CONSTELLATION.a * fade), force = selected,
            )
        }
    }

    /** Star names, brightest first, more as you zoom in. */
    private fun stars(f: Frame, fade: Float) {
        val limit = min(
            f.starLimit - 1.0,
            1.6 + 2.4 * log10((120.0 / f.fov).coerceAtLeast(1.0)) + 1.2 * ln((60.0 / f.fov).coerceAtLeast(1.0)),
        )
        for ((i, _) in catalog.namedStars) {
            val brighter = limit - catalog.stars.mag[i]
            if (brighter < 0 || vertices.size > 48 * 200) break
            if (i == f.selectedStar) continue   // already labelled
            val dir = catalog.stars.dir(i)
            val p = f.proj.screen(dir) ?: continue
            if (!f.proj.onScreen(p) || hidden(f, dir)) continue
            val gap = (6.0 + 1.6 * brighter.coerceAtMost(3.0)) * f.density
            place(
                f, "star:$i", p.x + gap, p.y, Align.LEFT,
                STAR.withAlpha((0.55 + 0.35 * (brighter / 2).coerceAtMost(1.0)).toFloat() * fade),
            )
        }
    }

    /** Deep-sky names, once they're bright enough for the zoom. */
    private fun deepSky(f: Frame, fade: Float) {
        val limit = f.deepSkyLimit - 0.6
        for ((i, d) in namedDeepSky) {
            if ((d.mag ?: 9.0) > limit) continue
            val p = f.proj.screen(d.dir) ?: continue
            if (!f.proj.onScreen(p) || hidden(f, d.dir)) continue
            place(f, "dso:$i", p.x + 10 * f.density, p.y, Align.LEFT, DEEP_SKY.withAlpha(DEEP_SKY.a * fade))
        }
    }

    private companion object {
        val COMPASS = listOf("N", "NE", "E", "SE", "S", "SW", "W", "NW")

        val SELECTED = Rgba.hex(0xFFE3A6, 1f)
        val PLANET = Rgba.hex(0xFFE7C2, 0.95f)
        val STAR = Rgba.hex(0xDCE6FA, 0.8f)
        val CONSTELLATION = Rgba.hex(0x9DB6E6, 0.72f)
        val DEEP_SKY = Rgba.hex(0xC4B4F2, 0.72f)
        val COMPASS_POINT = Rgba.hex(0xE9EEF7, 0.92f)
        val NORTH = Rgba.hex(0xFF7A66, 1f)
    }
}

private const val LABEL_VS = GLSL_HEADER + """
layout(location = 0) in vec2 aPos;
layout(location = 1) in vec2 aUv;
layout(location = 2) in vec4 aColor;
uniform vec2 uViewport;
out vec2 vUv;
out vec4 vColor;
void main() {
    vUv = aUv;
    vColor = aColor;
    gl_Position = vec4(aPos / uViewport * 2.0 - 1.0, 0.0, 1.0);
}
"""

private const val LABEL_FS = GLSL_HEADER + GLSL_NIGHT_VISION + """
in vec2 vUv;
in vec4 vColor;
uniform sampler2D uTex;
out vec4 fragColor;
void main() {
    float a = texture(uTex, vUv).r * vColor.a;
    fragColor = vec4(applyMode(vColor.rgb) * a, a);
}
"""

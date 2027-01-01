/*
 * Names on the sky. Each frame, labels are placed in order of importance (the selection, the Sun,
 * Moon and planets, compass points, constellations, stars, deep sky) and one that would overlap an
 * earlier one is left out. The text itself comes from LabelAtlas.
 *
 * [LabelPass.draw] has the order. Colours are at the bottom of the class, sizes in [LabelPass.Styles],
 * and which names show at which zoom is decided in each kind's own function.
 */
package io.github.lionblaze55.zenith.render.pass

import io.github.lionblaze55.zenith.astro.DEG
import io.github.lionblaze55.zenith.astro.RAD
import io.github.lionblaze55.zenith.astro.Vec3
import io.github.lionblaze55.zenith.data.Constellation
import io.github.lionblaze55.zenith.data.SkyCatalog
import io.github.lionblaze55.zenith.objects.SkyObject
import io.github.lionblaze55.zenith.render.AtlasRect
import io.github.lionblaze55.zenith.render.FloatList
import io.github.lionblaze55.zenith.render.Frame
import io.github.lionblaze55.zenith.render.Gl
import io.github.lionblaze55.zenith.render.Label
import io.github.lionblaze55.zenith.render.LabelAtlas
import io.github.lionblaze55.zenith.render.LabelStyle
import io.github.lionblaze55.zenith.render.Mesh
import io.github.lionblaze55.zenith.render.Program
import io.github.lionblaze55.zenith.render.Pt
import io.github.lionblaze55.zenith.render.Rgba
import io.github.lionblaze55.zenith.render.SkyPlatform
import io.github.lionblaze55.zenith.render.Textures
import kotlin.math.acos
import kotlin.math.atan
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/** [scale]: the Label size setting to start with. */
internal class LabelPass(
    private val paint: Painter, textures: Textures, private val catalog: SkyCatalog,
    platform: SkyPlatform, private var scale: Float,
) {
    private val program = Program(paint.gl, LABEL_VS, LABEL_FS)
    /** Position (pixels, y up), place in the atlas, colour. */
    private val mesh = Mesh(paint.gl, intArrayOf(2, 2, 4), null, FLOATS_PER_LABEL * 256, dynamic = true)
    private val vertices = FloatList(FLOATS_PER_LABEL * 256)
    private var styles = Styles(paint.density * scale)
    /** Sharper screens need bigger letters, and so a bigger texture. */
    private val atlas = LabelAtlas(paint.gl, textures, platform, 2048, if (paint.density > 2.5f) min(4096, textures.maxSize) else 2048)

    /** Deep-sky objects that have a label at all. */
    private val namedDeepSky = catalog.deepSky.filter { it.isMessier || it.name.isNotEmpty() }
    /** The well-known ones first. */
    private val byRank = catalog.constellations.sortedBy { it.rank }

    /** The kinds of label, for a screen of [px] pixels per dp (times the Label size setting). */
    private class Styles(px: Float) {
        val compass = LabelStyle(14f * px, 650)
        val body = LabelStyle(13.5f * px, 560)
        val constellation = LabelStyle(10.5f * px, 520, letterSpacingEm = 0.16f, uppercase = true)
        val star = LabelStyle(12f * px, 430)
        val deepSky = LabelStyle(11f * px, 430)
    }

    /** True while the next frame will show names this one had no room for. */
    val waiting get() = atlas.waiting

    /** Follows the Label size setting. */
    fun resize(to: Float) {
        if (to == scale) return
        scale = to
        styles = Styles(paint.density * to)
        atlas.clear()
    }

    /** The names in the last frame, for tests. */
    val shown = HashSet<String>()

    fun draw(f: Frame) {
        vertices.clear()
        placed.clear()
        shown.clear()
        atlas.startFrame()
        val fade = (1 - 0.4 * f.day).toFloat()
        selection(f)
        bodies(f, fade)
        if (f.layers.compass) compass(f)
        if (f.input.names) {
            if (f.layers.constellationNames) constellations(f, fade)
            if (f.layers.starNames) stars(f, fade)
            if (f.layers.deepSky) deepSky(f, fade)
        }
        if (vertices.size == 0) return
        mesh.update(vertices)
        paint.blend(Blend.OVER)
        program.begin(f)
        paint.bind(0, atlas.texture)
        program.setInt("uTex", 0)
        mesh.draw(Gl.TRIANGLES)
    }

    // ---- Placing ----

    /** What a label's anchor point is: the middle of its left edge, its middle, or the middle of its bottom edge. */
    private enum class Align { LEFT, CENTRE, ABOVE }

    /** The space a label takes up, pixels. */
    private class Box(val x0: Double, val y0: Double, val x1: Double, val y1: Double) {
        fun overlaps(o: Box) = x0 < o.x1 && o.x0 < x1 && y0 < o.y1 && o.y0 < y1
    }

    /** Labels placed so far in this frame. */
    private val placed = ArrayList<Box>()

    /**
     * Places a label if it doesn't collide with one already placed. (x, y) is its anchor point in
     * pixels, y down. [force] puts it there regardless. False if something was in the way (but true
     * if there was nothing to draw: no point in trying another spot then).
     */
    private fun place(f: Frame, label: Label, x: Double, y: Double, align: Align, colour: Rgba, force: Boolean = false): Boolean {
        val alpha = if (force) colour.a else colour.a * f.keep.toFloat()
        if (alpha < 0.02f) return true
        val text = atlas[label] ?: return true
        val left = if (align == Align.LEFT) x else x - text.w / 2.0
        val top = if (align == Align.ABOVE) y - text.h else y - text.h / 2.0
        if (left > f.width || top > f.height || left + text.w < 0 || top + text.h < 0) return true
        val box = Box(left - 3, top - 1, left + text.w + 3, top + text.h + 1)
        if (!force && placed.any { it.overlaps(box) }) return false
        placed += box
        shown += label.text
        // Whole pixels, or the text blurs.
        addText(text, left.roundToInt().toFloat(), (f.height - top).roundToInt().toFloat(), colour.withAlpha(alpha))
        return true
    }

    /** Two triangles showing one label's part of the atlas, with its top left at (left, top) pixels, y up. */
    private fun addText(text: AtlasRect, left: Float, top: Float, colour: Rgba) {
        val right = left + text.w
        val bottom = top - text.h
        fun corner(x: Float, y: Float, u: Float, v: Float) = vertices.add(x, y, u, v, colour.r, colour.g, colour.b, colour.a)
        corner(left, top, text.u0, text.v0)
        corner(right, top, text.u1, text.v0)
        corner(right, bottom, text.u1, text.v1)

        corner(left, top, text.u0, text.v0)
        corner(right, bottom, text.u1, text.v1)
        corner(left, bottom, text.u0, text.v1)
    }

    /** With a solid-ish ground, nothing below the horizon gets a label. */
    private fun hidden(f: Frame, j2000: Vec3) = solidGround(f) && f.proj.horizon(j2000).z < -0.004
    private fun solidGround(f: Frame) = f.layers.ground && f.look.groundOpacity > 0.5f

    // ---- Each kind of label ----

    /** The selected star or deep-sky object goes first, so it always gets its name. */
    private fun selection(f: Frame) {
        val selected = f.input.selection
        val (label, dir) = when (selected) {
            is SkyObject.Star -> {
                val name = catalog.starInfo[selected.index].name
                if (name.isEmpty()) return
                Label(name, styles.star) to catalog.stars.dir(selected.index)
            }
            is SkyObject.DeepSkyObj -> {
                val d = catalog.deepSky[selected.index]
                Label(d.title, styles.deepSky) to d.dir
            }
            else -> return   // planets and constellations are handled with the others
        }
        val p = f.proj.screen(dir) ?: return
        val closeUp = f.closeUp
        if (closeUp != null && closeUp.amount > 0.3) {
            // Zoomed in on a star, its name goes under it instead of beside it.
            place(f, label, p.x, p.y + closeUp.radius * 1.18 + 26 * f.density, Align.CENTRE, SELECTED, force = true)
        } else {
            place(f, label, p.x + 18 * f.density, p.y, Align.LEFT, SELECTED, force = true)
        }
    }

    /** The Sun, Moon and planets: under the disc. */
    private fun bodies(f: Frame, fade: Float) {
        for (b in f.bodies) {
            val planet = b.body.isPlanet
            if (planet && !f.layers.planets) continue
            val selected = f.input.selection == SkyObject.Planet(b.body)
            if (!selected && !f.input.names) continue
            val tooFaint = planet && b.magnitude > f.starLimit + 1.5
            if (!selected && (tooFaint || hidden(f, b.dir))) continue
            val inCamera = f.proj.camera(b.dir)
            val p = f.proj.screenOfCamera(inCamera) ?: continue
            val radius = max(b.radiusDeg * DEG * f.proj.pxPerRadianAt(inCamera), (if (planet) 3.0 else 6.5) * f.density)
            place(
                f, Label(b.body.label, styles.body), p.x, p.y + radius + 14 * f.density, Align.CENTRE,
                if (selected) SELECTED else PLANET.withAlpha(PLANET.a * fade),
            )
        }
    }

    /** N, NE, E and so on along the horizon. */
    private fun compass(f: Frame) = COMPASS.forEachIndexed { i, name ->
        val main = i % 2 == 0   // N, E, S and W
        if (!main && f.fov > 120) return@forEachIndexed
        val az = i * 45 * DEG
        val p = f.proj.screenOfHorizon(Vec3(sin(az), cos(az), 0.012)) ?: return@forEachIndexed
        place(
            f, Label(name, styles.compass), p.x, p.y - 4 * f.density, Align.ABOVE,
            if (i == 0) NORTH else COMPASS_POINT.withAlpha(if (main) 0.92f else 0.55f), force = true,
        )
    }

    /**
     * Constellation names: only the major ones when zoomed out. A name belongs in the middle of its
     * figure; if that's off the edge of the screen while the figure is still in view, the name moves
     * to the nearest place that's on it.
     */
    private fun constellations(f: Frame, fade: Float) {
        val maxRank = when {
            f.fov > 110 -> 1
            f.fov > 75 -> 2
            else -> 3
        }
        /** Placed last, so they give way to the ones in their usual spot. */
        val moved = ArrayList<() -> Unit>()
        // Degrees from the middle of the screen to its corners.
        val corner = 2 * atan(hypot(f.width.toDouble(), f.height.toDouble()) / 4 / f.proj.pxPerRadian) * RAD
        for (c in byRank) {
            val selected = c.abbr == f.selectedConstellation
            if (!selected && (c.rank > maxRank || hidden(f, c.label))) continue
            val inCamera = f.proj.camera(c.label)
            if (acos((-inCamera.z).coerceIn(-1.0, 1.0)) * RAD > corner + c.reach) continue
            val usual = f.proj.screenOfCamera(inCamera) ?: continue
            val label = Label(c.name, styles.constellation)
            val size = atlas[label] ?: continue
            val spot = inView(f, usual, size)
            val away = hypot(spot.x - usual.x, spot.y - usual.y)
            val colour = if (selected) SELECTED else CONSTELLATION.withAlpha(CONSTELLATION.a * fade)
            if (away == 0.0) {
                placeNear(f, label, spot, size, colour, force = selected)
            } else {
                // Moved in from the edge. It fades as less of the figure is left in view.
                val strength = max(1 - away / (40 * f.density), (figureInView(f, c) - 0.15) / 0.25).coerceIn(0.0, 1.0)
                moved += { placeNear(f, label, spot, size, colour.withAlpha(colour.a * strength.toFloat()), force = selected) }
            }
        }
        moved.forEach { it() }
    }

    /** Places a label at [spot], or just below or above if a planet or another name is there. */
    private fun placeNear(f: Frame, label: Label, spot: Pt, size: AtlasRect, colour: Rgba, force: Boolean) {
        for (line in listOf(0, 1, -1)) {
            val y = spot.y + line * 1.9 * size.h
            val onGround = line != 0 && solidGround(f) && f.proj.horizonAt(spot.x, y).z < 0.02
            if (!onGround && place(f, label, spot.x, y, Align.CENTRE, colour, force)) return
        }
    }

    /** The nearest place to [p] where a label of [size] is all on screen and clear of the buttons. */
    private fun inView(f: Frame, p: Pt, size: AtlasRect): Pt {
        val side = size.w / 2.0 + 10 * f.density
        val top = TOP * f.density
        val bottom = f.height - BOTTOM * f.density
        // (A tiny or sideways screen may have no such place.)
        if (side * 2 > f.width || top > bottom) return p
        return Pt(p.x.coerceIn(side, f.width - side), p.y.coerceIn(top.toDouble(), bottom.toDouble()))
    }

    /** How much of a stick figure is in view, 0 to 1. Points count less towards the edges, so this changes smoothly. */
    private fun figureInView(f: Frame, c: Constellation): Double {
        if (c.points.isEmpty()) return 0.0
        val edge = 40.0 * f.density
        return c.points.sumOf { point ->
            val p = if (hidden(f, point)) null else f.proj.screen(point)
            if (p == null) 0.0 else {
                val inside = min(min(p.x, f.width - p.x), min(p.y, f.height - p.y))
                (inside / edge).coerceIn(0.0, 1.0)
            }
        } / c.points.size
    }

    /** Star names, brightest first, more as you zoom in. */
    private fun stars(f: Frame, fade: Float) {
        // The faintest star that gets a name.
        val limit = min(
            f.starLimit - 1.0,
            1.6 + 2.4 * log10((120.0 / f.fov).coerceAtLeast(1.0)) + 1.2 * ln((60.0 / f.fov).coerceAtLeast(1.0)),
        )
        for ((i, name) in catalog.namedStars) {
            val brighter = limit - catalog.stars.mag[i]
            if (brighter < 0 || vertices.size > FLOATS_PER_LABEL * 200) break
            if (i == f.selectedStar) continue   // already labelled
            val dir = catalog.stars.dir(i)
            val p = f.proj.screen(dir) ?: continue
            if (!f.proj.onScreen(p) || hidden(f, dir)) continue
            val gap = (6.0 + 1.6 * brighter.coerceAtMost(3.0)) * f.density
            place(
                f, Label(name, styles.star), p.x + gap, p.y, Align.LEFT,
                STAR.withAlpha((0.55 + 0.35 * (brighter / 2).coerceAtMost(1.0)).toFloat() * fade),
            )
        }
    }

    /** Deep-sky names, once they're bright enough for the zoom. */
    private fun deepSky(f: Frame, fade: Float) {
        val limit = f.deepSkyLimit - 0.6
        for (d in namedDeepSky) {
            if ((d.mag ?: 9.0) > limit) continue
            val p = f.proj.screen(d.dir) ?: continue
            if (!f.proj.onScreen(p) || hidden(f, d.dir)) continue
            place(f, Label(d.title, styles.deepSky), p.x + 10 * f.density, p.y, Align.LEFT, DEEP_SKY.withAlpha(DEEP_SKY.a * fade))
        }
    }

    private companion object {
        /** 6 vertices of 8 floats. */
        const val FLOATS_PER_LABEL = 6 * 8

        /** Room for the bars at the top and bottom of the screen, in dp. */
        const val TOP = 96
        const val BOTTOM = 128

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
layout(location = 0) in vec2 aPos;     // pixels, y up
layout(location = 1) in vec2 aUv;      // place in the atlas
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

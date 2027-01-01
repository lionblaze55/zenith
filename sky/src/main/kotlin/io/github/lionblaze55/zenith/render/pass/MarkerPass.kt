/*
 * Symbols: deep-sky markers, the ring around the selected object, the arrow that points to it when
 * it's off screen, and the circles and dots that point things out in a lesson.
 *
 * Every symbol is a square on the screen, and the shader draws the shape inside it. To add one, give
 * it a number at the bottom of this file and a branch in MARKER_FS.
 */
package io.github.lionblaze55.zenith.render.pass

import io.github.lionblaze55.zenith.astro.DEG
import io.github.lionblaze55.zenith.astro.Vec3
import io.github.lionblaze55.zenith.astro.angleBetween
import io.github.lionblaze55.zenith.data.SkyCatalog
import io.github.lionblaze55.zenith.objects.SkyObject
import io.github.lionblaze55.zenith.objects.SkyObjects
import io.github.lionblaze55.zenith.render.FloatList
import io.github.lionblaze55.zenith.render.Frame
import io.github.lionblaze55.zenith.render.Gl
import io.github.lionblaze55.zenith.render.Mesh
import io.github.lionblaze55.zenith.render.Program
import io.github.lionblaze55.zenith.render.Rgba
import io.github.lionblaze55.zenith.render.smoothstep
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

internal class MarkerPass(private val paint: Painter, private val catalog: SkyCatalog, private val objects: SkyObjects) {
    private val program = Program(paint.gl, MARKER_VS, MARKER_FS)
    private val deepSky = Mesh(paint.gl, LAYOUT, deepSkyVertices())
    /** Symbols at a place on the screen, sent afresh every frame. */
    private val onScreen = Mesh(paint.gl, LAYOUT, null, FLOATS * 6, dynamic = true)
    private val vertices = FloatList(FLOATS * 6)

    /** Deep-sky markers; fainter ones appear as you zoom in. */
    fun drawDeepSky(f: Frame) {
        if (!f.layers.deepSky) return
        begin(f, onSky = true)
        program.set("uLimit", f.deepSkyLimit.toFloat())
        program.set("uColor", DEEP_SKY.withAlpha(DEEP_SKY.a * f.lineFade))
        deepSky.draw(Gl.TRIANGLES)
    }

    /** The ring around the selection, or an arrow at the screen's edge if it's out of view. */
    fun drawSelection(f: Frame) {
        val selected = f.input.selection ?: return
        val inCamera = f.proj.camera(objects.directionOf(selected, f.bodies) ?: return)
        val at = f.proj.screenOfCamera(inCamera)
        vertices.clear()
        if (at != null && f.proj.onScreen(at, margin = -24.0 * f.density)) {
            // Lock-on: the ring closes in from wider and fades up when something is picked, fast at
            // first and then slowing down.
            val locked = 1 - (1 - f.input.lock.toDouble()).pow(3)
            // Zoomed right in on a star, the star itself is the marker: the ring fades away.
            val alpha = locked * (1 - smoothstep(0.25, 0.7, f.closeUp?.amount ?: 0.0))
            val radius = ringRadius(f, selected, f.proj.pxPerRadianAt(inCamera)) ?: return
            if (alpha <= 0.01) return
            symbol(at.x, f.height - at.y, RING, radius * (1 + 0.9 * (1 - locked)) / f.density, alpha)
        } else arrowTo(f, inCamera)
        drawOnScreen(f)
    }

    /** What a lesson points out: a pulsing circle round each mark, and dots running along each path. */
    fun drawGuide(f: Frame) {
        val guide = f.input.guide ?: return
        vertices.clear()
        guide.paths.forEach { dots(f, it) }
        /** The first one that's out of view. */
        var outside: Vec3? = null
        var anyInView = false
        for (mark in guide.marks) {
            val inCamera = f.proj.camera(objects.directionOf(mark, f.bodies) ?: continue)
            val at = f.proj.screenOfCamera(inCamera)
            if (at != null && f.proj.onScreen(at, margin = -24.0 * f.density)) {
                anyInView = true
                symbol(at.x, f.height - at.y, PULSE, pulseRadius(f, mark, f.proj.pxPerRadianAt(inCamera)) / f.density, alpha = 1.0)
            } else if (outside == null) outside = inCamera
        }
        if (!anyInView) outside?.let { arrowTo(f, it) }
        if (vertices.size > 0) drawOnScreen(f)
    }

    /** How far the circles of a mark spread, in pixels. */
    private fun pulseRadius(f: Frame, mark: SkyObject, pxPerRadian: Double): Double {
        val size = when (mark) {
            is SkyObject.ConstellationObj -> (catalog.constellation(mark.abbr)?.reach ?: 10.0) * DEG * pxPerRadian
            is SkyObject.Planet -> f.bodies.first { it.body == mark.body }.radiusDeg * DEG * pxPerRadian * 1.6
            else -> 0.0   // just a point
        }
        return max(size, 34.0 * f.density)
    }

    /** Evenly spaced dots moving from the first of [path] (J2000 directions) to the last. */
    private fun dots(f: Frame, path: List<Vec3>) {
        val lengths = path.zipWithNext(::angleBetween)
        val total = lengths.sum()
        if (total <= 0) return
        // Close together on the screen, but never more than MAX_DOTS of them.
        val gap = max(DOT_GAP * f.density / f.proj.pxPerRadian, total / MAX_DOTS)
        var along = (f.input.animSeconds * DOT_SPEED % 1.0) * gap
        var leg = 0
        var legStart = 0.0
        while (along < total) {
            while (along > legStart + lengths[leg]) legStart += lengths[leg++]
            val t = (along - legStart) / lengths[leg]
            val at = f.proj.screen(between(path[leg], path[leg + 1], lengths[leg], t))
            // They fade in at the start and out at the end.
            val alpha = (min(along, total - along) / gap).coerceIn(0.0, 1.0)
            if (at != null && f.proj.onScreen(at)) symbol(at.x, f.height - at.y, DOT, sizeDp = 2.4, alpha)
            along += gap
        }
    }

    /** The direction [t] (0..1) of the way from [a] to [b], which are [angle] radians apart. */
    private fun between(a: Vec3, b: Vec3, angle: Double, t: Double): Vec3 =
        if (angle < 1e-6) a else (a * sin((1 - t) * angle) + b * sin(t * angle)) * (1 / sin(angle))

    /** An arrow near the edge of the screen, on an ellipse, towards something out of view. */
    private fun arrowTo(f: Frame, inCamera: Vec3) {
        val angle = atan2(inCamera.y, inCamera.x)
        val x = f.width / 2.0 + cos(angle) * (f.width / 2.0 - 34 * f.density)
        val yUp = f.height / 2.0 + sin(angle) * (f.height / 2.0 - 96 * f.density)
        symbol(x, yUp, ARROW, sizeDp = 13.0, alpha = 1.0, angle)
    }

    /** Draws the symbols collected in [vertices]. */
    private fun drawOnScreen(f: Frame) {
        onScreen.update(vertices)
        begin(f, onSky = false)
        program.set("uColor", SELECTED)
        onScreen.draw(Gl.TRIANGLES)
    }

    /** The ring's radius in pixels; null for constellations, which light up instead of getting a ring. */
    private fun ringRadius(f: Frame, selected: SkyObject, pxPerRadian: Double): Double? {
        val smallest = 15.0 * f.density
        val fitted = when (selected) {
            is SkyObject.ConstellationObj -> return null
            is SkyObject.Planet -> {
                val body = f.bodies.first { it.body == selected.body }
                body.radiusDeg * DEG * pxPerRadian * 1.25 + 6 * f.density
            }
            is SkyObject.DeepSkyObj -> catalog.deepSky[selected.index].sizeArcmin / 60 * DEG * pxPerRadian * 0.6
            is SkyObject.Star -> (f.closeUp?.radius ?: 0.0) * 1.18 + 6 * f.density
        }
        return max(fitted, smallest)
    }

    /** [onSky]: the vertices are directions; otherwise they're places on the screen. */
    private fun begin(f: Frame, onSky: Boolean) {
        paint.blend(Blend.OVER)
        program.begin(f)
        program.projectSky(f)
        program.set("uScreen", if (onSky) 0f else 1f)
        program.set("uDensity", f.density)
        program.set("uTime", f.input.animSeconds.toFloat())
    }

    /** Adds a symbol at a screen position in pixels, y up. [sizeDp]: half its width; [rotation]: radians. */
    private fun symbol(x: Double, yUp: Double, type: Int, sizeDp: Double, alpha: Double, rotation: Double = 0.0) =
        square(vertices, Vec3(x, yUp, 0.0), type, sizeDp, alpha, rotation)

    private fun deepSkyVertices(): FloatArray {
        val v = FloatList(catalog.deepSky.size * FLOATS * 6)
        for (d in catalog.deepSky) {
            // Without a magnitude: well-known ones appear with the bright ones, the rest later.
            val mag = d.mag ?: if (d.isMessier || d.name.isNotEmpty()) 9.0 else 12.0
            square(v, d.dir, symbolFor(d.type), if (d.isMessier) 7.5 else 6.0, mag, 0.0)
        }
        return v.toArray()
    }

    /** The six corners of a symbol. [alphaOrMag]: alpha for symbols on the screen, magnitude for ones on the sky. */
    private fun square(to: FloatList, at: Vec3, type: Int, sizeDp: Double, alphaOrMag: Double, rotation: Double) {
        for (c in 0 until 6) {
            to.add(at.x.toFloat(), at.y.toFloat(), at.z.toFloat())
            to.add(SQUARE[c * 2], SQUARE[c * 2 + 1])
            to.add(type.toFloat(), sizeDp.toFloat(), alphaOrMag.toFloat(), rotation.toFloat())
        }
    }

    private companion object {
        /** Where, which corner, and the symbol's type, size, alpha or magnitude, and rotation. */
        val LAYOUT = intArrayOf(3, 2, 4)
        val FLOATS = LAYOUT.sum()
        /** The corners of two triangles that make a square. */
        val SQUARE = floatArrayOf(-1f, -1f, 1f, -1f, 1f, 1f, -1f, -1f, 1f, 1f, -1f, 1f)

        // The dots along a path: dp apart, and how many times a second one reaches the next one's place.
        const val DOT_GAP = 13.0
        const val DOT_SPEED = 1.4
        const val MAX_DOTS = 90

        val DEEP_SKY = Rgba.hex(0xB39DF0, 0.75f)
        val SELECTED = Rgba.hex(0xFFD27A, 0.95f)

        fun symbolFor(deepSkyType: String): Int = when (deepSkyType) {
            "galaxy" -> GALAXY
            "open cluster" -> OPEN_CLUSTER
            "globular cluster" -> GLOBULAR_CLUSTER
            "nebula", "supernova remnant", "dark nebula" -> NEBULA
            "planetary nebula" -> PLANETARY_NEBULA
            else -> OTHER
        }
    }
}

// The symbols MARKER_FS can draw.
private const val GALAXY = 0
private const val OPEN_CLUSTER = 1
private const val GLOBULAR_CLUSTER = 2
private const val NEBULA = 3
private const val PLANETARY_NEBULA = 4
private const val OTHER = 5
private const val RING = 9
private const val ARROW = 10
private const val PULSE = 11
private const val DOT = 12

private const val MARKER_VS = GLSL_HEADER + GLSL_PROJECTION + """
layout(location = 0) in vec3 aPos;       // direction (J2000), or screen pixels if uScreen = 1
layout(location = 1) in vec2 aCorner;    // -1..1
layout(location = 2) in vec4 aInfo;     // type, size (dp), magnitude (or alpha if uScreen = 1), rotation
uniform float uScreen;
uniform float uLimit;                   // faintest magnitude shown
uniform float uDensity;                 // pixels per dp
out vec2 vLocal;                        // position in the square, -1..1
flat out float vType;
flat out float vSize;                   // half the square's width, pixels
out float vAlpha;
void main() {
    float size = aInfo.y * uDensity;
    vec2 centre;
    if (uScreen > 0.5) {
        centre = aPos.xy;
        vAlpha = aInfo.z;
    } else {
        vec4 c = projectCam(toCamera(aPos));
        if (c.z > 1.0 || aInfo.z > uLimit) { gl_Position = vec4(2.0, 2.0, 2.0, 1.0); return; }   // out of view
        centre = clipToPixels(c);
        vAlpha = clamp((uLimit - aInfo.z) / 1.5, 0.0, 1.0);   // fades in as you zoom
    }
    float cr = cos(aInfo.w), sr = sin(aInfo.w);
    vec2 corner = vec2(aCorner.x * cr - aCorner.y * sr, aCorner.x * sr + aCorner.y * cr);
    vLocal = aCorner;
    vType = aInfo.x;
    vSize = size;
    gl_Position = pixelsToClip(centre + corner * size);
}
"""

private const val MARKER_FS = GLSL_HEADER + GLSL_NIGHT_VISION + """
in vec2 vLocal;
flat in float vType;
flat in float vSize;
in float vAlpha;
uniform vec4 uColor;
uniform float uTime;
out vec4 fragColor;
// 1 on a ring of radius r (in local units) about w pixels wide, else 0.
float ring(float d, float r, float w) { return clamp(w * 0.5 - abs(d - r) * vSize + 0.5, 0.0, 1.0); }
void main() {
    float d = length(vLocal);
    float a = 0.0;               // how much of this pixel the symbol covers
    float px = 1.0 / vSize;      // one pixel, in local units
    int t = int(vType + 0.5);
    if (t == $GALAXY) {                    // an ellipse
        float e = length(vLocal * vec2(0.62, 1.0) / 0.62);
        a = ring(e * 0.62, 0.62, 1.3);
    } else if (t == $OPEN_CLUSTER) {       // a dashed circle
        float ang = atan(vLocal.y, vLocal.x);
        a = ring(d, 0.8, 1.3) * step(0.0, sin(ang * 8.0));
    } else if (t == $GLOBULAR_CLUSTER) {   // a circle with a cross
        a = max(ring(d, 0.8, 1.3), (1.0 - smoothstep(0.0, px * 1.3, min(abs(vLocal.x), abs(vLocal.y)))) * step(d, 0.8));
    } else if (t == $NEBULA) {             // a rounded square
        vec2 q = abs(vLocal) - vec2(0.55);
        float sd = length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - 0.15;
        a = clamp(0.65 - abs(sd) * vSize, 0.0, 1.0);
    } else if (t == $PLANETARY_NEBULA) {   // a small circle with ticks
        float ticks = (step(abs(vLocal.x), px) + step(abs(vLocal.y), px)) * step(0.6, d) * step(d, 0.9);
        a = max(ring(d, 0.45, 1.3), ring(d, 0.0, 0.0) + ticks);
    } else if (t == $RING) {               // the selection: four arcs that slowly turn
        float ang = atan(vLocal.y, vLocal.x) + uTime * 0.6;
        a = ring(d, 0.86, 2.0) * smoothstep(0.15, 0.3, abs(sin(ang * 2.0)));
    } else if (t == $ARROW) {              // points right; the vertex shader turns it
        float outside = max(max(-vLocal.x - 0.55, abs(vLocal.y) * 1.4 + vLocal.x - 0.75), 0.0);
        a = (1.0 - smoothstep(0.0, px * 1.5, outside)) * step(-0.6, vLocal.x);
    } else if (t == $PULSE) {              // circles spreading out, one after the other
        for (int i = 0; i < 2; i++) {
            float age = fract(uTime * 0.45 + float(i) * 0.5);
            a = max(a, ring(d, 0.42 + 0.54 * age, 2.4) * (1.0 - age));
        }
        a = max(a, ring(d, 0.42, 1.6) * 0.8);
    } else if (t == $DOT) {
        a = clamp((1.0 - d) * vSize, 0.0, 1.0);
    } else {                               // anything else: a small diamond
        a = ring(abs(vLocal.x) + abs(vLocal.y), 0.7, 1.3);
    }
    a *= uColor.a * vAlpha;
    fragColor = vec4(applyMode(uColor.rgb) * a, a);
}
"""

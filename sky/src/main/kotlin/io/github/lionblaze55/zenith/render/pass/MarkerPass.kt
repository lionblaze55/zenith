/*
 * Symbols: deep-sky markers, the ring around the selected object, and the arrow that points to it
 * when it's off screen.
 */
package io.github.lionblaze55.zenith.render.pass

import io.github.lionblaze55.zenith.astro.DEG
import io.github.lionblaze55.zenith.data.SkyCatalog
import io.github.lionblaze55.zenith.objects.SkyObjects
import io.github.lionblaze55.zenith.render.FloatList
import io.github.lionblaze55.zenith.render.Frame
import io.github.lionblaze55.zenith.render.Gl
import io.github.lionblaze55.zenith.render.Mesh
import io.github.lionblaze55.zenith.render.Program
import io.github.lionblaze55.zenith.render.Rgba
import io.github.lionblaze55.zenith.render.SkyObject
import io.github.lionblaze55.zenith.render.smoothstep
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin


internal class MarkerPass(private val paint: Painter, private val catalog: SkyCatalog, private val objects: SkyObjects) {
    private val program = Program(paint.gl, MARKER_VS, MARKER_FS)
    private val deepSky = Mesh(paint.gl, LAYOUT, deepSkyVertices())
    private val selection = Mesh(paint.gl, LAYOUT, null, 9 * 6, dynamic = true)
    private val vertices = FloatList(9 * 6)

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
        val c = f.proj.camera(objects.directionOf(selected, f.bodies) ?: return)
        val p = f.proj.screenOfCamera(c)
        vertices.clear()
        if (p != null && f.proj.onScreen(p, -24.0 * f.density)) {
            // Lock-on: the ring closes in from wider and fades up when something is picked.
            val e = 1 - (1 - f.input.lock.toDouble()).pow(3)
            // Zoomed right in on a star, the star itself is the marker: the ring fades away.
            val alpha = e * (1 - smoothstep(0.25, 0.7, f.closeUp?.amount ?: 0.0))
            val radius = ringRadius(f, selected, f.proj.pxPerRadianAt(c)) ?: return
            if (alpha > 0.01) symbol(p.x, f.height - p.y, RING, (radius * (1 + 0.9 * (1 - e)) / f.density).toFloat(), alpha.toFloat())
        } else {
            // On an ellipse inside the edges, pointing the way.
            val angle = atan2(c.y, c.x)
            symbol(f.width / 2.0 + cos(angle) * (f.width / 2.0 - 34 * f.density),
                f.height / 2.0 + sin(angle) * (f.height / 2.0 - 96 * f.density),
                ARROW, 13f, 1f, angle.toFloat())
        }
        if (vertices.size == 0) return
        selection.update(vertices)
        begin(f, onSky = false)
        program.set("uColor", SELECTED)
        selection.draw(Gl.TRIANGLES)
    }

    /** Pixels; null for constellations, which light up instead of getting a ring. */
    private fun ringRadius(f: Frame, selected: SkyObject, pxPerRadian: Double): Double? {
        val smallest = 15.0 * f.density
        return when (selected) {
            is SkyObject.ConstellationObj -> null
            is SkyObject.Planet -> max(
                f.bodies.first { it.body == selected.body }.radiusDeg * DEG * pxPerRadian * 1.25 + 6 * f.density, smallest,
            )
            is SkyObject.DeepSkyObj -> max(catalog.deepSky[selected.index].sizeArcmin / 60 * DEG * pxPerRadian * 0.6, smallest)
            is SkyObject.Star -> max((f.closeUp?.radius ?: 0.0) * 1.18 + 6 * f.density, smallest)
        }
    }

    private fun begin(f: Frame, onSky: Boolean) {
        paint.blend(Blend.OVER)
        program.begin(f)
        program.projectSky(f)
        program.set("uScreen", if (onSky) 0f else 1f)
        program.set("uDensity", f.density)
        program.set("uTime", f.input.animSeconds.toFloat())
    }

    /** Adds a symbol at a screen position, y up. */
    private fun symbol(x: Double, yUp: Double, type: Float, sizeDp: Float, alpha: Float, rotation: Float = 0f) {
        for (c in 0 until 6) vertices.add(x.toFloat(), yUp.toFloat(), 0f, SQUARE[c * 2], SQUARE[c * 2 + 1], type, sizeDp, alpha, rotation)
    }

    private fun deepSkyVertices(): FloatArray {
        val v = FloatList(catalog.deepSky.size * 54)
        for (d in catalog.deepSky) {
            val mag = d.mag ?: if (d.isMessier || d.name.isNotEmpty()) 9.0 else 12.0
            for (c in 0 until 6) v.add(d.dir.x.toFloat(), d.dir.y.toFloat(), d.dir.z.toFloat(), SQUARE[c * 2], SQUARE[c * 2 + 1],
                symbolFor(d.type), if (d.isMessier) 7.5f else 6f, mag.toFloat(), 0f)
        }
        return v.toArray()
    }

    private companion object {
        val LAYOUT = intArrayOf(3, 2, 4)
        /** Two triangles. */
        val SQUARE = floatArrayOf(-1f, -1f, 1f, -1f, 1f, 1f, -1f, -1f, 1f, 1f, -1f, 1f)

        val DEEP_SKY = Rgba.hex(0xB39DF0, 0.75f)
        val SELECTED = Rgba.hex(0xFFD27A, 0.95f)

        // Symbol numbers, as MARKER_FS draws them.
        const val RING = 9f
        const val ARROW = 10f
        fun symbolFor(type: String): Float = when (type) {
            "galaxy" -> 0f
            "open cluster" -> 1f
            "globular cluster" -> 2f
            "nebula", "supernova remnant", "dark nebula" -> 3f
            "planetary nebula" -> 4f
            else -> 5f
        }
    }
}

private const val MARKER_VS = GLSL_HEADER + GLSL_PROJECTION + """
layout(location = 0) in vec3 aPos;       // direction (J2000), or screen pixels if uScreen = 1
layout(location = 1) in vec2 aCorner;    // -1..1
layout(location = 2) in vec4 aInfo;     // type, size (px), magnitude, rotation
uniform float uScreen;
uniform float uLimit;
uniform float uDensity;
out vec2 vLocal;
flat out float vType;
flat out float vSize;
out float vAlpha;
void main() {
    float size = aInfo.y * uDensity;
    vec2 centre;
    if (uScreen > 0.5) {
        centre = aPos.xy;
        vAlpha = aInfo.z;
    } else {
        vec4 c = projectCam(toCamera(aPos));
        if (c.z > 1.0 || aInfo.z > uLimit) { gl_Position = vec4(2.0, 2.0, 2.0, 1.0); return; }
        centre = clipToPixels(c);
        vAlpha = clamp((uLimit - aInfo.z) / 1.5, 0.0, 1.0);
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
    float a = 0.0;
    int t = int(vType + 0.5);
    float px = 1.0 / vSize;
    if (t == 0) {            // galaxy: an ellipse
        float e = length(vLocal * vec2(0.62, 1.0) / 0.62);
        a = ring(e * 0.62, 0.62, 1.3);
    } else if (t == 1) {     // open cluster: dashed circle
        float ang = atan(vLocal.y, vLocal.x);
        a = ring(d, 0.8, 1.3) * step(0.0, sin(ang * 8.0));
    } else if (t == 2) {     // globular cluster: circle with a cross
        a = max(ring(d, 0.8, 1.3), (1.0 - smoothstep(0.0, px * 1.3, min(abs(vLocal.x), abs(vLocal.y)))) * step(d, 0.8));
    } else if (t == 3) {     // nebula: rounded square
        vec2 q = abs(vLocal) - vec2(0.55);
        float sd = length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - 0.15;
        a = clamp(0.65 - abs(sd) * vSize, 0.0, 1.0);
    } else if (t == 4) {     // planetary nebula: small circle with ticks
        a = max(ring(d, 0.45, 1.3), ring(d, 0.0, 0.0) + (step(abs(vLocal.x), px) + step(abs(vLocal.y), px)) * step(0.6, d) * step(d, 0.9));
    } else if (t == 9) {     // selection: a ring of four arcs that slowly turns
        float ang = atan(vLocal.y, vLocal.x) + uTime * 0.6;
        a = ring(d, 0.86, 2.0) * smoothstep(0.15, 0.3, abs(sin(ang * 2.0)));
    } else if (t == 10) {    // arrow pointing right (rotated by the vertex shader)
        vec2 p = vLocal;
        float tri = max(max(-p.x - 0.55, abs(p.y) * 1.4 + p.x - 0.75), 0.0);
        a = (1.0 - smoothstep(0.0, px * 1.5, tri)) * step(-0.6, p.x);
    } else {                 // anything else: a small diamond
        a = ring(abs(vLocal.x) + abs(vLocal.y), 0.7, 1.3);
    }
    a *= uColor.a * vAlpha;
    fragColor = vec4(applyMode(uColor.rgb) * a, a);
}
"""

/*
 * Stars and point-like planets: a sharp core and a soft halo, sized and dimmed by magnitude, added
 * on top of each other like light. All 99,000 stars sit in one buffer, brightest first, so drawing
 * "everything brighter than X" is a single call for the first N.
 *
 * How big and bright a star of a given magnitude looks is decided in STAR_VS, its shape in STAR_FS.
 */
package io.github.lionblaze55.zenith.render.pass

import io.github.lionblaze55.zenith.astro.Body
import io.github.lionblaze55.zenith.astro.BodyState
import io.github.lionblaze55.zenith.data.SkyCatalog
import io.github.lionblaze55.zenith.render.FloatList
import io.github.lionblaze55.zenith.render.Frame
import io.github.lionblaze55.zenith.render.Gl
import io.github.lionblaze55.zenith.render.Mesh
import io.github.lionblaze55.zenith.render.Program
import io.github.lionblaze55.zenith.render.Rgba
import io.github.lionblaze55.zenith.render.StarColour
import kotlin.math.max

internal class StarPass(private val paint: Painter, private val catalog: SkyCatalog) {
    private val program = Program(paint.gl, STAR_VS, STAR_FS)
    private val stars = Mesh(paint.gl, LAYOUT, starVertices())
    private val planets = Mesh(paint.gl, LAYOUT, null, FLOATS * Body.entries.size, dynamic = true)
    private val vertices = FloatList(FLOATS * Body.entries.size)
    /** The largest point the GPU can draw, pixels. (Some don't say; 64 is common.) */
    private val maxPoint = paint.gl.maxPointSize().takeIf { it >= 1f } ?: 64f

    fun draw(f: Frame) {
        begin(f, f.starLimit)
        // Zoomed in on a star, the others dim to an eighth.
        program.set("uBright", f.look.starBrightness * (0.12f + 0.88f * f.keep.toFloat()))
        stars.draw(Gl.POINTS, 0, catalog.stars.countBrighterThan((f.starLimit + 0.2).toFloat()))
    }

    /** Planets too small on screen to show a disc. */
    fun drawPlanets(f: Frame, points: List<BodyState>) {
        if (points.isEmpty()) return
        vertices.clear()
        for (b in points) {
            val colour = PLANET_COLOURS.getValue(b.body)
            vertices.add(b.dir.x.toFloat(), b.dir.y.toFloat(), b.dir.z.toFloat(), b.magnitude.toFloat())
            vertices.add(colour.r, colour.g, colour.b)
        }
        planets.update(vertices)
        begin(f, max(f.starLimit, 1.5))   // planets still show when hardly any stars do
        program.set("uBright", f.look.starBrightness)
        program.set("uExtinction", 0f)
        planets.draw(Gl.POINTS)
    }

    /** [limit]: the faintest magnitude drawn. */
    private fun begin(f: Frame, limit: Double) {
        val air = f.layers.atmosphere
        paint.blend(Blend.ADD)
        program.begin(f)
        program.projectSky(f)
        program.set("uLimit", limit.toFloat())
        program.set("uMaxPoint", maxPoint)
        program.set("uDensity", f.density)
        program.set("uExtinction", if (air) 1f else 0f)
        program.set("uTwinkle", if (f.look.twinkle && air) 1f else 0f)
        program.set("uTime", (f.input.animSeconds % 1000.0).toFloat())
        program.set("uSpikes", if (f.look.spikes) 1f else 0f)
    }

    private fun starVertices(): FloatArray {
        val stars = catalog.stars
        val v = FloatArray(stars.count * FLOATS)
        for (i in 0 until stars.count) {
            val at = i * FLOATS
            stars.xyz.copyInto(v, at, i * 3, i * 3 + 3)
            v[at + 3] = stars.mag[i]
            StarColour.ofBv(stars.bv[i]).copyInto(v, at + 4)
        }
        return v
    }

    private companion object {
        /** Direction, magnitude, colour. */
        val LAYOUT = intArrayOf(3, 1, 3)
        val FLOATS = LAYOUT.sum()

        val PLANET_COLOURS: Map<Body, Rgba> = mapOf(
            Body.MERCURY to Rgba(0.95f, 0.9f, 0.85f),
            Body.VENUS to Rgba(1f, 0.97f, 0.88f),
            Body.MARS to Rgba(1f, 0.62f, 0.42f),
            Body.JUPITER to Rgba(1f, 0.93f, 0.80f),
            Body.SATURN to Rgba(1f, 0.88f, 0.66f),
            Body.URANUS to Rgba(0.75f, 0.95f, 1f),
            Body.NEPTUNE to Rgba(0.6f, 0.72f, 1f),
            Body.PLUTO to Rgba(0.9f, 0.85f, 0.8f),
        )
    }
}

private const val STAR_VS = GLSL_HEADER + GLSL_PROJECTION + """
layout(location = 0) in vec3 aPos;
layout(location = 1) in float aMag;
layout(location = 2) in vec3 aColor;
uniform float uLimit;       // faintest magnitude shown
uniform float uDensity;     // screen density (1 = 160 dpi)
uniform float uBright;      // user brightness, around 1
uniform float uExtinction;  // dim towards the horizon (0/1)
uniform float uTwinkle;     // 0/1
uniform float uTime;        // seconds
uniform float uMaxPoint;    // the GPU's largest point sprite, pixels
uniform float uSpikes;      // 0/1
out vec3 vColor;
out float vCore;            // radius of the sharp middle, pixels
out float vHaloR;           // radius of the halo, pixels
out float vHalo;            // strength of the halo
out float vRadius;          // half the point's size, pixels
out float vSpike;           // strength of the spikes
void main() {
    vec3 h = refractEnu(uWorld * aPos);
    gl_Position = projectCam(uView * h);
    // Near the horizon we look through more air (38 times more than overhead), which dims stars.
    float up = max(h.z, 0.0);
    float airmass = 1.0 / (up + 0.025 * exp(-11.0 * up));
    float m = aMag + uExtinction * 0.2 * (min(airmass, 38.0) - 1.0);
    // How many magnitudes above the faintest: everything below goes by this.
    float d = uLimit - m;
    if (d <= 0.0 || gl_Position.z > 1.0) {
        gl_Position = vec4(2.0, 2.0, 2.0, 1.0);
        gl_PointSize = 0.0;
        return;
    }
    if (uTwinkle > 0.0) {
        // Each star to its own rhythm, and more so near the horizon.
        float seed = float(gl_VertexID) * 12.9898;
        float wobble = sin(uTime * (5.0 + fract(seed) * 6.0) + seed) * sin(uTime * 2.3 + seed * 1.7);
        d += uTwinkle * wobble * 0.35 * (1.0 - up);
    }
    // Light, compared with the faintest star shown. Magnitudes are logarithmic: 5 more is 100 times less.
    float lum = pow(10.0, 0.4 * min(d, 10.0)) * uBright;
    // Core radius grows slowly with brightness; faint stars stay pin-sharp.
    float core = clamp(0.5 * pow(lum, 0.205), 0.45, 3.6) * uDensity;
    float halo = smoothstep(2.0, 7.0, d) * min(0.11 * pow(lum, 0.14), 0.5) * uBright;
    float haloR = core * (3.0 + 5.0 * smoothstep(3.0, 9.0, d));
    // Bright stars keep more of their colour (faint ones look white to the eye).
    vec3 tint = mix(vec3(dot(aColor, vec3(0.3, 0.59, 0.11))), aColor, 0.75 + 0.5 * smoothstep(3.0, 8.0, d));
    vColor = tint * clamp(d / 1.4, 0.0, 1.0) * min(uBright, 1.4);
    vCore = core;
    vHaloR = haloR;
    vHalo = halo;
    vSpike = uSpikes * smoothstep(6.0, 9.0, d) * 0.55;
    float spikeLen = vSpike > 0.0 ? haloR * 3.4 : 0.0;
    vRadius = max(halo > 0.001 ? haloR * 2.2 : core * 2.2, spikeLen) + 1.0;
    // Some GPUs cap sprite size; shrink the halo to fit rather than have it cut off square.
    float cap = uMaxPoint * 0.5;
    if (vRadius > cap) {
        vHaloR *= cap / vRadius;
        vRadius = cap;
    }
    gl_PointSize = vRadius * 2.0;
}
"""

private const val STAR_FS = GLSL_HEADER + GLSL_NIGHT_VISION + """
in vec3 vColor;
in float vCore;
in float vHaloR;
in float vHalo;
in float vRadius;
in float vSpike;
out vec4 fragColor;
void main() {
    vec2 p = (gl_PointCoord - 0.5) * 2.0 * vRadius;   // pixels from the star
    float r = length(p);
    // Point spread: a sharp core, a soft inner glow and a faint wide halo.
    float core = exp(-(r * r) / (vCore * vCore) * 1.4);
    float glow = exp(-(r * r) / (vCore * vCore * 9.0)) * 0.22;
    float halo = vHalo * (exp(-r / vHaloR * 2.2) + 0.35 * exp(-r / vHaloR * 0.9));
    float spikes = 0.0;
    if (vSpike > 0.0) {
        // Diffraction spikes: thin, tapering, at 45 degrees like a reflector's vanes.
        vec2 q = vec2(p.x + p.y, p.x - p.y) * 0.7071;
        float w = max(vCore * 0.22, 0.6);
        float reach = vHaloR * 1.1;
        spikes = (exp(-abs(q.x) / w) * exp(-abs(q.y) / reach) + exp(-abs(q.y) / w) * exp(-abs(q.x) / reach)) * vSpike;
    }
    vec3 whiteHot = vec3(core * core * 0.35) * length(vColor);
    vec3 c = vColor * (core + glow + halo + spikes) + whiteHot;
    fragColor = vec4(applyMode(c), 1.0);
}
"""

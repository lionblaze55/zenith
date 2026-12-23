/*
 * A star seen up close: a glowing sphere whose surface is generated from what the catalog says
 * about it (see StarPhysics). Convection cells sized by the kind of star, starspots on cool stars,
 * limb darkening and reddening, a corona and prominences. Colours come from StarColour, the same
 * scale as the star's dot. Used for a star you've zoomed into, and for the Sun.
 */
package io.github.lionblaze55.zenith.render.pass

import io.github.lionblaze55.zenith.astro.Vec3
import io.github.lionblaze55.zenith.objects.StarClass
import io.github.lionblaze55.zenith.objects.StarPhysics
import io.github.lionblaze55.zenith.render.Frame
import io.github.lionblaze55.zenith.render.Gl
import io.github.lionblaze55.zenith.render.Program
import io.github.lionblaze55.zenith.render.Pt
import io.github.lionblaze55.zenith.render.StarColour
import io.github.lionblaze55.zenith.render.smoothstep
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin


internal class StarSpherePass(private val paint: Painter) {
    private val program = Program(paint.gl, STAR_DISC_VS, STAR_DISC_FS)

    /** The star we've zoomed in on, if there is one. */
    fun drawCloseUp(f: Frame) {
        val c = f.closeUp ?: return
        if (c.amount > 0.001) draw(f, c.physics, c.at, c.radius, smoothstep(0.0, 0.5, c.amount), reach = 3.0)
    }

    /** A star of [radius] pixels centred at [at] (y down). Its glow fades out at [reach] radii. */
    fun draw(f: Frame, star: StarPhysics, at: Pt, radius: Double, alpha: Double, reach: Double) {
        paint.blend(Blend.OVER)
        program.begin(f)
        program.set("uCentre", at.x.toFloat(), (f.height - at.y).toFloat())
        program.set("uRadius", radius.toFloat())
        program.set("uQuad", (radius * reach).toFloat())
        program.set("uQuadR", reach.toFloat())
        program.set("uAlpha", alpha.toFloat())
        program.set("uTime", (f.input.animSeconds % 3600.0).toFloat())
        setAxis(star, f.input.animSeconds)
        setSurface(star)
        paint.square.draw(Gl.TRIANGLE_STRIP)
    }

    /** A rotation axis tilted towards us by an amount that depends on the star. */
    private fun setAxis(star: StarPhysics, seconds: Double) {
        val turn = (star.seed * 2654435761L % 1000) / 1000.0 * 2 * PI
        val tilt = 0.6 + ((star.seed * 40503L) % 1000) / 1000.0 * 0.7
        val pole = Vec3(sin(tilt) * cos(turn), cos(tilt), sin(tilt) * sin(turn)).normalized()
        program.set("uPole", pole)
        program.set("uMeridian", (Vec3(0.0, 0.0, 1.0) - pole * pole.z).normalized())
        program.set("uSpin", (seconds * 2 * PI / 300 % (2 * PI)).toFloat())
    }

    private fun setSurface(star: StarPhysics) {
        val t = star.temperature
        val kind = star.starClass
        val hot = smoothstep(7000.0, 12000.0, t)
        val dwarf = kind == StarClass.MAIN_SEQUENCE || kind == StarClass.SUBGIANT
        val face = StarColour.of(t)
        val edge = StarColour.of(t * 0.7)
        program.set("uStarColor", face[0], face[1], face[2])
        program.set("uLimbColor", edge[0] * 0.75f, edge[1] * 0.75f, edge[2] * 0.75f)
        program.set("uLimbDark", (0.78 - 0.4 * hot).toFloat())
        program.set("uHot", hot.toFloat())
        program.set("uSeed", (star.seed % 997).toFloat())
        program.set("uCorona", (if (kind == StarClass.SUPERGIANT || kind == StarClass.GIANT) 0.75 else 1.0 - 0.15 * hot).toFloat())
        // The bigger the star, the fewer and larger its convection cells.
        program.set("uCellScale", when (kind) {
            StarClass.SUPERGIANT -> 4.5f
            StarClass.BRIGHT_GIANT -> 7f
            StarClass.GIANT -> 11f
            StarClass.SUBGIANT -> 26f
            StarClass.MAIN_SEQUENCE -> 70f
            StarClass.WHITE_DWARF -> 90f
        })
        program.set("uSpots", when {
            t > 7000 -> 0.0
            // Sun-like and cooler dwarfs have spots; a few sunspot groups make the Sun look like the Sun.
            kind == StarClass.MAIN_SEQUENCE -> 0.28 + 0.45 * smoothstep(5800.0, 3200.0, t)
            kind == StarClass.SUPERGIANT -> 0.25
            else -> 0.12
        }.toFloat())
        program.set("uSpotFreq", if (dwarf) 14f else 2.6f)
        program.set("uBands", if (dwarf) 1f else 0f)
    }
}

private const val STAR_DISC_VS = GLSL_HEADER + """
layout(location = 0) in vec2 aCorner;   // -1..1
uniform vec2 uCentre;    // pixels, y up
uniform float uQuad;     // half size of the quad, pixels
uniform float uRadius;   // the star's radius, pixels
uniform vec2 uViewport;
out vec2 vLocal;         // in star radii
void main() {
    vLocal = aCorner * uQuad / uRadius;
    vec2 px = uCentre + aCorner * uQuad;
    gl_Position = vec4(px / uViewport * 2.0 - 1.0, 0.0, 1.0);
}
"""

private const val STAR_DISC_FS = GLSL_HEADER + GLSL_NIGHT_VISION + """
in vec2 vLocal;
out vec4 fragColor;
uniform float uTime;
uniform float uRadius;
uniform float uQuadR;       // quad half size in star radii
uniform float uAlpha;
uniform vec3 uPole;         // star's rotation axis, in the view frame (x right, y up, z towards us)
uniform vec3 uMeridian;
uniform float uSpin;
uniform vec3 uStarColor;
uniform vec3 uLimbColor;
uniform float uCellScale;
uniform float uSpots;
uniform float uLimbDark;
uniform float uCorona;
uniform float uSeed;
uniform float uHot;
uniform float uSpotFreq;     // size of the spot pattern: high for small sunspots
uniform float uBands;        // 1: spots in latitude bands, like the Sun's
const float PI = 3.14159265;
// ---- Noise ------------------------------------------------------------------------------

float hash13(vec3 p) {
    p = fract(p * 0.1031 + uSeed * 0.0131);
    p += dot(p, p.zyx + 31.32);
    return fract((p.x + p.y) * p.z);
}
vec3 hash33(vec3 p) {
    p = fract(p * vec3(0.1031, 0.1030, 0.0973) + uSeed * 0.0171);
    p += dot(p, p.yxz + 33.33);
    return fract((p.xxy + p.yxx) * p.zyx);
}

float valueNoise(vec3 p) {
    vec3 i = floor(p);
    vec3 f = fract(p);
    vec3 u = f * f * f * (f * (f * 6.0 - 15.0) + 10.0);
    float n000 = hash13(i), n100 = hash13(i + vec3(1, 0, 0)), n010 = hash13(i + vec3(0, 1, 0)), n110 = hash13(i + vec3(1, 1, 0));
    float n001 = hash13(i + vec3(0, 0, 1)), n101 = hash13(i + vec3(1, 0, 1));
    float n011 = hash13(i + vec3(0, 1, 1)), n111 = hash13(i + vec3(1, 1, 1));
    return mix(mix(mix(n000, n100, u.x), mix(n010, n110, u.x), u.y), mix(mix(n001, n101, u.x), mix(n011, n111, u.x), u.y), u.z);
}

float fbm(vec3 p, int octaves) {
    float a = 0.5, s = 0.0;
    for (int i = 0; i < 6; i++) {
        if (i >= octaves) break;
        s += a * valueNoise(p);
        p = p * 2.03 + vec3(1.7, 9.2, 3.1);
        a *= 0.5;
    }
    return s;
}

// Cellular noise: distance to the nearest and second-nearest moving cell centre.
// Convection looks like this: bright rising cells, dark sinking lanes between them.
vec2 cells(vec3 p, float t) {
    vec3 i = floor(p);
    vec3 f = fract(p);
    float d1 = 8.0, d2 = 8.0;
    for (int z = -1; z <= 1; z++) for (int y = -1; y <= 1; y++) for (int x = -1; x <= 1; x++) {
        vec3 g = vec3(float(x), float(y), float(z));
        vec3 o = hash33(i + g);
        o = 0.5 + 0.38 * sin(t * (0.6 + o) + 6.2831 * o);
        float d = length(g + o - f);
        if (d < d1) { d2 = d1; d1 = d; } else if (d < d2) { d2 = d; }
    }
    return vec2(d1, d2);
}

// Turns a point on the unit sphere into the star's rotating frame.
vec3 spun(vec3 n) {
    vec3 e = normalize(cross(uPole, uMeridian));
    float x = dot(n, uMeridian), y = dot(n, e), z = dot(n, uPole);
    float c = cos(uSpin), s = sin(uSpin);
    return vec3(c * x - s * y, s * x + c * y, z);
}

vec3 starSurface(vec3 n, float mu) {
    vec3 q = spun(n);
    float t = uTime;
    // Granulation: cellular noise, distorted by a slow flow so cells aren't too regular.
    vec3 warp = vec3(fbm(q * 3.0 + t * 0.02, 3), fbm(q * 3.0 + 11.0 - t * 0.02, 3), fbm(q * 3.0 + 23.0, 3)) - 0.5;
    vec2 c = cells(q * uCellScale + warp * 2.6, t * 0.35);
    float lanes = smoothstep(0.0, 0.55, c.y - c.x);           // darker between cells
    float centre = 1.0 - smoothstep(0.0, 1.0, c.x);           // brighter cell middles
    float gran = mix(0.78, 1.0, lanes) * (0.92 + 0.12 * centre);
    // Supergranulation: a bigger, softer pattern.
    gran *= 0.9 + 0.2 * fbm(q * uCellScale * 0.18 + t * 0.01, 3);
    gran = mix(gran, 1.0, uHot * 0.75);                       // hot stars: little visible convection
    // Cells only a few pixels across would just look like grain: fade them in as they grow.
    float cellPx = uRadius * 2.4 / uCellScale;
    gran = mix(1.0, gran, smoothstep(7.0, 18.0, cellPx));

    // Starspots: dark umbra in a lighter penumbra, with bright faculae around them, near the limb.
    // Dwarfs like the Sun get small sunspot groups in two bands either side of the equator;
    // giants get a few huge spots anywhere.
    float spotField = fbm(q * uSpotFreq + vec3(uSeed), 5);
    float band = mix(1.0, smoothstep(0.08, 0.2, abs(q.z)) * (1.0 - smoothstep(0.42, 0.58, abs(q.z))), uBands);
    float th = 0.71 - 0.2 * uSpots;
    float amt = min(uSpots * 3.0, 1.0) * band;
    float spot = smoothstep(th, th + 0.035, spotField) * amt;
    float umbra = smoothstep(th + 0.05, th + 0.075, spotField) * amt;
    float faculae = smoothstep(th - 0.1, th, spotField) * (1.0 - spot) * pow(1.0 - mu, 1.5) * amt;

    // Limb darkening and limb reddening: we see cooler, higher layers towards the edge.
    float limb = 1.0 - uLimbDark * (1.0 - pow(mu, 0.9)) - 0.12 * (1.0 - mu) * (1.0 - mu);
    vec3 col = mix(uLimbColor, uStarColor, pow(mu, 0.45));
    float b = limb * gran * (1.0 - 0.45 * spot - 0.4 * umbra) * (1.0 + 0.6 * faculae);
    return col * b * 2.0;
}

// Light around the star: a corona with streamers, and prominences at the limb.
vec3 starGlow(vec3 closest, float r) {
    vec3 n = normalize(closest);
    vec3 q = spun(n);
    float h = r - 1.0;
    float streamers = 0.45 + 1.1 * fbm(vec3(q.xy * 3.5, q.z * 1.2) + uTime * 0.01, 4);
    float corona = exp(-h * 9.0) * 1.1 + exp(-h * (2.6 - 1.2 * uHot)) * 0.45 * streamers + exp(-h * 0.55) * 0.12;
    vec3 col = uStarColor * corona * uCorona;
    // Prominences: thin glowing arcs just above the surface on cooler stars.
    float prom = smoothstep(0.66, 0.8, fbm(q * 9.0 + vec3(0.0, 0.0, uTime * 0.03), 4)) * exp(-h * 24.0);
    col += vec3(1.0, 0.32, 0.22) * prom * (1.0 - uHot) * 1.6;
    return col;
}

// Stars: keep the hue and compress only the brightness, so a star stays richly coloured and
// only its very brightest parts run towards white.
vec3 glowTone(vec3 c) {
    c = max(c, 0.0);
    float m = max(c.r, max(c.g, c.b));
    if (m <= 1e-5) return c;
    vec3 hue = c / m;
    float v = 1.0 - exp(-m * 1.5);
    return hue * v + (1.0 - hue) * pow(v, 8.0) * 0.15;
}
void main() {
    float r = length(vLocal);
    vec3 col;
    float a = 0.0;
    vec3 glow = starGlow(vec3(vLocal, 0.0) + vec3(1e-4, 0.0, 0.0), max(r, 1.0));
    if (r < 1.0) {
        vec3 n = vec3(vLocal, sqrt(1.0 - r * r));
        float edge = clamp((1.0 - r) * uRadius * 1.5, 0.0, 1.0);   // smooth rim
        col = mix(glow, starSurface(n, n.z), edge);
        a = edge;
    } else {
        col = glow;
    }
    col *= 1.0 - smoothstep(uQuadR * 0.6, uQuadR, r);   // fade out before the quad's edge
    col = max(mix(vec3(dot(col, vec3(0.3, 0.55, 0.15))), col, 1.3), 0.0);   // a richer colour on a big disc
    col = glowTone(col);
    fragColor = vec4(applyMode(col) * uAlpha, a * uAlpha);
}
"""

/*
 * The Sun, Moon and planets as lit spheres with their real surface maps, the Moon's phase, Saturn's
 * rings (with the planet's shadow on them) and a soft glow. Planets too small to show a disc are
 * drawn by StarPass as points of light.
 */
package io.github.lionblaze55.zenith.render.pass

import io.github.lionblaze55.zenith.astro.Body
import io.github.lionblaze55.zenith.astro.BodyState
import io.github.lionblaze55.zenith.astro.DEG
import io.github.lionblaze55.zenith.astro.Vec3
import io.github.lionblaze55.zenith.objects.StarPhysics
import io.github.lionblaze55.zenith.render.BodyLighting
import io.github.lionblaze55.zenith.render.DetailMaps
import io.github.lionblaze55.zenith.render.Frame
import io.github.lionblaze55.zenith.render.Gl
import io.github.lionblaze55.zenith.render.Program
import io.github.lionblaze55.zenith.render.Pt
import io.github.lionblaze55.zenith.render.Rgba
import io.github.lionblaze55.zenith.render.StarColour
import io.github.lionblaze55.zenith.render.Textures
import io.github.lionblaze55.zenith.render.smoothstep
import kotlin.math.max
import kotlin.math.min


internal class BodyPass(
    private val paint: Painter, textures: Textures, private val detail: DetailMaps,
    private val stars: StarPass, private val spheres: StarSpherePass,
) {
    private val program = Program(paint.gl, BODY_VS, BODY_FS)
    private val maps = Body.entries.associateWith {
        textures.load("textures/${it.texture}.webp", repeatS = true, mipmaps = it == Body.MOON)
    }
    private val rings = textures.load("textures/saturn_rings.png", repeatS = false, mipmaps = false)

    /** A body on screen: its centre, and its real radius in pixels. */
    private class Disc(val state: BodyState, val at: Pt, val radius: Double) { val body get() = state.body }

    fun draw(f: Frame) {
        val points = ArrayList<BodyState>()
        val discs = ArrayList<Disc>()
        // Furthest first, so nearer ones cover them.
        for (b in f.bodies.sortedByDescending { it.distance }) {
            if (b.body.isPlanet && !f.layers.planets) continue
            val c = f.proj.camera(b.dir)
            val at = f.proj.screenOfCamera(c) ?: continue
            val radius = b.radiusDeg * DEG * f.proj.pxPerRadianAt(c)
            if (b.body.isPlanet && radius < SMALLEST_DISC * f.density) points += b
            else if (f.proj.onScreen(at, shownRadius(f, b.body, radius) * 3 + 40)) discs += Disc(b, at, radius)
        }
        stars.drawPlanets(f, points)
        for (d in discs) if (d.body == Body.SUN) drawSun(f, d) else drawBody(f, d)
    }

    /** Zoomed in, the Sun is drawn like any star up close; until then as a bright disc. */
    private fun drawSun(f: Frame, d: Disc) {
        val sphere = smoothstep(12.0 * f.density, 28.0 * f.density, d.radius)
        if (sphere < 1.0) drawBody(f, d, opacity = 1 - sphere)
        if (sphere > 0.0) spheres.draw(f, StarPhysics.SUN, d.at, d.radius, sphere, reach = 2.2)
    }

    private fun drawBody(f: Frame, d: Disc, opacity: Double = 1.0) {
        val b = d.state
        val radius = shownRadius(f, d.body, d.radius)
        paint.blend(Blend.OVER)
        program.begin(f)
        program.set("uKind", when (d.body) { Body.MOON -> 1f; Body.SUN -> 2f; Body.SATURN -> 3f; else -> 0f })
        program.set("uFadeOut", opacity.toFloat())
        program.set("uFade", if (d.body.isPlanet) (1 - 0.6 * f.day).toFloat() else 1f)
        program.set("uCentre", d.at.x.toFloat(), (f.height - d.at.y).toFloat())
        setGlow(f, b, radius)

        // Which way round it is, and where its light comes from (all J2000).
        val towardUs = -b.dir
        val screenRight = f.proj.j2000Of(f.proj.view.transposed() * Vec3(1.0, 0.0, 0.0))
        val right = (screenRight - towardUs * (screenRight dot towardUs)).normalized()
        program.set("uRight", right); program.set("uUp", towardUs cross right); program.set("uToward", towardUs)
        program.set("uLight", (f.sun.dir * f.sun.distance - b.dir * b.distance).normalized())
        program.set("uPole", d.body.pole); program.set("uMeridian", b.primeMeridian)
        program.set("uEarthshine", if (d.body == Body.MOON) BodyLighting.earthshine(1 - b.illuminated) else 0f)

        val map = maps.getValue(d.body)
        val sharp = detail.get(d.body, wanted = radius > 50 * f.density)
        program.setInt("uTex", 0); paint.bind(0, map)
        program.setInt("uRings", 1); paint.bind(1, rings)
        program.setInt("uTexHd", 2); paint.bind(2, sharp?.texture ?: map)
        program.set("uHdMix", sharp?.fade ?: 0f)
        paint.square.draw(Gl.TRIANGLE_STRIP)
    }

    /** The soft glow around a body, and the size of the square that has to hold it. */
    private fun setGlow(f: Frame, b: BodyState, radius: Double) {
        val body = b.body
        val glowDp = when (body) { Body.SUN -> 10.0; Body.MOON -> 5.0 + 9 * b.illuminated; Body.VENUS, Body.JUPITER -> 2.5; else -> 1.2 }
        val reach = max(if (body == Body.SATURN) 2.4 else 1.0, min(1 + glowDp * f.density * 8 / radius, 60.0))
        program.set("uExtent", (reach * radius).toFloat())
        program.set("uQuad", reach.toFloat())
        val strength = when (body) { Body.SUN -> 1.6; Body.MOON -> 0.35 + 0.55 * b.illuminated; else -> 0.25 } * (1 - 0.7 * f.day)
        // Small discs get relatively more glow, so a planet or a thin Moon stays easy to spot.
        val boost = if (body == Body.SUN) 1.0 else (8 * f.density / radius).coerceIn(0.08, 1.0)
        program.set("uGlow", (strength * boost).toFloat())
        val c = when (body) { Body.SUN -> SUN_GLOW; Body.MOON -> MOON_GLOW; else -> PLANET_GLOW }
        program.set("uGlowColor", c.r, c.g, c.b)
    }

    /** The Sun and Moon are drawn a little larger than life in wide views, so they're easy to find. */
    private fun shownRadius(f: Frame, body: Body, radius: Double) =
        max(radius, f.density * when (body) { Body.SUN -> 5.5; Body.MOON -> 8.0; else -> SMALLEST_DISC })

    private companion object {
        /** Planets smaller than this (dp) are points of light. */
        const val SMALLEST_DISC = 2.2
        val SUN_GLOW = StarColour.of(StarPhysics.SUN_TEMPERATURE).let { Rgba(it[0], it[1], it[2]) }
        val MOON_GLOW = Rgba(0.75f, 0.82f, 0.95f)
        val PLANET_GLOW = Rgba(1f, 0.95f, 0.85f)
    }
}

private const val BODY_VS = GLSL_HEADER + """
layout(location = 0) in vec2 aCorner;
uniform vec2 uCentre;     // pixels
uniform float uExtent;    // half size of the quad in pixels
uniform vec2 uViewport;
out vec2 vLocal;          // in body radii
uniform float uQuad;      // half size of the quad in body radii
void main() {
    vLocal = aCorner * uQuad;
    gl_Position = vec4((uCentre + aCorner * uExtent) / uViewport * 2.0 - 1.0, 0.0, 1.0);
}
"""

private const val BODY_FS = GLSL_HEADER + GLSL_NIGHT_VISION + BodyLighting.GLSL + """
in vec2 vLocal;
out vec4 fragColor;
uniform vec3 uRight;      // screen right, in J2000, at the body
uniform vec3 uUp;
uniform vec3 uToward;     // from the body towards us
uniform vec3 uLight;      // from the body towards the Sun
uniform vec3 uPole;
uniform vec3 uMeridian;   // prime meridian direction
uniform sampler2D uTex;
uniform sampler2D uTexHd;   // the large map, once loaded
uniform float uHdMix;       // 0..1, fades the large map in
uniform sampler2D uRings;
uniform float uKind;      // 0 planet, 1 Moon, 2 Sun, 3 Saturn
uniform float uGlow;      // glow strength around the disc
uniform vec3 uGlowColor;
uniform float uFade;      // overall opacity (daylight fades faint planets)
uniform float uFadeOut;   // the Sun's disc gives way to its generated sphere as you zoom in
uniform float uEarthshine;
uniform float uQuad;

const float PI = 3.14159265;
const float RING_IN = 1.11;
const float RING_OUT = 2.33;

vec3 surface(vec3 n) {
    float lon = atan(dot(n, cross(uPole, uMeridian)), dot(n, uMeridian));
    float lat = asin(clamp(dot(n, uPole), -1.0, 1.0));
    vec2 uv = vec2(0.5 + lon / (2.0 * PI), 0.5 - lat / PI);
    vec3 c = texture(uTex, uv).rgb;
    return uHdMix > 0.0 ? mix(c, texture(uTexHd, uv).rgb, uHdMix) : c;
}

void main() {
    float r2 = dot(vLocal, vLocal);
    vec4 col = vec4(0.0);
    int kind = int(uKind + 0.5);

    // Saturn's rings: where this pixel's line of sight crosses the ring plane.
    vec4 ringCol = vec4(0.0);
    float ringT = 1e9;
    if (kind == 3) {
        vec3 q = vLocal.x * uRight + vLocal.y * uUp;
        float denom = dot(uToward, uPole);
        if (abs(denom) > 1e-4) {
            float t = -dot(q, uPole) / denom;         // along uToward
            vec3 p = q + t * uToward;
            float rr = length(p);
            if (rr > RING_IN && rr < RING_OUT) {
                vec4 tex = texture(uRings, vec2((rr - RING_IN) / (RING_OUT - RING_IN), 0.5));
                // Shadow of the planet on the rings.
                float along = dot(p, uLight);
                float shadow = (along < 0.0 && length(p - along * uLight) < 1.0) ? 0.15 : 1.0;
                float lit = 0.55 + 0.45 * abs(dot(uLight, uPole));
                ringCol = vec4(tex.rgb * lit * shadow, tex.a);
                ringT = t;
            }
        }
    }

    if (r2 < 1.0) {
        vec3 n = vLocal.x * uRight + vLocal.y * uUp + sqrt(1.0 - r2) * uToward;
        float edge = clamp((1.0 - sqrt(r2)) * 80.0, 0.0, 1.0);   // smooth rim
        vec3 c;
        vec3 earth = vec3(0.0);
        if (kind == 2) {
            float mu = sqrt(1.0 - r2);
            // The same gold as the Sun in the star colour scale, with limb darkening and reddening.
            vec3 gold = mix(uGlowColor * vec3(1.0, 0.85, 0.7), mix(vec3(1.0, 0.95, 0.85), uGlowColor, 0.35), pow(mu, 0.5));
            c = gold * (0.42 + 0.58 * pow(mu, 0.6)) * 1.15;
        } else {
            vec3 albedo = surface(n);
            float l = dot(n, uLight);
            bool moon = kind == 1;
            c = albedo * bodyDiffuse(l, moon) * bodyLimb(sqrt(1.0 - r2), moon) * bodyGain(moon);
            earth = albedo * EARTHSHINE * uEarthshine * (1.0 - smoothstep(-0.05, 0.25, l));
            if (kind == 3) {
                // Shadow of the rings on the planet.
                vec3 sp = n;
                float d = dot(uLight, uPole);
                if (abs(d) > 1e-4) {
                    float t = -dot(sp, uPole) / d;
                    if (t > 0.0) {
                        float rr = length(sp + t * uLight);
                        if (rr > RING_IN && rr < RING_OUT) {
                            float ra = texture(uRings, vec2((rr - RING_IN) / (RING_OUT - RING_IN), 0.5)).a;
                            c *= 1.0 - 0.7 * ra;
                        }
                    }
                }
            }
        }
        // Front-facing part of the disc is in front of the far half of the rings.
        float tSurf = -sqrt(1.0 - r2);
        // The night side lets the sky show through (it's only as bright as the sky behind it),
        // while the lit side covers the stars.
        float cover = kind == 2 ? 1.0 : clamp(dot(c, vec3(0.33)) * 5.0, 0.0, 1.0);
        col = vec4(kind == 2 ? c : bodyTone(c + earth), cover) * edge;
        if (ringT < tSurf) col = mix(col, vec4(ringCol.rgb, 1.0), ringCol.a);
        else if (ringCol.a > 0.0 && edge < 1.0) col = mix(vec4(ringCol.rgb * ringCol.a, ringCol.a), col, edge);
    } else if (ringCol.a > 0.0) {
        col = vec4(ringCol.rgb * ringCol.a, ringCol.a);
    }

    // Glow: added light around the disc.
    float d = sqrt(r2);
    float g = uGlow * (exp(-(d - 1.0) * 1.6) * 0.5 + exp(-(d - 1.0) * 0.25) * 0.15) * step(1.0, d)
        * (1.0 - smoothstep(uQuad * 0.55, uQuad, d));
    vec3 rgb = col.rgb + uGlowColor * g;
    float a = clamp(col.a + g * 0.0, 0.0, 1.0);
    fragColor = vec4(applyMode(rgb) * uFade, a * uFade) * uFadeOut;
}
"""

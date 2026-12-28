/*
 * The Sun, Moon and planets as lit spheres with their real surface maps, the Moon's phase, Saturn's
 * rings (with the planet's shadow on them) and a soft glow. Planets too small to show a disc are
 * drawn by StarPass as points of light.
 *
 * Each body is a flat square on the screen. For every pixel the shader works out which point of the
 * ball it's looking at, looks that point up in the surface map, and lights it from where the Sun is.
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
    private class Disc(val state: BodyState, val at: Pt, val radius: Double) {
        val body get() = state.body
    }

    fun draw(f: Frame) {
        val points = ArrayList<BodyState>()
        val discs = ArrayList<Disc>()
        // Furthest first, so nearer ones cover them.
        for (b in f.bodies.sortedByDescending { it.distance }) {
            if (b.body.isPlanet && !f.layers.planets) continue
            val inCamera = f.proj.camera(b.dir)
            val at = f.proj.screenOfCamera(inCamera) ?: continue
            val radius = b.radiusDeg * DEG * f.proj.pxPerRadianAt(inCamera)
            val roomForGlow = shownRadius(f, b.body, radius) * 3 + 40
            if (b.body.isPlanet && radius < SMALLEST_DISC * f.density) points += b
            else if (f.proj.onScreen(at, margin = roomForGlow)) discs += Disc(b, at, radius)
        }
        stars.drawPlanets(f, points)
        for (d in discs) if (d.body == Body.SUN) drawSun(f, d) else drawBody(f, d)
    }

    /** Zoomed in, the Sun is drawn like any star up close; until then as a bright disc. */
    private fun drawSun(f: Frame, d: Disc) {
        val sphere = smoothstep(12.0 * f.density, 28.0 * f.density, d.radius)
        if (sphere < 1.0) drawBody(f, d, opacity = 1 - sphere)
        spheres.draw(f, StarPhysics.SUN, d.at, d.radius, opacity = sphere, reach = 2.2)
    }

    private fun drawBody(f: Frame, d: Disc, opacity: Double = 1.0) {
        val b = d.state
        val radius = shownRadius(f, d.body, d.radius)
        paint.blend(Blend.OVER)
        program.begin(f)
        program.setInt("uKind", when (d.body) {
            Body.MOON -> MOON
            Body.SUN -> SUN
            Body.SATURN -> SATURN
            else -> PLANET
        })
        val daylight = if (d.body.isPlanet) 1 - 0.6 * f.day else 1.0   // washes out the planets
        program.set("uOpacity", (opacity * daylight).toFloat())
        program.set("uCentre", d.at.x.toFloat(), (f.height - d.at.y).toFloat())
        setGlow(f, b, radius)

        // Which way round it is, and where its light comes from. All of this is in J2000: the shader
        // needs to know which J2000 directions "right", "up" and "towards us" are at the body.
        val towardUs = -b.dir
        val screenRight = f.proj.j2000Of(f.proj.view.transposed() * Vec3(1.0, 0.0, 0.0))
        val right = (screenRight - towardUs * (screenRight dot towardUs)).normalized()
        program.set("uRight", right)
        program.set("uUp", towardUs cross right)
        program.set("uToward", towardUs)
        program.set("uLight", (f.sun.dir * f.sun.distance - b.dir * b.distance).normalized())
        program.set("uPole", d.body.pole)
        program.set("uMeridian", b.primeMeridian)
        // The less of the Moon is lit, the fuller the Earth looks from there.
        program.set("uEarthshine", if (d.body == Body.MOON) BodyLighting.earthshine(1 - b.illuminated) else 0f)

        val map = maps.getValue(d.body)
        val sharp = detail.get(d.body, wanted = radius > 50 * f.density)
        paint.bind(0, map)
        paint.bind(1, rings)
        paint.bind(2, sharp?.texture ?: map)
        program.setInt("uTex", 0)
        program.setInt("uRings", 1)
        program.setInt("uTexHd", 2)
        program.set("uHdMix", sharp?.fade ?: 0f)
        paint.square.draw(Gl.TRIANGLE_STRIP)
    }

    /** The soft glow around a body, and the size of the square that has to hold it. */
    private fun setGlow(f: Frame, b: BodyState, radius: Double) {
        val body = b.body
        val glowDp = when (body) {
            Body.SUN -> 10.0
            Body.MOON -> 5.0 + 9 * b.illuminated
            Body.VENUS, Body.JUPITER -> 2.5
            else -> 1.2
        }
        val withRings = if (body == Body.SATURN) 2.4 else 1.0
        val reach = max(withRings, min(1 + glowDp * f.density * 8 / radius, 60.0))
        program.set("uRadius", radius.toFloat())
        program.set("uReach", reach.toFloat())

        val strength = when (body) {
            Body.SUN -> 1.6
            Body.MOON -> 0.35 + 0.55 * b.illuminated
            else -> 0.25
        } * (1 - 0.7 * f.day)
        // Small discs get relatively more glow, so a planet or a thin Moon stays easy to spot.
        val boost = if (body == Body.SUN) 1.0 else (8 * f.density / radius).coerceIn(0.08, 1.0)
        program.set("uGlow", (strength * boost).toFloat())
        val colour = when (body) {
            Body.SUN -> SUN_GLOW
            Body.MOON -> MOON_GLOW
            else -> PLANET_GLOW
        }
        program.set("uGlowColor", colour.r, colour.g, colour.b)
    }

    /** The Sun and Moon are drawn a little larger than life in wide views, so they're easy to find. */
    private fun shownRadius(f: Frame, body: Body, radius: Double): Double {
        val smallestDp = when (body) {
            Body.SUN -> 5.5
            Body.MOON -> 8.0
            else -> SMALLEST_DISC
        }
        return max(radius, smallestDp * f.density)
    }

    private companion object {
        /** Planets smaller than this (dp) are points of light. */
        const val SMALLEST_DISC = 2.2
        val SUN_GLOW = StarColour.of(StarPhysics.SUN_TEMPERATURE).let { Rgba(it[0], it[1], it[2]) }
        val MOON_GLOW = Rgba(0.75f, 0.82f, 0.95f)
        val PLANET_GLOW = Rgba(1f, 0.95f, 0.85f)
    }
}

// Which kind of body the shader is drawing (uKind).
private const val PLANET = 0
private const val MOON = 1
private const val SUN = 2
private const val SATURN = 3

private const val BODY_VS = GLSL_HEADER + """
layout(location = 0) in vec2 aCorner;   // -1..1
uniform vec2 uCentre;     // pixels, y up
uniform float uRadius;    // the body's radius, pixels
uniform float uReach;     // how far out the square goes, in body radii (room for the glow and rings)
uniform vec2 uViewport;
out vec2 vLocal;          // position in body radii, 0 at its centre
void main() {
    vLocal = aCorner * uReach;
    gl_Position = vec4((uCentre + vLocal * uRadius) / uViewport * 2.0 - 1.0, 0.0, 1.0);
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
uniform sampler2D uTex;     // surface map
uniform sampler2D uTexHd;   // the large map, once loaded
uniform float uHdMix;       // 0..1, fades the large map in
uniform sampler2D uRings;   // Saturn's rings, from the inner edge to the outer
uniform int uKind;
uniform float uGlow;      // glow strength around the disc
uniform vec3 uGlowColor;
uniform float uEarthshine;  // light from the Earth on the Moon's night side
uniform float uOpacity;
uniform float uReach;

const float PI = 3.14159265;
const float RING_IN = 1.11;    // edges of Saturn's rings, in its radii
const float RING_OUT = 2.33;

// The rings' colour and opacity at a distance from Saturn's centre, in its radii.
vec4 rings(float distance) {
    if (distance < RING_IN || distance > RING_OUT) return vec4(0.0);
    return texture(uRings, vec2((distance - RING_IN) / (RING_OUT - RING_IN), 0.5));
}

// The surface map at a point n on the unit ball (J2000).
vec3 surface(vec3 n) {
    float lon = atan(dot(n, cross(uPole, uMeridian)), dot(n, uMeridian));
    float lat = asin(clamp(dot(n, uPole), -1.0, 1.0));
    vec2 uv = vec2(0.5 + lon / (2.0 * PI), 0.5 - lat / PI);
    vec3 c = texture(uTex, uv).rgb;
    return uHdMix > 0.0 ? mix(c, texture(uTexHd, uv).rgb, uHdMix) : c;
}

// The Sun: gold, darker and redder towards the edge. mu: 1 in the middle of the disc, 0 at its edge.
vec3 sunDisc(float mu) {
    vec3 gold = mix(uGlowColor * vec3(1.0, 0.85, 0.7), mix(vec3(1.0, 0.95, 0.85), uGlowColor, 0.35), pow(mu, 0.5));
    return gold * (0.42 + 0.58 * pow(mu, 0.6)) * 1.15;
}

void main() {
    float r = length(vLocal);
    vec4 col = vec4(0.0);

    // Saturn's rings: where this pixel's line of sight crosses the ring plane.
    vec4 ringCol = vec4(0.0);
    float ringT = 0.0;                                // how far towards us that is, in radii
    float facing = dot(uToward, uPole);
    if (uKind == $SATURN && abs(facing) > 1e-4) {
        vec3 q = vLocal.x * uRight + vLocal.y * uUp;
        ringT = -dot(q, uPole) / facing;
        vec3 p = q + ringT * uToward;
        ringCol = rings(length(p));
        // Behind the planet as seen from the Sun, they're in its shadow.
        float along = dot(p, uLight);
        float shadow = (along < 0.0 && length(p - along * uLight) < 1.0) ? 0.15 : 1.0;
        ringCol.rgb *= (0.55 + 0.45 * abs(dot(uLight, uPole))) * shadow;
    }

    if (r < 1.0) {
        float mu = sqrt(1.0 - r * r);                 // 1 in the middle of the disc, 0 at its edge
        vec3 n = vLocal.x * uRight + vLocal.y * uUp + mu * uToward;   // the point of the ball we see
        float edge = clamp((1.0 - r) * 80.0, 0.0, 1.0);               // smooth rim
        if (uKind == $SUN) {
            col = vec4(sunDisc(mu), 1.0) * edge;
        } else {
            vec3 albedo = surface(n);
            float l = dot(n, uLight);
            bool moon = uKind == $MOON;
            vec3 c = albedo * bodyDiffuse(l, moon) * bodyLimb(mu, moon) * bodyGain(moon);
            vec3 earth = albedo * EARTHSHINE * uEarthshine * (1.0 - smoothstep(-0.05, 0.25, l));
            if (uKind == $SATURN) {
                // Shadow of the rings on the planet: does the line from here to the Sun cross them?
                float t = -dot(n, uPole) / dot(uLight, uPole);
                if (t > 0.0) c *= 1.0 - 0.7 * rings(length(n + t * uLight)).a;
            }
            // The night side lets the sky show through (it's only as bright as the sky behind it),
            // while the lit side covers the stars.
            float cover = clamp(dot(c, vec3(0.33)) * 5.0, 0.0, 1.0);
            col = vec4(bodyTone(c + earth), cover) * edge;
        }
        // The near half of the rings passes in front of the planet; the far half shows past its rim.
        if (ringT > mu) col = mix(col, vec4(ringCol.rgb, 1.0), ringCol.a);
        else if (ringCol.a > 0.0 && edge < 1.0) col = mix(vec4(ringCol.rgb * ringCol.a, ringCol.a), col, edge);
    } else {
        col = vec4(ringCol.rgb * ringCol.a, ringCol.a);
        // The glow around the disc: added light (alpha stays 0), gone before the square's edge.
        float glow = exp(-(r - 1.0) * 1.6) * 0.5 + exp(-(r - 1.0) * 0.25) * 0.15;
        col.rgb += uGlowColor * uGlow * glow * (1.0 - smoothstep(uReach * 0.55, uReach, r));
    }
    fragColor = vec4(applyMode(col.rgb), col.a) * uOpacity;
}
"""

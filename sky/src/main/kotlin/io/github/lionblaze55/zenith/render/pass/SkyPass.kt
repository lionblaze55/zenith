/*
 * The sky itself: its colour (night, moonlight, twilight, day) and the Milky Way. Covers the whole
 * screen, so it's drawn first and everything else goes on top.
 *
 * All of it is worked out per pixel in the shader below. atmosphere() has the colours of the sky at
 * night, in twilight and by day; milkyWay() has the photograph.
 */
package io.github.lionblaze55.zenith.render.pass

import io.github.lionblaze55.zenith.render.Frame
import io.github.lionblaze55.zenith.render.Gl
import io.github.lionblaze55.zenith.render.Program
import io.github.lionblaze55.zenith.render.Textures
import io.github.lionblaze55.zenith.render.smoothstep

internal class SkyPass(private val paint: Painter, textures: Textures) {
    private val program = Program(paint.gl, FULLSCREEN_VS, SKY_FS)
    private val milkyWay = textures.load("textures/milkyway.webp", repeatS = true, mipmaps = true)

    fun draw(f: Frame) {
        paint.blend(Blend.NONE)
        program.begin(f)
        program.projectScreen(f)
        program.set("uWorld", f.world)
        program.set("uSun", f.sunHorizon)
        program.set("uSunAlt", f.skySunAlt.toFloat())
        program.set("uMoon", f.moonHorizon)
        program.set("uMoonGlow", f.moonGlow.toFloat())
        program.set("uPollution", f.pollution)
        program.set("uMilkyWay", if (f.layers.milkyWay) f.look.milkyWay * f.keep.toFloat() else 0f)
        program.set("uExposure", ((0.85 + 0.35 * smoothstep(40.0, 120.0, f.fov)) * (0.04 + 0.96 * f.keep)).toFloat())
        program.set("uGround", if (f.layers.ground) f.look.groundOpacity else 0f)
        program.set("uDegPerPx", (f.fov / f.short).toFloat())
        paint.bind(0, milkyWay)
        program.setInt("uMwTex", 0)
        paint.fullscreen.draw(Gl.TRIANGLES)
    }
}

private const val SKY_FS = GLSL_HEADER + GLSL_SCREEN_TO_SKY + GLSL_NIGHT_VISION + """
in vec2 vNdc;
out vec4 fragColor;
uniform mat3 uWorld;
uniform vec3 uSun;          // horizon frame
uniform float uSunAlt;      // degrees
uniform vec3 uMoon;
uniform float uMoonGlow;    // 0..1: phase x altitude
uniform float uPollution;   // 0 (dark site) .. 1 (city)
uniform float uMilkyWay;    // 0..2
uniform float uExposure;    // brightens the sky when zoomed out a lot (more sky, more light)
uniform sampler2D uMwTex;
uniform float uGround;      // how solid the ground that will be drawn over this is, 0..1
uniform float uDegPerPx;    // degrees per screen pixel at the centre

// Small value noise for the Milky Way's fine detail: mwHash gives a random number 0..1 for a point,
// always the same one, and mwNoise blends the ones at the corners of a grid into smooth lumps.
float mwHash(vec3 p) { p = fract(p * 0.1031); p += dot(p, p.zyx + 31.32); return fract((p.x + p.y) * p.z); }
float mwNoise(vec3 p) {
    vec3 i = floor(p), f = fract(p);
    vec3 u = f * f * (3.0 - 2.0 * f);
    return mix(mix(mix(mwHash(i), mwHash(i + vec3(1, 0, 0)), u.x), mix(mwHash(i + vec3(0, 1, 0)), mwHash(i + vec3(1, 1, 0)), u.x), u.y),
               mix(mix(mwHash(i + vec3(0, 0, 1)), mwHash(i + vec3(1, 0, 1)), u.x),
                   mix(mwHash(i + vec3(0, 1, 1)), mwHash(i + vec3(1, 1, 1)), u.x), u.y), u.z);
}

/**
 * The Milky Way photograph at [uv] (direction [j], J2000), made to hold up when zoomed in: an
 * unsharp mask against a blurrier level of the same map, then, once the map is magnified,
 * fine dust and star-cloud texture and a grain of faint stars, all following the photograph's
 * own brightness so they only appear where the Milky Way is.
 */
vec3 milkyWay(vec2 uv, vec3 j) {
    float lod = log2(max(5.69 * uDegPerPx, 1e-5));      // map texels per screen pixel
    float l0 = max(lod, 0.0);
    vec3 base = textureLod(uMwTex, uv, l0).rgb;
    vec3 blur = textureLod(uMwTex, uv, l0 + 2.0).rgb;
    float mag = smoothstep(0.5, -2.5, lod);               // 0 while sharp, 1 when magnified ~6x
    vec3 mw = max(base + (base - blur) * (0.35 + 0.55 * mag), 0.0);
    // Features a few pixels across. Past about a degree across the screen they'd need finer
    // noise than floats can hold (and would just be blobs), so they fade out there.
    float fRaw = 57.3 / uDegPerPx / 7.0;
    mag *= 1.0 - smoothstep(6.0e3, 1.5e4, fRaw);
    // Most of the sky has no Milky Way to speak of: skip the costly part there.
    float lum = dot(base, vec3(0.3, 0.55, 0.15));
    mag *= smoothstep(0.015, 0.05, lum);
    if (mag > 0.0) {
        float f = fRaw;
        float n = mwNoise(j * f) * 0.55 + mwNoise(j * f * 0.31 + 7.0) * 0.45;
        float lanes = mwNoise(j * f * 0.09 + 3.0);
        mw *= mix(1.0, (0.55 + 0.9 * n) * (0.7 + 0.6 * lanes), mag * 0.7);
        // Faint unresolved stars, more where the Milky Way is brighter.
        // Each cell (about 5 pixels) may hold one star, drawn as a soft point about a pixel wide.
        vec3 q = j * f * 1.4;
        vec3 cell = floor(q);
        float h = mwHash(cell + 19.0);
        vec3 at = cell + 0.25 + 0.5 * vec3(mwHash(cell + 3.0), mwHash(cell + 5.0), mwHash(cell + 9.0));
        float d = length((q - at) - j * dot(q - at, j));      // distance across the sky, in cells
        float star = step(0.93 - 0.5 * lum, h) * exp(-d * d * 40.0) * (0.3 + mwHash(cell + 41.0));
        mw += vec3(0.9, 0.92, 1.0) * star * (0.15 + lum) * 1.6 * mag;
    }
    return mw;
}

// Colour of the air in direction h (horizon frame). Night, then moonlight and town light on top,
// then twilight and day as the Sun comes up.
vec3 atmosphere(vec3 h) {
    // Height above the horizon: 0 at it, 1 overhead. 1 - a to some power is then "low down".
    // Clamped, because rounding can take these just past 0 or 1 and pow() of a negative is undefined.
    float a = clamp(h.z, 0.0, 1.0);
    float day = smoothstep(-6.0, 6.0, uSunAlt);
    float dusk = smoothstep(-18.0, -3.0, uSunAlt) * (1.0 - day);
    float cosS = dot(h, uSun);

    // Night: deep blue that lifts towards the horizon (airglow and scattered starlight).
    vec3 col = mix(vec3(0.0028, 0.0052, 0.0135), vec3(0.010, 0.019, 0.042), pow(1.0 - a, 4.0));
    // Light pollution: a dome of orange-grey low down and a general lift.
    col += uPollution * (vec3(0.055, 0.042, 0.032) * pow(1.0 - a, 5.0) + vec3(0.010, 0.012, 0.018));
    // Moonlight turns the whole sky a soft blue, brightest around the Moon.
    if (uMoonGlow > 0.0) {
        float aroundMoon = max(dot(h, uMoon), 0.0);
        col += uMoonGlow * (vec3(0.012, 0.024, 0.055) * (0.7 + 0.3 * pow(1.0 - a, 2.0))
            + vec3(0.06, 0.07, 0.09) * pow(aroundMoon, 40.0) + vec3(0.02, 0.025, 0.04) * pow(aroundMoon, 6.0));
    }
    if (uSunAlt < -18.0) return col;   // real night: no twilight or daylight to work out

    // Twilight: orange and pink low on the Sun's side, blue overhead, fading as the Sun sinks.
    vec2 sunWay = normalize(uSun.xy + vec2(1e-5, 0.0));   // compass directions
    vec2 thisWay = h.xy / max(length(h.xy), 1e-5);
    float toward = clamp(0.5 + 0.5 * dot(thisWay, sunWay), 0.0, 1.0);   // 1 on the Sun's side, 0 opposite
    float low = pow(1.0 - a, 4.0);
    float deep = smoothstep(-18.0, -6.0, uSunAlt);        // how far into twilight we still are
    vec3 glowCol = mix(vec3(0.95, 0.38, 0.14), vec3(1.0, 0.62, 0.30), smoothstep(-6.0, 0.0, uSunAlt));
    vec3 twi = mix(vec3(0.020, 0.040, 0.110), vec3(0.06, 0.11, 0.26), low) * (0.25 + 0.75 * deep);
    twi += glowCol * low * pow(toward, 2.5) * (0.12 + 0.55 * deep) * deep;
    twi += vec3(0.35, 0.18, 0.30) * low * low * pow(toward, 6.0) * 0.15 * deep;   // a touch of pink
    col = mix(col, max(col, twi), dusk);
    if (day <= 0.0) return col;

    // Day: Rayleigh blue, paler at the horizon, with the Sun's aureole.
    vec3 dayc = mix(vec3(0.085, 0.27, 0.66), vec3(0.58, 0.74, 0.92), pow(1.0 - a, 3.0));
    dayc += vec3(1.0, 0.94, 0.84) * (0.25 * pow(max(cosS, 0.0), 6.0) + 0.5 * pow(max(cosS, 0.0), 120.0));
    dayc = mix(dayc, dayc * vec3(1.15, 0.85, 0.70), (1.0 - smoothstep(0.0, 10.0, uSunAlt)) * low * pow(toward, 2.0));
    return mix(col, dayc, day);
}

void main() {
    vec3 h = horizonDir(vNdc);
    // Behind solid ground: nothing to see.
    if (h.z < -0.06 && uGround > 0.9) { fragColor = vec4(0.0, 0.0, 0.0, 1.0); return; }
    vec3 col = atmosphere(h);
    // Below the horizon there's only ground; keep it dark so a see-through ground stays dark.
    col *= mix(0.12, 1.0, smoothstep(-0.10, 0.0, h.z));

    // The Milky Way photograph (equatorial J2000; RA 90 deg at the left edge, increasing leftwards).
    float darkness = 1.0 - smoothstep(-16.0, -8.0, uSunAlt);
    if (darkness > 0.0 && uMilkyWay > 0.0 && h.z > -0.02) {   // haze hides it at the horizon
        vec3 j = transpose(uWorld) * h;
        float ra = degrees(atan(j.y, j.x));
        float dec = degrees(asin(clamp(j.z, -1.0, 1.0)));
        vec2 uv = vec2(fract((90.0 - ra) / 360.0), (90.0 - dec) / 180.0);
        vec3 mw = milkyWay(uv, j);
        // Lift the faint glow and deepen the dust lanes a little.
        mw = pow(mw, vec3(1.2)) * 1.6;
        float ext = smoothstep(-0.02, 0.35, h.z);              // swallowed by haze near the horizon
        float wash = 1.0 - 0.75 * uPollution - 0.6 * uMoonGlow;   // light pollution and moonlight hide it
        col += mw * uMilkyWay * darkness * ext * max(wash, 0.05) * uExposure;
    }
    col = applyMode(col);
    col += dither(gl_FragCoord.xy) / 255.0;
    fragColor = vec4(col, 1.0);
}
"""

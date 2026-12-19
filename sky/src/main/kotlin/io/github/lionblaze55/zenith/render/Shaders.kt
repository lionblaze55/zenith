/*
 * The GLSL shaders that draw the sky, in drawing order. All share COMMON, which places a
 * direction on the screen:
 *
 *   J2000 direction --uWorld--> horizon (east, north, up) --refraction--> --uView--> camera
 *   --stereographic projection--> screen
 *
 * The stereographic projection is what planetarium software uses for wide views: shapes stay
 * true (constellations don't stretch at the edges) and it handles fields of view up to ~180°.
 * Matrices are uploaded column-major, as GLSL expects.
 */
package io.github.lionblaze55.zenith.render

object Shaders {

    private const val HEADER = """#version 300 es
precision highp float;
"""

    /** Projection helpers shared by every vertex shader. */
    private const val COMMON = """
uniform mat3 uWorld;      // J2000 -> horizon
uniform mat3 uView;       // horizon -> camera (camera looks down -z, y up)
uniform float uScale;     // stereographic scale: 1 / (2 tan(fov/4))
uniform vec2 uAspect;     // shorter side / width, shorter side / height
uniform vec2 uViewport;   // pixels
uniform float uRefraction;

// Lifts a horizon-frame direction by atmospheric refraction (Saemundsson), about 0.5 deg at the horizon.
vec3 refractEnu(vec3 h) {
    if (uRefraction < 0.5) return h;
    float alt = degrees(asin(clamp(h.z, -1.0, 1.0)));
    float a = max(alt, -1.0);
    float r = 1.02 / tan(radians(a + 10.3 / (a + 5.11))) / 60.0 * smoothstep(-4.0, -1.0, alt);
    float na = radians(min(alt + r, 90.0));
    float horiz = length(h.xy);
    vec2 d = horiz > 1e-6 ? h.xy / horiz : vec2(0.0, 1.0);
    return vec3(d * cos(na), sin(na));
}

vec3 toCamera(vec3 j2000) { return uView * refractEnu(uWorld * j2000); }

// Clip position for a camera-space unit vector. Directions far behind are pushed out of view.
vec4 projectCam(vec3 c) {
    float f = -c.z;
    if (f < -0.55) return vec4(0.0, 0.0, 2.0, 1.0);
    vec2 p = c.xy * (2.0 / (1.0 + f));
    return vec4(p * uScale * uAspect, 0.0, 1.0);
}

vec2 clipToPixels(vec4 clip) { return (clip.xy * 0.5 + 0.5) * uViewport; }
vec4 pixelsToClip(vec2 px) { return vec4(px / uViewport * 2.0 - 1.0, 0.0, 1.0); }
"""

    /** Night vision: everything becomes red, keeping its brightness. */
    private const val MODE = """
uniform float uNight;
vec3 applyMode(vec3 c) {
    if (uNight < 0.5) return c;
    float l = dot(c, vec3(0.30, 0.55, 0.15));
    return vec3(l * 1.15, l * 0.06, l * 0.03);
}
"""

    /** Turns a screen position back into a direction (for the full-screen passes). */
    private const val INVERSE = """
uniform mat3 uView;
uniform float uScale;
uniform vec2 uAspect;
vec3 cameraDir(vec2 ndc) {
    vec2 p = ndc / (uScale * uAspect);
    float r = length(p);
    float th = 2.0 * atan(r * 0.5);
    vec2 d = r > 1e-7 ? p / r : vec2(0.0);
    return vec3(d * sin(th), -cos(th));
}
vec3 horizonDir(vec2 ndc) { return transpose(uView) * cameraDir(ndc); }

// Cheap per-pixel noise to break up banding in the dark gradients.
float dither(vec2 p) { return fract(52.9829189 * fract(dot(p, vec2(0.06711056, 0.00583715)))) - 0.5; }
"""

    const val FULLSCREEN_VS = HEADER + """
layout(location = 0) in vec2 aPos;
out vec2 vNdc;
void main() { vNdc = aPos; gl_Position = vec4(aPos, 0.0, 1.0); }
"""

    /** Sky colour (night, moonlight, twilight, day) and the Milky Way. */
    const val SKY_FS = HEADER + INVERSE + MODE + """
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
uniform float uDegPerPx;    // degrees per screen pixel at the centre

// Small value noise for the Milky Way's fine detail.
float mwHash(vec3 p) { p = fract(p * 0.1031); p += dot(p, p.zyx + 31.32); return fract((p.x + p.y) * p.z); }
float mwNoise(vec3 p) {
    vec3 i = floor(p), f = fract(p);
    vec3 u = f * f * (3.0 - 2.0 * f);
    return mix(mix(mix(mwHash(i), mwHash(i + vec3(1, 0, 0)), u.x), mix(mwHash(i + vec3(0, 1, 0)), mwHash(i + vec3(1, 1, 0)), u.x), u.y),
               mix(mix(mwHash(i + vec3(0, 0, 1)), mwHash(i + vec3(1, 0, 1)), u.x), mix(mwHash(i + vec3(0, 1, 1)), mwHash(i + vec3(1, 1, 1)), u.x), u.y), u.z);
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
    if (mag > 0.0) {
        // Features a few pixels across, but not so fine that float precision breaks up.
        float f = min(57.3 / uDegPerPx / 7.0, 2.0e4);
        float n = mwNoise(j * f) * 0.55 + mwNoise(j * f * 0.31 + 7.0) * 0.45;
        float lanes = mwNoise(j * f * 0.09 + 3.0);
        mw *= mix(1.0, (0.55 + 0.9 * n) * (0.7 + 0.6 * lanes), mag * 0.7);
        // Faint unresolved stars, more where the Milky Way is brighter.
        // Each cell (about 5 pixels) may hold one star, drawn as a soft point about a pixel wide.
        vec3 q = j * f * 1.4;
        vec3 cell = floor(q);
        float h = mwHash(cell + 19.0);
        float lum = dot(base, vec3(0.3, 0.55, 0.15));
        vec3 at = cell + 0.25 + 0.5 * vec3(mwHash(cell + 3.0), mwHash(cell + 5.0), mwHash(cell + 9.0));
        float d = length((q - at) - j * dot(q - at, j));      // distance across the sky, in cells
        float star = step(0.93 - 0.5 * lum, h) * exp(-d * d * 40.0) * (0.3 + mwHash(cell + 41.0));
        mw += vec3(0.9, 0.92, 1.0) * star * (0.15 + lum) * 1.6 * mag;
    }
    return mw;
}

vec3 atmosphere(vec3 h) {
    float a = max(h.z, 0.0);
    float day = smoothstep(-6.0, 6.0, uSunAlt);
    float dusk = smoothstep(-18.0, -3.0, uSunAlt) * (1.0 - day);
    float cosS = dot(h, uSun);

    // Night: deep blue that lifts towards the horizon (airglow and scattered starlight).
    vec3 col = mix(vec3(0.0028, 0.0052, 0.0135), vec3(0.010, 0.019, 0.042), pow(1.0 - a, 4.0));
    // Light pollution: a dome of orange-grey low down and a general lift.
    col += uPollution * (vec3(0.055, 0.042, 0.032) * pow(1.0 - a, 5.0) + vec3(0.010, 0.012, 0.018));
    // Moonlight turns the whole sky a soft blue, brightest around the Moon.
    float aroundMoon = max(dot(h, uMoon), 0.0);
    col += uMoonGlow * (vec3(0.012, 0.024, 0.055) * (0.7 + 0.3 * pow(1.0 - a, 2.0))
        + vec3(0.06, 0.07, 0.09) * pow(aroundMoon, 40.0) + vec3(0.02, 0.025, 0.04) * pow(aroundMoon, 6.0));

    // Twilight: orange and pink low on the Sun's side, blue overhead, fading as the Sun sinks.
    vec2 hs = normalize(uSun.xy + vec2(1e-5, 0.0));
    vec2 hh = h.xy / max(length(h.xy), 1e-5);
    float toward = 0.5 + 0.5 * dot(hh, hs);
    float low = pow(1.0 - a, 4.0);
    float deep = smoothstep(-18.0, -6.0, uSunAlt);        // how far into twilight we still are
    vec3 glowCol = mix(vec3(0.95, 0.38, 0.14), vec3(1.0, 0.62, 0.30), smoothstep(-6.0, 0.0, uSunAlt));
    vec3 twi = mix(vec3(0.020, 0.040, 0.110), vec3(0.06, 0.11, 0.26), low) * (0.25 + 0.75 * deep);
    twi += glowCol * low * pow(toward, 2.5) * (0.12 + 0.55 * deep) * deep;
    twi += vec3(0.35, 0.18, 0.30) * low * low * pow(toward, 6.0) * 0.15 * deep;   // a touch of pink
    col = mix(col, max(col, twi), dusk);

    // Day: Rayleigh blue, paler at the horizon, with the Sun's aureole.
    vec3 dayc = mix(vec3(0.085, 0.27, 0.66), vec3(0.58, 0.74, 0.92), pow(1.0 - a, 3.0));
    dayc += vec3(1.0, 0.94, 0.84) * (0.25 * pow(max(cosS, 0.0), 6.0) + 0.5 * pow(max(cosS, 0.0), 120.0));
    dayc = mix(dayc, dayc * vec3(1.15, 0.85, 0.70), (1.0 - smoothstep(0.0, 10.0, uSunAlt)) * low * pow(toward, 2.0));
    return mix(col, dayc, day);
}

void main() {
    vec3 h = horizonDir(vNdc);
    vec3 col = atmosphere(h);
    // Below the horizon there's only ground; keep it dark so a see-through ground stays dark.
    col *= mix(0.12, 1.0, smoothstep(-0.10, 0.0, h.z));

    // The Milky Way photograph (equatorial J2000; RA 90 deg at the left edge, increasing leftwards).
    float darkness = 1.0 - smoothstep(-16.0, -8.0, uSunAlt);
    if (darkness > 0.0 && uMilkyWay > 0.0) {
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

    /** Stars and point-like planets: a sharp core and a soft halo, sized and dimmed by magnitude. */
    const val STAR_VS = HEADER + COMMON + """
layout(location = 0) in vec3 aPos;
layout(location = 1) in float aMag;
layout(location = 2) in vec3 aColor;
uniform float uLimit;       // faintest magnitude shown
uniform float uDensity;     // screen density (1 = 160 dpi)
uniform float uBright;      // user brightness, around 1
uniform float uExtinction;  // dim towards the horizon (0/1)
uniform float uTwinkle;
uniform float uTime;
uniform float uMaxPoint;    // the GPU's largest point sprite, pixels
uniform float uSpikes;
out vec3 vColor;
out float vCore;
out float vHaloR;
out float vHalo;
out float vRadius;
out float vSpike;
void main() {
    vec3 h = refractEnu(uWorld * aPos);
    gl_Position = projectCam(uView * h);
    float m = aMag;
    float s = max(h.z, 0.0);
    float airmass = 1.0 / (s + 0.025 * exp(-11.0 * s));
    m += uExtinction * 0.2 * (min(airmass, 38.0) - 1.0);
    float d = uLimit - m;
    if (d <= 0.0 || gl_Position.z > 1.0) {
        gl_Position = vec4(2.0, 2.0, 2.0, 1.0);
        gl_PointSize = 0.0;
        return;
    }
    if (uTwinkle > 0.0) {
        float seed = float(gl_VertexID) * 12.9898;
        float tw = sin(uTime * (5.0 + fract(seed) * 6.0) + seed) * sin(uTime * 2.3 + seed * 1.7);
        d += uTwinkle * tw * 0.35 * (1.0 - s) ;
    }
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
    if (vRadius > cap) { float k = cap / vRadius; vHaloR *= k; vRadius = cap; }
    gl_PointSize = vRadius * 2.0;
}
"""

    const val STAR_FS = HEADER + MODE + """
in vec3 vColor;
in float vCore;
in float vHaloR;
in float vHalo;
in float vRadius;
in float vSpike;
out vec4 fragColor;
void main() {
    vec2 p = (gl_PointCoord - 0.5) * 2.0 * vRadius;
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
        spikes = (exp(-abs(q.x) / w) * exp(-abs(q.y) / (vHaloR * 1.1)) + exp(-abs(q.y) / w) * exp(-abs(q.x) / (vHaloR * 1.1))) * vSpike;
    }
    vec3 c = vColor * (core + glow + halo + spikes) + vec3(core * core * 0.35) * length(vColor);   // white-hot centre
    fragColor = vec4(applyMode(c), 1.0);
}
"""

    /** Anti-aliased lines of any width: each segment is a quad expanded on screen. */
    const val LINE_VS = HEADER + COMMON + """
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

    const val LINE_FS = HEADER + MODE + """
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

    /** Constellation drawings, from a one-channel atlas page. */
    const val ART_VS = HEADER + COMMON + """
layout(location = 0) in vec3 aPos;
layout(location = 1) in vec2 aUv;
out vec2 vUv;
void main() { vUv = aUv; gl_Position = projectCam(toCamera(aPos)); }
"""

    const val ART_FS = HEADER + MODE + """
in vec2 vUv;
uniform sampler2D uTex;
uniform vec4 uColor;
out vec4 fragColor;
void main() {
    float v = texture(uTex, vUv).r;
    float a = uColor.a * v;
    fragColor = vec4(applyMode(uColor.rgb) * a, a);
}
"""

    /** Symbols: deep-sky markers, the selection ring and the arrow that points to it. */
    const val MARKER_VS = HEADER + COMMON + """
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

    const val MARKER_FS = HEADER + MODE + """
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
    } else if (t == 11) {    // to-scale reference: a faint disc with a crisp edge
        a = max(ring(d, 0.86, 1.4), (1.0 - smoothstep(0.86 - px, 0.86, d)) * 0.22);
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

    /**
     * Sun, Moon and planets as lit spheres with their real surface maps, the Moon's phase,
     * Saturn's rings (with the planet's shadow on them) and a soft glow.
     */
    const val BODY_VS = HEADER + """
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

    const val BODY_FS = HEADER + MODE + BodyLighting.GLSL + """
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

    /** Text labels from the atlas. Positions arrive in pixels, already placed and decluttered. */
    const val LABEL_VS = HEADER + """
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

    const val LABEL_FS = HEADER + MODE + """
in vec2 vUv;
in vec4 vColor;
uniform sampler2D uTex;
out vec4 fragColor;
void main() {
    float a = texture(uTex, vUv).r * vColor.a;
    fragColor = vec4(applyMode(vColor.rgb) * a, a);
}
"""

    /** The ground: a gentle, slightly uneven horizon, see-through to taste. */
    const val GROUND_FS = HEADER + INVERSE + MODE + """
in vec2 vNdc;
out vec4 fragColor;
uniform float uSunAlt;
uniform float uMoonGlow;
uniform float uOpacity;
uniform vec3 uSun;

// Height of the skyline in degrees at an azimuth: low hills with a soft tree line.
float skyline(float az) {
    float h = 0.9 + 0.55 * sin(az * 2.0 + 1.3) + 0.35 * sin(az * 5.0 + 0.4) + 0.22 * sin(az * 11.0 + 2.1)
        + 0.10 * sin(az * 23.0 + 0.7) + 0.06 * sin(az * 57.0 + 1.9) + 0.035 * sin(az * 131.0);
    return max(h, 0.15);
}

void main() {
    vec3 h = horizonDir(vNdc);
    float alt = degrees(asin(clamp(h.z, -1.0, 1.0)));
    float az = atan(h.x, h.y);
    float top = skyline(az);
    float px = fwidth(alt);
    float inside = 1.0 - smoothstep(top - px, top + px, alt);
    if (inside <= 0.0) discard;
    float day = smoothstep(-8.0, 8.0, uSunAlt);
    vec3 night = vec3(0.0045, 0.0060, 0.0095) + uMoonGlow * vec3(0.008, 0.011, 0.018);
    vec3 dayc = vec3(0.10, 0.115, 0.105);
    vec3 col = mix(night, dayc, day);
    // Darker further down, a faint rim of light along the skyline.
    col *= 0.55 + 0.45 * smoothstep(-35.0, 0.0, alt);
    float rim = exp(-(top - alt) / max(px * 3.0, 0.02));
    vec2 hs = normalize(uSun.xy + vec2(1e-5, 0.0));
    float toward = max(dot(normalize(h.xy + vec2(1e-6)), hs), 0.0);
    col += rim * (vec3(0.05, 0.07, 0.12) * (1.0 - day) + vec3(0.25, 0.18, 0.10) * smoothstep(-12.0, 2.0, uSunAlt) * (1.0 - day) * toward);
    col += dither(gl_FragCoord.xy) / 255.0;
    float a = inside * mix(uOpacity, 1.0, rim * 0.6);
    fragColor = vec4(applyMode(col) * a, a);
}
"""

    /**
     * A star seen up close, drawn when you zoom deep into one: a sphere in a screen-space quad,
     * its surface generated from what the catalog says about it (see StarPhysics): convection
     * cells sized by the kind of star, starspots on cool stars, limb darkening and reddening, a
     * corona and prominences. Colours come from StarColour, the same scale as its dot.
     */
    const val STAR_DISC_VS = HEADER + """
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

    const val STAR_DISC_FS = HEADER + MODE + """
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
    float n001 = hash13(i + vec3(0, 0, 1)), n101 = hash13(i + vec3(1, 0, 1)), n011 = hash13(i + vec3(0, 1, 1)), n111 = hash13(i + vec3(1, 1, 1));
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

    /**
     * Streaks of starlight while diving in on an object: thin quads in pixels, bright at the
     * star's end and fading towards the centre of the screen.
     */
    const val STREAK_VS = HEADER + """
layout(location = 0) in vec2 aPos;      // pixels, y up
layout(location = 1) in vec4 aColor;    // premultiplied
uniform vec2 uViewport;
out vec4 vColor;
void main() {
    vColor = aColor;
    gl_Position = vec4(aPos / uViewport * 2.0 - 1.0, 0.0, 1.0);
}
"""

    const val STREAK_FS = HEADER + MODE + """
in vec4 vColor;
out vec4 fragColor;
void main() { fragColor = vec4(applyMode(vColor.rgb), 0.0); }
"""
}

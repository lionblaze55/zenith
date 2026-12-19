/*
 * The close-up view's shader: a single full-screen pass that ray-traces one sphere.
 *
 * For a star, the surface is generated: convection cells (granulation) whose size depends on
 * the kind of star, starspots and bright faculae on cooler stars, limb darkening and limb
 * reddening, prominences at the edge, and a corona with streamers. Its colour is the
 * black-body colour of its temperature. For a planet or the Moon, the real surface map is lit by
 * the Sun, with an atmosphere glow at the edge, fine procedural detail where the map runs out of
 * pixels, and Saturn's rings.
 *
 * Behind it is the Milky Way photograph and a generated field of faint stars. All noise is
 * written here (hashes, value noise and cellular noise), not borrowed.
 */
package io.github.lionblaze55.zenith.closeup

object CloseUpShaders {
    const val VS = """#version 300 es
layout(location = 0) in vec2 aPos;
out vec2 vNdc;
void main() { vNdc = aPos; gl_Position = vec4(aPos, 0.0, 1.0); }
"""

    const val FS = """#version 300 es
precision highp float;
""" + io.github.lionblaze55.zenith.render.BodyLighting.GLSL + """
in vec2 vNdc;
out vec4 fragColor;

uniform vec3 uCam;          // camera position, in radii of the body (J2000 frame, body at the origin)
uniform vec3 uRight;
uniform vec3 uUp;
uniform vec3 uForward;
uniform vec2 uTan;          // tan(fov/2) * aspect, tan(fov/2)
uniform float uTime;        // seconds
uniform int uKind;          // 0 star, 1 planet, 2 Moon, 3 Saturn
uniform vec3 uPole;
uniform vec3 uMeridian;
uniform float uSpin;        // radians the body has turned
uniform vec3 uLight;        // towards the Sun (planets)
uniform vec3 uEarth;        // towards the Earth
uniform float uEarthshine;  // strength of sunlight reflected off the Earth (the Moon's night side)
uniform sampler2D uTex;     // planet map
uniform sampler2D uRings;
uniform sampler2D uMilkyWay;
uniform float uDetail;      // how much procedural detail to add to a planet map (low-res maps get more)
uniform vec3 uAtmosphere;   // colour of the planet's limb glow (0 for none)
uniform float uNight;       // night vision

// Star parameters
uniform vec3 uStarColor;    // black-body colour of the temperature, max channel 1
uniform vec3 uLimbColor;    // colour of a cooler layer, for limb reddening
uniform float uCellScale;   // granulation cell frequency: about 70 for the Sun, 8 for a supergiant
uniform float uSpots;       // 0..1 starspot coverage
uniform float uLimbDark;    // limb darkening coefficient
uniform float uCorona;      // corona strength
uniform float uSeed;
uniform float uHot;         // 0..1: hot stars are smoother and bluer-glowing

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

// ---- Background ---------------------------------------------------------------------------

vec3 background(vec3 dir) {
    float ra = degrees(atan(dir.y, dir.x));
    float dec = degrees(asin(clamp(dir.z, -1.0, 1.0)));
    vec3 col = pow(texture(uMilkyWay, vec2(fract((90.0 - ra) / 360.0), (90.0 - dec) / 180.0)).rgb, vec3(1.2)) * 1.4;
    // Faint stars: one candidate per small cell on the sky, kept where the hash says so.
    for (int k = 0; k < 2; k++) {
        float scale = k == 0 ? 180.0 : 420.0;
        vec3 p = dir * scale;
        vec3 c = floor(p);
        vec3 h = hash33(c + float(k) * 17.0);
        if (h.x > (k == 0 ? 0.93 : 0.975)) {
            vec3 star = c + 0.2 + 0.6 * h;
            float d = length(p - star);
            float b = exp(-d * d * (k == 0 ? 90.0 : 160.0)) * (0.35 + 1.4 * h.y * h.y);
            vec3 tint = mix(vec3(1.0, 0.82, 0.62), vec3(0.75, 0.85, 1.0), h.z);
            col += tint * b;
        }
    }
    return col;
}

// ---- Star ---------------------------------------------------------------------------------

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

    // Starspots: dark umbra in a lighter penumbra, with bright faculae around them, near the limb.
    float spotField = fbm(q * 2.6 + vec3(uSeed), 5);
    float spot = smoothstep(0.62 - 0.22 * uSpots, 0.70 - 0.22 * uSpots, spotField) * uSpots;
    float umbra = smoothstep(0.69 - 0.22 * uSpots, 0.74 - 0.22 * uSpots, spotField) * uSpots;
    float faculae = smoothstep(0.52 - 0.2 * uSpots, 0.62 - 0.2 * uSpots, spotField) * (1.0 - spot) * pow(1.0 - mu, 1.5) * uSpots;

    // Limb darkening and limb reddening: we see cooler, higher layers towards the edge.
    float limb = 1.0 - uLimbDark * (1.0 - pow(mu, 0.9)) - 0.12 * (1.0 - mu) * (1.0 - mu);
    vec3 col = mix(uLimbColor, uStarColor, pow(mu, 0.45));
    float b = limb * gran * (1.0 - 0.55 * spot - 0.35 * umbra) * (1.0 + 0.6 * faculae);
    return col * b * 2.0;
}

// Light around the star: a corona with streamers, and prominences at the limb.
vec3 starGlow(vec3 rayDir, vec3 closest, float r) {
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

// ---- Planets ------------------------------------------------------------------------------

vec3 planetAlbedo(vec3 n) {
    vec3 q = n;
    float lon = atan(dot(q, cross(uPole, uMeridian)), dot(q, uMeridian)) - uSpin;
    float lat = asin(clamp(dot(q, uPole), -1.0, 1.0));
    vec2 uv = vec2(fract(0.5 + lon / (2.0 * PI)), 0.5 - lat / PI);
    vec3 a = texture(uTex, uv).rgb;
    if (uDetail > 0.0) {
        // Fine detail where the map has none: small bumps that follow the map's own brightness.
        vec3 sp = vec3(cos(lat) * cos(lon), cos(lat) * sin(lon), sin(lat));
        float d = fbm(sp * 90.0, 5) - 0.5;
        a *= 1.0 + uDetail * d * 0.6;
    }
    return a;
}

vec4 ringsAt(vec3 p) {
    float rr = length(p);
    if (rr < 1.11 || rr > 2.33) return vec4(0.0);
    vec4 t = texture(uRings, vec2((rr - 1.11) / (2.33 - 1.11), 0.5));
    float along = dot(p, uLight);
    float shadow = (along < 0.0 && length(p - along * uLight) < 1.0) ? 0.12 : 1.0;
    float lit = 0.45 + 0.55 * abs(dot(uLight, uPole));
    return vec4(t.rgb * lit * shadow, t.a);
}

// Stars: keep the hue and compress only the brightness, so a star stays richly coloured and
// only its very brightest parts run towards white.
vec3 glowTone(vec3 c) {
    c = max(c, 0.0);
    float m = max(c.r, max(c.g, c.b));
    if (m <= 1e-5) return c;
    vec3 hue = c / m;
    float v = 1.0 - exp(-m * 1.5);
    return hue * v + (1.0 - hue) * pow(v, 8.0) * 0.3;
}


void main() {
    vec3 dir = normalize(uForward + vNdc.x * uTan.x * uRight + vNdc.y * uTan.y * uUp);
    vec3 col = background(dir);
    vec3 o = uCam;
    float b = dot(o, dir);
    float c = dot(o, o) - 1.0;
    float disc = b * b - c;
    float tClosest = -b;
    vec3 closest = o + dir * max(tClosest, 0.0);
    float rClosest = length(closest);

    float tHit = -1.0;
    if (disc > 0.0) tHit = -b - sqrt(disc);

    // Saturn's rings: where the ray crosses the ring plane.
    vec4 ring = vec4(0.0);
    float tRing = -1.0;
    if (uKind == 3) {
        float dn = dot(dir, uPole);
        if (abs(dn) > 1e-5) {
            tRing = -dot(o, uPole) / dn;
            if (tRing > 0.0) ring = ringsAt(o + dir * tRing);
        }
    }

    if (uKind == 0) {
        if (tHit > 0.0) {
            vec3 n = normalize(o + dir * tHit);
            float mu = clamp(dot(n, -dir), 0.0, 1.0);
            col = starSurface(n, mu);
            // A soft edge, a pixel or so wide.
            float edge = smoothstep(0.0, 0.02, mu);
            col = mix(col + starGlow(dir, closest, 1.0), col, edge);
        } else if (tClosest > 0.0) {
            col += starGlow(dir, closest, rClosest);
        }
    } else {
        if (tClosest > 0.0 && tHit <= 0.0 && length(uAtmosphere) > 0.0) {
            // Atmosphere glow just outside the limb, on the lit side.
            float h = rClosest - 1.0;
            float lit = smoothstep(-0.3, 0.4, dot(normalize(closest), uLight));
            col += uAtmosphere * exp(-h * 40.0) * lit;
        }
        if (uKind == 3 && ring.a > 0.0 && (tHit <= 0.0 || tRing < tHit)) {
            // Rings in front of the background (and in front of the planet if nearer).
            col = mix(col, ring.rgb, ring.a);
        }
        if (tHit > 0.0) {
            vec3 n = normalize(o + dir * tHit);
            vec3 albedo = planetAlbedo(n);
            float l = dot(n, uLight);
            // Lit exactly as the sky draws it (BodyLighting), so it looks the same up close.
            bool moon = uKind == 2;
            float muView = clamp(dot(n, -dir), 0.0, 1.0);
            vec3 lit = albedo * bodyDiffuse(l, moon) * bodyLimb(muView, moon) * bodyGain(moon);
            lit += albedo * EARTHSHINE * uEarthshine * max(dot(n, uEarth), 0.0) * (1.0 - smoothstep(-0.05, 0.25, l));
            // Shadow of Saturn's rings on the planet.
            if (uKind == 3) {
                float dl = dot(uLight, uPole);
                if (abs(dl) > 1e-4) {
                    float t = -dot(n, uPole) / dl;
                    if (t > 0.0) lit *= 1.0 - 0.75 * ringsAt(n + t * uLight).a;
                }
            }
            // Atmospheric rim on the lit limb.
            float mu = clamp(dot(n, -dir), 0.0, 1.0);
            lit += uAtmosphere * pow(1.0 - mu, 3.0) * smoothstep(-0.2, 0.3, l) * 0.8;
            float edge = smoothstep(0.0, 0.015, mu);
            col = mix(col, lit, edge);
            if (uKind == 3 && ring.a > 0.0 && tRing > 0.0 && tRing < tHit) col = mix(col, ring.rgb, ring.a);
        }
    }

    // Stars are drawn like a photograph (saturating to white where brightest); planets gently.
    col = uKind == 0 ? glowTone(col) : bodyTone(col);
    if (uNight > 0.5) { float l = dot(col, vec3(0.30, 0.55, 0.15)); col = vec3(l * 1.15, l * 0.06, l * 0.03); }
    fragColor = vec4(col, 1.0);
}
"""
}

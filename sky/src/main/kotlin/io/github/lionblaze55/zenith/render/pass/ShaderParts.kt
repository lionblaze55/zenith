/*
 * Pieces of GLSL that several shaders share. A shader is put together from these and its own
 * code, which lives at the bottom of the file of the pass that uses it.
 *
 * Every direction reaches the screen the same way:
 *
 *   J2000 direction --uWorld--> horizon (east, north, up) --refraction--> --uView--> camera
 *   --stereographic projection--> screen
 *
 * The stereographic projection is what planetarium software uses for wide views: shapes stay
 * true (constellations don't stretch at the edges) and it handles fields of view up to ~180°.
 * Projector.kt does the same sums on the CPU, and explains them; change one and you must change the
 * other.
 *
 * Names in the shaders: u... is a uniform (set from Kotlin, the same for the whole draw call), a...
 * an attribute (one per vertex, from the Mesh) and v... a value the vertex shader hands on to the
 * fragment shader. Only plain ASCII in shader comments; some phones' compilers choke on the rest.
 */
package io.github.lionblaze55.zenith.render.pass

/** Every shader starts with this. (The version has to be the very first line.) */
internal const val GLSL_HEADER = """#version 300 es
precision highp float;
"""

/** For vertex shaders that place things on the sky. Set its uniforms with [projectSky]. */
internal const val GLSL_PROJECTION = """
uniform mat3 uWorld;      // J2000 -> horizon
uniform mat3 uView;       // horizon -> camera (camera looks down -z, y up)
uniform float uScale;     // stereographic scale: 1 / (2 tan(fov/4))
uniform vec2 uAspect;     // shorter side / width, shorter side / height
uniform vec2 uViewport;   // pixels
uniform float uRefraction;

// Lifts a horizon-frame direction by atmospheric refraction (Saemundsson), about 0.5 deg at the horizon.
// The same as Frames.refract.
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

// J2000 direction to camera space: x right, y up, -z ahead.
vec3 toCamera(vec3 j2000) { return uView * refractEnu(uWorld * j2000); }

// Clip position (what gl_Position wants: -1..1 across the screen) for a camera-space unit vector.
// Directions far behind get z = 2, which is out of view; check for z > 1 to skip them.
vec4 projectCam(vec3 c) {
    float ahead = -c.z;
    if (ahead < -0.55) return vec4(0.0, 0.0, 2.0, 1.0);
    vec2 p = c.xy * (2.0 / (1.0 + ahead));
    return vec4(p * uScale * uAspect, 0.0, 1.0);
}

// Between clip positions and pixels (y up), for things with a size in pixels.
vec2 clipToPixels(vec4 clip) { return (clip.xy * 0.5 + 0.5) * uViewport; }
vec4 pixelsToClip(vec2 px) { return vec4(px / uViewport * 2.0 - 1.0, 0.0, 1.0); }
"""

/** Night vision: everything becomes red, keeping its brightness. End fragment shaders with applyMode(). */
internal const val GLSL_NIGHT_VISION = """
uniform float uNight;
vec3 applyMode(vec3 c) {
    if (uNight < 0.5) return c;
    float l = dot(c, vec3(0.30, 0.55, 0.15));
    return vec3(l * 1.15, l * 0.06, l * 0.03);
}
"""

/** Turns a screen position back into a direction, for full-screen passes. Set its uniforms with [projectScreen]. */
internal const val GLSL_SCREEN_TO_SKY = """
uniform mat3 uView;
uniform float uScale;
uniform vec2 uAspect;
// ndc: position on the screen, -1..1 both ways. The inverse of projectCam.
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

/** Vertex shader for [Painter.fullscreen]. */
internal const val FULLSCREEN_VS = GLSL_HEADER + """
layout(location = 0) in vec2 aPos;
out vec2 vNdc;
void main() { vNdc = aPos; gl_Position = vec4(aPos, 0.0, 1.0); }
"""

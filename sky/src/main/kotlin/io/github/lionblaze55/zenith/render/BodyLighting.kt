/*
 * How planets and the Moon are lit: sunlight, limb darkening, earthshine on the Moon's night
 * side, and a soft roll-off so bright cloud tops keep their detail at high zoom.
 */
package io.github.lionblaze55.zenith.render

internal object BodyLighting {
    /** Earthshine strength for the Moon, from how full the Earth looks from there (0..1). */
    fun earthshine(earthLit: Double): Float = (0.34 * earthLit).toFloat()

    /** The shader's half. l: cosine of the angle between the surface and the Sun; 1 is straight overhead. */
    const val GLSL = """
// Sunlight on a surface whose normal makes cos = l with the Sun. The Moon's dusty ground stays
// bright almost to the terminator; planets fall off more gently.
float bodyDiffuse(float l, bool moon) {
    if (moon) return pow(max(l, 0.0), 0.8) * smoothstep(-0.02, 0.05, l);
    return smoothstep(-0.03, 0.15, l) * (0.10 + 0.90 * max(l, 0.0));
}
// Limb darkening (atmospheres): mu is the cosine between the surface and the line of sight.
float bodyLimb(float mu, bool moon) { return moon ? 1.0 : 0.72 + 0.28 * mu; }
float bodyGain(bool moon) { return moon ? 1.3 : 1.15; }
const vec3 EARTHSHINE = vec3(0.55, 0.65, 0.85);
// Leaves everything below 0.8 alone and rolls brighter values off smoothly to 1, so bright
// cloud tops keep their detail instead of clipping to white.
vec3 bodyTone(vec3 c) {
    vec3 x = max(c - 0.8, 0.0);
    return min(c, vec3(0.8)) + 0.2 * (1.0 - exp(-x / 0.2));
}
"""
}

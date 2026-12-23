/*
 * The ground: low hills that cover (or, if see-through, dim) everything below the horizon.
 */
package io.github.lionblaze55.zenith.render.pass

import io.github.lionblaze55.zenith.render.Frame
import io.github.lionblaze55.zenith.render.Gl
import io.github.lionblaze55.zenith.render.Program


internal class GroundPass(private val paint: Painter) {
    private val program = Program(paint.gl, FULLSCREEN_VS, GROUND_FS)

    fun draw(f: Frame) {
        if (!f.layers.ground || !inView(f)) return
        paint.blend(Blend.OVER)
        program.begin(f)
        program.projectScreen(f)
        program.set("uSun", f.sunHorizon); program.set("uSunAlt", f.sunAlt.toFloat())
        program.set("uMoonGlow", f.moonGlow.toFloat())
        program.set("uOpacity", f.look.groundOpacity)
        paint.fullscreen.draw(Gl.TRIANGLES)
    }

    /** False when looking up so high that no ground is on screen, so there's nothing to draw. */
    private fun inView(f: Frame): Boolean {
        // The lowest point in view is on the screen's edge (or it's the nadir, which is then in the
        // middle). The hills reach about 2.5 degrees; the rest allows for the gaps between samples.
        val sinLimit = 0.1   // 6 degrees
        for (i in 0..STEPS) {
            val x = f.width * i / STEPS.toDouble(); val y = f.height * i / STEPS.toDouble()
            if (f.proj.horizonAt(x, 0.0).z < sinLimit || f.proj.horizonAt(x, f.height.toDouble()).z < sinLimit) return true
            if (f.proj.horizonAt(0.0, y).z < sinLimit || f.proj.horizonAt(f.width.toDouble(), y).z < sinLimit) return true
        }
        return false
    }

    private companion object { const val STEPS = 8 }
}

private const val GROUND_FS = GLSL_HEADER + GLSL_SCREEN_TO_SKY + GLSL_NIGHT_VISION + """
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

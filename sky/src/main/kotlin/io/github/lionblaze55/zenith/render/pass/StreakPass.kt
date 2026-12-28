/*
 * Starlight streaming past while the view dives in on something: the brightest stars each get a
 * streak back towards the middle of the screen, longer the faster we go (FrameInput.warp).
 */
package io.github.lionblaze55.zenith.render.pass

import io.github.lionblaze55.zenith.data.SkyCatalog
import io.github.lionblaze55.zenith.render.FloatList
import io.github.lionblaze55.zenith.render.Frame
import io.github.lionblaze55.zenith.render.Gl
import io.github.lionblaze55.zenith.render.Mesh
import io.github.lionblaze55.zenith.render.Program
import io.github.lionblaze55.zenith.render.StarColour
import kotlin.math.hypot
import kotlin.math.min

internal class StreakPass(private val paint: Painter, private val catalog: SkyCatalog) {
    private val program = Program(paint.gl, STREAK_VS, STREAK_FS)
    /** 6 vertices of 6 floats per streak. */
    private val vertices = FloatList(6 * 6 * MOST)
    private val mesh = Mesh(paint.gl, intArrayOf(2, 4), null, 6 * 6 * MOST, dynamic = true)

    fun draw(f: Frame) {
        if (f.input.warp <= 0.01f) return
        vertices.clear()
        val stars = catalog.stars
        var drawn = 0
        for (i in 0 until min(stars.countBrighterThan(7.5f), 6000)) {
            if (drawn == MOST) break
            val p = f.proj.screen(stars.dir(i)) ?: continue
            if (f.proj.onScreen(p) && streak(f, p.x, p.y, stars.mag[i], StarColour.ofBv(stars.bv[i]))) drawn++
        }
        if (drawn == 0) return
        mesh.update(vertices)
        paint.blend(Blend.ADD)
        program.begin(f)
        mesh.draw(Gl.TRIANGLES)
    }

    /** Adds the streak of a star at (x, y) pixels, y down. False if it's too close to the middle to have one. */
    private fun streak(f: Frame, x: Double, y: Double, mag: Float, colour: FloatArray): Boolean {
        // From the middle of the screen.
        val dx = x - f.width / 2.0
        val dy = y - f.height / 2.0
        val distance = hypot(dx, dy)
        if (distance < 8 * f.density) return false
        val bright = ((7.5 - mag) / 6.0).coerceIn(0.05, 1.0)
        val alpha = (f.input.warp * (0.25 + 0.75 * bright)).toFloat()
        val tailAt = 1 - 0.5 * f.input.warp            // how far out the tail ends, as a share of the distance
        val halfWidth = (0.5 + 1.1 * bright) * f.density
        // From here on in pixels with y up, as the GPU has it. A thin rectangle from the star (the
        // head) to the tail, where it has faded to nothing.
        val sideX = dy / distance * halfWidth
        val sideY = dx / distance * halfWidth
        fun head(side: Int) = vertex(x + side * sideX, f.height - y + side * sideY, colour, alpha)
        fun tail(side: Int) = vertex(f.width / 2.0 + dx * tailAt + side * sideX, f.height / 2.0 - dy * tailAt + side * sideY, colour, 0f)
        head(1)
        head(-1)
        tail(1)

        head(-1)
        tail(-1)
        tail(1)
        return true
    }

    private fun vertex(x: Double, yUp: Double, colour: FloatArray, alpha: Float) =
        vertices.add(x.toFloat(), yUp.toFloat(), colour[0] * alpha, colour[1] * alpha, colour[2] * alpha, alpha)

    private companion object {
        /** Streaks drawn at once, at most. */
        const val MOST = 1024
    }
}

private const val STREAK_VS = GLSL_HEADER + """
layout(location = 0) in vec2 aPos;      // pixels, y up
layout(location = 1) in vec4 aColor;    // premultiplied
uniform vec2 uViewport;
out vec4 vColor;
void main() {
    vColor = aColor;
    gl_Position = vec4(aPos / uViewport * 2.0 - 1.0, 0.0, 1.0);
}
"""

private const val STREAK_FS = GLSL_HEADER + GLSL_NIGHT_VISION + """
in vec4 vColor;
out vec4 fragColor;
void main() { fragColor = vec4(applyMode(vColor.rgb), 0.0); }
"""

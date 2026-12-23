/*
 * Starlight streaming past while the view dives in on something: the brightest stars each get a
 * streak back towards the middle of the screen, longer the faster we go.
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

    private fun streak(f: Frame, x: Double, y: Double, mag: Float, colour: FloatArray): Boolean {
        val dx = x - f.width / 2.0; val dy = y - f.height / 2.0
        val distance = hypot(dx, dy)
        if (distance < 8 * f.density) return false
        val bright = ((7.5 - mag) / 6.0).coerceIn(0.05, 1.0)
        val alpha = (f.input.warp * (0.25 + 0.75 * bright)).toFloat()
        val tail = 1 - 0.5 * f.input.warp              // how far out the tail starts, as a share of the distance
        val halfWidth = (0.5 + 1.1 * bright) * f.density
        val nx = dy / distance * halfWidth; val ny = dx / distance * halfWidth   // sideways, in y-up pixels
        val headX = x; val headY = f.height - y
        val tailX = f.width / 2.0 + dx * tail; val tailY = f.height / 2.0 - dy * tail
        fun corner(px: Double, py: Double, a: Float) = vertices.add(
            px.toFloat(), py.toFloat(), colour[0] * a, colour[1] * a, colour[2] * a, a,
        )
        corner(headX + nx, headY + ny, alpha); corner(headX - nx, headY - ny, alpha); corner(tailX + nx, tailY + ny, 0f)
        corner(headX - nx, headY - ny, alpha); corner(tailX - nx, tailY - ny, 0f); corner(tailX + nx, tailY + ny, 0f)
        return true
    }

    private companion object { const val MOST = 1024 }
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

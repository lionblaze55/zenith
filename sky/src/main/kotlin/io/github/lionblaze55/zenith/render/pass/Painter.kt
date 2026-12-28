/*
 * What every pass draws with: the GPU, the shapes they share, and the settings a pass has to make
 * before it draws.
 *
 * GPU settings stay as the last pass left them. So a pass never relies on what came before: it
 * calls [Painter.blend] for itself, right before drawing. (Forgetting that once made the ground
 * see-through whenever the Sun and Moon were off screen; RendererTest now checks every pass.)
 *
 * A pass's draw function always goes: paint.blend, program.begin, program.projectSky (or
 * projectScreen), its own program.set lines, mesh.draw.
 */
package io.github.lionblaze55.zenith.render.pass

import io.github.lionblaze55.zenith.render.Frame
import io.github.lionblaze55.zenith.render.Gl
import io.github.lionblaze55.zenith.render.Mesh
import io.github.lionblaze55.zenith.render.Program

/**
 * How a pass's colours combine with what's already there. Colours are premultiplied throughout:
 * a shader ends with vec4(colour * alpha, alpha), not vec4(colour, alpha).
 */
internal enum class Blend {
    /** Replace it. */
    NONE,
    /** Cover it, by the colour's alpha. */
    OVER,
    /** Add to it, like light. */
    ADD,
}

/** [density]: pixels per dp, for sizes that should look the same on every screen. */
internal class Painter(val gl: Gl, val density: Float) {
    /** One triangle that covers the screen (and sticks out). Goes with [FULLSCREEN_VS]. */
    val fullscreen = Mesh(gl, intArrayOf(2), floatArrayOf(-1f, -1f, 3f, -1f, -1f, 3f))
    /** A square from -1 to 1. Draw it as a Gl.TRIANGLE_STRIP. */
    val square = Mesh(gl, intArrayOf(2), floatArrayOf(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f))

    fun blend(how: Blend) {
        if (how == Blend.NONE) {
            gl.disable(Gl.BLEND)
        } else {
            gl.enable(Gl.BLEND)
            gl.blendFunc(Gl.ONE, if (how == Blend.ADD) Gl.ONE else Gl.ONE_MINUS_SRC_ALPHA)
        }
    }

    /** Puts [texture] in slot [unit], where a shader's sampler can read it: `program.setInt("uTex", unit)`. */
    fun bind(unit: Int, texture: Int) {
        gl.activeTexture(Gl.TEXTURE0 + unit)
        gl.bindTexture(Gl.TEXTURE_2D, texture)
    }
}

/** Starts using a shader, with the settings they all have. */
internal fun Program.begin(f: Frame) {
    use()
    set("uNight", f.night)
    set("uViewport", f.width.toFloat(), f.height.toFloat())
}

/** Settings for [GLSL_SCREEN_TO_SKY]. */
internal fun Program.projectScreen(f: Frame) {
    set("uView", f.proj.view)
    set("uScale", f.proj.scale.toFloat())
    set("uAspect", f.short.toFloat() / f.width, f.short.toFloat() / f.height)
}

/** Settings for [GLSL_PROJECTION]. */
internal fun Program.projectSky(f: Frame) {
    projectScreen(f)
    set("uWorld", f.world)
    set("uRefraction", if (f.proj.refraction) 1f else 0f)
}

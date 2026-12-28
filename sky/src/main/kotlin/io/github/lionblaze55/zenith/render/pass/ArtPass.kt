/*
 * The constellation drawings: strongest near the middle of the view and for the selected one.
 *
 * Each drawing is a net of small squares laid over the sky (ArtMesh) with the picture stretched
 * across it, so it follows the curve of the sky. All the nets are in one mesh; each drawing is
 * drawn on its own, because each has its own strength.
 */
package io.github.lionblaze55.zenith.render.pass

import io.github.lionblaze55.zenith.astro.RAD
import io.github.lionblaze55.zenith.astro.Vec3
import io.github.lionblaze55.zenith.astro.angleBetween
import io.github.lionblaze55.zenith.data.ArtMesh
import io.github.lionblaze55.zenith.data.SkyCatalog
import io.github.lionblaze55.zenith.render.FloatList
import io.github.lionblaze55.zenith.render.Frame
import io.github.lionblaze55.zenith.render.Gl
import io.github.lionblaze55.zenith.render.Mesh
import io.github.lionblaze55.zenith.render.Program
import io.github.lionblaze55.zenith.render.Rgba
import io.github.lionblaze55.zenith.render.SkyPlatform
import io.github.lionblaze55.zenith.render.Textures
import io.github.lionblaze55.zenith.render.smoothstep
import java.util.concurrent.ConcurrentLinkedQueue

internal class ArtPass(
    private val paint: Painter, private val textures: Textures, private val catalog: SkyCatalog,
    private val platform: SkyPlatform,
) {
    private val program = Program(paint.gl, ART_VS, ART_FS)
    /** Texture of each page of drawings, 0 until it's loaded (or if it can't be). */
    private val pages = IntArray(catalog.artPages)
    /** Finished decoding; null if it failed. Filled in the background. */
    private val decoded = ConcurrentLinkedQueue<Pair<Int, ByteArray?>>()
    private var waitingFor = pages.size
    /** First vertex and count of each drawing in [mesh]. */
    private val ranges = ArrayList<IntArray>()
    private val mesh = Mesh(paint.gl, intArrayOf(3, 2), vertices())

    /** True until every page is in (or has failed). */
    val loading get() = waitingFor > 0

    init {
        // Decoded in the background, so opening the app isn't held up by them.
        for (i in pages.indices) {
            textures.inBackground("constellation drawings, page $i", { grey("constellation_art/page$i.jpg") }) { decoded += i to it }
        }
    }

    /** Uploads at most one decoded page per call. Call once per frame on the GL thread. */
    fun update() {
        val (i, bytes) = decoded.poll() ?: return
        waitingFor--
        if (bytes != null) pages[i] = textures.uploadGrey(bytes, catalog.artPageSize, catalog.artPageSize, mipmaps = true)
    }

    /** A grey picture as one byte per pixel. */
    private fun grey(path: String): ByteArray {
        val img = platform.decodeImage(path)
        return ByteArray(img.width * img.height) { img.rgba.get(it * 4) }
    }

    fun draw(f: Frame) {
        if (!f.layers.constellationArt || f.look.artOpacity <= 0f) return
        paint.blend(Blend.OVER)
        program.begin(f)
        program.projectSky(f)
        program.setInt("uTex", 0)
        val middle = f.proj.j2000At(f.width / 2.0, f.height / 2.0)
        catalog.art.forEachIndexed { i, art ->
            val page = pages[art.page]
            if (page == 0) return@forEachIndexed   // not loaded yet
            val alpha = f.lineFade * strength(f, art, middle)
            if (alpha < 0.01) return@forEachIndexed
            paint.bind(0, page)
            program.set("uColor", COLOUR.withAlpha(alpha.toFloat()))
            val (first, count) = ranges[i]
            mesh.draw(Gl.TRIANGLES, first, count)
        }
    }

    /** How strongly to draw one drawing, 0..1. [middle]: where on the sky the middle of the screen is. */
    private fun strength(f: Frame, art: ArtMesh, middle: Vec3): Double {
        val opacity = f.look.artOpacity
        if (art.abbr == f.selectedConstellation) return 0.42 + 0.3 * opacity
        val away = angleBetween(art.centre, middle) * RAD
        val near = 1 - smoothstep(f.fov * 0.12, f.fov * 0.55, away)
        val wide = smoothstep(70.0, 140.0, f.fov)   // fainter in a very wide view, where there are many
        return opacity * (0.22 + 0.5 * near) * (1 - 0.5 * wide)
    }

    /** Two triangles for every square of each drawing's grid, x, y, z, u, v per vertex. */
    private fun vertices(): FloatArray {
        val v = FloatList(1 shl 16)
        for (art in catalog.art) {
            val first = v.size / 5
            fun put(column: Int, row: Int) {
                val at = (row * art.grid + column) * 5
                for (k in 0 until 5) v.add(art.vertices[at + k])
            }
            for (row in 0 until art.grid - 1) for (column in 0 until art.grid - 1) {
                put(column, row)
                put(column + 1, row)
                put(column + 1, row + 1)

                put(column, row)
                put(column + 1, row + 1)
                put(column, row + 1)
            }
            ranges += intArrayOf(first, v.size / 5 - first)
        }
        return v.toArray()
    }

    private companion object {
        val COLOUR = Rgba(0.60f, 0.72f, 0.98f)
    }
}

private const val ART_VS = GLSL_HEADER + GLSL_PROJECTION + """
layout(location = 0) in vec3 aPos;
layout(location = 1) in vec2 aUv;
out vec2 vUv;
void main() {
    vUv = aUv;
    gl_Position = projectCam(toCamera(aPos));
}
"""

/** The drawings are one-channel pictures, tinted here. */
private const val ART_FS = GLSL_HEADER + GLSL_NIGHT_VISION + """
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

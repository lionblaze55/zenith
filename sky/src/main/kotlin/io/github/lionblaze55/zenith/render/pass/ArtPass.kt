/*
 * The constellation drawings: strongest near the middle of the view and for the selected one.
 */
package io.github.lionblaze55.zenith.render.pass

import io.github.lionblaze55.zenith.astro.RAD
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
import kotlin.math.acos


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
        val opacity = f.look.artOpacity
        if (!f.layers.constellationArt || opacity <= 0f) return
        paint.blend(Blend.OVER)
        program.begin(f)
        program.projectSky(f)
        program.setInt("uTex", 0)
        val centre = f.proj.j2000At(f.width / 2.0, f.height / 2.0)
        val wide = smoothstep(70.0, 140.0, f.fov)
        catalog.art.forEachIndexed { i, art ->
            val page = pages[art.page]
            if (page == 0) return@forEachIndexed   // not loaded yet
            val away = acos((art.centre dot centre).coerceIn(-1.0, 1.0)) * RAD
            val near = 1 - smoothstep(f.fov * 0.12, f.fov * 0.55, away)
            val alpha = f.lineFade * if (art.abbr == f.selectedConstellation) 0.42 + 0.3 * opacity
                else opacity * (0.22 + 0.5 * near) * (1 - 0.5 * wide)
            if (alpha < 0.01) return@forEachIndexed
            paint.bind(0, page)
            program.set("uColor", COLOUR.withAlpha(alpha.toFloat()))
            val (first, count) = ranges[i]
            mesh.draw(Gl.TRIANGLES, first, count)
        }
    }

    /** Two triangles for every square of each drawing's grid. */
    private fun vertices(): FloatArray {
        val v = FloatList(1 shl 16)
        for (art in catalog.art) {
            val first = v.size / 5
            val g = art.grid
            fun put(i: Int, j: Int) { val o = (j * g + i) * 5; for (k in 0 until 5) v.add(art.vertices[o + k]) }
            for (j in 0 until g - 1) for (i in 0 until g - 1) {
                put(i, j); put(i + 1, j); put(i + 1, j + 1)
                put(i, j); put(i + 1, j + 1); put(i, j + 1)
            }
            ranges += intArrayOf(first, v.size / 5 - first)
        }
        return v.toArray()
    }

    private companion object { val COLOUR = Rgba(0.60f, 0.72f, 0.98f) }
}

private const val ART_VS = GLSL_HEADER + GLSL_PROJECTION + """
layout(location = 0) in vec3 aPos;
layout(location = 1) in vec2 aUv;
out vec2 vUv;
void main() { vUv = aUv; gl_Position = projectCam(toCamera(aPos)); }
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

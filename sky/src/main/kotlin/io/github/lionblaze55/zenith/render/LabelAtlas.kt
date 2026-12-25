/*
 * The text on the sky. A name is drawn the first time it's needed and kept in one shared texture
 * (the atlas), which LabelPass cuts it out of from then on, so text costs almost nothing per frame.
 *
 * Only names that have been on screen take up room. That matters because the size of each one goes
 * up with the sharpness of the screen: all 1,400 at once don't fit on many phones.
 */
package io.github.lionblaze55.zenith.render

/** Where one label sits in the atlas (texture coordinates) and its size in pixels. */
class AtlasRect(val u0: Float, val v0: Float, val u1: Float, val v1: Float, val w: Int, val h: Int)

/** Some text in some style. */
data class Label(val text: String, val style: LabelStyle)

internal class LabelAtlas(
    private val gl: Gl, textures: Textures, private val platform: SkyPlatform, private val width: Int, private val height: Int,
) {
    val texture = textures.uploadGrey(ByteArray(width * height), width, height, mipmaps = false)

    /** Labels are packed in rows, each as high as the first label put in it. */
    private class Row(val y: Int, val height: Int) { var x = 0 }
    private val rows = ArrayList<Row>()
    private var bottom = 0
    private val rects = HashMap<Label, AtlasRect>()

    /** A label didn't fit. */
    private var full = false
    /** It didn't fit even though this frame started with an empty atlas, so starting over won't help. */
    private var tooSmall = false
    private var startedEmpty = false
    private var clearedAt = 0L

    /** True if the next frame starts over with an empty atlas, and so shows what was left out of this one. */
    val waiting get() = full && !tooSmall

    /**
     * Call before the first label of each frame. If the atlas filled up, this empties it, and only
     * what's on screen is drawn again.
     */
    fun startFrame() {
        startedEmpty = waiting || full && System.nanoTime() - clearedAt > 1_000_000_000L
        if (startedEmpty) clear()
    }

    fun clear() {
        rows.clear(); rects.clear()
        bottom = 0
        full = false; tooSmall = false
        clearedAt = System.nanoTime()
    }

    /** Where [label] is in the atlas, drawing it now if it's new. Null if there's no room left. */
    operator fun get(label: Label): AtlasRect? = rects[label] ?: add(label)

    private fun add(label: Label): AtlasRect? {
        if (full) return null
        val b = platform.rasterizeText(label.text, label.style)
        // An empty pixel all round, so neighbours don't show at the edges.
        val w = b.width + 2
        val h = b.height + 2
        val row = rows.firstOrNull { it.height in h..h * 5 / 4 && it.x + w <= width } ?: newRow(h).takeIf { w <= width }
        if (row == null) { full = true; tooSmall = startedEmpty; return null }
        val pixels = ByteArray(w * h)
        for (y in 0 until b.height) System.arraycopy(b.pixels, y * b.width, pixels, (y + 1) * w + 1, b.width)
        gl.bindTexture(Gl.TEXTURE_2D, texture)
        gl.pixelStorei(Gl.UNPACK_ALIGNMENT, 1)
        gl.texSubImage2D(Gl.TEXTURE_2D, 0, row.x, row.y, w, h, Gl.RED, Gl.UNSIGNED_BYTE, byteBuffer(pixels))
        val x0 = row.x + 1f
        val y0 = row.y + 1f
        row.x += w
        return AtlasRect(x0 / width, y0 / height, (x0 + b.width) / width, (y0 + b.height) / height, b.width, b.height)
            .also { rects[label] = it }
    }

    private fun newRow(h: Int): Row? {
        if (bottom + h > height) return null
        return Row(bottom, h).also { rows += it; bottom += h }
    }
}

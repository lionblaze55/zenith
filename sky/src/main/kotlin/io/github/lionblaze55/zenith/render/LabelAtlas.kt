/*
 * The text on the sky. A name is drawn the first time it's needed and kept in one shared texture
 * (the atlas), which LabelPass cuts it out of from then on, so text costs almost nothing per frame.
 *
 * Only names that have been on screen take up room. That matters because the size of each one goes
 * up with the sharpness of the screen: all 1,400 at once don't fit on many phones.
 */
package io.github.lionblaze55.zenith.render

/** Where one label sits in the atlas (texture coordinates, 0..1) and its size in pixels. */
class AtlasRect(val u0: Float, val v0: Float, val u1: Float, val v1: Float, val w: Int, val h: Int)

/** Some text in some style. */
data class Label(val text: String, val style: LabelStyle)

/** [width] x [height]: the size of the texture, in pixels. */
internal class LabelAtlas(
    private val gl: Gl, textures: Textures, private val platform: SkyPlatform, private val width: Int, private val height: Int,
) {
    val texture = textures.uploadGrey(ByteArray(width * height), width, height, mipmaps = false)

    // ---- Using it ----

    /** Where [label] is in the atlas, drawing it now if it's new. Null if there's no room left. */
    operator fun get(label: Label): AtlasRect? = rects[label] ?: add(label)

    /**
     * Call before the first label of each frame. If the atlas filled up during the last one, this
     * empties it, and only what's on screen is drawn again.
     */
    fun startFrame() {
        // When even one frame's names don't fit, starting over every frame would be a lot of work
        // for nothing. Once a second is enough to pick up new names as the view moves.
        startedEmpty = waiting || full && System.nanoTime() - clearedAt > 1_000_000_000L
        if (startedEmpty) clear()
    }

    /** True if the next frame starts over with an empty atlas, and so shows what was left out of this one. */
    val waiting get() = full && !tooSmall

    /** Forgets everything. */
    fun clear() {
        rows.clear()
        rects.clear()
        nextRowY = 0
        full = false
        tooSmall = false
        clearedAt = System.nanoTime()
    }

    // ---- Packing ----

    /** Labels are packed in rows, each as high as the first label put in it. [nextX]: where there's room. */
    private class Row(val y: Int, val height: Int) {
        var nextX = 0
    }

    private val rows = ArrayList<Row>()
    private var nextRowY = 0
    private val rects = HashMap<Label, AtlasRect>()

    /** A label didn't fit. */
    private var full = false
    /** It didn't fit even though this frame started with an empty atlas, so starting over won't help. */
    private var tooSmall = false
    private var startedEmpty = false
    private var clearedAt = 0L

    private fun add(label: Label): AtlasRect? {
        if (full) return null
        val text = platform.rasterizeText(label.text, label.style)
        // An empty pixel all round, so neighbours don't show at the edges.
        val w = text.width + 2
        val h = text.height + 2
        val row = rowFor(w, h)
        if (row == null) {
            full = true
            tooSmall = startedEmpty
            return null
        }
        val pixels = ByteArray(w * h)
        for (y in 0 until text.height) System.arraycopy(text.pixels, y * text.width, pixels, (y + 1) * w + 1, text.width)
        gl.bindTexture(Gl.TEXTURE_2D, texture)
        gl.pixelStorei(Gl.UNPACK_ALIGNMENT, 1)   // rows of any length; the default wants multiples of 4
        gl.texSubImage2D(Gl.TEXTURE_2D, 0, row.nextX, row.y, w, h, Gl.RED, Gl.UNSIGNED_BYTE, byteBuffer(pixels))

        val x0 = row.nextX + 1f
        val y0 = row.y + 1f
        row.nextX += w
        val rect = AtlasRect(
            x0 / width, y0 / height, (x0 + text.width) / width, (y0 + text.height) / height, text.width, text.height,
        )
        rects[label] = rect
        return rect
    }

    /** A row with room for w x h pixels, if possible one that's at most a quarter too high. Null if there's none. */
    private fun rowFor(w: Int, h: Int): Row? {
        rows.firstOrNull { it.height in h..h * 5 / 4 && it.nextX + w <= width }?.let { return it }
        if (w > width || nextRowY + h > height) return null
        return Row(nextRowY, h).also {
            rows += it
            nextRowY += h
        }
    }
}

/*
 * Every label the sky can show, drawn once into a single texture. Each frame the renderer
 * picks which labels fit (see SkyRenderer.buildLabels) and draws them as small quads cut out of
 * this atlas, so text costs almost nothing per frame.
 */
package io.github.lionblaze55.zenith.render

/** Where one label sits in the atlas (texture coordinates) and its size in pixels. */
class AtlasRect(val u0: Float, val v0: Float, val u1: Float, val v1: Float, val w: Int, val h: Int)

class LabelAtlas private constructor(val width: Int, val height: Int, val pixels: ByteArray, private val rects: Map<String, AtlasRect>) {

    operator fun get(key: String): AtlasRect? = rects[key]

    /** One label to draw into the atlas. [key] is how the renderer finds it again. */
    data class Entry(val key: String, val text: String, val style: LabelStyle)

    companion object {
        /**
         * Draws [entries] with [platform] and packs them into rows ("shelves"). The atlas is
         * [width] wide and as tall as it needs to be, up to [maxHeight]; labels that don't fit are
         * skipped.
         */
        fun build(platform: SkyPlatform, entries: List<Entry>, width: Int = 2048, maxHeight: Int = 4096): LabelAtlas {
            val bitmaps = entries.map { it to platform.rasterizeText(it.text, it.style) }
                .sortedByDescending { it.second.height }
            val pad = 2
            var x = pad; var y = pad; var rowH = 0
            val places = ArrayList<Triple<Entry, AlphaBitmap, IntArray>>()
            for ((e, b) in bitmaps) {
                if (b.width == 0 || b.height == 0) continue
                if (x + b.width + pad > width) { x = pad; y += rowH + pad; rowH = 0 }
                if (y + b.height + pad > maxHeight) break
                places += Triple(e, b, intArrayOf(x, y))
                x += b.width + pad
                rowH = maxOf(rowH, b.height)
            }
            var height = 64
            while (height < y + rowH + pad) height *= 2
            val pixels = ByteArray(width * height)
            val rects = HashMap<String, AtlasRect>()
            for ((e, b, p) in places) {
                for (row in 0 until b.height) {
                    System.arraycopy(b.pixels, row * b.width, pixels, (p[1] + row) * width + p[0], b.width)
                }
                rects[e.key] = AtlasRect(
                    p[0].toFloat() / width, p[1].toFloat() / height,
                    (p[0] + b.width).toFloat() / width, (p[1] + b.height).toFloat() / height, b.width, b.height,
                )
            }
            return LabelAtlas(width, height, pixels, rects)
        }
    }
}

/*
 * The few things the renderer can't do in plain Kotlin: opening the app's files, decoding pictures
 * and drawing text. On a phone that's AndroidSkyPlatform; the tests have their own.
 */
package io.github.lionblaze55.zenith.render

import java.io.InputStream
import java.nio.ByteBuffer

interface SkyPlatform {
    /** Opens a file from assets/ (like "stars.bin" or "textures/moon.webp"). */
    fun open(path: String): InputStream

    /** Decodes an image from assets/ to tightly packed RGBA bytes. */
    fun decodeImage(path: String): DecodedImage

    /** Draws [text] into a one-channel (coverage) bitmap. */
    fun rasterizeText(text: String, style: LabelStyle): AlphaBitmap

    /** Something failed that the sky can do without, like one large map. May be called from any thread. */
    fun note(what: String, error: Throwable)
}

/** A picture: four bytes per pixel (red, green, blue, alpha), row by row from the top left. */
class DecodedImage(val width: Int, val height: Int, val rgba: ByteBuffer)

/** One byte per pixel: 0 for empty, 255 for fully covered by a letter. */
class AlphaBitmap(val width: Int, val height: Int, val pixels: ByteArray)

/**
 * How a label is drawn (see LabelAtlas).
 *
 * @property sizePx height of the letters in pixels, already scaled for the screen
 * @property weight 400 is regular, 700 is bold
 * @property letterSpacingEm extra space between letters, as a share of the size
 */
data class LabelStyle(val sizePx: Float, val weight: Int, val letterSpacingEm: Float = 0f, val uppercase: Boolean = false)

/*
 * The renderer's files, pictures and text on Android: assets from the APK, images through
 * BitmapFactory, labels drawn with the Inter font that the rest of the app uses.
 */
package io.github.lionblaze55.zenith.sky

import android.content.res.AssetManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import io.github.lionblaze55.zenith.render.AlphaBitmap
import io.github.lionblaze55.zenith.render.DecodedImage
import io.github.lionblaze55.zenith.render.LabelStyle
import io.github.lionblaze55.zenith.render.SkyPlatform
import io.github.lionblaze55.zenith.report.BugReport
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.ceil

class AndroidSkyPlatform(private val assets: AssetManager) : SkyPlatform {
    private val faces = HashMap<Int, Typeface>()

    override fun open(path: String): InputStream = assets.open(path)

    override fun note(what: String, error: Throwable) = BugReport.note(what, error)

    override fun decodeImage(path: String): DecodedImage {
        val opts = BitmapFactory.Options().apply {
            inPreferredConfig = Bitmap.Config.ARGB_8888
            inPremultiplied = false   // Saturn's rings need their real alpha
            inScaled = false
        }
        val bmp = assets.open(path).use { BitmapFactory.decodeStream(it, null, opts) } ?: error("can't decode $path")
        val buf = ByteBuffer.allocateDirect(bmp.width * bmp.height * 4).order(ByteOrder.nativeOrder())
        bmp.copyPixelsToBuffer(buf)   // ARGB_8888 is stored as R, G, B, A bytes
        buf.position(0)
        val img = DecodedImage(bmp.width, bmp.height, buf)
        bmp.recycle()
        return img
    }

    /** Inter at a given weight (it's a variable font, so every weight is exact). */
    fun typeface(weight: Int): Typeface = faces.getOrPut(weight) {
        Typeface.Builder(assets, "fonts/Inter.ttf").setFontVariationSettings("'wght' $weight").build()
    }

    override fun rasterizeText(text: String, style: LabelStyle): AlphaBitmap {
        val t = if (style.uppercase) text.uppercase() else text
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
            typeface = typeface(style.weight)
            textSize = style.sizePx
            letterSpacing = style.letterSpacingEm
            color = android.graphics.Color.WHITE
        }
        val fm = paint.fontMetrics
        val pad = ceil(style.sizePx * 0.1f).toInt()
        val w = (ceil(paint.measureText(t)).toInt() + pad * 2).coerceAtLeast(1)
        val h = (ceil(fm.descent - fm.ascent).toInt() + 2).coerceAtLeast(1)
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ALPHA_8)
        Canvas(bmp).drawText(t, pad.toFloat(), -fm.ascent + 1, paint)
        // ALPHA_8 rows may be padded; copy them out one by one.
        val buf = ByteBuffer.allocate(bmp.rowBytes * h)
        bmp.copyPixelsToBuffer(buf)
        val px = ByteArray(w * h)
        for (y in 0 until h) System.arraycopy(buf.array(), y * bmp.rowBytes, px, y * w, w)
        bmp.recycle()
        return AlphaBitmap(w, h, px)
    }
}

/*
 * Runs the app's real SkyRenderer on a computer, with no phone and no display: an OpenGL ES 3
 * context from Mesa (EGL "surfaceless" platform, software rendering), text drawn with Java2D
 * in the same Inter font, and images decoded with ImageIO. Used by the screenshot tests to
 * render the sky for the website and to check changes to the shaders.
 */
package io.github.lionblaze55.zenith

import io.github.lionblaze55.zenith.render.AlphaBitmap
import io.github.lionblaze55.zenith.render.DecodedImage
import io.github.lionblaze55.zenith.render.Gl
import io.github.lionblaze55.zenith.render.LabelStyle
import io.github.lionblaze55.zenith.render.SkyPlatform
import java.awt.Font
import java.awt.RenderingHints
import java.awt.font.TextAttribute
import java.awt.image.BufferedImage
import java.io.File
import java.io.InputStream
import java.nio.Buffer
import java.nio.ByteBuffer
import java.nio.FloatBuffer
import java.util.concurrent.CopyOnWriteArrayList
import javax.imageio.ImageIO
import kotlin.math.ceil
import org.lwjgl.BufferUtils
import org.lwjgl.PointerBuffer
import org.lwjgl.egl.EGL
import org.lwjgl.egl.EGL10.EGL_NONE
import org.lwjgl.egl.EGL10.EGL_NO_CONTEXT
import org.lwjgl.egl.EGL10.eglChooseConfig
import org.lwjgl.egl.EGL10.eglCreateContext
import org.lwjgl.egl.EGL10.eglCreatePbufferSurface
import org.lwjgl.egl.EGL10.eglGetDisplay
import org.lwjgl.egl.EGL10.eglInitialize
import org.lwjgl.egl.EGL10.eglMakeCurrent
import org.lwjgl.egl.EGL12.EGL_OPENGL_ES_API
import org.lwjgl.egl.EGL12.eglBindAPI
import org.lwjgl.opengles.GLES
import org.lwjgl.opengles.GLES30.*

/** An offscreen OpenGL ES 3 context of [width] x [height] pixels. */
class DesktopContext(val width: Int, val height: Int) {
    init {
        val dpy = eglGetDisplay(0L)   // EGL_DEFAULT_DISPLAY
        require(dpy != 0L) { "no EGL display" }
        val major = IntArray(1); val minor = IntArray(1)
        require(eglInitialize(dpy, major, minor)) { "eglInitialize failed" }
        EGL.createDisplayCapabilities(dpy, major[0], minor[0])
        eglBindAPI(EGL_OPENGL_ES_API)
        val attribs = intArrayOf(
            0x3033, 0x0001,      // EGL_SURFACE_TYPE: EGL_PBUFFER_BIT
            0x3040, 0x0040,      // EGL_RENDERABLE_TYPE: EGL_OPENGL_ES3_BIT
            0x3024, 8, 0x3023, 8, 0x3022, 8, 0x3021, 8,
            EGL_NONE,
        )
        val configs = PointerBuffer.allocateDirect(1)
        val num = IntArray(1)
        require(eglChooseConfig(dpy, attribs, configs, num) && num[0] > 0) { "no EGL config" }
        val config = configs.get(0)
        val surface = eglCreatePbufferSurface(dpy, config, intArrayOf(0x3057, width, 0x3056, height, EGL_NONE))
        val ctx = eglCreateContext(dpy, config, EGL_NO_CONTEXT, intArrayOf(0x3098, 3, EGL_NONE))
        require(ctx != 0L) { "no GLES 3 context" }
        require(eglMakeCurrent(dpy, surface, surface, ctx)) { "eglMakeCurrent failed" }
        GLES.createCapabilities()
    }

    /** Reads the frame back as an image (OpenGL's rows run bottom-up). */
    fun read(): BufferedImage {
        val buf = BufferUtils.createByteBuffer(width * height * 4)
        glReadPixels(0, 0, width, height, GL_RGBA, GL_UNSIGNED_BYTE, buf)
        val img = BufferedImage(width, height, BufferedImage.TYPE_INT_RGB)
        for (y in 0 until height) for (x in 0 until width) {
            val i = ((height - 1 - y) * width + x) * 4
            val r = buf.get(i).toInt() and 255; val g = buf.get(i + 1).toInt() and 255; val b = buf.get(i + 2).toInt() and 255
            img.setRGB(x, y, (r shl 16) or (g shl 8) or b)
        }
        return img
    }
}

/** [Gl] over LWJGL's OpenGL ES bindings. */
class DesktopGl : Gl {
    override fun createShader(type: Int, source: String): Int {
        val s = glCreateShader(type)
        glShaderSource(s, source)
        glCompileShader(s)
        check(glGetShaderi(s, GL_COMPILE_STATUS) != 0) { "shader didn't compile:\n${glGetShaderInfoLog(s)}\n$source" }
        return s
    }

    override fun createProgram(vertex: Int, fragment: Int): Int {
        val p = glCreateProgram()
        glAttachShader(p, vertex); glAttachShader(p, fragment)
        glLinkProgram(p)
        check(glGetProgrami(p, GL_LINK_STATUS) != 0) { "program didn't link: ${glGetProgramInfoLog(p)}" }
        return p
    }

    override fun getUniformLocation(program: Int, name: String) = glGetUniformLocation(program, name)
    override fun useProgram(program: Int) = glUseProgram(program)
    override fun genBuffer() = glGenBuffers()
    override fun bindBuffer(target: Int, buffer: Int) = glBindBuffer(target, buffer)
    override fun bufferData(target: Int, size: Int, data: Buffer?, usage: Int) {
        when (data) {
            null -> glBufferData(target, size.toLong(), usage)
            is FloatBuffer -> glBufferData(target, data, usage)
            is ByteBuffer -> glBufferData(target, data, usage)
            else -> error("unsupported buffer")
        }
    }
    override fun bufferSubData(target: Int, offset: Int, size: Int, data: Buffer) {
        when (data) {
            is FloatBuffer -> glBufferSubData(target, offset.toLong(), data)
            is ByteBuffer -> glBufferSubData(target, offset.toLong(), data)
            else -> error("unsupported buffer")
        }
    }
    override fun genVertexArray() = glGenVertexArrays()
    override fun bindVertexArray(vao: Int) = glBindVertexArray(vao)
    override fun vertexAttribPointer(index: Int, size: Int, type: Int, normalized: Boolean, stride: Int, offset: Int) =
        glVertexAttribPointer(index, size, type, normalized, stride, offset.toLong())
    override fun enableVertexAttribArray(index: Int) = glEnableVertexAttribArray(index)
    override fun genTexture() = glGenTextures()
    override fun bindTexture(target: Int, texture: Int) = glBindTexture(target, texture)
    override fun activeTexture(unit: Int) = glActiveTexture(unit)
    override fun texImage2D(target: Int, level: Int, internalFormat: Int, width: Int, height: Int, format: Int, type: Int, data: Buffer?) =
        glTexImage2D(target, level, internalFormat, width, height, 0, format, type, data as ByteBuffer?)
    override fun texSubImage2D(target: Int, level: Int, x: Int, y: Int, width: Int, height: Int, format: Int, type: Int, data: Buffer) =
        glTexSubImage2D(target, level, x, y, width, height, format, type, data as ByteBuffer)
    override fun texParameteri(target: Int, name: Int, value: Int) = glTexParameteri(target, name, value)
    override fun generateMipmap(target: Int) = glGenerateMipmap(target)
    override fun pixelStorei(name: Int, value: Int) = glPixelStorei(name, value)
    override fun deleteTexture(texture: Int) = glDeleteTextures(texture)
    override fun uniform1f(location: Int, x: Float) = glUniform1f(location, x)
    override fun uniform2f(location: Int, x: Float, y: Float) = glUniform2f(location, x, y)
    override fun uniform3f(location: Int, x: Float, y: Float, z: Float) = glUniform3f(location, x, y, z)
    override fun uniform4f(location: Int, x: Float, y: Float, z: Float, w: Float) = glUniform4f(location, x, y, z, w)
    override fun uniform1i(location: Int, x: Int) = glUniform1i(location, x)
    override fun uniformMatrix3fv(location: Int, value: FloatArray) = glUniformMatrix3fv(location, false, value)
    override fun viewport(x: Int, y: Int, width: Int, height: Int) = glViewport(x, y, width, height)
    override fun clearColor(r: Float, g: Float, b: Float, a: Float) = glClearColor(r, g, b, a)
    override fun clear(mask: Int) = glClear(mask)
    override fun enable(cap: Int) = glEnable(cap)
    override fun disable(cap: Int) = glDisable(cap)
    override fun blendFunc(src: Int, dst: Int) = glBlendFunc(src, dst)
    override fun drawArrays(mode: Int, first: Int, count: Int) = glDrawArrays(mode, first, count)
    override fun getInteger(name: Int) = glGetInteger(name)
    override fun maxPointSize(): Float { val r = FloatArray(2); glGetFloatv(GL_ALIASED_POINT_SIZE_RANGE, r); return r[1] }
}

/** Assets from app/src/main/assets, images through ImageIO, text through Java2D. */
open class DesktopPlatform(private val assets: File = File(System.getProperty("zenith.assets") ?: "../app/src/main/assets")) : SkyPlatform {
    private val inter: Font = Font.createFont(Font.TRUETYPE_FONT, File(assets, "fonts/Inter.ttf"))

    override fun open(path: String): InputStream = File(assets, path).inputStream()

    /** What [note] was told. */
    val notes = CopyOnWriteArrayList<String>()
    override fun note(what: String, error: Throwable) { notes += what }

    override fun decodeImage(path: String): DecodedImage {
        val img = ImageIO.read(File(assets, path)) ?: error("can't decode $path")
        val buf = ByteBuffer.allocateDirect(img.width * img.height * 4)
        val grey = img.raster.takeIf { it.numBands == 1 && img.type == BufferedImage.TYPE_BYTE_GRAY }
        for (y in 0 until img.height) for (x in 0 until img.width) {
            // Java brightens grey pictures in getRGB; read their bytes as they are.
            val argb = grey?.getSample(x, y, 0)?.let { it * 0x010101 or (255 shl 24) } ?: img.getRGB(x, y)
            buf.put(((argb shr 16) and 255).toByte()).put(((argb shr 8) and 255).toByte())
                .put((argb and 255).toByte()).put(((argb ushr 24) and 255).toByte())
        }
        buf.flip()
        return DecodedImage(img.width, img.height, buf)
    }

    override fun rasterizeText(text: String, style: LabelStyle): AlphaBitmap {
        val t = if (style.uppercase) text.uppercase() else text
        val attrs = HashMap<TextAttribute, Any>()
        attrs[TextAttribute.SIZE] = style.sizePx
        attrs[TextAttribute.WEIGHT] = style.weight / 400f
        attrs[TextAttribute.TRACKING] = style.letterSpacingEm
        val font = inter.deriveFont(attrs)
        val probe = BufferedImage(1, 1, BufferedImage.TYPE_BYTE_GRAY).createGraphics()
        probe.font = font
        val fm = probe.fontMetrics
        val w = ceil(fm.stringWidth(t) + style.sizePx * 0.2).toInt().coerceAtLeast(1)
        val h = (fm.ascent + fm.descent + 2)
        val img = BufferedImage(w, h, BufferedImage.TYPE_BYTE_GRAY)
        val g = img.createGraphics()
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON)
        g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON)
        g.font = font
        g.color = java.awt.Color.WHITE
        g.drawString(t, (style.sizePx * 0.1f), fm.ascent.toFloat() + 1)
        val px = ByteArray(w * h)
        img.raster.getDataElements(0, 0, w, h, px)
        return AlphaBitmap(w, h, px)
    }
}

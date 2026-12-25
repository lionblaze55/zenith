/*
 * The OpenGL ES 3.0 calls the sky renderer uses, behind a small interface.
 *
 * On a phone this is AndroidGl (android.opengl.GLES30). The screenshot tests use a desktop
 * implementation over Mesa's OpenGL ES, so the very same renderer draws the pictures on the
 * website and catches mistakes without a device. Constants are the standard GL values.
 */
package io.github.lionblaze55.zenith.render

import java.nio.Buffer

interface Gl {
    fun createShader(type: Int, source: String): Int
    fun createProgram(vertex: Int, fragment: Int): Int
    fun getUniformLocation(program: Int, name: String): Int
    fun useProgram(program: Int)

    fun genBuffer(): Int
    fun bindBuffer(target: Int, buffer: Int)
    fun bufferData(target: Int, size: Int, data: Buffer?, usage: Int)
    fun bufferSubData(target: Int, offset: Int, size: Int, data: Buffer)
    fun genVertexArray(): Int
    fun bindVertexArray(vao: Int)
    fun vertexAttribPointer(index: Int, size: Int, type: Int, normalized: Boolean, stride: Int, offset: Int)
    fun enableVertexAttribArray(index: Int)

    fun genTexture(): Int
    fun bindTexture(target: Int, texture: Int)
    fun activeTexture(unit: Int)
    fun texImage2D(target: Int, level: Int, internalFormat: Int, width: Int, height: Int, format: Int, type: Int, data: Buffer?)
    fun texSubImage2D(target: Int, level: Int, x: Int, y: Int, width: Int, height: Int, format: Int, type: Int, data: Buffer)
    fun texParameteri(target: Int, name: Int, value: Int)
    fun generateMipmap(target: Int)
    fun pixelStorei(name: Int, value: Int)
    fun deleteTexture(texture: Int)

    fun uniform1f(location: Int, x: Float)
    fun uniform2f(location: Int, x: Float, y: Float)
    fun uniform3f(location: Int, x: Float, y: Float, z: Float)
    fun uniform4f(location: Int, x: Float, y: Float, z: Float, w: Float)
    fun uniform1i(location: Int, x: Int)
    fun uniformMatrix3fv(location: Int, value: FloatArray)

    fun viewport(x: Int, y: Int, width: Int, height: Int)
    fun clearColor(r: Float, g: Float, b: Float, a: Float)
    fun clear(mask: Int)
    fun enable(cap: Int)
    fun disable(cap: Int)
    fun blendFunc(src: Int, dst: Int)
    fun drawArrays(mode: Int, first: Int, count: Int)
    fun getInteger(name: Int): Int
    /** Largest point sprite the GPU draws, in pixels (GL_ALIASED_POINT_SIZE_RANGE's upper end). */
    fun maxPointSize(): Float

    companion object {
        const val VERTEX_SHADER = 0x8B31
        const val FRAGMENT_SHADER = 0x8B30
        const val ARRAY_BUFFER = 0x8892
        const val STATIC_DRAW = 0x88E4
        const val DYNAMIC_DRAW = 0x88E8
        const val FLOAT = 0x1406
        const val UNSIGNED_BYTE = 0x1401
        const val TEXTURE_2D = 0x0DE1
        const val TEXTURE0 = 0x84C0
        const val RGBA = 0x1908
        const val RGB = 0x1907
        const val RGBA8 = 0x8058
        const val R8 = 0x8229
        const val RED = 0x1903
        const val TEXTURE_MIN_FILTER = 0x2801
        const val TEXTURE_MAG_FILTER = 0x2800
        const val TEXTURE_WRAP_S = 0x2802
        const val TEXTURE_WRAP_T = 0x2803
        const val LINEAR = 0x2601
        const val LINEAR_MIPMAP_LINEAR = 0x2703
        const val CLAMP_TO_EDGE = 0x812F
        const val REPEAT = 0x2901
        const val UNPACK_ALIGNMENT = 0x0CF5
        const val COLOR_BUFFER_BIT = 0x4000
        const val BLEND = 0x0BE2
        const val DEPTH_TEST = 0x0B71
        const val CULL_FACE = 0x0B44
        const val ONE = 1
        const val SRC_ALPHA = 0x0302
        const val ONE_MINUS_SRC_ALPHA = 0x0303
        const val POINTS = 0x0000
        const val TRIANGLES = 0x0004
        const val TRIANGLE_STRIP = 0x0005
        const val MAX_TEXTURE_SIZE = 0x0D33
    }
}

/** Where the renderer gets its files and pictures from; the app reads the APK's assets. */
interface SkyPlatform {
    /** Opens a file from assets/ (like "stars.bin" or "textures/moon.webp"). */
    fun open(path: String): java.io.InputStream

    /** Decodes an image from assets/ to tightly packed RGBA bytes. */
    fun decodeImage(path: String): DecodedImage

    /** Draws [text] into a one-channel (coverage) bitmap. */
    fun rasterizeText(text: String, style: LabelStyle): AlphaBitmap

    /** Something failed that the sky can do without, like one large map. May be called from any thread. */
    fun note(what: String, error: Throwable)
}

class DecodedImage(val width: Int, val height: Int, val rgba: java.nio.ByteBuffer)

class AlphaBitmap(val width: Int, val height: Int, val pixels: ByteArray)

/** How a label is drawn (see LabelAtlas). Sizes in pixels (already scaled for the screen). */
data class LabelStyle(val sizePx: Float, val weight: Int, val letterSpacingEm: Float = 0f, val uppercase: Boolean = false)

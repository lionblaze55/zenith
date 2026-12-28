/*
 * The OpenGL ES 3.0 calls the sky renderer uses, behind a small interface.
 *
 * On a phone this is AndroidGl (android.opengl.GLES30). The tests have two more: DesktopGl draws on
 * a computer, so the very same renderer makes the pictures on the website and catches mistakes
 * without a device, and RecordingGl only notes down what it was asked to draw.
 *
 * Every function and constant is the standard OpenGL one without the "gl" or "GL_", so any OpenGL ES
 * 3.0 reference explains it (https://docs.gl/es3/glDrawArrays, for example). To use another OpenGL
 * call, add it here and to those three classes. GlKit.kt wraps the ones that come in groups, and
 * docs/Graphics-guide.md explains the ideas.
 */
package io.github.lionblaze55.zenith.render

import java.nio.Buffer

interface Gl {
    // Shaders: small programs that run on the GPU. A vertex and a fragment shader make a program.

    /** Compiles a shader and returns its number. Throws with the compiler's message if it can't. */
    fun createShader(type: Int, source: String): Int
    /** Links two shaders into a program. Throws if they don't fit together. */
    fun createProgram(vertex: Int, fragment: Int): Int
    /** Where to send values for a uniform; -1 (values are ignored) if the program doesn't use it. */
    fun getUniformLocation(program: Int, name: String): Int
    fun useProgram(program: Int)

    // Uniforms: values that stay the same for a whole draw call. They go to the program in use.

    fun uniform1f(location: Int, x: Float)
    fun uniform2f(location: Int, x: Float, y: Float)
    fun uniform3f(location: Int, x: Float, y: Float, z: Float)
    fun uniform4f(location: Int, x: Float, y: Float, z: Float, w: Float)
    fun uniform1i(location: Int, x: Int)
    fun uniformMatrix3fv(location: Int, value: FloatArray)

    // Buffers hold vertices in the GPU's memory; a vertex array remembers how they're laid out.

    fun genBuffer(): Int
    fun bindBuffer(target: Int, buffer: Int)
    fun bufferData(target: Int, size: Int, data: Buffer?, usage: Int)
    fun bufferSubData(target: Int, offset: Int, size: Int, data: Buffer)
    fun genVertexArray(): Int
    fun bindVertexArray(vao: Int)
    fun vertexAttribPointer(index: Int, size: Int, type: Int, normalized: Boolean, stride: Int, offset: Int)
    fun enableVertexAttribArray(index: Int)

    // Textures: pictures in the GPU's memory.

    fun genTexture(): Int
    fun bindTexture(target: Int, texture: Int)
    fun activeTexture(unit: Int)
    fun texImage2D(target: Int, level: Int, internalFormat: Int, width: Int, height: Int, format: Int, type: Int, data: Buffer?)
    fun texSubImage2D(target: Int, level: Int, x: Int, y: Int, width: Int, height: Int, format: Int, type: Int, data: Buffer)
    fun texParameteri(target: Int, name: Int, value: Int)
    fun generateMipmap(target: Int)
    fun pixelStorei(name: Int, value: Int)
    fun deleteTexture(texture: Int)

    // Drawing.

    fun viewport(x: Int, y: Int, width: Int, height: Int)
    fun enable(cap: Int)
    fun disable(cap: Int)
    fun blendFunc(src: Int, dst: Int)
    fun drawArrays(mode: Int, first: Int, count: Int)

    // What the GPU can do.

    fun getInteger(name: Int): Int
    /** Largest point sprite the GPU draws, in pixels (GL_ALIASED_POINT_SIZE_RANGE's upper end). */
    fun maxPointSize(): Float

    /** The standard values, from the OpenGL ES headers. */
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
        const val RGBA8 = 0x8058
        const val RED = 0x1903
        const val R8 = 0x8229
        const val TEXTURE_MIN_FILTER = 0x2801
        const val TEXTURE_MAG_FILTER = 0x2800
        const val TEXTURE_WRAP_S = 0x2802
        const val TEXTURE_WRAP_T = 0x2803
        const val LINEAR = 0x2601
        const val LINEAR_MIPMAP_LINEAR = 0x2703
        const val CLAMP_TO_EDGE = 0x812F
        const val REPEAT = 0x2901
        const val UNPACK_ALIGNMENT = 0x0CF5
        const val MAX_TEXTURE_SIZE = 0x0D33

        const val BLEND = 0x0BE2
        const val ONE = 1
        const val ONE_MINUS_SRC_ALPHA = 0x0303

        const val POINTS = 0x0000
        const val TRIANGLES = 0x0004
        const val TRIANGLE_STRIP = 0x0005
    }
}

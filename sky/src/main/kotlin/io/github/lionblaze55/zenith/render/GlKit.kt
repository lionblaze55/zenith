/*
 * Small conveniences over [Gl], so the passes read as what they draw rather than as OpenGL calls:
 *
 *   Program    a compiled pair of shaders, and `set` for sending it values by name
 *   Mesh       vertices in the GPU's memory
 *   FloatList  for building those vertices
 *   Rgba       a colour
 */
package io.github.lionblaze55.zenith.render

import io.github.lionblaze55.zenith.astro.Mat3
import io.github.lionblaze55.zenith.astro.Vec3
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import kotlin.math.max

/**
 * A linked shader program. Call [use] before any `set`. The names are those of the `uniform`s in the
 * shader's source; a name the shader doesn't have is ignored by OpenGL (RendererTest catches it).
 */
class Program(private val gl: Gl, vertex: String, fragment: String) {
    private val id: Int = gl.createProgram(gl.createShader(Gl.VERTEX_SHADER, vertex), gl.createShader(Gl.FRAGMENT_SHADER, fragment))

    /** Looking a name up is slow, so each is looked up once and remembered. */
    private val locations = HashMap<String, Int>()
    private fun location(name: String): Int = locations.getOrPut(name) { gl.getUniformLocation(id, name) }

    fun use() = gl.useProgram(id)

    fun set(name: String, x: Float) = gl.uniform1f(location(name), x)
    fun set(name: String, x: Float, y: Float) = gl.uniform2f(location(name), x, y)
    fun set(name: String, x: Float, y: Float, z: Float) = gl.uniform3f(location(name), x, y, z)
    fun set(name: String, v: Vec3) = gl.uniform3f(location(name), v.x.toFloat(), v.y.toFloat(), v.z.toFloat())
    fun set(name: String, c: Rgba) = gl.uniform4f(location(name), c.r, c.g, c.b, c.a)
    fun set(name: String, m: Mat3) = gl.uniformMatrix3fv(location(name), columnMajor(m))

    /** For `int` uniforms and for samplers, which take the number of a texture unit (see Painter.bind). */
    fun setInt(name: String, x: Int) = gl.uniform1i(location(name), x)

    /** Our matrices are stored row by row; GLSL wants them column by column. */
    private fun columnMajor(m: Mat3) = FloatArray(9) { m.m[it % 3 * 3 + it / 3].toFloat() }
}

/** A colour with alpha, 0..1. */
data class Rgba(val r: Float, val g: Float, val b: Float, val a: Float = 1f) {
    fun withAlpha(a: Float) = Rgba(r, g, b, a)

    companion object {
        /** From 0xRRGGBB and an alpha. */
        fun hex(rgb: Int, a: Float = 1f) = Rgba(((rgb shr 16) and 255) / 255f, ((rgb shr 8) and 255) / 255f, (rgb and 255) / 255f, a)
    }
}

/** [data] in memory OpenGL can read (outside Java's heap, in the processor's byte order). */
fun floatBuffer(data: FloatArray): FloatBuffer =
    ByteBuffer.allocateDirect(data.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer().apply {
        put(data)
        position(0)
    }

/** The same for bytes. */
fun byteBuffer(data: ByteArray): ByteBuffer =
    ByteBuffer.allocateDirect(data.size).order(ByteOrder.nativeOrder()).apply {
        put(data)
        position(0)
    }

/**
 * Vertices in the GPU's memory. Each vertex is a run of floats, and [layout] says how they're shared
 * out: intArrayOf(3, 1, 3) is 3 for `layout(location = 0)` in the vertex shader (a position), 1 for
 * location 1 (a magnitude) and 3 for location 2 (a colour).
 *
 * @param data the vertices, or null to fill it later with [update]
 * @param capacityFloats room to start with, in floats
 * @param dynamic true if the contents will change often
 */
class Mesh(private val gl: Gl, layout: IntArray, data: FloatArray?, capacityFloats: Int = data?.size ?: 0, dynamic: Boolean = false) {
    private val vertexArray = gl.genVertexArray()
    private val buffer = gl.genBuffer()
    private val floatsPerVertex = layout.sum()
    private var capacity = capacityFloats

    var vertexCount = (data?.size ?: 0) / floatsPerVertex
        private set

    init {
        gl.bindVertexArray(vertexArray)
        gl.bindBuffer(Gl.ARRAY_BUFFER, buffer)
        gl.bufferData(Gl.ARRAY_BUFFER, capacity * 4, data?.let { floatBuffer(it) }, if (dynamic) Gl.DYNAMIC_DRAW else Gl.STATIC_DRAW)
        var offset = 0
        layout.forEachIndexed { i, size ->
            gl.enableVertexAttribArray(i)
            gl.vertexAttribPointer(i, size, Gl.FLOAT, false, floatsPerVertex * 4, offset * 4)
            offset += size
        }
        gl.bindVertexArray(0)
    }

    /** Holds what [update] sends, reused from frame to frame. */
    private var staging: FloatBuffer? = null

    /** Replaces the contents, growing the buffer if needed. */
    fun update(vertices: FloatList) {
        val floats = vertices.size
        val out = staging?.takeIf { it.capacity() >= floats }
            ?: floatBuffer(FloatArray(max(floats * 3 / 2, capacity))).also { staging = it }
        out.clear()
        out.put(vertices.data, 0, floats)
        out.flip()
        gl.bindBuffer(Gl.ARRAY_BUFFER, buffer)
        if (floats > capacity) {
            capacity = floats * 2
            gl.bufferData(Gl.ARRAY_BUFFER, capacity * 4, null, Gl.DYNAMIC_DRAW)
        }
        if (floats > 0) gl.bufferSubData(Gl.ARRAY_BUFFER, 0, floats * 4, out)
        vertexCount = floats / floatsPerVertex
    }

    /** Draws [count] vertices from [first] with the program in use. [mode]: Gl.TRIANGLES, Gl.POINTS, ... */
    fun draw(mode: Int, first: Int = 0, count: Int = vertexCount) {
        if (count <= 0) return
        gl.bindVertexArray(vertexArray)
        gl.drawArrays(mode, first, count)
    }
}

/**
 * A growable list of plain floats, for building vertex data. (An ArrayList<Float> would make an
 * object for every number, and the garbage would show as stutter.)
 */
class FloatList(initial: Int = 1024) {
    /** The first [size] of these are in use. */
    var data = FloatArray(initial)
        private set
    var size = 0
        private set

    fun add(v: Float) {
        if (size == data.size) data = data.copyOf(data.size * 2)
        data[size++] = v
    }

    fun add(vararg v: Float) {
        for (x in v) add(x)
    }

    fun clear() {
        size = 0
    }

    fun toArray(): FloatArray = data.copyOf(size)
}

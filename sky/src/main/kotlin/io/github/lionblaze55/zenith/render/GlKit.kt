/*
 * Small conveniences over [Gl]: compiled programs with cached uniform locations, and buffers
 * filled from float arrays.
 */
package io.github.lionblaze55.zenith.render

import io.github.lionblaze55.zenith.astro.Mat3
import io.github.lionblaze55.zenith.astro.Vec3
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import kotlin.math.max

/** A linked shader program. Uniform locations are looked up once and remembered. */
class Program(private val gl: Gl, vertex: String, fragment: String) {
    val id: Int = gl.createProgram(gl.createShader(Gl.VERTEX_SHADER, vertex), gl.createShader(Gl.FRAGMENT_SHADER, fragment))
    private val locations = HashMap<String, Int>()

    fun use() = gl.useProgram(id)
    fun loc(name: String): Int = locations.getOrPut(name) { gl.getUniformLocation(id, name) }

    fun set(name: String, x: Float) = gl.uniform1f(loc(name), x)
    fun set(name: String, x: Float, y: Float) = gl.uniform2f(loc(name), x, y)
    fun set(name: String, x: Float, y: Float, z: Float) = gl.uniform3f(loc(name), x, y, z)
    fun set(name: String, x: Float, y: Float, z: Float, w: Float) = gl.uniform4f(loc(name), x, y, z, w)
    fun set(name: String, v: Vec3) = gl.uniform3f(loc(name), v.x.toFloat(), v.y.toFloat(), v.z.toFloat())
    fun set(name: String, c: Rgba) = gl.uniform4f(loc(name), c.r, c.g, c.b, c.a)
    fun setInt(name: String, x: Int) = gl.uniform1i(loc(name), x)
    fun set(name: String, m: Mat3) = gl.uniformMatrix3fv(loc(name), columnMajor(m))

    companion object {
        /** GLSL wants matrices column by column. */
        fun columnMajor(m: Mat3): FloatArray {
            val a = m.m
            return floatArrayOf(
                a[0].toFloat(), a[3].toFloat(), a[6].toFloat(),
                a[1].toFloat(), a[4].toFloat(), a[7].toFloat(),
                a[2].toFloat(), a[5].toFloat(), a[8].toFloat(),
            )
        }
    }
}

/** A colour with alpha, 0..1. */
data class Rgba(val r: Float, val g: Float, val b: Float, val a: Float = 1f) {
    fun withAlpha(a: Float) = Rgba(r, g, b, a)

    companion object {
        /** From 0xRRGGBB and an alpha. */
        fun hex(rgb: Int, a: Float = 1f) = Rgba(((rgb shr 16) and 255) / 255f, ((rgb shr 8) and 255) / 255f, (rgb and 255) / 255f, a)
    }
}

fun floatBuffer(data: FloatArray): FloatBuffer =
    ByteBuffer.allocateDirect(data.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer().apply { put(data); position(0) }

fun byteBuffer(data: ByteArray): ByteBuffer =
    ByteBuffer.allocateDirect(data.size).order(ByteOrder.nativeOrder()).apply { put(data); position(0) }

/**
 * A vertex array with one interleaved float buffer. [layout] lists the attribute sizes in order
 * (attribute 0, 1, 2, ...), e.g. intArrayOf(3, 1, 3) for position, magnitude, colour.
 */
class Mesh(private val gl: Gl, val layout: IntArray, data: FloatArray?, capacityFloats: Int = data?.size ?: 0, dynamic: Boolean = false) {
    val vao = gl.genVertexArray()
    private val vbo = gl.genBuffer()
    val stride = layout.sum()
    var vertexCount = (data?.size ?: 0) / stride
        private set
    private var capacity = capacityFloats

    init {
        gl.bindVertexArray(vao)
        gl.bindBuffer(Gl.ARRAY_BUFFER, vbo)
        gl.bufferData(Gl.ARRAY_BUFFER, capacity * 4, data?.let { floatBuffer(it) }, if (dynamic) Gl.DYNAMIC_DRAW else Gl.STATIC_DRAW)
        var offset = 0
        layout.forEachIndexed { i, size ->
            gl.enableVertexAttribArray(i)
            gl.vertexAttribPointer(i, size, Gl.FLOAT, false, stride * 4, offset * 4)
            offset += size
        }
        gl.bindVertexArray(0)
    }

    /** Holds what [update] sends, reused from frame to frame. */
    private var staging: FloatBuffer? = null

    /** Replaces the contents, growing the buffer if needed. */
    fun update(vertices: FloatList) {
        val floats = vertices.size
        gl.bindBuffer(Gl.ARRAY_BUFFER, vbo)
        val buf = staging?.takeIf { it.capacity() >= floats } ?: floatBuffer(FloatArray(max(floats * 3 / 2, capacity))).also {
            staging = it
        }
        buf.clear(); buf.put(vertices.data, 0, floats); buf.flip()
        if (floats > capacity) {
            capacity = floats * 2
            gl.bufferData(Gl.ARRAY_BUFFER, capacity * 4, null, Gl.DYNAMIC_DRAW)
        }
        if (floats > 0) gl.bufferSubData(Gl.ARRAY_BUFFER, 0, floats * 4, buf)
        vertexCount = floats / stride
    }

    fun draw(mode: Int, first: Int = 0, count: Int = vertexCount) {
        if (count <= 0) return
        gl.bindVertexArray(vao)
        gl.drawArrays(mode, first, count)
    }
}

/** A growable float list that doesn't box, for building vertex data. */
class FloatList(initial: Int = 1024) {
    var data = FloatArray(initial)
        private set
    var size = 0
        private set

    fun add(v: Float) {
        if (size == data.size) data = data.copyOf(data.size * 2)
        data[size++] = v
    }

    fun add(vararg v: Float) { for (x in v) add(x) }
    fun clear() { size = 0 }
    fun toArray(): FloatArray = data.copyOf(size)
}

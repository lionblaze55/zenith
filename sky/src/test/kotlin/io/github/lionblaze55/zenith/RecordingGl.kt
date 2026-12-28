package io.github.lionblaze55.zenith

import io.github.lionblaze55.zenith.render.Gl
import java.nio.Buffer

/**
 * A pretend GPU: draws nothing, but remembers each draw call and the state it was made with.
 * Lets ordinary unit tests check the renderer without any graphics support.
 *
 * It also reads the shaders for the names of their uniforms. A real GPU quietly ignores a value sent
 * to a name that doesn't exist, so a typing mistake there just looks like a setting that does nothing.
 */
class RecordingGl : Gl {
    class Draw(val fragmentShader: String, val blend: Boolean, val blendSrc: Int, val blendDst: Int, val count: Int)

    val draws = ArrayList<Draw>()

    /** Names values were sent to that their shader doesn't have. */
    val unknownUniforms = LinkedHashSet<String>()

    /** Uniforms no value was ever sent to. */
    val unsetUniforms get() = programs.values.flatMap { p -> (p.uniforms - p.set).map { "$it in:\n${p.fragment}" } }

    private class Shaders(val vertex: String, val fragment: String) {
        val uniforms = UNIFORM.findAll(vertex + fragment).map { it.groupValues[1] }.toSet()
        val set = HashSet<String>()
    }

    private val shaders = HashMap<Int, String>()
    private val programs = HashMap<Int, Shaders>()
    private var program = 0
    private var blend = false
    private var src = Gl.ONE
    private var dst = 0
    private var next = 1

    override fun createShader(type: Int, source: String) = next++.also { shaders[it] = source }
    override fun createProgram(vertex: Int, fragment: Int) =
        next++.also { programs[it] = Shaders(shaders.getValue(vertex), shaders.getValue(fragment)) }

    /** Asked for just before the first value is sent. */
    override fun getUniformLocation(program: Int, name: String): Int {
        val p = programs.getValue(program)
        if (name in p.uniforms) p.set += name else unknownUniforms += name
        return 1
    }

    override fun useProgram(program: Int) { this.program = program }
    override fun genBuffer() = next++
    override fun bindBuffer(target: Int, buffer: Int) {}
    override fun bufferData(target: Int, size: Int, data: Buffer?, usage: Int) {}
    override fun bufferSubData(target: Int, offset: Int, size: Int, data: Buffer) {}
    override fun genVertexArray() = next++
    override fun bindVertexArray(vao: Int) {}
    override fun vertexAttribPointer(index: Int, size: Int, type: Int, normalized: Boolean, stride: Int, offset: Int) {}
    override fun enableVertexAttribArray(index: Int) {}
    override fun genTexture() = next++
    override fun bindTexture(target: Int, texture: Int) {}
    override fun activeTexture(unit: Int) {}
    override fun texImage2D(target: Int, level: Int, internalFormat: Int, width: Int, height: Int, format: Int, type: Int, data: Buffer?) {}
    override fun texSubImage2D(target: Int, level: Int, x: Int, y: Int, width: Int, height: Int, format: Int, type: Int, data: Buffer) {}
    override fun texParameteri(target: Int, name: Int, value: Int) {}
    override fun generateMipmap(target: Int) {}
    override fun pixelStorei(name: Int, value: Int) {}
    override fun deleteTexture(texture: Int) {}
    override fun uniform1f(location: Int, x: Float) {}
    override fun uniform2f(location: Int, x: Float, y: Float) {}
    override fun uniform3f(location: Int, x: Float, y: Float, z: Float) {}
    override fun uniform4f(location: Int, x: Float, y: Float, z: Float, w: Float) {}
    override fun uniform1i(location: Int, x: Int) {}
    override fun uniformMatrix3fv(location: Int, value: FloatArray) {}
    override fun viewport(x: Int, y: Int, width: Int, height: Int) {}
    override fun enable(cap: Int) { if (cap == Gl.BLEND) blend = true }
    override fun disable(cap: Int) { if (cap == Gl.BLEND) blend = false }
    override fun blendFunc(src: Int, dst: Int) { this.src = src; this.dst = dst }
    override fun drawArrays(mode: Int, first: Int, count: Int) {
        draws += Draw(programs.getValue(program).fragment, blend, src, dst, count)
    }
    override fun getInteger(name: Int) = 4096
    override fun maxPointSize() = 256f

    private companion object {
        val UNIFORM = Regex("""uniform\s+\w+\s+(\w+);""")
    }
}

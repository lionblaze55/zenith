/*
 * The renderer's GL calls on Android: straight through to android.opengl.GLES30.
 */
package io.github.lionblaze55.zenith.sky

import android.opengl.GLES30.*
import io.github.lionblaze55.zenith.render.Gl
import java.nio.Buffer

class AndroidGl : Gl {
    /** Android's GL returns numbers through an array. */
    private val one = IntArray(1)

    override fun createShader(type: Int, source: String): Int {
        val s = glCreateShader(type)
        glShaderSource(s, source)
        glCompileShader(s)
        glGetShaderiv(s, GL_COMPILE_STATUS, one, 0)
        check(one[0] != 0) { "shader didn't compile: ${glGetShaderInfoLog(s)}" }
        return s
    }

    override fun createProgram(vertex: Int, fragment: Int): Int {
        val p = glCreateProgram()
        glAttachShader(p, vertex)
        glAttachShader(p, fragment)
        glLinkProgram(p)
        glGetProgramiv(p, GL_LINK_STATUS, one, 0)
        check(one[0] != 0) { "program didn't link: ${glGetProgramInfoLog(p)}" }
        return p
    }

    override fun getUniformLocation(program: Int, name: String) = glGetUniformLocation(program, name)
    override fun useProgram(program: Int) = glUseProgram(program)
    override fun genBuffer(): Int {
        glGenBuffers(1, one, 0)
        return one[0]
    }
    override fun bindBuffer(target: Int, buffer: Int) = glBindBuffer(target, buffer)
    override fun bufferData(target: Int, size: Int, data: Buffer?, usage: Int) = glBufferData(target, size, data, usage)
    override fun bufferSubData(target: Int, offset: Int, size: Int, data: Buffer) = glBufferSubData(target, offset, size, data)
    override fun genVertexArray(): Int {
        glGenVertexArrays(1, one, 0)
        return one[0]
    }
    override fun bindVertexArray(vao: Int) = glBindVertexArray(vao)
    override fun vertexAttribPointer(index: Int, size: Int, type: Int, normalized: Boolean, stride: Int, offset: Int) =
        glVertexAttribPointer(index, size, type, normalized, stride, offset)
    override fun enableVertexAttribArray(index: Int) = glEnableVertexAttribArray(index)
    override fun genTexture(): Int {
        glGenTextures(1, one, 0)
        return one[0]
    }
    override fun bindTexture(target: Int, texture: Int) = glBindTexture(target, texture)
    override fun activeTexture(unit: Int) = glActiveTexture(unit)
    override fun texImage2D(target: Int, level: Int, internalFormat: Int, width: Int, height: Int, format: Int, type: Int, data: Buffer?) =
        glTexImage2D(target, level, internalFormat, width, height, 0, format, type, data)
    override fun texSubImage2D(target: Int, level: Int, x: Int, y: Int, width: Int, height: Int, format: Int, type: Int, data: Buffer) =
        glTexSubImage2D(target, level, x, y, width, height, format, type, data)
    override fun texParameteri(target: Int, name: Int, value: Int) = glTexParameteri(target, name, value)
    override fun generateMipmap(target: Int) = glGenerateMipmap(target)
    override fun pixelStorei(name: Int, value: Int) = glPixelStorei(name, value)
    override fun deleteTexture(texture: Int) = glDeleteTextures(1, intArrayOf(texture), 0)
    override fun uniform1f(location: Int, x: Float) = glUniform1f(location, x)
    override fun uniform2f(location: Int, x: Float, y: Float) = glUniform2f(location, x, y)
    override fun uniform3f(location: Int, x: Float, y: Float, z: Float) = glUniform3f(location, x, y, z)
    override fun uniform4f(location: Int, x: Float, y: Float, z: Float, w: Float) = glUniform4f(location, x, y, z, w)
    override fun uniform1i(location: Int, x: Int) = glUniform1i(location, x)
    override fun uniformMatrix3fv(location: Int, value: FloatArray) = glUniformMatrix3fv(location, 1, false, value, 0)
    override fun viewport(x: Int, y: Int, width: Int, height: Int) = glViewport(x, y, width, height)
    override fun enable(cap: Int) = glEnable(cap)
    override fun disable(cap: Int) = glDisable(cap)
    override fun blendFunc(src: Int, dst: Int) = glBlendFunc(src, dst)
    override fun drawArrays(mode: Int, first: Int, count: Int) = glDrawArrays(mode, first, count)
    override fun getInteger(name: Int): Int {
        glGetIntegerv(name, one, 0)
        return one[0]
    }
    override fun maxPointSize(): Float {
        val range = FloatArray(2)
        glGetFloatv(GL_ALIASED_POINT_SIZE_RANGE, range, 0)
        return range[1]
    }
}

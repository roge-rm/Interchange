package com.rm.interchange.map.gl

import org.lwjgl.opengl.GL11C
import org.lwjgl.opengl.GL12C
import org.lwjgl.opengl.GL13C
import org.lwjgl.opengl.GL14C
import org.lwjgl.opengl.GL15C
import org.lwjgl.opengl.GL20C
import org.lwjgl.opengl.GL30C
import org.lwjgl.opengl.GL31C
import org.lwjgl.opengl.GL33C
import org.lwjgl.opengl.GL41C
import org.lwjgl.opengl.GL42C

internal class DesktopGl : Gl {
    var screenFramebuffer = 0

    override fun glActiveTexture(texture: Int) = GL13C.glActiveTexture(texture)
    override fun glAttachShader(program: Int, shader: Int) = GL20C.glAttachShader(program, shader)
    override fun glBindBuffer(target: Int, buffer: Int) = GL15C.glBindBuffer(target, buffer)
    override fun glBindFramebuffer(target: Int, framebuffer: Int) = GL30C.glBindFramebuffer(target, if (framebuffer == 0) screenFramebuffer else framebuffer)
    override fun glBindSampler(unit: Int, sampler: Int) = GL33C.glBindSampler(unit, sampler)
    override fun glBindTexture(target: Int, texture: Int) = GL11C.glBindTexture(target, texture)
    override fun glBindVertexArray(array: Int) = GL30C.glBindVertexArray(array)
    override fun glBlendFunc(source: Int, destination: Int) = GL11C.glBlendFunc(source, destination)
    override fun glBlendFuncSeparate(srcRgb: Int, dstRgb: Int, srcAlpha: Int, dstAlpha: Int) = GL14C.glBlendFuncSeparate(srcRgb, dstRgb, srcAlpha, dstAlpha)
    override fun glBufferData(target: Int, bytes: Int, data: GlBytes?, usage: Int) {
        if (data == null) GL15C.glBufferData(target, bytes.toLong(), usage)
        else GL15C.glBufferData(target, data.buffer.duplicate().limit(data.buffer.position() + bytes), usage)
    }
    override fun glCheckFramebufferStatus(target: Int): Int = GL30C.glCheckFramebufferStatus(target)
    override fun glClear(mask: Int) = GL11C.glClear(mask)
    override fun glClearColor(red: Float, green: Float, blue: Float, alpha: Float) = GL11C.glClearColor(red, green, blue, alpha)
    override fun glClearDepthf(depth: Float) = GL41C.glClearDepthf(depth)
    override fun glColorMask(red: Boolean, green: Boolean, blue: Boolean, alpha: Boolean) = GL11C.glColorMask(red, green, blue, alpha)
    override fun glCompileShader(shader: Int) = GL20C.glCompileShader(shader)
    override fun glCreateProgram(): Int = GL20C.glCreateProgram()
    override fun glCreateShader(type: Int): Int = GL20C.glCreateShader(type)
    override fun glDeleteBuffers(count: Int, buffers: IntArray, offset: Int) { for (i in 0 until count) GL15C.glDeleteBuffers(buffers[offset + i]) }
    override fun glDeleteFramebuffers(count: Int, framebuffers: IntArray, offset: Int) { for (i in 0 until count) GL30C.glDeleteFramebuffers(framebuffers[offset + i]) }
    override fun glDeleteProgram(program: Int) = GL20C.glDeleteProgram(program)
    override fun glDeleteShader(shader: Int) = GL20C.glDeleteShader(shader)
    override fun glDeleteTextures(count: Int, textures: IntArray, offset: Int) { for (i in 0 until count) GL11C.glDeleteTextures(textures[offset + i]) }
    override fun glDeleteVertexArrays(count: Int, arrays: IntArray, offset: Int) { for (i in 0 until count) GL30C.glDeleteVertexArrays(arrays[offset + i]) }
    override fun glDepthFunc(func: Int) = GL11C.glDepthFunc(func)
    override fun glDepthMask(write: Boolean) = GL11C.glDepthMask(write)
    override fun glDisable(capability: Int) = GL11C.glDisable(capability)
    override fun glDrawArrays(mode: Int, first: Int, count: Int) = GL11C.glDrawArrays(mode, first, count)
    override fun glDrawArraysInstanced(mode: Int, first: Int, count: Int, instances: Int) = GL31C.glDrawArraysInstanced(mode, first, count, instances)
    override fun glDrawBuffers(count: Int, buffers: IntArray, offset: Int) = GL20C.glDrawBuffers(arraySlice(buffers, offset, count))
    override fun glEnable(capability: Int) = GL11C.glEnable(capability)
    override fun glEnableVertexAttribArray(index: Int) = GL20C.glEnableVertexAttribArray(index)
    override fun glFramebufferTexture2D(target: Int, attachment: Int, textureTarget: Int, texture: Int, level: Int) = GL30C.glFramebufferTexture2D(target, attachment, textureTarget, texture, level)
    override fun glFramebufferTextureLayer(target: Int, attachment: Int, texture: Int, level: Int, layer: Int) = GL30C.glFramebufferTextureLayer(target, attachment, texture, level, layer)
    override fun glGenBuffers(count: Int, buffers: IntArray, offset: Int) { for (i in 0 until count) buffers[offset + i] = GL15C.glGenBuffers() }
    override fun glGenFramebuffers(count: Int, framebuffers: IntArray, offset: Int) { for (i in 0 until count) framebuffers[offset + i] = GL30C.glGenFramebuffers() }
    override fun glGenSamplers(count: Int, samplers: IntArray, offset: Int) { for (i in 0 until count) samplers[offset + i] = GL33C.glGenSamplers() }
    override fun glGenTextures(count: Int, textures: IntArray, offset: Int) { for (i in 0 until count) textures[offset + i] = GL11C.glGenTextures() }
    override fun glGenVertexArrays(count: Int, arrays: IntArray, offset: Int) { for (i in 0 until count) arrays[offset + i] = GL30C.glGenVertexArrays() }
    override fun glGenerateMipmap(target: Int) = GL30C.glGenerateMipmap(target)
    override fun glGetError(): Int = GL11C.glGetError()
    override fun glGetIntegerv(name: Int, values: IntArray, offset: Int) { values[offset] = GL11C.glGetInteger(name) }
    override fun glGetProgramInfoLog(program: Int): String = GL20C.glGetProgramInfoLog(program)
    override fun glGetProgramiv(program: Int, name: Int, values: IntArray, offset: Int) { values[offset] = GL20C.glGetProgrami(program, name) }
    override fun glGetShaderInfoLog(shader: Int): String = GL20C.glGetShaderInfoLog(shader)
    override fun glGetShaderiv(shader: Int, name: Int, values: IntArray, offset: Int) { values[offset] = GL20C.glGetShaderi(shader, name) }
    override fun glGetUniformLocation(program: Int, name: String): Int = GL20C.glGetUniformLocation(program, name)
    override fun glLinkProgram(program: Int) = GL20C.glLinkProgram(program)
    override fun glPixelStorei(name: Int, value: Int) = GL11C.glPixelStorei(name, value)
    override fun glSamplerParameteri(sampler: Int, name: Int, value: Int) = GL33C.glSamplerParameteri(sampler, name, value)
    override fun glShaderSource(shader: Int, source: String) = GL20C.glShaderSource(shader, desktopShader(source))
    override fun glTexImage2D(target: Int, level: Int, internalFormat: Int, width: Int, height: Int, border: Int, format: Int, type: Int, pixels: GlBytes?) = GL11C.glTexImage2D(target, level, internalFormat, width, height, border, format, type, pixels?.buffer)
    override fun glTexParameteri(target: Int, name: Int, value: Int) = GL11C.glTexParameteri(target, name, value)
    override fun glTexStorage2D(target: Int, levels: Int, format: Int, width: Int, height: Int) = GL42C.glTexStorage2D(target, levels, format, width, height)
    override fun glTexStorage3D(target: Int, levels: Int, format: Int, width: Int, height: Int, depth: Int) = GL42C.glTexStorage3D(target, levels, format, width, height, depth)
    override fun glTexSubImage2D(target: Int, level: Int, x: Int, y: Int, width: Int, height: Int, format: Int, type: Int, pixels: GlBytes) = GL11C.glTexSubImage2D(target, level, x, y, width, height, format, type, pixels.buffer)
    override fun glTexSubImage3D(target: Int, level: Int, x: Int, y: Int, z: Int, width: Int, height: Int, depth: Int, format: Int, type: Int, pixels: GlBytes) = GL12C.glTexSubImage3D(target, level, x, y, z, width, height, depth, format, type, pixels.buffer)
    override fun glUniform1f(location: Int, x: Float) = GL20C.glUniform1f(location, x)
    override fun glUniform1i(location: Int, x: Int) = GL20C.glUniform1i(location, x)
    override fun glUniform1iv(location: Int, count: Int, values: IntArray, offset: Int) = GL20C.glUniform1iv(location, arraySlice(values, offset, count))
    override fun glUniform2f(location: Int, x: Float, y: Float) = GL20C.glUniform2f(location, x, y)
    override fun glUniform3i(location: Int, x: Int, y: Int, z: Int) = GL20C.glUniform3i(location, x, y, z)
    override fun glUniform4f(location: Int, x: Float, y: Float, z: Float, w: Float) = GL20C.glUniform4f(location, x, y, z, w)
    override fun glUniform4fv(location: Int, count: Int, values: FloatArray, offset: Int) = GL20C.glUniform4fv(location, if (offset == 0 && count * 4 == values.size) values else values.copyOfRange(offset, offset + count * 4))
    override fun glUseProgram(program: Int) = GL20C.glUseProgram(program)
    override fun glVertexAttribDivisor(index: Int, divisor: Int) = GL33C.glVertexAttribDivisor(index, divisor)
    override fun glVertexAttribIPointer(index: Int, size: Int, type: Int, stride: Int, offset: Int) = GL30C.glVertexAttribIPointer(index, size, type, stride, offset.toLong())
    override fun glVertexAttribPointer(index: Int, size: Int, type: Int, normalized: Boolean, stride: Int, offset: Int) = GL20C.glVertexAttribPointer(index, size, type, normalized, stride, offset.toLong())
    override fun glViewport(x: Int, y: Int, width: Int, height: Int) = GL11C.glViewport(x, y, width, height)

    private fun arraySlice(values: IntArray, offset: Int, count: Int): IntArray =
        if (offset == 0 && count == values.size) values else values.copyOfRange(offset, offset + count)

    private fun desktopShader(source: String): String =
        source.replace("#version 300 es", "#version 420 core")
            .replace(Regex("(?m)^precision[^;]*;"), "")
            .replace(Regex("\\b(lowp|mediump|highp) +"), "")
}

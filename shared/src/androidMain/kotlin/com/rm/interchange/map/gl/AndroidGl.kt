package com.rm.interchange.map.gl

import android.graphics.Bitmap
import android.opengl.GLES30
import android.opengl.GLUtils
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap

internal object AndroidGl : Gl {
    override fun glActiveTexture(texture: Int) = GLES30.glActiveTexture(texture)
    override fun glAttachShader(program: Int, shader: Int) = GLES30.glAttachShader(program, shader)
    override fun glBindBuffer(target: Int, buffer: Int) = GLES30.glBindBuffer(target, buffer)
    override fun glBindFramebuffer(target: Int, framebuffer: Int) = GLES30.glBindFramebuffer(target, framebuffer)
    override fun glBindSampler(unit: Int, sampler: Int) = GLES30.glBindSampler(unit, sampler)
    override fun glBindTexture(target: Int, texture: Int) = GLES30.glBindTexture(target, texture)
    override fun glBindVertexArray(array: Int) = GLES30.glBindVertexArray(array)
    override fun glBlendFunc(source: Int, destination: Int) = GLES30.glBlendFunc(source, destination)
    override fun glBlendFuncSeparate(srcRgb: Int, dstRgb: Int, srcAlpha: Int, dstAlpha: Int) = GLES30.glBlendFuncSeparate(srcRgb, dstRgb, srcAlpha, dstAlpha)
    override fun glBufferData(target: Int, bytes: Int, data: GlBytes?, usage: Int) = GLES30.glBufferData(target, bytes, data?.buffer, usage)
    override fun glCheckFramebufferStatus(target: Int): Int = GLES30.glCheckFramebufferStatus(target)
    override fun glClear(mask: Int) = GLES30.glClear(mask)
    override fun glClearColor(red: Float, green: Float, blue: Float, alpha: Float) = GLES30.glClearColor(red, green, blue, alpha)
    override fun glClearDepthf(depth: Float) = GLES30.glClearDepthf(depth)
    override fun glColorMask(red: Boolean, green: Boolean, blue: Boolean, alpha: Boolean) = GLES30.glColorMask(red, green, blue, alpha)
    override fun glCompileShader(shader: Int) = GLES30.glCompileShader(shader)
    override fun glCreateProgram(): Int = GLES30.glCreateProgram()
    override fun glCreateShader(type: Int): Int = GLES30.glCreateShader(type)
    override fun glDeleteBuffers(count: Int, buffers: IntArray, offset: Int) = GLES30.glDeleteBuffers(count, buffers, offset)
    override fun glDeleteFramebuffers(count: Int, framebuffers: IntArray, offset: Int) = GLES30.glDeleteFramebuffers(count, framebuffers, offset)
    override fun glDeleteProgram(program: Int) = GLES30.glDeleteProgram(program)
    override fun glDeleteShader(shader: Int) = GLES30.glDeleteShader(shader)
    override fun glDeleteTextures(count: Int, textures: IntArray, offset: Int) = GLES30.glDeleteTextures(count, textures, offset)
    override fun glDeleteVertexArrays(count: Int, arrays: IntArray, offset: Int) = GLES30.glDeleteVertexArrays(count, arrays, offset)
    override fun glDepthFunc(func: Int) = GLES30.glDepthFunc(func)
    override fun glDepthMask(write: Boolean) = GLES30.glDepthMask(write)
    override fun glDisable(capability: Int) = GLES30.glDisable(capability)
    override fun glDrawArrays(mode: Int, first: Int, count: Int) = GLES30.glDrawArrays(mode, first, count)
    override fun glDrawArraysInstanced(mode: Int, first: Int, count: Int, instances: Int) = GLES30.glDrawArraysInstanced(mode, first, count, instances)
    override fun glDrawBuffers(count: Int, buffers: IntArray, offset: Int) = GLES30.glDrawBuffers(count, buffers, offset)
    override fun glEnable(capability: Int) = GLES30.glEnable(capability)
    override fun glEnableVertexAttribArray(index: Int) = GLES30.glEnableVertexAttribArray(index)
    override fun glFramebufferTexture2D(target: Int, attachment: Int, textureTarget: Int, texture: Int, level: Int) = GLES30.glFramebufferTexture2D(target, attachment, textureTarget, texture, level)
    override fun glFramebufferTextureLayer(target: Int, attachment: Int, texture: Int, level: Int, layer: Int) = GLES30.glFramebufferTextureLayer(target, attachment, texture, level, layer)
    override fun glGenBuffers(count: Int, buffers: IntArray, offset: Int) = GLES30.glGenBuffers(count, buffers, offset)
    override fun glGenFramebuffers(count: Int, framebuffers: IntArray, offset: Int) = GLES30.glGenFramebuffers(count, framebuffers, offset)
    override fun glGenSamplers(count: Int, samplers: IntArray, offset: Int) = GLES30.glGenSamplers(count, samplers, offset)
    override fun glGenTextures(count: Int, textures: IntArray, offset: Int) = GLES30.glGenTextures(count, textures, offset)
    override fun glGenVertexArrays(count: Int, arrays: IntArray, offset: Int) = GLES30.glGenVertexArrays(count, arrays, offset)
    override fun glGenerateMipmap(target: Int) = GLES30.glGenerateMipmap(target)
    override fun glGetError(): Int = GLES30.glGetError()
    override fun glGetIntegerv(name: Int, values: IntArray, offset: Int) = GLES30.glGetIntegerv(name, values, offset)
    override fun glGetProgramInfoLog(program: Int): String = GLES30.glGetProgramInfoLog(program)
    override fun glGetProgramiv(program: Int, name: Int, values: IntArray, offset: Int) = GLES30.glGetProgramiv(program, name, values, offset)
    override fun glGetShaderInfoLog(shader: Int): String = GLES30.glGetShaderInfoLog(shader)
    override fun glGetShaderiv(shader: Int, name: Int, values: IntArray, offset: Int) = GLES30.glGetShaderiv(shader, name, values, offset)
    override fun glGetUniformLocation(program: Int, name: String): Int = GLES30.glGetUniformLocation(program, name)
    override fun glLinkProgram(program: Int) = GLES30.glLinkProgram(program)
    override fun glPixelStorei(name: Int, value: Int) = GLES30.glPixelStorei(name, value)
    override fun glSamplerParameteri(sampler: Int, name: Int, value: Int) = GLES30.glSamplerParameteri(sampler, name, value)
    override fun glShaderSource(shader: Int, source: String) = GLES30.glShaderSource(shader, source)
    override fun glTexImage2D(target: Int, level: Int, internalFormat: Int, width: Int, height: Int, border: Int, format: Int, type: Int, pixels: GlBytes?) = GLES30.glTexImage2D(target, level, internalFormat, width, height, border, format, type, pixels?.buffer)
    override fun glTexParameteri(target: Int, name: Int, value: Int) = GLES30.glTexParameteri(target, name, value)
    override fun glTexStorage2D(target: Int, levels: Int, format: Int, width: Int, height: Int) = GLES30.glTexStorage2D(target, levels, format, width, height)
    override fun glTexStorage3D(target: Int, levels: Int, format: Int, width: Int, height: Int, depth: Int) = GLES30.glTexStorage3D(target, levels, format, width, height, depth)
    override fun glTexSubImage2D(target: Int, level: Int, x: Int, y: Int, width: Int, height: Int, format: Int, type: Int, pixels: GlBytes) = GLES30.glTexSubImage2D(target, level, x, y, width, height, format, type, pixels.buffer)
    override fun glTexSubImage3D(target: Int, level: Int, x: Int, y: Int, z: Int, width: Int, height: Int, depth: Int, format: Int, type: Int, pixels: GlBytes) = GLES30.glTexSubImage3D(target, level, x, y, z, width, height, depth, format, type, pixels.buffer)
    override fun glUniform1f(location: Int, x: Float) = GLES30.glUniform1f(location, x)
    override fun glUniform1i(location: Int, x: Int) = GLES30.glUniform1i(location, x)
    override fun glUniform1iv(location: Int, count: Int, values: IntArray, offset: Int) = GLES30.glUniform1iv(location, count, values, offset)
    override fun glUniform2f(location: Int, x: Float, y: Float) = GLES30.glUniform2f(location, x, y)
    override fun glUniform3i(location: Int, x: Int, y: Int, z: Int) = GLES30.glUniform3i(location, x, y, z)
    override fun glUniform4f(location: Int, x: Float, y: Float, z: Float, w: Float) = GLES30.glUniform4f(location, x, y, z, w)
    override fun glUniform4fv(location: Int, count: Int, values: FloatArray, offset: Int) = GLES30.glUniform4fv(location, count, values, offset)
    override fun glUseProgram(program: Int) = GLES30.glUseProgram(program)
    override fun glVertexAttribDivisor(index: Int, divisor: Int) = GLES30.glVertexAttribDivisor(index, divisor)
    override fun glVertexAttribIPointer(index: Int, size: Int, type: Int, stride: Int, offset: Int) = GLES30.glVertexAttribIPointer(index, size, type, stride, offset)
    override fun glVertexAttribPointer(index: Int, size: Int, type: Int, normalized: Boolean, stride: Int, offset: Int) = GLES30.glVertexAttribPointer(index, size, type, normalized, stride, offset)
    override fun glViewport(x: Int, y: Int, width: Int, height: Int) = GLES30.glViewport(x, y, width, height)

    override fun uploadImage(image: ImageBitmap, srcX: Int, srcY: Int, width: Int, height: Int, x: Int, y: Int, allocate: Boolean): Boolean {
        val bitmap = image.asAndroidBitmap()
        if (bitmap.config != Bitmap.Config.ARGB_8888 || !bitmap.isPremultiplied) return false
        val part = if (srcX == 0 && srcY == 0 && width == bitmap.width && height == bitmap.height) bitmap
        else Bitmap.createBitmap(bitmap, srcX, srcY, width, height)
        try {
            if (allocate) GLUtils.texImage2D(GL_TEXTURE_2D, 0, part, 0)
            else GLUtils.texSubImage2D(GL_TEXTURE_2D, 0, x, y, part)
        } finally {
            if (part !== bitmap) part.recycle()
        }
        return true
    }
}

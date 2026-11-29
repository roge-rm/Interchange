package com.rm.interchange.map.gl

import androidx.compose.ui.graphics.ImageBitmap

/** The GL calls shared by the map's OpenGL ES, desktop and WebGL renderers. */
internal interface Gl {
    fun glActiveTexture(texture: Int)
    fun glAttachShader(program: Int, shader: Int)
    fun glBindBuffer(target: Int, buffer: Int)
    fun glBindFramebuffer(target: Int, framebuffer: Int)
    fun glBindSampler(unit: Int, sampler: Int)
    fun glBindTexture(target: Int, texture: Int)
    fun glBindVertexArray(array: Int)
    fun glBlendFunc(source: Int, destination: Int)
    fun glBlendFuncSeparate(srcRgb: Int, dstRgb: Int, srcAlpha: Int, dstAlpha: Int)
    fun glBufferData(target: Int, bytes: Int, data: GlBytes?, usage: Int)
    fun glCheckFramebufferStatus(target: Int): Int
    fun glClear(mask: Int)
    fun glClearColor(red: Float, green: Float, blue: Float, alpha: Float)
    fun glClearDepthf(depth: Float)
    fun glColorMask(red: Boolean, green: Boolean, blue: Boolean, alpha: Boolean)
    fun glCompileShader(shader: Int)
    fun glCreateProgram(): Int
    fun glCreateShader(type: Int): Int
    fun glDeleteBuffers(count: Int, buffers: IntArray, offset: Int)
    fun glDeleteFramebuffers(count: Int, framebuffers: IntArray, offset: Int)
    fun glDeleteProgram(program: Int)
    fun glDeleteShader(shader: Int)
    fun glDeleteTextures(count: Int, textures: IntArray, offset: Int)
    fun glDeleteVertexArrays(count: Int, arrays: IntArray, offset: Int)
    fun glDepthFunc(func: Int)
    fun glDepthMask(write: Boolean)
    fun glDisable(capability: Int)
    fun glDrawArrays(mode: Int, first: Int, count: Int)
    fun glDrawArraysInstanced(mode: Int, first: Int, count: Int, instances: Int)
    fun glDrawBuffers(count: Int, buffers: IntArray, offset: Int)
    fun glEnable(capability: Int)
    fun glEnableVertexAttribArray(index: Int)
    fun glFramebufferTexture2D(target: Int, attachment: Int, textureTarget: Int, texture: Int, level: Int)
    fun glFramebufferTextureLayer(target: Int, attachment: Int, texture: Int, level: Int, layer: Int)
    fun glGenBuffers(count: Int, buffers: IntArray, offset: Int)
    fun glGenFramebuffers(count: Int, framebuffers: IntArray, offset: Int)
    fun glGenSamplers(count: Int, samplers: IntArray, offset: Int)
    fun glGenTextures(count: Int, textures: IntArray, offset: Int)
    fun glGenVertexArrays(count: Int, arrays: IntArray, offset: Int)
    fun glGenerateMipmap(target: Int)
    fun glGetError(): Int
    fun glGetIntegerv(name: Int, values: IntArray, offset: Int)
    fun glGetProgramInfoLog(program: Int): String
    fun glGetProgramiv(program: Int, name: Int, values: IntArray, offset: Int)
    fun glGetShaderInfoLog(shader: Int): String
    fun glGetShaderiv(shader: Int, name: Int, values: IntArray, offset: Int)
    fun glGetUniformLocation(program: Int, name: String): Int
    fun glLinkProgram(program: Int)
    fun glPixelStorei(name: Int, value: Int)
    fun glSamplerParameteri(sampler: Int, name: Int, value: Int)
    fun glShaderSource(shader: Int, source: String)
    fun glTexImage2D(target: Int, level: Int, internalFormat: Int, width: Int, height: Int, border: Int, format: Int, type: Int, pixels: GlBytes?)
    fun glTexParameteri(target: Int, name: Int, value: Int)
    fun glTexStorage2D(target: Int, levels: Int, format: Int, width: Int, height: Int)
    fun glTexStorage3D(target: Int, levels: Int, format: Int, width: Int, height: Int, depth: Int)
    fun glTexSubImage2D(target: Int, level: Int, x: Int, y: Int, width: Int, height: Int, format: Int, type: Int, pixels: GlBytes)
    fun glTexSubImage3D(target: Int, level: Int, x: Int, y: Int, z: Int, width: Int, height: Int, depth: Int, format: Int, type: Int, pixels: GlBytes)
    fun glUniform1f(location: Int, x: Float)
    fun glUniform1i(location: Int, x: Int)
    fun glUniform1iv(location: Int, count: Int, values: IntArray, offset: Int)
    fun glUniform2f(location: Int, x: Float, y: Float)
    fun glUniform3i(location: Int, x: Int, y: Int, z: Int)
    fun glUniform4f(location: Int, x: Float, y: Float, z: Float, w: Float)
    fun glUniform4fv(location: Int, count: Int, values: FloatArray, offset: Int)
    fun glUseProgram(program: Int)
    fun glVertexAttribDivisor(index: Int, divisor: Int)
    fun glVertexAttribIPointer(index: Int, size: Int, type: Int, stride: Int, offset: Int)
    fun glVertexAttribPointer(index: Int, size: Int, type: Int, normalized: Boolean, stride: Int, offset: Int)
    fun glViewport(x: Int, y: Int, width: Int, height: Int)

    /** Uploads a premultiplied image directly when the platform can read it without conversion. */
    fun uploadImage(image: ImageBitmap, srcX: Int, srcY: Int, width: Int, height: Int, x: Int, y: Int, allocate: Boolean): Boolean = false
}

/** A reusable upload buffer for bytes and 32-bit attributes. Writes of ints and floats leave the byte cursor alone. */
internal expect class GlBytes(capacity: Int) {
    fun capacity(): Int
    fun clear()
    fun flip()
    fun position(): Int
    fun position(value: Int)
    fun limit(value: Int)
    fun put(data: ByteArray, offset: Int = 0, count: Int = data.size - offset): GlBytes
    fun putInts(data: IntArray, offset: Int = 0, count: Int = data.size - offset, at: Int = 0)
    fun putFloats(data: FloatArray, offset: Int = 0, count: Int = data.size - offset)
}

internal const val GL_ALWAYS = 0x0207
internal const val GL_ARRAY_BUFFER = 0x8892
internal const val GL_BLEND = 0x0be2
internal const val GL_CLAMP_TO_EDGE = 0x812f
internal const val GL_COLOR_ATTACHMENT0 = 0x8ce0
internal const val GL_COLOR_ATTACHMENT1 = 0x8ce1
internal const val GL_COLOR_BUFFER_BIT = 0x4000
internal const val GL_COMPILE_STATUS = 0x8b81
internal const val GL_CULL_FACE = 0x0b44
internal const val GL_DEPTH_BUFFER_BIT = 0x0100
internal const val GL_DEPTH_TEST = 0x0b71
internal const val GL_FLOAT = 0x1406
internal const val GL_FRAGMENT_SHADER = 0x8b30
internal const val GL_FRAMEBUFFER = 0x8d40
internal const val GL_FRAMEBUFFER_COMPLETE = 0x8cd5
internal const val GL_GREATER = 0x0204
internal const val GL_INT = 0x1404
internal const val GL_LINEAR = 0x2601
internal const val GL_LINEAR_MIPMAP_LINEAR = 0x2703
internal const val GL_LINK_STATUS = 0x8b82
internal const val GL_MAX_ARRAY_TEXTURE_LAYERS = 0x88ff
internal const val GL_MAX_TEXTURE_SIZE = 0x0d33
internal const val GL_NEAREST = 0x2600
internal const val GL_NEAREST_MIPMAP_NEAREST = 0x2700
internal const val GL_NO_ERROR = 0x0000
internal const val GL_ONE = 0x0001
internal const val GL_ONE_MINUS_SRC_ALPHA = 0x0303
internal const val GL_R8 = 0x8229
internal const val GL_R8UI = 0x8232
internal const val GL_RED = 0x1903
internal const val GL_RED_INTEGER = 0x8d94
internal const val GL_REPEAT = 0x2901
internal const val GL_RGBA = 0x1908
internal const val GL_RGBA32F = 0x8814
internal const val GL_RGBA32I = 0x8d82
internal const val GL_RGBA8 = 0x8058
internal const val GL_RGBA8UI = 0x8d7c
internal const val GL_RGBA_INTEGER = 0x8d99
internal const val GL_STATIC_DRAW = 0x88e4
internal const val GL_STREAM_DRAW = 0x88e0
internal const val GL_TEXTURE0 = 0x84c0
internal const val GL_TEXTURE1 = 0x84c1
internal const val GL_TEXTURE2 = 0x84c2
internal const val GL_TEXTURE3 = 0x84c3
internal const val GL_TEXTURE4 = 0x84c4
internal const val GL_TEXTURE5 = 0x84c5
internal const val GL_TEXTURE6 = 0x84c6
internal const val GL_TEXTURE8 = 0x84c8
internal const val GL_TEXTURE_2D = 0x0de1
internal const val GL_TEXTURE_2D_ARRAY = 0x8c1a
internal const val GL_TEXTURE_MAG_FILTER = 0x2800
internal const val GL_TEXTURE_MIN_FILTER = 0x2801
internal const val GL_TEXTURE_WRAP_S = 0x2802
internal const val GL_TEXTURE_WRAP_T = 0x2803
internal const val GL_TRIANGLE_STRIP = 0x0005
internal const val GL_UNPACK_ALIGNMENT = 0x0cf5
internal const val GL_UNSIGNED_BYTE = 0x1401
internal const val GL_UNSIGNED_INT = 0x1405
internal const val GL_VERTEX_SHADER = 0x8b31
internal const val GL_ZERO = 0x0000

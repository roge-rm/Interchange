package com.rm.interchange.map.gl

/** WebGL objects have no integer names, so the renderer keeps names in this context. */
internal class WebGl(private val gl: JsAny) : Gl {
    private var nextId = 1
    private val objects = HashMap<Int, JsAny>()
    private val uniforms = HashMap<Int, MutableMap<String, Int>>()

    private fun id(obj: JsAny?): Int {
        if (obj == null) return 0
        return nextId++.also { objects[it] = obj }
    }

    fun lost() {
        objects.clear()
        uniforms.clear()
    }

    override fun glActiveTexture(texture: Int) = activeTexture(gl, texture)

    override fun glAttachShader(program: Int, shader: Int) = attachShader(gl, objects[program], objects[shader])

    override fun glBindBuffer(target: Int, buffer: Int) = bindBuffer(gl, target, objects[buffer])

    override fun glBindFramebuffer(target: Int, framebuffer: Int) = bindFramebuffer(gl, target, objects[framebuffer])

    override fun glBindSampler(unit: Int, sampler: Int) = bindSampler(gl, unit, objects[sampler])

    override fun glBindTexture(target: Int, texture: Int) = bindTexture(gl, target, objects[texture])

    override fun glBindVertexArray(array: Int) = bindVertexArray(gl, objects[array])

    override fun glBlendFunc(source: Int, destination: Int) = blendFunc(gl, source, destination)

    override fun glBlendFuncSeparate(srcRgb: Int, dstRgb: Int, srcAlpha: Int, dstAlpha: Int) = blendFuncSeparate(gl, srcRgb, dstRgb, srcAlpha, dstAlpha)

    override fun glBufferData(target: Int, bytes: Int, data: GlBytes?, usage: Int) {
        if (data == null) allocateBuffer(gl, target, bytes, usage)
        else setBuffer(gl, target, data.view(bytes = bytes), usage)
    }

    override fun glCheckFramebufferStatus(target: Int): Int = checkFramebufferStatus(gl, target)

    override fun glClear(mask: Int) = clear(gl, mask)

    override fun glClearColor(red: Float, green: Float, blue: Float, alpha: Float) = clearColor(gl, red, green, blue, alpha)

    override fun glClearDepthf(depth: Float) = clearDepthf(gl, depth)

    override fun glColorMask(red: Boolean, green: Boolean, blue: Boolean, alpha: Boolean) = colorMask(gl, red, green, blue, alpha)

    override fun glCompileShader(shader: Int) = compileShader(gl, objects[shader])

    override fun glCreateProgram(): Int = id(createProgram(gl))

    override fun glCreateShader(type: Int): Int = id(createShader(gl, type))

    override fun glDeleteBuffers(count: Int, buffers: IntArray, offset: Int) {
        for (i in offset until offset + count) objects.remove(buffers[i])?.let { deleteBuffer(gl, it) }
    }

    override fun glDeleteFramebuffers(count: Int, framebuffers: IntArray, offset: Int) {
        for (i in offset until offset + count) objects.remove(framebuffers[i])?.let { deleteFramebuffer(gl, it) }
    }

    override fun glDeleteProgram(program: Int) {
        uniforms.remove(program)?.values?.forEach { objects.remove(it) }
        objects.remove(program)?.let { deleteProgram(gl, it) }
    }

    override fun glDeleteShader(shader: Int) {
        objects.remove(shader)?.let { deleteShader(gl, it) }
    }

    override fun glDeleteTextures(count: Int, textures: IntArray, offset: Int) {
        for (i in offset until offset + count) objects.remove(textures[i])?.let { deleteTexture(gl, it) }
    }

    override fun glDeleteVertexArrays(count: Int, arrays: IntArray, offset: Int) {
        for (i in offset until offset + count) objects.remove(arrays[i])?.let { deleteVertexArray(gl, it) }
    }

    override fun glDepthFunc(func: Int) = depthFunc(gl, func)

    override fun glDepthMask(write: Boolean) = depthMask(gl, write)

    override fun glDisable(capability: Int) = disable(gl, capability)

    override fun glDrawArrays(mode: Int, first: Int, count: Int) = drawArrays(gl, mode, first, count)

    override fun glDrawArraysInstanced(mode: Int, first: Int, count: Int, instances: Int) = drawArraysInstanced(gl, mode, first, count, instances)

    override fun glDrawBuffers(count: Int, buffers: IntArray, offset: Int) = drawBuffers(gl, ints(buffers, offset, count))

    override fun glEnable(capability: Int) = enable(gl, capability)

    override fun glEnableVertexAttribArray(index: Int) = enableVertexAttribArray(gl, index)

    override fun glFramebufferTexture2D(target: Int, attachment: Int, textureTarget: Int, texture: Int, level: Int) = framebufferTexture2D(gl, target, attachment, textureTarget, objects[texture], level)

    override fun glFramebufferTextureLayer(target: Int, attachment: Int, texture: Int, level: Int, layer: Int) = framebufferTextureLayer(gl, target, attachment, objects[texture], level, layer)

    override fun glGenBuffers(count: Int, buffers: IntArray, offset: Int) {
        for (i in offset until offset + count) buffers[i] = id(createBuffer(gl))
    }

    override fun glGenFramebuffers(count: Int, framebuffers: IntArray, offset: Int) {
        for (i in offset until offset + count) framebuffers[i] = id(createFramebuffer(gl))
    }

    override fun glGenSamplers(count: Int, samplers: IntArray, offset: Int) {
        for (i in offset until offset + count) samplers[i] = id(createSampler(gl))
    }

    override fun glGenTextures(count: Int, textures: IntArray, offset: Int) {
        for (i in offset until offset + count) textures[i] = id(createTexture(gl))
    }

    override fun glGenVertexArrays(count: Int, arrays: IntArray, offset: Int) {
        for (i in offset until offset + count) arrays[i] = id(createVertexArray(gl))
    }

    override fun glGenerateMipmap(target: Int) = generateMipmap(gl, target)

    override fun glGetError(): Int = getError(gl)

    override fun glGetIntegerv(name: Int, values: IntArray, offset: Int) {
        values[offset] = getIntegerv(gl, name)
    }

    override fun glGetProgramInfoLog(program: Int): String = getProgramInfoLog(gl, objects[program])

    override fun glGetProgramiv(program: Int, name: Int, values: IntArray, offset: Int) {
        values[offset] = getProgramiv(gl, objects[program], name)
    }

    override fun glGetShaderInfoLog(shader: Int): String = getShaderInfoLog(gl, objects[shader])

    override fun glGetShaderiv(shader: Int, name: Int, values: IntArray, offset: Int) {
        values[offset] = getShaderiv(gl, objects[shader], name)
    }

    override fun glGetUniformLocation(program: Int, name: String): Int = uniforms.getOrPut(program) { HashMap() }.getOrPut(name) {
        id(getUniformLocation(gl, objects[program], name))
    }

    override fun glLinkProgram(program: Int) = linkProgram(gl, objects[program])

    override fun glPixelStorei(name: Int, value: Int) = pixelStorei(gl, name, value)

    override fun glSamplerParameteri(sampler: Int, name: Int, value: Int) = samplerParameteri(gl, objects[sampler], name, value)

    override fun glShaderSource(shader: Int, source: String) = shaderSource(gl, objects[shader], source)

    override fun glTexImage2D(target: Int, level: Int, internalFormat: Int, width: Int, height: Int, border: Int, format: Int, type: Int, pixels: GlBytes?) = texImage2D(gl, target, level, internalFormat, width, height, border, format, type, pixels?.view(type))

    override fun glTexParameteri(target: Int, name: Int, value: Int) = texParameteri(gl, target, name, value)

    override fun glTexStorage2D(target: Int, levels: Int, format: Int, width: Int, height: Int) = texStorage2D(gl, target, levels, format, width, height)

    override fun glTexStorage3D(target: Int, levels: Int, format: Int, width: Int, height: Int, depth: Int) = texStorage3D(gl, target, levels, format, width, height, depth)

    override fun glTexSubImage2D(target: Int, level: Int, x: Int, y: Int, width: Int, height: Int, format: Int, type: Int, pixels: GlBytes) = texSubImage2D(gl, target, level, x, y, width, height, format, type, pixels.view(type))

    override fun glTexSubImage3D(target: Int, level: Int, x: Int, y: Int, z: Int, width: Int, height: Int, depth: Int, format: Int, type: Int, pixels: GlBytes) = texSubImage3D(gl, target, level, x, y, z, width, height, depth, format, type, pixels.view(type))

    override fun glUniform1f(location: Int, x: Float) = uniform1f(gl, objects[location], x)

    override fun glUniform1i(location: Int, x: Int) = uniform1i(gl, objects[location], x)

    override fun glUniform1iv(location: Int, count: Int, values: IntArray, offset: Int) = uniform1iv(gl, objects[location], ints(values, offset, count))

    override fun glUniform2f(location: Int, x: Float, y: Float) = uniform2f(gl, objects[location], x, y)

    override fun glUniform3i(location: Int, x: Int, y: Int, z: Int) = uniform3i(gl, objects[location], x, y, z)

    override fun glUniform4f(location: Int, x: Float, y: Float, z: Float, w: Float) = uniform4f(gl, objects[location], x, y, z, w)

    override fun glUniform4fv(location: Int, count: Int, values: FloatArray, offset: Int) = uniform4fv(gl, objects[location], floats(values, offset, count * 4))

    override fun glUseProgram(program: Int) = useProgram(gl, objects[program])

    override fun glVertexAttribDivisor(index: Int, divisor: Int) = vertexAttribDivisor(gl, index, divisor)

    override fun glVertexAttribIPointer(index: Int, size: Int, type: Int, stride: Int, offset: Int) = vertexAttribIPointer(gl, index, size, type, stride, offset)

    override fun glVertexAttribPointer(index: Int, size: Int, type: Int, normalized: Boolean, stride: Int, offset: Int) = vertexAttribPointer(gl, index, size, type, normalized, stride, offset)

    override fun glViewport(x: Int, y: Int, width: Int, height: Int) = viewport(gl, x, y, width, height)
}

private fun ints(values: IntArray, offset: Int, count: Int): JsAny {
    val buffer = GlBytes(count * 4)
    buffer.putInts(values, offset, count)
    return buffer.view(GL_INT)
}

private fun floats(values: FloatArray, offset: Int, count: Int): JsAny {
    val buffer = GlBytes(count * 4)
    buffer.putFloats(values, offset, count)
    return buffer.view(GL_FLOAT)
}
private fun activeTexture(gl: JsAny, texture: Int): Unit = js("gl.activeTexture(texture)")
private fun attachShader(gl: JsAny, program: JsAny?, shader: JsAny?): Unit = js("gl.attachShader(program, shader)")
private fun bindBuffer(gl: JsAny, target: Int, buffer: JsAny?): Unit = js("gl.bindBuffer(target, buffer)")
private fun bindFramebuffer(gl: JsAny, target: Int, framebuffer: JsAny?): Unit = js("gl.bindFramebuffer(target, framebuffer)")
private fun bindSampler(gl: JsAny, unit: Int, sampler: JsAny?): Unit = js("gl.bindSampler(unit, sampler)")
private fun bindTexture(gl: JsAny, target: Int, texture: JsAny?): Unit = js("gl.bindTexture(target, texture)")
private fun bindVertexArray(gl: JsAny, array: JsAny?): Unit = js("gl.bindVertexArray(array)")
private fun blendFunc(gl: JsAny, source: Int, destination: Int): Unit = js("gl.blendFunc(source, destination)")
private fun blendFuncSeparate(gl: JsAny, srcRgb: Int, dstRgb: Int, srcAlpha: Int, dstAlpha: Int): Unit = js("gl.blendFuncSeparate(srcRgb, dstRgb, srcAlpha, dstAlpha)")
private fun allocateBuffer(gl: JsAny, target: Int, bytes: Int, usage: Int): Unit = js("gl.bufferData(target, bytes, usage)")
private fun setBuffer(gl: JsAny, target: Int, data: JsAny, usage: Int): Unit = js("gl.bufferData(target, data, usage)")
private fun checkFramebufferStatus(gl: JsAny, target: Int): Int = js("gl.checkFramebufferStatus(target)")
private fun clear(gl: JsAny, mask: Int): Unit = js("gl.clear(mask)")
private fun clearColor(gl: JsAny, red: Float, green: Float, blue: Float, alpha: Float): Unit = js("gl.clearColor(red, green, blue, alpha)")
private fun clearDepthf(gl: JsAny, depth: Float): Unit = js("gl.clearDepth(depth)")
private fun colorMask(gl: JsAny, red: Boolean, green: Boolean, blue: Boolean, alpha: Boolean): Unit = js("gl.colorMask(red, green, blue, alpha)")
private fun compileShader(gl: JsAny, shader: JsAny?): Unit = js("gl.compileShader(shader)")
private fun createProgram(gl: JsAny): JsAny? = js("gl.createProgram()")
private fun createShader(gl: JsAny, type: Int): JsAny? = js("gl.createShader(type)")
private fun deleteBuffer(gl: JsAny, obj: JsAny): Unit = js("gl.deleteBuffer(obj)")
private fun deleteFramebuffer(gl: JsAny, obj: JsAny): Unit = js("gl.deleteFramebuffer(obj)")
private fun deleteProgram(gl: JsAny, obj: JsAny): Unit = js("gl.deleteProgram(obj)")
private fun deleteShader(gl: JsAny, obj: JsAny): Unit = js("gl.deleteShader(obj)")
private fun deleteTexture(gl: JsAny, obj: JsAny): Unit = js("gl.deleteTexture(obj)")
private fun deleteVertexArray(gl: JsAny, obj: JsAny): Unit = js("gl.deleteVertexArray(obj)")
private fun depthFunc(gl: JsAny, func: Int): Unit = js("gl.depthFunc(func)")
private fun depthMask(gl: JsAny, write: Boolean): Unit = js("gl.depthMask(write)")
private fun disable(gl: JsAny, capability: Int): Unit = js("gl.disable(capability)")
private fun drawArrays(gl: JsAny, mode: Int, first: Int, count: Int): Unit = js("gl.drawArrays(mode, first, count)")
private fun drawArraysInstanced(gl: JsAny, mode: Int, first: Int, count: Int, instances: Int): Unit = js("gl.drawArraysInstanced(mode, first, count, instances)")
private fun drawBuffers(gl: JsAny, buffers: JsAny): Unit = js("gl.drawBuffers(buffers)")
private fun enable(gl: JsAny, capability: Int): Unit = js("gl.enable(capability)")
private fun enableVertexAttribArray(gl: JsAny, index: Int): Unit = js("gl.enableVertexAttribArray(index)")
private fun framebufferTexture2D(gl: JsAny, target: Int, attachment: Int, textureTarget: Int, texture: JsAny?, level: Int): Unit = js("gl.framebufferTexture2D(target, attachment, textureTarget, texture, level)")
private fun framebufferTextureLayer(gl: JsAny, target: Int, attachment: Int, texture: JsAny?, level: Int, layer: Int): Unit = js("gl.framebufferTextureLayer(target, attachment, texture, level, layer)")
private fun createBuffer(gl: JsAny): JsAny? = js("gl.createBuffer()")
private fun createFramebuffer(gl: JsAny): JsAny? = js("gl.createFramebuffer()")
private fun createSampler(gl: JsAny): JsAny? = js("gl.createSampler()")
private fun createTexture(gl: JsAny): JsAny? = js("gl.createTexture()")
private fun createVertexArray(gl: JsAny): JsAny? = js("gl.createVertexArray()")
private fun generateMipmap(gl: JsAny, target: Int): Unit = js("gl.generateMipmap(target)")
private fun getError(gl: JsAny): Int = js("gl.getError()")
private fun getIntegerv(gl: JsAny, name: Int): Int = js("Number(gl.getParameter(name))")
private fun getProgramInfoLog(gl: JsAny, program: JsAny?): String = js("(gl.getProgramInfoLog(program) ?? '')")
private fun getProgramiv(gl: JsAny, program: JsAny?, name: Int): Int = js("Number(gl.getProgramParameter(program, name))")
private fun getShaderInfoLog(gl: JsAny, shader: JsAny?): String = js("(gl.getShaderInfoLog(shader) ?? '')")
private fun getShaderiv(gl: JsAny, shader: JsAny?, name: Int): Int = js("Number(gl.getShaderParameter(shader, name))")
private fun getUniformLocation(gl: JsAny, program: JsAny?, name: String): JsAny? = js("gl.getUniformLocation(program, name)")
private fun linkProgram(gl: JsAny, program: JsAny?): Unit = js("gl.linkProgram(program)")
private fun pixelStorei(gl: JsAny, name: Int, value: Int): Unit = js("gl.pixelStorei(name, value)")
private fun samplerParameteri(gl: JsAny, sampler: JsAny?, name: Int, value: Int): Unit = js("gl.samplerParameteri(sampler, name, value)")
private fun shaderSource(gl: JsAny, shader: JsAny?, source: String): Unit = js("gl.shaderSource(shader, source)")
private fun texImage2D(gl: JsAny, target: Int, level: Int, internalFormat: Int, width: Int, height: Int, border: Int, format: Int, type: Int, pixels: JsAny?): Unit = js("gl.texImage2D(target, level, internalFormat, width, height, border, format, type, pixels)")
private fun texParameteri(gl: JsAny, target: Int, name: Int, value: Int): Unit = js("gl.texParameteri(target, name, value)")
private fun texStorage2D(gl: JsAny, target: Int, levels: Int, format: Int, width: Int, height: Int): Unit = js("gl.texStorage2D(target, levels, format, width, height)")
private fun texStorage3D(gl: JsAny, target: Int, levels: Int, format: Int, width: Int, height: Int, depth: Int): Unit = js("gl.texStorage3D(target, levels, format, width, height, depth)")
private fun texSubImage2D(gl: JsAny, target: Int, level: Int, x: Int, y: Int, width: Int, height: Int, format: Int, type: Int, pixels: JsAny): Unit = js("gl.texSubImage2D(target, level, x, y, width, height, format, type, pixels)")
private fun texSubImage3D(gl: JsAny, target: Int, level: Int, x: Int, y: Int, z: Int, width: Int, height: Int, depth: Int, format: Int, type: Int, pixels: JsAny): Unit = js("gl.texSubImage3D(target, level, x, y, z, width, height, depth, format, type, pixels)")
private fun uniform1f(gl: JsAny, location: JsAny?, x: Float): Unit = js("gl.uniform1f(location, x)")
private fun uniform1i(gl: JsAny, location: JsAny?, x: Int): Unit = js("gl.uniform1i(location, x)")
private fun uniform1iv(gl: JsAny, location: JsAny?, values: JsAny): Unit = js("gl.uniform1iv(location, values)")
private fun uniform2f(gl: JsAny, location: JsAny?, x: Float, y: Float): Unit = js("gl.uniform2f(location, x, y)")
private fun uniform3i(gl: JsAny, location: JsAny?, x: Int, y: Int, z: Int): Unit = js("gl.uniform3i(location, x, y, z)")
private fun uniform4f(gl: JsAny, location: JsAny?, x: Float, y: Float, z: Float, w: Float): Unit = js("gl.uniform4f(location, x, y, z, w)")
private fun uniform4fv(gl: JsAny, location: JsAny?, values: JsAny): Unit = js("gl.uniform4fv(location, values)")
private fun useProgram(gl: JsAny, program: JsAny?): Unit = js("gl.useProgram(program)")
private fun vertexAttribDivisor(gl: JsAny, index: Int, divisor: Int): Unit = js("gl.vertexAttribDivisor(index, divisor)")
private fun vertexAttribIPointer(gl: JsAny, index: Int, size: Int, type: Int, stride: Int, offset: Int): Unit = js("gl.vertexAttribIPointer(index, size, type, stride, offset)")
private fun vertexAttribPointer(gl: JsAny, index: Int, size: Int, type: Int, normalized: Boolean, stride: Int, offset: Int): Unit = js("gl.vertexAttribPointer(index, size, type, normalized, stride, offset)")
private fun viewport(gl: JsAny, x: Int, y: Int, width: Int, height: Int): Unit = js("gl.viewport(x, y, width, height)")

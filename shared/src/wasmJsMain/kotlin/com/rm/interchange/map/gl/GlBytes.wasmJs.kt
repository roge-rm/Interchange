@file:OptIn(UnsafeWasmMemoryApi::class)

package com.rm.interchange.map.gl

import kotlin.wasm.unsafe.UnsafeWasmMemoryApi
import kotlin.wasm.unsafe.withScopedMemoryAllocator

internal actual class GlBytes actual constructor(private val capacity: Int) {
    private val buffer = arrayBuffer(capacity)
    private var position = 0
    private var limit = capacity

    actual fun capacity(): Int = capacity

    actual fun clear() {
        position = 0
        limit = capacity
    }

    actual fun flip() {
        limit = position
        position = 0
    }

    actual fun position(): Int = position

    actual fun position(value: Int) {
        require(value in 0..limit)
        position = value
    }

    actual fun limit(value: Int) {
        require(value in 0..capacity)
        limit = value
        position = position.coerceAtMost(limit)
    }

    actual fun put(data: ByteArray, offset: Int, count: Int): GlBytes {
        require(count <= limit - position)
        withScopedMemoryAllocator { allocator ->
            val source = allocator.allocate(count)
            for (i in 0 until count) (source + i).storeByte(data[offset + i])
            copyWasmBytes(buffer, position, source.address.toInt(), count)
        }
        position += count
        return this
    }

    actual fun putInts(data: IntArray, offset: Int, count: Int, at: Int) {
        putWords(position + at * 4, count) { data[offset + it] }
    }

    actual fun putFloats(data: FloatArray, offset: Int, count: Int) {
        putWords(position, count) { data[offset + it].toRawBits() }
    }

    private inline fun putWords(start: Int, count: Int, value: (Int) -> Int) {
        val bytes = count * 4
        require(bytes <= limit - start)
        withScopedMemoryAllocator { allocator ->
            val source = allocator.allocate(bytes)
            for (i in 0 until count) (source + i * 4).storeInt(value(i))
            copyWasmBytes(buffer, start, source.address.toInt(), bytes)
        }
    }

    fun view(type: Int = GL_UNSIGNED_BYTE, bytes: Int = limit - position): JsAny {
        require(bytes <= limit - position)
        return typedView(buffer, position, bytes, type)
    }
}

private fun arrayBuffer(bytes: Int): JsAny = js("new ArrayBuffer(bytes)")

private fun copyWasmBytes(buffer: JsAny, target: Int, source: Int, bytes: Int): Unit =
    js("new Uint8Array(buffer, target, bytes).set(new Uint8Array(wasmExports.memory.buffer, source, bytes))")

private fun typedView(buffer: JsAny, start: Int, bytes: Int, type: Int): JsAny = js("""{
    switch (type) {
        case 0x1404: return new Int32Array(buffer, start, bytes / 4);
        case 0x1405: return new Uint32Array(buffer, start, bytes / 4);
        case 0x1406: return new Float32Array(buffer, start, bytes / 4);
        default: return new Uint8Array(buffer, start, bytes);
    }
}""")

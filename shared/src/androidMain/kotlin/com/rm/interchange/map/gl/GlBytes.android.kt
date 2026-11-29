package com.rm.interchange.map.gl

import java.nio.ByteBuffer
import java.nio.ByteOrder

internal actual class GlBytes actual constructor(capacity: Int) {
    internal val buffer: ByteBuffer = ByteBuffer.allocateDirect(capacity).order(ByteOrder.LITTLE_ENDIAN)

    actual fun capacity(): Int = buffer.capacity()
    actual fun clear() { buffer.clear() }
    actual fun flip() { buffer.flip() }
    actual fun position(): Int = buffer.position()
    actual fun position(value: Int) { buffer.position(value) }
    actual fun limit(value: Int) { buffer.limit(value) }

    actual fun put(data: ByteArray, offset: Int, count: Int): GlBytes {
        buffer.put(data, offset, count)
        return this
    }

    actual fun putInts(data: IntArray, offset: Int, count: Int, at: Int) {
        val ints = buffer.asIntBuffer()
        ints.position(at)
        ints.put(data, offset, count)
    }

    actual fun putFloats(data: FloatArray, offset: Int, count: Int) {
        buffer.asFloatBuffer().put(data, offset, count)
    }
}

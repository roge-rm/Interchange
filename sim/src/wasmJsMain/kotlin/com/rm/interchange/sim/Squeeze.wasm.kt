package com.rm.interchange.sim

@JsModule("pako")
private external object Pako : JsAny

private fun deflater(module: JsAny, output: (JsAny) -> Unit): JsAny = js("""
    (() => {
        const stream = new module.Deflate({ level: 1 });
        stream.onData = output;
        return stream;
    })()
""")

private fun inflater(module: JsAny, raw: Boolean, output: (JsAny) -> Unit): JsAny = js("""
    (() => {
        const stream = new module.Inflate({ raw });
        stream.onData = output;
        return stream;
    })()
""")

private fun push(stream: JsAny, data: JsAny, last: Boolean): Boolean = js("stream.push(data, last)")
private fun ended(stream: JsAny): Boolean = js("stream.ended")
private fun bytes(size: Int): JsAny = js("new Uint8Array(size)")
private fun size(array: JsAny): Int = js("array.length")
private fun get(array: JsAny, index: Int): Int = js("array[index]")
private fun set(array: JsAny, index: Int, value: Int): Unit = js("array[index] = value")

private fun ByteArray.toJs(from: Int, length: Int): JsAny = bytes(length).also { array ->
    repeat(length) { set(array, it, this[from + it].toInt()) }
}

private fun JsAny.toBytes() = ByteArray(size(this)) { get(this, it).toByte() }

actual object Squeeze {
    actual fun pack(data: ByteArray): ByteArray = packer().run {
        add(data, data.size)
        finish()
    }

    actual fun unpack(data: ByteArray): ByteArray = unpacker(data).readAll()

    actual fun packer(): Packer = object : Packer {
        private val chunks = ArrayList<ByteArray>()
        private val stream = deflater(Pako) { chunks += it.toBytes() }

        override fun add(b: ByteArray, n: Int) {
            var from = 0
            while (from < n) {
                val count = minOf(n - from, 65536)
                check(push(stream, b.toJs(from, count), false))
                from += count
            }
        }

        override fun finish(): ByteArray {
            check(push(stream, bytes(0), true))
            return chunks.combine()
        }
    }

    actual fun unpacker(data: ByteArray, from: Int, until: Int): Unpacker = Inflate(data, from, until, raw = false)

    internal fun unzip(data: ByteArray, from: Int, until: Int, max: Int): ByteArray =
        Inflate(data, from, until, raw = true).readAll(max)
}

private class Inflate(
    data: ByteArray,
    from: Int,
    private val until: Int,
    raw: Boolean,
) : Unpacker {
    private var data: ByteArray? = data
    private var at = from
    private val chunks = ArrayDeque<ByteArray>()
    private var offset = 0
    private var stream: JsAny? = inflater(Pako, raw) { chunks.addLast(it.toBytes()) }

    override fun read(buf: ByteArray, off: Int, len: Int): Int {
        val input = data ?: return -1
        val decoder = stream ?: return -1
        if (len == 0) return 0
        while (chunks.isEmpty()) {
            if (ended(decoder)) return -1
            val count = minOf(until - at, 4096)
            if (count <= 0) throw BadData("save is cut short")
            val part = input.toJs(at, count)
            at += count
            if (!push(decoder, part, at == until)) throw BadData("save is damaged")
        }
        val chunk = chunks.first()
        val count = minOf(len, chunk.size - offset)
        chunk.copyInto(buf, off, offset, offset + count)
        offset += count
        if (offset == chunk.size) {
            chunks.removeFirst()
            offset = 0
        }
        return count
    }

    override fun close(check: Boolean) {
        try {
            if (check) {
                val rest = ByteArray(8192)
                while (read(rest, 0, rest.size) >= 0) Unit
            }
        } finally {
            data = null
            stream = null
            chunks.clear()
        }
    }
}

private fun Unpacker.readAll(max: Int = Int.MAX_VALUE): ByteArray {
    val chunks = ArrayList<ByteArray>()
    var total = 0
    val buf = ByteArray(65536)
    try {
        while (true) {
            val count = read(buf, 0, buf.size)
            if (count < 0) break
            if (count > max - total) throw BadData("expanded file is too big")
            total += count
            chunks += buf.copyOf(count)
        }
        return chunks.combine()
    } finally {
        close(false)
    }
}

private fun List<ByteArray>.combine(): ByteArray {
    val out = ByteArray(sumOf { it.size })
    var at = 0
    for (chunk in this) {
        chunk.copyInto(out, at)
        at += chunk.size
    }
    return out
}

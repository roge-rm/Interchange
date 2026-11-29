package com.rm.interchange.sim

actual object Zip {
    actual fun read(zip: ByteArray, maxFile: Int, maxTotal: Int): Map<String, ByteArray> {
        try {
            return readDirectory(zip, maxFile, maxTotal)
        } catch (e: BadData) {
            throw BadPack(listOf(e.message ?: "not a zip file"))
        }
    }

    private fun readDirectory(zip: ByteArray, maxFile: Int, maxTotal: Int): Map<String, ByteArray> {
        fun check(ok: Boolean) {
            if (!ok) throw BadData("not a zip file, or an unsupported zip file")
        }

        fun u16(at: Int): Int {
            check(at in 0..zip.size - 2)
            return (zip[at].toInt() and 255) or ((zip[at + 1].toInt() and 255) shl 8)
        }

        fun i32(at: Int) = u16(at) or (u16(at + 2) shl 16)

        val end = (zip.size - 22 downTo maxOf(0, zip.size - 65557)).firstOrNull { at ->
            i32(at) == 0x06054b50 && u16(at + 20) == zip.size - at - 22
        } ?: throw BadData("not a zip file")
        val count = u16(end + 10)
        var at = i32(end + 16)
        check(u16(end + 4) == 0 && u16(end + 6) == 0 && u16(end + 8) == count && at in 0..end)
        val start = at
        val files = LinkedHashMap<String, ByteArray>()
        var total = 0
        repeat(count) {
            check(at <= end - 46 && i32(at) == 0x02014b50)
            val flags = u16(at + 8)
            val method = u16(at + 10)
            val crc = i32(at + 16)
            val packed = i32(at + 20)
            val unpacked = i32(at + 24)
            val nameLength = u16(at + 28)
            val local = i32(at + 42)
            val next = at + 46L + nameLength + u16(at + 30) + u16(at + 32)
            check(next <= end && (flags and 1) == 0)
            val name = zip.decodeToString(at + 46, at + 46 + nameLength).replace('\\', '/')
            at = next.toInt()
            if (name.endsWith('/')) return@repeat
            if (name.startsWith('/') || ".." in name.split('/')) throw BadData("$name: a path outside the pack")
            if (unpacked !in 0..maxFile) throw BadData("$name is bigger than ${maxFile shr 20} MB")
            if (unpacked > maxTotal - total) throw BadData("the pack is bigger than ${maxTotal shr 20} MB unpacked")
            check(local in 0..start - 30 && i32(local) == 0x04034b50)
            val from = local + 30L + u16(local + 26) + u16(local + 28)
            check(packed >= 0 && from + packed <= start)
            val first = from.toInt()
            val last = first + packed
            val data = when (method) {
                0 -> {
                    check(packed == unpacked)
                    zip.copyOfRange(first, last)
                }
                8 -> Squeeze.unzip(zip, first, last, unpacked)
                else -> throw BadData("$name: unsupported zip compression")
            }
            check(data.size == unpacked && crc32(data) == crc)
            files[name] = data
            total += data.size
        }
        if (files.isEmpty()) throw BadData("not a zip file, or an empty one")
        return files
    }

    private val crcTable = IntArray(256) { n ->
        var crc = n
        repeat(8) { crc = (crc ushr 1) xor (if ((crc and 1) == 0) 0 else 0xedb88320.toInt()) }
        crc
    }

    private fun crc32(data: ByteArray): Int {
        var crc = -1
        for (b in data) crc = (crc ushr 8) xor crcTable[(crc xor b.toInt()) and 255]
        return crc.inv()
    }
}

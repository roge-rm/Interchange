package com.rm.interchange.sim

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertFailsWith

@OptIn(ExperimentalStdlibApi::class)
class CompressionTest {
    private val data = "Interchange\u0000\u0001".encodeToByteArray() + 0xff.toByte()

    @Test
    fun readsZlibFromAnotherEncoder() {
        val packed = "789cf3cc2b492d4ace48cc4b4f6560fc0f00286b0569".hexToByteArray()
        assertContentEquals(data, Squeeze.unpack(packed))
        assertFailsWith<BadData> { Squeeze.unpack(packed.copyOf(packed.size - 1)) }
    }

    @Test
    fun streamsAcrossSeveralInputAndOutputChunks() {
        var random = 42
        val bytes = ByteArray(200_000) {
            random = 1664525 * random + 1013904223
            (random ushr 24).toByte()
        }
        val packer = Squeeze.packer()
        packer.add(bytes, bytes.size)
        packer.add(data, data.size)
        assertContentEquals(bytes + data, Squeeze.unpack(packer.finish()))
    }

    @Test
    fun readsDeflatedZipEntryAndChecksItsLimit() {
        val archive = (
            "504b030414000000080000002100782f1e54100000000e00000008000000646174612e747874f3cc2b492d4ace48cc4b4f6560fc0f00" +
                "504b0102140314000000080000002100782f1e54100000000e000000080000000000000000000000800100000000646174612e747874" +
                "504b0506000000000100010036000000360000000000"
            ).hexToByteArray()
        assertContentEquals(data, Zip.read(archive, data.size, data.size).getValue("data.txt"))
        assertFailsWith<BadPack> { Zip.read(archive, data.size, data.size - 1) }
    }
}

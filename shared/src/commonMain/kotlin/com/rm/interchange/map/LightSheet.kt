package com.rm.interchange.map

import com.rm.interchange.map.gl.CELL_INTS

/**
 * What shines at night on the static sprites, from tools/gen_lights.py: grey [pixels], a byte each, at half the
 * sharpest level's size, and [cells] with [CELL_INTS] ints for each static cell: its box there (x, y, width, height),
 * where that lies from the anchor (x, y), and 1 if it's all always on, else each window is lit by its grey. A cell
 * with nothing lit is all 0.
 */
class LightSheet(val width: Int, val height: Int, val pixels: ByteArray, val cells: IntArray) {
    companion object {
        /** Mipmap levels, so the gaps between boxes are enough. */
        const val LEVELS = 4
        /** Shorts at the start of the cells file, how many static cells the sheet was made for and how many follow, then shorts a cell. */
        private const val HEAD = 2
        private const val STRIDE = 8

        /** The cells in [file] for a map of [base] static cells, or null if it was made for others. */
        fun cells(file: ByteArray, base: Int): IntArray? {
            fun at(i: Int) = (file[i * 2].toInt() and 255) or (file[i * 2 + 1].toInt() shl 8)
            if (file.size < HEAD * 2 || at(0) != base || file.size != (HEAD + at(1) * STRIDE) * 2) return null
            val out = IntArray(base * CELL_INTS)
            for (n in 0 until at(1)) {
                val o = HEAD + n * STRIDE
                for (k in 0 until STRIDE - 1) out[at(o) * CELL_INTS + k] = at(o + 1 + k)
            }
            return out
        }
    }
}

package com.rm.interchange.map

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class FrameTest {
    @Test
    fun bothPlacesAreOnTheScreen() {
        for (turn in 0 until 4) for ((w, h) in listOf(1920f to 1080f, 1080f to 2340f)) for ((b, close) in listOf(Pair(90f, 60f) to false, Pair(20f, 95f) to false, Pair(23f, 31f) to true)) {
            val v = View(256, 256)
            v.turnBy(turn)
            v.frame(20f, 30f, b.first, b.second, w, h)
            for ((x, y) in listOf(20f to 30f, b)) {
                val vx = v.toViewX(x, y)
                val vy = v.toViewY(x, y)
                assertTrue(v.screenX(vx, vy, w) in w * 0.1f..w * 0.9f)
                assertTrue(v.screenY(vx, vy, 0f, h) in h * 0.1f..h * 0.9f)
            }
            if (close) assertEquals(View.START_HALF_WIDTH, v.halfWidth)
        }
    }
}

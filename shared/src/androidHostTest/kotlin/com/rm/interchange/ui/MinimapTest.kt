package com.rm.interchange.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.dp
import com.rm.interchange.map.View
import com.rm.interchange.map.ViewAt
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class MinimapTest {
    private fun near(a: Offset, b: Offset, why: String) = assertTrue(abs(a.x - b.x) < 0.05f && abs(a.y - b.y) < 0.05f, "$why: $a, not $b")

    @Test
    fun aPointIsTheTileDrawnThereInEveryTurn() {
        for (turn in 0 until 4) {
            val place = MinimapPlace(64, 128, turn, 256f)
            for (x in listOf(0.5f, 20.5f, 63.5f)) for (y in listOf(0.5f, 77.5f, 127.5f)) {
                val p = place.at(x, y)
                assertTrue(p.x in 0f..256f && p.y in 0f..128f, "on the small map at turn $turn")
                near(place.world(p), Offset(x, y), "turn $turn")
            }
        }
    }

    @Test
    fun aPointOffTheLandGoesToItsEdge() {
        for (turn in 0 until 4) for (p in listOf(Offset(0f, 0f), Offset(256f, 0f), Offset(-900f, 128f), Offset(256f, 900f))) {
            val at = MinimapPlace(64, 128, turn, 256f).world(p)
            assertTrue(at.x in 0f..64f && at.y in 0f..128f, "$p at turn $turn")
        }
    }

    @Test
    fun thePictureIsLaidAsThePointsAre() {
        for (turn in 0 until 4) {
            val place = MinimapPlace(64, 128, turn, 256f)
            for (p in listOf(Offset(0f, 0f), Offset(64f, 0f), Offset(10f, 90f))) near(place.matrix().map(p), place.at(p.x, p.y), "turn $turn")
        }
    }

    @Test
    fun theFrameIsWhatTheScreenShows() {
        for (turn in 0 until 4) {
            val at = ViewAt(turn, 30f, 40f, 32f)
            val view = View(64, 128).apply { turnBy(turn); focusX = 30f; focusY = 40f; halfWidth = 32f }
            val place = MinimapPlace(64, 128, turn, 256f)
            val (tl, size) = frameOn(place, at, Size(800f, 400f))
            // The world points at the screen's top left and bottom right.
            fun world(px: Float, py: Float): Offset {
                val a = (px - 400f) / view.halfWidth
                val b = (py - 200f) / view.halfHeight
                val vx = view.focusViewX() + (a + b) / 2
                val vy = view.focusViewY() + (b - a) / 2
                return Offset(view.toWorldX(vx, vy), view.toWorldY(vx, vy))
            }
            near(tl, world(0f, 0f).let { place.at(it.x, it.y) }, "top left at turn $turn")
            near(tl + Offset(size.width, size.height), world(800f, 400f).let { place.at(it.x, it.y) }, "bottom right at turn $turn")
        }
    }

    @Test
    fun itShowsWhereTheresRoomTillItsSet() {
        val s = Settings()
        assertFalse(s.showsMinimap(1100.dp))
        assertTrue(s.showsMinimap(1280.dp))
        s.minimap = false
        assertFalse(s.showsMinimap(1920.dp))
        s.minimap = true
        assertEquals(true, s.showsMinimap(1100.dp))
    }
}

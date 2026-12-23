package com.rm.interchange.map

import com.rm.interchange.map.gl.CELL_INTS
import com.rm.interchange.map.gl.LIVE_FLOATS
import com.rm.interchange.map.gl.LIVE_GLOW
import com.rm.interchange.map.gl.LiveAtlas
import com.rm.interchange.map.gl.LiveBuilder
import com.rm.interchange.map.gl.LiveSource
import com.rm.interchange.map.gl.GROUND_FS
import com.rm.interchange.map.gl.GROUND_VS
import com.rm.interchange.map.gl.withNight
import com.rm.interchange.map.gl.withOverlays
import com.rm.interchange.sim.NewGame
import com.rm.interchange.sim.SpanView
import com.rm.interchange.sim.World
import java.io.File
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class NightTest {
    private val round = NightClock.DAY + NightClock.DUSK + NightClock.NIGHT + NightClock.DAWN

    /** Runs a clock [millis] on from [from], 100 ms a frame, and gives each frame's level. */
    private fun NightClock.run(from: Long, millis: Long, paused: Boolean = false, winter: Boolean = false, mode: NightMode = NightMode.Cycle) =
        (from until from + millis step 100).map { level(mode, it, paused, winter) }

    @Test
    fun itStartsByDayAndGoesRoundGently() {
        val levels = NightClock().run(0, round * 2)
        assertEquals(0f, levels.first())
        val day = levels.count { it == 0f } * 100L
        val night = levels.count { it == 1f } * 100L
        assertTrue(day >= 2 * NightClock.DAY && night >= 2 * NightClock.NIGHT && day > night * 2)
        for (i in 1 until levels.size) assertTrue(abs(levels[i] - levels[i - 1]) <= 2f / NightClock.STEPS, "frame $i")
    }

    @Test
    fun itHoldsWhilePaused() {
        val c = NightClock()
        val dusk = c.run(0, NightClock.DAY + NightClock.DUSK / 2).last()
        assertTrue(dusk > 0f && dusk < 1f)
        val paused = c.run(NightClock.DAY + NightClock.DUSK / 2, round, paused = true)
        assertTrue(paused.all { it == dusk })
        // It goes on from there.
        assertEquals(1f, c.run(NightClock.DAY + NightClock.DUSK / 2 + round, NightClock.DUSK).last())
    }

    @Test
    fun aLongGapIsOneSlowFrame() {
        val c = NightClock()
        c.level(NightMode.Cycle, 0, false, false)
        assertEquals(0f, c.level(NightMode.Cycle, NightClock.DAY + NightClock.DUSK + 1000, false, false))
    }

    @Test
    fun winterNightsAreLongerFromTheNextRound() {
        fun night(levels: List<Float>) = levels.count { it == 1f } * 100L
        val c = NightClock()
        val first = night(c.run(0, round, winter = true))
        val second = night(c.run(round, round + NightClock.WINTER_NIGHT - NightClock.NIGHT, winter = true))
        assertTrue(abs(second - first - (NightClock.WINTER_NIGHT - NightClock.NIGHT)) <= 300, "$first then $second")
    }

    @Test
    fun offIsDayAndAlwaysIsNight() {
        val c = NightClock()
        assertTrue(c.run(0, round, mode = NightMode.Off).all { it == 0f })
        assertTrue(c.run(round, 1000, paused = true, mode = NightMode.Always).all { it == 1f })
    }

    @Test
    fun lowMemoryStartsWithItOff() {
        assertEquals(NightMode.Off, NightMode.usual(256L shl 20))
        assertEquals(NightMode.Cycle, NightMode.usual(400L shl 20))
        for (m in NightMode.entries) assertEquals(m, NightMode.of(m.key))
        assertNull(NightMode.of("dusk"))
    }

    @Test
    fun theTintIsNoneByDayAndMildAtNight() {
        assertEquals(listOf(1f, 1f, 1f), nightTint(0f).toList())
        val (r, g, b) = nightTint(1f)
        assertTrue(r in 0.35f..g && g < b && b < 1f)
        assertEquals(0f, lampLevel(0f))
        assertEquals(1f, lampLevel(1f))
    }

    @Test
    fun theLightsSheetFitsTheStaticCells() {
        val files = File("src/commonMain/composeResources/files")
        val bytes = File(files, "lights.bin").readBytes()
        val cells = assertNotNull(LightSheet.cells(bytes, StaticCells.BASE))
        assertNull(LightSheet.cells(bytes, StaticCells.BASE + 1))
        val lit = (0 until StaticCells.BASE).filter { cells[it * CELL_INTS + 2] > 0 }
        assertTrue(lit.size > 300)
        // Houses are among them, and each box is within its sprite's.
        assertTrue(Atlas.HOUSE.any { it in lit })
        for (c in lit) {
            val o = c * CELL_INTS
            val r = StaticCells.rects
            val left = cells[o + 4] - r[c * 6 + 4] / 2
            val top = cells[o + 5] - r[c * 6 + 5] / 2
            assertTrue(left >= -1 && top >= -1 && left + cells[o + 2] <= r[c * 6 + 2] / 2 + 1 && top + cells[o + 3] <= r[c * 6 + 3] / 2 + 1, "cell $c")
        }
    }

    @Test
    fun lightStopsAtATunnelsMouth() {
        val w = World(NewGame(width = 64, height = 64), generate = false)
        val spans = listOf(SpanView(true, 0, 10, 20, 20, 20, 2))
        // Towards it from outside, in at the mouth, and out of it.
        assertFalse(lightReaches(w, spans, 9.5f, 20.5f, 10.4f, 20.5f))
        assertFalse(lightReaches(w, spans, 10.5f, 20.5f, 11.4f, 20.5f))
        assertTrue(lightReaches(w, spans, 10.5f, 20.5f, 9.4f, 20.5f))
        // Over the hill the tunnel's under.
        assertTrue(lightReaches(w, spans, 15.5f, 19.5f, 15.5f, 20.5f))
        assertFalse(lightReaches(w, spans, 0.5f, 5f, -0.4f, 5f))
    }

    @Test
    fun aGlowAddsLightAndSignalsStayBright() {
        val none = object : LiveSource {
            override fun image(source: Int, level: Int, ask: Boolean) = null
            override fun rects(source: Int, level: Int): IntArray? = null
            override fun room() = true
        }
        val b = LiveBuilder(LiveAtlas(), none)
        b.begin(1, 64f, 1f)
        val glow = floatArrayOf(5f, 100f, 80f, 0f, GLOW.toFloat(), 30f, 15f, -8f, 4f, 0.4f, 0.3f, 0.2f, 3f, 4f)
        val cuts = ArrayList<List<Float>>()
        liveItems(listOf(glow), emptyList(), 64f, b) { vx, vy, l, t, r, bottom -> cuts += listOf(vx, vy, l, t, r, bottom) }
        val out = b.batch()!!
        assertEquals(1, out.count)
        val d = out.data
        assertEquals(LIVE_GLOW, d[0].toInt())
        assertEquals(listOf(100f, 80f, 30f, 15f, -8f, 4f), d.toList().subList(4, 10))
        // No alpha, so the blend adds it.
        assertEquals(0f, d[LIVE_FLOATS - 1])
        assertEquals(listOf(listOf(3f, 4f, 62f, 61f, 138f, 99f)), cuts)
    }

    @Test
    fun theDaysProgramsHaveNoNightInThem() {
        for (s in listOf(GROUND_VS, GROUND_FS)) {
            assertFalse("#define NIGHT\n" in s || "#define NIGHT\n" in withOverlays(s))
            assertTrue(withNight(withOverlays(s)).startsWith("#version 300 es\n#define NIGHT\n#define OVERLAYS\n"))
        }
    }
}

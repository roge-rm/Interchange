package com.rm.interchange.sim

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** Roads, road bridges and their vehicles in the south half of the biggest map, where a tile's number takes 24 bits. */
class RoadSouthTest {
    private val side = 4096

    /** Flat at height 6 but for a valley across x = 19 to 31, with a bridge over it along [y], road and stops each side and a garage. */
    private fun bridged(side: Int, y: Int): World {
        val w = World(NewGame(side, side, 1, 1965, towns = 0, industries = 0, weather = false, eraCosts = false), generate = false)
        for (x in 0..side) {
            val h = (6 - minOf(x - 19, 31 - x)).coerceIn(2, 6).toByte()
            for (cy in 0..side) w.corners[w.corner(x, cy)] = h
        }
        w.companies[0].money = 100_000_000
        fun road(x0: Int, y0: Int, x1: Int, y1: Int) = w.apply(Command.Road(0, x0, y0, x1, y1, Surface.PAVED, remove = false))
        road(13, y, 19, y); road(30, y, 36, y); road(13, y, 13, y + 2)
        w.apply(Command.Garage(0, 13, y + 3, Track.YM))
        w.apply(Command.RoadStop(0, 16, y))
        w.apply(Command.RoadStop(0, 33, y))
        w.apply(Command.RoadBridge(0, 19, y, 30, y, Spans.TRUSS, Surface.PAVED))
        assertEquals(1, w.spans.size)
        assertEquals(2, w.stations.size)
        return w
    }

    private fun World.bus(): RoadVehicle {
        apply(Command.BuyRoadVehicle(0, 0, roster.engines.first { it.key == "base:new_look" }.id))
        val id = roadVehicles.size - 1
        apply(Command.RoadOrder(0, id, Command.TrainOrder.ORDERS, intArrayOf(0, 1)))
        apply(Command.RoadOrder(0, id, Command.TrainOrder.START_STOP))
        return assertNotNull(roadVehicles[id])
    }

    @Test
    fun aStepKeepsEveryTileOfTheBiggestMap() {
        for (tile in listOf(0, (1 shl 23) - 1, 1 shl 23, (1 shl 23) + 4097, side * side - 1)) for (entry in 0 until 4) for (exit in 0 until 4) {
            val s = roadStep(tile, entry, exit)
            assertFalse(roadStepUp(s))
            for (at in listOf(s, s or ROAD_UP)) {
                assertTrue(at >= 0)
                assertEquals(listOf(tile, entry, exit), listOf(roadStepTile(at), roadStepEntry(at), roadStepExit(at)))
            }
            assertTrue(roadStepUp(s or ROAD_UP))
        }
    }

    @Test
    fun aBusCrossesABridgeInTheSouthHalfAndSavesGoOnTheSame() {
        val y = 3000
        val w = bridged(side, y)
        val v = w.bus()
        val called = ArrayList<Int>()
        var up = false
        var ticks = 0
        while (called.size < 3 && ticks++ < 9_000) {
            w.step()
            assertTrue(roadStepTile(v.at) / side in y..y + 3, "at ${roadStepTile(v.at) % side},${roadStepTile(v.at) / side}")
            if (roadStepUp(v.at)) up = true
            if (v.waiting == Calendar.TICKS_PER_DAY - 1) called += w.roadStopAt(v.at)
        }
        assertTrue(up, "never on the bridge")
        assertEquals(listOf(0, 1, 0), called.take(3))
        // Calling again at the stop it's at, the search marks ways that have been off it.
        w.apply(Command.RoadOrder(0, v.id, Command.TrainOrder.ORDERS, intArrayOf(0, 0, 1)))
        repeat(500) { w.step() }
        while (!roadStepUp(v.at)) w.step()
        // What the map draws and what a click opens go by these.
        assertEquals(y, w.view(0).roadVehicles.single().y.toInt())
        assertEquals(y + 0.5f, w.roadPosition(v)[1], 0.5f)
        assertNotNull(w.roadSpanOf(v.at))
        val again = Save.read(Save.write(w))
        assertEquals(v.at, again.roadVehicles[0]!!.at)
        assertEquals(v.route?.toList(), again.roadVehicles[0]!!.route?.toList())
        assertEquals(w.checksum(), again.checksum())
        repeat(1_000) { w.step(); again.step() }
        assertEquals(w.checksum(), again.checksum())
        // From version 80, where the deck's bit ran into the tile's: one on the ground and one on the deck.
        while (roadStepUp(v.at)) w.step()
        assertEquals(v.at, w.roadStepFrom80(roadStepAs80(v.at)))
        while (!roadStepUp(v.at)) w.step()
        assertEquals(v.at, w.roadStepFrom80(roadStepAs80(v.at)))
        assertTrue(v.lostUntil <= w.tick)
    }
}

package com.rm.interchange.sim

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Rivals and the first-route suggestion planning roads over water by bridge, and along bridges there already. */
class RivalBridgeTest {
    /** Flat land a step up with a river from x 40 to 47 all the way down, a town and a coal mine west of it and a steel mill east. */
    private fun river(year: Int = 1960, wide: Int = 8, stockpiles: Boolean = true): World {
        val w = World(NewGame(96, 64, 1, year, towns = 0, industries = 0, weather = false, eraCosts = false, stockpiles = stockpiles))
        for (y in 0..64) for (x in 0..96) w.corners[w.corner(x, y)] = if (x in 40..40 + wide) 0 else 1
        w.landShaped()
        for (i in w.trees.indices) w.trees[i] = 0
        w.shoreChanged()
        w.editor = true
        w.apply(Command.PlaceTown(0, 14, 32, "Kenora", TownSize.MEDIUM))
        w.apply(Command.PlaceIndustry(0, "base:coal_mine", 30, 30, 0))
        w.apply(Command.PlaceIndustry(0, "base:steel_mill", 52 + wide - 8, 30, 0))
        w.editor = false
        assertEquals(2, w.industries.size)
        w.industries[0].level = MAX_LEVEL
        w.startRivals(1, styled = false)
        w.companies[1].money = 5_000_000
        return w
    }

    private fun World.way(): IntArray? {
        val (x, y) = middle(industries[1])
        return roadPath(around(industries[0]), around(industries[1]).toHashSet(), x, y)
    }

    private fun World.truckRoute(): Tried =
        tryFreight(rivals[0], companies[1], industries[0], industries[1], Cargo.COAL, bestModel(Cargo.COAL)!!, 0)

    @Test
    fun aRivalBridgesARiverAndItsTrucksCross() {
        val w = river()
        val path = w.way()!!
        for (k in 1 until path.size) {
            assertEquals(1, kotlin.math.abs((path[k] and 0xffff) - (path[k - 1] and 0xffff)) + kotlin.math.abs((path[k] ushr 16) - (path[k - 1] ushr 16)))
        }
        assertEquals(Tried.BUILT, w.truckRoute())
        val s = assertNotNull(w.spans.single())
        assertTrue(s.road)
        assertEquals(1, s.owner)
        var up = false
        repeat(Calendar.TICKS_PER_DAY * 200) {
            w.step()
            if (w.roadVehicles.any { it != null && roadStepUp(it.at) }) up = true
        }
        assertTrue(up)
        assertTrue(w.companies[1].thisYear[Books.INCOME] > 0)
    }

    @Test
    fun itTakesABridgeThereAndDoesNotBuildAnother() {
        val w = river()
        w.apply(Command.Road(0, 28, 34, 38, 34, Surface.PAVED, remove = false))
        w.companies[0].money = 5_000_000
        w.apply(Command.Road(0, 49, 34, 56, 34, Surface.PAVED, remove = false))
        w.apply(Command.RoadBridge(0, 38, 34, 49, 34, Spans.TRUSS, Surface.PAVED))
        assertEquals(1, w.spans.count { it != null })
        val path = w.way()!!
        assertTrue(w.runs(1, path, Surface.GRAVEL).none { it is Command.RoadBridge })
        assertTrue(path.any { w.roadDeckAt(w.tileOf(it)) != null })
        assertEquals(Tried.BUILT, w.truckRoute())
        assertEquals(1, w.spans.count { it != null })
    }

    @Test
    fun noBridgeWhereNoneReaches() {
        // A trestle goes 10 tiles, trusses come in 1870.
        assertNull(river(1850, wide = 14).way())
        assertNotNull(river(1880, wide = 14).way())
    }

    @Test
    fun aBridgeItCanNotPayForIsNotStarted() {
        val w = river()
        w.companies[1].money = 40_000
        w.companies[1].loan = w.maxLoan()
        val roads = w.road.count { it.toInt() != 0 }
        assertEquals(Tried.POOR, w.truckRoute())
        assertEquals(roads, w.road.count { it.toInt() != 0 })
        assertFalse(w.spans.any { it != null })
    }

    @Test
    fun theFirstRouteSuggestionCanCross() {
        // With stockpiles a mill short of ore fills up with coal, so it isn't suggested.
        val w = river(stockpiles = false)
        w.companies[0].money = 5_000_000
        val ideas = RouteIdeas(w, 0)
        while (!ideas.step()) Unit
        val idea = assertNotNull(ideas.best)
        val r = assertNotNull(idea.road)
        assertTrue(r.runs.any { it is Command.RoadBridge })
        for (run in r.runs) w.apply(run)
        val a = assertNotNull(w.stopAt(w.companies[0], r.siteA))
        val b = assertNotNull(w.stopAt(w.companies[0], r.siteB))
        assertTrue(w.roadConnected(a, b))
    }
}

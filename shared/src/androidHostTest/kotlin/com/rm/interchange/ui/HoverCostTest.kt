package com.rm.interchange.ui

import com.rm.interchange.sim.*
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** The tip's cost is what the command then takes. */
class HoverCostTest {
    private fun world() = World(NewGame(64, 64, 7, 1930, Region.MIXED, towns = 0, industries = 0, rivals = 0)).also { it.companies[0].money = 100_000_000L }

    private fun spent(w: World, c: Command): Long {
        val before = w.companies[0].money
        w.apply(c)
        return before - w.companies[0].money
    }

    private fun checked(make: (Int, Int) -> Command) {
        val w = world()
        var built = 0
        for (y in 4 until 60 step 7) for (x in 4 until 60 step 7) {
            val c = make(x, y)
            val quote = w.quote(c)
            val spent = spent(w, c)
            if (spent != 0L) built++
            assertEquals(spent, quote ?: 0L, "$c")
        }
        assertEquals(true, built > 5, "only $built went down")
    }

    @Test fun raise() = checked { x, y -> Command.Terraform(0, x, y, true) }
    @Test fun lower() = checked { x, y -> Command.Terraform(0, x, y, false) }
    @Test fun rail() = checked { x, y -> Command.Rail(0, x, y, x, y, Track.X, false) }
    @Test fun road() = checked { x, y -> Command.Road(0, x, y, x, y, 0, false) }
    @Test fun station() = checked { x, y -> Command.Station(0, x, y, x, y, Track.X) }
    @Test fun depot() = checked { x, y -> Command.Depot(0, x, y, 0) }
    @Test fun trees() = checked { x, y -> Command.PlantTrees(0, x, y, x, y) }

    @Test
    fun liftingOnlyWhatsThere() {
        val w = world()
        assertNull(w.quote(Command.Remove(0, 9, 9)))
        assertNull(w.quote(Command.Rail(0, 9, 9, 9, 9, Track.X, true)))
        assertNull(w.quote(Command.Road(0, 9, 9, 9, 9, 0, true)))
        assertNull(w.quote(Command.Road(0, 9, 9, 9, 9, 0, false, tram = true)))
        assertNull(w.quote(Command.RoadOneWay(0, 9, 9)))
    }
}

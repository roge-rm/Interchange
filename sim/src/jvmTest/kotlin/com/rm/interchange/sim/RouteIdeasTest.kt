package com.rm.interchange.sim

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** The first route the checklist suggests: that looking for it changes nothing, and that it makes about what it says. */
class RouteIdeasTest {
    private fun game(seed: Long, year: Int, region: Region, dayLength: Int, rivals: Int = 0, size: Int = 256) =
        World(NewGame(size, size, seed, year, region, dayLength = dayLength, rivals = rivals, breakdowns = Breakdowns.NEW_GAME).let(rules).inSpring())

    /** The rules played by: all of them, or with -Pinterchange.ideas=relaxed or standard about what those presets are. */
    private val rules: (NewGame) -> NewGame = when (System.getProperty("interchange.ideas")) {
        "relaxed" -> { g -> g.copy(inflation = false, collisions = false, stockpiles = false, contracts = false, eraCosts = false, handling = false, energy = false, breakdowns = Breakdowns.NONE) }
        "standard" -> { g -> g.copy(handling = false, energy = false, rivals = if (g.rivals == 0) 2 else g.rivals) }
        else -> { g -> g }
    }

    private fun look(w: World): RouteIdea? {
        val ideas = RouteIdeas(w, 0)
        while (!ideas.step()) Unit
        return ideas.best
    }

    /** Builds [idea] through the commands a player sends. */
    private fun build(w: World, idea: RouteIdea): Boolean {
        val c = w.companies[0]
        idea.rail?.let { f ->
            return w.buildRail(c, f.a, f.b, f.houses, f.path, f.runs, f.train, idea.cargo, idea.from, idea.to, { _, _ -> true }) != null
        }
        val r = idea.road!!
        for (run in r.runs) w.apply(run)
        val a = w.stopAt(c, r.siteA) ?: return false
        val b = w.stopAt(c, r.siteB) ?: return false
        val depot = w.garageAt(c, r.garage, a) ?: return false
        val route = RivalRoute(w.roadStops.getValue(a), w.roadStops.getValue(b), depot, idea.from, idea.to, idea.cargo)
        repeat(idea.vehicles) { w.buyAndStart(c, route, w.roster[idea.model]) }
        return w.roadConnected(a, b) && w.roadVehicles.count { it != null } == idea.vehicles
    }

    /** What company 0 made running things over each of [n] calendar years from now, all but building and buying. */
    private fun run(w: World, n: Int): List<Long> {
        val c = w.companies[0]
        fun made(y: LongArray) = y.sum() - y[Books.CONSTRUCTION] - y[Books.NEW_TRAINS]
        val out = ArrayList<Long>()
        repeat(n) {
            var before = made(c.thisYear)
            var sum = 0L
            repeat(365 * w.dayTicks) {
                val d = w.day
                w.step()
                if (w.day != d && Calendar.newYear(w.startYear, w.day)) { sum += made(c.lastYear) - before; before = 0 }
            }
            out += sum + made(c.thisYear) - before
        }
        return out
    }

    @Test
    fun lookingChangesNothing() {
        for (rivals in listOf(0, 3)) {
            val a = game(3, 1950, Region.MIXED, 1, rivals, 128)
            val b = game(3, 1950, Region.MIXED, 1, rivals, 128)
            repeat(70 * Calendar.TICKS_PER_DAY) { a.step(); b.step() }
            val dirty = a.catchmentDirty to a.linksDirty
            look(a)
            assertEquals(dirty, a.catchmentDirty to a.linksDirty)
            assertEquals(b.checksum(), a.checksum())
            assertContentEquals(Save.write(b), Save.write(a))
            repeat(400 * Calendar.TICKS_PER_DAY) { a.step(); b.step() }
            assertEquals(b.checksum(), a.checksum())
        }
    }

    @Test
    fun whatItSuggestsCanBeBuiltForTheMoney() {
        val w = game(1, 1950, Region.MIXED, 10)
        val idea = assertNotNull(look(w))
        val money = w.companies[0].money
        assertTrue(w.stillPossible(0, idea, started = false))
        w.companies[0].money = idea.cost - 1
        assertTrue(!w.stillPossible(0, idea, started = false))
        w.companies[0].money = money
        assertTrue(build(w, idea))
        assertTrue(!w.stillPossible(0, idea, started = false))
        assertTrue(w.stillPossible(0, idea, started = true))
        val spent = money - w.companies[0].money
        assertEquals(0, w.companies[0].loan)
        assertTrue(spent.toDouble() / idea.cost in 0.85..1.15, "said ${idea.cost}, spent $spent")
    }

    @Test
    fun aRailwayStaysPossibleUntilItsLandGoes() {
        val w = game(1, 1900, Region.PRAIRIES, 10)
        val idea = assertNotNull(look(w))
        assertTrue(idea.train)
        assertTrue(w.stillPossible(0, idea, started = false))
        w.road[idea.a] = 5
        assertTrue(!w.stillPossible(0, idea, started = false))
    }

    @Test
    fun figuresAreRoundedToTwoPlaces() =
        assertEquals(listOf(0L, 7L, 99L, 120L, 110_000L, 100_000L), listOf(0L, 7L, 99L, 116L, 113_230L, 99_600L).map(RouteIdea::about))

    @Test
    fun noMoneyNoSuggestion() {
        val w = game(1, 1950, Region.MIXED, 10, size = 128)
        w.companies[0].money = 100
        assertEquals(null, look(w))
    }

    /** Builds what's suggested in game after game and runs it two years, beside what it was said to make. */
    @Test
    fun itMakesAboutWhatItSays() {
        val wide = System.getProperty("interchange.ideas") != null
        val off = ArrayList<Double>()
        val lines = ArrayList<String>()
        for (dl in if (System.getProperty("interchange.ideas") in listOf("relaxed", "standard")) listOf(10) else if (wide) listOf(1, 10) else listOf(1)) for (year in listOf(1850, 1900, 1950, 2000))
            for (region in if (wide) Region.entries else listOf(Region.MIXED, Region.PRAIRIES)) for (seed in if (wide && dl == 1) 1L..3L else 1L..1L) {
                val w = game(seed, year, region, dl)
                val t = System.nanoTime()
                val idea = look(w)
                val ms = (System.nanoTime() - t) / 1_000_000
                if (idea == null) { lines += "x$dl $year $region $seed: nothing ($ms ms)"; continue }
                val money = w.companies[0].money
                val ok = build(w, idea)
                val spent = money - w.companies[0].money
                val made = if (ok) run(w, 2) else emptyList()
                val mean = if (ok) made.sum() / 2 else 0
                assertTrue(ok, lines.lastOrNull())
                off += mean.toDouble() / idea.profit
                lines += "x$dl $year $region $seed: ${if (idea.train) "train" else "road"} ${w.roster[idea.model].key} x${if (idea.train) idea.cars else idea.vehicles} ${w.roster.cargo.keys[idea.cargo]} dist ${kotlin.math.abs(idea.a % 256 - idea.b % 256) + kotlin.math.abs(idea.a / 256 - idea.b / 256)}" +
                    " cost ${idea.cost} (spent $spent) says ${idea.profit} made $made ratio ${"%.2f".format(mean.toDouble() / idea.profit)} built $ok ($ms ms)"
            }
        println(lines.joinToString("\n") { "IDEA $it" })
        off.sort()
        println("IDEA ratios ${off.map { "%.2f".format(it) }} median ${"%.2f".format(off[off.size / 2])}")
        assertTrue(off.size >= 6, "only ${off.size} games had a suggestion")
        assertTrue(off.first() > 0, "one lost money")
        assertTrue(off[off.size / 2] in 0.75..1.35)
    }
}

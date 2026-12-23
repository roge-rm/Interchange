package com.rm.interchange.sim

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** A new game beginning on 1 April: its date, ground, first year's end, goals and rivals, and that a game from before stays as it was. */
class SpringStartTest {
    private fun game(year: Int = 1950, region: Region = Region.MIXED, seed: Long = 5, dayLength: Int = 1, rivals: Int = 0, goals: GoalSet = GoalSet.NONE, size: Int = 128) =
        NewGame(size, size, seed, year, region, dayLength = dayLength, rivals = rivals, goals = goals)

    private class Ground(val snow: Double, val ice: Double, val frost: Double, val wet: Double) {
        override fun toString() = "snow %.1f ice %.1f frost %.1f wet %.1f".format(snow, ice, frost, wet)
    }

    private fun ground(w: World): Ground {
        val land = (0 until w.width * w.height).filter { !w.isWater(it % w.width, it / w.width) }
        val water = (0 until w.width * w.height).filter { w.isWater(it % w.width, it / w.width) }
        fun mean(a: ByteArray, on: List<Int>) = if (on.isEmpty()) 0.0 else on.sumOf { a[it].toInt() and 255 }.toDouble() / on.size
        return Ground(mean(w.weather.snow, land), mean(w.weather.ice, water), mean(w.weather.frost, land), mean(w.weather.wet, land))
    }

    @Test
    fun aNewGameBeginsOn1April() {
        for (year in listOf(1850, 1852, 1900, 2000)) for (dl in listOf(1, 10)) {
            val w = World(game(year, dayLength = dl, size = 64).inSpring())
            assertEquals(year, Calendar.year(year, w.day))
            assertEquals(3, Calendar.month(year, w.day))
            assertEquals(1, Calendar.dayOfMonth(year, w.day))
            assertEquals(w.day * dl, w.workDay)
            assertEquals(0, w.workedDays)
            assertEquals(0, w.daysThisYear)
        }
        assertEquals(0, World(game(size = 64)).day)
    }

    /** The ground on 1 April is about what a game run through the winter to then has. */
    @Test
    fun theGroundIsRightForTheDate() {
        for (region in Region.entries) {
            val spring = ground(World(game(region = region).inSpring()))
            val run = World(game(region = region))
            while (run.day < Calendar.spring(1950)) run.step()
            val winter = ground(run)
            val january = ground(World(game(region = region)))
            println("$region: spring $spring; run through $winter; 1 January $january")
            assertTrue(kotlin.math.abs(spring.ice - winter.ice) <= maxOf(8.0, winter.ice * 0.3), "$region ice $spring, $winter")
            assertTrue(kotlin.math.abs(spring.snow - winter.snow) <= maxOf(8.0, winter.snow * 0.6), "$region snow $spring, $winter")
        }
        val mixed = World(game().inSpring())
        assertTrue(mixed.lookToday() != Climate.WINTER, "still winter in the mixed region")
    }

    @Test
    fun theFirstYearEndsNineMonthsOn() {
        val w = World(game(size = 64).inSpring())
        val c = w.companies[0]
        c.thisYear[Books.INCOME] = 1234
        val scale = w.costScale
        repeat((275 - 1) * Calendar.TICKS_PER_DAY) { w.step() }
        assertEquals(1950, Calendar.year(1950, w.day))
        assertEquals(1234, c.thisYear[Books.INCOME])
        assertEquals(8, c.history.size)
        assertEquals(scale, w.costScale)
        repeat(Calendar.TICKS_PER_DAY) { w.step() }
        assertEquals(1951, Calendar.year(1950, w.day))
        assertEquals(1, Calendar.dayOfMonth(1950, w.day))
        assertEquals(1234, c.lastYear[Books.INCOME])
        assertEquals(0, c.thisYear[Books.INCOME])
        assertEquals(9, c.history.size)
        assertTrue(w.costScale > scale)
        assertEquals(0, w.daysThisYear)
    }

    /** Goals ask for work in proportion to the days there are, and none is due before a year of work at any day length. */
    @Test
    fun goalsFitTheShorterFirstYear() {
        for (dl in NewGame.DAY_LENGTHS) for (seed in 1L..6L) for (set in listOf(GoalSet.DELIVERIES, GoalSet.MIXED)) {
            val from = World(game(seed = seed, dayLength = dl, goals = set))
            val spring = World(game(seed = seed, dayLength = dl, goals = set).inSpring())
            assertEquals(from.goals.size, spring.goals.size)
            for ((a, b) in from.goals.zip(spring.goals)) {
                assertEquals(a.kind, b.kind)
                if (a.kind != Goal.DELIVER && a.kind != Goal.COMPANY_VALUE) continue
                val before = a.amount.toDouble() / ((a.deadline - 1949) * 365)
                val now = b.amount.toDouble() / ((b.deadline - 1949) * 365 - 90)
                assertTrue(now / before in 0.85..1.15, "day length $dl seed $seed kind ${a.kind}: ${a.amount} by ${a.deadline}, ${b.amount} by ${b.deadline}")
            }
        }
    }

    /** A long day doesn't count the months before the game as years a rival has been in business. */
    @Test
    fun rivalsBeginWithTheSameRoutes() {
        val from = World(game(dayLength = 10, rivals = 2))
        val spring = World(game(dayLength = 10, rivals = 2).inSpring())
        for (r in spring.rivals.indices) {
            assertEquals(from.maxRoutes(from.companies[r + 1]), spring.maxRoutes(spring.companies[r + 1]))
            assertEquals(from.rivals[r].thinkOn, spring.rivals[r].thinkOn - spring.workDay)
        }
    }

    @Test
    fun twoRunsAgreeAndASaveCarriesOnTheSame() {
        val a = World(game(rivals = 2, goals = GoalSet.MIXED).inSpring())
        val b = World(game(rivals = 2, goals = GoalSet.MIXED).inSpring())
        assertEquals(a.checksum(), b.checksum())
        repeat(40 * Calendar.TICKS_PER_DAY) { a.step(); b.step() }
        assertEquals(a.checksum(), b.checksum())
        val c = Save.read(Save.write(a))
        assertEquals(a.settings, c.settings)
        assertEquals(a.checksum(), c.checksum())
        repeat(300 * Calendar.TICKS_PER_DAY) { a.step(); c.step() }
        assertEquals(a.checksum(), c.checksum())
    }

    /** A save from version 76 (0.17.0) has no start day: it keeps its date and runs on as it would have. */
    @Test
    fun aGameFromBeforeKeepsItsDate() {
        val a = World(game(rivals = 1))
        repeat(20 * Calendar.TICKS_PER_DAY) { a.step() }
        val b = Save.read(Save.write(a, version = 76))
        assertEquals(0, b.settings.startDay)
        assertEquals(20, b.day)
        assertEquals(a.checksum(records = false), b.checksum(records = false))
        val from = a.day
        repeat(5 * Calendar.TICKS_PER_DAY) { b.step() }
        assertEquals(from + 5, b.day)
    }

    /**
     * Real saves from 0.17.0 or before, named by -Pinterchange.oldSaves, keep their date: the year is still counted from
     * 1 January. Each checksum is printed, to hold against what 0.17.0 makes of the same file. With
     * -Pinterchange.oldChecksums=name:checksum,... they have to match.
     */
    @Test
    fun realGamesFromBeforeKeepTheirDate() {
        val asked = System.getProperty("interchange.oldChecksums")?.split(',')?.associate { it.substringBefore(':') to it.substringAfter(':').toLong() }
        for (old in givenSaves()) {
            val bytes = old.readBytes()
            assertTrue(savedVersion(bytes) <= SAVE_0_17, "$old is from after 0.17.0")
            val x = Save.read(bytes)
            println("OLD ${old.name}: version ${savedVersion(bytes)}, ${x.startYear} day ${x.day}, ${x.width}x${x.height}, checksum ${x.checksum(records = false)}")
            if (asked != null) assertEquals(asked[old.name], x.checksum(records = false), old.name)
            assertEquals(0, x.settings.startDay)
            assertEquals((x.tick / x.dayTicks).toInt(), x.day)
            assertEquals(x.workDay, x.workedDays)
            val y = Save.read(Save.write(x))
            val from = x.day
            repeat(5 * x.dayTicks) { x.step(); y.step() }
            assertEquals(from + 5, x.day)
            assertEquals(x.checksum(), y.checksum(), old.name)
        }
    }

    @Test
    fun howLongTheWarmUpTakes() {
        World(NewGame(256, 256, 1).inSpring())
        for (g in listOf(NewGame(1024, 1024, 1), NewGame(1024, 1024, 1).inSpring())) {
            val t = System.nanoTime()
            World(g)
            println("1024 from day ${g.startDay}: ${(System.nanoTime() - t) / 1_000_000} ms")
        }
    }
}

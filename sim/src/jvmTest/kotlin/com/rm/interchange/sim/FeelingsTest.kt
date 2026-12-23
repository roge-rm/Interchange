package com.rm.interchange.sim

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Owners, how rivals feel about other companies, and races for contracts. */
class FeelingsTest {
    private fun game(rivals: Int = 3, level: Int = RivalLevel.NORMAL, seed: Long = 7, dayLength: Int = 1) =
        World(NewGame(128, 128, seed, 1930, Region.MIXED, towns = 3, industries = 3, rivals = rivals, rivalLevel = level, dayLength = dayLength))

    private fun World.days(n: Int) = repeat(Calendar.TICKS_PER_DAY * n) { step() }

    /** Steps to the first day of the next month. */
    private fun World.toMonth() {
        val m = Calendar.month(startYear, day)
        while (Calendar.month(startYear, day) == m) step()
    }

    /** An offer of 100 coal a month to industry 0 with [racers] after it. */
    private fun World.offer(vararg racers: Int, season: Int = Contract.ALL_YEAR, months: Int = 6): Contract {
        val now = Calendar.year(startYear, day) * 12 + Calendar.month(startYear, day)
        val k = Contract(Cargo.COAL, 0, -1, 100, months, season, if (season == Contract.BY_DATE) now + months else 0, 5_000, 10_000)
        k.offerUntil = now + 2
        k.racers = racers.map { Racer(it) }
        contracts += k
        return k
    }

    private fun World.bring(company: Int, n: Int) = contractDelivered(company, Cargo.COAL, n, null, industries[0])

    @Test
    fun ownersAreNamedTheSameEachTimeAndNoTwoShareAFamilyName() {
        for (seed in 1L..20L) {
            val w = game(7, seed = seed)
            val names = w.rivals.map { w.companies[it.company].owner }
            assertTrue(names.all { it.isNotEmpty() })
            assertEquals(names.size, names.map { it.substringAfterLast(' ') }.toSet().size, "$names")
            assertEquals(names, game(7, seed = seed).let { g -> g.rivals.map { g.companies[it.company].owner } })
            assertEquals("", w.companies[0].owner)
        }
        assertNotEquals(game(7, seed = 1).companies[1].owner, game(7, seed = 2).companies[1].owner)
    }

    @Test
    fun feelingsFadeAndKeepTheReasonThatWeighsMost() {
        val f = Feelings()
        f.move(0, -30, Why.CONTRACT, 4)
        f.move(0, -4, Why.TOWN, 1)
        assertEquals(-34, f.feel[0])
        assertEquals(Why.CONTRACT, f.why[0])
        repeat(20) { f.move(0, -30, Why.CONTRACT, 5) }
        assertEquals(-FEEL_MOST, f.feel[0])
        assertEquals(5, f.about[0])
        val w = World(NewGame(128, 128, 7, 1930, Region.MIXED, towns = 3, industries = 0, rivals = 1, rivalLevel = RivalLevel.EASY))
        val g = w.rivals[0].feelings
        g.move(0, -30, Why.CRASH, 0)
        repeat(3) { w.toMonth() }
        assertEquals(-27, g.feel[0])
        repeat(27) { w.feelingsMonth() }
        assertEquals(0, g.feel[0])
        assertEquals(Why.NONE, g.why[0])
        assertFalse(g.any)
    }

    @Test
    fun acceptingWithNobodyElseAfterItTakesItAtOnce() {
        val w = game()
        val k = w.offer()
        w.apply(Command.AcceptContract(0, 0))
        assertEquals(Contract.RUNNING, k.status)
        assertEquals(0, k.company)
        assertTrue(k.racers.isEmpty())
    }

    @Test
    fun aRaceGoesToTheFirstToBringEnoughAndTheLoserMindsIt() {
        val w = game()
        w.contracts.clear()
        val k = w.offer(1)
        // What comes before the race starts counts for nobody.
        w.bring(1, 50)
        w.apply(Command.AcceptContract(0, 0))
        w.apply(Command.AcceptContract(0, 0))
        assertEquals(Contract.RACING, k.status)
        assertEquals(listOf(1, 0), k.racers.map { it.company })
        w.bring(1, 50)
        w.bring(0, 99)
        // Another company's coal is nobody's in the race.
        w.bring(2, 500)
        w.days(1)
        assertEquals(Contract.RACING, k.status)
        w.bring(0, 1)
        w.days(1)
        assertEquals(Contract.RUNNING, k.status)
        assertEquals(0, k.company)
        assertEquals(0, k.count)
        assertTrue(w.news.any { it.kind == News.RACE_WON && it.about == 0 })
        val f = w.rivals.first { it.company == 1 }.feelings
        assertEquals(-30, f.feel[0])
        assertEquals(Why.CONTRACT, f.why[0])
        assertEquals(0, w.rivals.first { it.company == 2 }.feelings.feel[0])
        assertEquals(StopKind.Contracts, w.stopKind(News(News.RACE_WON, 0, 0), 0))
        assertNull(w.stopKind(News(News.RACE_WON, 0, 0), 2))
    }

    @Test
    fun aRivalCanWinAndTheContractPaysIt() {
        val w = game()
        w.contracts.clear()
        val k = w.offer(1)
        w.apply(Command.AcceptContract(0, 0))
        w.bring(1, 100)
        w.days(1)
        assertEquals(1, k.company)
        w.contractsMonth()
        w.bring(1, 100)
        w.contractsMonth()
        assertEquals(1, k.met)
        // The player's list has the contract no more.
        assertTrue(w.contractViews(0).none { it.id == 0 })
    }

    @Test
    fun aTotalByADateIsPaidToWhoeverBringsItFirst() {
        val w = game()
        w.contracts.clear()
        val k = w.offer(1, season = Contract.BY_DATE)
        w.apply(Command.AcceptContract(0, 0))
        val before = w.companies[0].thisYear[Books.INCOME]
        w.bring(0, 100)
        w.racesDay()
        assertEquals(Contract.DONE, k.status)
        assertEquals(before + w.pay(k.reward), w.companies[0].thisYear[Books.INCOME])
    }

    @Test
    fun aRaceNobodyWinsLapsesWithNoPenaltyAndTheLeaderTakesItIfThereIsOne() {
        for (brought in listOf(0, 30, 60)) {
            val w = game()
            w.contracts.clear()
            val k = w.offer(1)
            w.apply(Command.AcceptContract(0, 0))
            w.bring(0, brought)
            k.raceUntil = Calendar.year(w.startYear, w.day) * 12 + Calendar.month(w.startYear, w.day)
            val out = w.companies[0].thisYear[Books.INCOME]
            w.days(1)
            w.contractsMonth()
            assertEquals(if (brought >= 50) Contract.RUNNING else Contract.LAPSED, k.status)
            assertEquals(out, w.companies[0].thisYear[Books.INCOME])
        }
    }

    @Test
    fun aCompanyGoneLeavesTheRaceToTheOther() {
        val w = game()
        w.contracts.clear()
        val k = w.offer(1)
        w.apply(Command.AcceptContract(0, 0))
        w.rivals.first { it.company == 2 }.feelings.move(1, -40, Why.CRASH, 0)
        w.dissolve(w.companies[1])
        w.racesDay()
        assertEquals(Contract.RUNNING, k.status)
        assertEquals(0, k.company)
        assertEquals(0, w.rivals.first { it.company == 2 }.feelings.feel[1])
        // Its owner is kept for old news.
        assertTrue(w.companies[1].owner.isNotEmpty())
        assertNull(w.ownerView(1))
    }

    @Test
    fun aGrudgeIsToldOnceAndNotTooOften() {
        val w = game()
        for (r in w.rivals) { r.feelings.move(0, -90, Why.CRASH, 0) }
        fun told() = w.chronicle.filter { it.kind == News.GRUDGE }
        w.feelingsMonth()
        w.feelingsMonth()
        assertEquals(1, told().size)
        val n = told()[0].about
        assertEquals(0, n shr 8 and 255)
        assertEquals(Why.CRASH, n shr 16)
        assertEquals(StopKind.Companies, w.stopKind(News(News.GRUDGE, n, 0), 0))
        assertNull(w.stopKind(News(News.GRUDGE, n, 0), 1))
        w.rivalNewsOn = w.workDay - RIVAL_NEWS_DAYS
        w.feelingsMonth()
        assertEquals(2, told().map { it.about }.toSet().size)
    }

    @Test
    fun aGrudgeTiltsWhatARivalGoesFor() {
        val w = game(5, RivalLevel.HARD)
        assertNull(w.leaningOf(w.rivals[0]))
        fun served() = w.stations.firstOrNull { it != null && !it.waypoint && it.lastCall[Cargo.PASSENGERS] >= 0 && w.stationTown(it) != null }
        for (month in 1..60) if (served() == null) w.days(30)
        val s = served()!!
        val r = w.rivals.first { it.company != s.owner }
        val t = w.stationTown(s)!!.id
        val other = w.towns.first { it.id != t }.id
        r.feelings.forget(s.owner)
        r.feelings.move(s.owner, GRUDGE, Why.CRASH, 0)
        assertEquals(125, w.leaningOf(r)!!.towns(100, t, other).coerceAtMost(125))
        r.feelings.forget(s.owner)
        r.feelings.move(s.owner, RESPECT, Why.KEPT, 0)
        assertEquals(75, w.leaningOf(r)!!.towns(100, t, t))
    }

    @Test
    fun servingTheSameTownsCoolsARival() {
        val w = game(2, RivalLevel.HARD)
        w.days(365 * 4)
        assertTrue(w.rivals.any { r -> r.feelings.why.any { it == Why.TOWN || it == Why.INDUSTRY } }, "nobody minds sharing")
        // Never past what sharing alone can do without a crash or a lost contract.
        for (r in w.rivals) assertTrue(r.feelings.feel.all { it in -FEEL_MOST..FEEL_MOST })
    }

    @Test
    fun aSaveInTheMiddleOfARaceKeepsStep() {
        val w = game(3, RivalLevel.HARD)
        w.days(200)
        w.contracts.clear()
        val k = w.offer(1, 2)
        w.apply(Command.AcceptContract(0, 0))
        w.bring(2, 40)
        w.rivals[0].feelings.move(0, -60, Why.CRASH, 1)
        val bytes = Save.write(w)
        val copy = Save.read(bytes)
        assertEquals(w.checksum(), copy.checksum())
        assertTrue(Save.write(copy).contentEquals(bytes))
        assertEquals(listOf(0, 40, 0), copy.contracts[0].racers.map { it.count })
        assertEquals(k.raceUntil, copy.contracts[0].raceUntil)
        assertEquals(w.companies.map { it.owner }, copy.companies.map { it.owner })
        repeat(420) {
            w.days(1)
            copy.days(1)
            assertEquals(w.checksum(), copy.checksum(), "out of step on day $it")
        }
    }

    @Test
    fun aSaveFromBeforeOwnersGetsTheOnesItWouldHaveHad() {
        val w = game()
        w.days(100)
        val old = Save.read(Save.write(w, version = 79))
        assertEquals(w.companies.map { it.owner }, old.companies.map { it.owner })
        assertTrue(old.rivals.none { it.feelings.any })
        assertEquals(w.checksum(records = false), old.checksum(records = false))
    }

    @Test
    fun racesComeUpByThemselves() {
        var races = 0
        for (seed in 1L..2L) {
            val w = World(NewGame(256, 256, seed, 1950, rivals = 5, rivalLevel = RivalLevel.HARD, dayLength = 1))
            repeat(365 * 8) { w.days(1) }
            races += w.contracts.count { it.racers.isNotEmpty() }
            println("RACES seed $seed: ${w.contracts.size} offered, ${w.contracts.count { it.racers.isNotEmpty() }} with rivals, ${w.contracts.count { it.company > 0 }} taken, news ${w.chronicle.filter { it.kind >= News.RACE_WON }.groupingBy { it.kind }.eachCount()}")
        }
        assertTrue(races > 0, "no rival went for a contract")
    }

    /** Every save under the folder -Pinterchange.oldSaves names loads, names its owners and keeps step with a copy. Skipped without it. */
    @Test
    fun oldSavesLoad() {
        val dir = System.getProperty("interchange.oldSaves")?.let { File(it) } ?: return
        val files = dir.walk().filter { it.extension == "ichg" }.sorted().toList()
        assertTrue(files.isNotEmpty())
        for (f in files) {
            val w = Save.read(f.readBytes())
            val copy = Save.read(Save.write(w))
            assertTrue(w.rivals.all { w.companies[it.company].gone || w.companies[it.company].owner.isNotEmpty() })
            repeat(Calendar.TICKS_PER_DAY * 70) { w.step(); copy.step() }
            assertEquals(w.checksum(), copy.checksum(), f.name)
            println("OLD ${f.name}: ${w.rivals.map { w.companies[it.company].owner }}")
        }
    }
}

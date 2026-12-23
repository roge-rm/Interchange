package com.rm.interchange.sim

import java.io.File
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * Writes a saved game of rivals with owners, rivals.ichg with its .info, into the folder -Pinterchange.rivalShow names:
 * eight years of four hard rivals, one with a grudge against company 0, one that respects it, and a contract company 0
 * and a rival are both after. Skipped without it.
 */
class RivalShowcase {
    @Test
    fun write() {
        val out = System.getProperty("interchange.rivalShow")?.let { File(it) } ?: return
        out.mkdirs()
        val w = World(NewGame(256, 256, 3, 1950, Region.MIXED, rivals = 4, rivalLevel = RivalLevel.HARD))
        fun days(n: Int) = repeat(n * Calendar.TICKS_PER_DAY) { w.step() }
        days(365 * 8)
        w.companies[0].money = 2_000_000
        val live = w.rivals.filter { !w.companies[it.company].gone }
        val k = w.contracts.firstOrNull { it.status == Contract.OFFERED } ?: Contract(Cargo.COAL, 0, -1, 100, 12, Contract.ALL_YEAR, 0, 5_000, 10_000).also { w.contracts += it }
        k.offerUntil = Calendar.year(w.startYear, w.day) * 12 + Calendar.month(w.startYear, w.day) + 2
        k.racers = live.take(2).map { Racer(it.company) }
        w.apply(Command.AcceptContract(0, w.contracts.indexOf(k)))
        assertTrue(k.status == Contract.RACING)
        k.raceUntil = k.offerUntil + 1
        k.racers[0].count = k.amount * 2 / 3
        k.racers[2].count = k.amount / 3
        live[0].feelings.move(0, -30, Why.CONTRACT, w.contracts.indexOf(k))
        live[0].feelings.move(0, -50, Why.CRASH, 0)
        live[1].feelings.move(0, 60, Why.LENT, -1)
        live[2].feelings.move(0, -20, Why.TOWN, live[2].routes.firstOrNull()?.townA ?: 0)
        w.rivalNewsOn = w.workDay - RIVAL_NEWS_DAYS
        days(32)
        val g = w.settings
        File(out, "rivals.ichg").writeBytes(Save.write(w))
        File(out, "rivals.info").writeText("day=${w.day}\nstartYear=${g.startYear}\nmoney=${w.companies[0].money}\nwidth=${g.width}\nheight=${g.height}\nregion=${g.region.ordinal}\n")
        for (c in w.companies) println("SHOW ${c.name}: ${c.owner} ${w.rivals.firstOrNull { it.company == c.id }?.feelings?.feel?.toList()}")
        for (n in w.chronicle.filter { it.kind in News.RACE_WON..News.RIVAL_MOVE }.takeLast(12)) println("SHOW news ${n.kind} ${n.about}")
    }
}

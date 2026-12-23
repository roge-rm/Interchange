package com.rm.interchange.sim

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** Names given by players, vehicles' histories, and companies' yearly figures, milestones and decades. */
class RecordsTest {
    private fun World.days(n: Int) = repeat(Calendar.TICKS_PER_DAY * n) { step() }

    /** A game from [year] with two years of the scripted player behind it. */
    private fun line(year: Int = 1965, rivals: Int = 0, startDay: Int = 0): World {
        val w = World(NewGame(128, 128, 7, year, Region.MIXED, towns = 3, industries = 0, rivals = rivals, startDay = startDay))
        val p = Player(w)
        p.play(2)
        return w
    }

    private fun World.reached(m: Milestone, company: Int = 0) = companies[company].record.reached[m.ordinal]

    @Test
    fun namesAreCleanedKeptApartAndPutBack() {
        val w = line()
        val stations = w.stations.filterNotNull().filter { it.owner == 0 && !it.waypoint }
        assertTrue(stations.size >= 2)
        val (a, b) = stations
        val was = a.name
        w.apply(Command.Rename(0, Named.STATION, a.id, "  Old \n  Mill\u200b\u202e  Road "))
        assertEquals("Old Mill Road", a.name)
        w.apply(Command.Rename(0, Named.STATION, b.id, "old mill road"))
        assertTrue(b.name != "old mill road", "two the same")
        w.apply(Command.Rename(0, Named.STATION, b.id, "x".repeat(200)))
        assertEquals(PLACE_NAME_MOST, b.name.length)
        // An emoji on the limit isn't cut in half.
        w.apply(Command.Rename(0, Named.STATION, b.id, "x".repeat(PLACE_NAME_MOST - 1) + "\uD83D\uDE82\uD83D\uDE82"))
        assertTrue(!b.name.last().isHighSurrogate())
        w.apply(Command.Rename(0, Named.STATION, a.id, "   "))
        assertTrue(a.name.isNotEmpty() && a.name != "Old Mill Road", "was $was, now ${a.name}")
        // Things that aren't there do nothing.
        for (what in -1..7) for (id in listOf(-1, 9_999)) w.apply(Command.Rename(0, what, id, "Nowhere"))

        val v = w.roadVehicles.filterNotNull().firstOrNull { it.owner == 0 } ?: w.trains.filterNotNull().first { it.owner == 0 }
        val what = if (v is Train) Named.TRAIN else Named.ROAD
        w.apply(Command.Rename(0, what, v.id, "Bluebird"))
        assertEquals("Bluebird", v.name)
        val c = Save.read(Save.write(w))
        assertEquals(w.checksum(), c.checksum())
        assertEquals(b.name, c.stations[b.id]!!.name)
        w.apply(Command.Rename(0, what, v.id, ""))
        assertEquals("", v.name)
    }

    @Test
    fun onlyItsOwnerNamesAStationAndTheTownsFavouriteATown() {
        val w = line(rivals = 1)
        val t = w.towns[0]
        // Alone among people, whatever the town thinks.
        t.approval[0] = -500
        w.apply(Command.Rename(0, Named.TOWN, t.id, "Dansville"))
        assertEquals("Dansville", t.name)
        w.apply(Command.Rename(0, Named.TOWN, t.id, " "))
        assertEquals("Dansville", t.name)
        w.apply(Command.Rename(0, Named.TOWN, w.towns[1].id, "DANSVILLE"))
        assertTrue(w.towns[1].name != "DANSVILLE")
        // A rival company doesn't.
        w.apply(Command.Rename(w.rivals[0].company, Named.TOWN, t.id, "Rivalton"))
        assertEquals("Dansville", t.name)
        // With a second player it's the one the town thinks best of.
        w.apply(Command.NewCompany(w.companies.size, "Second"))
        val second = w.companies.last()
        assertTrue(w.human(second.id) && w.companies.size == 3, "no second player")
        t.approval.fill(0)
        w.apply(Command.Rename(0, Named.TOWN, t.id, "Tied"))
        assertEquals("Dansville", t.name)
        t.approval[second.id] = 50
        w.apply(Command.Rename(0, Named.TOWN, t.id, "Mine"))
        assertEquals("Dansville", t.name)
        w.apply(Command.Rename(second.id, Named.TOWN, t.id, "Theirs"))
        assertEquals("Theirs", t.name)
        val s = w.stations.first { it != null && it.owner == 0 }!!
        val name = s.name
        w.apply(Command.Rename(second.id, Named.STATION, s.id, "Taken"))
        assertEquals(name, s.name)
    }

    @Test
    fun renamingGoesOverTheWire() {
        for (what in Named.STATION..Named.AIRCRAFT) {
            val c = Command.Rename(3, what, 12, "Saint-Jérôme \uD83D\uDE82")
            assertEquals(c, Codec.decode(Codec.encode(c)))
        }
    }

    @Test
    fun aVehiclesHistoryStaysSmall() {
        val log = VehicleLog()
        for (y in 0 until 200) {
            log.endYear(1850 + y, 10L)
            for (k in 0 until VehicleEvent.COUNT) log.add(k, y * 365)
        }
        assertEquals(LOG_YEARS, log.years.size)
        assertEquals(2_000L, log.total)
        assertEquals(10L * 10 to 10, log.since(2040))
        assertTrue(log.events.size <= LOG_EVENTS + VehicleEvent.COUNT)
        assertEquals(LOG_EVENTS, log.events.count { !VehicleEvent.single(it.kind) })
        assertEquals(1, log.events.count { it.kind == VehicleEvent.BOUGHT })
        assertEquals(199 * 365, log.events.last().day)
    }

    @Test
    fun aLineIsWrittenUpAndTwoRunsAgree() {
        val a = line()
        val b = line()
        assertEquals(a.checksum(), b.checksum())
        val r = a.companies[0].record
        assertEquals(listOf(1965, 1966), r.years.map { it.year })
        assertEquals(r.delivered.sum(), r.years.sumOf { it.people + it.freight } + r.people + r.freight)
        assertEquals(a.companies[0].lastYear.sum(), r.years.last().profit)
        val v = (a.trains + a.roadVehicles).filterNotNull().filter { it.owner == 0 }.minBy { it.log.events.first().day }
        assertEquals(VehicleEvent.BOUGHT, v.log.events.first().kind)
        assertTrue(v.log.events.any { it.kind == VehicleEvent.FIRST_DELIVERY })
        assertEquals(v.profitLastYear, v.log.years.last())
        assertTrue(a.reached(Milestone.FIRST_DELIVERY) > 0)
        // Each told once.
        for (m in Milestone.entries) assertTrue(a.chronicle.count { it.kind == News.MILESTONE && it.about == m.ordinal } <= 1, "$m twice")
        // The rest of the records come through a save, and both go on the same.
        val c = Save.read(Save.write(a))
        assertEquals(a.checksum(), c.checksum())
        assertEquals(emptyList(), partsDiffer(a, c).filter { it == "companies" || it == "towns" })
        a.days(400); c.days(400)
        assertEquals(a.checksum(), c.checksum())
        assertEquals(r.reached.toList(), c.companies[0].record.reached.toList())
    }

    /** Every part of the records that's saved shows in the checksum, so a copy that differs in one is found out. */
    @Test
    fun theChecksumTakesInEveryRecord() {
        val w = line(1967, rivals = 1)
        w.days(365 + 3)
        // A span too, for its owner.
        w.spans += Span(w.spans.size, 0, false, Spans.TRUSS, 1, 1, 5, 1, 4)
        val bytes = Save.write(w)
        val was = w.checksum()
        fun row(d: DecadeRow, from: Int = d.from, of: Int = d.of, value: Long = d.value, profit: Long = d.profit, best: VehicleResult? = d.best, townTo: Int = d.townTo, cargo: LongArray = d.cargo) =
            DecadeRow(from, d.year, d.rank, of, value, profit, best, d.worst, d.town, d.townFrom, townTo, cargo)
        fun decade(change: (DecadeRow) -> DecadeRow): (World) -> Unit = { x -> x.companies[0].record.decades.let { it[0] = change(it[0]) } }
        val v = w.roadVehicles.indexOfFirst { it != null && it.log.years.isNotEmpty() }
        val list = if (v >= 0) 1 else 0
        val at = if (v >= 0) v else w.trains.indexOfFirst { it != null && it.log.years.isNotEmpty() }
        fun log(change: (VehicleLog) -> Unit): (World) -> Unit = { x -> change(x.fleets[list][at]!!.log) }
        val changes = mapOf<String, (World) -> Unit>(
            "span owner" to { it.spans.last()!!.owner = 1 },
            "since" to { it.companies[0].record.since++ },
            "delivered" to { it.companies[0].record.delivered[0]++ },
            "delivered before" to { it.companies[0].record.deliveredBefore[0]++ },
            "people" to { it.companies[0].record.people++ },
            "freight" to { it.companies[0].record.freight++ },
            "borrowed" to { x -> x.companies[0].record.let { it.borrowed = !it.borrowed } },
            "winter" to { x -> x.companies[0].record.let { it.winter = !it.winter } },
            "winter runs" to { it.companies[0].record.winterRuns++ },
            "winter snow" to { x -> x.companies[0].record.let { it.winterSnow = !it.winterSnow } },
            "decade from" to decade { row(it, from = it.from - 1) },
            "decade of" to decade { row(it, of = it.of + 1) },
            "decade value" to decade { row(it, value = it.value + 1) },
            "decade profit" to decade { row(it, profit = it.profit + 1) },
            "decade best" to decade { d -> row(d, best = d.best!!.let { VehicleResult(it.ref, it.name + "x", it.number, it.model, it.profit) }) },
            "decade town" to decade { row(it, townTo = it.townTo + 1) },
            "decade cargo" to decade { d -> row(d, cargo = d.cargo.copyOf().also { it[0]++ }) },
            "town at month start" to { it.towns[0].monthStart++ },
            "town at decade start" to { it.towns[0].decadeStart++ },
            "vehicle years" to log { it.years[0]++ },
            "vehicle last year" to log { it.lastYear++ },
            "vehicle years before" to log { it.before++ },
            "vehicle best" to log { it.best++ },
            "vehicle delivered" to log { it.delivered = !it.delivered },
            "vehicle broken" to log { it.broken++ },
        )
        val missed = changes.filter { (_, change) -> Save.read(bytes).also(change).checksum() == was }.keys
        assertEquals(emptySet(), missed)
    }

    @Test
    fun anOlderSaveStartsQuietly() {
        val a = line()
        val before = a.checksum(records = false)
        val old = Save.write(a, version = 77)
        val b = Save.read(old)
        assertEquals(before, b.checksum(records = false), "loaded differently")
        val told = b.news.count { it.kind == News.MILESTONE }
        assertEquals(CompanyRecord.BEFORE, b.reached(Milestone.FIRST_DELIVERY))
        assertEquals(CompanyRecord.BEFORE, b.reached(Milestone.YEAR_PROFIT))
        assertTrue(b.companies[0].record.reached.none { it >= 0 })
        assertTrue((b.trains + b.roadVehicles).filterNotNull().all { it.log.events.single().kind == VehicleEvent.AS_NEW })
        // Every first it had before stays quiet through two more years.
        val had = Milestone.entries.filter { a.reached(it) >= 0 }
        b.days(730)
        for (m in had) if (b.reached(m) >= 0) println("again: $m at ${b.reached(m)}")
        assertTrue(had.none { b.reached(it) >= 0 }, "told again: ${had.filter { b.reached(it) >= 0 }}")
        assertEquals(0, told, "told of what it had done before")
        val c = Save.read(old)
        val d = Save.read(old)
        assertEquals(c.checksum(), d.checksum())
    }

    @Test
    fun milestonesWorkInAnyYear() {
        for (year in listOf(1840, 1905, 2050)) {
            val w = line(year)
            assertTrue(w.reached(Milestone.FIRST_DELIVERY) > 0, "$year: nothing delivered")
            assertEquals(CompanyRecord.NOT, w.reached(Milestone.CENTURY))
        }
    }

    @Test
    fun nothingIsReachedByDoingNothing() {
        val w = World(NewGame(128, 128, 7, 1950, Region.MIXED, towns = 5, industries = 4, rivals = 1))
        w.days(3 * 365)
        val got = Milestone.entries.filter { w.reached(it) != CompanyRecord.NOT }
        assertTrue(got.all { it == Milestone.TOP_COMPANY }, "reached $got")
    }

    @Test
    fun aDecadeIsSummedUpAtItsTurn() {
        val w = line(1967, rivals = 1)
        val r = w.companies[0].record
        assertEquals(0, r.decades.size)
        w.days(365 + 3)
        assertEquals(1970, Calendar.year(w.startYear, w.day))
        val d = r.decades.single()
        assertEquals(1970, d.year)
        assertEquals(1967, d.from)
        assertEquals(w.goingCompanies(), d.of)
        assertEquals(r.years.sumOf { it.profit }, d.profit)
        assertNotNull(d.best)
        assertTrue(d.cargo.sum() > 0)
        assertEquals(1, w.chronicle.count { it.kind == News.DECADE } + if (w.chronicle.none { it.kind == News.DECADE }) w.news.count { it.kind == News.DECADE } else 0)
        val c = Save.read(Save.write(w))
        assertEquals(d.cargo.toList(), c.companies[0].record.decades.single().cargo.toList())
        assertEquals(w.checksum(), c.checksum())
    }

    /** Real saves from 0.17.0 or before, named by -Pinterchange.oldSaves: they load, start quietly, run alike, and what the records add. */
    @Test
    fun realSaves() {
        for (file in givenSaves()) {
            val bytes = file.readBytes()
            assertTrue(savedVersion(bytes) <= SAVE_0_17, "$file is from after 0.17.0")
            val a = Save.read(bytes)
            val b = Save.read(bytes)
            assertTrue(a.companies.all { c -> c.record.reached.none { it >= 0 } })
            assertEquals(0, a.news.count { it.kind == News.MILESTONE })
            assertEquals(a.checksum(), b.checksum())
            val had = a.companies[0].record.reached.count { it == CompanyRecord.BEFORE }
            val v77 = Save.write(a, version = 77).size
            val v78 = Save.write(a).size
            a.days(400); b.days(400)
            assertEquals(a.checksum(), b.checksum())
            println("SAVE ${file.name} ${a.startYear} day ${a.day}: $had had, then ${Milestone.entries.filter { a.reached(it) >= 0 }}, $v77 to $v78 bytes, 400 days on ${Save.write(a, version = 77).size} to ${Save.write(a).size}")
            // As full as it gets: 200 years, each vehicle with all its years and events.
            var x = 1
            fun rnd(n: Int): Int { x = x * 1103515245 + 12345; return (x ushr 8) % n }
            for (l in a.fleets) for (v in l) if (v != null) { for (y in 0 until 40) v.log.endYear(1900 + y, rnd(60_000).toLong()); for (k in 0 until 20) v.log.add(k % VehicleEvent.COUNT, rnd(70_000), 1) }
            for (c in a.companies) for (y in 0 until 200) c.record.years += YearRow(1850 + y, rnd(9_000_000).toLong(), rnd(900_000).toLong(), rnd(90_000).toLong(), rnd(90_000).toLong())
            println("SAVE full: ${a.fleets.sumOf { l -> l.count { it != null } }} vehicles, ${a.companies.size} companies, ${Save.write(a, version = 77).size} to ${Save.write(a).size}")
        }
    }
}

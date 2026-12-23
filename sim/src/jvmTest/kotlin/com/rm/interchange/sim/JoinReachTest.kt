package com.rm.interchange.sim

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/** A copy taken part way through a day has to pick what rivals open next as the first does, by which stations reach what. */
class JoinReachTest {
    /** A rival with a railway job that comes to nothing next tick, so it goes on to open a truck route, part way through a day. */
    private fun world(seed: Long): World {
        val w = World(NewGame(128, 128, seed, 1950, Region.MIXED, towns = 3, industries = 3, rivals = 1, rivalLevel = RivalLevel.NORMAL))
        val r = w.rivals[0]
        r.thinkOn = Int.MAX_VALUE
        r.style = RivalStyle.GENERAL
        w.companies[r.company].money = 10_000_000
        w.companies[0].money = 10_000_000
        return w
    }

    private fun World.failJob() {
        // Far too little to carry for a line to pay in a year.
        val (a, b) = industries
        val pick = RailPick(a.id, b.id, Cargo.COAL, 1, railSite(a, b.x, b.y), railSite(b, a.x, a.y))
        rivals[0].job = RailJob(listOf(pick), 1, loose = false).also { it.running = 0; it.from = 1; it.opensLeft = 0 }
    }

    /** A stop of company 0's that reaches [ind], or null if there's no room for one. */
    private fun World.stopBy(ind: Industry): Station? {
        for (y in ind.y - 4..ind.y + 8) for (x in ind.x - 4..ind.x + 8) {
            if ((-1..1).any { !inside(x + it, y) || road[index(x + it, y)].toInt() != 0 }) continue
            apply(Command.Road(0, x - 1, y, x + 1, y, Surface.PAVED, remove = false))
            val n = stations.size
            apply(Command.RoadStop(0, x, y))
            val s = stations.getOrNull(n) ?: continue
            workOutCatchment()
            if (stationIndustries[s.id]?.contains(ind.id) == true) return s
        }
        return null
    }

    private fun World.midday() = repeat(Calendar.TICKS_PER_DAY + 30) { step() }

    private fun opened(w: World) = w.rivals[0].routes.map { listOf(it.townA, it.townB, it.cargo) }

    /** Runs [w] and a copy taken now on through the job, and gives what the rival opened. */
    private fun bothWays(w: World, what: String): List<List<Int>> {
        w.failJob()
        val copy = Save.read(Save.write(w))
        assertEquals(w.checksum(), copy.checksum())
        while (w.rivals[0].job?.running == 0) {
            w.step(); copy.step()
            assertEquals(opened(w), opened(copy), what)
            assertEquals(w.checksum(), copy.checksum(), "$what: out of step at tick ${w.tick}")
        }
        repeat(Calendar.TICKS_PER_DAY * 3) { w.step(); copy.step() }
        assertEquals(w.checksum(), copy.checksum(), what)
        return opened(w)
    }

    @Test
    fun aGrudgeCountsTheSameOnACopyTakenMidday() {
        var mattered = 0
        var tried = 0
        for (seed in 1L..4L) for (k in world(seed).industries.indices) {
            val w = world(seed)
            if (w.stopBy(w.industries[k]) == null) continue
            tried++
            w.midday()
            val plain = Save.read(Save.write(w))
            plain.failJob()
            while (plain.rivals[0].job?.running == 0) plain.step()
            w.rivals[0].feelings.move(0, -60, Why.CONTRACT, 0)
            if (bothWays(w, "seed $seed, stop by industry $k") != opened(plain)) mattered++
        }
        assertTrue(mattered > 0, "the grudge never changed what was opened in $tried goes")
    }

    @Test
    fun anotherCompanysCargoIsLeftAloneOnACopyTakenMidday() {
        var mattered = 0
        for (seed in 1L..6L) {
            val first = world(seed).let { w -> w.midday(); w.failJob(); while (w.rivals[0].job?.running == 0) w.step(); opened(w).firstOrNull() } ?: continue
            val w = world(seed)
            val s = w.stopBy(w.industries[first[0]]) ?: continue
            w.midday()
            s.lastCall[first[2]] = w.tick
            if (bothWays(w, "seed $seed").firstOrNull() != first) mattered++
        }
        assertTrue(mattered > 0, "being served never changed what was opened")
    }

    /**
     * Takes [copies] of [w], [apart] ticks from one to the next, each part way through a day and with a rival's job on if
     * one comes up in the next month, and runs both on [on] ticks. What's worked out as needed has to come out the same
     * made afresh too: something it's made from changed without marking it otherwise, and a copy would differ.
     */
    private fun keepsStep(name: String, w: World, copies: Int, apart: Int, on: Int = Calendar.TICKS_PER_DAY * 6): Int {
        var pending = 0
        val differ = HashSet<String>()
        fun reach() = listOf(w.catchment.toList(), w.stationPeople.toMap(), w.industryStations.mapValues { it.value.toList() }, w.stationIndustries.mapValues { it.value.toList() })
        fun links() = listOf(w.nextHops.map { it.toMap() }, w.routeCosts.map { it.toMap() })
        for (n in 0 until copies) {
            repeat(apart) { w.step() }
            // Some with a feeling strong enough to steer what's opened.
            for ((k, r) in w.rivals.withIndex()) if (n % 6 == k) r.feelings.move((r.company + 1) % w.companies.size, if (n % 2 == 0) -70 else 70, Why.CONTRACT, 0)
            var waited = 0
            while (w.tick % Calendar.TICKS_PER_DAY == 0L || w.rivals.none { it.job != null || it.shipJob != null } && waited < Calendar.TICKS_PER_DAY * 30) { w.step(); waited++ }
            if (w.rivals.any { it.job != null || it.shipJob != null }) pending++
            val copy = Save.read(Save.write(w))
            assertEquals(w.checksum(), copy.checksum(), "$name copy $n as taken")
            for (t in 1..on) {
                w.step(); copy.step()
                if (t % 25 == 0 || t == on) assertEquals(w.checksum(), copy.checksum(), "$name copy $n, out of step by tick ${w.tick}")
            }
            differ += partsDiffer(w, copy)
            if (w.catchmentDirty) continue
            val had = reach()
            val linked = if (w.linksDirty) null else links()
            w.workOutCatchment()
            assertEquals(had, reach(), "$name: reach went stale by tick ${w.tick}")
            w.workOutLinks()
            if (linked != null) assertEquals(linked, links(), "$name: links went stale by tick ${w.tick}")
        }
        println("JOIN $name: $copies copies, $pending with a rival's job on, ${w.rivals.sumOf { it.routes.size }} routes, unlike in ${differ.sorted()}")
        return pending
    }

    @Test
    fun copiesTakenAllThroughAGameKeepInStep() {
        val w = World(NewGame(256, 256, 7, 1950, Region.MIXED, rivals = 5, rivalLevel = RivalLevel.HARD))
        assertNotEquals(0, keepsStep("new", w, copies = 30, apart = Calendar.TICKS_PER_DAY * 30 + 17), "no copy taken with a rival's job on")
    }

    /** The same from each save -Pinterchange.oldSaves names. */
    @Test
    fun copiesOfGivenGamesKeepInStep() {
        for (f in givenSaves()) keepsStep(f.name, Save.read(f.readBytes()), copies = 10, apart = Calendar.TICKS_PER_DAY * 20 + 17)
    }
}

package com.rm.interchange.sim

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** What the Needs attention window lists and what stops the clock, on a road with a stop at each end and no towns. */
class AttentionTest {
    private val fullYear = 365 * Calendar.TICKS_PER_DAY

    private fun road(to: Int = 58, buses: Int = 1): World {
        val w = World(64, 64, 1, startYear = 1965)
        for (i in w.corners.indices) w.corners[i] = 3
        w.companies[0].money = 100_000_000
        w.apply(Command.Road(0, 5, 20, to + 2, 20, Surface.PAVED, remove = false))
        w.apply(Command.Road(0, 5, 20, 5, 22, Surface.PAVED, remove = false))
        w.apply(Command.Garage(0, 5, 23, Track.YM))
        w.apply(Command.RoadStop(0, 8, 20))
        w.apply(Command.RoadStop(0, to, 20))
        w.buy(buses)
        return w
    }

    private fun World.buy(buses: Int, model: Int = roster.engines.first { it.key == "base:new_look" }.id) {
        repeat(buses) { id ->
            apply(Command.BuyRoadVehicle(0, 0, model))
            apply(Command.RoadOrder(0, id, Command.TrainOrder.ORDERS, intArrayOf(0, 1)))
            apply(Command.RoadOrder(0, id, Command.TrainOrder.START_STOP))
        }
    }

    /** Run into its third year, so there's a whole year and a whole month to go by. */
    private fun ranTwoYears(buses: Int = 1, to: Int = 58): World = road(to, buses).also { w -> repeat(fullYear * 2 + 40 * Calendar.TICKS_PER_DAY) { w.step() } }

    /** As if last month each bus on both legs had left [out] and [back] percent full, with more waiting than it showed. */
    private fun World.lastMonth(out: Int, back: Int) {
        val c = Cargo.PASSENGERS
        for ((leg, full) in listOf(linkKey(0, 1) to out, linkKey(1, 0) to back)) {
            val m = linkStats.getValue(leg).last
            m.departures = 6
            m.capacity[c] = 1000
            m.load[c] = full * 10
        }
        for (id in 0..1) stations[id]!!.boardedLastMonth[c] = 10
    }

    private fun World.losing(): Attention = needsAttention(0).first { it.trouble == Trouble.Losing }

    @Test
    fun aBusWithNothingToCarryLosesMoneyForThat() {
        val w = ranTwoYears()
        val row = w.losing()
        assertTrue(row.figure < 0)
        assertEquals(vehicleRef(Autorenew.ROAD, 0), row.ref)
        assertEquals(listOf(Cause.Kind.NoCargo), row.causes.map { it.kind })
    }

    @Test
    fun noCauseIsGivenInItsFirstYear() {
        val w = road()
        repeat(200 * Calendar.TICKS_PER_DAY) { w.step() }
        assertTrue(w.needsAttention(0).none { it.trouble == Trouble.Losing })
    }

    @Test
    fun fullOneWayAndEmptyTheOther() {
        val w = ranTwoYears()
        w.lastMonth(out = 90, back = 5)
        w.roadVehicles[0]!!.profitLastYear = -100
        val cause = w.losing().causes.first { it.kind == Cause.Kind.OneWay }
        assertEquals(90 to 5, cause.a to cause.b)
    }

    @Test
    fun tooManyOnlyWithMoreThanTheCargoNeeds() {
        val w = ranTwoYears(buses = 6)
        w.lastMonth(out = 15, back = 15)
        val r = w.roundTrip(w.roadVehicles[0]!!, RouteRuns(w))!!
        val year = r.couldEarn * fullYear / r.round
        // Each earning a fifth of what a good load would, before its costs.
        for (v in w.roadVehicles) v!!.profitLastYear = year / 5 - w.yearlyCost(v)
        if (w.roadVehicles[0]!!.profitLastYear >= 0) for (v in w.roadVehicles) v!!.profitLastYear = -1
        val causes = w.losingCauses(w.roadVehicles[0]!!, RouteRuns(w))
        val cause = assertNotNull(causes.firstOrNull { it.kind == Cause.Kind.TooMany }, "$causes ${causes.map { it.kind }}")
        assertEquals(6, cause.a)
        assertTrue(cause.b in 1..4, "${cause.b}")
        // Alone and as poorly filled, it's only near empty.
        for (id in 1..5) w.roadVehicles[id]!!.running = false
        val alone = w.losingCauses(w.roadVehicles[0]!!, RouteRuns(w)).map { it.kind }
        assertTrue(Cause.Kind.TooMany !in alone && Cause.Kind.Empty in alone, "$alone")
    }

    /** Short is only a cause where full loads wouldn't pay for the running, not of any short route. */
    @Test
    fun aShortRunIsCalledShortOnlyIfFullLoadsWouldntPay() {
        for (to in listOf(10, 16)) {
            val w = ranTwoYears(to = to)
            w.lastMonth(out = 90, back = 90)
            val r = w.roundTrip(w.roadVehicles[0]!!, RouteRuns(w))!!
            val causes = w.losing().causes
            assertEquals(r.couldEarn <= r.costs, causes.any { it.kind == Cause.Kind.Short && it.a == to - 8 }, "$to: ${causes.map { it.kind }}")
            // Full, and yet it earned nothing.
            assertTrue(causes.any { it.kind == Cause.Kind.NotPaid }, "$to: ${causes.map { it.kind }}")
            println("SHORT $to earns ${r.couldEarn} costs ${r.costs}")
        }
    }

    /** Riders going nowhere in particular with nobody living near either stop: the bus is full and earns nothing. */
    @Test
    fun ridersNoStopTakesAreTheCauseAndNotEmptiness() {
        val w = ranTwoYears()
        val v = w.roadVehicles[0]!!
        v.cargo[Cargo.PASSENGERS] += Packet(-1, 0, v.capacity(Cargo.PASSENGERS), w.tick)
        val cause = w.losing().causes.single()
        assertEquals(Cause.Kind.NotTaken, cause.kind)
        assertEquals(v.capacity(Cargo.PASSENGERS) to Cargo.PASSENGERS, cause.a to cause.b)
    }

    @Test
    fun orderAndStopComeFirst() {
        val w = ranTwoYears()
        w.roadVehicles[0]!!.running = false
        assertEquals(listOf(Cause.Kind.Stopped), w.losing().causes.map { it.kind })
    }

    @Test
    fun aLosingBusThatKeepsBreakingDownSaysWhy() {
        val w = ranTwoYears()
        w.roadVehicles[0]!!.let { it.breakdowns = 60; it.service = false }
        assertEquals(listOf(Cause.Kind.NoCargo, Cause.Kind.NoService), w.losing().causes.map { it.kind })
    }

    @Test
    fun aPlowIsNotMeantToEarn() {
        val w = road(buses = 0)
        w.buy(1, w.roster.engines.first { it.kind == VehicleKind.ROAD && it.plow != Plows.NONE && w.onSale(it) }.id)
        repeat(fullYear * 2 + 5_000) { w.step() }
        assertTrue(assertNotNull(w.roadVehicles[0]).profitLastYear < 0)
        assertEquals(emptyList(), w.lostLastYear(0))
        assertTrue(w.needsAttention(0).none { it.trouble == Trouble.Losing })
    }

    @Test
    fun onlyTheKindsChosenStopIt() {
        val w = road()
        val all = StopKind.entries.fold(0) { a, k -> a or k.bit }
        fun check(kind: Int, about: Int, kinds: Int): StopKind? {
            w.step()
            w.news += News(kind, about, w.tick)
            return Watch(w, 0, kinds).check()?.kind
        }
        assertEquals(StopKind.NewVehicle, check(News.NEW_VEHICLE, 0, StopKind.USUAL))
        assertNull(check(News.NEW_VEHICLE, 0, StopKind.Goals.bit))
        assertNull(check(News.PRODUCTION_UP, 0, StopKind.USUAL))
        assertEquals(StopKind.Industries, check(News.PRODUCTION_UP, 0, all))
        assertEquals(StopKind.Disasters, check(News.BIG_FIRE, 0, StopKind.USUAL))
        // Another company's bus sliding off is no news of this one's.
        assertEquals(StopKind.Lost, check(News.SLID, 0, StopKind.USUAL))
        w.roadVehicles[0]!!.let { assertEquals(0, it.owner) }
        w.step()
        w.news += News(News.SLID, 0, w.tick)
        assertNull(Watch(w, 1, StopKind.USUAL).check())
        // A fire spreading along the line is one stop.
        val own = 30 * w.width + 30
        for (i in own..own + 2) w.owner[i] = 0
        w.news += News(News.FIRE, own + 2, w.tick + 1)
        assertEquals(StopKind.Disasters, check(News.FIRE, own, StopKind.USUAL))
        assertNull(check(News.FIRE, own + 1, StopKind.USUAL))
        // Yesterday's news doesn't.
        w.step()
        assertNull(Watch(w, 0, all).check())
    }

    @Test
    fun aLostBusStopsItOnce() {
        val w = road()
        repeat(2_000) { w.step() }
        val watch = Watch(w, 0, StopKind.Lost.bit)
        w.apply(Command.Road(0, 30, 20, 32, 20, Surface.PAVED, remove = true))
        var stop: Stopped? = null
        var ticks = 0
        while (stop == null && ticks++ < 20_000) { w.step(); stop = watch.check() }
        assertEquals(StopKind.Lost, assertNotNull(stop, "never lost").kind)
        assertEquals(vehicleRef(Autorenew.ROAD, 0), stop.about)
        repeat(1_000) { w.step(); assertNull(watch.check()) }
        // Lost already when it's set going again.
        val again = Watch(w, 0, StopKind.Lost.bit)
        repeat(1_000) { w.step(); assertNull(again.check()) }
    }

    @Test
    fun theYearEndCountsThoseThatLostMoney() {
        val w = road(buses = 0)
        repeat(5_000) { w.step() }
        w.buy(3)
        repeat(fullYear - 5_100) { w.step() }
        fun stops(kinds: Int): Stopped? {
            val watch = Watch(w, 0, kinds)
            var out: Stopped? = null
            repeat(200) { w.step(); if (out == null) out = watch.check() }
            return out
        }
        // Bought in the year just ended, so there's no full year to go by.
        assertNull(stops(StopKind.Losing.bit))
        repeat(fullYear - 200) { w.step() }
        val stop = assertNotNull(stops(StopKind.Losing.bit))
        assertEquals(3, stop.about)
        assertEquals(0, Calendar.dayOfYear(w.startYear, w.day) / 3)
    }

    @Test
    fun aBreakdownWithABusBehindItStopsIt() {
        val w = road(buses = 2)
        repeat(3_000) { w.step() }
        val a = w.roadVehicles[0]!!
        val watch = Watch(w, 0, StopKind.Blocked.bit)
        // Kept broken down on the road till the other runs up behind it.
        var stop: Stopped? = null
        var ticks = 0
        while (stop == null && ticks++ < 20_000) {
            if (a.waiting == 0 && !a.inDepot) a.brokenFor = 50
            w.step()
            stop = watch.check()
        }
        assertEquals(vehicleRef(Autorenew.ROAD, 0), assertNotNull(stop, "never blocked").about)
    }

    /** A bus queued behind one waiting for a full load isn't stuck till that's gone on long, and then says why. */
    @Test
    fun aBusBehindOneFillingUpSaysSo() {
        val w = road(buses = 2)
        for (id in 0..1) w.apply(Command.RoadOrder(0, id, Command.TrainOrder.ORDERS, intArrayOf(0 or Order.FULL_LOAD, 1)))
        val day = Calendar.TICKS_PER_DAY
        var ticks = 0
        fun held() = w.roadVehicles.any { it!!.speed == 0 && it.waiting == 0 && !it.inDepot && it.heldTicks > day * 11 }
        while (!held() && ticks++ < day * 400) w.step()
        assertTrue(held(), "never queued")
        val back = w.roadVehicles.first { it!!.waiting == 0 }!!
        fun row() = w.needsAttention(0).firstOrNull { it.trouble == Trouble.Stuck && it.ref == vehicleRef(back) }
        assertNull(row())
        while (back.waiting == 0 && back.heldTicks < day * 61) w.step()
        assertEquals(listOf(Cause.Kind.Filling), assertNotNull(row(), "held ${back.heldTicks}").causes.map { it.kind })
        // Broken down in front instead.
        w.roadVehicles.first { it !== back }!!.apply { waiting = 0; brokenFor = 50 }
        assertEquals(listOf(Cause.Kind.Broken), assertNotNull(row()).causes.map { it.kind })
    }
}

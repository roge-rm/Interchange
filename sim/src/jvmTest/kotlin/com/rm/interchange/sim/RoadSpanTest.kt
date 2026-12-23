package com.rm.interchange.sim

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RoadSpanTest {
    private fun land(year: Int = 1965, h: (Int, Int) -> Int): World {
        val w = World(64, 64, 1, startYear = year)
        for (y in 0..64) for (x in 0..64) w.corners[w.corner(x, y)] = h(x, y).toByte()
        for (c in w.companies) c.money = 100_000_000
        return w
    }

    /** Height 6 with a valley between x = 19 and 31 down to 2, or to water with [deep]. */
    private fun valley(deep: Int = 2) = { x: Int, _: Int -> (6 - minOf(x - 19, 31 - x)).coerceIn(deep, 6) }
    private val ridge = { x: Int, _: Int -> (2 + minOf(x - 19, 31 - x)).coerceIn(2, 6) }

    private fun World.road(x0: Int, y0: Int, x1: Int, y1: Int, tram: Boolean = false) =
        apply(Command.Road(0, x0, y0, x1, y1, if (tram) Surface.DIRT else Surface.PAVED, remove = false, tram = tram))

    /** Road from x = 5 to [a] and from [b] to 45 along y = 10, a garage at the west end, and stops at 8 and 40. */
    private fun ends(w: World, a: Int, b: Int, tram: Boolean = false) {
        w.road(5, 10, a, 10)
        w.road(b, 10, 45, 10)
        w.road(5, 10, 5, 12)
        if (tram) { w.road(5, 10, a, 10, true); w.road(b, 10, 45, 10, true); w.road(5, 10, 5, 12, true) }
        w.apply(Command.Garage(0, 5, 13, Track.YM))
        w.apply(Command.RoadStop(0, 8, 10))
        w.apply(Command.RoadStop(0, 40, 10))
        assertEquals(2, w.stations.size)
    }

    private fun World.buy(key: String): RoadVehicle {
        apply(Command.BuyRoadVehicle(0, 0, roster.engines.first { it.key == "base:$key" }.id))
        val id = roadVehicles.size - 1
        apply(Command.RoadOrder(0, id, Command.TrainOrder.ORDERS, intArrayOf(0, 1)))
        apply(Command.RoadOrder(0, id, Command.TrainOrder.START_STOP))
        return assertNotNull(roadVehicles[id])
    }

    /** The stations [v] calls at in [ticks], and whether it was on the deck. */
    private fun calls(w: World, v: RoadVehicle, ticks: Int = 20_000): Pair<List<Int>, Boolean> {
        val called = ArrayList<Int>()
        var up = false
        repeat(ticks) {
            w.step()
            if (roadStepUp(v.at)) up = true
            if (v.waiting == Calendar.TICKS_PER_DAY - 1) called += w.roadStopAt(v.at)
        }
        return called to up
    }

    private fun bridged(year: Int = 1965, tram: Boolean = false, deep: Int = 2, style: Int = Spans.TRUSS): World {
        val w = land(year, valley(deep))
        ends(w, 19, 30, tram)
        w.apply(Command.RoadBridge(0, 19, 10, 30, 10, style, Surface.PAVED))
        assertEquals(1, w.spans.size)
        return w
    }

    @Test
    fun busesAndTrucksCrossAValleyAndSavesGoOnTheSame() {
        val w = bridged()
        assertEquals(10, w.deck.size)
        val bus = w.buy("new_look")
        val (called, up) = calls(w, bus)
        assertTrue(called.size >= 3 && up, "called at $called, on the deck $up")
        assertEquals(listOf(0, 1, 0), called.take(3))
        while (!roadStepUp(bus.at)) w.step()
        assertEquals(5f, w.view(0).vehicles.deck(0))
        val again = Save.read(Save.write(w))
        assertEquals(w.checksum(), again.checksum())
        assertEquals(w.spans[0]!!.roadKind, again.spans[0]!!.roadKind)
        repeat(3000) { w.step(); again.step() }
        assertEquals(w.checksum(), again.checksum())
    }

    /** Saves of version 79 and 80 marked a deck with a lower bit. */
    @Test
    fun aSaveFromVersion80WithABusOnTheDeckGoesOnTheSame() {
        val w = bridged()
        val bus = w.buy("new_look")
        repeat(4) { w.buy("new_look"); repeat(400) { w.step() } }
        while (!roadStepUp(bus.at)) w.step()
        for (version in 79..80) {
            val old = Save.read(Save.write(w, version))
            assertEquals(w.roadVehicles.map { it!!.at }, old.roadVehicles.map { it!!.at })
            assertEquals(w.roadVehicles.map { it!!.route?.toList() }, old.roadVehicles.map { it!!.route?.toList() })
            assertTrue(old.roadVehicles.any { v -> v!!.route.orEmpty().any { roadStepUp(it) } })
            assertEquals(w.checksum(), old.checksum())
            val now = Save.read(Save.write(w))
            repeat(3000) { now.step(); old.step() }
            assertEquals(now.checksum(), old.checksum())
        }
    }

    @Test
    fun aVehicleOnADeckIsOnTheBridgeOwnersRoad() {
        val w = bridged()
        for (name in listOf("Bridge", "Road")) w.apply(Command.NewCompany(w.companies.size, name))
        for (c in 1..2) w.rivals += Rival(c, -1)
        val bus = w.buy("new_look")
        while (!roadStepUp(bus.at)) w.step()
        w.spans[0]!!.owner = 1
        w.roadOwner[roadStepTile(bus.at)] = 2
        w.feelingsMonth()
        assertEquals(Why.ROADS, w.rivals[0].feelings.why[0])
        assertTrue(w.rivals[0].feelings.feel[0] < 0)
        assertEquals(0, w.rivals[1].feelings.feel[0])
    }

    private fun IntArray?.orEmpty() = this ?: IntArray(0)

    @Test
    fun twoRunsAreTheSame() {
        fun run(): Long {
            val w = bridged(deep = 0)
            repeat(4) { w.buy("new_look"); repeat(400) { w.step() } }
            repeat(6000) { w.step() }
            return w.checksum()
        }
        assertEquals(run(), run())
    }

    @Test
    fun refusals() {
        val w = land(1900, valley())
        val c = w.companies[0]
        fun why(x0: Int, y0: Int, x1: Int, y1: Int, style: Int = Spans.TRUSS, surface: Int = Surface.DIRT) = w.roadBridgeRefusal(c, Command.RoadBridge(0, x0, y0, x1, y1, style, surface))
        assertEquals(Refusal.NONE, why(19, 10, 30, 10))
        assertEquals(Refusal.NOT_STRAIGHT, why(19, 10, 30, 11))
        assertEquals(Refusal.NOT_LEVEL, why(19, 10, 31, 10))
        assertEquals(Refusal.NOT_YET, why(19, 10, 30, 10, Spans.CONCRETE))
        assertEquals(Refusal.NOT_YET, why(19, 10, 30, 10, surface = Surface.PAVED))
        assertEquals(Refusal.NOTHING_TO_SPAN, why(19, 10, 20, 10))
        assertEquals(Refusal.TOO_LONG, w.let { l -> land(1900) { x, _ -> (6 - minOf(x - 9, 31 - x)).coerceIn(2, 6) }.let { it.roadBridgeRefusal(it.companies[0], Command.RoadBridge(0, 9, 10, 30, 10, Spans.TRESTLE, Surface.DIRT)) } })
        // A road running across a head, then one along it that's a town's and goes on down, then its end.
        w.apply(Command.Road(0, 19, 8, 19, 12, Surface.DIRT, remove = false))
        val i = w.index(19, 20)
        w.apply(Command.Rail(0, 19, 25, 19, 35, Track.Y, remove = false))
        w.road[i] = (roadBit(Track.XM) or roadBit(Track.XP)).toByte()
        w.road[i + 1] = (roadBit(Track.XM) or roadBit(Track.XP)).toByte()
        assertEquals(Refusal.ENDS, why(19, 20, 30, 20))
        w.road[i + 1] = 0
        assertEquals(Refusal.NONE, why(19, 20, 30, 20))
        assertEquals(Refusal.ENDS, why(19, 30, 30, 30).also { assertTrue(w.trackAt(19, 30) != 0) })
        c.money = 10
        assertEquals(Refusal.MONEY, why(19, 40, 30, 40))
        // A bridge across the first one's deck, and rail heads on it.
        c.money = 100_000_000
        w.apply(Command.RoadBridge(0, 19, 40, 30, 40, Spans.TRUSS, Surface.DIRT))
        assertEquals(1, w.spans.size)
        assertEquals(Refusal.ENDS, why(19, 40, 30, 40))
        w.apply(Command.RoadStop(0, 19, 40))
        w.apply(Command.Rail(0, 19, 38, 19, 42, Track.Y, remove = false))
        assertEquals(0, w.stations.size)
        assertEquals(0, w.trackAt(19, 40))
    }

    @Test
    fun railAndRoadCrossUnderAndOver() {
        val w = land { _, _ -> 4 }
        // A flat road bridge over track and over another road.
        w.apply(Command.Rail(0, 20, 3, 20, 20, Track.Y, remove = false))
        w.road(23, 3, 23, 20)
        ends(w, 17, 26)
        w.apply(Command.RoadBridge(0, 17, 10, 26, 10, Spans.TRUSS, Surface.PAVED))
        val s = assertNotNull(w.spans.singleOrNull())
        assertEquals(5, s.height)
        assertEquals(Track.XP, w.rampEdge(17, 10))
        assertEquals(Track.Y, w.trackAt(20, 10))
        assertTrue(!w.crossing(w.index(20, 10)))
        // Under it again after it's built, and a road past its head doesn't lead up onto it from below.
        w.road(21, 3, 21, 20)
        assertEquals(12, w.roadEdges(w.index(21, 10)))
        w.road(18, 10, 18, 14)
        assertEquals(0, w.roadEdges(w.index(18, 10)) and roadBit(Track.XM))
        assertEquals(0, w.roadNext(roadStep(w.index(18, 10), Track.XP, Track.XM)).size)
        val (called, up) = calls(w, w.buy("new_look"))
        assertTrue(called.size >= 3 && up, "called at $called")
        // A rail bridge over a road.
        w.road(20, 40, 30, 40)
        w.apply(Command.Bridge(0, 25, 36, 25, 44, Spans.TRUSS))
        assertEquals(2, w.spans.size)
        // Blocks and trains carry on with a road deck about.
        assertTrue(!w.spans[1]!!.road)
        repeat(200) { w.step() }
    }

    @Test
    fun aTunnelGoesThroughAHill() {
        val w = land(h = ridge)
        ends(w, 18, 31)
        assertTrue(w.roadTunnelCost(w.companies[0], 19, 10, Surface.PAVED) > 0)
        w.apply(Command.RoadTunnel(0, 19, 10, Surface.PAVED))
        val s = assertNotNull(w.spans.singleOrNull())
        assertTrue(s.tunnel && s.road)
        val bus = w.buy("new_look")
        val (called, up) = calls(w, bus)
        assertTrue(called.size >= 3 && up, "called at $called")
        while (!roadStepUp(bus.at)) w.step()
        assertEquals(0, w.view(0).vehicles.cars.size)
    }

    @Test
    fun streetcarsCrossOnRailsAndOnlyThere() {
        val w = bridged(1925, tram = true)
        assertTrue(w.spans[0]!!.roadKind and TRAM != 0)
        val key = w.roster.engines.first { it.tram && it.kind == VehicleKind.ROAD && 1925 in it.from until it.until && it.capacity > 0 }.key.removePrefix("base:")
        val tram = w.buy(key)
        val (called, up) = calls(w, tram, 40_000)
        assertTrue(called.size >= 3 && up, "called at $called")
        // Not taken up from under it; with it gone they come up from the whole span.
        while (!roadStepUp(tram.at)) w.step()
        w.apply(Command.Road(0, 19, 10, 19, 10, Surface.DIRT, remove = true, tram = true))
        assertTrue(w.spans[0]!!.roadKind and TRAM != 0)
        w.roadVehicles[0] = null
        w.apply(Command.Road(0, 19, 10, 19, 10, Surface.DIRT, remove = true, tram = true))
        assertEquals(0, w.spans[0]!!.roadKind and TRAM)
        assertEquals(0, w.roadKind[w.index(30, 10)].toInt() and TRAM)
    }

    @Test
    fun aNewSpanTakesTheRailsOfAStreetEndingAtItsHead() {
        val w = land(1925, ridge)
        ends(w, 18, 31, tram = true)
        w.apply(Command.RoadTunnel(0, 19, 10, Surface.PAVED))
        assertTrue(w.spans[0]!!.roadKind and TRAM != 0)
        assertTrue(w.roadKind[w.index(19, 10)].toInt() and TRAM != 0)
    }

    @Test
    fun removalWaitsForVehiclesAndPaysHalfOnce() {
        val w = bridged()
        val bus = w.buy("new_look")
        while (!roadStepUp(bus.at)) w.step()
        w.apply(Command.Clear(0, 19, 10))
        assertNotNull(w.spans[0])
        w.apply(Command.RemoveArea(0, 18, 9, 31, 11))
        assertNotNull(w.spans[0])
        assertTrue(w.roadEdges(w.index(19, 10)) != 0)
        w.roadVehicles[0] = null
        val was = w.companies[0].money
        val quote = w.removeCost(0, Command.RemoveArea(0, 19, 10, 30, 10)).first
        w.apply(Command.RemoveArea(0, 19, 10, 30, 10))
        assertNull(w.spans[0])
        assertEquals(-quote, w.companies[0].money - was)
        assertTrue(w.deck.isEmpty() && w.spanHeads.isEmpty())
        assertEquals(0, w.roadEdges(w.index(19, 10)))
    }

    @Test
    fun aTownsRoadStaysWhenTheBridgeGoesAndRivalsUseIt() {
        val w = land(h = valley())
        for (x in 5..19) { w.road[w.index(x, 10)] = (roadBit(Track.XM) or if (x < 19) roadBit(Track.XP) else 0).toByte() }
        w.apply(Command.RoadBridge(0, 19, 10, 30, 10, Spans.TRUSS, Surface.PAVED))
        assertEquals(1, w.spans.size)
        w.road(30, 10, 40, 10)
        assertTrue(w.roadConnected(w.index(10, 10), w.index(35, 10)))
        w.apply(Command.Clear(0, 30, 10))
        assertNull(w.spans[0])
        assertEquals(roadBit(Track.XM), w.roadEdges(w.index(19, 10)))
        assertEquals(-1, w.roadOwner[w.index(19, 10)].toInt())
        assertTrue(!w.roadConnected(w.index(10, 10), w.index(35, 10)))
    }

    @Test
    fun oneWaySurfaceAndTurningOnASpan() {
        val w = bridged()
        val s = w.spans[0]!!
        // A better road over it goes the whole way, and lays none on the ground below.
        val before = w.companies[0].money
        val cost = w.roadCost(w.companies[0], Command.Road(0, 15, 10, 35, 10, Surface.HIGHWAY, remove = false))
        w.road(20, 10, 21, 10).let { w.apply(Command.Road(0, 20, 10, 21, 10, Surface.DIRT, remove = true)) }
        val mid = w.companies[0].money
        w.apply(Command.Road(0, 15, 10, 35, 10, Surface.HIGHWAY, remove = false))
        assertEquals(cost, mid - w.companies[0].money, "from $before")
        assertEquals(Surface.HIGHWAY, surfaceOf(s.roadKind))
        assertEquals(Surface.HIGHWAY, w.surfaceAt(w.index(30, 10)))
        assertEquals(0, w.roadEdges(w.index(25, 10)))
        // One-way east while a bus is on its way: turned round on the deck it comes to the head and is turned back there.
        val bus = w.buy("new_look")
        while (!roadStepUp(bus.at)) w.step()
        w.apply(Command.RoadOneWay(0, 19, 10))
        assertEquals(1, oneWayOf(s.roadKind))
        assertEquals(1, oneWayOf(w.roadKind[w.index(30, 10)].toInt()))
        w.apply(Command.RoadOrder(0, 0, Command.TrainOrder.TURN))
        assertTrue(roadStepUp(bus.at))
        var arrived = false
        repeat(8000) { w.step(); if (bus.waiting > 0 && w.roadStopAt(bus.at) == 1) arrived = true }
        assertTrue(arrived, "stuck at ${roadStepTile(bus.at)}")
    }

    @Test
    fun aBrokenDownBusHoldsTheOnesBehindAndThenTheyAllGoOn() {
        val w = bridged()
        val a = w.buy("new_look")
        while (!roadStepUp(a.at)) w.step()
        val b = w.buy("new_look")
        a.brokenFor = 4000
        repeat(3900) {
            w.step()
            if (roadPlace(a.at) == roadPlace(b.at) && roadStepExit(a.at) == roadStepExit(b.at)) assertTrue(b.along < a.along)
        }
        assertEquals(0, b.speed)
        val at = b.at
        repeat(3000) { w.step() }
        assertTrue(b.at != at)
    }

    @Test
    fun aVehicleWhoseRoadIsTakenUpTurnsBack() {
        val w = land { _, _ -> 4 }
        ends(w, 20, 21)
        w.road(20, 10, 21, 10)
        val bus = w.buy("new_look")
        while (roadStepTile(bus.at) != w.index(20, 10)) w.step()
        w.apply(Command.Road(0, 22, 10, 30, 10, Surface.DIRT, remove = true))
        repeat(2000) { w.step() }
        val at = bus.at
        repeat(400) { w.step() }
        assertTrue(bus.at != at)
    }

    @Test
    fun townsGrowAcrossButNotAtTheHeads() {
        val w = land(h = valley())
        w.road(5, 10, 18, 10)
        w.apply(Command.RoadBridge(0, 19, 10, 30, 10, Spans.TRUSS, Surface.PAVED))
        w.road(31, 10, 33, 10)
        for (i in w.road.indices) if (w.road[i].toInt() != 0) w.roadOwner[i] = -1
        val t = Town(0, "Here", 16, 10, 4).also { w.towns += it }
        for (i in w.road.indices) if (w.road[i].toInt() != 0) w.townOf[i] = 0
        repeat(6000) { w.growTown(t, 1965) }
        assertEquals(3, w.roadEdges(w.index(19, 10)))
        assertEquals(3, w.roadEdges(w.index(30, 10)))
        for (x in 20..29) assertEquals(0, w.house[w.index(x, 10)].toInt())
        assertTrue((32..60).any { x -> (0 until 64).any { y -> w.house[w.index(x, y)].toInt() != 0 } }, "nothing past the bridge")
    }

    @Test
    fun snowOnADeckComesFromItsHeadsAndATunnelIsDry() {
        val w = bridged()
        val bus = w.buy("new_look")
        w.weather.snow[w.index(19, 10)] = 20
        val near = roadStep(w.index(21, 10), Track.XM, Track.XP) or ROAD_UP
        val far = roadStep(w.index(28, 10), Track.XM, Track.XP) or ROAD_UP
        assertTrue(w.roadLimit(bus, near) < w.roadLimit(bus, far))
        val trestle = bridged(style = Spans.TRESTLE)
        assertTrue(trestle.roadLimit(bus, far) < w.roadLimit(bus, far))
    }
}

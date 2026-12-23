package com.rm.interchange.sim

/*
 * Buses, trucks and streetcars, and how they drive.
 *
 * A road vehicle is always on one step of road: a tile, the edge it came in
 * at and the edge it's leaving by (the same at a dead end, where it turns
 * round), and how far along that it is. It keeps to the right of the road.
 * Positions and speeds are in the trains' units.
 *
 * Vehicles leaving a tile by the same edge share a lane and keep their
 * distance; one won't go on to a junction while another coming in from
 * another way is on it, and none crosses the track while a train is near.
 * Routes are found across the cores, as the trains' are, then the vehicles
 * move in order of their ids.
 */

/** A save from before each company counted its own: number them in the order they were bought. */
internal fun <T> giveFleetNumbers(list: List<T?>, ownerOf: (T) -> Int, numberOf: (T) -> Int, set: (T, Int) -> Unit) {
    val used = HashMap<Int, HashSet<Int>>()
    for (v in list) if (v != null) {
        val n = numberOf(v)
        if (n > 0) used.getOrPut(ownerOf(v)) { HashSet() }.add(n)
    }
    for (v in list) if (v != null && numberOf(v) == 0) {
        val taken = used.getOrPut(ownerOf(v)) { HashSet() }
        var n = 1
        while (n in taken) n++
        set(v, n)
        taken.add(n)
    }
}

/** The smallest number from 1 that none of [owner]'s vehicles in [list] already has. */
internal fun <T> fleetNumber(owner: Int, list: List<T?>, ownerOf: (T) -> Int, numberOf: (T) -> Int): Int {
    val used = HashSet<Int>()
    for (v in list) if (v != null && ownerOf(v) == owner) {
        val n = numberOf(v)
        if (n > 0) used += n
    }
    var n = 1
    while (n in used) n++
    return n
}

/** What carries cargo and calls at stations: trains, and road vehicles. */
interface Carrier {
    val id: Int
    val owner: Int
    /** Its own name, or empty to be called by its [number] in the screen's language. */
    var name: String
    var number: Int
    var profitLastYear: Long
    /** The work day it was bought or last renewed. */
    var built: Int
    var breakdowns: Int
    var log: VehicleLog
    val cargo: Array<ArrayList<Packet>>
    var profitThisYear: Long
    val orders: ArrayList<Int>
    var order: Int
    var group: Int
    var shared: Int
    var gap: Int
    var departed: Long
    /** The station it last called at, or -1, and the tick it left there, -1 while still there: for timing links. */
    var leftFrom: Int
    var leftAt: Long
    /** Ticks it has stood held by a signal or another vehicle since [leftAt], for the link's stats. */
    var heldTicks: Int
    /**
     * For its service's timetable: the order it last left and the tick, -1 if it hasn't left one it was timed at,
     * the tick it reached its order now, -1 while on its way, and ticks it's running late, less than 0 early.
     */
    var orderLeft: Int
    var orderLeftAt: Long
    var orderReachedAt: Long
    var late: Int
    var waiting: Int
    fun capacity(c: Int): Int
    /** Its top speed, in km/h, for station ratings. */
    val topSpeed: Int
    /** The work day it was last sent in to be renewed or found its company couldn't pay, and told so since its last renewal. */
    var renewAsked: Int
    var renewFailed: Boolean
    /** Autorenew off for this vehicle whatever its company has. */
    var renewOff: Boolean
    /** Why its company's upgrade rules can't upgrade it, an [UpgradeWhy], and told so in the news since that changed. */
    var upgradeWhy: Int
    var upgradeTold: Boolean
    /**
     * With energy, a battery or hydrogen vehicle's charge or tank in [Energy.UNIT]s of a tile, more than its range
     * till first used (so full), and the tile it was last on, -1 for none, to count tiles run.
     */
    var charge: Int
    var chargeTile: Int
}

/** A step of road: [tile], the edge come in at and the edge leaving by, 28 bits at most. With [ROAD_UP] it's on a span. */
fun roadStep(tile: Int, entry: Int, exit: Int) = (tile shl 4) or (entry shl 2) or exit
fun roadStepTile(s: Int) = (s and ROAD_UP - 1) ushr 4
fun roadStepEntry(s: Int) = (s shr 2) and 3
fun roadStepExit(s: Int) = s and 3

/**
 * How long a step is, in the trains' units: straight across, round a corner, turning round in a [garage]
 * (into its middle and back out) or turning round on the road (the loop [roadPose] draws).
 */
fun roadStepLength(s: Int, garage: Boolean): Int = when {
    roadStepEntry(s) == roadStepExit(s) -> if (garage) 8 * FIX else U_TURN_LENGTH
    roadStepEntry(s) == Track.opposite(roadStepExit(s)) -> 16 * FIX
    else -> 11 * FIX
}

fun World.roadStepLength(s: Int): Int = roadStepLength(s, !roadStepUp(s) && depotTiles.containsKey(roadStepTile(s)))

/** The turn-round loop's length, 1.858 tiles; whole units so the sim doesn't depend on floats. */
const val U_TURN_LENGTH = 7612

class RoadVehicle(
    val roster: Roster,
    override val id: Int,
    override var owner: Int,
    /** Its place in the roster. */
    val model: Int,
    var depot: Int,
    /** What it's set to carry, a [Cargo] number among those it can, or -1 for its first. */
    var cargoChoice: Int = -1,
) : Carrier {
    override var name = ""

    /** Its number in its company's road vehicles, from 1. Each company counts its own. */
    override var number = 0
    override var group = -1
    override var shared = -1
    override var gap = 0
    override var departed = 0L
    override var leftFrom = -1
    override var leftAt = -1L
    override var heldTicks = 0
    override var orderLeft = -1
    override var orderLeftAt = -1L
    override var orderReachedAt = -1L
    override var late = 0
    val info get() = roster[model]
    var inDepot = true
    var running = false
    override var waiting = 0
    /** The step it's on, and how far along it. */
    var at = 0
    var along = 0
    var speed = 0
    override val cargo = Array(Cargo.MAX) { ArrayList<Packet>() }
    override var profitThisYear = 0L
    override var profitLastYear = 0L
    override var log = VehicleLog()
    override val orders = ArrayList<Int>()
    override var order = 0
    var toDepot = false
    var route: IntArray? = null
    var routeAt = 0
    var lostUntil = 0L
    /**
     * The station it has just called at when its next call is there again, or -1: it won't stop there till it has
     * been off its stops and come back. Cleared once it's off them.
     */
    var leave = -1
    override var built = 0
    var serviced = 0
    var reliability = 8500
    override var breakdowns = 0
    var brokenFor = 0
    var servicing = false
    var service = true
    /** No depot it could reach for a service: the daily check for one long overdue waits till this tick. */
    var noDepotUntil = 0L
    override var renewAsked = NEVER_ASKED
    override var renewFailed = false
    override var renewOff = false
    override var upgradeWhy = UpgradeWhy.NONE
    override var upgradeTold = false
    override var charge = Int.MAX_VALUE
    override var chargeTile = -1
    /** Its tires, a [Tires] kind, and whether it changes them at the garage as the seasons turn. */
    var tires = Tires.SUMMER
    var seasonalTires = true
    /** In the ditch after sliding off an icy road: ticks till it's pulled out. Counted with [brokenFor]. */
    var slid = false
    /** A wreck, with this many ticks left before it's cleared away; 0 for one that's whole. */
    var wreckedFor = 0

    val carries: Int get() = if (cargoChoice in info.cargoes) cargoChoice else info.cargoes.firstOrNull() ?: -1
    override fun capacity(c: Int) = if (c == carries) info.capacity else 0
    override val topSpeed get() = info.speed
    val maxSpeed get() = info.speed * 4096 * 16 / 2700
    val price get() = info.cost

    /** Where it's heading: a station id, -1 for a garage, [goalDepot], or -2 for nowhere. */
    val target: Int get() = when {
        toDepot -> -1
        orders.isEmpty() -> -2
        else -> Order.station(orders[order % orders.size])
    }

    /** The order it's on, or null with none. */
    val current: Int? get() = if (orders.isEmpty()) null else orders[order % orders.size]

    /** The garage it's heading for when [target] is -1: the one a depot order names, else its own. */
    val goalDepot: Int get() = if (toDepot) depot else current?.let { Order.depot(it) }?.takeIf { it >= 0 } ?: depot
}

/** Tires on a road vehicle: summer ones slide on ice and snow, winter ones grip better, chains best but slow. */
object Tires {
    const val SUMMER = 0
    const val WINTER = 1
    const val CHAINS = 2
    /** The years winter tires, and chains, are to be had. */
    const val WINTER_FROM = 1935
    const val CHAINS_FROM = 1905
}

/** Whether a road vehicle stands on the ground of tile [i]; one on a span over or under it doesn't count. */
fun World.roadVehicleOn(i: Int) = roadVehicles.any { it != null && !it.inDepot && roadPlace(it.at) == i }

/** The steps a vehicle coming into [tile] at [entry] could take there: out by any other edge with road, or back the way it came at a dead end. */
fun World.roadWays(tile: Int, entry: Int, tram: Boolean = false): IntArray {
    val edges = roadEdges(tile)
    if (edges and roadBit(entry) == 0) return IntArray(0)
    if (tram && roadKind[tile].toInt() and TRAM == 0) return IntArray(0)
    if (isWater(tile % width, tile / width) && !iceRoadFits(tile)) return IntArray(0)
    val out = ArrayList<Int>(3)
    for (e in 0 until 4) if (e != entry && edges and roadBit(e) != 0 && mayLeave(tile, e)) out += roadStep(tile, entry, e)
    // Turning round where the road ends, or at the end of a one-way that doesn't go on.
    if (out.isEmpty() && edges and roadBit(entry) != 0) out += roadStep(tile, entry, entry)
    return out.toIntArray()
}

/** The tile across [edge] of [tile], or -1 off the map. */
internal fun World.roadAcross(tile: Int, edge: Int): Int {
    val x = tile % width + Track.dx(edge)
    val y = tile / width + Track.dy(edge)
    return if (inside(x, y)) index(x, y) else -1
}

/** Buys a road vehicle in a garage. */
internal fun World.buyRoadVehicle(company: Company, c: Command.BuyRoadVehicle) {
    val depot = depots.getOrNull(c.depot) ?: return
    if (depot.owner != company.id || !depot.road) return
    val e = roster.getOrNull(c.model) ?: return
    val year = Calendar.year(startYear, day)
    if (!e.enabled || e.kind != VehicleKind.ROAD || year < e.from || year >= e.until || e.future && !settings.future) return
    val v = RoadVehicle(roster, roadVehicles.size, company.id, e.id, depot.id, if (c.cargo in e.cargoes) c.cargo else -1)
    v.number = fleetNumber(company.id, roadVehicles, { it.owner }, { it.number })
    if (company.money < price(v.price)) return
    spend(company, Books.NEW_TRAINS, price(v.price))
    v.built = workDay
    v.serviced = workDay
    v.reliability = e.reliability * 100
    if (year >= Tires.WINTER_FROM && Climate.look(settings.region, year, Calendar.dayOfYear(startYear, day)) == Climate.WINTER) v.tires = Tires.WINTER
    logEvent(v, VehicleEvent.BOUGHT)
    roadVehicles += v
}

internal fun World.roadVehicleCommand(company: Company, c: Command.RoadOrder) {
    val v = roadVehicles.getOrNull(c.vehicle) ?: return
    if (v.owner != company.id || v.wreckedFor > 0) return
    if (c.what != Command.TrainOrder.REPLACE && c.what != Command.TrainOrder.GROUP && c.what != Command.TrainOrder.AUTORENEW) linksDirty = true
    when (c.what) {
        Command.TrainOrder.GROUP -> setVehicleGroup(company, Command.CopyVehicle.ROAD, v, c.stations.firstOrNull())
        Command.TrainOrder.REPLACE -> replaceRoadVehicle(company, v, c.stations.firstOrNull())
        Command.TrainOrder.REFIT -> {
            val cargo = c.stations.firstOrNull() ?: return
            if (!v.inDepot || cargo !in v.info.cargoes) return
            v.cargoChoice = cargo
            for (c in v.cargo.indices) if (v.capacity(c) == 0) v.cargo[c].clear()
        }
        Command.TrainOrder.START_STOP -> if (v.inDepot) { if (v.running) v.running = false else leaveGarage(v) } else v.running = !v.running
        Command.TrainOrder.ORDERS -> {
            val group = roadVehicles.filterNotNull().filter { v.shared >= 0 && it.shared == v.shared }.ifEmpty { listOf(v) }
            // A depot order has to be to one of the company's garages.
            val orders = allowedOrders(c.stations, company.id, Depots.ROAD)
            for (g in group) {
                g.orders.clear()
                g.orders += orders
                firstOrder(g)
                g.route = null
                ordersChanged(g)
            }
        }
        Command.TrainOrder.GAP -> {
            val days = c.stations.firstOrNull() ?: return
            if (days !in 0..Order.MAX_WAIT_DAYS) return
            val group = roadVehicles.filterNotNull().filter { v.shared >= 0 && it.shared == v.shared }.ifEmpty { listOf(v) }
            for (g in group) g.gap = days
        }
        Command.TrainOrder.SHARE -> {
            val other = roadVehicles.getOrNull(c.stations.firstOrNull() ?: -1) ?: return
            if (other.owner != company.id || other.id == v.id || other.wreckedFor > 0) return
            if (other.shared < 0) other.shared = freshShared(other)
            val was = v.shared
            v.shared = other.shared
            v.gap = other.gap
            v.orders.clear()
            v.orders += other.orders
            firstOrder(v)
            v.route = null
            restartTimetable(v)
            if (was != v.shared) pruneService(Command.CopyVehicle.ROAD, was)
        }
        Command.TrainOrder.UNSHARE -> {
            val was = v.shared
            v.shared = -1
            restartTimetable(v)
            pruneService(Command.CopyVehicle.ROAD, was)
        }
        Command.TrainOrder.TO_DEPOT -> if (!v.inDepot) { v.toDepot = !v.toDepot; v.servicing = false; v.route = null }
        Command.TrainOrder.TURN -> if (!v.inDepot) turnAround(v)
        Command.TrainOrder.SELL -> if (v.inDepot) {
            val backup = OrderBackup(ArrayList(v.orders), v.gap)
            earn(company, Books.TRAINS_SOLD, roadValue(v))
            roadVehicles[v.id] = null
            pruneVehicleGroup(v.owner, Command.CopyVehicle.ROAD, v.group)
            rememberOrders(company, Command.CopyVehicle.ROAD, v, backup)
            pruneService(Command.CopyVehicle.ROAD, v.shared)
        }
        Command.TrainOrder.SERVICE -> v.service = !v.service
        Command.TrainOrder.AUTORENEW -> {
            v.renewOff = !v.renewOff
            refreshUpgrade(v)
        }
        Command.TrainOrder.RENEW -> if (v.inDepot) {
            val cost = price(v.price) - roadValue(v)
            if (company.money < cost) return
            spend(company, Books.NEW_TRAINS, cost)
            v.built = workDay
            v.serviced = workDay
            v.reliability = v.info.reliability * 100
            logEvent(v, VehicleEvent.RENEWED)
        }
        Command.RoadOrder.TIRES -> v.seasonalTires = !v.seasonalTires
    }
}

/** What road vehicle [v] fetches sold. */
fun World.roadValue(v: RoadVehicle): Long {
    if (v.wreckedFor > 0) return 0
    return resaleValue(price(v.price), workDay - v.built, v.info.life)
}

/** Out of the garage onto the road at its door, if nobody's in the way. */
private fun World.leaveGarage(v: RoadVehicle) {
    val d = depots.getOrNull(v.depot) ?: return
    v.running = true
    // An order to this garage it's done by being in it, and one to be serviced when it isn't due is skipped.
    v.current?.let { o -> if (Order.depot(o) == d.id && !v.toDepot) nextRoadOrder(v) }
    skipService(v)
    // Every order a service it isn't due: it waits inside, set going, till one is.
    if (!v.toDepot && v.orders.isNotEmpty() && !wantsGarage(v) && v.orders.all { Order.isCond(it) || Order.isDepot(it) && Order.depotKind(it) == Order.DEPOT_SERVICE }) return
    val out = roadAcross(d.tile, d.edge)
    if (out < 0) return
    if (roadVehicles.any { it != null && it !== v && !it.inDepot && roadStepTile(it.at) == d.tile }) return
    v.at = roadStep(d.tile, d.edge, d.edge)
    // Starting at the back of the garage, halfway through turning out of it.
    v.along = roadStepLength(v.at) / 2
    v.speed = 0
    v.inDepot = false
    v.route = null
}

private fun World.turnAround(v: RoadVehicle) {
    val e = roadStepExit(v.at)
    val was = roadStepLength(v.at)
    v.at = if (roadStepUp(v.at)) roadStep(roadStepTile(v.at), e, roadStepEntry(v.at)) or ROAD_UP else roadStep(roadStepTile(v.at), e, roadStepEntry(v.at).let { if (roadWays(roadStepTile(v.at), e).isEmpty()) e else it })
    v.along = reversedAlong(v.along, was, roadStepLength(v.at))
    v.route = null
}

/** How far along a step of length [now] a vehicle [along] a step of length [was] is once turned to go back, by fraction. */
internal fun reversedAlong(along: Int, was: Int, now: Int): Int =
    now - (along.coerceIn(0, was).toLong() * now / was).toInt()

/** Moves every road vehicle a tick: routes first, across the cores, then the moves in order. */
internal fun World.moveRoadVehicles() {
    if (roadNetDirty) roadNetDirty = false
    val list = roadVehicles.filterNotNull()
    for (v in list) if (v.inDepot && v.running) leaveGarage(v)
    // An order to be serviced when it isn't due is skipped, as when its orders were set.
    for (v in list) if (!v.inDepot && v.wreckedFor == 0 && skipService(v)) v.route = null
    for (v in list) if (v.leave >= 0 && (v.inDepot || roadStopAt(v.at) != v.leave)) v.leave = -1
    val planning = list.filter { !it.inDepot && it.wreckedFor == 0 && it.running && it.route == null && tick >= it.lostUntil && it.target != -2 && it.waiting == 0 }
    val routes = arrayOfNulls<IntArray>(planning.size)
    Workers.run(planning.size) { i -> routes[i] = planRoadRoute(planning[i]) }
    for ((i, v) in planning.withIndex()) {
        val r = routes[i]
        if (r == null && v.leave >= 0 && v.leave == v.target) {
            // No way off the stop and back to call again: on past the repeat to plan afresh.
            repeat(v.orders.size) { if (v.target == v.leave) nextRoadOrder(v) }
            v.leave = -1
            v.lostUntil = 0
        } else if (r == null) {
            // No garage it can reach for its service: straight back to its orders, to try again after NO_DEPOT_RETRY.
            if (v.toDepot && v.servicing) {
                v.toDepot = false
                v.servicing = false
                v.noDepotUntil = tick + NO_DEPOT_RETRY
            } else v.lostUntil = tick + LOST_RETRY
        } else {
            // Off for a service, or home gone, it goes to whichever garage its route found, and lives there after.
            if (anyGarage(v) && r.isNotEmpty()) depotTiles[roadStepTile(r.last())]?.let { v.depot = it }
            v.route = r
            v.routeAt = 0
        }
    }
    // Who's in each place, for keeping apart.
    val on = HashMap<Int, ArrayList<RoadVehicle>>()
    for (v in list) if (!v.inDepot) on.getOrPut(roadPlace(v.at)) { ArrayList() } += v
    for (v in list) {
        if (v.inDepot) continue
        if (v.wreckedFor > 0) {
            if (--v.wreckedFor == 0) {
                roadVehicles[v.id] = null
                pruneVehicleGroup(v.owner, Command.CopyVehicle.ROAD, v.group)
                linksDirty = true
            }
            continue
        }
        driveRoadVehicle(v, on)
    }
    if (settings.collisions) for (v in list) if (!v.inDepot && v.wreckedFor == 0 && v.speed == 0) crossingCrash(v, list)
}

/**
 * With collisions on, road vehicles standing on a level crossing (broken down, queued over it or stopped) are hit
 * by a train that comes onto the crossing, and all are wrecked together. One that's moving is taken to clear it in time.
 */
private fun World.crossingCrash(v: RoadVehicle, list: List<RoadVehicle>) {
    val tile = roadStepTile(v.at)
    if (roadStepUp(v.at) || !crossing(tile) || (tileTrains[tile] ?: 0) <= 0) return
    val hit = trains.filter { it != null && !it.inDepot && it.wreckedFor == 0 && tile in it.onTiles }.map { it!! }
    if (hit.isEmpty()) return
    val road = list.filter { !it.inDepot && it.wreckedFor == 0 && it.speed == 0 && roadPlace(it.at) == tile }
    for (t in hit) wreck(t)
    for (u in road) wreckRoad(u)
    crashed(tile, hit.map { CrashVehicle(Crash.TRAIN, it.id, it.owner, it.name) to it } + road.map { CrashVehicle(Crash.ROAD, it.id, it.owner, it.name) to it })
}

/** Wrecks road vehicle [v] where it stands, blocking its lane till it's cleared; its orders are let go. */
internal fun World.wreckRoad(v: RoadVehicle) {
    v.wreckedFor = WRECK_TICKS
    v.running = false
    v.speed = 0
    v.waiting = 0
    v.brokenFor = 0
    v.slid = false
    v.toDepot = false
    v.servicing = false
    v.route = null
    v.orders.clear()
    v.order = 0
    v.shared = -1
    linksDirty = true
}

/** How much of [c] road vehicle [v] may carry under the current load limits. */
private fun World.roadCapacity(v: RoadVehicle, c: Int) = if (c > Cargo.MAIL && loadLimits()) v.capacity(c) / 2 else v.capacity(c)

/** Whether [v] has all it can carry, or all the spring load limits let it. */
private fun World.roadFull(v: RoadVehicle): Boolean = (0 until cargoCount).all { c ->
    v.load(c) >= roadCapacity(v, c)
}

/** Full of at least one cargo under the current load limits, or unable to carry any cargo. */
private fun World.roadAnyFull(v: RoadVehicle): Boolean {
    var carries = false
    for (c in 0 until cargoCount) {
        val capacity = roadCapacity(v, c)
        if (capacity > 0) {
            carries = true
            if (v.load(c) >= capacity) return true
        }
    }
    return !carries
}

/** How long a road vehicle is, in the trains' units. */
private fun RoadVehicle.size() = info.length * FIX

private fun World.driveRoadVehicle(v: RoadVehicle, on: HashMap<Int, ArrayList<RoadVehicle>>) {
    if (v.waiting > 0) {
        if (--v.waiting == 0) {
            // A full load order keeps it there, loading as more comes, till it's full, unless it's due at a garage:
            // standing in a drive-through stop it would hold up everyone behind it.
            val o = v.orders.getOrNull(v.order % v.orders.size.coerceAtLeast(1)) ?: 0
            val s = stations.getOrNull(Order.station(o))
            // One held off its garage, by no way there or a jam called off, isn't sent again till its noDepotUntil.
            val due = !v.toDepot && tick >= v.noDepotUntil && hasDepot(v.owner, Depots.ROAD) && (serviceDue(v, v.service, v.serviced) || needsTires(v) || renewNow(v))
            fun loaded() = when {
                Order.has(o, Order.FULL_LOAD) -> roadFull(v)
                Order.has(o, Order.FULL_LOAD_ANY) -> roadAnyFull(v)
                else -> true
            }
            if (s != null && !v.toDepot && !due && !loaded()) {
                val handled = loadTimed(v, s)
                if (!loaded()) {
                    v.waiting = FULL_LOAD_RETRY + handled
                    return
                }
                // Full: it stays while what it took on is handled.
                if (handled > 0) {
                    v.waiting = handled
                    return
                }
            }
            if (waitForGap(v, due)) return
            nextRoadOrder(v)
            v.route = null
            // Called here again next: off the stop and back first.
            val here = Order.station(o)
            v.leave = if (here >= 0 && v.target == here && !v.toDepot && v.current?.let { Order.has(it, Order.VIA) } == false) here else -1
            // Due a service or a change of tires: choose a garage on the way to its next order, unless that's a garage.
            if (due && v.current?.let { Order.isDepot(it) } != true) {
                v.toDepot = true
                v.servicing = true
            }
        }
        return
    }
    if (v.brokenFor > 0) {
        v.brokenFor--
        v.speed = 0
        if (v.brokenFor == 0) v.slid = false
        return
    }
    if (!v.running || v.target == -2) {
        v.speed = (v.speed - BRAKE).coerceAtLeast(0)
        return
    }
    val limit = roadLimit(v, v.at)
    // Faster up to the limit, by its power against its weight; a road vehicle's acceleration is kept simple.
    val accel = (v.info.power.toLong() * 300 / (v.info.weight.coerceAtLeast(1) * 100)).toInt().coerceIn(4, 60)
    var free = roadFreeAhead(v, on)
    val allowed = isqrt(2L * BRAKE * 16 * free).toInt()
    v.speed = minOf(v.speed + accel, limit, allowed)
    var move = minOf(v.speed / 16, free)
    if (move <= 0) {
        if (free <= 0) v.speed = 0
        arrive(v)
        // Queued behind another, at a junction or at a crossing, on its way between stops.
        if (free <= 0 && v.waiting == 0 && v.leftAt >= 0) v.heldTicks++
        return
    }
    // Ice under summer tires: now and then it slides off into the ditch.
    if (!roadStepUp(v.at) && slippery(roadStepTile(v.at)) && v.tires == Tires.SUMMER && v.info.traction != Traction.HORSE && v.speed > SLIDE_SPEED && rng.below(SLIDE_ODDS) == 0) {
        v.brokenFor = Calendar.TICKS_PER_DAY
        v.slid = true
        v.speed = 0
        tell(News.SLID, v.id)
        return
    }
    while (move > 0) {
        val len = roadStepLength(v.at)
        val step = minOf(move, len - v.along)
        v.along += step
        move -= step
        // At the end of its step it only goes on with distance to spare, which [roadFreeAhead] gives only when the way's clear.
        if (v.along < len || move == 0) break
        val next = nextRoadStep(v)
        if (next == null) {
            v.along = len
            v.speed = 0
            // The road's been taken up in front of it: back the way it came. Ice gone from an ice road may be back.
            val n = roadAcross(roadStepTile(v.at), roadStepExit(v.at))
            if (n < 0 || !isWater(n % width, n / width)) turnAround(v)
            return
        }
        on[roadPlace(v.at)]?.remove(v)
        v.at = next
        v.along = 0
        on.getOrPut(roadPlace(next)) { ArrayList() } += v
        if (v.route != null) v.routeAt++
        if (!roadStepUp(next)) roadWearBy(roadStepTile(next), v)
    }
    arrive(v)
}

/** At the middle of a stop of the station it's heading for, it stops and calls; in its garage it goes in. */
private fun World.arrive(v: RoadVehicle) {
    if (roadStepUp(v.at)) return
    val tile = roadStepTile(v.at)
    val half = roadStepLength(v.at) / 2
    if (v.along < half) return
    val target = v.target
    if (target >= 0 && target != v.leave && roadStops[tile] == target && v.along <= half + MIDDLE_SLACK) {
        val s = stations.getOrNull(target) ?: return
        v.speed = 0
        v.along = half
        val o = v.orders.getOrNull(v.order % v.orders.size.coerceAtLeast(1)) ?: 0
        v.waiting = maxOf(Calendar.TICKS_PER_DAY, Calendar.TICKS_PER_DAY * Order.waitDays(o))
        callAt(v, s, o)
    } else if (target == -1 && depotTiles[tile] == v.goalDepot) {
        // On a depot order it's serviced and goes on to its next order, set going again unless told to stop there.
        val o = if (v.toDepot) null else v.current?.takeIf { Order.depot(it) == depotTiles[tile] }
        // Sent in by the player: back on time when it comes out.
        if (v.toDepot && !v.servicing) restartTimetable(v)
        v.depot = v.goalDepot
        v.inDepot = true
        v.leftFrom = -1
        v.running = false
        v.toDepot = false
        v.route = null
        if (v.servicing || o != null) {
            autorenew(v)
            v.reliability = v.info.reliability * 100
            v.serviced = workDay
            v.servicing = false
            v.running = true
            fitTires(v)
        }
        if (o != null) {
            reachOrder(v)
            if (Order.depotKind(o) == Order.DEPOT_STOP) v.running = false
            nextRoadOrder(v)
        }
    }
}

/** Whether [v] is due a garage, for a service or a change of tires. Renewing isn't asked, as that sends news. */
private fun World.wantsGarage(v: RoadVehicle) = serviceDue(v, v.service, v.serviced) || needsTires(v)

/** Skips [v]'s order if it's to be serviced at a garage and isn't due; true if it did. */
internal fun World.skipService(v: RoadVehicle): Boolean {
    val o = v.current ?: return false
    if (!Order.isDepot(o) || Order.depotKind(o) != Order.DEPOT_SERVICE || wantsGarage(v)) return false
    val was = v.order
    nextRoadOrder(v)
    return v.order != was
}

/** The step after the one [v] is on: its route's, or the only way on, or round at a dead end. */
private fun World.nextRoadStep(v: RoadVehicle): Int? {
    val ways = roadNext(v.at, v.info.tram)
    if (ways.isEmpty()) return null
    val r = v.route
    if (r != null && v.routeAt < r.size && r[v.routeAt] in ways) return r[v.routeAt]
    if (r != null) v.route = null
    // Keep straight on if it can, else the first way there is.
    return ways.firstOrNull { roadStepExit(it) == roadStepExit(v.at) } ?: ways[0]
}

/**
 * How far [v] can go before it has to stop: the end of the step if the way on is blocked by a vehicle ahead in
 * its lane, a busy junction or a train at a crossing, short of a vehicle ahead on its own step, and the middle
 * of its stop.
 */
internal fun World.roadFreeAhead(v: RoadVehicle, on: HashMap<Int, ArrayList<RoadVehicle>>): Int {
    val tile = roadStepTile(v.at)
    val len = roadStepLength(v.at)
    var free = len - v.along
    // Ahead on the same tile is nearer the exit; steps that came in at different edges differ in length.
    for (o in on[roadPlace(v.at)].orEmpty()) {
        if (o === v || roadStepExit(o.at) != roadStepExit(v.at)) continue
        val left = roadStepLength(o.at) - o.along
        if (left < len - v.along) free = minOf(free, len - v.along - left - o.size() / 2 - gapBehind(v, o))
    }
    if (free < len - v.along) return free.coerceAtLeast(0)
    // Its stop's middle, if this is its stop.
    if (v.target >= 0 && v.target != v.leave && roadStopAt(v.at) == v.target && v.along < len / 2) return len / 2 - v.along
    val n = roadAcross(tile, roadStepExit(v.at))
    if (n < 0) return free
    val place = roadPlaceAfter(v.at)
    // Trains have the crossing.
    if (place >= 0 && crossing(n) && trainNear(n)) return free
    // Nor onto a crossing with another just past it that a train has, so it doesn't stand between the tracks.
    if (place >= 0 && crossing(n)) {
        val way = v.route?.getOrNull(v.routeAt)?.takeIf { roadStepTile(it) == n }
        val n2 = roadAcross(n, if (way != null) roadStepExit(way) else roadStepExit(v.at))
        if (n2 >= 0 && crossing(n2) && trainNear(n2)) return free
    }
    val entry = Track.opposite(roadStepExit(v.at))
    for (o in on[place].orEmpty()) {
        if (o === v) continue
        // Someone ahead in the same lane, close in.
        if (roadStepEntry(o.at) == entry && o.along < o.size() + gapBehind(v, o)) return free
        // On a junction, anyone come in another way holds it, unless they're leaving towards us in the other lane.
        if (place >= 0 && roadEdges(n).countOneBits() >= 3 && roadStepEntry(o.at) != entry && roadStepExit(o.at) != entry) return free
    }
    return free + roadStepLength(roadStep(n, entry, Track.opposite(entry)))
}

/** How far [v] keeps behind [o]: closer in a convoy. */
private fun World.gapBehind(v: RoadVehicle, o: RoadVehicle) = if (convoy(v, o, roadSurface(o.at))) CONVOY_GAP else GAP

/** Whether a train is on crossing [tile] or close along its track. */
internal fun World.trainNear(tile: Int): Boolean {
    if (trainOnTile(tile)) return true
    val t = track[tile].toInt()
    val edges = if (t == Track.X) intArrayOf(Track.XM, Track.XP) else intArrayOf(Track.YM, Track.YP)
    for (e in edges) {
        var n = tile
        repeat(CROSSING_LOOK) {
            n = roadAcross(n, e)
            if (n < 0) return@repeat
            if ((tileTrains[n] ?: 0) > 0) return true
        }
    }
    return false
}

/** The surface of the road step [s] is on: a span's own, or the ground's. */
internal fun World.roadSurface(s: Int): Int = roadSpanOf(s)?.let { surfaceOf(it.roadKind) } ?: surfaceAt(roadStepTile(s))

/** The most the snow and ice at road tile [i] let [v] do, in km/h, up to [kmh]. */
private fun World.snowLimit(v: RoadVehicle, i: Int, kmh: Int): Int {
    var most = kmh
    val snow = weather.snow[i].toInt() and 255
    // Sand gives grip: a sanded road has no tire cap for ice or packed snow, but keeps it in deep snow.
    if (slippery(i) || (snow >= 5 && (!sanded(i) || snow >= DEEP_ROAD_SNOW))) most = minOf(most, when (v.tires) { Tires.CHAINS -> 40; Tires.WINTER -> 55; else -> 35 })
    if (snow >= DEEP_ROAD_SNOW && v.info.plow == Plows.NONE && v.info.traction != Traction.HORSE) most = minOf(most, 10)
    return most
}

/**
 * The fastest [v] may go on road step [at]: its own top speed (a quarter run flat), the
 * road's surface, snow and ice for its tires, potholes, and on a span what its style takes.
 */
internal fun World.roadLimit(v: RoadVehicle, at: Int): Int {
    val tile = roadStepTile(at)
    var kmh = minOf(flatCap(v, v.info.speed), Surface.SPEED[roadSurface(at)])
    roadSpanOf(at)?.let { s ->
        kmh = minOf(kmh, Spans.ROAD_SPEED[s.style])
        val by = roadWeatherTile(at)
        return (if (by < 0) kmh else snowLimit(v, by, kmh)) * 4096 * 16 / 2700
    }
    if (mud(tile) > 60 && surfaceAt(tile) <= Surface.GRAVEL) kmh = minOf(kmh, MUD_KMH)
    kmh = snowLimit(v, tile, kmh)
    val c = condition[tile].toInt() and 255
    if (track[tile].toInt() == 0 && c < POTHOLES) kmh = minOf(kmh, POTHOLE_KMH)
    if (crossing(tile)) kmh = minOf(kmh, 40)
    if (underRoadWorks(tile)) kmh = minOf(kmh, ROAD_WORKS_KMH)
    return kmh * 4096 * 16 / 2700
}

/** Whether tile [i]'s road is icy or under packed snow, and not sanded. */
fun World.slippery(i: Int) = ((weather.ice[i].toInt() and 255) > 2 || (weather.snow[i].toInt() and 255) in 3..40) && !sanded(i)

/**
 * Wear on a road from a vehicle running onto it: trucks more than buses; plows clear the snow, the rest pack deep snow
 * down a little, one pass in day length, as snow falls by the calendar and vehicles pass by work time.
 */
private fun World.roadWearBy(tile: Int, v: RoadVehicle) {
    val snow = weather.snow[tile].toInt() and 255
    if (v.info.plow != Plows.NONE) {
        weather.snow[tile] = minOf(snow, 2).toByte()
        weather.ice[tile] = 0
    } else if (snow >= DEEP_ROAD_SNOW && (settings.dayLength == 1 || rng.below(settings.dayLength) == 0)) {
        weather.snow[tile] = (snow - PACKED_SNOW).toByte()
    }
    if (track[tile].toInt() != 0) return
    if (rng.below(ROAD_WEAR_ODDS) < v.info.weight) condition[tile] = ((condition[tile].toInt() and 255) - 1).coerceAtLeast(0).toByte()
}

/** On to [v]'s next order, skipping those it has nothing to do at and depot orders to be serviced when not due, as trains do. */
private fun World.nextRoadOrder(v: RoadVehicle) {
    val n = v.orders.size
    if (n == 0) return
    repeat(n) {
        passOrder(v)
        stepOrder(v)
        val o = v.orders[v.order]
        if (Order.isDepot(o)) {
            if (Order.depotKind(o) != Order.DEPOT_SERVICE || wantsGarage(v)) return
        } else if (!Order.has(o, Order.SKIP_IF_NOTHING) || somethingAt(v, Order.station(o))) return
    }
}

/** Whether [v], heading for a garage, may take any of its company's: off for a service, or with its home gone. */
private fun World.anyGarage(v: RoadVehicle) = v.toDepot && (v.servicing || depots.getOrNull(v.depot) == null)

/** Whether [v] wants its tires changed for the season, as [fitTires] would. */
private fun World.needsTires(v: RoadVehicle) =
    v.seasonalTires && v.info.traction != Traction.HORSE && v.tires != wantedTires()

/** Changes [v]'s tires for the season in its garage, if it's set to and they're to be had, for what a set costs. */
private fun World.fitTires(v: RoadVehicle) {
    if (!v.seasonalTires || v.info.traction == Traction.HORSE) return
    val want = wantedTires()
    if (want == v.tires) return
    val c = companies.getOrNull(v.owner) ?: return
    spend(c, Books.RUNNING, price(TIRE_COST))
    v.tires = want
}

/** The tires to be on now: winter ones from late fall to early spring, if they're about, else summer ones. */
internal fun World.wantedTires(): Int {
    val year = Calendar.year(startYear, day)
    val look = lookToday()
    val winter = look == Climate.WINTER || look == Climate.LATE_AUTUMN || look == Climate.EARLY_SPRING
    return when {
        !winter -> Tires.SUMMER
        year >= Tires.WINTER_FROM -> Tires.WINTER
        year >= Tires.CHAINS_FROM -> Tires.CHAINS
        else -> Tires.SUMMER
    }
}

/** Each day: wear and breakdowns, and a trip to a garage for one long overdue a service. */
internal fun World.roadVehiclesDay() {
    for (v in roadVehicles) {
        if (v == null || v.inDepot || v.wreckedFor > 0) continue
        v.reliability = (v.reliability - WEAR_A_DAY).coerceAtLeast(LEAST_RELIABLE / 2)
        if (v.running && v.brokenFor == 0 && v.waiting == 0 && breaksDown(10_000 - v.reliability)) {
            v.brokenFor = Calendar.TICKS_PER_DAY / 2
            v.breakdowns++
        }
        // Due ones go after their next call; this catches one that's called nowhere in twice the time.
        if (overdue(v.service, v.serviced) && v.running && !v.toDepot && tick >= v.noDepotUntil && hasDepot(v.owner, Depots.ROAD)) {
            v.toDepot = true
            v.servicing = true
            v.route = null
        }
    }
    // Running costs, as trains pay theirs.
    for (v in roadVehicles) {
        if (v == null || v.inDepot && !v.running || v.wreckedFor > 0) continue
        val c = companies.getOrNull(v.owner) ?: continue
        c.runningOwed += running(v.info)
        val today = c.runningOwed / 365
        spend(c, Books.RUNNING, today)
        v.profitThisYear -= today
        c.runningOwed %= 365
    }
}

/**
 * The way from [v] to where it's going: a search over road steps from the one after its own, costing each by
 * its length over the road's top speed, so it keeps to good roads. Stops of its station and its garage are
 * where it can end.
 */
internal fun World.planRoadRoute(v: RoadVehicle): IntArray? {
    val target = v.target
    if (target == -2) return null
    // Off for a service, or with its home gone, it ends at any garage of its company's; sent in, only at its own, and
    // on a depot order only at that one.
    val anyGarage = anyGarage(v)
    val garage = if (target == -1 && !anyGarage) depots.getOrNull(v.goalDepot)?.tile ?: return null else -1
    fun isGarage(tile: Int) = if (anyGarage) depotAt(tile)?.let { it.owner == v.owner && it.kind == Depots.ROAD } == true else tile == garage
    val tram = v.info.tram
    val nextStop = if (v.servicing && target == -1) v.current?.let { Order.station(it) }?.takeIf { it >= 0 } else null
    val onward = nextStop?.let { garageOnwardCosts(v, it) }?.takeIf { it.isNotEmpty() }
    // Leaving the station it's going to, a step has [ROAD_OFF] added once the way has been off its stops, and only
    // then are they a goal.
    val leaving = target >= 0 && v.leave == target
    fun off(s: Int) = if (leaving && roadStopAt(s) != target) ROAD_OFF else 0
    val dist = HashMap<Int, Int>()
    val prev = HashMap<Int, Int>()
    val heap = RoadHeap()
    for (s in roadNext(v.at, tram)) { val k = s or off(s); dist[k] = 0; heap.push(0, k) }
    var looked = 0
    var nearest = -1
    var best = -1
    var bestCost = Int.MAX_VALUE
    fun path(goal: Int): IntArray {
        val back = ArrayList<Int>()
        var k = goal
        while (true) {
            back += k and ROAD_OFF.inv()
            k = prev[k] ?: break
        }
        back.reverse()
        return back.toIntArray()
    }
    while (heap.size > 0) {
        val top = heap.pop()
        val cost = (top ushr 32).toInt()
        val k = top.toInt()
        if (cost > (dist[k] ?: Int.MAX_VALUE)) continue
        val s = k and ROAD_OFF.inv()
        val wasOff = k and ROAD_OFF
        val tile = roadStepTile(s)
        if (cost >= bestCost) break
        if ((target >= 0 && roadStopAt(s) == target && (!leaving || wasOff != 0)) || target == -1 && !roadStepUp(s) && isGarage(tile)) {
            if (onward == null) return path(k)
            if (nearest < 0) nearest = k
            onward[s]?.let { after ->
                if (cost + after < bestCost) { best = k; bestCost = cost + after }
            }
            continue
        }
        if (++looked > MAX_ROAD_LOOK) return if (onward != null && nearest >= 0) path(if (best >= 0) best else nearest) else null
        for (n in roadNext(s, tram)) {
            val nt = roadStepTile(n)
            // Garages only as the end of the way; other companies' stops are just road.
            if (!roadStepUp(n) && depotTiles.containsKey(nt) && !(target == -1 && isGarage(nt))) continue
            val c = cost + roadRouteCost(n)
            val nk = n or wasOff or off(n)
            if (c < (dist[nk] ?: Int.MAX_VALUE)) {
                dist[nk] = c
                prev[nk] = k
                heap.push(c, nk)
            }
        }
    }
    return if (nearest >= 0) path(if (best >= 0) best else nearest) else null
}

/** Set in a road search step once the way has been off the stops of the station a vehicle is leaving to call again. */
private const val ROAD_OFF = 1 shl 29

private fun World.roadRouteCost(s: Int) = roadStepLength(s) / FIX * 110 / minOf(Surface.SPEED[roadSurface(s)], roadSpanOf(s)?.let { Spans.ROAD_SPEED[it.style] } ?: 110) +
    if (roadStepEntry(s) == roadStepExit(s)) U_TURN else 0

/** Costs from each garage out to the next stop, following the roads backwards with their usual turn and speed costs. */
private fun World.garageOnwardCosts(v: RoadVehicle, station: Int): Map<Int, Int> {
    val pending = depots.filterNotNull().filter { it.owner == v.owner && it.road }
        .map { roadStep(it.tile, it.edge, it.edge) }.toHashSet()
    val dist = HashMap<Int, Int>()
    val result = HashMap<Int, Int>()
    val heap = RoadHeap()
    for (tile in stations.getOrNull(station)?.stops.orEmpty()) {
        for (entry in 0 until 4) for (s in roadWays(tile, entry, v.info.tram)) {
            dist[s] = 0
            heap.push(0, s)
        }
    }
    var looked = 0
    while (heap.size > 0 && pending.isNotEmpty()) {
        val top = heap.pop()
        val cost = (top ushr 32).toInt()
        val s = top.toInt()
        if (cost > (dist[s] ?: Int.MAX_VALUE)) continue
        if (pending.remove(s)) result[s] = cost
        val tile = roadStepTile(s)
        // A garage can start a journey, but cannot be driven through.
        if (!roadStepUp(s) && depotTiles.containsKey(tile)) continue
        if (++looked > MAX_ROAD_LOOK) break
        for (p in roadBefore(s, v.info.tram)) {
            val c = cost + roadRouteCost(s)
            if (c < (dist[p] ?: Int.MAX_VALUE)) {
                dist[p] = c
                heap.push(c, p)
            }
        }
    }
    // Only settled garage costs are used if the search reached its limit.
    return result
}

/** A min-heap of costs and road steps packed into longs. */
private class RoadHeap {
    private var a = LongArray(64)
    var size = 0
        private set

    fun push(cost: Int, node: Int) {
        if (size == a.size) a = a.copyOf(size * 2)
        var i = size++
        a[i] = (cost.toLong() shl 32) or (node.toLong() and 0xffffffffL)
        while (i > 0) {
            val p = (i - 1) / 2
            if (a[p] <= a[i]) break
            val t = a[p]; a[p] = a[i]; a[i] = t
            i = p
        }
    }

    fun pop(): Long {
        val top = a[0]
        a[0] = a[--size]
        var i = 0
        while (true) {
            val l = i * 2 + 1
            val r = l + 1
            var m = i
            if (l < size && a[l] < a[m]) m = l
            if (r < size && a[r] < a[m]) m = r
            if (m == i) break
            val t = a[m]; a[m] = a[i]; a[i] = t
            i = m
        }
        return top
    }
}

/** Where road vehicle [v] is, in tiles, on the right of its lane: x, y, the way it faces in whole eighths and the same unrounded. */
fun World.roadPosition(v: RoadVehicle): FloatArray = roadPose(v.at, v.along, width, !roadStepUp(v.at) && depotTiles.containsKey(roadStepTile(v.at)))

/**
 * Where a road vehicle [along] its step [at] is, on a map [width] tiles wide: x, y, whole eighths and unrounded eighths.
 * In a [garage] it turns round straight into the middle and back out.
 */
internal fun roadPose(at: Int, along: Int, width: Int, garage: Boolean = false): FloatArray {
    val tile = roadStepTile(at)
    val a = roadStepEntry(at)
    val b = roadStepExit(at)
    val t = along.toFloat() / roadStepLength(at, garage)
    val cx = tile % width + 0.5f
    val cy = tile / width + 0.5f
    val ax = tile % width + Track.edgeX4(a) / 4f
    val ay = tile / width + Track.edgeY4(a) / 4f
    val bx = tile % width + Track.edgeX4(b) / 4f
    val by = tile / width + Track.edgeY4(b) / 4f
    var x: Float
    var y: Float
    var dx: Float
    var dy: Float
    if (a == b && !garage) {
        // Turning round: forward and left in the tile, from the middle of the edge it came in at.
        val fx = (Track.edgeX4(Track.opposite(a)) - Track.edgeX4(a)) / 4f
        val fy = (Track.edgeY4(Track.opposite(a)) - Track.edgeY4(a)) / 4f
        val turn = uTurn(t)
        // Left of (fx, fy) is (fy, -fx), as y runs down the map.
        x = ax + fx * turn[0] + fy * turn[1]
        y = ay + fy * turn[0] - fx * turn[1]
        dx = fx * turn[2] + fy * turn[3]
        dy = fy * turn[2] - fx * turn[3]
    } else {
        if (a != b && a != Track.opposite(b)) {
            // Turning a corner: round the quarter circle the road sweeps, about the corner its two edges share.
            val ex = if (a == Track.XM || a == Track.XP) a else b
            val ey = if (a == Track.YM || a == Track.YP) a else b
            val ox = tile % width + Track.edgeX4(ex) / 4f
            val oy = tile / width + Track.edgeY4(ey) / 4f
            val sx = ax - ox; val sy = ay - oy
            val fx = bx - ox; val fy = by - oy
            val angle = t * (kotlin.math.PI / 2).toFloat()
            val c = kotlin.math.cos(angle)
            val s = kotlin.math.sin(angle)
            x = ox + sx * c + fx * s
            y = oy + sy * c + fy * s
            dx = -sx * s + fx * c
            dy = -sy * s + fy * c
        } else if (a == b) {
            // In a garage: into the middle, then back out facing the door.
            if (t < 0.5f) {
                x = ax + (cx - ax) * t * 2; y = ay + (cy - ay) * t * 2; dx = cx - ax; dy = cy - ay
            } else {
                x = cx + (bx - cx) * (t * 2 - 1); y = cy + (by - cy) * (t * 2 - 1); dx = bx - cx; dy = by - cy
            }
        } else {
            x = ax + (bx - ax) * t
            y = ay + (by - ay) * t
            dx = bx - ax
            dy = by - ay
        }
        val len = kotlin.math.sqrt(dx * dx + dy * dy).coerceAtLeast(0.001f)
        // Keep right: to the right of the way it's going is (-dy, dx) turned, as y runs down the map.
        x += -dy / len * LANE
        y += dx / len * LANE
    }
    val eighths = ((kotlin.math.atan2(dy, dx) * (4 / kotlin.math.PI).toFloat()) % 8f + 8f) % 8f
    return floatArrayOf(x, y, (kotlin.math.round(eighths).toInt() % 8).toFloat(), eighths)
}

/** The loop a road vehicle turns round in: radius in tiles, and the small swing right that leads into it. */
private const val TURN_LOOP = 0.25f
private const val TURN_SWING = 0.25f
/** How far round the swing goes, in radians, so the loop's centre sits on the road's middle. */
private val TURN_SWING_ANGLE = kotlin.math.acos((LANE + TURN_SWING) / (TURN_LOOP + TURN_SWING))
/** The straight run in before the swing, so the loop's centre is the tile's middle. */
private val TURN_RUN = 0.5f - (TURN_LOOP + TURN_SWING) * kotlin.math.sin(TURN_SWING_ANGLE)
private val TURN_LENGTH = 2 * TURN_RUN + 2 * TURN_SWING * TURN_SWING_ANGLE + TURN_LOOP * (kotlin.math.PI.toFloat() + 2 * TURN_SWING_ANGLE)

/**
 * A point [t] of the way round the turn, in tiles forward from the edge come in at and left of the road's middle:
 * forward, left, and the way it faces as forward and left parts. In along the right lane, a short swing right,
 * round the loop to the left and out along the other lane, a mirror of the way in.
 */
private fun uTurn(t: Float): FloatArray {
    val d = t.coerceIn(0f, 1f) * TURN_LENGTH
    val loop = TURN_LENGTH - 2 * (TURN_RUN + TURN_SWING * TURN_SWING_ANGLE)
    val half = TURN_RUN + TURN_SWING * TURN_SWING_ANGLE
    if (d > half && d < half + loop) {
        val centre = TURN_RUN + (TURN_LOOP + TURN_SWING) * kotlin.math.sin(TURN_SWING_ANGLE)
        val f = -TURN_SWING_ANGLE + (d - half) / TURN_LOOP
        val c = kotlin.math.cos(f)
        val s = kotlin.math.sin(f)
        return floatArrayOf(centre + TURN_LOOP * s, -TURN_LOOP * c, c, s)
    }
    // The way out is the way in mirrored across the road's middle and driven backwards.
    val out = d >= half + loop
    val q = if (out) TURN_LENGTH - d else d
    val p = if (q <= TURN_RUN) floatArrayOf(q, -LANE, 1f, 0f) else {
        val f = (q - TURN_RUN) / TURN_SWING
        val c = kotlin.math.cos(f)
        val s = kotlin.math.sin(f)
        floatArrayOf(TURN_RUN + TURN_SWING * s, -LANE - TURN_SWING + TURN_SWING * c, c, -s)
    }
    if (out) { p[1] = -p[1]; p[2] = -p[2] }
    return p
}

/** How far right of the road's middle vehicles keep, in tiles. */
const val LANE = 0.11f
/** Room a vehicle leaves to the one ahead, in the trains' units. */
const val GAP = 2 * FIX
/** How far past a stop's middle a vehicle still counts as at it. */
const val MIDDLE_SLACK = FIX
/** Tiles each way along the track a crossing looks for trains. */
const val CROSSING_LOOK = 3
/** Speed limits in km/h: in mud on a dirt or gravel road, on a road full of potholes. */
const val MUD_KMH = 20
const val POTHOLE_KMH = 30
/** A road's condition below which it has potholes. */
const val POTHOLES = 90
/** Snow, in cm, too deep for anything but a plow to get through at more than a crawl. */
const val DEEP_ROAD_SNOW = 40
/** Deep snow, in cm, packed down by each vehicle that runs onto a tile. */
const val PACKED_SNOW = 6
/** Above this speed, in the trains' units, summer tires on ice can slide off: one time in [SLIDE_ODDS] a tick. */
const val SLIDE_SPEED = 600
const val SLIDE_ODDS = 3000
/** One time in this many, times a vehicle's weight in tonnes, a road wears a point. */
const val ROAD_WEAR_ODDS = 4000
/** What turning round adds to a road route, and how far a search looks. */
const val U_TURN = 40
const val MAX_ROAD_LOOK = 100_000
/** A set of tires, in dollars before inflation. */
const val TIRE_COST = 40L
/** A tram rail in a road tile's [World.roadKind]. */
const val TRAM = 16

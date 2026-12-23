package com.rm.interchange.sim

/*
 * What needs the player's attention: vehicles losing money, stuck, lost, broken down too often or old, waiting long
 * for a load, stations with a lot of cargo waiting, and contracts near their deadline, each with the likely causes
 * last month's figures bear out. Only reads the world; made when the screen asks, never in the step.
 */

/** What's wrong, the most serious first. A vehicle is listed once, for its first. */
enum class Trouble {
    /** Held a long time at signals or behind another; the figure is days, on the calendar. */
    Stuck,
    /** No way to where it's going; the extra is the station, or -1 for a depot. */
    Lost,
    /** Waiting to fill up; the figure is days, the extra the station. */
    Waiting,
    /** Lost money over the last full year; the figure is how much, in dollars and below 0. */
    Losing,
    /** Breaks down far more than one serviced on time; the figure is how many times, the extra over how many work years. */
    Breaking,
    /** A lot of cargo waiting at a station; the figure is how much, the extra which cargo. */
    Cargo,
    /** A contract near its deadline; the figure is what's in, the extra how many days are left. */
    Contract,
    /** Past its working life; the figure is its age, the extra its life, in work years. */
    Old,
}

/** A likely cause, with up to two numbers that show it. */
class Cause(val kind: Kind, val a: Int = 0, val b: Int = 0) {
    enum class Kind {
        /** Fewer than two stops in its orders, or stopped by its owner. */
        NoOrders, Stopped,
        /** Nothing it can carry at any of its stops. */
        NoCargo,
        /** No departures last month on any leg of its orders. */
        NoTrips,
        /** a: percent of its time on the way held at signals or behind others. */
        Held,
        /** a: vehicles running its route, b: about how many could earn the same half full. */
        TooMany,
        /** a: percent full the fuller way last month, b: the emptier way. */
        OneWay,
        /** Nothing to carry on part of its round, and full loads the rest of the way barely pay for it. */
        EmptyBack,
        /** a: what it earned over the year, in percent of what full loads would have, b: percent full those on its route left last month, or -1. */
        Empty,
        /** a: how much of what's aboard no other stop of its orders takes, so it never gets off, b: which cargo. */
        NotTaken,
        /** Full last month, yet next to nothing earned over the year: what it carries isn't being delivered. */
        NotPaid,
        /** a: percent of its round trip stood at stops. */
        LongStops,
        /** a: tiles between its stops, on average. */
        Short,
        /** a: its top speed, b: the fastest one on sale of its sort, in km/h. */
        Slow,
        /** a: percent of its working life gone. */
        Aged,
        /** Held by one coming the other way with no way round, snowed in, or behind one broken down. */
        HeadOn, Snow, Broken,
        /** Queued behind one waiting to fill up. */
        Filling,
        /** a: vehicles waiting to fill up at that station. */
        Queue,
        /** a: how much of what it's waiting for boarded there last month. */
        LittleCargo,
        /** a: a cargo it waits to fill with, others being full already. */
        MixedLoad,
        /** Not set to be serviced; or a: work days since its last service. */
        NoService, Overdue,
        /** Nothing that calls there carries it; or a: percent full those that do leave. */
        NotCarried, LeaveFull,
        /** a: departures from there last month by those that carry it. */
        FewCalls,
        /** Nothing brought yet. */
        NoneYet,
        /** Its company had no money to renew it; or it isn't renewed by itself. */
        NoMoney, NoRenewal,
    }
}

/**
 * One thing that needs attention: vehicle [ref] (see [vehicleRef]), [station] or [contract], the others -1. [figure] and
 * [extra] are by [trouble].
 */
class Attention(
    val trouble: Trouble, val figure: Long, val extra: Int, val causes: List<Cause>,
    val ref: Int = -1, val station: Int = -1, val contract: Int = -1,
) {
    val key get() = "$trouble/$ref/$station/$contract"
}

/** Everything of [company]'s that needs attention, the most serious first, then the worst of each. */
fun World.needsAttention(company: Int): List<Attention> {
    if (companies.getOrNull(company)?.gone != false) return emptyList()
    val out = ArrayList<Attention>()
    val runs = RouteRuns(this)
    val lost = lostNow(company)
    for (v in carriers()) if (v.owner == company) vehicleTrouble(v, vehicleRef(v) in lost, runs)?.let { out += it }
    for (s in stations) if (s != null && s.owner == company && !s.waypoint) stationTrouble(s, runs)?.let { out += it }
    for ((i, k) in contracts.withIndex()) if (k.status == Contract.RUNNING && k.company == company) contractTrouble(i, k)?.let { out += it }
    return out.sortedWith(compareBy<Attention> { it.trouble }.thenBy { if (it.trouble == Trouble.Losing) it.figure else -it.figure }.thenBy { it.key })
}

/** Which vehicles run each link and last month's length, made once for a whole list. */
internal class RouteRuns(world: World) {
    val all = world.carriers().filter { running(it) }
    /** By link, how many vehicles' orders take them over it, counting twice one that does twice a round. */
    val on = HashMap<Long, Int>()
    /** By link, those that ran all of last year. */
    val yearOn = HashMap<Long, ArrayList<Carrier>>()
    private val earned = HashMap<Int, Long>()
    /** Ticks in the last whole calendar month. */
    val monthTicks: Long

    init {
        for (v in all) {
            val legs = world.legsOf(v)
            for (leg in legs) on[leg] = (on[leg] ?: 0) + 1
            if (world.hadYear(v)) for (leg in legs.toSet()) yearOn.getOrPut(leg) { ArrayList() } += v
        }
        val dom = Calendar.dayOfMonth(world.startYear, world.day)
        monthTicks = Calendar.dayOfMonth(world.startYear, world.day - dom).toLong() * world.dayTicks
    }

    /** What [v] earned last year before its running costs, at today's costs. */
    fun earned(world: World, v: Carrier): Long = earned.getOrPut(vehicleRef(v)) {
        (profitLastYear(v) + world.yearlyCost(v) * world.daysOfLastYear() * world.settings.dayLength / 365).coerceAtLeast(0)
    }
}

private fun running(v: Carrier) = when (v) {
    is Train -> v.running
    is RoadVehicle -> v.running
    is Ship -> v.running
    is Aircraft -> v.running
    else -> false
}

/** The links [v]'s orders take it over, round to the first stop again. */
internal fun World.legsOf(v: Carrier): List<Long> {
    val stops = v.orders.filter { isStop(it) }.map { Order.station(it) }
    if (stops.size < 2) return emptyList()
    val out = ArrayList<Long>(stops.size)
    for (k in stops.indices) {
        val b = stops[(k + 1) % stops.size]
        if (stops[k] != b) out += linkKey(stops[k], b)
    }
    return out
}

private fun linkFrom(key: Long) = (key shr 16).toInt()
private fun linkTo(key: Long) = (key and 0xffff).toInt()

/** How a vehicle's round trip goes, by last month's figures for its legs and what it earned last year. */
internal class RoundTrip(
    /** Percent full last month the fullest and the emptiest way, -1 with too few departures to say. */
    val fullest: Int, val emptiest: Int,
    /** Ticks for the whole round, and of them on the way, and of those held. */
    val round: Long, val travel: Long, val held: Long,
    /** Whether [round] is measured by how often vehicles leave, and not just what the way and the least stops take. */
    val counted: Boolean,
    /** Tiles between stops, on average. */
    val apart: Int,
    /** Whether some of its legs have nothing to carry. */
    val bare: Boolean,
    /** What a round would earn 80% full, on the legs there's something to carry over, and what running it that long costs, in dollars. */
    val couldEarn: Long, val costs: Long,
)

/** [v]'s round trip, or null when some leg of it hasn't been timed yet. */
internal fun World.roundTrip(v: Carrier, runs: RouteRuns): RoundTrip? {
    val legs = legsOf(v)
    if (legs.isEmpty()) return null
    var fullest = 0
    var emptiest = 100
    var enough = true
    var travel = 0L
    var held = 0L
    var round = 0L
    var bare = false
    var apart = 0
    var could = 0L
    for (leg in legs) {
        val time = linkTimes[leg] ?: return null
        val a = stations.getOrNull(linkFrom(leg)) ?: return null
        val b = stations.getOrNull(linkTo(leg)) ?: return null
        val m = linkStats[leg]?.last
        val n = runs.on[leg] ?: 1
        travel += time
        apart += stationDistance(a.id, b.id)
        if (m != null && m.runs > 1) held += (m.lost / m.runs).coerceAtMost(time.toLong())
        var cap = 0L
        var on = 0L
        var loads = false
        for (c in 0 until cargoCount) {
            val room = v.capacity(c)
            if (room == 0) continue
            if (m != null) { cap += m.capacity[c]; on += m.load[c] }
            // Nothing of it there, nor carried from there lately: that way is empty whatever's done.
            val some = a.waiting(c) > 0 || a.boarded[c] > 0 || a.boardedLastMonth[c] > 0 || linkStats[leg]?.let { it.month.load[c] > 0 || it.last.load[c] > 0 } == true
            if (some) loads = true
            if (some) could += pay(fare(roster.cargo, c, room * 4 / 5, a, b, time / Calendar.TICKS_PER_DAY, time.toLong()))
        }
        if (!loads) bare = true
        if (m == null || m.departures < ENOUGH_DEPARTURES || cap == 0L) enough = false
        else {
            val percent = (on * 100 / cap).toInt()
            fullest = maxOf(fullest, percent)
            emptiest = minOf(emptiest, percent)
            round += n * runs.monthTicks / m.departures
        }
    }
    // Each leg gives its own guess at the round, so the mean of them, and never less than the way and the least stops.
    val least = travel + v.orders.filter { isStop(it) }.sumOf { maxOf(2, Order.waitDays(it)) } * Calendar.TICKS_PER_DAY.toLong()
    round = if (enough) maxOf(round / legs.size, least) else least
    return RoundTrip(
        if (enough) fullest else -1, if (enough) emptiest else -1, round, travel, held, enough, apart / legs.size, bare, could,
        yearlyCost(v) * round / YEAR_TICKS,
    )
}

/** How many days last calendar year had. */
internal fun World.daysOfLastYear(): Int {
    val newYear = day - Calendar.dayOfYear(startYear, day)
    return Calendar.dayOfYear(startYear, newYear - 1) + 1
}

/** What [v] costs to run for a work year, in today's dollars. */
internal fun World.yearlyCost(v: Carrier): Long = when (v) {
    is Train -> if (settings.eraCosts) v.carEngines.sumOf { running(roster[it]) } else price(v.carEngines.sumOf { roster[it].running })
    is RoadVehicle -> running(v.info)
    is Ship -> running(v.info)
    is Aircraft -> running(v.info)
    else -> 0L
}

/** The likely causes of [v] losing money that last month's figures show, the first the likeliest; at most [MOST_CAUSES]. */
internal fun World.losingCauses(v: Carrier, runs: RouteRuns): List<Cause> {
    if (!running(v)) return listOf(Cause(Cause.Kind.Stopped))
    val legs = legsOf(v)
    if (legs.isEmpty()) return listOf(Cause(Cause.Kind.NoOrders))
    neverOff(v)?.let { return listOf(it) }
    // Only once there's a whole month to go by.
    if (linkStats.values.any { !it.last.empty } && legs.all { (linkStats[it]?.last?.departures ?: 0) == 0 }) return listOf(Cause(Cause.Kind.NoTrips))
    val r = roundTrip(v, runs) ?: return emptyList()
    if (r.couldEarn == 0L) return if (r.bare) listOf(Cause(Cause.Kind.NoCargo)) else emptyList()
    val out = ArrayList<Cause>()
    val pays = r.couldEarn > r.costs
    val heldShare = (r.held * 100 / r.travel.coerceAtLeast(1)).toInt()
    val stopShare = if (r.counted) ((r.round - r.travel) * 100 / r.round).toInt() else 0
    if (heldShare >= HELD_SHARE) out += Cause(Cause.Kind.Held, heldShare)
    // What fuller vehicles can't put right comes before how empty they are.
    if (!pays && r.couldEarn > 0) {
        // Would it pay with half the stopping time, or at a new one's speed.
        val brief = r.round - (r.round - r.travel) / 2
        if (stopShare >= STOP_SHARE && r.couldEarn > r.costs * brief / r.round) out += Cause(Cause.Kind.LongStops, stopShare)
        slowFor(v)?.let { best ->
            val quicker = r.round - r.travel + r.travel * v.topSpeed / best
            if (r.couldEarn > r.costs * quicker / r.round) out += Cause(Cause.Kind.Slow, v.topSpeed, best)
        }
        if (r.apart <= SHORT_TILES) out += Cause(Cause.Kind.Short, r.apart)
    }
    // What a year of rounds 80% full would have earned.
    val year = r.couldEarn * daysOfLastYear() * dayTicks / r.round
    val fill = if (year <= 0) 0 else (runs.earned(this, v) * 80 / year).toInt()
    if (fill < POOR_LOAD) {
        val route = legsOf(v).toSet()
        val mates = route.flatMap { runs.yearOn[it].orEmpty() }.filter { it.owner == v.owner }.distinct()
        val half = year * 5 / 8
        val together = mates.sumOf { runs.earned(this, it) }
        val load = routeLoad(v)
        val needed = if (half <= 0) 0 else ((together + half - 1) / half).toInt()
        when {
            fill < NO_PAY && load >= HALF_FULL -> out += Cause(Cause.Kind.NotPaid)
            r.fullest >= 40 && r.emptiest in 0..15 -> out += Cause(Cause.Kind.OneWay, r.fullest, r.emptiest)
            // Not when even one would run near empty.
            mates.size > needed && together * 2 >= half && !waitingFor(v) -> out += Cause(Cause.Kind.TooMany, mates.size, needed)
            else -> out += Cause(Cause.Kind.Empty, fill, load)
        }
    }
    if (r.bare && r.couldEarn > 0 && r.couldEarn * 2 < r.costs * 3 && out.none { it.kind == Cause.Kind.OneWay }) out += Cause(Cause.Kind.EmptyBack)
    if (pays && stopShare >= STOP_SHARE + 15) out += Cause(Cause.Kind.LongStops, stopShare)
    return out.take(MOST_CAUSES)
}

/** How full the vehicles on [v]'s route left its stops last month, in percent, or -1 if none did. */
private fun World.routeLoad(v: Carrier): Int {
    var on = 0L
    var room = 0L
    for (leg in legsOf(v).toSet()) linkStats[leg]?.last?.let { m ->
        for (c in 0 until cargoCount) if (v.capacity(c) > 0) { on += m.load[c]; room += m.capacity[c] }
    }
    return if (room == 0L) -1 else (on * 100 / room).toInt()
}

/**
 * Half of [v]'s room or more taken by cargo going nowhere in particular that no stop but the one it's from takes,
 * so it rides for good: a bus to a stop nobody lives or works near, say.
 */
private fun World.neverOff(v: Carrier): Cause? {
    if (v.orders.any { Order.has(it, Order.UNLOAD) || Order.has(it, Order.TRANSFER) }) return null
    val stops = v.orders.filter { isStop(it) }.mapNotNull { stations.getOrNull(Order.station(it)) }.distinct()
    val aboard = IntArray(cargoCount) { c ->
        v.cargo[c].sumOf { p -> if (p.dest == -1 && stops.none { it.id != p.origin && accepts(it, c) }) p.count else 0 }
    }
    if (aboard.sum() * 2 < (0 until cargoCount).sumOf { v.capacity(it) }.coerceAtLeast(1)) return null
    val c = aboard.indices.maxBy { aboard[it] }
    return Cause(Cause.Kind.NotTaken, aboard[c], c)
}

/** Whether a vehicleful or more of what [v] carries waits at every stop on its way, on average. */
private fun World.waitingFor(v: Carrier): Boolean {
    val at = v.orders.filter { isStop(it) }.map { Order.station(it) }.distinct()
    var waiting = 0L
    var room = 0L
    for (c in 0 until cargoCount) {
        val cap = v.capacity(c)
        if (cap == 0) continue
        room += cap
        for (id in at) waiting += stations.getOrNull(id)?.waiting(c) ?: 0
    }
    return waiting >= room * at.size
}

/** The top speed of the fastest vehicle of [v]'s sort on sale now, if [v] does no more than 60% of it; null otherwise. Not counting electric engines, which need wires. */
private fun World.slowFor(v: Carrier): Int? {
    val kind = when (v) { is Train -> VehicleKind.ENGINE; is RoadVehicle -> VehicleKind.ROAD; is Ship -> VehicleKind.SHIP; else -> return null }
    if (v is Train && (v.maglev || v.hyperloop)) return null
    var best = 0
    for (e in roster.engines) {
        if (e.kind != kind || !onSale(e) || e.maglev || e.hyperloop) continue
        if (kind == VehicleKind.ENGINE && (!e.pulls || e.isTender || e.traction == Traction.ELECTRIC && !(v as Train).electric)) continue
        // A bus against buses, a truck against trucks.
        if (kind != VehicleKind.ENGINE && e.cargoes.none { v.capacity(it) > 0 }) continue
        best = maxOf(best, e.speed)
    }
    return best.takeIf { best > 0 && v.topSpeed * 100 <= best * SLOW_SHARE }
}

private fun World.calendarDays(ticks: Long) = ticks / dayTicks

private fun World.vehicleTrouble(v: Carrier, lost: Boolean, runs: RouteRuns): Attention? {
    val ref = vehicleRef(v)
    fun row(t: Trouble, figure: Long, extra: Int = 0, vararg causes: Cause?) = Attention(t, figure, extra, causes.filterNotNull().take(MOST_CAUSES), ref = ref)
    if (v is Train && v.running && !v.inDepot) {
        val behind = if (v.held && v.speed == 0) firstInWay(v, eitherWay = true) else null
        val filling = behind != null && !v.snowbound && !v.stuck && queueHead(v)?.let { fillingUp(it) } == true
        val cause = when {
            v.snowbound -> Cause(Cause.Kind.Snow)
            v.stuck -> Cause(Cause.Kind.HeadOn)
            behind != null && behind.brokenFor > 0 -> Cause(Cause.Kind.Broken)
            filling -> Cause(Cause.Kind.Filling)
            else -> null
        }
        val long = if (filling) WAIT_TICKS else STUCK_TICKS.toLong()
        if (v.snowbound || v.stuck || v.held && v.speed == 0 && v.heldTicks >= long) return row(Trouble.Stuck, calendarDays(v.heldTicks.toLong()), 0, cause)
    }
    if (v is RoadVehicle && v.running && !v.inDepot && v.speed == 0 && v.waiting == 0 && v.brokenFor == 0 && v.heldTicks >= STUCK_TICKS) {
        val head = queueHead(v)
        val filling = head != null && fillingUp(head)
        val cause = if (filling) Cause(Cause.Kind.Filling) else if (head != null && head.brokenFor > 0) Cause(Cause.Kind.Broken) else null
        if (!filling || v.heldTicks >= WAIT_TICKS) return row(Trouble.Stuck, calendarDays(v.heldTicks.toLong()), 0, cause)
    }
    if (lost) {
        val to = when (v) { is Train -> v.target; is RoadVehicle -> v.target; is Ship -> v.target; else -> -1 }
        return row(Trouble.Lost, 0, to)
    }
    fullWait(v, runs)?.let { return it }
    val life: Int
    val best: Int
    val broke: Int
    val service: Boolean
    val serviced: Int
    when (v) {
        is Train -> { life = v.life; best = v.newReliability; broke = v.breakdowns; service = v.service; serviced = v.serviced }
        is RoadVehicle -> { life = v.info.life; best = v.info.reliability * 100; broke = v.breakdowns; service = v.service; serviced = v.serviced }
        is Ship -> { life = v.info.life; best = v.info.reliability * 100; broke = v.breakdowns; service = v.service; serviced = v.serviced }
        is Aircraft -> { life = v.info.life; best = v.info.reliability * 100; broke = v.breakdowns; service = v.service; serviced = v.serviced }
        else -> return null
    }
    val days = workDay - builtOn(v)
    val years = days / 365
    val since = workDay - serviced
    // Twice what one new and serviced on time would, over a year or more.
    val usual = ((10_000L - best + WEAR_A_DAY * SERVICE_DAYS / 2) * days / BREAKDOWN_ODDS).coerceAtLeast(1) / (if (settings.breakdowns == Breakdowns.REDUCED) 2 else 1)
    val breaks = if (years >= 1 && settings.breakdowns != Breakdowns.NONE && broke >= FEW_BREAKDOWNS * years && broke > usual * 2) {
        val why = when {
            !service -> Cause(Cause.Kind.NoService)
            since >= SERVICE_DAYS * 2 -> Cause(Cause.Kind.Overdue, since)
            years >= life -> Cause(Cause.Kind.Aged, years * 100 / life.coerceAtLeast(1))
            else -> null
        }
        row(Trouble.Breaking, broke.toLong(), years, why)
    } else null
    if (lostMoney(v)) {
        val causes = losingCauses(v, runs)
        // Why it breaks down so often is told too, as it earns nothing while it stands broken down.
        val worn = breaks?.causes?.firstOrNull()?.takeIf { running(v) }
        return row(Trouble.Losing, profitLastYear(v), 0, *(if (worn != null) causes.take(MOST_CAUSES - 1) + worn else causes).toTypedArray())
    }
    if (breaks != null) return breaks
    if (years >= life && life > 0) {
        val c = companies[v.owner]
        val why = if (v.renewFailed) Cause(Cause.Kind.NoMoney) else if (!c.autorenew || v.renewOff) Cause(Cause.Kind.NoRenewal) else null
        return row(Trouble.Old, years.toLong(), life, why)
    }
    return null
}

/** Whether [v] stands at a stop its orders keep it at till it's full. */
private fun fillingUp(v: Carrier): Boolean {
    val o = v.orders.getOrNull(v.order) ?: return false
    return v.waiting > 0 && running(v) && v.leftAt < 0 && v.leftFrom >= 0 && v.leftFrom == Order.station(o) && (Order.has(o, Order.FULL_LOAD) || Order.has(o, Order.FULL_LOAD_ANY))
}

/** The train at the front of those [t] is held behind, or null with none in its way. */
private fun World.queueHead(t: Train): Train? {
    var head: Train? = null
    var cur = t
    repeat(MOST_QUEUED) {
        val next = if (cur.steps.isEmpty()) null else firstInWay(cur, eitherWay = true)
        if (next == null || next === t) return head
        head = next
        if (!next.held || next.waiting > 0 || next.brokenFor > 0) return head
        cur = next
    }
    return head
}

/** The road vehicle at the front of the queue [v] is in, or null with none ahead of it on its tile or the next. */
private fun World.queueHead(v: RoadVehicle): RoadVehicle? {
    var head: RoadVehicle? = null
    var cur = v
    repeat(MOST_QUEUED) {
        val place = roadPlace(cur.at)
        val exit = roadStepExit(cur.at)
        val left = roadStepLength(cur.at) - cur.along
        val after = roadPlaceAfter(cur.at)
        var next: RoadVehicle? = null
        var nearest = Int.MAX_VALUE
        for (o in roadVehicles) {
            if (o == null || o === cur || o.inDepot) continue
            val gap = when {
                roadPlace(o.at) == place && roadStepExit(o.at) == exit -> (left - (roadStepLength(o.at) - o.along)).takeIf { it > 0 }
                roadPlace(o.at) == after && roadStepEntry(o.at) == Track.opposite(exit) -> left + o.along
                else -> null
            } ?: continue
            if (gap < nearest) { nearest = gap; next = o }
        }
        val o = next ?: return head
        if (o === v) return head
        head = o
        if (o.speed > 0 || o.waiting > 0 || o.brokenFor > 0) return head
        cur = o
    }
    return head
}

/** [v] stood at a stop waiting to fill up for [WAIT_TICKS] or more, as far as when it got there is known. */
private fun World.fullWait(v: Carrier, runs: RouteRuns): Attention? {
    val o = v.orders.getOrNull(v.order) ?: return null
    if (v.waiting <= 0 || v.leftAt >= 0 || v.leftFrom < 0 || v.leftFrom != Order.station(o) || !running(v)) return null
    if (!Order.has(o, Order.FULL_LOAD) && !Order.has(o, Order.FULL_LOAD_ANY)) return null
    val s = stations.getOrNull(v.leftFrom) ?: return null
    val short = (0 until cargoCount).filter { v.capacity(it) > 0 && v.load(it) < v.capacity(it) }
    if (short.isEmpty()) return null
    // When it got there: noted for those sharing orders, else when it last left a stop and how long that leg takes.
    val since = if (v.orderReachedAt >= 0) v.orderReachedAt else {
        val before = stopBefore(v)
        val leg = linkTimes[linkKey(before, s.id)] ?: return null
        if (v.departed <= 0) return null
        v.departed + leg
    }
    val waited = tick - since
    if (waited < WAIT_TICKS) return null
    val causes = ArrayList<Cause>()
    val waiters = runs.all.count { w ->
        w.owner == v.owner && w.waiting > 0 && w.leftFrom == s.id && w.leftAt < 0 && w.orders.getOrNull(w.order).let { it != null && (Order.has(it, Order.FULL_LOAD) || Order.has(it, Order.FULL_LOAD_ANY)) } &&
            short.any { w.capacity(it) > w.load(it) }
    }
    if (waiters > 1) causes += Cause(Cause.Kind.Queue, waiters)
    val full = (0 until cargoCount).any { v.capacity(it) > 0 && v.load(it) >= v.capacity(it) }
    if (full) causes += Cause(Cause.Kind.MixedLoad, short.first())
    else short.maxBy { v.capacity(it) }.let { c ->
        if (s.boardedLastMonth[c] < v.capacity(c) * 2) causes += Cause(Cause.Kind.LittleCargo, s.boardedLastMonth[c], c)
    }
    return Attention(Trouble.Waiting, calendarDays(waited), s.id, causes.take(MOST_CAUSES), ref = vehicleRef(v))
}

/** Station [s] with [MUCH_CARGO] or more of one cargo waiting, and at least what left with a month's vehicles. */
private fun World.stationTrouble(s: Station, runs: RouteRuns): Attention? {
    var c = -1
    for (k in 0 until cargoCount) if (s.waiting(k) >= MUCH_CARGO && s.waiting(k) >= s.boardedLastMonth[k] && (c < 0 || s.waiting(k) > s.waiting(c))) c = k
    if (c < 0) return null
    val callers = runs.all.filter { v -> v.capacity(c) > 0 && v.orders.any { isStop(it) && Order.station(it) == s.id && !Order.has(it, Order.NO_LOAD) } }
    var room = 0L
    var load = 0L
    var departures = 0
    for ((key, l) in linkStats) if (linkFrom(key) == s.id && l.last.capacity[c] > 0) {
        room += l.last.capacity[c]
        load += l.last.load[c]
        departures += l.last.departures
    }
    val full = if (room > 0) (load * 100 / room).toInt() else 0
    val cause = when {
        callers.isEmpty() -> Cause(Cause.Kind.NotCarried)
        full >= FULL_SHARE -> Cause(Cause.Kind.LeaveFull, full)
        // Fewer than one a week.
        departures in 1..3 -> Cause(Cause.Kind.FewCalls, departures)
        else -> null
    }
    return Attention(Trouble.Cargo, s.waiting(c).toLong(), c, listOfNotNull(cause), station = s.id)
}

/** Contract [k], number [i], short of what it asks with little time left: two months for a total by a date, 10 days for a month's. */
private fun World.contractTrouble(i: Int, k: Contract): Attention? {
    if (k.count >= k.amount) return null
    val year = Calendar.year(startYear, day)
    val month = Calendar.month(startYear, day)
    if (k.season != Contract.BY_DATE && (!k.started || k.season == Contract.WINTER && month in 3..9)) return null
    // Days to the end of the month it's counted at.
    val last = if (k.season == Contract.BY_DATE) k.until else year * 12 + month
    val left = firstOf(last + 1) - day
    if (left > (if (k.season == Contract.BY_DATE) 60 else 10)) return null
    return Attention(Trouble.Contract, k.count.toLong(), left, if (k.count == 0) listOf(Cause(Cause.Kind.NoneYet)) else emptyList(), contract = i)
}

/** The game day of the first of [month], as year * 12 + month. */
private fun World.firstOf(month: Int): Int {
    var d = day - Calendar.dayOfMonth(startYear, day) + 1
    fun at(x: Int) = Calendar.year(startYear, x) * 12 + Calendar.month(startYear, x)
    // 32 days on from a first is always in the next month; back from there to its first.
    while (at(d) < month) d += 32 - (Calendar.dayOfMonth(startYear, d + 32) - 1)
    return d
}

private const val MOST_CAUSES = 2
/** Percent of the way held, and of the round stood at stops, that counts as a lot. */
private const val HELD_SHARE = 25
private const val STOP_SHARE = 50
/** Stops no further apart than this earn little however full. */
private const val SHORT_TILES = 15
/** Percent of what full loads would earn, below which it's running mostly empty. */
private const val POOR_LOAD = 50
/** Earning less than this percent of full loads while its route's vehicles leave this full, it isn't being paid for them. */
private const val NO_PAY = 15
private const val HALF_FULL = 50
/** Departures last month on a leg before its load and how often they leave are worth going by. */
private const val ENOUGH_DEPARTURES = 4
private const val YEAR_TICKS = 365L * Calendar.TICKS_PER_DAY
private const val SLOW_SHARE = 60
private const val FULL_SHARE = 90
/** Ticks held before it's stuck, and waiting for a load before it's long: 10 and 60 work days. */
private const val STUCK_TICKS = Calendar.TICKS_PER_DAY * 10
private const val WAIT_TICKS = Calendar.TICKS_PER_DAY * 60L
/** How many places ahead the front of a queue is looked for. */
private const val MOST_QUEUED = 50
private const val MUCH_CARGO = 200
/** Breakdowns a work year that aren't worth a mention. */
private const val FEW_BREAKDOWNS = 3

package com.rm.interchange.sim

import kotlin.math.abs

/**
 * A first route worth building: [vehicles] of model [model], a train's engine with [cars] of [wagon] behind it, taking
 * [cargo] from [from] to [to] and back. Those are towns for passengers and industries for freight. [profit] is what
 * it's expected to make in a calendar year after running costs and upkeep, [cost] what the lot costs to build and buy.
 * [a] and [b] are the tiles its two stops would go on.
 */
class RouteIdea internal constructor(
    val train: Boolean, val from: Int, val to: Int, val cargo: Int, val model: Int, val wagon: Int, val cars: Int, val vehicles: Int,
    val profit: Long, val cost: Long, val a: Int, val b: Int,
    internal val road: RoadIdea? = null, internal val rail: RailFound? = null,
) {
    val freight get() = cargo != Cargo.PASSENGERS

    companion object {
        /** [amount] to two figures, as close as an estimate can say. */
        fun about(amount: Long): Long {
            var unit = 1L
            while (amount / unit >= 100) unit *= 10
            return (amount + unit / 2) / unit * unit
        }
    }
}

/** Whether [company] could still build [idea] as it was found, or once [started] on it, whether both its ends are still there. */
fun World.stillPossible(company: Int, idea: RouteIdea, started: Boolean): Boolean {
    val c = companies.getOrNull(company)?.takeIf { !it.gone } ?: return false
    if (idea.freight && listOf(idea.from, idea.to).any { id -> industries.getOrNull(id)?.let { it.closed || it.closing > 0 } != false }) return false
    if (started) return true
    if (c.money < idea.cost || Calendar.year(startYear, day) !in roster[idea.model].let { it.from until it.until }) return false
    if (roadStops.containsKey(idea.a) || roadStops.containsKey(idea.b)) return false
    idea.road?.let { r -> return r.runs.all { roadCost(c, it) >= 0 } && !depotTiles.containsKey(r.garage.first) }
    val r = idea.rail!!
    // Land still clear, or a road to cross, or a building it was to pull down.
    fun clear(i: Int) = railFree(i) || r.houses.isNotEmpty() && house[i].toInt() != 0
    return r.path.all { (it / 16).let { i -> clear(i) || road[i].toInt() != 0 && track[i].toInt() == 0 } } &&
        listOf(r.a, r.b).all { t -> (1..t.n).all { clear(t.platform(this, it)) } }
}

/** The road a [RouteIdea] goes by: what to lay, where its stops and garage go. */
internal class RoadIdea(val path: IntArray, val runs: List<Command.Road>, val siteA: StopSite, val siteB: StopSite, val garage: Pair<Int, Int>)

/**
 * Looks for the best first route [company] could build with the money it has: a bus or truck line or a railway, by the
 * land each really needs, the prices of the day and what the places at its ends make. Call [step] on the game thread
 * until it's done, a little each time, then read [best], null if nothing found would pay.
 *
 * It only reads the world. Nothing's built, borrowed or drawn from the game's dice, and what the world works out as
 * needed is left as it was.
 */
class RouteIdeas(private val world: World, private val company: Int) {
    var best: RouteIdea? = null
        private set
    private var bestScore = 0L

    /** Something to try, with about what it would score. */
    private class Pick(val rail: Boolean, val from: Int, val to: Int, val cargo: Int, val engine: Engine?, val score: Long)

    private val picks = ArrayList<Pick>()
    private val fitted = HashMap<Int, List<RailTrain>>()
    private var stage = 0
    private var at = 0
    private var railTried = 0
    private var roadTried = 0
    private var job: RailJob? = null
    private var found: RailFound? = null
    private val bigTowns = world.towns.sortedWith(compareByDescending<Town> { it.population }.thenBy { it.id }).take(MOST_TOWNS)
    private val makers = world.industries.filter { !it.closed && it.closing == 0 }.sortedWith(compareByDescending<Industry> { makes(it) }.thenBy { it.id }).take(MOST_INDUSTRIES)

    private fun makes(ind: Industry): Long {
        val kind = world.roster.industries[ind.kind]
        return (0 until world.cargoCount).maxOf { kind.produces[it].toLong() * ind.level / 16 * world.roster.cargo.rate[it] }
    }

    /** Whether it's looking in [w]. */
    fun isOf(w: World) = w === world

    /** Looks a little further; true once it's done. */
    fun step(): Boolean {
        val c = world.companies.getOrNull(company)?.takeIf { !it.gone } ?: return true
        world.looking = true
        try {
            when (stage) {
                0 -> {
                    bigTowns.getOrNull(at++)?.let { fromTown(c, it) } ?: next()
                    return false
                }
                1 -> {
                    makers.getOrNull(at++)?.let { fromIndustry(c, it) } ?: run {
                        next()
                        picks.sortWith(compareByDescending<Pick> { it.score }.thenBy { it.from }.thenBy { it.to }.thenBy { it.cargo })
                    }
                    return false
                }
            }
            val p = picks.getOrNull(at) ?: return true
            // The guesses are on the high side, so nothing left can do better than one that beats them.
            if (p.score <= bestScore) return true
            if (p.rail) {
                if (railTried >= MOST_RAIL) { at++; return false }
                if (!tryRail(c, p)) return false
                railTried++
            } else {
                if (roadTried >= MOST_ROAD) { at++; return false }
                tryRoad(c, p)
                roadTried++
            }
            at++
            return false
        } finally {
            world.looking = false
        }
    }

    private fun next() {
        stage++
        at = 0
    }

    private fun fromTown(c: Company, t: Town) = with(world) {
        if (t.population < MIN_TOWN || townRefuses(c, t.x, t.y)) return@with
        val model = bestModel(Cargo.PASSENGERS, ROAD_FURTHEST)
        for (o in towns) {
            if (o.id == t.id || o.population < MIN_TOWN) continue
            // Each pair once: a smaller one from the bigger.
            if (o.population > t.population || o.population == t.population && o.id < t.id) continue
            val d = abs(o.x - t.x) + abs(o.y - t.y)
            if (d > RAIL_FURTHEST || townRefuses(c, o.x, o.y)) continue
            if (model != null && d in MIN_APART..ROAD_FURTHEST) guessRoad(c, t.id, o.id, Cargo.PASSENGERS, model, d, t.population, o.population)
            if (d >= RAIL_MIN && o.population >= RAIL_TOWN) guessRail(c, t.id, o.id, Cargo.PASSENGERS, 0, d, t.population, o.population, index(t.x, t.y), index(o.x, o.y))
        }
    }

    private fun fromIndustry(c: Company, ind: Industry) = with(world) {
        val kind = roster.industries[ind.kind]
        val (x, y) = middle(ind)
        if (townRefuses(c, x, y)) return@with
        for (cg in 0 until cargoCount) {
            val month = monthly(ind, cg)
            if (month <= 0 || industryStations[ind.id].orEmpty().any { id -> stations.getOrNull(id)?.let { it.lastCall[cg] >= 0 } == true }) continue
            val model = bestModel(cg, ROAD_FURTHEST)
            // The nearest few that take it.
            val takers = industries().filter { it.id != ind.id && it.kind != ind.kind && keepsTaking(roster.industries[it.kind], cg) }
                .map { o -> middle(o).let { (ox, oy) -> Triple(o, abs(ox - x) + abs(oy - y), index(ox, oy)) } }
                .filter { it.second in MIN_APART..RAIL_FURTHEST }.sortedWith(compareBy({ it.second }, { it.first.id })).take(TAKERS)
            for ((o, d, there) in takers) {
                if (townRefuses(c, there % width, there / width)) continue
                if (model != null && d <= ROAD_FURTHEST) guessRoad(c, ind.id, o.id, cg, model, d, month, 0)
                if (d >= RAIL_MIN && kind.produces[cg] > 0) guessRail(c, ind.id, o.id, cg, taken(month), d, 0, 0, index(x, y), there)
            }
        }
    }

    private fun World.industries() = industries.filter { !it.closed && it.closing == 0 }

    /**
     * What [ind] makes of cargo [cg] in a month, over a year's seasons and usual weather: nothing in the months a harbour's
     * frozen and the one after, less for mud and drought. 0 where a pack's rule decides it.
     */
    private fun monthly(ind: Industry, cg: Int): Int {
        val kind = world.roster.industries[ind.kind]
        if (kind.production[cg] != null) return 0
        val weather = if (world.settings.weather) kind.weather else 0
        val year = Calendar.year(world.startYear, world.day)
        val share = (0 until 12).sumOf { m ->
            if (weather and IndustryKind.ICE != 0 && (Climate.normal(world.settings.region, year, m * 30 + 15) < 0 || Climate.normal(world.settings.region, year, (m + 11) % 12 * 30 + 15) < 0)) 0 else kind.seasons[m]
        } * (if (weather and (IndustryKind.THAW or IndustryKind.CROPS) != 0) 85 else 100) / 100
        return kind.produces[cg] * ind.level / 16 * share / 1200
    }

    /** What of [month] a station takes with something always loading there, by the rating it keeps. */
    private fun taken(month: Int) = month * railRating(0, 0, 0) / 255

    /** Whether [kind] would go on taking [cg] with nothing else brought: one that has to have something else with it fills up. */
    private fun keepsTaking(kind: IndustryKind, cg: Int) = kind.takes(cg) &&
        (!world.settings.stockpiles || !kind.hasRecipe || kind.recipeIn[cg] == 0 || kind.recipeIn.indices.all { it == cg || kind.recipeIn[it] == 0 })

    private fun guessRoad(c: Company, from: Int, to: Int, cargo: Int, model: Engine, d: Int, a: Int, b: Int) = with(world) {
        val fixed = build(Surface.COST[surfaceFor(model)], Mix.SURFACES[surfaceFor(model)]) * d / 2
        var score = 0L
        for (n in 1..MOST_VEHICLES) {
            val profit = roadProfit(model, cargo, n, d, d, a, b, d / 2, surfaceFor(model))
            val cost = fixed + price(model.cost) * n
            if (cost <= c.money) score = maxOf(score, score(profit, cost))
        }
        if (score > 0) picks += Pick(false, from, to, cargo, model, score)
    }

    private fun guessRail(c: Company, from: Int, to: Int, cargo: Int, load: Int, d: Int, a: Int, b: Int, tileA: Int, tileB: Int) = with(world) {
        val fixed = build(Prices.TRACK, Mix.TRACK) * d
        var score = 0L
        for (t in fitted.getOrPut(cargo) { railTrains(cargo, LOOSE_LOAD, TRAIN_PLATFORMS) }) {
            val cost = fixed + trainCost(t)
            if (cost > c.money) continue
            score = maxOf(score, score(yearly(c, t, cargo, load, a, b, d, tileA, tileB), cost))
        }
        if (score > 0) picks += Pick(true, from, to, cargo, null, score)
    }

    /** What a route's worth: what it makes over [YEARS] work years past what it costs, or 0 if it doesn't pay in that. */
    private fun score(profit: Long, cost: Long) = (profit * YEARS - cost).coerceAtLeast(0L)

    private fun surfaceFor(model: Engine): Int {
        val open = Surface.entries(Calendar.year(world.startYear, world.day))
        return open.firstOrNull { Surface.SPEED[it] >= model.speed } ?: open.last()
    }

    /** Whether [cost], and a tenth more for what comes up, is within the money in hand. */
    private fun inMoney(c: Company, cost: Long) = cost * 11 / 10 <= c.money

    private fun tryRoad(c: Company, p: Pick) = with(world) {
        val model = p.engine!!
        val freight = p.cargo != Cargo.PASSENGERS
        val ta = if (freight) null else towns.getOrNull(p.from)
        val tb = if (freight) null else towns.getOrNull(p.to)
        val ia = if (freight) industries.getOrNull(p.from) else null
        val ib = if (freight) industries.getOrNull(p.to) else null
        val path = (if (ta != null && tb != null) roadPath(ta, tb) else if (ia != null && ib != null) middle(ib).let { (x, y) -> roadPath(around(ia), around(ib).toHashSet(), x, y) } else null) ?: return@with
        val surface = surfaceFor(model)
        val runs = runs(c.id, path, surface)
        val each = runs.map { roadCost(c, it) }
        if (each.any { it < 0 }) return@with
        val laid = laidEdges(path)
        val joined = joinedBy(path, laid)
        val siteA = (if (ta != null) townStop(c, ta, laid, joined, -1) else stopSiteBy(c, ia!!, path, true, laid, joined, -1)) ?: return@with
        siteA.spur?.let { addSpur(laid, it) }
        val siteB = (if (tb != null) townStop(c, tb, laid, joined, siteA.tile) else stopSiteBy(c, ib!!, path, false, laid, joined, siteA.tile)) ?: return@with
        siteB.spur?.let { addSpur(laid, it) }
        val garage = garageSite(siteA.tile, laid, joined) ?: return@with
        val built = each.sum() + listOfNotNull(siteA.spur, siteB.spur).sumOf { roadCost(c, it).coerceAtLeast(0) } +
            build(Prices.ROAD_STOP, Mix.ROAD_STOP, siteA.tile) + build(Prices.ROAD_STOP, Mix.ROAD_STOP, siteB.tile) + build(Prices.DEPOT, Mix.DEPOT, garage.first)
        val dist = apart(siteA.tile, siteB.tile)
        // The way along the road, and on to the stops from its ends.
        val tiles = maxOf(dist, path.size + apart(tileOf(path.first()), siteA.tile) + apart(tileOf(path.last()), siteB.tile))
        if (!rivalFits(model, tiles)) return@with
        val own = path.map { tileOf(it) }.distinct().count { roadEdges(it) == 0 }
        val a = if (freight) monthly(ia!!, p.cargo) else peopleBy(siteA.tile, siteB.tile)
        val b = if (freight) 0 else peopleBy(siteB.tile, siteA.tile)
        for (n in 1..MOST_VEHICLES) {
            val profit = roadProfit(model, p.cargo, n, tiles, dist, a, b, own, surface)
            val cost = built + price(model.cost) * n
            if (!inMoney(c, cost)) break
            offer(RouteIdea(false, p.from, p.to, p.cargo, model.id, -1, 0, n, profit * settings.dayLength, cost, siteA.tile, siteB.tile, road = RoadIdea(path, runs, siteA, siteB, garage)), profit)
        }
    }

    private fun offer(idea: RouteIdea, profit: Long) {
        val s = score(profit, idea.cost)
        if (s <= bestScore) return
        best = idea
        bestScore = s
    }

    private fun World.apart(i: Int, j: Int) = abs(i % width - j % width) + abs(i / width - j / width)

    /** A drive-through stop near [t]'s middle once [laid] is built, where the most people are in reach. */
    private fun World.townStop(c: Company, t: Town, laid: Map<Int, Int>, joined: (Int) -> Boolean, other: Int): StopSite? {
        val spots = ArrayList<Pair<Int, Int>>()
        for (y in t.y - STOP_REACH..t.y + STOP_REACH) for (x in t.x - STOP_REACH..t.x + STOP_REACH) {
            if (!inside(x, y)) continue
            val i = index(x, y)
            if (!straightEdges(laid[i] ?: roadEdges(i)) || track[i].toInt() != 0 || roadStops.containsKey(i) || depotTiles.containsKey(i) || spanHeads.containsKey(i) || !isFlat(x, y)) continue
            if (roadEdges(i) != 0 && roadOwner[i].toInt().let { it >= 0 && it != c.id } || townRefuses(c, x, y)) continue
            if (other >= 0 && chebyshev(x, y, other % width, other / width) <= 1) continue
            spots += i to peopleBy(i, other)
        }
        spots.sortWith(compareByDescending<Pair<Int, Int>> { it.second }.thenBy { it.first })
        return spots.take(STOP_TRIES).firstOrNull { joined(it.first) }?.let { StopSite(it.first, null) }
    }

    /** People living and working in reach of a stop on tile [i] and nearer it than one on [other], that no station has yet. */
    private fun World.peopleBy(i: Int, other: Int): Int {
        val sx = i % width
        val sy = i / width
        var people = 0
        for (y in maxOf(0, sy - CATCHMENT)..minOf(height - 1, sy + CATCHMENT)) for (x in maxOf(0, sx - CATCHMENT)..minOf(width - 1, sx + CATCHMENT)) {
            val n = index(x, y)
            if (house[n].toInt() == 0 || caught(n)) continue
            if (other >= 0 && chebyshev(x, y, other % width, other / width) < chebyshev(x, y, sx, sy)) continue
            val h = roster.houses.getOrNull(houseOf(house[n].toInt())) ?: continue
            people += h.residents + h.jobs
        }
        return people
    }

    /** Carries on looking for [p]'s railway; true once it's been found or can't be. */
    private fun tryRail(c: Company, p: Pick): Boolean = with(world) {
        val freight = p.cargo != Cargo.PASSENGERS
        val j = job ?: run {
            val (sa, sb) = if (freight) {
                val ia = industries[p.from]
                val ib = industries[p.to]
                val (ax, ay) = middle(ia)
                val (bx, by) = middle(ib)
                railSite(ia, bx, by) to railSite(ib, ax, ay)
            } else {
                val ta = towns[p.from]
                val tb = towns[p.to]
                railSite(ta, tb.x, tb.y) to railSite(tb, ta.x, ta.y)
            }
            RailJob(listOf(RailPick(p.from, p.to, p.cargo, if (freight) taken(monthly(industries[p.from], p.cargo)) else 0, sa, sb)), YEARS.toInt(), loose = false)
                .also { n -> n.found = { found = it }; job = n }
        }
        j.left = STEP_STATES
        runPick(c, j, { _, _ -> true }) {} ?: return false
        job = null
        val f = found ?: return true
        found = null
        if (inMoney(c, f.cost)) offer(
            RouteIdea(true, p.from, p.to, p.cargo, f.train.engine.id, f.train.wagon.id, f.train.wagons, 1, f.profit * settings.dayLength, f.cost, f.a.platform(this, 1), f.b.platform(this, 1), rail = f),
            f.profit,
        )
        true
    }

    companion object {
        /** Work years a route has to pay for itself in, and that it's judged over. */
        private const val YEARS = 20L
        /** The biggest towns and busiest industries looked at, and the nearest places that take a cargo. */
        private const val MOST_TOWNS = 60
        private const val MOST_INDUSTRIES = 60
        private const val TAKERS = 3
        /** How far apart, in tiles across and along, a road's and a railway's ends may be. */
        private const val ROAD_FURTHEST = 60
        private const val RAIL_FURTHEST = 90
        /** Routes of each kind looked into properly. */
        private const val MOST_ROAD = 16
        private const val MOST_RAIL = 12
        private const val STOP_TRIES = 6
        /** The most road vehicles suggested. */
        private const val MOST_VEHICLES = 4
        /** Platforms a train is fitted to while guessing. */
        private const val TRAIN_PLATFORMS = 5
        /** Rail search steps taken in one [step], as many as rivals take in a tick. */
        private const val STEP_STATES = RAIL_TICK_STATES
    }
}

/**
 * What [n] of road vehicle [model] are expected to make in a work year after running costs and upkeep, carrying [cargo]
 * over [tiles] of road between stops [dist] apart, [own] tiles of it the company's, on [surface]. For passengers [a] and
 * [b] are the people in reach of each stop, for freight [a] is what's made at the first in a month.
 */
internal fun World.roadProfit(model: Engine, cargo: Int, n: Int, tiles: Int, dist: Int, a: Int, b: Int, own: Int, surface: Int): Long {
    val table = roster.cargo
    val people = cargo == Cargo.PASSENGERS
    val year = 365L * Calendar.TICKS_PER_DAY
    val speed = minOf(model.speed, Surface.SPEED[surface]).coerceAtLeast(1)
    val run = tiles.toLong() * TILE_TICKS_KMH * ROAD_SLOWER / 100 / speed + STOP_TICKS
    val rate = if (settings.handling) Handling.RATE[Handling.ROAD][table.handling[cargo]] else 0
    fun handled(load: Long) = if (rate == 0) 0L else load * Calendar.TICKS_PER_DAY / rate
    var loadA = model.capacity.toLong()
    var loadB = if (people) loadA else 0L
    var carried = 0L
    // A few times over, as emptier vehicles are handled and come round quicker, and are rated better for it.
    repeat(4) {
        val round = 2 * run + 2 * handled(loadA + loadB)
        val trips = (n * year / round).coerceAtLeast(1)
        val every = (round / Calendar.TICKS_PER_DAY / n).toInt()
        // What comes in a year to a stop called at that often.
        fun comes(m: Int): Long = if (people) m.toLong() * 365 / 32 * railRating(every, model.speed, 0) / 255 else m.toLong() * 12 * railRating(0, model.speed, 0) / 255
        val fromA = minOf(comes(a), trips * model.capacity)
        val fromB = if (people) minOf(comes(b), trips * model.capacity) else 0L
        loadA = if (people) fromA / trips else model.capacity.toLong()
        loadB = fromB / trips
        carried = fromA + fromB
    }
    val aboard = run + handled(loadA)
    // Freight waits on board for a full load, half of it the whole time it takes to fill.
    val filling = if (people) 0 else (model.capacity * 15L / a.coerceAtLeast(1)).toInt()
    val days = (aboard / Calendar.TICKS_PER_DAY).toInt() + filling
    val share = (100 - (days - dist * table.pace[cargo] - table.grace[cargo]).coerceAtLeast(0) * table.decay[cargo]).coerceAtLeast(33)
    val pace = (dist * 100L * Calendar.TICKS_PER_DAY / aboard).toInt()
    val span = (Cargo.FAST_TO - Cargo.FAST_FROM) * 100
    val fast = table.fast[cargo] * (pace - Cargo.FAST_FROM * 100).coerceIn(0, span) / span
    val income = pay(carried * (if (people) PEOPLE_KEEP else FREIGHT_KEEPS) / 100 * dist * table.rate[cargo] * (share + fast) / 10_000)
    // Upkeep on its own road and two stops, in tenths of a cent a work day.
    val upkeep = price((own.toLong() * Upkeep.ROAD[surface] * roadUpkeepFactor() / 1_000 + 2 * Upkeep.STOP) * 365 / 1_000)
    return income - running(model) * n - upkeep
}

/** Percent longer than at top speed a road vehicle takes over a road, ticks for turning at a stop, and percent of what a line could carry in a year that it does, passengers and freight, with breakdowns, bad weather and slack days. */
private const val ROAD_SLOWER = 120
private const val STOP_TICKS = 24
private const val PEOPLE_KEEP = 75
private const val FREIGHT_KEEPS = 90

package com.rm.interchange.sim

/*
 * Running until something happens: looks at the world after each tick for news of the kinds asked for, and for
 * troubles the news doesn't tell of, like a breakdown with a train held behind it. Only reads the world, so it
 * changes nothing in lockstep.
 */

/** What can stop the clock, each with its setting. [usual] ones are on till the player says otherwise. */
enum class StopKind(val usual: Boolean) {
    /** One of the company's trains or road vehicles broken down with another of its held behind it. */
    Blocked(true),
    /** Lost, stuck head-on or in snow, slid off the road or run flat. */
    Lost(true),
    /** Vehicles that lost money over the year just ended, or the company short of money. */
    Losing(true),
    Contracts(true),
    Goals(true),
    NewVehicle(true),
    /** Crashes, and washouts, fires, avalanches and floods. */
    Disasters(true),
    /** Vehicles grown old, or that couldn't be renewed or upgraded. */
    Renewal(false),
    Subsidies(false),
    Industries(false),
    Companies(false),
    Weather(false),
    Milestones(true),
    /** The summary at the turn of a decade. */
    Decade(true);

    companion object {
        /** The kinds on at first, as bits by place. */
        val USUAL = entries.filter { it.usual }.fold(0) { bits, k -> bits or k.bit }
    }

    val bit get() = 1 shl ordinal
}

/**
 * What stopped the clock: the [news] of it, or with none, [about] as [vehicleRef] gives for [StopKind.Blocked] and
 * [StopKind.Lost], or how many vehicles for [StopKind.Losing].
 */
class Stopped(val kind: StopKind, val news: News?, val about: Int)

/** Vehicle [id] of an [Autorenew] kind, in one number, as in news about any kind of vehicle. */
fun vehicleRef(kind: Int, id: Int) = (kind shl Autorenew.KIND_SHIFT) or id
fun vehicleRef(v: Carrier) = vehicleRef(
    when (v) { is Train -> Autorenew.TRAIN; is RoadVehicle -> Autorenew.ROAD; is Ship -> Autorenew.SHIP; else -> Autorenew.AIRCRAFT }, v.id,
)
fun refKind(ref: Int) = ref shr Autorenew.KIND_SHIFT
fun refId(ref: Int) = ref and ((1 shl Autorenew.KIND_SHIFT) - 1)

/** The vehicle [ref] stands for, or null if it's gone. */
fun World.vehicleOf(ref: Int): Carrier? = when (refKind(ref)) {
    Autorenew.TRAIN -> trains.getOrNull(refId(ref))
    Autorenew.ROAD -> roadVehicles.getOrNull(refId(ref))
    Autorenew.SHIP -> ships.getOrNull(refId(ref))
    else -> aircraft.getOrNull(refId(ref))
}

/**
 * Watches [world] for [company], for the [kinds] of stop (bits by [StopKind.bit]). Made when the run starts: what's
 * already lost or blocked then doesn't stop it.
 */
class Watch(private val world: World, private val company: Int, private val kinds: Int) {
    /** Vehicles lost, and since when; those told of already are kept at -1 till they find their way. */
    private val lost = HashMap<Int, Long>()
    /** Broken down vehicles told of, till they're mended. */
    private val blocking = HashSet<Int>()
    private var year = Calendar.year(world.startYear, world.day)
    private var day = world.day

    init {
        for (ref in world.lostNow(company)) lost[ref] = -1L
        for (ref in world.blockingNow(company)) blocking += ref
    }

    private fun wants(k: StopKind) = kinds and k.bit != 0

    /** Call after each tick: what happened in it to stop for, or null. */
    fun check(): Stopped? {
        val news = world.news
        var i = news.size - 1
        while (i >= 0 && news[i].tick == world.tick) {
            val k = world.stopKind(news[i], company)
            if (k != null && wants(k)) return Stopped(k, news[i], news[i].about)
            i--
        }
        if (world.day != day) {
            day = world.day
            val now = Calendar.year(world.startYear, day)
            if (now != year) {
                year = now
                if (wants(StopKind.Losing)) world.lostLastYear(company).let { if (it.isNotEmpty()) return Stopped(StopKind.Losing, null, it.size) }
            }
        }
        if (world.tick % LOOK_TICKS != 0L) return null
        if (wants(StopKind.Blocked)) {
            val now = world.blockingNow(company)
            blocking.retainAll(now)
            for (ref in now) if (blocking.add(ref)) return Stopped(StopKind.Blocked, null, ref)
        }
        if (wants(StopKind.Lost)) {
            val now = world.lostNow(company)
            lost.keys.retainAll(now)
            for (ref in now) {
                val since = lost.getOrPut(ref) { world.tick }
                if (since >= 0 && world.tick - since >= LOST_TICKS) {
                    lost[ref] = -1L
                    return Stopped(StopKind.Lost, null, ref)
                }
            }
        }
        return null
    }

    private companion object {
        /** Ticks between looks for lost and blocked vehicles. */
        const val LOOK_TICKS = 16L
        /** Lost this long before it counts, as one may find its way at its next try. */
        const val LOST_TICKS = Calendar.TICKS_PER_DAY * 2L
    }
}

/** The kind of stop news [n] is for [company], or null for none: news about others' vehicles and contracts isn't. */
internal fun World.stopKind(n: News, company: Int): StopKind? = when (n.kind) {
    News.SNOWBOUND, News.TRAIN_STUCK -> StopKind.Lost.takeIf { trains.getOrNull(n.about)?.owner == company }
    News.SLID -> StopKind.Lost.takeIf { roadVehicles.getOrNull(n.about)?.owner == company }
    News.RAN_FLAT -> StopKind.Lost.takeIf { vehicleOf(n.about)?.owner == company }
    News.TRAIN_OLD -> StopKind.Renewal.takeIf { trains.getOrNull(n.about)?.owner == company }
    News.RENEW_FAILED, News.UPGRADE_FAILED -> StopKind.Renewal.takeIf { vehicleOf(n.about)?.owner == company }
    News.COMPANY_TROUBLE -> if (n.about == company) StopKind.Losing else StopKind.Companies
    News.COMPANY_FOR_SALE, News.COMPANY_BOUGHT, News.COMPANY_BANKRUPT, News.COMPANY_RESTARTED -> StopKind.Companies
    News.COMPANY_STARTED -> StopKind.Companies.takeIf { n.about != company }
    // A month met is left to the news: it comes every month of a contract that's going well.
    News.CONTRACT_OFFERED -> StopKind.Contracts
    News.CONTRACT_MISSED, News.CONTRACT_FAILED, News.CONTRACT_DONE -> StopKind.Contracts.takeIf { contracts.getOrNull(n.about)?.company == company }
    News.GOAL_MET, News.GOAL_FAILED, News.SCENARIO_WON, News.SCENARIO_LOST -> StopKind.Goals
    News.NEW_VEHICLE -> StopKind.NewVehicle
    News.CRASH -> StopKind.Disasters.takeIf { crashFor(n.about)?.vehicles?.any { it.owner == company } == true }
    News.WASHOUT, News.AVALANCHE -> StopKind.Disasters.takeIf { owner[n.about].toInt() == company }
    // A fire spreads a tile or so a day, with news of each, so only the first of a run of them.
    News.FIRE -> StopKind.Disasters.takeIf { n === news.first { it.kind == News.FIRE && (it === n || owner[it.about].toInt() == company) } && owner[n.about].toInt() == company }
    News.BIG_FIRE, News.FLOOD -> StopKind.Disasters
    News.SUBSIDY_OFFERED, News.SUBSIDY_AWARDED -> StopKind.Subsidies
    News.INDUSTRY_OPENS, News.INDUSTRY_CLOSES, News.PRODUCTION_UP, News.PRODUCTION_DOWN, News.PROSPECTING_FAILED, News.INDUSTRY_CLOSING, News.FUEL_SHOCK -> StopKind.Industries
    News.DIVERTED -> StopKind.Weather.takeIf { aircraft.getOrNull(n.about)?.owner == company }
    News.CLIMATE_DECADE -> StopKind.Weather
    News.MILESTONE -> StopKind.Milestones.takeIf { n.about shr 8 == company }
    News.DECADE -> StopKind.Decade
    News.RACE_WON, News.RACE_NOBODY -> StopKind.Contracts.takeIf { contracts.getOrNull(n.about)?.racers?.any { it.company == company } == true }
    News.GRUDGE -> StopKind.Companies.takeIf { n.about shr 8 and 255 == company }
    News.RIVAL_MOVE -> StopKind.Companies
    else -> StopKind.Weather.takeIf { News.isWarning(n.kind) && Warning.company(n.about) == company }
}

/** Whether train [t] is stood on the line with no way on and nothing holding it, as at a dead end. */
internal fun stoodNoWay(t: Train) = t.running && !t.inDepot && t.speed == 0 && t.route == null && t.target != -2 && t.waiting == 0 &&
    t.aside < 0 && !t.held && t.brokenFor == 0 && t.wreckedFor == 0 && !t.snowbound

/** [company]'s vehicles with no way to where they're going right now. A train just off from a stop may be among them for a tick. */
internal fun World.lostNow(company: Int): Set<Int> {
    val out = HashSet<Int>()
    for (t in trains) if (t != null && t.owner == company && t.running && !t.inDepot && (t.lostUntil > tick || stoodNoWay(t))) out += vehicleRef(t)
    for (v in roadVehicles) if (v != null && v.owner == company && v.running && !v.inDepot && v.lostUntil > tick) out += vehicleRef(v)
    for (v in ships) if (v != null && v.owner == company && v.running && !v.inDepot && v.route == null && v.lostUntil > tick) out += vehicleRef(v)
    return out
}

/** [company]'s broken down trains and road vehicles with another of its vehicles held behind them. */
internal fun World.blockingNow(company: Int): Set<Int> {
    val out = HashSet<Int>()
    if (trains.any { it != null && it.owner == company && it.brokenFor > 0 && !it.inDepot && it.speed == 0 }) {
        for (t in trains) {
            if (t == null || t.owner != company || !t.held || t.speed != 0 || t.brokenFor > 0 || t.inDepot || t.steps.isEmpty()) continue
            val u = firstInWay(t, eitherWay = true) ?: continue
            if (u.owner == company && u.brokenFor > 0 && u.speed == 0) out += vehicleRef(u)
        }
    }
    for (u in roadVehicles) {
        if (u == null || u.owner != company || u.brokenFor <= 0 || u.inDepot || u.slid) continue
        val place = roadPlace(u.at)
        // Held on the same tile going the same way, or on the next one back about to come in.
        val behind = roadVehicles.any { v ->
            v != null && v !== u && v.owner == company && !v.inDepot && v.running && v.speed == 0 && v.waiting == 0 && v.brokenFor == 0 &&
                if (roadPlace(v.at) == place) roadStepExit(v.at) == roadStepExit(u.at)
                else roadPlaceAfter(v.at) == place && roadStepEntry(u.at) == Track.opposite(roadStepExit(v.at))
        }
        if (behind) out += vehicleRef(u)
    }
    return out
}

/** [company]'s vehicles that lost money over last calendar year, having run all of it. */
internal fun World.lostLastYear(company: Int): List<Carrier> = carriers().filter { it.owner == company && lostMoney(it) }

/** Whether [v] lost money over all of last calendar year. Plows and the like carry nothing, so they aren't meant to earn. */
internal fun World.lostMoney(v: Carrier) = profitLastYear(v) < 0 && hadYear(v) && (0 until cargoCount).any { v.capacity(it) > 0 }

internal fun profitLastYear(v: Carrier) = when (v) {
    is Train -> v.profitLastYear
    is RoadVehicle -> v.profitLastYear
    is Ship -> v.profitLastYear
    is Aircraft -> v.profitLastYear
    else -> 0L
}

/** Whether [v] was there for all of last calendar year. */
internal fun World.hadYear(v: Carrier): Boolean {
    val sinceNewYear = Calendar.dayOfYear(startYear, day)
    if (day - sinceNewYear - 365 < 0) return false
    return workDay - builtOn(v) >= (sinceNewYear + 365) * settings.dayLength
}

/** The work day [v] was built. */
internal fun builtOn(v: Carrier) = when (v) {
    is Train -> v.built
    is RoadVehicle -> v.built
    is Ship -> v.built
    is Aircraft -> v.built
    else -> 0
}

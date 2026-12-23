package com.rm.interchange.sim

/**
 * What a company can be the first time it does, told once and kept with its date. New ones go at the end, as saves
 * and news have them by place.
 */
enum class Milestone {
    FIRST_DELIVERY,
    FIRST_RAIL,
    FIRST_SHIP,
    FIRST_AIR,
    /** A delivery by an electric train. */
    FIRST_ELECTRIC,
    FIRST_CONTRACT,
    /** Trains delivering every month from December to the end of February, with snow down and none stuck in it. */
    FIRST_WINTER,
    /** A delivery by train at [COLD_ENOUGH]. */
    DEEP_COLD,
    /** A year with a profit. */
    YEAR_PROFIT,
    /** A loan all paid back. */
    DEBT_FREE,
    TEN_TRAINS,
    FIFTY_VEHICLES,
    /** Towns served at once. */
    FIVE_TOWNS,
    EVERY_TOWN,
    /** A delivery over [ACROSS] of the map one way. */
    ACROSS_MAP,
    GRAIN,
    PASSENGERS,
    FREIGHT,
    CARGOES,
    /** A town it serves growing past a size. */
    TOWN_1000,
    TOWN_3000,
    /** Worth ten times what it started with. */
    TEN_TIMES,
    /** Worth the most of all at a year's end. */
    TOP_COMPANY,
    CENTURY,
}

/** The amounts [Milestone]s ask. */
object Asked {
    const val TRAINS = 10
    const val VEHICLES = 50
    const val TOWNS = 5
    const val GRAIN = 1_000L
    const val PASSENGERS = 10_000L
    const val FREIGHT = 100_000L
    const val CARGOES = 8
    const val TOWN = 1_000
    const val BIG_TOWN = 3_000
    const val TIMES = 10
    const val YEARS = 100
}

/** Fewest towns on a map for serving them all to count. */
private const val TOWNS_FOR_ALL = 3
/** Colder than this, in tenths of a degree. */
private const val COLD_ENOUGH = -300
/** Two thirds. */
private const val ACROSS_OVER = 3
private const val ACROSS_TIMES = 2
/** A station called at in this many work days serves its town. */
private const val SERVED_DAYS = 60
/** Snow on a station's tile for a winter to count, in cm. */
private const val WINTER_SNOW = 5
private const val DECEMBER = 11
private const val MARCH = 2
/** Years of play after which a save from before these were kept has surely had its smaller firsts. */
private const val OLD_YEARS = 2

/** Whether [m] can be reached in this game, for the list. */
fun World.canReach(m: Milestone): Boolean = when (m) {
    Milestone.FIRST_WINTER, Milestone.DEEP_COLD -> settings.weather
    Milestone.FIRST_CONTRACT -> settings.stockpiles && settings.contracts || contracts.isNotEmpty()
    Milestone.FIVE_TOWNS -> towns.size >= Asked.TOWNS
    Milestone.EVERY_TOWN -> towns.size >= TOWNS_FOR_ALL
    Milestone.TOP_COMPANY -> companies.size > 1
    else -> true
}

/** [c] has reached [m] on day [on]: noted and told, the first time. */
internal fun World.reach(c: Company, m: Milestone, on: Int = day) {
    if (c.record.reached[m.ordinal] != CompanyRecord.NOT || c.gone || editor || !human(c.id)) return
    c.record.reached[m.ordinal] = on
    tell(News.MILESTONE, (c.id shl 8) or m.ordinal)
}

/** After [t] is paid for something it brought [company] from [from] to [s]. */
internal fun World.milestonesFor(t: Carrier, company: Company, from: Station, s: Station) {
    val r = company.record
    fun open(m: Milestone) = r.reached[m.ordinal] == CompanyRecord.NOT
    when (t) {
        is Train -> {
            if (open(Milestone.FIRST_RAIL)) reach(company, Milestone.FIRST_RAIL)
            if (t.electric && open(Milestone.FIRST_ELECTRIC)) reach(company, Milestone.FIRST_ELECTRIC)
            if (settings.weather && open(Milestone.DEEP_COLD) && skyAt(s.signX, s.signY).temperature <= COLD_ENOUGH) reach(company, Milestone.DEEP_COLD)
            if (r.winter) r.winterRuns++
        }
        is Ship -> if (open(Milestone.FIRST_SHIP)) reach(company, Milestone.FIRST_SHIP)
        is Aircraft -> if (open(Milestone.FIRST_AIR)) reach(company, Milestone.FIRST_AIR)
    }
    if (open(Milestone.ACROSS_MAP) && farApart(from, s)) reach(company, Milestone.ACROSS_MAP)
    if (open(Milestone.GRAIN) && r.delivered[Cargo.GRAIN] >= Asked.GRAIN) reach(company, Milestone.GRAIN)
    if (open(Milestone.PASSENGERS) && r.delivered[Cargo.PASSENGERS] >= Asked.PASSENGERS) reach(company, Milestone.PASSENGERS)
    if (open(Milestone.FREIGHT) && freightOf(r) >= Asked.FREIGHT) reach(company, Milestone.FREIGHT)
    if (open(Milestone.CARGOES) && r.delivered.count { it > 0 } >= Asked.CARGOES) reach(company, Milestone.CARGOES)
    // Last, so its news is what shows when more than one comes of the same delivery.
    if (open(Milestone.FIRST_DELIVERY)) reach(company, Milestone.FIRST_DELIVERY)
}

private fun freightOf(r: CompanyRecord): Long {
    var n = 0L
    for (c in r.delivered.indices) if (c != Cargo.PASSENGERS && c != Cargo.MAIL) n += r.delivered[c]
    return n
}

private fun World.farApart(a: Station, b: Station): Boolean =
    kotlin.math.abs(a.signX - b.signX) * ACROSS_OVER >= width * ACROSS_TIMES || kotlin.math.abs(a.signY - b.signY) * ACROSS_OVER >= height * ACROSS_TIMES

/** The towns [company] has a station in that's been called at lately, by place in [World.towns]. */
internal fun World.townsServed(company: Int): Set<Int> {
    val out = HashSet<Int>()
    for (s in stations) {
        if (s == null || s.owner != company || s.waypoint) continue
        if (s.lastCall.none { it >= 0 && tick - it <= SERVED_DAYS * Calendar.TICKS_PER_DAY.toLong() }) continue
        stationTown(s)?.let { out += it.id }
    }
    return out
}

/** The end of each month. */
internal fun World.milestonesMonth() {
    for (c in companies) if (!c.gone && human(c.id)) {
        winterMonth(c)
        val now = standing(c)
        for (m in now) reach(c, m)
        if (c.loan > 0) c.record.borrowed = true
        else if (c.record.borrowed) reach(c, Milestone.DEBT_FREE)
        val served = townsServed(c.id)
        for (id in served) {
            val t = towns[id]
            if (t.monthStart < 0) continue
            if (t.monthStart < Asked.TOWN && t.population >= Asked.TOWN) reach(c, Milestone.TOWN_1000)
            if (t.monthStart < Asked.BIG_TOWN && t.population >= Asked.BIG_TOWN) reach(c, Milestone.TOWN_3000)
        }
    }
    for (t in towns) {
        t.monthStart = t.population
        if (t.decadeStart < 0) t.decadeStart = t.population
    }
}

private fun World.winterMonth(c: Company) {
    val r = c.record
    when (Calendar.month(startYear, day)) {
        DECEMBER -> {
            r.winter = settings.weather && r.reached[Milestone.FIRST_WINTER.ordinal] == CompanyRecord.NOT && trains.any { it != null && it.owner == c.id && it.running && !it.snowbound }
            r.winterRuns = 0
            r.winterSnow = false
        }
        in 0..MARCH -> if (r.winter) {
            if (stations.any { it != null && it.owner == c.id && inside(it.signX, it.signY) && (weather.snow[index(it.signX, it.signY)].toInt() and 255) >= WINTER_SNOW }) r.winterSnow = true
            if (r.winterRuns == 0) r.winter = false
            r.winterRuns = 0
            if (Calendar.month(startYear, day) == MARCH) {
                if (r.winter && r.winterSnow) reach(c, Milestone.FIRST_WINTER)
                r.winter = false
            }
        }
    }
}

/** What holds for [c] right now, of those that go by how things stand. */
private fun World.standing(c: Company): List<Milestone> {
    val out = ArrayList<Milestone>()
    val rail = trains.count { it != null && it.owner == c.id }
    if (rail >= Asked.TRAINS) out += Milestone.TEN_TRAINS
    if (rail + fleets.drop(1).sumOf { l -> l.count { it != null && it.owner == c.id } } >= Asked.VEHICLES) out += Milestone.FIFTY_VEHICLES
    val served = townsServed(c.id).size
    if (served >= Asked.TOWNS) out += Milestone.FIVE_TOWNS
    if (towns.size >= TOWNS_FOR_ALL && served == towns.size) out += Milestone.EVERY_TOWN
    if (c.founded > 0 && worth[c.id] >= c.founded * Asked.TIMES) out += Milestone.TEN_TIMES
    if (Calendar.year(startYear, day) - Calendar.year(startYear, c.record.since) >= Asked.YEARS) out += Milestone.CENTURY
    return out
}

/** The end of a year, before [c]'s books turn over: they're its last day's. */
internal fun World.milestonesYear(c: Company) {
    if (!human(c.id)) return
    if (c.thisYear.sum() > 0) reach(c, Milestone.YEAR_PROFIT, day - 1)
    if (goingCompanies() > 1 && rankOf(c.id) == 1) reach(c, Milestone.TOP_COMPANY, day - 1)
}

/**
 * For a save from before milestones were kept: marks what each company has already done, or likely has, without news.
 * Amounts carried weren't kept, so those count as done where it has carried that for some years.
 */
internal fun World.markMilestones() {
    if (day <= 0) return
    val years = Calendar.year(startYear, day) - startYear
    for (c in companies) {
        if (c.gone || !human(c.id)) continue
        val r = c.record
        fun done(m: Milestone, that: Boolean = true) { if (that) r.reached[m.ordinal] = CompanyRecord.BEFORE }
        val own = fleets.map { l -> l.filter { it != null && it.owner == c.id }.map { it!! } }
        val all = own.flatten()
        val lived = years >= OLD_YEARS && all.isNotEmpty()
        done(Milestone.FIRST_DELIVERY, c.thisYear[Books.INCOME] > 0 || c.lastYear[Books.INCOME] > 0 || lived)
        done(Milestone.FIRST_RAIL, own[0].isNotEmpty() || c.trackTiles > 0)
        done(Milestone.FIRST_SHIP, own[2].isNotEmpty() || stations.any { it != null && it.owner == c.id && it.docks.isNotEmpty() })
        done(Milestone.FIRST_AIR, own[3].isNotEmpty() || airports.any { it != null && it.owner == c.id })
        done(Milestone.FIRST_ELECTRIC, trains.any { it != null && it.owner == c.id && it.electric } || wires.indices.any { wires[it].toInt() != 0 && owner[it].toInt() == c.id })
        done(Milestone.FIRST_CONTRACT, contracts.any { it.company == c.id && it.status == Contract.DONE })
        val oldest = own[0].minOfOrNull { it.built.floorDiv(settings.dayLength) } ?: day
        done(Milestone.FIRST_WINTER, day - oldest > 365 || own[0].isNotEmpty() && years >= OLD_YEARS)
        done(Milestone.DEEP_COLD, day - oldest > 365 || own[0].isNotEmpty() && years >= OLD_YEARS)
        done(Milestone.YEAR_PROFIT, c.lastYear.sum() > 0 || lived)
        done(Milestone.DEBT_FREE, c.loan == 0L && years >= 1)
        for (m in standing(c)) done(m)
        done(Milestone.TOP_COMPANY, goingCompanies() > 1 && rankOf(c.id) == 1 && years >= 1)
        done(Milestone.ACROSS_MAP, all.any { v ->
            val at = v.orders.filter { !Order.isDepot(it) && !Order.isCond(it) }.mapNotNull { stations.getOrNull(Order.station(it)) }
            at.any { a -> at.any { b -> farApart(a, b) } }
        })
        val kinds = (0 until cargoCount).filter { k -> all.any { it.capacity(k) > 0 } }
        done(Milestone.GRAIN, years >= OLD_YEARS && Cargo.GRAIN in kinds)
        done(Milestone.PASSENGERS, years >= OLD_YEARS && Cargo.PASSENGERS in kinds)
        done(Milestone.FREIGHT, years >= OLD_YEARS && kinds.any { it > Cargo.MAIL })
        done(Milestone.CARGOES, kinds.size >= Asked.CARGOES)
        // A town past the size already had it happen, if maybe before the company came.
        val served = townsServed(c.id).map { towns[it].population }
        done(Milestone.TOWN_1000, served.any { it >= Asked.TOWN })
        done(Milestone.TOWN_3000, served.any { it >= Asked.BIG_TOWN })
    }
}

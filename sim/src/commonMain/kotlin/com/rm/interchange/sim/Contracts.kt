package com.rm.interchange.sim

/*
 * Contracts, with stockpiles and contracts on: now and then an industry or a
 * town offers one, [Contract.amount] of a cargo each month for some months, or
 * a total by a date before freeze-up. The first player's company to accept it
 * has it. Each month met pays its reward; three misses, or a total not in by
 * its date, end it with a penalty. Rivals go for them too: with one after it,
 * accepting joins a race ([Contract.RACING]) and the first to bring enough has it.
 */

/**
 * A contract for [cargo] to industry [industry], or to town [town] with [industry] -1. Each counted month asks
 * [amount] (for [BY_DATE] the whole total), over [months] counted months. [until] is a month as year * 12 + month (0 is
 * January): for [BY_DATE] the last month the total can come in, for an offer the month it lapses at the start of.
 * [reward] and [penalty] are dollars before inflation: paid each month met (for [BY_DATE] once), taken when it fails.
 */
class Contract(
    val cargo: Int,
    val industry: Int,
    val town: Int,
    val amount: Int,
    val months: Int,
    val season: Int,
    val until: Int,
    val reward: Long,
    val penalty: Long,
) {
    var status = OFFERED
    /** The company that has it, or -1. */
    var company = -1
    /** The month that lapses an offer, as [until]. */
    var offerUntil = 0
    /** Brought this month, or for [BY_DATE] since it was accepted; and last counted month's. */
    var count = 0
    var lastCount = 0
    /** Counted months met and missed. */
    var met = 0
    var misses = 0
    /** Counting from the first month after it was accepted. */
    var started = false
    /** Who's going for it, in the order they joined, and kept once it's won. Replaced whole, so the screen can read it. */
    var racers: List<Racer> = emptyList()
    /** For a race, the month it ends, as [until]. */
    var raceUntil = 0

    companion object {
        /** Every month counts. */
        const val ALL_YEAR = 0
        /** Only November to March count. */
        const val WINTER = 1
        /** A total by the end of month [until]. */
        const val BY_DATE = 2

        const val OFFERED = 0
        const val RUNNING = 1
        /** Ran its months out. */
        const val DONE = 2
        /** Ended by misses or a missed date, with the penalty paid. */
        const val FAILED = 3
        /** Offered and nobody took it. */
        const val LAPSED = 4
        /** Its industry closed, or its company went under, was bought or started again; no penalty. */
        const val CANCELLED = 5
        /** More than one company is going for it: the first to bring [raceAmount] has it. */
        const val RACING = 6
    }
}

/** A company going for a contract, and what it has brought since the race began. */
class Racer(val company: Int) {
    var count = 0
}

/** What wins the race for [k]: a month's worth, or for [Contract.BY_DATE] the total. */
internal fun raceAmount(k: Contract) = k.amount

/** Whether contracts are on in this game: they need stockpiles too. */
val World.contractsOn get() = settings.stockpiles && settings.contracts

/** The calendar month [day] is in, as year * 12 + month. */
private fun World.monthIndex(day: Int) = Calendar.year(startYear, day) * 12 + Calendar.month(startYear, day)

/** Whether [month] (0 is January) is one a [Contract.WINTER] contract counts. */
private fun winter(month: Int) = month >= 10 || month <= 2

/** [n] of cargo [c] delivered by [company] to industry [taker] if one takes it, at a station serving [town]: counted for its running contracts. */
internal fun World.contractDelivered(company: Int, c: Int, n: Int, town: Town?, taker: Industry?) {
    for (k in contracts) {
        if (k.cargo != c || k.status != Contract.RUNNING && k.status != Contract.RACING) continue
        if (if (k.industry >= 0) taker?.id != k.industry else town?.id != k.town) continue
        if (k.status == Contract.RACING) k.racers.firstOrNull { it.company == company }?.let { it.count += n }
        else if (k.company == company) k.count += n
    }
}

/**
 * The first of each calendar month: offers lapse, running contracts are settled for the month just gone, and now and
 * then a new one is offered.
 */
internal fun World.contractsMonth() {
    if (!contractsOn) return
    val ended = day - 1
    val now = monthIndex(ended)
    val month = Calendar.month(startYear, ended)
    for ((i, k) in contracts.withIndex()) when (k.status) {
        Contract.OFFERED -> if (now + 1 >= k.offerUntil) offerOver(i, k, now + 1)
        Contract.RACING -> if (now + 1 >= k.raceUntil) raceOver(i, k)
        Contract.RUNNING -> settle(i, k, now, month)
    }
    if (contracts.count { it.status == Contract.OFFERED } < MOST_OFFERS && rng.below(OFFER_ODDS) == 0) offerContract(now + 1)
}

/** Contract [k], number [i], at the end of month [now] (as [Contract.until]), [month] of the year. */
private fun World.settle(i: Int, k: Contract, now: Int, month: Int) {
    val company = companies.getOrNull(k.company)
    if (company == null || company.gone) {
        k.status = Contract.CANCELLED
        return
    }
    if (k.season == Contract.BY_DATE) {
        if (k.count >= k.amount) {
            earn(company, Books.INCOME, pay(k.reward))
            k.status = Contract.DONE
            tell(News.CONTRACT_DONE, i)
            reach(company, Milestone.FIRST_CONTRACT)
            feelKept(i, company.id)
        } else if (now >= k.until) fail(i, k, company)
        return
    }
    // Accepted part way through a month, it counts from the next.
    if (!k.started || (k.season == Contract.WINTER && !winter(month))) {
        k.started = true
        k.count = 0
        return
    }
    k.lastCount = k.count
    k.count = 0
    if (k.lastCount >= k.amount) {
        k.met++
        earn(company, Books.INCOME, pay(k.reward))
        tell(News.CONTRACT_MET, i)
    } else {
        k.misses++
        tell(News.CONTRACT_MISSED, i)
    }
    if (k.misses >= MOST_MISSES) fail(i, k, company)
    else if (k.met + k.misses >= k.months) {
        k.status = Contract.DONE
        tell(News.CONTRACT_DONE, i)
        reach(company, Milestone.FIRST_CONTRACT)
        feelKept(i, company.id)
    }
}

private fun World.fail(i: Int, k: Contract, company: Company) {
    k.status = Contract.FAILED
    spend(company, Books.INCOME, pay(k.penalty))
    tell(News.CONTRACT_FAILED, i)
}

/** Industry [ind] has closed: its offers and running contracts end, without a penalty. */
internal fun World.cancelContractsFor(ind: Industry) {
    for (k in contracts) if (k.industry == ind.id && (k.status == Contract.OFFERED || k.status == Contract.RUNNING || k.status == Contract.RACING)) k.status = Contract.CANCELLED
}

/** Company [id] has gone under, been bought or starts again: its running contracts end, without a penalty, and it's out of its races. */
internal fun World.cancelContractsOf(id: Int) {
    for (k in contracts) {
        if (k.status == Contract.RUNNING && k.company == id) k.status = Contract.CANCELLED
        if ((k.status == Contract.OFFERED || k.status == Contract.RACING) && k.racers.any { it.company == id }) k.racers = k.racers.filter { it.company != id }
    }
}

/** [company] accepts contract [index], if it's still open and its company is a player's: it has it, or joins the race for it. */
internal fun World.acceptContract(company: Company, index: Int) {
    if (!contractsOn || !human(company.id)) return
    val k = contracts.getOrNull(index) ?: return
    if (k.status != Contract.OFFERED && k.status != Contract.RACING || k.racers.any { it.company == company.id }) return
    if (k.status == Contract.OFFERED && k.racers.isEmpty()) return take(k, company.id, 0)
    k.racers += Racer(company.id)
    if (k.status == Contract.OFFERED) startRace(k, monthIndex(day))
}

/** Contract [k] is [company]'s from now on, with [count] of it brought. */
private fun take(k: Contract, company: Int, count: Int) {
    k.status = Contract.RUNNING
    k.company = company
    k.count = count
}

/** Everyone after [k] counts from now, in month [now]. */
private fun startRace(k: Contract, now: Int) {
    k.status = Contract.RACING
    k.raceUntil = if (k.season == Contract.BY_DATE) k.until + 1 else now + RACE_MONTHS
}

/**
 * The offer of [k], number [i], runs out at the start of month [now] with no player taking it. Rivals only go on with one
 * they already carry enough for: one alone has it, more race for it.
 */
private fun World.offerOver(i: Int, k: Contract, now: Int) {
    val able = k.racers.filter { a -> rivals.firstOrNull { it.company == a.company }?.let { couldKeep(it, k) } == true }
    if (able.isEmpty()) { k.status = Contract.LAPSED; return }
    k.racers = able
    if (able.size > 1) return startRace(k, now)
    val one = able[0]
    take(k, one.company, 0)
    tell(News.RACE_WON, i)
}

/** Each day: a race someone has brought enough for is won, and one with nobody else left in it is theirs. */
internal fun World.racesDay() {
    for ((i, k) in contracts.withIndex()) {
        if (k.status != Contract.RACING) continue
        val best = k.racers.maxByOrNull { it.count }
        when {
            best == null -> k.status = Contract.LAPSED
            best.count >= raceAmount(k) -> win(i, k, best)
            k.racers.size == 1 -> {
                take(k, best.company, if (k.season == Contract.BY_DATE) best.count else 0)
                tell(News.RACE_WON, i)
            }
        }
    }
}

/** The race for [k], number [i], has run its time: whoever brought the most has it, if that's half of what wins it. A total by a date is nobody's. */
private fun World.raceOver(i: Int, k: Contract) {
    val best = k.racers.maxByOrNull { it.count }
    if (best != null && best.count * 2 >= k.amount && k.season != Contract.BY_DATE) return win(i, k, best)
    k.status = Contract.LAPSED
    if (k.racers.any { human(it.company) }) tell(News.RACE_NOBODY, i)
}

private fun World.win(i: Int, k: Contract, by: Racer) {
    val company = companies[by.company]
    take(k, by.company, 0)
    tell(News.RACE_WON, i)
    feelRaceLost(i, by.company, k.racers.filter { it !== by })
    if (k.season != Contract.BY_DATE) return
    // The total's in, so it's done and paid.
    k.count = by.count
    k.status = Contract.DONE
    earn(company, Books.INCOME, pay(k.reward))
    reach(company, Milestone.FIRST_CONTRACT)
}

/** [r]'s routes that bring [k]'s cargo where it's wanted. */
private fun World.routesFor(r: Rival, k: Contract): List<RivalRoute> = r.routes.filter { route ->
    route.freight && route.cargo == k.cargo &&
        if (k.industry >= 0) route.townB == k.industry else stations.getOrNull(route.b)?.let { stationTown(it)?.id == k.town } == true
}

/** Whether [r]'s routes for [k] get as much a month as it wants, at half of what their industries make. */
private fun World.couldKeep(r: Rival, k: Contract): Boolean {
    val from = routesFor(r, k).map { it.townA }.distinct()
    return from.isNotEmpty() && from.sumOf { onBoard(industries[it], k.cargo) } >= perMonth(k)
}

/** What gets on board a month of work of what [ind] makes of [cargo]: about half. */
private fun World.onBoard(ind: Industry, cargo: Int): Int = roster.industries[ind.kind].produces[cargo] * ind.level / 16 / 2 * settings.dayLength

/** What [k] wants a month. */
private fun perMonth(k: Contract): Int = if (k.season == Contract.BY_DATE) k.amount / k.months.coerceAtLeast(1) else k.amount

/** Whether [route] of company [company] brings cargo for a contract it has or is racing for. */
internal fun World.underContract(company: Int, route: RivalRoute): Boolean = route.freight && contracts.any { k ->
    k.cargo == route.cargo && (k.status == Contract.RUNNING && k.company == company || k.status == Contract.RACING && k.racers.any { it.company == company }) &&
        if (k.industry >= 0) route.townB == k.industry else stations.getOrNull(route.b)?.let { stationTown(it)?.id == k.town } == true
}

/** The industry [r] is after a contract for with cargo [cargo], or -1. */
internal fun World.aimedAt(r: Rival, cargo: Int): Int = contracts.firstOrNull { k ->
    k.cargo == cargo && k.industry >= 0 && (k.status == Contract.OFFERED || k.status == Contract.RACING) && k.racers.any { it.company == r.company }
}?.industry ?: -1

/**
 * The rivals that go for the new contract [k]: up to [MOST_RIVALS_IN] of those that could carry it, half the time, one
 * already bringing the cargo there before one that would have to build for it. One with a grudge against a company
 * that serves the place always goes for it; one that respects such a company never does.
 */
private fun World.rivalsAfter(k: Contract) {
    class Entry(val r: Rival, val rank: Int)
    val entries = ArrayList<Entry>()
    if (catchmentDirty) workOutCatchment()
    // Who already serves the place it's for, a bit a company.
    var there = 0
    for (s in stations) {
        if (s == null || s.waypoint || s.owner !in 0 until MAX_COMPANIES) continue
        if (if (k.industry >= 0) stationIndustries[s.id]?.contains(k.industry) == true else stationTown(s)?.id == k.town) there = there or (1 shl s.owner)
    }
    for (r in rivals) {
        val c = companies.getOrNull(r.company)?.takeIf { !it.gone } ?: continue
        // One at a time is enough for it.
        if (contracts.any { o -> o !== k && (o.status == Contract.RUNNING && o.company == c.id || (o.status == Contract.OFFERED || o.status == Contract.RACING) && o.racers.any { it.company == c.id }) }) continue
        val carries = routesFor(r, k).isNotEmpty()
        if (!carries && (level() == RivalLevel.EASY || !couldCarry(r, c, k))) continue
        var lean = 0
        for (o in companies) if (o.id < MAX_COMPANIES && !o.gone && there and (1 shl o.id) != 0) {
            if (r.feelings.feel[o.id] <= GRUDGE) { lean = 1; break }
            if (r.feelings.feel[o.id] >= RESPECT) lean = -1
        }
        if (lean < 0 || lean == 0 && rng.below(2) != 0) continue
        entries += Entry(r, (if (lean > 0) 2 else 0) + if (carries) 1 else 0)
    }
    // A stable sort, so those as keen stay in the rivals' order.
    k.racers = entries.sortedByDescending { it.rank }.take(MOST_RIVALS_IN).map { Racer(it.r.company) }
}

/**
 * Whether [r] could open a route for [k]: room for another, not in trouble, and industries in truck or railway range that
 * it can get at making a tenth of what's wanted between them.
 */
private fun World.couldCarry(r: Rival, c: Company, k: Contract): Boolean {
    if (k.industry < 0 || r.style == RivalStyle.AIRLINE || r.style == RivalStyle.SHIPPING || inTrouble(c)) return false
    if (r.routes.count { !it.feeder } >= maxRoutes(c)) return false
    val home = towns.getOrNull(r.home) ?: return false
    val far = homeReach(c)
    val (ox, oy) = middle(industries[k.industry])
    var made = 0
    for (ind in industries) {
        if (ind.closed || ind.closing > 0 || ind.id == k.industry) continue
        val some = onBoard(ind, k.cargo)
        if (some == 0) continue
        val (cx, cy) = middle(ind)
        if (chebyshev(cx, cy, ox, oy) in MIN_APART..RAIL_MAX && reach(r, home, cx, cy) <= far && !servedByOthers(ind, k.cargo, c.id)) made += some
    }
    return made >= perMonth(k) / 10
}

/**
 * A new offer from month [next]: two times in three an industry that takes a cargo made on the map, else a town of
 * [OFFER_TOWN] people or more for its food, goods or fuel, or coal or fuel through the winter. None if what comes up
 * is already on offer or running.
 */
private fun World.offerContract(next: Int) {
    var made = 0
    for (ind in industries) if (!ind.closed) made = made or roster.industries[ind.kind].outputs
    if (made == 0) return
    val year = Calendar.year(startYear, day)
    var cargo: Int
    var industry = -1
    var town = -1
    var season = Contract.ALL_YEAR
    val x: Int
    val y: Int
    if (rng.below(3) != 0) {
        val takers = industries.filter { !it.closed && it.closing == 0 && roster.industries[it.kind].accepts and made != 0 }
        if (takers.isEmpty()) return
        val ind = takers[rng.below(takers.size)]
        val kind = roster.industries[ind.kind]
        val cargoes = (0 until cargoCount).filter { kind.takes(it) && made and (1 shl it) != 0 }
        cargo = cargoes[rng.below(cargoes.size)]
        industry = ind.id
        // One by water that freezes wants it in before freeze-up.
        if (kind.weather and IndustryKind.ICE != 0) season = Contract.BY_DATE
        val (mx, my) = middle(ind)
        x = mx
        y = my
    } else {
        val big = towns.filter { it.population >= OFFER_TOWN }
        if (big.isEmpty()) return
        val t = big[rng.below(big.size)]
        val cargoes = listOf(Cargo.FOOD, Cargo.GOODS, Cargo.FUEL, Cargo.COAL).filter { it < cargoCount && made and (1 shl it) != 0 && townWants(it) }
        if (cargoes.isEmpty()) return
        cargo = cargoes[rng.below(cargoes.size)]
        town = t.id
        if (cargo == Cargo.COAL || cargo == Cargo.FUEL) season = Contract.WINTER
        x = t.x
        y = t.y
    }
    if (contracts.any { (it.status == Contract.OFFERED || it.status == Contract.RUNNING || it.status == Contract.RACING) && it.cargo == cargo && it.industry == industry && it.town == town }) return
    // How far it comes: from the nearest industry that makes it.
    var far = Int.MAX_VALUE
    for (ind in industries) {
        if (ind.closed || ind.id == industry || roster.industries[ind.kind].outputs and (1 shl cargo) == 0) continue
        val (mx, my) = middle(ind)
        far = minOf(far, kotlin.math.abs(mx - x) + kotlin.math.abs(my - y))
    }
    if (far == Int.MAX_VALUE) return
    far = far.coerceAtLeast(OFFER_NEAREST)
    var amount = roundTo(offerAmount(year) * (2 + rng.below(3)) / 3, 10) * settings.dayLength
    if (town >= 0) amount /= 2
    var months = if (season == Contract.WINTER) 3 + rng.below(3) else 3 + rng.below(10)
    var until = 0
    if (season == Contract.BY_DATE) {
        // The end of November this year, or next year's if that's less than three months off.
        until = next / 12 * 12 + 10
        if (until - next < 2) until += 12
        months = until - next + 1
    }
    // Half what carrying a month's amount that far pays at full fare; the penalty is two months of that.
    val monthly = amount.toLong() * far * roster.cargo.rate[cargo] / 200
    val total = if (season == Contract.BY_DATE) amount * months else amount
    val k = Contract(cargo, industry, town, total, months, season, until, if (season == Contract.BY_DATE) monthly * months else monthly, monthly * 2)
    k.offerUntil = next + OFFER_MONTHS
    contracts += k
    if (rivals.isNotEmpty()) rivalsAfter(k)
    tell(News.CONTRACT_OFFERED, contracts.size - 1)
}

private fun roundTo(v: Int, step: Int) = maxOf(step, (v + step / 2) / step * step)

/** A contract's monthly amount by the year, before day length: about what a first freight line of the day carries. */
private fun offerAmount(year: Int): Int = when {
    year < 1860 -> 60
    year < 1900 -> 100
    year < 1950 -> 200
    year < 2000 -> 300
    else -> 400
}

/** Most offers standing at once, one in this many months a new one comes, and the calendar months an offer stands. */
private const val MOST_OFFERS = 3
private const val OFFER_ODDS = 2
private const val OFFER_MONTHS = 2

/** The calendar months a race lasts at most, and the most rivals that go for one contract. */
private const val RACE_MONTHS = 12
private const val MOST_RIVALS_IN = 2

/** Missed months that end a contract. */
const val MOST_MISSES = 3

/** The fewest people a town offering a contract has, and the shortest distance a reward is worked out on, in tiles. */
private const val OFFER_TOWN = 1000
private const val OFFER_NEAREST = 20

/** A contract as the player sees it: the reward and penalty after inflation, [count] this month's or the total so far. */
class ContractView(
    val id: Int,
    val cargo: Int,
    val industry: Int,
    val town: Int,
    val amount: Int,
    val months: Int,
    val season: Int,
    /** For [Contract.BY_DATE], the year and month (0 is January) it has to be in by. */
    val untilYear: Int,
    val untilMonth: Int,
    val reward: Long,
    val penalty: Long,
    val status: Int,
    val company: Int,
    val count: Int,
    val lastCount: Int,
    val met: Int,
    val misses: Int,
    /** For an offer, the year and month it lapses at the start of. */
    val offerYear: Int,
    val offerMonth: Int,
    /** Who's going for it and what each has brought, what wins, and the year and month a race ends at the start of. */
    val racers: List<RacerView>,
    val raceAmount: Int,
    val raceYear: Int,
    val raceMonth: Int,
)

class RacerView(val company: Int, val count: Int)

/** Contract [i] as a view, whatever its status, or null if there's none. */
fun World.contractView(i: Int): ContractView? {
    val k = contracts.getOrNull(i) ?: return null
    return ContractView(
        i, k.cargo, k.industry, k.town, k.amount, k.months, k.season, k.until / 12, k.until % 12, pay(k.reward), pay(k.penalty),
        k.status, k.company, k.count, k.lastCount, k.met, k.misses, k.offerUntil / 12, k.offerUntil % 12,
        k.racers.map { RacerView(it.company, it.count) }, raceAmount(k), k.raceUntil / 12, k.raceUntil % 12,
    )
}

/** Contracts on offer, those being raced for and [company]'s running ones, in that order, each by its place in [World.contracts]. */
fun World.contractViews(company: Int): List<ContractView> {
    if (contracts.isEmpty()) return emptyList()
    val out = ArrayList<ContractView>()
    for (status in listOf(Contract.OFFERED, Contract.RACING, Contract.RUNNING)) for ((i, k) in contracts.withIndex()) {
        if (k.status != status || (status == Contract.RUNNING && k.company != company)) continue
        out += contractView(i)!!
    }
    return out
}

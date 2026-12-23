package com.rm.interchange.sim

/** A company's figures for one year: what it was worth at the end, its profit, and the people and freight it delivered. */
class YearRow(val year: Int, val value: Long, val profit: Long, val people: Long, val freight: Long)

/** A vehicle's part in a [DecadeRow], as it was called then, as it may be gone since. */
class VehicleResult(val ref: Int, val name: String, val number: Int, val model: Int, val profit: Long)

/** How a company did in the years from [from] up to [year], the first of the next decade. */
class DecadeRow(
    val from: Int,
    val year: Int,
    /** Its place by worth and out of how many companies. */
    val rank: Int,
    val of: Int,
    val value: Long,
    val profit: Long,
    val best: VehicleResult?,
    val worst: VehicleResult?,
    /** The town that grew or shrank most, -1 for none, and its people before and after. */
    val town: Int,
    val townFrom: Int,
    val townTo: Int,
    /** Delivered, by cargo. */
    val cargo: LongArray,
)

/** What a company has done over the whole game. Starts again when another company takes its place. */
class CompanyRecord {
    /** The day it began, 0 for one from a save before these were kept. */
    var since = 0
    val delivered = LongArray(Cargo.MAX)
    /** [delivered] at the last decade's end. */
    val deliveredBefore = LongArray(Cargo.MAX)
    var people = 0L
    var freight = 0L
    val years = ArrayList<YearRow>()
    val decades = ArrayList<DecadeRow>()
    /** By [Milestone], the day it was reached, or one of the two below. */
    val reached = IntArray(Milestone.entries.size) { NOT }
    var borrowed = false
    /** Whether its trains have kept going all this winter, what they've delivered this month of it, and whether there's been snow. */
    var winter = false
    var winterRuns = 0
    var winterSnow = false

    fun clear(day: Int) {
        since = day
        delivered.fill(0); deliveredBefore.fill(0)
        people = 0; freight = 0
        years.clear(); decades.clear()
        reached.fill(NOT)
        borrowed = false; winter = false; winterRuns = 0; winterSnow = false
    }

    companion object {
        const val NOT = -1
        /** Done before milestones were kept. */
        const val BEFORE = -2
    }
}

/** [company]'s place by worth among those still going, from 1, and how many those are. */
fun World.rankOf(company: Int): Int = 1 + companies.count { !it.gone && it.id != company && (worth[it.id] > worth[company] || worth[it.id] == worth[company] && it.id < company) }
fun World.goingCompanies(): Int = companies.count { !it.gone }

/** [n] of cargo [c] that [t] brought from [from] to [s], paid for. */
internal fun World.carried(t: Carrier, company: Company, c: Int, n: Int, from: Station, s: Station) {
    val r = company.record
    r.delivered[c] += n.toLong()
    if (c == Cargo.PASSENGERS) r.people += n else r.freight += n
    if (!t.log.delivered) {
        t.log.delivered = true
        logEvent(t, VehicleEvent.FIRST_DELIVERY, c)
    }
    milestonesFor(t, company, from, s)
}

/** The first of a year, before the books turn over: the year just ended is put in each company's and vehicle's record. */
internal fun World.recordsYear() {
    val year = Calendar.year(startYear, day) - 1
    vehicleLogsYear(year)
    for (c in companies) {
        if (c.gone) continue
        val r = c.record
        r.years += YearRow(year, worth[c.id], c.thisYear.sum(), r.people, r.freight)
        r.people = 0
        r.freight = 0
        milestonesYear(c)
    }
}

/** The first of a decade, last of all that happens then: each player's company gets its [DecadeRow], and news of it. */
internal fun World.decadeTurn() {
    val year = Calendar.year(startYear, day)
    if (year % 10 != 0) return
    var town: Town? = null
    for (t in towns) if (t.decadeStart >= 0 && kotlin.math.abs(t.population - t.decadeStart) > (town?.let { kotlin.math.abs(it.population - it.decadeStart) } ?: 0)) town = t
    for (c in companies) {
        if (c.gone || !human(c.id)) continue
        val r = c.record
        val from = maxOf(year - 10, Calendar.year(startYear, r.since))
        var best: Pair<Carrier, Long>? = null
        var worst: Pair<Carrier, Long>? = null
        for (list in fleets) for (v in list) {
            if (v == null || v.owner != c.id) continue
            val (made, years) = v.log.since(from)
            if (years == 0) continue
            if (best == null || made > best.second) best = v to made
            if (worst == null || made < worst.second) worst = v to made
        }
        if (worst?.first === best?.first) worst = null
        fun result(p: Pair<Carrier, Long>?) = p?.let { (v, made) -> VehicleResult(vehicleRef(v), v.name, v.number, modelOf(v), made) }
        r.decades += DecadeRow(
            from, year, rankOf(c.id), goingCompanies(), worth[c.id], r.years.filter { it.year >= from }.sumOf { it.profit },
            result(best), result(worst), town?.id ?: -1, town?.decadeStart ?: 0, town?.population ?: 0,
            LongArray(cargoCount) { r.delivered[it] - r.deliveredBefore[it] },
        )
        r.delivered.copyInto(r.deliveredBefore)
    }
    for (t in towns) t.decadeStart = t.population
    tell(News.DECADE, year)
}

/** The model of [v], a train's lead engine, as its place in the roster. */
fun modelOf(v: Carrier): Int = when (v) { is Train -> v.engine; is RoadVehicle -> v.model; is Ship -> v.model; is Aircraft -> v.model; else -> -1 }

/** Mixed into the checksum: only what's come of playing since these were kept, so older games keep theirs. */
internal fun World.recordsChecksum(mix: (Long) -> Unit) {
    for (c in companies) {
        val r = c.record
        for (i in r.delivered.indices) if (r.delivered[i] != 0L) { mix(1000L + i); mix(r.delivered[i]) }
        for (i in r.deliveredBefore.indices) if (r.deliveredBefore[i] != 0L) { mix(1700L + i); mix(r.deliveredBefore[i]) }
        if (r.since != 0) { mix(1800L + c.id); mix(r.since.toLong()) }
        if (r.people != 0L || r.freight != 0L) { mix(1900L + c.id); mix(r.people); mix(r.freight) }
        for (y in r.years) { mix(y.year.toLong()); mix(y.value); mix(y.profit); mix(y.people); mix(y.freight) }
        for ((i, d) in r.reached.withIndex()) if (d >= 0) { mix(1100L + i); mix(d.toLong()) }
        for (d in r.decades) {
            mix(d.from.toLong()); mix(d.year.toLong()); mix(d.rank.toLong()); mix(d.of.toLong()); mix(d.value); mix(d.profit)
            for (v in listOf(d.best, d.worst)) if (v == null) mix(0L) else { mix(v.ref.toLong()); mix(v.model.toLong()); mix(v.number.toLong()); mix(v.profit); for (ch in v.name) mix(ch.code.toLong()) }
            mix(d.town.toLong()); mix(d.townFrom.toLong()); mix(d.townTo.toLong()); for (n in d.cargo) mix(n)
        }
        if (r.borrowed) mix(2000L + c.id)
        if (r.winter || r.winterSnow || r.winterRuns != 0) { mix(1200L + c.id); mix(if (r.winter) 1L else 0L); mix(r.winterRuns.toLong()); mix(if (r.winterSnow) 1L else 0L) }
    }
    for (list in fleets) for (v in list) if (v != null) {
        val log = v.log
        if (log.years.isNotEmpty() || log.before != 0L) { mix(2100L + v.id); mix(log.lastYear.toLong()); mix(log.before); mix(log.best); mix(log.broken.toLong()); for (y in log.years) mix(y) }
        if (log.delivered) mix(2200L + v.id)
        for (e in v.log.events) if (e.kind != VehicleEvent.AS_NEW) { mix(1300L + e.kind); mix(e.day.toLong()); mix(e.value.toLong()) }
        if (v.name.isNotEmpty()) { mix(1400L + v.id); for (ch in v.name) mix(ch.code.toLong()) }
    }
    for (t in towns) { if (t.monthStart >= 0) mix(2300L + t.monthStart); if (t.decadeStart >= 0) mix(2400L + t.decadeStart) }
    for (t in towns) if (t.renamed) { mix(1500L + t.id); for (ch in t.name) mix(ch.code.toLong()) }
    for (s in stations) if (s != null && s.renamed) { mix(1600L + s.id); for (ch in s.name) mix(ch.code.toLong()) }
}

/** The records at the end of a save. A scenario's companies start with none. */
internal fun writeRecords(w: ByteWriter, world: World, fresh: Boolean) = with(world) {
    for (c in companies) {
        val r = if (fresh) CompanyRecord() else c.record
        w.int(r.since)
        fun longs(a: LongArray) { val n = a.indexOfLast { it != 0L } + 1; w.uvar(n.toLong()); for (i in 0 until n) w.long(a[i]) }
        longs(r.delivered); longs(r.deliveredBefore)
        w.long(r.people); w.long(r.freight)
        w.uvar(r.years.size.toLong())
        for (y in r.years) { w.int(y.year); w.long(y.value); w.long(y.profit); w.long(y.people); w.long(y.freight) }
        w.uvar(r.decades.size.toLong())
        for (d in r.decades) {
            w.int(d.from); w.int(d.year); w.int(d.rank); w.int(d.of); w.long(d.value); w.long(d.profit)
            for (v in listOf(d.best, d.worst)) {
                w.bool(v != null)
                if (v != null) { w.int(v.ref); w.string(v.name); w.int(v.number); w.int(v.model); w.long(v.profit) }
            }
            w.int(d.town); w.int(d.townFrom); w.int(d.townTo); longs(d.cargo)
        }
        w.ints(r.reached)
        w.bool(r.borrowed); w.bool(r.winter); w.int(r.winterRuns); w.bool(r.winterSnow)
    }
    for (t in towns) { w.bool(t.renamed); w.int(if (fresh) -1 else t.monthStart); w.int(if (fresh) -1 else t.decadeStart) }
    for (s in stations) if (s != null) w.bool(s.renamed)
    for (list in fleets) for (v in list) if (v != null) {
        val log = v.log
        w.uvar(log.years.size.toLong())
        for (y in log.years) w.long(y)
        w.int(log.lastYear); w.long(log.before); w.long(log.best); w.bool(log.delivered); w.int(log.broken)
        w.uvar(log.events.size.toLong())
        for (e in log.events) { w.byte(e.kind); w.int(e.day); w.int(e.value) }
    }
}

/** Reads what [writeRecords] wrote; [model] gives a saved vehicle's place in this roster. */
internal fun readRecords(r: ByteReader, world: World, model: (Int) -> Int) = with(world) {
    fun count(most: Int, what: String): Int { val n = r.uvar(); if (n !in 0..most.toLong()) throw BadData("too many $what"); return n.toInt() }
    for (c in companies) {
        val rec = c.record
        rec.since = r.int()
        fun longs(a: LongArray) { val n = count(a.size, "kinds of cargo"); for (i in 0 until n) a[i] = r.long() }
        longs(rec.delivered); longs(rec.deliveredBefore)
        rec.people = r.long(); rec.freight = r.long()
        repeat(count(YEARS_MOST, "years")) { rec.years += YearRow(r.int(), r.long(), r.long(), r.long(), r.long()) }
        repeat(count(YEARS_MOST, "decades")) {
            val from = r.int(); val year = r.int(); val rank = r.int(); val of = r.int(); val value = r.long(); val profit = r.long()
            fun result() = if (!r.bool()) null else VehicleResult(r.int(), capName(r.string(), PLACE_NAME_MOST), r.int(), model(r.int()), r.long())
            val best = result(); val worst = result()
            val town = r.int(); val townFrom = r.int(); val townTo = r.int()
            val cargo = LongArray(Cargo.MAX).also(::longs)
            rec.decades += DecadeRow(from, year, rank, of, value, profit, best, worst, if (town in towns.indices) town else -1, townFrom, townTo, cargo.copyOf(cargoCount))
        }
        r.ints().let { it.copyInto(rec.reached, endIndex = minOf(it.size, rec.reached.size)) }
        rec.borrowed = r.bool(); rec.winter = r.bool(); rec.winterRuns = r.int(); rec.winterSnow = r.bool()
    }
    for (t in towns) { t.renamed = r.bool(); t.monthStart = r.int(); t.decadeStart = r.int() }
    for (s in stations) if (s != null) s.renamed = r.bool()
    for (list in fleets) for (v in list) if (v != null) {
        val log = v.log
        repeat(count(LOG_YEARS, "years of profit")) { log.years += r.long() }
        log.lastYear = r.int(); log.before = r.long(); log.best = r.long(); log.delivered = r.bool(); log.broken = r.int()
        repeat(count(LOG_EVENTS + VehicleEvent.COUNT, "events")) {
            val kind = r.byte(); val day = r.int(); val value = r.int()
            if (kind in 0 until VehicleEvent.COUNT) log.events += VehicleEvent(kind, day, if (kind == VehicleEvent.UPGRADED) model(value) else value)
        }
    }
}

/** More years than a save can really have, so a damaged one is refused before it fills memory. */
private const val YEARS_MOST = 10_000

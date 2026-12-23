package com.rm.interchange.sim

/** Years of profit a vehicle keeps, and how many crashes, renewals and upgrades. */
const val LOG_YEARS = 40
const val LOG_EVENTS = 8

/** Something that happened to a vehicle on calendar day [day]. */
class VehicleEvent(val kind: Int, val day: Int, val value: Int = 0) {
    companion object {
        const val BOUGHT = 0
        /** For one from before these were kept: bought or last renewed, whichever was later. */
        const val AS_NEW = 1
        /** [value] is the cargo. */
        const val FIRST_DELIVERY = 2
        /** Its best year's profit is in [VehicleLog.best]. */
        const val BEST_YEAR = 3
        /** The year it broke down most, [value] times. */
        const val WORST_YEAR = 4
        const val CRASH = 5
        const val RENEWED = 6
        /** [value] is the model it became. */
        const val UPGRADED = 7
        const val COUNT = 8
        /** Those there's one of, the rest are the newest [LOG_EVENTS]. */
        fun single(kind: Int) = kind < CRASH
    }
}

/** What a vehicle has done: its profit by year and a few events. Stays with it through renewals and upgrades. */
class VehicleLog {
    /** Profit for each year it's had, oldest first, the last [LOG_YEARS] of them up to [lastYear]. */
    val years = ArrayList<Long>()
    var lastYear = 0
    /** What the years before those came to. */
    var before = 0L
    /** By day. */
    val events = ArrayList<VehicleEvent>()
    var best = 0L
    /** Whether it's been paid for a delivery. */
    var delivered = false
    /** Its breakdowns at the end of last year. */
    var broken = 0

    val total get() = before + years.sum()

    fun add(kind: Int, day: Int, value: Int = 0) {
        if (VehicleEvent.single(kind)) events.removeAll { it.kind == kind }
        else if (events.count { !VehicleEvent.single(it.kind) } >= LOG_EVENTS) events.removeAt(events.indexOfFirst { !VehicleEvent.single(it.kind) })
        events += VehicleEvent(kind, day, value)
    }

    fun endYear(year: Int, profit: Long) {
        years += profit
        lastYear = year
        if (years.size > LOG_YEARS) before += years.removeAt(0)
    }

    /** What it made from [year] on, and how many years of that it's had. */
    fun since(year: Int): Pair<Long, Int> {
        val n = (lastYear - year + 1).coerceIn(0, years.size)
        return years.takeLast(n).sum() to n
    }
}

/** Fewest breakdowns in a year worth keeping. */
private const val BREAKDOWNS_TOLD = 2

internal fun World.logEvent(v: Carrier, kind: Int, value: Int = 0) = v.log.add(kind, day, value)

/** At the end of [year], before the vehicles' profits start again. */
internal fun World.vehicleLogsYear(year: Int) {
    val lastDay = day - 1
    for (list in fleets) for (v in list) {
        if (v == null) continue
        val log = v.log
        log.endYear(year, v.profitThisYear)
        // One year alone isn't a best one.
        if (log.years.size > 1 || log.before != 0L) {
            val best = if (log.events.none { it.kind == VehicleEvent.BEST_YEAR }) log.years.dropLast(1).maxOrNull() ?: 0L else log.best
            if (v.profitThisYear > maxOf(best, 0L)) {
                log.best = v.profitThisYear
                log.add(VehicleEvent.BEST_YEAR, lastDay)
            }
        }
        val broke = if (v.breakdowns < log.broken) v.breakdowns else v.breakdowns - log.broken
        log.broken = v.breakdowns
        val most = log.events.firstOrNull { it.kind == VehicleEvent.WORST_YEAR }?.value ?: (BREAKDOWNS_TOLD - 1)
        if (broke > most) log.add(VehicleEvent.WORST_YEAR, lastDay, broke)
    }
}

/** The start of a log for a vehicle from a save before they were kept. */
internal fun World.startLog(v: Carrier) {
    val log = v.log
    val built = v.built.floorDiv(settings.dayLength)
    log.events.clear()
    log.add(VehicleEvent.AS_NEW, built)
    log.broken = v.breakdowns
    val year = Calendar.year(startYear, day)
    if (Calendar.year(startYear, built) < year) log.endYear(year - 1, v.profitLastYear)
    log.delivered = day - built > SETTLED_DAYS
}

/** A vehicle this old has surely delivered something. */
private const val SETTLED_DAYS = 60

/** Every kind of vehicle. */
internal val World.fleets: List<List<Carrier?>> get() = listOf(trains, roadVehicles, ships, aircraft)

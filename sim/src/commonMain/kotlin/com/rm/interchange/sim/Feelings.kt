package com.rm.interchange.sim

/*
 * Who owns each computer company, and how each feels about the others: a number from -[FEEL_MOST] to [FEEL_MOST] for
 * every company, moved by what happens between them and going back toward nothing with time. It tilts what a rival
 * goes after next, a little. All in whole numbers and worked out in order, on the sim's thread.
 */

/** Why a rival feels as it does. The first few are against a company, the rest for it. */
object Why {
    const val NONE = 0
    /** It won a contract the rival was after; about its place in [World.contracts]. */
    const val CONTRACT = 1
    /** It serves a town the rival does; about the town. */
    const val TOWN = 2
    /** It takes cargo from an industry the rival does; about the industry. */
    const val INDUSTRY = 3
    /** Its road vehicles run on the rival's roads. */
    const val ROADS = 4
    /** Their vehicles crashed; about the nearest town, or -1. */
    const val CRASH = 5
    /** It bought out another company; about that company. */
    const val BOUGHT = 6
    /** The rival's vehicles run on its roads. */
    const val LENT = 7
    /** It pays to run trains on the rival's track. */
    const val TRACK = 8
    /** It saw a contract through; about its place in [World.contracts]. */
    const val KEPT = 9
    const val COUNT = 10
}

/** How one rival feels about each company, by the company's id. */
class Feelings {
    val feel = IntArray(MAX_COMPANIES)
    /** The [Why] that weighs most, what it's about or -1, and how much it still weighs. */
    val why = IntArray(MAX_COMPANIES)
    val about = IntArray(MAX_COMPANIES) { -1 }
    internal val weight = IntArray(MAX_COMPANIES)
    /** Grudges the news has told of, a bit a company, till they cool. */
    internal var told = 0

    internal val any get() = told != 0 || feel.any { it != 0 }

    internal fun forget(company: Int) {
        feel[company] = 0
        why[company] = Why.NONE
        about[company] = -1
        weight[company] = 0
        told = told and (1 shl company).inv()
    }

    /** Moves the feeling toward [company] by [by]; the reason is [reason] if it weighs at least as much as the one there. */
    internal fun move(company: Int, by: Int, reason: Int, about: Int) {
        val was = feel[company]
        val now = (was + by).coerceIn(-FEEL_MOST, FEEL_MOST)
        feel[company] = now
        if (now == 0) return
        // Past nothing to the other side, the old reason no longer fits.
        if (was != 0 && (was < 0) != (now < 0)) weight[company] = 0
        val size = kotlin.math.abs(by)
        if ((now < 0) == (by < 0) && size >= weight[company]) {
            why[company] = reason
            this.about[company] = about
            weight[company] = size
        }
    }
}

const val FEEL_MOST = 100
/** At this or under, a grudge; at [RESPECT] or over, respect. */
const val GRUDGE = -50
const val RESPECT = 50
/** From this far either way a feeling shows as cool or friendly. A grudge told of is over once it's back to -[SHOWS]. */
const val SHOWS = 15

/** A feeling as one of five: 0 a grudge, 1 cool, 2 neutral, 3 friendly, 4 respect. */
fun feelLevel(feel: Int): Int = when {
    feel <= GRUDGE -> 0
    feel <= -SHOWS -> 1
    feel < SHOWS -> 2
    feel < RESPECT -> 3
    else -> 4
}

private const val LOST_CONTRACT = -30
private const val CRASHED = -25
private const val BOUGHT_OUT = -15
private const val KEPT_CONTRACT = 10
/** What goes on moves a feeling this much a month of work, no further than its floor or top. */
private const val COMPETES = -4
private const val COMPETES_BASE = -15
private const val COMPETES_EACH = -10
private const val COMPETES_FLOOR = -60
private const val ON_ROADS = -3
private const val ON_ROADS_FLOOR = -30
private const val LENT_ROADS = 3
private const val LENT_ROADS_TOP = 40
private const val PAYS_TRACK = 3
private const val PAYS_TRACK_TOP = 30

/** Work days since a station was last called at for it to still count as served. */
private const val SERVED_DAYS = 120L

/** Work days between news of grudges and moves, for all rivals together. */
internal const val RIVAL_NEWS_DAYS = 60

/** Something happened between [r] and [company] that moves how it feels. */
private fun World.stir(r: Rival, company: Int, by: Int, reason: Int, about: Int) {
    if (company == r.company || company !in 0 until minOf(companies.size, MAX_COMPANIES) || companies[company].gone) return
    r.feelings.move(company, by, reason, about)
}

/** Company [winner] won contract [i] over [losers]. */
internal fun World.feelRaceLost(i: Int, winner: Int, losers: List<Racer>) {
    for (r in rivals) if (losers.any { it.company == r.company }) stir(r, winner, LOST_CONTRACT, Why.CONTRACT, i)
}

/** [company] saw contract [i] through. */
internal fun World.feelKept(i: Int, company: Int) {
    for (r in rivals) stir(r, company, KEPT_CONTRACT, Why.KEPT, i)
}

/** Vehicles of [owners] crashed near [town]. */
internal fun World.feelCrash(owners: List<Int>, town: Int) {
    for (r in rivals) if (r.company in owners) for (o in owners.distinct()) stir(r, o, CRASHED, Why.CRASH, town)
}

/** [buyer] bought out [target]; the rivals left take note, and nobody holds anything against [target] now. */
internal fun World.feelBought(buyer: Int, target: Int) {
    for (r in rivals) {
        r.feelings.forget(target)
        stir(r, buyer, BOUGHT_OUT, Why.BOUGHT, target)
    }
}

/** Company [id] is gone or starts afresh: nobody has anything against it, or for it. */
internal fun World.feelForgotten(id: Int) {
    if (id in 0 until MAX_COMPANIES) for (r in rivals) r.feelings.forget(id)
}

/** The end of each month of work: feelings fade, and what goes on between companies moves them. */
internal fun World.feelingsMonth() {
    if (rivals.isEmpty()) return
    if (catchmentDirty) workOutCatchment()
    val n = minOf(companies.size, MAX_COMPANIES)
    // Towns each company calls at for passengers, a bit a company by town.
    val serves = IntArray(towns.size)
    for (s in stations) {
        if (s == null || s.waypoint || s.owner !in 0 until n || !calledLately(s, Cargo.PASSENGERS)) continue
        stationTown(s)?.let { serves[it.id] = serves[it.id] or (1 shl s.owner) }
    }
    // Whose road vehicles are on whose roads, and whose trains on whose track: the owner's row, a bit a company.
    val onRoads = IntArray(n)
    for (v in roadVehicles) {
        if (v == null || v.inDepot || v.owner !in 0 until n) continue
        // On a deck or in a tunnel it's the span's owner's road, whoever has the one beneath.
        val o = roadSpanOf(v.at)?.owner ?: roadOwner[roadStepTile(v.at)].toInt()
        if (o in 0 until n && o != v.owner) onRoads[o] = onRoads[o] or (1 shl v.owner)
    }
    val onTrack = IntArray(n)
    for (t in trains) {
        if (t == null || t.inDepot || t.owner !in 0 until n) continue
        val at = t.steps.firstOrNull() ?: continue
        val o = owner[stepTile(at)].toInt()
        if (o in 0 until n && o != t.owner) onTrack[o] = onTrack[o] or (1 shl t.owner)
    }
    for (r in rivals) {
        val f = r.feelings
        val mine = 1 shl r.company
        for (k in 0 until n) {
            if (f.feel[k] > 0) f.feel[k]-- else if (f.feel[k] < 0) f.feel[k]++
            if (f.weight[k] > 0) f.weight[k]--
            if (k == r.company || companies[k].gone) continue
            // Places both run: towns, its home first, and the industries it takes freight from.
            var shared = 0
            var why = Why.NONE
            var about = -1
            for (t in towns) {
                val at = serves[t.id]
                if (at and (1 shl k) == 0 || t.id != r.home && at and mine == 0) continue
                shared++
                if (about < 0 || t.id == r.home) { why = Why.TOWN; about = t.id }
            }
            val seen = HashSet<Int>()
            for (route in r.routes) {
                if (!route.freight || !seen.add(route.townA)) continue
                val taken = industryStations[route.townA].orEmpty().any { id -> stations.getOrNull(id)?.let { it.owner == k && calledLately(it, route.cargo) } == true }
                if (!taken) continue
                shared++
                if (about < 0) { why = Why.INDUSTRY; about = route.townA }
            }
            fun down(by: Int, floor: Int, reason: Int, what: Int) {
                if (f.feel[k] > floor) f.move(k, maxOf(by, floor - f.feel[k]), reason, what)
            }
            fun up(by: Int, top: Int, reason: Int) {
                if (f.feel[k] < top) f.move(k, minOf(by, top - f.feel[k]), reason, -1)
            }
            if (shared > 0) down(COMPETES, (COMPETES_BASE + COMPETES_EACH * shared).coerceAtLeast(COMPETES_FLOOR), why, about)
            if (onRoads[r.company] and (1 shl k) != 0) down(ON_ROADS, ON_ROADS_FLOOR, Why.ROADS, -1)
            if (onRoads[k] and mine != 0) up(LENT_ROADS, LENT_ROADS_TOP, Why.LENT)
            if (onTrack[r.company] and (1 shl k) != 0) up(PAYS_TRACK, PAYS_TRACK_TOP, Why.TRACK)
        }
        for (k in 0 until n) {
            if (f.feel[k] == 0) f.forget(k)
            else if (f.feel[k] >= -SHOWS) f.told = f.told and (1 shl k).inv()
        }
    }
    // One new grudge to tell of at a time, those against players first; the rest wait for next month.
    if (!mayTellOfRivals()) return
    for (players in listOf(true, false)) for (r in rivals) for (k in 0 until n) {
        val f = r.feelings
        if (human(k) != players || f.feel[k] > GRUDGE || f.told and (1 shl k) != 0) continue
        f.told = f.told or (1 shl k)
        tellOfRivals(News.GRUDGE, r.company or (k shl 8) or (f.why[k] shl 16))
        return
    }
}

private fun World.calledLately(s: Station, cargo: Int) = s.lastCall[cargo] >= 0 && tick - s.lastCall[cargo] <= SERVED_DAYS * Calendar.TICKS_PER_DAY

private fun World.mayTellOfRivals() = workDay - rivalNewsOn >= RIVAL_NEWS_DAYS

private fun World.tellOfRivals(kind: Int, about: Int) {
    rivalNewsOn = workDay
    tell(kind, about)
}

/** [r] has just opened its last route: news if it's its only railway, ship line or air route, and there's been none of rivals lately. */
internal fun World.tellOfMove(r: Rival) {
    val route = r.routes.lastOrNull() ?: return
    val kind = when {
        route.rail -> RivalMove.RAIL
        route.ship -> RivalMove.SHIP
        route.air -> RivalMove.AIR
        else -> return
    }
    if (r.routes.count { it.rail == route.rail && it.craft == route.craft } > 1 || !mayTellOfRivals()) return
    tellOfRivals(News.RIVAL_MOVE, RivalMove.pack(r.company, kind, route.a))
}

/** What a rival opened for the first time, packed in [News.about] with the company and the station it starts at. */
object RivalMove {
    const val RAIL = 0
    const val SHIP = 1
    const val AIR = 2
    internal fun pack(company: Int, kind: Int, station: Int) = company or (kind shl 8) or (station shl 10)
    fun company(about: Int) = about and 255
    fun kind(about: Int) = about ushr 8 and 3
    fun station(about: Int) = about ushr 10
}

/**
 * The places run by companies [r] has a grudge against or respects, for scoring what it opens next; null if there
 * are none, which is most of the time.
 */
internal class Leaning(private val towns: IntArray, private val industries: IntArray) {
    /** [score] a quarter more where a company it has a grudge against runs, a quarter less where one it respects does. */
    fun towns(score: Long, a: Int, b: Int) = tilt(score, towns[a] or towns[b])
    fun industry(score: Long, a: Int) = tilt(score, industries[a])

    private fun tilt(score: Long, bits: Int) = when (bits) {
        AGAINST -> score * 5 / 4
        FOR -> score * 3 / 4
        else -> score
    }

    companion object {
        const val AGAINST = 1
        const val FOR = 2
    }
}

internal fun World.leaningOf(r: Rival): Leaning? {
    val f = r.feelings.feel
    if (f.none { it <= GRUDGE || it >= RESPECT }) return null
    // Asked at any tick, as a railway or ship job ends, so on a just loaded copy the reach may not be worked out yet.
    if (catchmentDirty && !looking) workOutCatchment()
    val byTown = IntArray(towns.size)
    val byIndustry = IntArray(industries.size)
    for (s in stations) {
        if (s == null || s.waypoint || s.owner !in f.indices) continue
        val bit = if (f[s.owner] <= GRUDGE) Leaning.AGAINST else if (f[s.owner] >= RESPECT) Leaning.FOR else continue
        if (s.lastCall[Cargo.PASSENGERS] >= 0) stationTown(s)?.let { byTown[it.id] = byTown[it.id] or bit }
        for (i in stationIndustries[s.id].orEmpty()) if (i in byIndustry.indices) byIndustry[i] = byIndustry[i] or bit
    }
    return Leaning(byTown, byIndustry)
}

private val ENGLISH_FIRST = listOf(
    "Ada", "Walter", "Margaret", "Hugh", "Edith", "Angus", "Clara", "Duncan", "Florence", "Gordon", "Harriet", "Isaac",
    "Jean", "Kenneth", "Lillian", "Murdoch", "Nora", "Oscar", "Pearl", "Robert", "Stella", "Thomas", "Violet", "William",
)
private val ENGLISH_LAST = listOf(
    "Fraser", "Buchanan", "Sinclair", "Kowalchuk", "MacNeil", "Thorburn", "Wong", "Friesen", "Halloran", "Bjornson",
    "Pettigrew", "Oakes", "Rutherford", "Shewchuk", "Trask", "Whitcombe", "Drummond", "Haldane", "Ingram", "Penner",
    "McTavish", "Singh", "Corrigan",
)
private val FRENCH_FIRST = listOf(
    "Alphonse", "Berthe", "Camille", "Delphine", "Edmond", "Fernande", "Georges", "Hortense", "Joseph", "Laurette",
    "Marcel", "Noémie", "Odile", "Philippe", "Rosalie", "Théodore", "Yvonne", "Zéphirin",
)
private val FRENCH_LAST = listOf(
    "Beaulieu", "Charbonneau", "Desrosiers", "Fontaine", "Gagnon", "Lachance", "Marchand", "Ouellette", "Pelletier",
    "Robitaille", "Thibodeau", "Vaillancourt", "Bellerose", "Cormier", "Dufresne", "Giroux", "Lavigne",
)

/**
 * The name of computer company [company]'s owner, French if its [home] town is: from the map's seed and the company's
 * number, so it's the same for every player and for a save from before owners. The family names run on from company
 * to company, so no two owners in a game share one.
 */
internal fun World.ownerName(company: Int, home: Int): String {
    val pick = Rng(settings.seed xor 0x6f776e657273L)
    val from = pick.below(1 shl 20)
    repeat(company) { pick.next() }
    val french = towns.getOrNull(home)?.french == true
    val first = if (french) FRENCH_FIRST else ENGLISH_FIRST
    val last = if (french) FRENCH_LAST else ENGLISH_LAST
    return first[pick.below(first.size)] + " " + last[(from + company * 5) % last.size]
}

/** How a rival feels about a company, as the player sees it. */
class FeelingView(val company: Int, val feel: Int, val why: Int, val about: Int)

/** An owner's card: who they are, how they run their company and how they feel about each other company still going. */
class OwnerView(
    val company: Int, val name: String, val home: Int, val style: Int, val borrow: Int, val far: Int, val freight: Boolean,
    val feelings: List<FeelingView>,
    /** Contracts it's going for or has, by place in [World.contracts]. */
    val contracts: List<ContractView>,
)

/** The card of computer company [company]'s owner, or null if it's a player's or gone. */
fun World.ownerView(company: Int): OwnerView? {
    val r = rivals.firstOrNull { it.company == company } ?: return null
    val co = companies.getOrNull(company)?.takeIf { !it.gone } ?: return null
    val f = r.feelings
    return OwnerView(
        company, co.owner, r.home, r.style, r.borrow, r.far, r.freight,
        companies.filter { it.id != company && !it.gone && it.id < MAX_COMPANIES }.map { FeelingView(it.id, f.feel[it.id], f.why[it.id], f.about[it.id]) },
        contracts.indices.filter { i ->
            val k = contracts[i]
            k.status == Contract.RUNNING && k.company == company || (k.status == Contract.OFFERED || k.status == Contract.RACING) && k.racers.any { it.company == company }
        }.mapNotNull { contractView(it) },
    )
}

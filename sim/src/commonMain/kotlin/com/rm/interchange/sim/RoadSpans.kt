package com.rm.interchange.sim

/*
 * Road bridges and tunnels. They're spans like the rail ones (Spans.kt), kept in the same lists, with a road
 * ([Span.roadKind]) where those have track: the heads are straight road on the ground, the tiles between the
 * deck, on level 1. A road step says which level it's on, so what's on a deck and what's under it never meet.
 *
 * A head's inner edge leads only onto the deck, and a deck only straight on. One-way holds at the heads, so
 * nothing on the deck is ever turned back.
 */

/** The road span with a head on tile [i], or null. */
fun World.roadSpanAt(i: Int): Span? = spanHeads[i]?.let { spans.getOrNull(it) }?.takeIf { it.road }

/** The road span whose deck or tube passes tile [i], or null. */
fun World.roadDeckAt(i: Int): Span? = deck[i]?.let { spans.getOrNull(it) }?.takeIf { it.road }

/** The edge head tile [i] of span [s] meets the deck by. */
fun World.innerEdge(s: Span, i: Int): Int {
    val first = i == index(s.x0, s.y0)
    return if (s.y0 == s.y1) (if ((s.x1 > s.x0) == first) Track.XP else Track.XM) else (if ((s.y1 > s.y0) == first) Track.YP else Track.YM)
}

/** The other head of span [s] from head tile [i]. */
fun World.farHead(s: Span, i: Int): Int = if (i == index(s.x0, s.y0)) index(s.x1, s.y1) else index(s.x0, s.y0)

/** Every tile of span [s] in order, heads and all. */
internal fun World.spanTiles(s: Span): List<Int> {
    val dx = (s.x1 - s.x0).coerceIn(-1, 1)
    val dy = (s.y1 - s.y0).coerceIn(-1, 1)
    return (0..s.length + 1).map { index(s.x0 + dx * it, s.y0 + dy * it) }
}

/** Set in a road step that's on a deck or in a tunnel. A step on the biggest map, 4096 by 4096, fills the 28 bits below. */
const val ROAD_UP = 1 shl 28
fun roadStepUp(s: Int) = s and ROAD_UP != 0

/** [ROAD_UP] in saves of version 79 and 80, where the biggest map's tiles ran into it. */
internal const val ROAD_UP_80 = 1 shl 27

/** Road step [s] from a save of version 79 or 80 as it is now. On a map with tiles that far on, it's up only where there's a deck. */
internal fun World.roadStepFrom80(s: Int): Int {
    if (s and ROAD_UP_80 == 0) return s
    val low = s xor ROAD_UP_80
    if (width * height <= ROAD_UP_80 ushr 4 || roadDeckAt(roadStepTile(low)) != null) return low or ROAD_UP
    val tile = roadStepTile(s)
    return if (tile in road.indices && road[tile].toInt() == 0 && roadDeckAt(tile) != null) s or ROAD_UP else s
}

/** Road step [s] as saves of version 79 and 80 have it, for tests reading them. */
internal fun roadStepAs80(s: Int): Int = if (roadStepUp(s)) s xor ROAD_UP or ROAD_UP_80 else s

/** The key of the place a road step is in: its tile, the level told apart. */
fun roadPlace(s: Int) = if (roadStepUp(s)) -roadStepTile(s) - 1 else roadStepTile(s)

/** The station whose stop road step [s] is on, or -1: none on a deck over one. */
fun World.roadStopAt(s: Int): Int = if (roadStepUp(s)) -1 else roadStops[roadStepTile(s)] ?: -1

/** The road span step [s] is on the deck or in the tunnel of, or null on the ground, its heads too. */
fun World.roadSpanOf(s: Int): Span? = if (roadStepUp(s)) roadDeckAt(roadStepTile(s)) else null

/** Whether the step across [edge] of ground tile [tile] goes up onto a span's deck, or down into its tunnel. */
private fun World.ontoSpan(tile: Int, edge: Int): Boolean = roadSpanAt(tile)?.let { innerEdge(it, tile) == edge } == true

/** The place key of what's past road step [s]'s exit, or [NOWHERE] off the map. */
internal fun World.roadPlaceAfter(s: Int): Int {
    val tile = roadStepTile(s)
    val n = roadAcross(tile, roadStepExit(s))
    if (n < 0) return NOWHERE
    val up = if (roadStepUp(s)) deck[n] != null && deck[n] == deck[tile] else ontoSpan(tile, roadStepExit(s))
    return if (up) -n - 1 else n
}

internal const val NOWHERE = Int.MIN_VALUE

/** The steps after [s]: on to the tile across its exit, if the road goes on there. */
fun World.roadNext(s: Int, tram: Boolean = false): IntArray {
    val tile = roadStepTile(s)
    val exit = roadStepExit(s)
    val n = roadAcross(tile, exit)
    if (n < 0) return NO_STEPS
    val entry = Track.opposite(exit)
    if (roadStepUp(s)) {
        val id = deck[tile]
        if (id != null && deck[n] == id) return intArrayOf(roadStep(n, entry, exit) or ROAD_UP)
        return if (id != null && spanHeads[n] == id) roadWays(n, entry, tram) else NO_STEPS
    }
    if (spanHeads.isNotEmpty()) {
        val s0 = roadSpanAt(tile)
        if (s0 != null && innerEdge(s0, tile) == exit) {
            return if (tram && s0.roadKind and TRAM == 0) NO_STEPS else intArrayOf(roadStep(n, entry, exit) or ROAD_UP)
        }
        // Not from under a deck up onto its head.
        if (ontoSpan(n, entry)) return NO_STEPS
    }
    return roadWays(n, entry, tram)
}

private val NO_STEPS = IntArray(0)

/** The steps that lead onto road step [s], for a search running backwards. */
internal fun World.roadBefore(s: Int, tram: Boolean): List<Int> {
    val before = roadAcross(roadStepTile(s), roadStepEntry(s))
    if (before < 0) return emptyList()
    val exit = Track.opposite(roadStepEntry(s))
    val out = ArrayList<Int>()
    for (entry in 0 until 4) for (p in roadWays(before, entry, tram)) if (roadStepExit(p) == exit) out += p
    if (!roadStepUp(s) && roadSpanAt(roadStepTile(s)) == null && roadSpanAt(before) == null) return out
    if (roadDeckAt(before) != null) out += roadStep(before, Track.opposite(exit), exit) or ROAD_UP
    return out.filter { p -> roadNext(p, tram).any { it == s } }
}

/** Where step [s] gets its snow, ice and sand: its own tile, or for a deck its nearer head; -1 in a tunnel. */
internal fun World.roadWeatherTile(s: Int): Int {
    val span = roadSpanOf(s) ?: return roadStepTile(s)
    if (span.tunnel) return -1
    val x = roadStepTile(s) % width
    val y = roadStepTile(s) / width
    val from = kotlin.math.abs(x - span.x0) + kotlin.math.abs(y - span.y0)
    return if (from * 2 <= span.length + 1) index(span.x0, span.y0) else index(span.x1, span.y1)
}

/** Whether tile ([x], [y]) could be a road span's head along [axis], its deck past edge [inner]. */
internal fun World.roadHeadFree(company: Company, x: Int, y: Int, axis: Int, inner: Int): Boolean {
    if (!inside(x, y) || isWater(x, y)) return false
    val i = index(x, y)
    if (track[i].toInt() != 0 || house[i].toInt() != 0 || industryOf[i].toInt() != 0) return false
    if (stationTiles.containsKey(i) || roadStops.containsKey(i) || depotTiles.containsKey(i) || spanHeads.containsKey(i) || deck.containsKey(i)) return false
    if (canals.contains(i) || locks.containsKey(i) || airportTiles.containsKey(i) || saltDepots.contains(i) || othersBuilding(company.id, i)) return false
    val outer = Track.opposite(inner)
    if (road[i].toInt() != 0) {
        if (roadEdges(i) and (roadBit(inner) or roadBit(outer)).inv() != 0) return false
        if (roadOwner[i].toInt().let { it >= 0 && it != company.id }) return false
        // The road it cuts off under the deck has to be the company's own.
        val n = roadAcross(i, inner)
        if (n >= 0 && roadEdges(i) and roadBit(inner) != 0 && roadEdges(n) and roadBit(outer) != 0 && roadOwner[n].toInt() != company.id) return false
    }
    // Level with the road outside, where one's joined already.
    val o = roadAcross(i, outer)
    return o < 0 || roadEdges(o) and roadBit(inner) == 0 ||
        edgeHeight(o % width, o / width, track[o].toInt(), inner) == edgeHeight(x, y, axis, outer)
}

/** What road of [surface] on head tile [i] costs: nothing if there's one as good there. */
internal fun World.roadHeadCost(surface: Int, i: Int): Long =
    if (road[i].toInt() != 0 && surfaceAt(i) >= surface) 0 else build(Surface.COST[surface], Mix.SURFACES[surface], i)

/** What a tile of a road span of [style] between its heads costs, with road of [surface] on it; on tile [i]. */
internal fun World.roadDeckCost(style: Int, surface: Int, i: Int): Long =
    build(Spans.ROAD_COST[style], Mix.SPANS[style], i) + build(Surface.COST[surface], Mix.SURFACES[surface], i)

/** What a tile of a road bridge or tunnel costs with road of [surface], for quoting. */
fun World.roadSpanQuote(style: Int, surface: Int, i: Int): Long = roadDeckCost(style, surface, i)

/** Whether a span over [tiles], heads and all, takes tram rails across: from a street at either head, or one ending just outside a new head. */
private fun World.railsAcross(tiles: List<Int>): Boolean {
    fun railed(i: Int, inward: Int): Boolean {
        if (road[i].toInt() != 0) return roadKind[i].toInt() and TRAM != 0
        val edge = when (inward) { 1 -> Track.XM; -1 -> Track.XP; width -> Track.YM; else -> Track.YP }
        val n = roadAcross(i, edge)
        return n >= 0 && road[n].toInt() != 0 && roadKind[n].toInt() and TRAM != 0
    }
    return railed(tiles.first(), tiles[1] - tiles.first()) || railed(tiles.last(), tiles[tiles.size - 2] - tiles.last())
}

/** What the tram rails a new span over [tiles] takes across cost, if it takes any. */
internal fun World.railsAcrossCost(tiles: List<Int>): Long =
    if (!railsAcross(tiles)) 0 else tiles.filter { it != tiles.first() && it != tiles.last() || roadKind[it].toInt() and TRAM == 0 }.sumOf { build(Prices.WIRE, Mix.WIRE, it) }

/** Whether a company can lay [surface] this year. */
internal fun World.surfaceOpen(surface: Int) = surface in Surface.DIRT..Surface.HIGHWAY && Calendar.year(startYear, day) >= Surface.FROM[surface]

/** Puts road span [s] on the map with road of [surface]: its heads joined to the road just outside, its deck over or under the tiles between. */
internal fun World.openRoad(company: Company, s: Span, surface: Int) {
    spans += s
    val tiles = spanTiles(s)
    val tram = railsAcross(tiles)
    // One-way only if both ends already are, the same way.
    val way = oneWayOf(roadKind[tiles.first()].toInt()).takeIf { it == oneWayOf(roadKind[tiles.last()].toInt()) } ?: 0
    s.roadKind = roadKindOf(surface, way) or if (tram) TRAM else 0
    for (i in listOf(tiles.first(), tiles.last())) {
        val x = i % width
        val y = i / width
        fellTrees(company, i)
        clearOwnBuilding(company.id, i)
        val inner = innerEdge(s, i)
        val outer = Track.opposite(inner)
        val had = road[i].toInt() != 0
        val top = maxOf(surface, if (had) surfaceAt(i) else 0)
        road[i] = (roadBit(inner) or roadBit(outer) or if (top >= Surface.PAVED) PAVED else 0).toByte()
        roadKind[i] = (roadKindOf(top, way) or if (tram) TRAM else 0).toByte()
        if (!had) { roadOwner[i] = company.id.toByte(); condition[i] = -1 }
        spanHeads[i] = s.id
        touched(x, y)
        // The road that ran on under the deck stops short of the head.
        roadAcross(i, inner).let { n -> if (n >= 0) dropEdge(n, outer) }
        joinOutside(i, outer)
    }
    for (i in tiles.subList(1, tiles.size - 1)) {
        deck[i] = s.id
        touched(i % width, i / width)
    }
    roadsChanged()
}

/** Takes the road's end at [edge] off tile [n], keeping its last one. */
private fun World.dropEdge(n: Int, edge: Int) {
    if (roadEdges(n) and roadBit(edge) == 0 || spanHeads.containsKey(n)) return
    val left = road[n].toInt() and roadBit(edge).inv()
    if (left and 15 != 0) road[n] = left.toByte()
    touched(n % width, n / width)
}

/** Joins the road past head [i]'s [outer] edge to it, if that road can take it. */
private fun World.joinOutside(i: Int, outer: Int) {
    val n = roadAcross(i, outer)
    if (n < 0 || road[n].toInt() == 0) return
    val back = Track.opposite(outer)
    if (roadEdges(n) and roadBit(back) != 0) return
    val x = n % width
    val y = n / width
    val joined = roadEdges(n) or roadBit(back)
    if (track[n].toInt() != 0 || roadStops.containsKey(n) || depotTiles.containsKey(n) || isWater(x, y) || !roadFits(x, y, joined)) return
    if (edgeHeight(x, y, roadPieces(joined), back) != edgeHeight(i % width, i / width, 0, outer)) return
    road[n] = (road[n].toInt() or roadBit(back)).toByte()
    touched(x, y)
}

/** Whether a road vehicle is on road span [s], a head or the deck. */
internal fun World.roadSpanBlocked(s: Span): Boolean {
    val tiles = spanTiles(s)
    val heads = setOf(tiles.first(), tiles.last())
    val between = tiles.subList(1, tiles.size - 1).toHashSet()
    return roadVehicles.any { v -> v != null && !v.inDepot && roadStepTile(v.at).let { if (roadStepUp(v.at)) it in between else it in heads } }
}

/** Takes road span [s] away, heads and all, unless a vehicle is on it. A town's road at a head stays, up to the deck. */
internal fun World.removeRoadSpan(s: Span): Boolean {
    if (roadSpanBlocked(s)) return false
    val tiles = spanTiles(s)
    for (i in tiles.subList(1, tiles.size - 1)) {
        deck.remove(i)
        touched(i % width, i / width)
    }
    for (i in listOf(tiles.first(), tiles.last())) {
        val outer = Track.opposite(innerEdge(s, i))
        spanHeads.remove(i)
        if (roadOwner[i].toInt() == s.owner && s.owner >= 0) {
            road[i] = 0
            roadKind[i] = 0
            roadOwner[i] = -1
            roadLifted(i)
            roadAcross(i, outer).let { n -> if (n >= 0) dropEdge(n, Track.opposite(outer)) }
        } else road[i] = (roadBit(outer) or (road[i].toInt() and PAVED)).toByte()
        touched(i % width, i / width)
    }
    spans[s.id] = null
    roadsChanged()
    return true
}

/** What span [s] cost to build, before inflation, for its scrap: a road one's heads only where the road there is its owner's. */
internal fun World.spanPaid(s: Span): Long {
    if (!s.road) return spanBuilt(s, spanKind(s))
    val heads = listOf(index(s.x0, s.y0), index(s.x1, s.y1)).filter { roadOwner[it].toInt() == s.owner }
    return s.length * (Spans.ROAD_COST[s.style] + Surface.COST[surfaceOf(s.roadKind)]) + heads.sumOf { Surface.COST[surfaceAt(it)] }
}

/** What laying [surface] over the whole of road span [s] costs [company], or 0 if it's as good already or another company's. */
internal fun World.resurfaceCost(company: Company, s: Span, surface: Int): Long {
    if (s.owner >= 0 && s.owner != company.id) return 0
    val tiles = spanTiles(s)
    var cost = roadHeadCost(surface, tiles.first()) + roadHeadCost(surface, tiles.last())
    if (surfaceOf(s.roadKind) < surface) for (i in tiles.subList(1, tiles.size - 1)) cost += build(Surface.COST[surface], Mix.SURFACES[surface], i)
    return cost
}

/** Lays [surface] over the whole of road span [s] where it's better than what's there; false if [company] can't pay. */
internal fun World.resurface(company: Company, s: Span, surface: Int): Boolean {
    val cost = resurfaceCost(company, s, surface)
    if (cost == 0L) return true
    if (company.money < cost) return false
    spend(company, Books.CONSTRUCTION, cost)
    if (surfaceOf(s.roadKind) < surface) s.roadKind = (s.roadKind and 3.inv()) or surface
    val tiles = spanTiles(s)
    for (i in listOf(tiles.first(), tiles.last())) if (surfaceAt(i) < surface) {
        roadKind[i] = ((roadKind[i].toInt() and 3.inv()) or surface).toByte()
        if (surface >= Surface.PAVED) road[i] = (road[i].toInt() or PAVED).toByte()
    }
    for (i in tiles) touched(i % width, i / width)
    return true
}

/** What laying tram rails over the whole of road span [s] costs company [id], or 0 if it has them already or is another company's. */
fun World.railSpanCost(id: Int, s: Span): Long =
    if (s.owner >= 0 && s.owner != id || s.roadKind and TRAM != 0) 0 else spanTiles(s).sumOf { build(Prices.WIRE, Mix.WIRE, it) }

/** Lays tram rails over the whole of road span [s], heads and deck, or takes them up; false if [company] can't pay. */
internal fun World.railSpan(company: Company, s: Span, remove: Boolean): Boolean {
    if (s.owner >= 0 && s.owner != company.id || (s.roadKind and TRAM != 0) != remove) return true
    // Not from under a streetcar that couldn't get off again.
    if (remove && roadSpanBlocked(s)) return true
    val tiles = spanTiles(s)
    if (!remove) {
        val cost = railSpanCost(company.id, s)
        if (company.money < cost) return false
        spend(company, Books.CONSTRUCTION, cost)
    }
    s.roadKind = s.roadKind xor TRAM
    for (i in listOf(tiles.first(), tiles.last())) roadKind[i] = (if (remove) roadKind[i].toInt() and TRAM.inv() else roadKind[i].toInt() or TRAM).toByte()
    for (i in tiles) touched(i % width, i / width)
    return true
}

/** Turns road span [s] one-way, the other way, or back to both ways, heads and deck. */
internal fun World.spanOneWay(company: Company, s: Span) {
    if (s.owner != company.id) return
    val way = (oneWayOf(s.roadKind) + 1) % 3
    fun turned(k: Int) = roadKindOf(surfaceOf(k), way) or (k and TRAM)
    s.roadKind = turned(s.roadKind)
    val tiles = spanTiles(s)
    for (i in listOf(tiles.first(), tiles.last())) roadKind[i] = turned(roadKind[i].toInt()).toByte()
    for (i in tiles) touched(i % width, i / width)
    roadsChanged()
}

/**
 * [line] of a road being laid, as it goes past road spans: tiles under a deck the line runs along left out, as the
 * deck carries it, and no edge leading into a head but at its outer end. The spans with a head on the line go in [over].
 */
internal fun World.pastSpans(line: List<Pair<Int, Int>>, over: MutableSet<Span>): List<Pair<Int, Int>> {
    if (spanHeads.isEmpty()) return line
    val on = line.mapTo(HashSet()) { it.first }
    for ((i, _) in line) roadSpanAt(i)?.let { over += it }
    val covered = HashSet<Int>()
    for (s in over) if (index(s.x0, s.y0) in on && index(s.x1, s.y1) in on) covered += spanTiles(s)
    return line.mapNotNull { (i, bits) ->
        if (i in covered || roadSpanAt(i) != null) return@mapNotNull null
        var left = bits
        for (e in 0 until 4) if (bits and roadBit(e) != 0) {
            val n = roadAcross(i, e)
            val s = if (n >= 0) roadSpanAt(n) else null
            if (s != null && innerEdge(s, n) != e) left = left and roadBit(e).inv()
        }
        if (left == 0) null else i to left
    }
}

package com.rm.interchange.ui

import com.rm.interchange.sim.*

/**
 * What [c] would cost now, or null if it would do nothing here, costs nothing or isn't known; less than 0 for money
 * back. Reads the world's lists, so it runs on the game thread.
 */
internal fun World.quote(c: Command): Long? {
    val company = companies.getOrNull(c.company) ?: return null
    fun some(of: Pair<Long, Int>) = of.first.takeIf { of.second > 0 && it != 0L }
    return when (c) {
        is Command.Rail -> some(railCost(c))?.takeIf { it > 0 }
        is Command.Road -> if (c.tram) tramCost(c) else if (c.sx == c.ex && c.sy == c.ey && !roadTapFits(company, c)) null else roadCost(company, c).takeIf { it > 0 }
        is Command.Canal -> some(canalCost(company, c))
        is Command.Clear -> some(clearCost(c.company, Command.ClearArea(c.company, c.x, c.y, c.x, c.y)))
        is Command.Remove -> some(removeCost(c.company, Command.RemoveArea(c.company, c.x, c.y, c.x, c.y)))
        is Command.Level -> some(levelCost(c))
        is Command.PlantTrees -> some(plantCost(c))
        is Command.SignalRun -> if (c.remove) null else some(signalRunCost(c))
        is Command.Signal, is Command.Waypoint -> build(Prices.SIGNAL, Mix.STEELWORK)
        is Command.Wire -> if (c.remove) null else Track.line(this, c.sx, c.sy, c.ex, c.ey, c.first)?.sumOf { e ->
            val i = e / 64
            if (owner[i].toInt() != c.company || track[i].toInt() and (e % 64) == 0) 0L else build(Prices.WIRE, Mix.WIRE, i)
        }?.takeIf { it > 0 }
        is Command.Station -> stationCost(c)
        is Command.Depot -> if (!clear(c.x, c.y) || !isFlat(c.x, c.y)) null else index(c.x, c.y).let { i ->
            build(if (c.tube) Hyperloop.DEPOT else if (c.maglev) Maglev.DEPOT else Prices.DEPOT, Mix.DEPOT, i) + treeCost(i)
        }
        is Command.Garage -> if (!clear(c.x, c.y) || !isFlat(c.x, c.y)) null else index(c.x, c.y).let { build(Prices.DEPOT, Mix.DEPOT, it) + treeCost(it) }
        is Command.SaltDepot -> if (!clear(c.x, c.y) || !isFlat(c.x, c.y)) null else price(saltDepotCost()) + treeCost(index(c.x, c.y))
        is Command.RoadStop -> index(c.x, c.y).let { i -> if (straightRoad(i) == 0 || roadStops.containsKey(i) || !isFlat(c.x, c.y)) null else build(Prices.ROAD_STOP, Mix.ROAD_STOP, i) }
        is Command.Lock -> if (isFlat(c.x, c.y)) null else build(LOCK_DOLLARS, Mix.LOCK, index(c.x, c.y))
        is Command.Dock -> if (!clear(c.x, c.y)) null else build(DOCK_COST, Mix.DOCK, index(c.x, c.y))
        is Command.Shipyard -> if (!clear(c.x, c.y)) null else build(SHIPYARD_COST, Mix.SHIPYARD, index(c.x, c.y))
        is Command.Buoy -> if (!isWater(c.x, c.y)) null else build(BUOY_COST, Mix.BUOY)
        is Command.Airport -> if (airportRefusal(company, c) != Refusal.NONE) null else build(Airports.COST[c.kind], Mix.AIRPORT, index(c.x, c.y))
        is Command.Tunnel -> tunnelCost(company, c.x, c.y, c.maglev).takeIf { it > 0 }
        is Command.RoadTunnel -> roadTunnelCost(company, c.x, c.y, c.surface).takeIf { it > 0 }
        is Command.SnowWorks -> index(c.x, c.y).let { i ->
            if (c.shed) woodBuild(SHED_COST, Mix.SHED, i).takeIf { owner[i].toInt() == c.company && !sheds.contains(i) }
            else woodBuild(FENCE_COST, Mix.FENCE, i).takeIf { clear(c.x, c.y) && !fences.contains(i) }
        }
        is Command.Terraform -> terraformQuote(c)
        else -> null
    }
}

/** Whether a tap of road [c] would change its tile: a piece along x, as the sim lays one on its own. */
private fun World.roadTapFits(company: Company, c: Command.Road): Boolean {
    val x = c.sx
    val y = c.sy
    val i = index(x, y)
    if (roadSpanAt(i) != null) return !c.remove && roadCost(company, c) > 0
    val has = road[i].toInt()
    val along = roadBit(Track.XM) or roadBit(Track.XP)
    if (c.remove) return roadOwner[i].toInt() == c.company && has and along != 0 && !roadStops.containsKey(i)
    val joined = has and 15 or along
    val t = track[i].toInt()
    return (!isWater(x, y) || iceRoadFits(i)) && house[i].toInt() == 0 && industryOf[i].toInt() == 0 && !stationTiles.containsKey(i) && !depotTiles.containsKey(i) &&
        roomUnder(i) && roadJoinsLevel(x, y, joined) && (t == 0 || t == Track.Y && joined == along && isFlat(x, y)) &&
        (has and 15 != joined || c.surface > surfaceAt(i))
}

/** What laying tram rails along [c] costs: the wires over each tile of road that has none. Null for nothing. */
internal fun World.tramCost(c: Command.Road): Long? {
    if (c.remove) return null
    var cost = 0L
    // A bridge or tunnel is railed whole, once, from either head.
    val spans = HashSet<Int>()
    for (y in minOf(c.sy, c.ey)..maxOf(c.sy, c.ey)) for (x in minOf(c.sx, c.ex)..maxOf(c.sx, c.ex)) {
        if (!inside(x, y) || road[index(x, y)].toInt() == 0) continue
        val i = index(x, y)
        val span = roadSpanAt(i)
        if (span != null) {
            if (spans.add(span.id)) cost += railSpanCost(c.company, span)
            continue
        }
        val owned = roadOwner[i].toInt()
        if ((owned < 0 || owned == c.company) && roadKind[i].toInt() and TRAM == 0 && !isWater(x, y)) cost += build(Prices.WIRE, Mix.WIRE, i)
    }
    return cost.takeIf { it > 0 }
}

/** Whether tile ([x], [y]) is land with nothing built on it. */
private fun World.clear(x: Int, y: Int): Boolean {
    val i = index(x, y)
    return !isWater(x, y) && track[i].toInt() == 0 && road[i].toInt() == 0 && !townBuilt(i) && !stationTiles.containsKey(i) && !depotTiles.containsKey(i) && !stationBuildings.containsKey(i)
}

/** What platforms cost a tile at a time, with footings on a slope and felling trees; null where they can't go. */
internal fun World.stationCost(c: Command.Station): Long? {
    var cost = 0L
    for (y in minOf(c.y0, c.y1)..maxOf(c.y0, c.y1)) for (x in minOf(c.x0, c.x1)..maxOf(c.x0, c.x1)) {
        if (!inside(x, y)) continue
        val i = index(x, y)
        if (isWater(x, y) || townBuilt(i) || stationTiles.containsKey(i) || depotTiles.containsKey(i)) return null
        cost += build(if (c.tube) Hyperloop.PLATFORM else if (c.maglev) Maglev.PLATFORM else Prices.PLATFORM, Mix.PLATFORM, i) + treeCost(i)
        if (!isFlat(x, y)) cost += build(Prices.FOUNDATION, Mix.FOUNDATION, i, true)
    }
    return cost
}

/** What moving a corner a step costs with those round it that have to follow, as the sim's own raise and lower do it. */
private fun World.terraformQuote(c: Command.Terraform): Long? {
    if (!cornerInside(c.x, c.y)) return null
    val target = heightAt(c.x, c.y) + if (c.up) 1 else -1
    if (target < 0 || target > World.MAX_HEIGHT) return null
    val row = width + 1
    val changed = LinkedHashMap<Int, Int>()
    val queue = ArrayDeque<Int>()
    changed[c.y * row + c.x] = target
    queue.addLast(c.y * row + c.x)
    while (queue.isNotEmpty()) {
        val k = queue.removeFirst()
        val h = changed.getValue(k)
        for (dy in -1..1) for (dx in -1..1) {
            val x = k % row + dx
            val y = k / row + dy
            if (dx == 0 && dy == 0 || !cornerInside(x, y)) continue
            val n = y * row + x
            val nh = changed[n] ?: heightAt(x, y)
            val want = if (c.up) h - 1 else h + 1
            if (if (c.up) nh < want else nh > want) {
                changed[n] = want
                queue.addLast(n)
            }
        }
    }
    for (k in changed.keys) for (y in k / row - 1..k / row) for (x in k % row - 1..k % row) if (inside(x, y)) {
        val i = index(x, y)
        if (track[i].toInt() != 0 || townBuilt(i) || stationBuildings.containsKey(i)) return null
    }
    return changed.keys.sumOf { k -> build(Prices.TERRAFORM, Mix.LABOUR, index(minOf(k % row, width - 1), minOf(k / row, height - 1))) }
}

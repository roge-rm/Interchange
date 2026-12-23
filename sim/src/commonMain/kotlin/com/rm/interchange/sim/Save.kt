package com.rm.interchange.sim

/**
 * A whole world as bytes, and back: what a saved game is, and what a player
 * joining a multiplayer game is sent. Everything that decides what happens
 * next is in it, trains' planned routes too, so a loaded world carries on
 * exactly as the one saved would have. What can be worked out again (signal
 * blocks, who's on which tile) is left out and worked out on loading.
 *
 * The file is MAGIC, the format's version, then the rest squeezed. A newer
 * version reads older ones; each change to the format bumps [VERSION].
 *
 * A save names the packs it was played with, by [PackRef], and the key of
 * each vehicle in their roster. It loads with the same packs at that version
 * or newer, its vehicles found again by key.
 */
object Save {
    private val MAGIC = "ICHG".encodeToByteArray()
    const val VERSION = 81

    /** A vehicle's [built] day as saved by [version]: work days from 36, calendar days before. */
    private fun World.builtOut(built: Int, version: Int) = if (version >= 36) built else built / settings.dayLength

    /**
     * [world] as a save; [version] older than [VERSION] only for tests reading older saves. [asScenario] writes an
     * editor world as a scenario to play: the editor off, and each player's company given the scenario's money and loan.
     */
    fun write(world: World, version: Int = VERSION, asScenario: Boolean = false): ByteArray {
        // Packed as it's written, so a big map's save isn't held whole first.
        val packer = Squeeze.packer()
        val w = ByteWriter(1 shl 16) { b, n -> packer.add(b, n) }
        with(world) {
            val g = settings
            w.int(g.width); w.int(g.height); w.long(g.seed); w.int(g.startYear); w.int(g.region.ordinal)
            w.int(g.sea); w.int(g.hills); w.int(g.trees); w.int(g.towns); w.int(g.industries); w.bool(g.inflation); w.bool(g.weather); w.int(g.dayLength); w.int(g.rivals); w.bool(g.sharing); w.int(g.rivalLevel)
            if (version >= 29) { w.int(g.townGrowth.ordinal); w.int(g.goals.ordinal) }
            if (version >= 38) w.bool(g.collisions)
            if (version >= 65) w.int(g.breakdowns)
            if (version >= 69) { w.bool(g.stockpiles); w.bool(g.contracts) }
            if (version >= 70) w.bool(g.handling)
            if (version >= 71) w.bool(g.eraCosts)
            if (version >= 72) w.bool(g.energy)
            if (version >= 73) w.bool(g.future)
            if (version >= 77) w.int(g.startDay)
            w.uvar(roster.packs.size.toLong())
            for (p in roster.packs) { w.string(p.id); w.int(p.version); w.long(p.hash) }
            w.uvar(roster.engines.size.toLong())
            for (e in roster.engines) w.string(e.key)
            w.uvar(roster.houses.size.toLong())
            for (h in roster.houses) w.string(h.key)
            // The cargo by id from 64, checked on loading as they can't be remapped; 20 before.
            // Future cargo only where the save keeps the future setting.
            val kinds = if (version >= 64) roster.cargoCount(version >= 73 && settings.future) else Cargo.COUNT
            if (version >= 64) { w.uvar(kinds.toLong()); for (k in roster.cargo.keys.take(kinds)) w.string(k) }
            fun cargoInts(a: IntArray) = w.ints(a.copyOf(kinds))
            w.long(tick)
            w.long(rng.state)
            w.uvar(companies.size.toLong())
            val start = if (asScenario) scenario else null
            for (c in companies) {
                val given = start != null && human(c.id) && !c.gone
                w.int(c.id); w.string(c.name); w.long(if (given) start!!.money + start.loan else c.money); w.long(c.runningOwed)
                w.long(if (given) start!!.loan else c.loan); w.long(c.monthIn); w.long(c.monthOut)
                // The priority line of the books from 67, handling from 70.
                val books = if (version >= 70) Books.COUNT else if (version >= 67) 8 else 7
                for (k in 0 until books) w.long(c.thisYear[k])
                for (k in 0 until books) w.long(c.lastYear[k])
                w.int(c.upkeep); w.long(if (version >= 33) c.upkeepOwed else c.upkeepOwed / 10)
                w.uvar(c.history.size.toLong())
                for (h in c.history) for (v in h) w.long(v)
                w.int(c.trouble); w.bool(c.gone)
            }
            w.long(costScale); w.long(payScale)
            w.bytes(corners); w.bytes(ground); w.bytes(trees); w.bytes(track); w.bytes(owner)
            w.uvar(stations.size.toLong())
            for (s in stations) {
                w.bool(s != null)
                if (s == null) continue
                w.int(s.owner); w.string(s.name); w.int(s.signX); w.int(s.signY); w.bool(s.waypoint); w.ints(s.tiles.toIntArray()); w.ints(s.stops.toIntArray())
                w.ints(s.docks.toIntArray()); w.ints(s.aero.toIntArray())
                if (version >= 47) { w.int(s.building); w.int(s.buildingYear); w.int(s.buildingFacing) }
                writeCargo(w, s.cargo, version)
                cargoInts(s.rating); w.uvar(kinds.toLong()); for (c in 0 until kinds) w.long(s.lastCall[c]); cargoInts(s.lastSpeed)
            }
            w.uvar(depots.size.toLong())
            for (d in depots) {
                w.bool(d != null)
                if (d == null) continue
                w.int(d.owner); w.int(d.tile); w.int(d.edge); w.int(d.kind)
                if (version >= 48) w.int(d.built)
            }
            val keys = signals.keys.sorted()
            w.uvar(keys.size.toLong())
            for (k in keys) { w.int(k); w.int(signals.getValue(k)) }
            w.uvar(trains.size.toLong())
            for (t in trains) {
                w.bool(t != null)
                if (t == null) continue
                w.int(t.owner); w.int(t.engine); w.int(if (version >= 46) t.fallbackWagon else t.wagon); w.int(t.wagons); w.int(t.depot); w.int(t.wagonCargo); w.string(t.name)
                if (version >= 41) w.int(t.number)
                w.bool(t.inDepot); w.bool(t.running); w.int(t.waiting)
                w.ints(t.steps.toIntArray()); w.int(t.nose); w.int(t.speed)
                w.ints(t.orders.toIntArray()); w.int(t.order); w.bool(t.toDepot)
                val r = t.route
                w.bool(r != null)
                if (r != null) w.ints(r)
                w.int(t.routeAt); w.bool(t.turnRound); w.long(t.lostUntil)
                writeCargo(w, t.cargo, version); w.long(t.profitThisYear); w.long(t.profitLastYear)
                w.int(t.shared)
                w.int(builtOut(t.built, version)); w.int(t.serviced); w.int(t.reliability); w.int(t.breakdowns); w.int(t.brokenFor); w.bool(t.servicing); w.bool(t.service)
                if (version >= 28) w.bool(t.snowbound)
                if (version >= 37) { w.int(t.headOn); w.bool(t.stuck); w.bool(t.held) }
                if (version >= 38) { w.int(t.wreckedFor); w.bool(t.signalled) }
                if (version >= 43) { w.int(t.gap); w.long(t.departed) }
                if (version >= 45) w.int(t.group)
                if (version >= 46) writeFormation(w, t.formation)
                if (version >= 49) { w.int(t.aside); w.int(t.asideTicks) }
                if (version >= 56) w.int(t.turnIn)
                if (version >= 57) w.int(t.leave)
            }
            w.uvar(towns.size.toLong())
            for (t in towns) { w.string(t.name); w.int(t.x); w.int(t.y); w.int(t.grid); w.bool(t.french); w.int(t.population); w.int(t.houses); w.int(t.growIn); w.int(t.servedThisMonth); w.int(t.servedLastMonth); w.ints(t.approval)
                w.int(t.roadWorks); w.int(t.funded); w.int(t.exclusive); w.int(t.exclusiveDays); w.ints(t.statue) }
            w.bytes(road); w.shorts(house); w.shorts(houseYear); w.shorts(townOf)
            w.uvar(roster.industries.size.toLong())
            for (k in roster.industries) w.string(k.key)
            w.uvar(industries.size.toLong())
            for (ind in industries) {
                w.int(ind.kind); w.int(ind.x); w.int(ind.y); w.int(ind.turn); w.int(ind.town); w.int(ind.level); w.int(ind.brought)
                cargoInts(ind.made); cargoInts(ind.madeLastMonth); cargoInts(ind.moved); cargoInts(ind.movedLastMonth)
                w.int(ind.broughtThisMonth); w.int(ind.broughtLastMonth); w.bool(ind.closed)
            }
            w.shorts(industryOf)
            w.uvar(spans.size.toLong())
            for (s in spans) {
                w.bool(s != null)
                if (s == null) continue
                w.int(s.owner); w.bool(s.tunnel); w.int(s.style); w.int(s.x0); w.int(s.y0); w.int(s.x1); w.int(s.y1); w.int(s.height); w.bool(s.wired)
                if (version >= 79) w.int(s.roadKind)
            }
            w.bytes(wires)
            w.bytes(condition); w.bytes(fire)
            for (m in listOf(kinks, closed)) {
                val ks = m.keys.sorted()
                w.uvar(ks.size.toLong())
                for (k in ks) { w.int(k); w.int(m.getValue(k)) }
            }
            w.ints(fences.sorted().toIntArray()); w.ints(sheds.sorted().toIntArray())
            if (version >= 48) w.ints(sheds.sorted().map { shedYears[it] ?: 0 }.toIntArray())
            w.bytes(roadKind); w.bytes(roadOwner); w.ints(saltDepots.sorted().toIntArray())
            w.uvar(roadVehicles.size.toLong())
            for (v in roadVehicles) {
                w.bool(v != null)
                if (v == null) continue
                w.int(v.owner); w.int(v.model); w.int(v.depot); w.int(v.cargoChoice); w.string(v.name)
                if (version >= 41) w.int(v.number)
                if (version >= 42) w.int(v.shared)
                if (version >= 43) { w.int(v.gap); w.long(v.departed) }
                if (version >= 45) w.int(v.group)
                w.bool(v.inDepot); w.bool(v.running); w.int(v.waiting); w.int(if (version >= 81) v.at else roadStepAs80(v.at)); w.int(v.along); w.int(v.speed)
                writeCargo(w, v.cargo, version); w.long(v.profitThisYear); w.long(v.profitLastYear)
                w.ints(v.orders.toIntArray()); w.int(v.order); w.bool(v.toDepot)
                val r = v.route
                w.bool(r != null)
                if (r != null) w.ints(if (version >= 81) r else IntArray(r.size) { roadStepAs80(r[it]) })
                w.int(v.routeAt); w.long(v.lostUntil); w.int(builtOut(v.built, version)); w.int(v.serviced); w.int(v.reliability); w.int(v.breakdowns); w.int(v.brokenFor)
                w.bool(v.servicing); w.bool(v.service); w.int(v.tires); w.bool(v.seasonalTires); w.bool(v.slid)
                if (version >= 39) w.int(v.wreckedFor)
                if (version >= 57) w.int(v.leave)
            }
            val held = reserved.keys.sorted()
            w.uvar(held.size.toLong())
            for (k in held) { w.int(k); w.int(reserved.getValue(k)) }
            val wx = weather
            w.bytes(wx.snow); w.bytes(wx.ice); w.bytes(wx.wet); w.bytes(wx.frost)
            w.int(wx.anomaly); w.int(wx.recent); w.int(wx.windFrom); w.int(wx.wind)
            w.uvar(wx.fronts.size.toLong())
            for (f in wx.fronts) { w.int(f.kind); w.int(f.x); w.int(f.y); w.int(f.dx); w.int(f.dy); w.int(f.radius); w.int(f.strength); w.int(f.warmth); w.int(f.life); w.bool(f.freezing) }
            writeWaterAndAir(w, this, version)
            w.uvar(rivals.size.toLong())
            for (rv in rivals) {
                w.int(rv.company); w.int(rv.home); w.int(if (version >= 34) rv.thinkOn else rv.thinkOn / settings.dayLength)
                w.uvar(rv.routes.size.toLong())
                for (rt in rv.routes) {
                    w.int(rt.a); w.int(rt.b); w.int(rt.depot); w.int(rt.townA); w.int(rt.townB); w.int(rt.cargo); w.bool(rt.rail)
                    if (version >= 35) { w.uvar(rt.loops.size.toLong()); for (l in rt.loops) w.int(l) }
                    if (version >= 66) w.int(rt.craft)
                }
                val failed = rv.failed.keys.sorted()
                w.uvar(failed.size.toLong())
                for (f in failed) { w.long(f); if (version >= 34) w.int(rv.failed.getValue(f)) }
                if (version >= 50) {
                    val stood = rv.stood.keys.sorted()
                    w.uvar(stood.size.toLong())
                    for (k in stood) { w.int(k); w.int(rv.stood.getValue(k)) }
                }
                if (version >= 51) {
                    val held = rv.held.keys.sorted()
                    w.uvar(held.size.toLong())
                    for (k in held) { w.long(k); w.int(rv.held.getValue(k)) }
                }
                if (version >= 58) {
                    val job = rv.job
                    w.bool(job != null)
                    if (job != null) writeRailJob(w, job, width * height)
                }
                if (version >= 66) {
                    w.int(rv.style); w.int(rv.borrow); w.int(rv.far); w.bool(rv.freight)
                    val ship = rv.shipJob
                    w.bool(ship != null)
                    if (ship != null) writeShipJob(w, ship)
                }
                if (version >= 80) {
                    val f = rv.feelings
                    w.uvar(f.told.toLong())
                    for (k in f.feel.indices) { w.int(f.feel[k]); w.int(f.why[k]); w.int(f.about[k]); w.int(f.weight[k]) }
                }
            }
            w.uvar(subsidies.size.toLong())
            for (s in subsidies) { w.int(s.cargo); w.int(s.from); w.int(s.to); w.bool(s.towns); w.int(s.company); w.int(s.months) }
            val told = chronicle
            w.uvar(told.size.toLong())
            for (t in told) { w.int(t.year); w.int(t.month); w.int(t.kind); w.int(t.about) }
            if (version >= 27) for (c in companies) w.bytes(c.insignia)
            // Which ice roads were open at the last roads' day, so a copy doesn't drop every route on its first.
            if (version >= 28) { val open = iceRoadsOpen; w.bool(open != null); if (open != null) w.bytes(ByteArray(open.size) { if (open[it]) 1 else 0 }) }
            if (version >= 29) {
                for (t in towns) { w.int(t.mailThisMonth); w.int(t.mailLastMonth); cargoInts(t.delivered); cargoInts(t.deliveredLastMonth) }
                w.uvar(goals.size.toLong())
                for (g in goals) {
                    w.int(g.kind); w.long(g.amount); w.int(g.deadline); w.int(g.cargo); w.int(g.town); w.int(g.town2); w.int(g.industry); w.int(g.from)
                    w.int(g.status); w.int(g.by); w.int(g.doneYear); w.int(g.doneMonth)
                    for (v in g.count) w.long(v)
                }
            }
            if (version >= 30) {
                w.bool(editor && !asScenario)
                val s = scenario
                w.bool(s != null)
                if (s != null) { w.string(s.title); w.string(s.intro); w.long(s.money); w.long(s.loan); w.int(s.win); w.string(s.chapter); w.int(s.outcome) }
            }
            if (version >= 31) {
                // When each vehicle that found no depot for a service looks again.
                for (t in trains) if (t != null) w.long(t.noDepotUntil)
                for (v in roadVehicles) if (v != null) w.long(v.noDepotUntil)
                for (v in ships) if (v != null) w.long(v.noDepotUntil)
            }
            if (version >= 32) {
                // The money each company was set up with, which its value leaves out.
                val start = if (asScenario) scenario else null
                for (c in companies) w.long(if (start != null && human(c.id) && !c.gone) start.money else c.founded)
            }
            if (version >= 33) {
                // Track and roads as counted for upkeep on the last calendar day, so a copy pays what this one would.
                val counted = upkeepCounted && !asScenario
                w.bool(counted)
                if (counted) for (c in companies) { w.int(c.trackTiles); w.long(c.roadUpkeep) }
            }
            if (version >= 38) {
                val log = crashes
                w.int(log.first)
                w.uvar(log.list.size.toLong())
                for (c in log.list) {
                    w.uvar(c.vehicles.size.toLong())
                    for (v in c.vehicles) { w.int(v.kind); w.int(v.id); w.int(v.owner); w.string(v.name) }
                    w.int(c.tile); w.int(c.town); w.int(c.lost)
                }
            }
            if (version >= 40) {
                for (c in companies) { w.bool(c.autorenew); w.int(c.renewMonths); w.long(c.renewFloor) }
                for (list in listOf<List<Carrier?>>(trains, roadVehicles, ships, aircraft)) for (v in list) if (v != null) { w.int(v.renewAsked); w.bool(v.renewFailed) }
            }
            if (version >= 54) {
                for (list in listOf<List<Carrier?>>(trains, roadVehicles, ships, aircraft)) for (v in list) if (v != null) w.bool(v.renewOff)
            }
            if (version >= 44) {
                for (c in companies) for (backup in c.orderBackups) {
                    w.bool(backup != null)
                    if (backup != null) { w.ints(backup.orders.toIntArray()); w.int(backup.gap); w.int(backup.shared) }
                }
            }
            if (version >= 45) {
                for (c in companies) for (groups in c.groups) {
                    w.int(groups.size)
                    for (group in groups) { w.int(group.id); w.string(group.name) }
                }
            }
            if (version >= 59) {
                for (times in listOf(linkTimes, linkCosts)) {
                    w.uvar(times.size.toLong())
                    for (k in times.keys.sorted()) { w.long(k); w.int(times.getValue(k)) }
                }
                for (list in listOf<List<Carrier?>>(trains, roadVehicles, ships, aircraft)) for (v in list) if (v != null) { w.int(v.leftFrom); w.long(v.leftAt) }
            }
            if (version >= 60) {
                if (version >= 64) w.uvar(kinds.toLong())
                w.uvar(linkStats.size.toLong())
                for (k in linkStats.keys.sorted()) {
                    w.long(k)
                    val l = linkStats.getValue(k)
                    for (m in listOf(l.month, l.last)) {
                        w.int(m.departures)
                        for (c in 0 until kinds) { w.int(m.capacity[c]); w.int(m.load[c]) }
                        w.long(m.lost)
                        w.int(m.runs)
                    }
                }
                for (st in stations) if (st != null) for (c in 0 until kinds) {
                    w.long(st.waitedTicks[c]); w.int(st.boarded[c]); w.int(st.gaveUp[c])
                    w.long(st.waitedLastMonth[c]); w.int(st.boardedLastMonth[c]); w.int(st.gaveUpLastMonth[c])
                }
                for (list in listOf<List<Carrier?>>(trains, roadVehicles, ships, aircraft)) for (v in list) if (v != null) w.int(v.heldTicks)
            }
            if (version >= 61) {
                w.uvar(services.size.toLong())
                for (k in services.keys.sorted()) {
                    val s = services.getValue(k)
                    w.int(s.kind); w.int(s.shared); w.int(s.owner); w.string(s.name); w.bool(s.timetabled)
                    w.ints(s.orders); w.ints(s.planTravel); w.ints(s.planWait); w.ints(s.measuredTravel); w.ints(s.measuredWait)
                    if (version >= 62) {
                        w.bool(s.spaced)
                        for (a in listOf(s.lastLeft, s.lastReached)) { w.uvar(a.size.toLong()); for (x in a) w.long(x) }
                        w.uvar(s.connections.size.toLong())
                        for (c in s.connections) { w.int(c.order); w.int(c.other); w.int(c.most); w.int(c.made); w.int(c.missed); w.int(c.madeLast); w.int(c.missedLast) }
                    }
                }
                for (list in listOf<List<Carrier?>>(trains, roadVehicles, ships, aircraft)) for (v in list) if (v != null) {
                    w.int(v.orderLeft); w.long(v.orderLeftAt); w.long(v.orderReachedAt); w.int(v.late)
                }
            }
            if (version >= 62) for (c in companies) {
                for (x in c.values) w.int(x)
                for (n in c.valueNames) w.string(n)
            }
            if (version >= 63) {
                for (c in companies) {
                    w.bool(c.upgrade)
                    w.uvar(c.upgrades.size.toLong())
                    for (u in c.upgrades) { w.int(u.kind); w.int(u.from); w.int(u.to); w.int(u.group) }
                }
                for (list in listOf<List<Carrier?>>(trains, roadVehicles, ships, aircraft)) for (v in list) if (v != null) { w.int(v.upgradeWhy); w.bool(v.upgradeTold) }
            }
            if (version >= 67) {
                for (map in listOf(priorityTrack, priorityRoad)) {
                    val keys = map.keys.sorted()
                    w.ints(keys.toIntArray()); w.ints(keys.map { map.getValue(it) }.toIntArray())
                }
                for (c in companies) w.long(c.priorityOwed)
                for (t in trains) if (t != null) w.int(t.dugDays)
                // Warnings standing, so a copy doesn't tell them again.
                val keys = warned.keys.sorted()
                w.uvar(keys.size.toLong())
                for (k in keys) { w.long(k); w.int(warned.getValue(k)) }
            }
            if (version >= 68) {
                for (st in stations) if (st != null) w.int(st.service)
                for (trips in listOf(tripsMonth, tripsLast)) {
                    val keys = trips.keys.sorted()
                    w.uvar(keys.size.toLong())
                    for (k in keys) { w.long(k); w.int(trips.getValue(k)) }
                }
                w.uvar(demand.size.toLong())
                for (d in demand) { w.int(d.townA); w.int(d.townB); w.int(d.potential); w.int(d.carried); w.bool(d.served) }
            }
            if (version >= 69) {
                for (ind in industries) { cargoInts(ind.store); cargoInts(ind.stock); cargoInts(ind.broughtBy); cargoInts(ind.broughtByLast); w.int(ind.work) }
                w.uvar(contracts.size.toLong())
                for (k in contracts) {
                    w.int(k.cargo); w.int(k.industry); w.int(k.town); w.int(k.amount); w.int(k.months); w.int(k.season); w.int(k.until); w.long(k.reward); w.long(k.penalty)
                    w.int(k.status); w.int(k.company); w.int(k.offerUntil); w.int(k.count); w.int(k.lastCount); w.int(k.met); w.int(k.misses); w.bool(k.started)
                    if (version >= 80) { w.int(k.raceUntil); w.uvar(k.racers.size.toLong()); for (a in k.racers) { w.int(a.company); w.int(a.count) } }
                }
            }
            if (version >= 70) {
                for (st in stations) if (st != null) w.int(st.equipment)
                for (c in companies) w.uvar(c.handlingOwed.coerceIn(0, 99))
                for (flows in listOf(flowsMonth, flowsLast)) {
                    val keys = flows.keys.sorted()
                    w.uvar(keys.size.toLong())
                    for (k in keys) { w.long(k); for (x in flows.getValue(k)) w.uvar(x.coerceAtLeast(0)) }
                }
            }
            if (version >= 72) for (list in listOf<List<Carrier?>>(trains, roadVehicles, ships, aircraft)) for (v in list) if (v != null) {
                w.int(v.charge); w.int(v.chargeTile)
            }
            if (version >= 73) {
                val tiles = guideway.indices.filter { guideway[it] && track[it].toInt() != 0 }
                w.uvar(tiles.size.toLong())
                for (i in tiles) w.int(i)
            }
            if (version >= 74) {
                val tiles = tube.indices.filter { tube[it] && track[it].toInt() != 0 }
                w.uvar(tiles.size.toLong())
                for (i in tiles) w.int(i)
            }
            if (version >= 76) for (ind in industries) w.uvar(ind.closing.toLong())
            if (version >= 78) writeRecords(w, world, asScenario)
            if (version >= 80) { for (c in companies) w.string(c.owner); w.int(rivalNewsOn) }
        }
        w.flush()
        val body = packer.finish()
        val out = ByteWriter(body.size + 16)
        for (b in MAGIC) out.byte(b.toInt())
        out.int(version)
        if (version >= 30) {
            // The scenario's title, intro and start year ahead of the packed body, for [heading].
            val s = world.scenario
            out.bool(s != null)
            if (s != null) { out.string(s.title); out.string(s.intro); out.int(world.settings.startYear) }
        }
        out.bytes(body)
        return out.toByteArray()
    }

    /** A scenario's title, intro and start year, as [heading] reads them. */
    class Heading(val title: String, val intro: String, val startYear: Int)

    /** The title, intro and start year of the scenario in a save, without unpacking the rest; null if it isn't one or can't be read. */
    fun heading(data: ByteArray): Heading? = try {
        val r = ByteReader(data)
        for (b in MAGIC) if (r.byte() != (b.toInt() and 0xff)) throw BadData("not an Interchange save")
        val version = r.int()
        if (version < 30 || version > VERSION || !r.bool()) null
        else Heading(r.string().take(Scenario.TITLE_MOST), r.string().take(Scenario.INTRO_MOST), r.int())
    } catch (e: Exception) {
        null
    }

    /** The packs a save needs, as named in it, without reading the rest. */
    fun packs(data: ByteArray): List<PackRef> {
        val (version, r) = body(data)
        try {
            readSettings(version, r)
            return readPacks(version, r)
        } finally {
            r.close()
        }
    }

    /** A save's map width and height, read from the start of its packed body without the rest. */
    fun mapSize(data: ByteArray): Pair<Int, Int> {
        val (_, r) = body(data)
        try {
            return r.int() to r.int()
        } finally {
            r.close()
        }
    }

    /**
     * Reads a world, finding the packs it needs with [find]: the pack with that
     * id at that version or newer, or null if it hasn't got one.
     */
    fun read(data: ByteArray, find: (PackRef) -> Pack? = ::basePack): World {
        val (version, r) = body(data)
        try {
            val world = read(version, r, find)
            // The rest of the packed body read through, so a damaged checksum at its end is refused too.
            r.close(check = true)
            return world
        } finally {
            r.close()
        }
    }

    private fun read(version: Int, r: ByteReader, find: (PackRef) -> Pack?): World {
        val settings = readSettings(version, r)
        val refs = readPacks(version, r)
        val found = refs.map { find(it) }
        val missing = refs.filterIndexed { i, _ -> found[i] == null }
        if (missing.isNotEmpty()) throw MissingPacks(missing)
        val roster = try {
            Roster.build(found.map { it!! })
        } catch (e: BadPack) {
            throw BadData(e.problems.first())
        }
        // Each saved vehicle's place in this roster.
        val keys = if (version < 2) Roster.BASE.engines.map { it.key } else List(r.uvar().toInt().also { if (it > 65536) throw BadData("too many vehicles") }) { r.string() }
        val ids = roster.engines.associate { it.key to it.id }
        val remap = IntArray(keys.size) { ids[keys[it]] ?: throw BadData("${keys[it]} is no longer in its pack") }
        fun vehicle(n: Int) = remap.getOrNull(n) ?: throw BadData("a train of an unknown vehicle")
        val houseIds = roster.houses.associate { it.key to it.id }
        val houseRemap = if (version < 3) IntArray(0) else {
            val keys = List(r.uvar().toInt().also { if (it > 4095) throw BadData("too many buildings") }) { r.string() }
            IntArray(keys.size) { houseIds[keys[it]] ?: throw BadData("${keys[it]} is no longer in its pack") }
        }
        // Cargo ids can't be remapped, so the packs have to give the same cargo in the same order.
        var savedCargo = Cargo.COUNT
        if (version >= 64) {
            val n = r.uvar()
            if (n !in 0..minOf(r.left.toLong(), Cargo.MAX.toLong())) throw BadData("too many kinds of cargo")
            val saved = List(n.toInt()) { r.string() }
            savedCargo = saved.size
            // A game saved without the future cargo takes them on with future transport on; they come last, so nothing moves.
            val now = roster.cargo.keys.take(roster.cargoCount(settings.future))
            val before = roster.cargo.keys.take(roster.cargoCount(false))
            if (saved != now && !(settings.future && saved == before)) throw BadData("this game's packs give different cargo now: saved with ${saved.joinToString()}, the packs give ${roster.cargo.keys.joinToString()}")
        }
        val world = World(settings, roster, generate = false)
        // Each saved industry kind's place in this roster, from version 7.
        var kindRemap = IntArray(0)
        with(world) {
            tick = r.long()
            rng.state = r.long()
            companies.clear()
            repeat(r.uvar().toInt()) {
                val c = Company(r.int(), r.string(), r.long()).also { it.runningOwed = r.long() }
                if (version >= 8) {
                    c.loan = r.long(); c.monthIn = r.long(); c.monthOut = r.long()
                    // Upkeep was booked from version 14.
                    val books = if (version >= 70) Books.COUNT else if (version >= 67) 8 else if (version >= 14) 7 else 6
                    for (k in 0 until books) c.thisYear[k] = r.long()
                    for (k in 0 until books) c.lastYear[k] = r.long()
                    // Upkeep owed is in tenths of a cent from version 33, cents before.
                    if (version >= 14) { c.upkeep = r.int(); c.upkeepOwed = r.long() * if (version >= 33) 1 else 10 }
                    repeat(r.uvar().toInt().also { if (it > HISTORY_MONTHS) throw BadData("too long a history") }) { c.history += LongArray(3) { r.long() } }
                }
                if (version >= 23) { c.trouble = r.int(); c.gone = r.bool() }
                companies += c
            }
            if (version >= 8) { costScale = r.long(); payScale = r.long() }
            fill(corners, r.bytes()); fill(ground, r.bytes()); fill(trees, r.bytes()); fill(track, r.bytes()); fill(owner, r.bytes())
            repeat(r.uvar().toInt()) { id ->
                if (!r.bool()) { stations += null; return@repeat }
                val s = Station(id, r.int(), r.string(), r.int(), r.int(), if (version >= 12) r.bool() else false)
                for (tile in r.ints()) { s.tiles += tile; stationTiles[tile] = id }
                if (version >= 16) for (tile in r.ints()) { s.stops += tile; roadStops[tile] = id }
                if (version >= 17) { s.docks += r.ints().toList(); s.aero += r.ints().toList() }
                // Station buildings from version 47; older stations get one when next extended.
                if (version >= 47) {
                    s.building = r.int(); s.buildingYear = r.int(); s.buildingFacing = r.int() and 3
                    if (s.building !in 0 until width * height) { s.building = -1; s.buildingYear = 0; s.buildingFacing = 0 } else stationBuildings[s.building] = id
                }
                when {
                    version >= 5 -> readCargo(r, s.cargo, version, cargoCount)
                    // Before journeys, what waited could go anywhere.
                    version == 4 -> r.ints().forEachIndexed { c, n -> if (c < cargoCount && n > 0) s.cargo[c] += Packet(-1, id, n, 0) }
                }
                if (version >= 6) {
                    r.ints().let { a -> a.copyInto(s.rating, endIndex = minOf(a.size, Cargo.MAX)) }
                    // Version 6 had passengers and mail only, and no count.
                    val calls = if (version >= 7) r.uvar().toInt().also { if (it > 64) throw BadData("too many kinds of cargo") } else 2
                    for (c in 0 until calls) r.long().let { v -> if (c < Cargo.MAX) s.lastCall[c] = v }
                    r.ints().let { a -> a.copyInto(s.lastSpeed, endIndex = minOf(a.size, Cargo.MAX)) }
                }
                stations += s
            }
            repeat(r.uvar().toInt()) { id ->
                if (!r.bool()) { depots += null; return@repeat }
                val d = Depot(id, r.int(), r.int(), r.int(), when {
                    version >= 17 -> r.int()
                    version >= 16 -> if (r.bool()) Depots.ROAD else Depots.RAIL
                    else -> Depots.RAIL
                })
                if (version >= 48) d.built = r.int()
                depotTiles[d.tile] = id
                depots += d
            }
            repeat(r.uvar().toInt()) { signals[r.int()] = r.int() }
            repeat(r.uvar().toInt()) { id ->
                if (!r.bool()) { trains += null; return@repeat }
                val owner = r.int()
                val engine = vehicle(r.int())
                val wagon = vehicle(r.int())
                val wagons = r.int()
                val depot = r.int()
                val t = Train(roster, id, owner, engine, wagon, wagons, depot, if (version >= 7) r.int() else -1)
                t.name = r.string()
                if (version >= 41) t.number = r.int()
                t.inDepot = r.bool(); t.running = r.bool(); t.waiting = r.int()
                // Before bridges a step had no level and its tile one bit lower.
                fun stepOf(v: Int) = if (version >= 13) v else ((v ushr 5) shl 6) or (v and 31)
                t.steps += r.ints().map(::stepOf); t.nose = r.int(); t.speed = r.int()
                t.orders += r.ints().toList(); t.order = r.int(); t.toDepot = r.bool()
                t.route = if (r.bool()) r.ints().map(::stepOf).toIntArray() else null
                t.routeAt = r.int(); t.turnRound = r.bool(); t.lostUntil = r.long()
                if (version >= 5) {
                    readCargo(r, t.cargo, version, cargoCount)
                    t.profitThisYear = r.long(); t.profitLastYear = r.long()
                    if (version >= 9) t.shared = r.int()
                    if (version >= 11) {
                        t.built = r.int(); t.serviced = r.int(); t.reliability = r.int(); t.breakdowns = r.int(); t.brokenFor = r.int()
                        t.servicing = r.bool(); t.service = r.bool()
                        if (version >= 28) t.snowbound = r.bool()
                        if (version >= 37) { t.headOn = r.int(); t.stuck = r.bool(); t.held = r.bool() }
                        if (version >= 38) { t.wreckedFor = r.int(); t.signalled = r.bool() }
                        if (version >= 43) { t.gap = r.int(); t.departed = r.long() }
                        if (version >= 45) t.group = r.int()
                        if (version >= 46) {
                            val cars = readFormation(r).map { it.copy(model = vehicle(it.model)) }
                            if (!validTrainFormation(roster, cars)) throw BadData("invalid train formation")
                            t.setFormation(cars)
                        }
                        if (version >= 49) { t.aside = r.int(); t.asideTicks = r.int() }
                        if (version >= 56) t.turnIn = r.int()
                        if (version >= 57) t.leave = r.int()
                    } else {
                        t.built = (tick / Calendar.TICKS_PER_DAY).toInt()
                        t.serviced = t.built
                        t.reliability = t.engineInfo.reliability * 100
                    }
                } else if (version == 4) {
                    val load = r.ints()
                    val at = r.ints()
                    val since = LongArray(load.size) { r.long() }
                    for (c in load.indices) if (c < cargoCount && load[c] > 0) t.cargo[c] += Packet(-1, at.getOrElse(c) { -1 }, load[c], since[c], 0, at.getOrElse(c) { -1 })
                    t.profitThisYear = r.long(); t.profitLastYear = r.long()
                }
                trains += t
            }
            if (version < 41) giveFleetNumbers(trains, { it.owner }, { it.number }) { v, n -> v.number = n }
            if (version >= 3) {
                repeat(r.uvar().toInt()) { id ->
                    val t = Town(id, r.string(), r.int(), r.int(), r.int(), if (version >= 4) r.bool() else false)
                    t.population = r.int(); t.houses = r.int(); t.growIn = r.int()
                    if (version >= 4) { t.servedThisMonth = r.int(); t.servedLastMonth = r.int() }
                    if (version >= 6) r.ints().let { a -> a.copyInto(t.approval, endIndex = minOf(a.size, MAX_COMPANIES)) }
                    if (version >= 21) {
                        t.roadWorks = r.int(); t.funded = r.int(); t.exclusive = r.int(); t.exclusiveDays = r.int()
                        r.ints().let { a -> a.copyInto(t.statue, endIndex = minOf(a.size, MAX_COMPANIES)) }
                    }
                    towns += t
                }
                fill(road, r.bytes())
                val h = r.shorts()
                if (h.size != house.size) throw BadData("a map layer is the wrong size")
                for (k in h.indices) {
                    val v = h[k].toInt()
                    if (v == 0) continue
                    val n = houseRemap.getOrNull(houseOf(v)) ?: throw BadData("a building of an unknown kind")
                    house[k] = packHouse(n, houseFacing(v)).toShort()
                }
                fillShorts(houseYear, r.shorts()); fillShorts(townOf, r.shorts())
            }
            if (version >= 7) {
                val kindIds = roster.industries.associate { it.key to it.id }
                val kinds = List(r.uvar().toInt().also { if (it > 4095) throw BadData("too many kinds of industry") }) { r.string() }
                kindRemap = IntArray(kinds.size) { kindIds[kinds[it]] ?: throw BadData("${kinds[it]} is no longer in its pack") }
                repeat(r.uvar().toInt()) { id ->
                    val kind = kindRemap.getOrNull(r.int()) ?: throw BadData("an industry of an unknown kind")
                    val ind = Industry(id, kind, r.int(), r.int(), r.int(), r.int())
                    ind.level = r.int(); ind.brought = r.int()
                    fun into(a: IntArray) = r.ints().let { v -> v.copyInto(a, endIndex = minOf(v.size, Cargo.MAX)) }
                    into(ind.made); into(ind.madeLastMonth); into(ind.moved); into(ind.movedLastMonth)
                    ind.broughtThisMonth = r.int(); ind.broughtLastMonth = r.int(); ind.closed = r.bool()
                    industries += ind
                }
                fillShorts(industryOf, r.shorts())
            }
            if (version >= 13) repeat(r.uvar().toInt().also { if (it > 1_000_000) throw BadData("too many bridges") }) { id ->
                if (!r.bool()) { spans += null; return@repeat }
                val s = Span(id, r.int(), r.bool(), r.int(), r.int(), r.int(), r.int(), r.int(), r.int())
                s.wired = r.bool()
                if (version >= 79) s.roadKind = r.int()
                if (!inside(s.x0, s.y0) || !inside(s.x1, s.y1) || s.length < 0) throw BadData("a bridge off the map")
                spans += s
                spanHeads[index(s.x0, s.y0)] = id
                spanHeads[index(s.x1, s.y1)] = id
                val dx = (s.x1 - s.x0).coerceIn(-1, 1)
                val dy = (s.y1 - s.y0).coerceIn(-1, 1)
                for (k in 1..s.length) deck[index(s.x0 + dx * k, s.y0 + dy * k)] = id
            }
            if (version >= 13) fill(wires, r.bytes())
            if (version >= 14) {
                fill(condition, r.bytes()); fill(fire, r.bytes())
                for (m in listOf(kinks, closed)) repeat(r.uvar().toInt().also { if (it > 10_000_000) throw BadData("too many closures") }) { m[r.int()] = r.int() }
            }
            if (version >= 15) {
                fences += r.ints().toList()
                val shedList = r.ints()
                sheds += shedList.toList()
                if (version >= 48) r.ints().forEachIndexed { k, y -> if (y > 0 && k < shedList.size) shedYears[shedList[k]] = y }
            }
            if (version >= 16) {
                fill(roadKind, r.bytes()); fill(roadOwner, r.bytes()); saltDepots += r.ints().toList()
                repeat(r.uvar().toInt().also { if (it > 1_000_000) throw BadData("too many road vehicles") }) { id ->
                    if (!r.bool()) { roadVehicles += null; return@repeat }
                    val owner = r.int()
                    val model = vehicle(r.int())
                    val v = RoadVehicle(roster, id, owner, model, r.int(), r.int())
                    v.name = r.string()
                    if (version >= 41) v.number = r.int()
                    if (version >= 42) v.shared = r.int()
                    if (version >= 43) { v.gap = r.int(); v.departed = r.long() }
                    if (version >= 45) v.group = r.int()
                    v.inDepot = r.bool(); v.running = r.bool(); v.waiting = r.int(); v.at = r.int(); v.along = r.int(); v.speed = r.int()
                    if (version in 79..80) v.at = roadStepFrom80(v.at)
                    // Turning round on the road was 8 * FIX long before 52.
                    if (version < 52 && roadStepEntry(v.at) == roadStepExit(v.at) && !depotTiles.containsKey(roadStepTile(v.at))) {
                        v.along = (v.along.coerceIn(0, 8 * FIX).toLong() * U_TURN_LENGTH / (8 * FIX)).toInt()
                    }
                    readCargo(r, v.cargo, version, cargoCount); v.profitThisYear = r.long(); v.profitLastYear = r.long()
                    v.orders += r.ints().toList(); v.order = r.int(); v.toDepot = r.bool()
                    v.route = if (r.bool()) r.ints() else null
                    if (version in 79..80) v.route?.let { a -> for (k in a.indices) a[k] = roadStepFrom80(a[k]) }
                    v.routeAt = r.int(); v.lostUntil = r.long(); v.built = r.int(); v.serviced = r.int(); v.reliability = r.int(); v.breakdowns = r.int(); v.brokenFor = r.int()
                    v.servicing = r.bool(); v.service = r.bool(); v.tires = r.int(); v.seasonalTires = r.bool(); v.slid = r.bool()
                    if (version >= 39) v.wreckedFor = r.int()
                    if (version >= 57) v.leave = r.int()
                    roadVehicles += v
                }
                if (version < 41) giveFleetNumbers(roadVehicles, { it.owner }, { it.number }) { v, n -> v.number = n }
            } else {
                // Before company roads, a town's paved road was paved and the rest dirt.
                for (i in road.indices) if (road[i].toInt() and PAVED != 0) roadKind[i] = Surface.PAVED.toByte()
            }
            if (version >= 12) repeat(r.uvar().toInt().also { if (it > 10_000_000) throw BadData("too many held pieces") }) { reserved[r.int()] = r.int() }
            if (version >= 10) {
                val wx = weather
                fill(wx.snow, r.bytes()); fill(wx.ice, r.bytes()); fill(wx.wet, r.bytes()); fill(wx.frost, r.bytes())
                wx.anomaly = r.int(); wx.recent = r.int(); wx.windFrom = r.int(); wx.wind = r.int()
                repeat(r.uvar().toInt().also { if (it > 4096) throw BadData("too many weather fronts") }) {
                    wx.fronts += Front(r.int(), r.int(), r.int(), r.int(), r.int(), r.int(), r.int(), r.int(), r.int(), r.bool())
                }
            }
            if (version >= 17) readWaterAndAir(r, this, ::vehicle, version)
            if (version >= 19) repeat(r.uvar().toInt().also { if (it > NewGame.MOST_RIVALS) throw BadData("too many rivals") }) {
                val rv = Rival(r.int(), r.int())
                // Before 34 it thought on calendar days and never tried a pair again.
                rv.thinkOn = r.int().let { if (version >= 34) it else it * settings.dayLength }
                repeat(r.uvar().toInt().also { if (it > 1000) throw BadData("too many routes") }) {
                    val a = r.int(); val b = r.int(); val depot = r.int(); val townA = r.int(); val townB = r.int(); val cargo = r.int()
                    val rail = version >= 20 && r.bool()
                    val loops = ArrayList<Int>()
                    if (version >= 35) repeat(r.uvar().toInt().also { if (it > 100) throw BadData("too many loops") }) { loops += r.int() }
                    val craft = if (version >= 66) r.int().also { if (it !in RivalRoute.ROAD..RivalRoute.AIR || rail && it != RivalRoute.ROAD) throw BadData("bad rival route") } else RivalRoute.ROAD
                    val route = RivalRoute(a, b, depot, townA, townB, cargo, rail, craft)
                    route.loops += loops
                    rv.routes += route
                }
                repeat(r.uvar().toInt().also { if (it > 100_000) throw BadData("too many tried pairs") }) { rv.failed[r.long()] = if (version >= 34) r.int() else 0 }
                if (version >= 50) repeat(r.uvar().toInt().also { if (it > 1_000_000) throw BadData("too many standing vehicles") }) { rv.stood[r.int()] = r.int() }
                if (version >= 51) repeat(r.uvar().toInt().also { if (it > 100_000) throw BadData("too many held routes") }) { rv.held[r.long()] = r.int() }
                if (version >= 58 && r.bool()) rv.job = readRailJob(r)
                if (version >= 66) {
                    rv.style = r.int().also { if (it !in 0 until RivalStyle.COUNT) throw BadData("bad rival style") }
                    rv.borrow = r.int().also { if (it !in 0..2) throw BadData("bad rival ways") }
                    rv.far = r.int().also { if (it !in 0..2) throw BadData("bad rival ways") }
                    rv.freight = r.bool()
                    if (r.bool()) rv.shipJob = readShipJob(r)
                }
                // Before 80 no feelings, and an owner is named after the others are loaded.
                if (version >= 80) {
                    val f = rv.feelings
                    f.told = r.uvar().toInt() and (1 shl MAX_COMPANIES) - 1
                    for (k in f.feel.indices) {
                        f.feel[k] = r.int().coerceIn(-FEEL_MOST, FEEL_MOST); f.why[k] = r.int().coerceIn(0, Why.COUNT - 1)
                        f.about[k] = r.int(); f.weight[k] = r.int().coerceIn(0, FEEL_MOST)
                    }
                }
                rivals += rv
            }
            if (version >= 22) repeat(r.uvar().toInt().also { if (it > 100_000) throw BadData("too many subsidies") }) {
                subsidies += Subsidy(r.int(), r.int(), r.int(), r.bool()).also { it.company = r.int(); it.months = r.int() }
            }
            if (version >= 24) chronicle = List(r.uvar().toInt().also { if (it > CHRONICLE_MOST) throw BadData("too long a chronicle") }) {
                val year = r.int(); val month = r.int(); val kind = r.int(); val about = r.int()
                // Stories about an industry kind or a vehicle follow the packs' ids; out of range keeps the saved id.
                val mapped = when (kind) {
                    News.PROSPECTING_FAILED -> kindRemap.getOrNull(about) ?: about
                    News.NEW_VEHICLE -> remap.getOrNull(about) ?: about
                    else -> about
                }
                Story(year, month, kind, mapped)
            }
            // Before version 27 there were no insignia: each company is given one, in order.
            if (version >= 27) for (c in companies) c.insignia = r.bytes().also { if (!Insignia.valid(it)) throw BadData("a bad insignia") }
            else for (c in companies) giveInsignia(c)
            if (version >= 28 && r.bool()) iceRoadsOpen = r.bytes().let { b -> BooleanArray(b.size) { b[it].toInt() != 0 } }
            // Before version 29 there were no goals, and towns kept no tallies of mail and deliveries.
            if (version >= 29) {
                for (t in towns) {
                    t.mailThisMonth = r.int(); t.mailLastMonth = r.int()
                    for (into in listOf(t.delivered, t.deliveredLastMonth)) r.ints().let { a -> a.copyInto(into, endIndex = minOf(a.size, Cargo.MAX)) }
                }
                repeat(r.uvar().toInt().also { if (it > 1000) throw BadData("too many goals") }) {
                    val kind = r.int().also { if (it !in 0 until Goal.KINDS) throw BadData("a goal of an unknown kind") }
                    val g = Goal(kind, r.long(), r.int(), cargo = r.int(), town = r.int(), town2 = r.int(), industry = r.int(), from = r.int())
                    g.status = r.int(); g.by = r.int(); g.doneYear = r.int(); g.doneMonth = r.int()
                    for (k in g.count.indices) g.count[k] = r.long()
                    goals += g
                }
            }
            if (version >= 30) {
                editor = r.bool()
                if (r.bool()) {
                    val s = Scenario(r.string().take(Scenario.TITLE_MOST), r.string().take(Scenario.INTRO_MOST), r.long(), r.long(), r.int(), r.string().take(Scenario.CHAPTER_MOST))
                    s.outcome = r.int()
                    scenario = s
                }
            }
            if (version >= 31) {
                for (t in trains) if (t != null) t.noDepotUntil = r.long()
                for (v in roadVehicles) if (v != null) v.noDepotUntil = r.long()
                for (v in ships) if (v != null) v.noDepotUntil = r.long()
            }
            if (version >= 32) for (c in companies) c.founded = r.long()
            // Before that every company began with the bank's $250,000, before inflation, or a player with the scenario's money.
            // One restarted after going under got that with inflation, which isn't known now, so it's taken as $250,000 too.
            else for (c in companies) c.founded = if (human(c.id)) scenario?.money ?: Prices.START_MONEY else Prices.START_MONEY
            // Older saves count track and roads afresh on the first work day.
            if (version >= 33 && r.bool()) {
                upkeepCounted = true
                for (c in companies) { c.trackTiles = r.int(); c.roadUpkeep = r.long() }
            }
            if (version >= 38) {
                val first = r.int()
                val list = List(r.uvar().toInt().also { if (it > CRASHES_MOST) throw BadData("too many crashes") }) {
                    val vehicles = List(r.uvar().toInt().also { if (it > 1000) throw BadData("too many in a crash") }) { CrashVehicle(r.int(), r.int(), r.int(), r.string()) }
                    Crash(vehicles, r.int(), r.int(), r.int())
                }
                crashes = CrashLog(first, list)
            }
            // Before 40 there was no autorenew: every company has it on.
            if (version < 40) for (c in companies) c.autorenew = true
            if (version >= 40) {
                for (c in companies) { c.autorenew = r.bool(); c.renewMonths = r.int().coerceIn(-12, 12); c.renewFloor = r.long().coerceAtLeast(0) }
                for (list in listOf<List<Carrier?>>(trains, roadVehicles, ships, aircraft)) for (v in list) if (v != null) { v.renewAsked = r.int(); v.renewFailed = r.bool() }
            }
            if (version >= 54) {
                for (list in listOf<List<Carrier?>>(trains, roadVehicles, ships, aircraft)) for (v in list) if (v != null) v.renewOff = r.bool()
            }
            if (version >= 44) {
                for (c in companies) for (kind in c.orderBackups.indices) {
                    if (r.bool()) c.orderBackups[kind] = OrderBackup(ArrayList(r.ints().toList()), r.int(), r.int())
                }
            }
            if (version >= 45) {
                for (c in companies) for (groups in c.groups) {
                    repeat(r.int().also { if (it !in 0..1_000_000) throw BadData("too many groups") }) {
                        groups += VehicleGroup(r.int(), r.string())
                    }
                }
            }
            // Before 59 no link was timed: they go by estimates until vehicles have run them.
            if (version >= 59) {
                // Each link is two stations and at least two bytes.
                val most = minOf(r.left / 2L, stations.size.toLong() * stations.size)
                for (times in listOf(linkTimes, linkCosts)) {
                    val n = r.uvar()
                    if (n !in 0..most) throw BadData("too many link times")
                    repeat(n.toInt()) { times[r.long()] = r.int().coerceIn(1, MAX_LINK_TICKS) }
                }
                for (list in listOf<List<Carrier?>>(trains, roadVehicles, ships, aircraft)) for (v in list) if (v != null) { v.leftFrom = r.int(); v.leftAt = r.long() }
            }
            // Before 60 no stats were kept: links and stations start with none.
            if (version >= 60) {
                val kinds = if (version >= 64) r.uvar().also { if (it != savedCargo.toLong()) throw BadData("bad cargo stats") }.toInt() else Cargo.COUNT
                // Each link's stats take well over eight bytes.
                val n = r.uvar()
                if (n !in 0..minOf(r.left / 8L, stations.size.toLong() * stations.size)) throw BadData("too many link stats")
                repeat(n.toInt()) {
                    val l = LinkStats()
                    linkStats[r.long()] = l
                    for (m in listOf(l.month, l.last)) {
                        m.departures = r.int().coerceAtLeast(0)
                        for (c in 0 until kinds) { m.capacity[c] = r.int().coerceAtLeast(0); m.load[c] = r.int().coerceAtLeast(0) }
                        m.lost = r.long().coerceAtLeast(0)
                        m.runs = r.int().coerceAtLeast(0)
                    }
                }
                for (st in stations) if (st != null) for (c in 0 until kinds) {
                    st.waitedTicks[c] = r.long().coerceAtLeast(0); st.boarded[c] = r.int().coerceAtLeast(0); st.gaveUp[c] = r.int().coerceAtLeast(0)
                    st.waitedLastMonth[c] = r.long().coerceAtLeast(0); st.boardedLastMonth[c] = r.int().coerceAtLeast(0); st.gaveUpLastMonth[c] = r.int().coerceAtLeast(0)
                }
                for (list in listOf<List<Carrier?>>(trains, roadVehicles, ships, aircraft)) for (v in list) if (v != null) v.heldTicks = r.int().coerceAtLeast(0)
            }
            // Before 61 there were no services: sharing groups start with none, every vehicle on time.
            if (version >= 61) {
                // A service takes well over eight bytes, and there's at most one a vehicle.
                val vehicles = trains.size.toLong() + roadVehicles.size + ships.size + aircraft.size
                val n = r.uvar()
                if (n !in 0..minOf(r.left / 8L, vehicles)) throw BadData("too many services")
                val longest = IntArray(4) { k -> groupVehicles(k).maxOfOrNull { it?.orders?.size ?: 0 } ?: 0 }
                repeat(n.toInt()) {
                    val s = Service(r.int(), r.int(), r.int())
                    if (s.kind !in 0..3 || s.shared !in 0 until (1 shl 28)) throw BadData("bad service")
                    s.name = capName(r.string(), SERVICE_NAME_MOST)
                    s.timetabled = r.bool()
                    // Each order takes a byte at the least in each of its five lists.
                    fun ints(most: Long): IntArray = r.ints(most)
                    s.orders = ints(r.left / 4L)
                    val times = Array(4) { ints(s.orders.size.toLong()) }
                    if (times.any { it.size != s.orders.size }) throw BadData("bad service times")
                    s.planTravel = IntArray(s.orders.size) { times[0][it].coerceIn(0, MAX_LINK_TICKS) }
                    s.planWait = IntArray(s.orders.size) { times[1][it].coerceIn(0, MAX_LINK_TICKS) }
                    s.measuredTravel = IntArray(s.orders.size) { times[2][it].coerceIn(-1, MAX_LINK_TICKS) }
                    s.measuredWait = IntArray(s.orders.size) { times[3][it].coerceIn(-1, MAX_LINK_TICKS) }
                    // Before 62 nothing was spaced or connected.
                    s.lastLeft = LongArray(s.orders.size) { -1 }
                    s.lastReached = LongArray(s.orders.size) { -1 }
                    if (version >= 62) {
                        s.spaced = r.bool()
                        for (a in listOf(s.lastLeft, s.lastReached)) {
                            val k = r.uvar()
                            if (k != a.size.toLong()) throw BadData("bad service departures")
                            for (j in a.indices) a[j] = r.long().coerceIn(-1, tick)
                        }
                        // A connection takes seven bytes at the least.
                        val k = r.uvar()
                        if (k !in 0..minOf(r.left / 7L, CONNECTIONS_MOST.toLong())) throw BadData("too many connections")
                        repeat(k.toInt()) {
                            val c = Connection(r.int(), r.int(), r.int().coerceIn(1, CONNECTION_WAIT_MOST))
                            c.made = r.int().coerceAtLeast(0); c.missed = r.int().coerceAtLeast(0)
                            c.madeLast = r.int().coerceAtLeast(0); c.missedLast = r.int().coerceAtLeast(0)
                            if (c.order in s.orders.indices && c.other != s.key) s.connections += c
                        }
                        s.connections.sortWith(compareBy({ it.order }, { it.other }))
                    }
                    // Its orders are some vehicle's of its kind: one longer than any is left behind.
                    if (s.orders.size <= longest[s.kind]) services[s.key] = s
                }
                for (list in listOf<List<Carrier?>>(trains, roadVehicles, ships, aircraft)) for (v in list) if (v != null) {
                    v.orderLeft = r.int(); v.orderLeftAt = r.long().coerceIn(-1, tick); v.orderReachedAt = r.long().coerceIn(-1, tick); v.late = r.int().coerceIn(-LATE_MOST, LATE_MOST)
                }
                // Connections to a service left behind, or of another company, go.
                for (s in services.values) s.connections.removeAll { services[it.other]?.owner != s.owner }
            }
            // Before 62 every company value was 0 with no name.
            if (version >= 62) for (c in companies) {
                for (j in c.values.indices) c.values[j] = r.int().coerceIn(0, Order.COND_VALUE_MOST)
                for (j in c.valueNames.indices) c.valueNames[j] = capName(r.string(), COMPANY_VALUE_NAME_MOST)
            }
            // Before 63 there were no upgrade rules. A rule naming a model or group not here is dropped.
            if (version >= 63) {
                for (c in companies) {
                    c.upgrade = r.bool()
                    // Each rule takes four bytes at the least.
                    val n = r.uvar()
                    if (n !in 0..r.left / 4L) throw BadData("too many upgrade rules")
                    val rules = List(n.toInt()) {
                        val kind = r.int()
                        val from = remap.getOrNull(r.int()) ?: -1
                        val to = remap.getOrNull(r.int()) ?: -1
                        UpgradeRule(kind, from, to, r.int())
                    }
                    c.upgrades += cleanRules(c, rules)
                }
                for (list in listOf<List<Carrier?>>(trains, roadVehicles, ships, aircraft)) for (v in list) if (v != null) {
                    v.upgradeWhy = r.int().let { if (it in UpgradeWhy.NONE..UpgradeWhy.MOST) it else UpgradeWhy.NONE }
                    v.upgradeTold = r.bool()
                }
            }
            // Before 67 there were no priority tiles.
            if (version >= 67) {
                for (map in listOf(priorityTrack, priorityRoad)) {
                    val keys = r.ints()
                    val owners = r.ints()
                    if (keys.size != owners.size) throw BadData("bad priority tiles")
                    for (k in keys.indices) {
                        if (keys[k] !in 0 until width * height || owners[k] !in 0 until MAX_COMPANIES) throw BadData("bad priority tile")
                        map[keys[k]] = owners[k]
                    }
                }
                for (c in companies) c.priorityOwed = r.long()
                for (t in trains) if (t != null) t.dugDays = r.int().coerceAtLeast(0)
                // Each takes two bytes at the least.
                val n = r.uvar()
                if (n !in 0..r.left / 2L) throw BadData("too many warnings")
                repeat(n.toInt()) { warned[r.long()] = r.int() }
            }
            // Before 68 no service scores, trips or demand: stations go as before until the month turns.
            if (version >= 68) {
                for (st in stations) if (st != null) st.service = r.int().coerceIn(-1, 100)
                for (trips in listOf(tripsMonth, tripsLast)) {
                    // Each takes two bytes at the least.
                    val n = r.uvar()
                    if (n !in 0..minOf(r.left / 2L, stations.size.toLong() * stations.size)) throw BadData("too many trips")
                    repeat(n.toInt()) { trips[r.long()] = r.int().coerceAtLeast(0) }
                }
                val n = r.uvar()
                if (n !in 0..DEMAND_TOP.toLong()) throw BadData("too many demand pairs")
                demand = List(n.toInt()) {
                    val a = r.int()
                    val b = r.int()
                    if (a !in towns.indices || b !in towns.indices) throw BadData("bad demand pair")
                    DemandView(a, b, r.int().coerceAtLeast(0), r.int().coerceAtLeast(0), r.bool())
                }
            }
            // Before 69 no stores, stocks or contracts.
            if (version >= 69) {
                fun into(a: IntArray) = r.ints().let { v -> for (c in 0 until minOf(v.size, Cargo.MAX)) a[c] = v[c].coerceAtLeast(0) }
                for (ind in industries) { into(ind.store); into(ind.stock); into(ind.broughtBy); into(ind.broughtByLast); ind.work = r.int().coerceAtLeast(0) }
                // Each takes seventeen bytes at the least.
                val n = r.uvar()
                if (n !in 0..r.left / 17L) throw BadData("too many contracts")
                repeat(n.toInt()) {
                    val k = Contract(r.int(), r.int(), r.int(), r.int(), r.int(), r.int(), r.int(), r.long(), r.long())
                    if (k.cargo !in 0 until cargoCount || k.industry !in -1 until industries.size || k.town !in -1 until towns.size) throw BadData("bad contract")
                    k.status = r.int().coerceIn(Contract.OFFERED, Contract.RACING); k.company = r.int(); k.offerUntil = r.int()
                    k.count = r.int(); k.lastCount = r.int(); k.met = r.int(); k.misses = r.int(); k.started = r.bool()
                    if (k.status == Contract.RUNNING && k.company !in companies.indices) throw BadData("bad contract")
                    if (version >= 80) {
                        k.raceUntil = r.int()
                        k.racers = List(r.uvar().toInt().also { if (it !in 0..MAX_COMPANIES) throw BadData("too many racers") }) {
                            Racer(r.int().also { if (it !in companies.indices) throw BadData("bad racer") }).also { it.count = r.int() }
                        }
                    }
                    contracts += k
                }
            }
            // Before 70 no equipment or flows.
            if (version >= 70) {
                // Equipment only with handling, and never at a waypoint.
                for (st in stations) if (st != null) st.equipment = r.int().let { if (st.waypoint) 0 else it and equipmentMask(settings) }
                for (c in companies) c.handlingOwed = r.uvar().let { if (settings.handling) it.coerceIn(0, 99) else 0 }
                for (flows in listOf(flowsMonth, flowsLast)) {
                    // Each takes five bytes at the least.
                    val n = r.uvar()
                    if (n !in 0..r.left / 5L) throw BadData("too many flows")
                    repeat(n.toInt()) { flows[r.long()] = LongArray(FLOW_FIELDS) { r.uvar() } }
                }
            }
            // Before 72 no charge kept; with energy off it's kept but plays no part.
            if (version >= 72) for (list in listOf<List<Carrier?>>(trains, roadVehicles, ships, aircraft)) for (v in list) if (v != null) {
                v.charge = r.int().coerceAtLeast(0); v.chargeTile = r.int().coerceIn(-1, width * height - 1)
            }
            // Before 73 no guideway.
            if (version >= 73) {
                val n = r.uvar()
                if (n !in 0..minOf(r.left.toLong(), width.toLong() * height)) throw BadData("too many guideway tiles")
                repeat(n.toInt()) {
                    val i = r.int()
                    if (i !in 0 until width * height || track[i].toInt() == 0) throw BadData("guideway with no track")
                    guideway[i] = true
                }
            }
            // Before 74 no tube.
            if (version >= 74) {
                val n = r.uvar()
                if (n !in 0..minOf(r.left.toLong(), width.toLong() * height)) throw BadData("too many tube tiles")
                repeat(n.toInt()) {
                    val i = r.int()
                    if (i !in 0 until width * height || track[i].toInt() == 0 || guideway[i]) throw BadData("tube with no track")
                    tube[i] = true
                }
            }
            // Before 76 no closings told ahead.
            if (version >= 76) for (ind in industries) ind.closing = r.uvar().toInt().coerceIn(0, CLOSING_NOTICE).let { if (ind.closed) 0 else it }
            if (version >= 78) readRecords(r, world, ::vehicle)
            // Before 80 no owners: each rival gets the one it would have started with.
            if (version >= 80) { for (c in companies) c.owner = capCompanyName(r.string()); rivalNewsOn = r.int() }
            else for (rv in rivals) companies.getOrNull(rv.company)?.owner = ownerName(rv.company, rv.home)
            // A conditional order with a test there isn't or a jump past the end is left out, as are orders past
            // the most a vehicle takes, as a command would.
            for (list in listOf<List<Carrier?>>(trains, roadVehicles, ships, aircraft)) for (v in list) {
                if (v == null || v.orders.size <= Order.ORDERS_MOST && v.orders.none { Order.isCond(it) }) continue
                val kept = Order.remapped(v.orders) { if (Order.isCond(it)) Order.cleanCond(it) else it }
                if (kept != v.orders) { v.orders.clear(); v.orders += kept }
                if (v.orders.isNotEmpty() && v.order !in v.orders.indices) v.order = v.order.mod(v.orders.size)
                settleOrder(v)
            }
            for (c in companies) for (j in c.orderBackups.indices) {
                val b = c.orderBackups[j] ?: continue
                if (b.orders.size > Order.ORDERS_MOST || b.orders.any { Order.isCond(it) }) {
                    val kept = Order.remapped(b.orders) { if (Order.isCond(it)) Order.cleanCond(it) else it }
                    b.orders.clear(); b.orders += kept
                }
            }
        }
        // Vehicles' built day was a calendar day before 36, a work day since.
        if (version < 36) {
            val n = world.settings.dayLength
            for (t in world.trains) if (t != null) t.built *= n
            for (v in world.roadVehicles) if (v != null) v.built *= n
            for (v in world.ships) if (v != null) v.built *= n
            for (v in world.aircraft) if (v != null) v.built *= n
        }
        // Signal blocks and who's on which tile are worked out afresh now, as a command can ask before the next move.
        world.networkChangedKeepingRoutes()
        world.workOutBlocks()
        // Worth isn't saved, so the goal bars read it right while paused. Value lows wait for the day tick, to stay in step.
        for (i in world.companies.indices) if (i < world.worth.size) world.worth[i] = world.companyValue(world.companies[i])
        // Before 78 no records: vehicles start one now, and what a company has already done isn't news.
        if (version < 78) {
            for (list in world.fleets) for (v in list) if (v != null) world.startLog(v)
            world.markMilestones()
        }
        return world
    }

    private fun body(data: ByteArray): Pair<Int, ByteReader> {
        val head = ByteReader(data)
        for (b in MAGIC) if (head.byte() != (b.toInt() and 0xff)) throw BadData("not an Interchange save")
        val version = head.int()
        if (version < 1 || version > VERSION) throw BadData("saved by a newer version of the game ($version)")
        if (version >= 30 && head.bool()) { head.string(); head.string(); head.int() }
        val packed = head.blockRange()
        return version to ByteReader(Squeeze.unpacker(data, packed.first, packed.last + 1))
    }

    private fun readSettings(version: Int, r: ByteReader): NewGame {
        val settings = NewGame(
            width = r.int(), height = r.int(), seed = r.long(), startYear = r.int(),
            region = Region.entries.getOrElse(r.int()) { Region.MIXED },
            sea = r.int(), hills = r.int(), trees = r.int(),
            // Before version 3 there were no towns.
            towns = if (version >= 3) r.int() else 0,
            industries = if (version >= 7) r.int() else 0,
            inflation = if (version >= 8) r.bool() else false,
            weather = if (version >= 10) r.bool() else true,
            dayLength = if (version >= 18) r.int().coerceIn(1, 64) else 1,
            rivals = if (version >= 19) r.int().coerceIn(0, NewGame.MOST_RIVALS) else 0,
            sharing = if (version >= 25) r.bool() else true,
            rivalLevel = if (version >= 26) r.int().coerceIn(RivalLevel.EASY, RivalLevel.HARD) else RivalLevel.NORMAL,
            townGrowth = if (version >= 29) TownGrowth.entries.getOrElse(r.int()) { TownGrowth.NORMAL } else TownGrowth.NORMAL,
            goals = if (version >= 29) GoalSet.entries.getOrElse(r.int()) { GoalSet.NONE } else GoalSet.NONE,
            // Games from before collisions keep trains waiting for each other.
            collisions = version >= 38 && r.bool(),
            // Games from before the setting break down as they always did.
            breakdowns = if (version >= 65) r.int().coerceIn(Breakdowns.NONE, Breakdowns.NORMAL) else Breakdowns.NORMAL,
            // Games from before stockpiles go on without them, and without contracts.
            stockpiles = version >= 69 && r.bool(),
            contracts = version >= 69 && r.bool(),
            // And without handling.
            handling = version >= 70 && r.bool(),
            // And with costs as they were.
            eraCosts = version >= 71 && r.bool(),
            // And without energy.
            energy = version >= 72 && r.bool(),
            // And without future transport.
            future = version >= 73 && r.bool(),
            // And began on 1 January.
            startDay = if (version >= 77) r.int().coerceIn(0, 366) else 0,
        )
        if (settings.width !in 16..4096 || settings.height !in 16..4096) throw BadData("map size out of range")
        return settings
    }

    /** Version 1 saves came before packs, with the base pack's first version. */
    private fun readPacks(version: Int, r: ByteReader): List<PackRef> {
        if (version < 2) return listOf(Packs.BASE.ref)
        return List(r.uvar().toInt().also { if (it > 256) throw BadData("too many packs") }) { PackRef(r.string(), r.int(), r.long()) }
    }

    internal fun basePack(ref: PackRef) = Packs.BASE.takeIf { it.id == ref.id && it.version >= ref.version }

    private fun writeMap(w: ByteWriter, m: Map<Int, Int>) {
        val ks = m.keys.sorted()
        w.uvar(ks.size.toLong())
        for (k in ks) { w.int(k); w.int(m.getValue(k)) }
    }

    private fun readMap(r: ByteReader, into: MutableMap<Int, Int>) {
        repeat(r.uvar().toInt().also { if (it > 10_000_000) throw BadData("too many entries") }) { into[r.int()] = r.int() }
    }

    private fun writeWaterAndAir(w: ByteWriter, world: World, version: Int) = with(world) {
        w.ints(canals.sorted().toIntArray())
        writeMap(w, locks); writeMap(w, docks); writeMap(w, dockFacing); writeMap(w, buoys)
        w.uvar(ships.size.toLong())
        for (v in ships) {
            w.bool(v != null)
            if (v == null) continue
            w.int(v.owner); w.int(v.model); w.int(v.depot); w.int(v.cargoChoice); w.string(v.name)
            if (version >= 41) w.int(v.number)
            if (version >= 42) w.int(v.shared)
            if (version >= 43) { w.int(v.gap); w.long(v.departed) }
            if (version >= 45) w.int(v.group)
            w.bool(v.inDepot); w.bool(v.running); w.int(v.waiting); w.int(v.x); w.int(v.y); w.int(v.heading); w.int(v.speed); w.int(v.lockWait); w.bool(v.fogged)
            writeCargo(w, v.cargo, version); w.long(v.profitThisYear); w.long(v.profitLastYear)
            w.ints(v.orders.toIntArray()); w.int(v.order); w.bool(v.toDepot)
            val r = v.route
            w.bool(r != null)
            if (r != null) w.ints(r)
            w.int(v.routeAt); w.long(v.lostUntil); w.int(builtOut(v.built, version)); w.int(v.serviced); w.int(v.reliability); w.int(v.breakdowns); w.int(v.brokenFor)
            w.bool(v.servicing); w.bool(v.service)
        }
        w.uvar(airports.size.toLong())
        for (a in airports) {
            w.bool(a != null)
            if (a == null) continue
            w.int(a.owner); w.int(a.station); w.int(a.kind); w.int(a.x); w.int(a.y); w.int(a.axis); w.int(a.depot); w.bool(a.ils); w.bool(a.deice)
        }
        w.uvar(aircraft.size.toLong())
        for (v in aircraft) {
            w.bool(v != null)
            if (v == null) continue
            w.int(v.owner); w.int(v.model); w.int(v.depot); w.int(v.cargoChoice); w.string(v.name)
            if (version >= 41) w.int(v.number)
            if (version >= 42) w.int(v.shared)
            if (version >= 43) { w.int(v.gap); w.long(v.departed) }
            if (version >= 45) w.int(v.group)
            w.bool(v.inDepot); w.bool(v.running); w.int(v.waiting); w.int(v.x); w.int(v.y); w.int(v.altitude); w.int(if (version >= 53) v.heading else (v.heading + 16) shr 5 and 7); w.int(v.speed)
            if (version >= 53) { w.int(v.landing); w.int(v.route); w.int(v.node); w.int(v.stand) }
            w.int(v.state); w.int(v.at); w.int(v.holding); w.int(v.gear); w.bool(v.seasonalGear)
            writeCargo(w, v.cargo, version); w.long(v.profitThisYear); w.long(v.profitLastYear)
            w.ints(v.orders.toIntArray()); w.int(v.order); w.bool(v.toDepot)
            w.int(builtOut(v.built, version)); w.int(v.serviced); w.int(v.reliability); w.int(v.breakdowns); w.int(v.brokenFor)
            w.bool(v.servicing); w.bool(v.service)
            if (version >= 39) w.int(v.wreckedFor)
        }
    }

    private fun readWaterAndAir(r: ByteReader, world: World, vehicle: (Int) -> Int, version: Int) = with(world) {
        canals += r.ints().toList()
        readMap(r, locks); readMap(r, docks); readMap(r, dockFacing); readMap(r, buoys)
        repeat(r.uvar().toInt().also { if (it > 1_000_000) throw BadData("too many ships") }) { id ->
            if (!r.bool()) { ships += null; return@repeat }
            val owner = r.int()
            val model = vehicle(r.int())
            val v = Ship(roster, id, owner, model, r.int(), r.int())
            v.name = r.string()
            if (version >= 41) v.number = r.int()
            if (version >= 42) v.shared = r.int()
            if (version >= 43) { v.gap = r.int(); v.departed = r.long() }
            if (version >= 45) v.group = r.int()
            v.inDepot = r.bool(); v.running = r.bool(); v.waiting = r.int(); v.x = r.int(); v.y = r.int(); v.heading = r.int(); v.speed = r.int(); v.lockWait = r.int(); v.fogged = r.bool()
            readCargo(r, v.cargo, version, cargoCount); v.profitThisYear = r.long(); v.profitLastYear = r.long()
            v.orders += r.ints().toList(); v.order = r.int(); v.toDepot = r.bool()
            v.route = if (r.bool()) r.ints() else null
            v.routeAt = r.int(); v.lostUntil = r.long(); v.built = r.int(); v.serviced = r.int(); v.reliability = r.int(); v.breakdowns = r.int(); v.brokenFor = r.int()
            v.servicing = r.bool(); v.service = r.bool()
            ships += v
        }
        if (version < 41) giveFleetNumbers(ships, { it.owner }, { it.number }) { v, n -> v.number = n }
        repeat(r.uvar().toInt().also { if (it > 1_000_000) throw BadData("too many airports") }) { id ->
            if (!r.bool()) { airports += null; return@repeat }
            val a = Airport(id, r.int(), r.int(), r.int(), r.int(), r.int(), r.int(), r.int())
            a.ils = r.bool(); a.deice = r.bool()
            if (a.kind !in 0 until Airports.COUNT || !inside(a.x, a.y) || !inside(a.x + a.w - 1, a.y + a.h - 1)) throw BadData("an airport off the map")
            airports += a
            for (t in a.tiles(this)) airportTiles[t] = id
        }
        repeat(r.uvar().toInt().also { if (it > 1_000_000) throw BadData("too many aircraft") }) { id ->
            if (!r.bool()) { aircraft += null; return@repeat }
            val owner = r.int()
            val model = vehicle(r.int())
            val v = Aircraft(roster, id, owner, model, r.int(), r.int())
            v.name = r.string()
            if (version >= 41) v.number = r.int()
            if (version >= 42) v.shared = r.int()
            if (version >= 43) { v.gap = r.int(); v.departed = r.long() }
            if (version >= 45) v.group = r.int()
            v.inDepot = r.bool(); v.running = r.bool(); v.waiting = r.int(); v.x = r.int(); v.y = r.int(); v.altitude = r.int(); v.heading = r.int(); v.speed = r.int()
            if (version >= 53) { v.landing = r.int(); v.route = r.int(); v.node = r.int(); v.stand = r.int() }
            v.state = r.int(); v.at = r.int(); v.holding = r.int(); v.gear = r.int(); v.seasonalGear = r.bool()
            // Headings were eighths before 53; one lining up to land then starts over, as the way it lands wasn't kept.
            if (version < 53) {
                v.heading = (v.heading and 7) * 32
                if (v.state == Flight.LANDING && v.altitude > 0) v.state = Flight.CRUISE
            }
            readCargo(r, v.cargo, version, cargoCount); v.profitThisYear = r.long(); v.profitLastYear = r.long()
            v.orders += r.ints().toList(); v.order = r.int(); v.toDepot = r.bool()
            v.built = r.int(); v.serviced = r.int(); v.reliability = r.int(); v.breakdowns = r.int(); v.brokenFor = r.int()
            v.servicing = r.bool(); v.service = r.bool()
            if (version >= 39) v.wreckedFor = r.int()
            aircraft += v
        }
        if (version < 41) giveFleetNumbers(aircraft, { it.owner }, { it.number }) { v, n -> v.number = n }
        settleAirports(version)
    }

    /** Lots by cargo, up to the last cargo with any. */
    private fun writeCargo(w: ByteWriter, cargo: Array<ArrayList<Packet>>, version: Int) {
        val kinds = cargo.indexOfLast { it.isNotEmpty() } + 1
        w.uvar(kinds.toLong())
        for (c in 0 until kinds) {
            val lots = cargo[c]
            w.uvar(lots.size.toLong())
            for (p in lots) {
                w.int(p.dest); w.int(p.origin); w.int(p.count); w.long(p.since); w.long(p.credit); w.int(p.boarded); w.long(p.waitingFrom)
                if (version >= 70) { w.uvar(p.waited.coerceAtLeast(0)); w.uvar(p.handled.coerceAtLeast(0)); w.uvar(p.charged.coerceAtLeast(0)) }
            }
        }
    }

    private fun readCargo(r: ByteReader, into: Array<ArrayList<Packet>>, version: Int, limit: Int) {
        val kinds = r.uvar().toInt()
        if (kinds > 64) throw BadData("too many kinds of cargo")
        for (c in 0 until kinds) {
            val n = r.uvar().toInt()
            if (n > 1_000_000) throw BadData("too many lots of cargo")
            repeat(n) {
                val p = Packet(r.int(), r.int(), r.int(), r.long(), r.long(), r.int())
                if (version >= 7) p.waitingFrom = r.long()
                if (version >= 70) { p.waited = r.uvar(); p.handled = r.uvar(); p.charged = r.uvar() }
                if (c < limit && c < into.size) into[c] += p
            }
        }
    }

    private fun fillShorts(into: ShortArray, from: ShortArray) {
        if (from.size != into.size) throw BadData("a map layer is the wrong size")
        from.copyInto(into)
    }

    private fun fill(into: ByteArray, from: ByteArray) {
        if (from.size != into.size) throw BadData("a map layer is the wrong size")
        from.copyInto(into)
    }
}

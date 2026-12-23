package com.rm.interchange.sim

/**
 * The map and everything on it. Layers are flat arrays: tiles indexed by
 * `y * width + x`, corners by `y * (width + 1) + x`. All maths is in integers
 * so every copy of the world stays the same to the bit: no floats in here.
 *
 * Land is a height at each tile corner, in steps. Corners next to each other,
 * across or diagonally, differ by at most one, so every tile is flat, a slope
 * or a corner raised or sunk. A tile with all four corners at 0 is water.
 *
 * Only the game thread changes the world. Other threads may read it, and see
 * a tick's changes part done; the renderer copes through [chunkVersions].
 *
 * [roster] is what can run on the track, from the game's content packs.
 */
class World(settings: NewGame, val roster: Roster = Roster.BASE, generate: Boolean = true) {
    // The browser keeps its draw cache with the world.
    internal var drawCurves: CarCurves? = null

    /** The cargo in play, ids 0 until this; arrays by cargo run to [Cargo.MAX]. The future cargo only with [NewGame.future]. */
    val cargoCount = roster.cargoCount(settings.future)
    /** How the world was made; only its start year can change, in the editor before the first day's run. */
    var settings = settings
        private set

    /** A map with no towns and fair weather and costs by inflation alone, for tests that lay their own track. */
    constructor(width: Int, height: Int, seed: Long, startYear: Int = 1850) : this(NewGame(width, height, seed, startYear, towns = 0, industries = 0, weather = false, eraCosts = false))

    val width get() = settings.width
    val height get() = settings.height
    val startYear get() = settings.startYear

    init {
        require(width % CHUNK == 0 && height % CHUNK == 0) { "Map sides are multiples of $CHUNK" }
    }

    val corners = ByteArray((width + 1) * (height + 1))

    /** The kind of ground on each tile, a [Ground] kind. */
    val ground = ByteArray(width * height)

    /** The trees on each tile, packed by [Trees.pack]. */
    val trees = ByteArray(width * height)

    /** Track pieces on each tile, as [Track] bits. */
    val track = ByteArray(width * height)

    /** Which company owns what's on each tile, or -1. */
    val owner = ByteArray(width * height) { -1 }

    /** Town roads on each tile, as [roadBit]s; buildings, packed by [packHouse], and the year each went up; and which town each is, or -1. */
    val road = ByteArray(width * height)
    /** Each road tile's surface and one-way, by [roadKindOf], and who built it, -1 for a town. */
    val roadKind = ByteArray(width * height)
    val roadOwner = ByteArray(width * height) { -1 }
    /** Road stop tiles to their station. */
    val roadStops = HashMap<Int, Int>()
    /** Buses, trucks and streetcars by id; a sold one leaves null. */
    val roadVehicles = ArrayList<RoadVehicle?>()
    internal var roadNetDirty = true
    /** Salt depots by tile; and which ice roads were open yesterday. */
    val saltDepots = HashSet<Int>()
    internal var iceRoadsOpen: BooleanArray? = null
    /** Whether each company's [Company.trackTiles] and [Company.roadUpkeep] have been counted from the map yet. */
    internal var upkeepCounted = false
    /** Canals and locks (by tile, to the way they run) the companies have dug; docks to their station and the edge each faces; buoys to theirs. */
    val canals = HashSet<Int>()
    val locks = HashMap<Int, Int>()
    val docks = HashMap<Int, Int>()
    val dockFacing = HashMap<Int, Int>()
    val buoys = HashMap<Int, Int>()
    /** Ships, airports and aircraft by id, a gone one leaving null; airport tiles to their airport. */
    val ships = ArrayList<Ship?>()
    val airports = ArrayList<Airport?>()
    val airportTiles = HashMap<Int, Int>()
    val aircraft = ArrayList<Aircraft?>()
    /** Today's weather at each airport, worked out as needed. Not saved. */
    internal val airSkies = HashMap<Int, Int>()
    val house = ShortArray(width * height)
    val houseYear = ShortArray(width * height)
    val townOf = ShortArray(width * height) { -1 }

    val towns = ArrayList<Town>()
    /** [towns] by square, for [townRefuses] and [landAt]. Not saved. */
    @kotlin.concurrent.Volatile internal var townCellsCache: TownCells? = null

    /** Industries, and which stands on each tile, as its id plus one, 0 for none. */
    val industries = ArrayList<Industry>()
    val industryOf = ShortArray(width * height)
    /** Inflation so far: what costs and fares are now against at the start, in 65536ths. */
    var costScale = 1L shl 16
    var payScale = 1L shl 16

    /** Snow, ice, wet and frost on each tile, and the fronts crossing the map. */
    val weather = Weather(width * height)
    /** How each tile's weather looked last, by [weatherLook], to know which chunks to draw again. Not saved. */
    internal var weatherLooks: ShortArray? = null
    internal var weatherViewCache: WeatherView? = null
    /** [pricesView] as of a day. */
    internal var pricesViewCache: Pair<Int, PricesView>? = null
    /** Day and look kept together in one object, so a reader never sees one day's look under another day. */
    private class DayLook(val day: Int, val look: Int)
    private var dayLook: DayLook? = null

    /** How the land looks today, one of [Climate]'s looks, worked out from the date. */
    fun lookToday(): Int {
        val today = day
        val cached = dayLook
        if (cached != null && cached.day == today) return cached.look
        val look = Climate.look(settings.region, Calendar.year(startYear, today), Calendar.dayOfYear(startYear, today))
        dayLook = DayLook(today, look)
        return look
    }

    /** Recent news for the screen. Not saved; nothing in the game depends on it. */
    val news = ArrayList<News>()
    /**
     * Everything that's been news, oldest first, for the chronicle. Replaced whole when a story's added, never changed,
     * so the screen can read it while the game runs.
     */
    @kotlin.concurrent.Volatile var chronicle: List<Story> = emptyList()
    /** The crashes the news tells of. Replaced whole when one's added, like [chronicle]. */
    @kotlin.concurrent.Volatile var crashes = CrashLog()
    /** Set when a town grows, so its summary for the screen is made again. Not part of the game. */
    var townsChanged = true
    internal var townViews: List<TownView> = emptyList()
    /** For the screen, the tick and step each train was first seen stood with nowhere to go, as at a dead end. Not part of the game. */
    internal val stoodSince = HashMap<Int, Pair<Long, Int>>()

    /** Building tiles in reach of a station and the station each sends to, worked out again when [catchmentDirty]. Not saved. */
    internal var catchment = IntArray(0)
    internal var catchmentDirty = true
    /** Set while [RouteIdeas] reads the world, so what's worked out as needed stays as the game left it. Not saved. */
    internal var looking = false
    /** Rail path search steps all rivals' railway jobs take in one tick. Tests set it lower. Not saved. */
    internal var railTickStates = RAIL_TICK_STATES
    /** Water tiles all rivals' shipping line looks take in one tick. Tests set it lower. Not saved. */
    internal var shipTickStates = SHIP_TICK_STATES
    /** The people round each station, and for each cargo the next stop from each station towards each it can reach. Not saved. */
    internal val stationPeople = HashMap<Int, Int>()
    internal var nextHops: Array<HashMap<Int, HashMap<Int, Int>>> = Array(Cargo.MAX) { HashMap() }
    /** For each cargo, the whole way's cost in ticks from each station to each it can reach, as [nextHops] has it. Not saved. */
    internal var routeCosts: Array<HashMap<Int, HashMap<Int, Int>>> = Array(Cargo.MAX) { HashMap() }
    /**
     * Each link's journey time in ticks as vehicles have run it, keyed [linkKey], and the copy of it taken each week
     * that [workOutLinks] goes by, so the way only changes at the weekly rework or when orders change. Both saved.
     */
    internal val linkTimes = HashMap<Long, Int>()
    internal val linkCosts = HashMap<Long, Int>()
    /**
     * What ran on each link this month and last, keyed [linkKey]. Saved and left out of the checksum: the game reads
     * it only for the weekly link costs, which are in it.
     */
    internal val linkStats = HashMap<Long, LinkStats>()
    /** Passengers delivered from each station to each, keyed [linkKey] by where they started, this month and last. Saved, for the screen only. */
    internal val tripsMonth = HashMap<Long, Int>()
    internal val tripsLast = HashMap<Long, Int>()
    /** Flows delivered this month and last, by [flowKey], [FLOW_FIELDS] sums each; with handling, for the screen only. */
    internal val flowsMonth = HashMap<Long, LongArray>()
    internal val flowsLast = HashMap<Long, LongArray>()
    /** The town pairs whose travel is carried least, worked out monthly by [demandMonth]. Saved, for the screen only. */
    internal var demand: List<DemandView> = emptyList()
    /** Each sharing group's service and timetable, keyed [serviceKey]. Saved. */
    internal val services = HashMap<Int, Service>()
    /** The stations reaching each industry, and the industries each station reaches, by id. Not saved. */
    internal val industryStations = HashMap<Int, ArrayList<Int>>()
    internal val stationIndustries = HashMap<Int, ArrayList<Int>>()
    internal var linksDirty = true
    /** Vehicles to upgrade at the end of this tick, kind shifted up 32 with the id; empty between ticks, so not saved. */
    internal val upgradesDue = ArrayList<Long>()
    /** Recent payments, for the screen. Not part of the game. */
    val payments = ArrayList<Payment>()
    /** Goes up each time track, stations or roads change, so the screen knows when to look at them again. Not part of the game. */
    var layoutVersion = 0L

    val companies = mutableListOf(Company(0, "Company", Prices.startMoney(settings.startYear)))

    /** The companies the computer runs, by their place in [companies]. */
    val rivals = ArrayList<Rival>()
    /** Every subsidy offered, open or run out, in the order offered. */
    val subsidies = ArrayList<Subsidy>()
    /** The game's goals, met, failed or open, in the order set. */
    val goals = ArrayList<Goal>()
    /** Every contract offered, in the order offered, kept so news can still name it. */
    val contracts = ArrayList<Contract>()
    /** The work day the news last told of a rival's grudge or move. */
    internal var rivalNewsOn = -RIVAL_NEWS_DAYS
    /** The scenario this game is, or null for an ordinary game. */
    var scenario: Scenario? = null
    /** Made in the scenario editor: time stands still, building is free and the editor's commands work. */
    var editor = false
    /** What each company is worth, as of the day's start. Worked out in the game, not saved, so the screen can read it. */
    val worth = LongArray(MAX_COMPANIES)
    /** The town each station sign's tile delivers to, by [stationTown], or -1. Worked out as needed and not saved. */
    internal val stationTowns = HashMap<Int, Int>()

    // What's built on the track, by id; a removed one leaves null.
    val stations = ArrayList<Station?>()
    val depots = ArrayList<Depot?>()
    val trains = ArrayList<Train?>()
    /** Scratch for each train's bends as it moves, one at a time. Not game state. */
    internal val bendScan = CurveScan()

    /** Each tile's track condition, 255 new; fire on each tile, days left burning or how long it's been black; kinked track by tile, days left; closed track by tile, why in the high bits and days left in the low 16. */
    val condition = ByteArray(width * height) { -1 }
    val fire = ByteArray(width * height)
    val kinks = HashMap<Int, Int>()
    /** Snow fences on open land, and snow sheds over track, by tile. */
    val fences = HashSet<Int>()
    val sheds = HashSet<Int>()
    /** The year each snow shed went up, by tile; a shed from a save before these were kept has none and is drawn by the game's year. */
    val shedYears = HashMap<Int, Int>()
    internal var fenceCoverCache: BooleanArray? = null
    val closed = HashMap<Int, Int>()
    /** Priority track and road by tile, to the company that marked it. */
    val priorityTrack = HashMap<Int, Int>()
    val priorityRoad = HashMap<Int, Int>()
    /** Weather warnings told and still standing, by kind, company and town, to the day last seen. Saved for the news, left out of the checksum. */
    internal val warned = HashMap<Long, Int>()

    /** Track pieces wired for electric engines, as [Track] bits, on the ground; bridges and tunnels are wired whole. */
    val wires = ByteArray(width * height)

    /** Tiles whose track, platform, depot or span head is maglev guideway, by [Maglev]'s rules; false where there's no track. */
    val guideway = BooleanArray(width * height)
    /** Tiles whose track, platform, depot or span head is hyperloop tube, by [Hyperloop]'s rules; false where there's no track. */
    val tube = BooleanArray(width * height)

    /** Bridges and tunnels by id, a removed one leaving null; the span over or under each tile between heads, and each head's span. */
    val spans = ArrayList<Span?>()
    val deck = HashMap<Int, Int>()
    val spanHeads = HashMap<Int, Int>()

    /** Platform tiles to their station, depot tiles to their depot. */
    val stationTiles = HashMap<Int, Int>()
    val depotTiles = HashMap<Int, Int>()
    /** Station building tiles to their station, from each [Station.building]; rebuilt on load. */
    val stationBuildings = HashMap<Int, Int>()

    /** Signals by [pieceKey], packed by [Signals.pack]. */
    val signals = HashMap<Int, Int>()

    // Worked out from the above as needed and left out of saves: the block each piece is in, and how many trains are on each tile and block.
    internal val blocks = HashMap<Int, Int>()
    internal var blocksDirty = true
    internal val tileTrains = HashMap<Int, Int>()
    /** Trains on each piece, by [pieceKey]; the ways out of each block, as signal kind and the block beyond. Not saved. */
    internal val pieceTrains = HashMap<Int, Int>()
    internal val exits = HashMap<Int, ArrayList<IntArray>>()
    /** Pieces held by trains that passed a path signal, by [pieceKey], to the train's id. */
    val reserved = HashMap<Int, Int>()
    internal val blockTrains = HashMap<Int, Int>()

    val rng = Rng(settings.seed)

    /** The seed folded into an int, for per-tile dice that don't draw from [rng]. */
    internal val seedBits = (settings.seed xor (settings.seed ushr 32)).toInt()

    /** Ticks since 1 January of [startYear]; a game that begins later in the year starts part way, by [NewGame.startDay]. */
    var tick = settings.startDay.toLong() * dayTicks
        internal set

    val day get() = (tick / dayTicks).toInt()

    /** Ticks in a day on the calendar. */
    val dayTicks get() = Calendar.TICKS_PER_DAY * settings.dayLength

    /** Work days so far, each [Calendar.TICKS_PER_DAY] ticks: what vehicles, cargo and running costs go by. */
    val workDay get() = (tick / Calendar.TICKS_PER_DAY).toInt()

    /** Work days since the game began, the same as [workDay] in one begun on 1 January. */
    val workedDays get() = workDay - settings.startDay * settings.dayLength

    /** Days of this calendar year the game has run: since 1 January, or since the day it began in its first year. */
    val daysThisYear get() = minOf(Calendar.dayOfYear(startYear, day), day - settings.startDay)

    /**
     * How many times each [CHUNK] by [CHUNK] block of tiles has changed, so the
     * renderer knows what to draw again. Not part of the game and not saved.
     */
    val chunkVersions = IntArray((width / BLOCK) * (height / BLOCK))

    /** The same for how the weather looks on each block: snow, ice, mud. Kept apart so the renderer can take its time over these. */
    val weatherVersions = IntArray((width / BLOCK) * (height / BLOCK))

    init {
        // A loaded game fills these in from its save instead.
        if (generate) {
            generateLand(this)
            generateCountry(this)
            generateTowns(this)
            generateIndustries(this)
            startWeather()
            companies[0].name = playerCompanyName(0)
            giveInsignia(companies[0])
            startRivals(settings.rivals)
            makeGoals()
            // A game started in a shock year hears of it here, as the year's turn only comes later.
            fuelShockNews()
        }
    }

    fun index(x: Int, y: Int) = y * width + x

    fun corner(x: Int, y: Int) = y * (width + 1) + x

    fun inside(x: Int, y: Int) = x in 0 until width && y in 0 until height

    fun cornerInside(x: Int, y: Int) = x in 0..width && y in 0..height

    fun heightAt(cx: Int, cy: Int): Int = corners[corner(cx, cy)].toInt()

    fun isWater(x: Int, y: Int): Boolean =
        heightAt(x, y) == 0 && heightAt(x + 1, y) == 0 && heightAt(x + 1, y + 1) == 0 && heightAt(x, y + 1) == 0

    fun isFlat(x: Int, y: Int): Boolean {
        val n = heightAt(x, y)
        return n == heightAt(x + 1, y) && n == heightAt(x + 1, y + 1) && n == heightAt(x, y + 1)
    }

    fun trackAt(x: Int, y: Int): Int = track[index(x, y)].toInt()

    /** The dry tile nearest the middle of the map, for the camera to start on. */
    fun landNearMiddle(): Int {
        val cx = width / 2
        val cy = height / 2
        for (r in 0 until maxOf(width, height) / 2) {
            for (y in cy - r..cy + r) for (x in cx - r..cx + r) {
                if ((kotlin.math.abs(x - cx) == r || kotlin.math.abs(y - cy) == r) && inside(x, y) && !isWater(x, y)) return index(x, y)
            }
        }
        return index(cx, cy)
    }

    /** Moves the start year to [year], only while it's still the first tick. */
    internal fun startYear(year: Int) {
        if (tick != 0L) return
        settings = settings.copy(startYear = year)
        dayLook = null
    }

    /**
     * Runs one command. What can't be done is left undone. The editor's commands only work in an editor world, where
     * the bank's and towns' dealings are refused and the rest is free.
     */
    fun apply(command: Command) {
        if (command is Command.NewCompany) return newCompany(command)
        val company = companies.getOrNull(command.company) ?: return
        if (company.gone) return
        if (command is Command.Edit) {
            if (editor) edit(command)
            return
        }
        if (editor) {
            if (command is Command.Loan || command is Command.BuyCompany || command is Command.TownAction || command is Command.FundIndustry || command is Command.AcceptContract) return
            return free(company) { run(company, command) }
        }
        run(company, command)
    }

    // Buy loops stay outside the buy functions so Copy leaves the backup alone.
    // Only the first successful buy takes the backup.
    private fun run(company: Company, command: Command) {
        when (command) {
            is Command.Terraform -> terraform(company, command.x, command.y, command.up)
            is Command.Level -> levelLand(company, command)
            is Command.PlantTrees -> plantTrees(company, command)
            is Command.Rail -> buildRail(company, command)
            is Command.Station -> buildStation(company, command)
            is Command.Depot -> buildDepot(company, command)
            is Command.Signal -> placeSignal(company, command)
            is Command.SignalRun -> placeSignalRun(company, command)
            is Command.Waypoint -> buildWaypoint(company, command)
            is Command.Bridge -> buildBridge(company, command)
            is Command.Tunnel -> buildTunnel(company, command)
            is Command.RoadBridge -> buildRoadBridge(company, command)
            is Command.RoadTunnel -> buildRoadTunnel(company, command)
            is Command.Wire -> wire(company, command)
            is Command.Road -> buildRoad(company, command)
            is Command.RoadOneWay -> roadOneWay(company, command)
            is Command.RoadStop -> buildRoadStop(company, command)
            is Command.Garage -> buildGarage(company, command)
            is Command.BuyRoadVehicle -> {
                for (i in 0 until command.count.coerceAtMost(MAX_AT_ONCE)) {
                    val sizeBefore = roadVehicles.size
                    buyRoadVehicle(company, command)
                    if (roadVehicles.size == sizeBefore) break
                    if (command.inherit) inheritOrders(company, Command.CopyVehicle.ROAD, roadVehicles.getOrNull(sizeBefore))
                    roadVehicles.getOrNull(sizeBefore)?.let { refreshUpgrade(it) }
                }
            }
            is Command.RoadOrder -> roadVehicleCommand(company, command)
            is Command.SaltDepot -> saltDepot(company, command)
            is Command.Canal -> buildCanal(company, command)
            is Command.Lock -> buildLock(company, command)
            is Command.Dock -> buildDock(company, command)
            is Command.Shipyard -> buildShipyard(company, command)
            is Command.Buoy -> buildBuoy(company, command)
            is Command.Airport -> buildAirport(company, command)
            is Command.AirportUpgrade -> upgradeAirport(company, command)
            is Command.BuyCraft -> {
                for (i in 0 until command.count.coerceAtMost(MAX_AT_ONCE)) {
                    val shipsBefore = ships.size
                    val aircraftBefore = aircraft.size
                    buyCraft(company, command)
                    if (ships.size == shipsBefore && aircraft.size == aircraftBefore) break
                    if (command.inherit && ships.size > shipsBefore) inheritOrders(company, Command.CopyVehicle.SHIP, ships.getOrNull(shipsBefore))
                    if (command.inherit && aircraft.size > aircraftBefore) inheritOrders(company, Command.CopyVehicle.AIRCRAFT, aircraft.getOrNull(aircraftBefore))
                    ships.getOrNull(shipsBefore)?.let { refreshUpgrade(it) }
                    aircraft.getOrNull(aircraftBefore)?.let { refreshUpgrade(it) }
                }
            }
            is Command.CraftOrder -> if (command.aircraft) aircraftCommand(company, command) else shipCommand(company, command)
            is Command.SnowWorks -> snowWorks(company, command)
            is Command.SetUpkeep -> company.upkeep = command.level.coerceIn(Upkeep.LOW, Upkeep.HIGH)
            is Command.Priority -> setPriority(company, command)
            is Command.SetAutorenew -> setAutorenew(company, command)
            is Command.Upgrade -> upgradeCommand(company, command)
            is Command.SetUpgrade -> setUpgrade(company, command.on)
            is Command.Clear -> clearAll(company, command.x, command.y)
            is Command.ClearArea -> clearArea(company, command)
            is Command.Remove -> removeProperty(company, command.x, command.y)
            is Command.RemoveArea -> removeArea(company, command)
            is Command.CopyVehicle -> copyVehicle(company, command)
            is Command.CreateGroup -> createGroup(company, command)
            is Command.ServiceOrder -> serviceCommand(company, command)
            is Command.CompanyValue -> companyValue(company, command)
            is Command.BuyTrain -> {
                for (i in 0 until command.count.coerceAtMost(MAX_AT_ONCE)) {
                    val sizeBefore = trains.size
                    buyTrain(company, command)
                    if (trains.size == sizeBefore) break
                    if (command.inherit) inheritOrders(company, Command.CopyVehicle.TRAIN, trains.getOrNull(sizeBefore))
                    trains.getOrNull(sizeBefore)?.let { refreshUpgrade(it) }
                }
            }
            is Command.EditTrain -> editTrain(company, command)
            is Command.TrainOrder -> trainCommand(company, command)
            is Command.Loan -> loanCommand(company, command)
            is Command.FundIndustry -> fundIndustry(company, command)
            is Command.AcceptContract -> acceptContract(company, command.contract)
            is Command.Equip -> equipStation(company, command)
            is Command.TownAction -> townAction(company, command)
            is Command.BuyCompany -> buyCompany(company, command)
            is Command.RenameCompany -> renameCompany(company, command.name)
            is Command.Rename -> rename(company, command)
            is Command.SetInsignia -> setInsignia(company, command.pixels)
            is Command.NewCompany, is Command.Edit -> {}
        }
    }

    /** How many times [touched] has been called; not saved, for the screen to tell if anything changed. */
    var touches = 0
        private set

    /** Notes that tile ([x], [y]) has changed, for the renderer. */
    fun touched(x: Int, y: Int) {
        touches++
        chunkVersions[(y / BLOCK) * (width / BLOCK) + x / BLOCK]++
    }

    /** Moves the world on by one tick. */
    fun step() {
        if (editor) return
        tick++
        moveTrains()
        moveRoadVehicles()
        moveShips()
        moveAircraft()
        energyTick()
        upgradeDue()
        // Each work day: vehicles, running costs, passengers and cargo.
        if (tick % Calendar.TICKS_PER_DAY == 0L) {
            trainsDay()
            roadVehiclesDay()
            shipsDay()
            aircraftDay()
            payRunningCosts()
            // On a calendar day tick it runs after the weather and trackDay below.
            if (tick % dayTicks != 0L) trackWorkDay()
            upkeepDay()
            servicesDay()
            if (workDay % 7 == 0) linksWeek()
            passengersDay()
            payments.removeAll { tick - it.tick > PAYMENT_TICKS }
        }
        // Each day on the calendar: the weather and what it does, towns, and the months and years turning.
        if (tick % dayTicks == 0L) {
            weatherDay()
            airSkies.clear()
            trackDay()
            if (tick % Calendar.TICKS_PER_DAY == 0L) trackWorkDay()
            priorityDay()
            weatherLooks()
            warnDay()
            roadsDay()
            townsDay()
            // Before the rivals think, so one that lost a race isn't still building for it.
            racesDay()
            rivalsDay()
            worthDay()
            val monthStart = Calendar.dayOfMonth(startYear, day) == 1 && day > 0
            if (monthStart) companiesMonth()
            // Trouble and subsidies go by months of work, the calendar's months at day length 1.
            if (workMonthEnded()) {
                troubleMonth()
                feelingsMonth()
                subsidiesMonth()
            }
            if (monthStart) {
                passengersMonth()
                industriesMonth()
                contractsMonth()
                goalsMonth()
                milestonesMonth()
                scenarioCheck()
            }
            if (Calendar.newYear(startYear, day) && day > 0) {
                recordsYear()
                passengersYear()
                companiesYear()
                climateYear(Calendar.year(startYear, day))
                decadeTurn()
            }
        }
        // Rivals planning a railway or shipping line carry on with it.
        railJobs()
        shipJobs()
    }

    /**
     * A hash of the whole world. Players compare it to find a copy that's gone
     * out of step. Each band of rows is hashed on its own, across the cores,
     * and the bands put together in order. Without [records] it leaves out names given, what's kept of the past
     * and rivals' feelings, which a save from before 78 doesn't have, and who owns each span, which 0.17.0 left out.
     */
    fun checksum(records: Boolean = true): Long {
        val bands = LongArray(height)
        Workers.run(height) { y ->
            var h = -0x340d631b7bdddcdbL + y
            val from = y * width
            for (i in from until from + width) {
                h = (h xor corners[corner(i - from, y)].toLong()) * 0x100000001b3L
                h = (h xor track[i].toLong()) * 0x100000001b3L
                h = (h xor wires[i].toLong()) * 0x100000001b3L
                h = (h xor (condition[i].toLong() shl 8 or fire[i].toLong())) * 0x100000001b3L
                h = (h xor trees[i].toLong()) * 0x100000001b3L
                h = (h xor owner[i].toLong()) * 0x100000001b3L
                h = (h xor road[i].toLong()) * 0x100000001b3L
                h = (h xor (roadKind[i].toLong() shl 8 or roadOwner[i].toLong())) * 0x100000001b3L
                h = (h xor house[i].toLong()) * 0x100000001b3L
                h = (h xor industryOf[i].toLong()) * 0x100000001b3L
                h = (h xor (weather.snow[i].toLong() or (weather.ice[i].toLong() shl 8) or (weather.wet[i].toLong() shl 16) or (weather.frost[i].toLong() shl 24))) * 0x100000001b3L
            }
            bands[y] = h
        }
        var h = -0x340d631b7bdddcdbL
        fun mix(v: Long) {
            h = (h xor v) * 0x100000001b3L
        }
        mix(tick)
        mix(rng.state)
        mix(settings.startYear.toLong())
        // Only where it's set, so an older game keeps its checksum.
        if (settings.startDay != 0) mix(1000L + settings.startDay)
        mix(if (editor) 1L else 0L)
        scenario?.let { s ->
            for (ch in s.title) mix(ch.code.toLong())
            for (ch in s.intro) mix(ch.code.toLong())
            for (ch in s.chapter) mix(ch.code.toLong())
            mix(s.money); mix(s.loan); mix(s.win.toLong()); mix(s.outcome.toLong())
        }
        // The packs the game runs, so players with a different set show as out of step.
        for (p in roster.packs) { for (ch in p.id) mix(ch.code.toLong()); mix(p.version.toLong()); mix(p.hash) }
        for (b in bands) mix(b)
        // The last row and column of corners, which the rows above leave out.
        for (x in 0..width) mix(heightAt(x, height).toLong())
        for (y in 0 until height) mix(heightAt(width, y).toLong())
        for (c in companies) { mix(c.money); mix(c.loan) }
        for (r in rivals) { mix(r.thinkOn.toLong()); mix(r.routes.size.toLong()); for (rt in r.routes) for (l in rt.loops) mix(l.toLong()); mix(r.failed.size.toLong()); for (f in r.failed.keys.sorted()) { mix(f); mix(r.failed.getValue(f).toLong()) }; for (k in r.stood.keys.sorted()) { mix(k.toLong()); mix(r.stood.getValue(k).toLong()) }; for (k in r.held.keys.sorted()) { mix(k); mix(r.held.getValue(k).toLong()) }
            r.job?.let { j -> mix(j.pick.toLong()); mix(j.ia.toLong()); mix(j.ib.toLong()); mix(j.phase.toLong()); mix(j.search?.expanded?.toLong() ?: -1L) }
            // Only past what a rival from before styles has, so an old game's checksum stays as it was.
            if (r.styled) { mix(100L + r.style); mix(r.borrow.toLong()); mix(r.far.toLong()); mix(if (r.freight) 1L else 0L) }
            for (rt in r.routes) if (rt.craft != RivalRoute.ROAD) { mix(rt.a.toLong()); mix(rt.craft.toLong()) }
            // Only once there's a feeling, so a game from before them keeps its checksum.
            if (records) r.feelings.let { f -> if (f.any) { mix(220L + f.told); for (k in f.feel.indices) { mix(f.feel[k].toLong()); mix(f.why[k].toLong()); mix(f.about[k].toLong()); mix(f.weight[k].toLong()) } } }
            r.shipJob?.let { j -> mix(200L + j.pick); mix(j.head.toLong()); mix(j.tail.toLong()); mix(j.depth.toLong()) } }
        for (c in companies) { mix(c.money); mix(c.loan); mix(c.founded); mix(c.upkeepOwed); mix(c.trackTiles.toLong()); mix(c.roadUpkeep); mix(c.trouble.toLong()); mix(if (c.gone) 1 else 0); for (ch in c.name) mix(ch.code.toLong())
            for (b in c.insignia) mix(b.toLong()); mix(if (c.autorenew) 1L else 0L); mix(c.renewMonths.toLong()); mix(c.renewFloor)
            mix(if (c.upgrade) 1L else 0L); mix(c.upgrades.size.toLong()); for (u in c.upgrades) { mix(u.kind.toLong()); mix(u.from.toLong()); mix(u.to.toLong()); mix(u.group.toLong()) }
            for (x in c.values) mix(x.toLong()); for (n in c.valueNames) { mix(n.length.toLong()); for (ch in n) mix(ch.code.toLong()) } }
        for (list in listOf<List<Carrier?>>(trains, roadVehicles, ships, aircraft)) for (v in list) if (v != null) { mix(v.renewAsked.toLong()); mix(if (v.renewFailed) 1L else 0L); mix(if (v.renewOff) 1L else 0L); mix(v.upgradeWhy.toLong()); mix(if (v.upgradeTold) 1L else 0L) }
        mix(if (upkeepCounted) 1L else 0L)
        mix(if (settings.collisions) 1L else 0L); if (settings.breakdowns != Breakdowns.NORMAL) mix(100L + settings.breakdowns); mix(crashes.first.toLong() + crashes.list.size)
        for (s in subsidies) { mix(s.cargo.toLong()); mix(s.from.toLong()); mix(s.to.toLong()); mix(s.company.toLong()); mix(s.months.toLong()) }
        mix(costScale); mix(payScale)
        mix(weather.anomaly.toLong()); mix(weather.recent.toLong())
        for (f in weather.fronts) { mix(f.x.toLong()); mix(f.y.toLong()); mix(f.life.toLong()) }
        for (t in towns) { mix(t.population.toLong()); mix(t.growIn.toLong()); mix(t.servedThisMonth.toLong()); for (a in t.approval) mix(a.toLong())
            mix(t.roadWorks.toLong()); mix(t.funded.toLong()); mix(t.exclusive.toLong()); mix(t.exclusiveDays.toLong()); for (a in t.statue) mix(a.toLong()) }
        for (t in towns) { mix(t.mailThisMonth.toLong()); mix(t.mailLastMonth.toLong()); mix(t.servedLastMonth.toLong()); for (c in 0 until cargoCount) mix(t.delivered[c].toLong()); for (c in 0 until cargoCount) mix(t.deliveredLastMonth[c].toLong()) }
        for (g in goals) { mix(g.kind.toLong()); mix(g.amount); mix(g.deadline.toLong()); mix(g.status.toLong()); mix(g.by.toLong()); mix(g.doneYear.toLong()); mix(g.doneMonth.toLong()); mix(g.cargo.toLong()); mix(g.town.toLong()); mix(g.town2.toLong()); mix(g.industry.toLong()); mix(g.from.toLong()); for (v in g.count) mix(v) }
        for (ind in industries) { mix(if (ind.closed) 1L else 0L); mix(ind.level.toLong()); mix(ind.brought.toLong()); for (c in 0 until cargoCount) mix(ind.made[c].toLong()) }
        for (k in linkTimes.keys.sorted()) { mix(k); mix(linkTimes.getValue(k).toLong()) }
        for (k in linkCosts.keys.sorted()) { mix(k); mix(linkCosts.getValue(k).toLong()) }
        for (list in listOf<List<Carrier?>>(trains, roadVehicles, ships, aircraft)) for (v in list) if (v != null) { mix(v.leftFrom.toLong()); mix(v.leftAt) }
        for (list in listOf<List<Carrier?>>(trains, roadVehicles, ships, aircraft)) for (v in list) if (v != null) {
            mix(v.orderLeft.toLong()); mix(v.orderLeftAt); mix(v.orderReachedAt); mix(v.late.toLong())
        }
        for (k in services.keys.sorted()) {
            val sv = services.getValue(k)
            mix(k.toLong()); mix(sv.owner.toLong()); mix(if (sv.timetabled) 1L else 0L); mix(if (sv.spaced) 1L else 0L)
            for (ch in sv.name) mix(ch.code.toLong())
            for (a in listOf(sv.orders, sv.planTravel, sv.planWait, sv.measuredTravel, sv.measuredWait)) { mix(a.size.toLong()); for (x in a) mix(x.toLong()) }
            for (a in listOf(sv.lastLeft, sv.lastReached)) { mix(a.size.toLong()); for (x in a) mix(x) }
            mix(sv.connections.size.toLong())
            for (c in sv.connections) { mix(c.order.toLong()); mix(c.other.toLong()); mix(c.most.toLong()); mix(c.made.toLong()); mix(c.missed.toLong()); mix(c.madeLast.toLong()); mix(c.missedLast.toLong()) }
        }
        for (s in stations) if (s != null) {
            for (c in s.cargo) for (p in c) { mix(p.dest.toLong()); mix(p.count.toLong()); mix(p.credit) }
            for (c in 0 until cargoCount) mix(s.rating[c].toLong())
            // Only once worked out, so a world with no service yet keeps its checksum.
            if (s.service >= 0) mix(700L + s.service)
        }
        for (k in signals.keys.sorted()) mix(k.toLong() * 31 + signals.getValue(k))
        for (k in stationTiles.keys.sorted()) mix(k.toLong() * 31 + stationTiles.getValue(k))
        for (k in depotTiles.keys.sorted()) mix(k.toLong() * 31 + depotTiles.getValue(k))
        for (s in stations) if (s != null) { mix(s.building.toLong()); mix(s.buildingYear.toLong()); mix(s.buildingFacing.toLong()) }
        for (k in reserved.keys.sorted()) mix(k.toLong() * 31 + reserved.getValue(k))
        for (k in closed.keys.sorted()) mix(k.toLong() * 31 + closed.getValue(k))
        for (k in kinks.keys.sorted()) mix(k.toLong() * 31 + kinks.getValue(k))
        for (k in fences.sorted()) mix(k.toLong())
        // Only once there are some, so an old game's checksum stays as it was.
        if (priorityTrack.isNotEmpty() || priorityRoad.isNotEmpty()) {
            mix(300L + priorityTrack.size); for (k in priorityTrack.keys.sorted()) mix(k.toLong() * 17 + priorityTrack.getValue(k))
            mix(400L + priorityRoad.size); for (k in priorityRoad.keys.sorted()) mix(k.toLong() * 19 + priorityRoad.getValue(k))
        }
        for (c in companies) if (c.priorityOwed != 0L) { mix(500L + c.id); mix(c.priorityOwed) }
        for (t in trains) if (t != null && t.dugDays != 0) { mix(600L + t.id); mix(t.dugDays.toLong()) }
        // Stores, stocks and contracts only with stockpiles, so older games keep their checksum.
        if (settings.stockpiles) {
            mix(if (settings.contracts) 801L else 800L)
            for (ind in industries) for (c in 0 until cargoCount) { mix(ind.store[c].toLong()); mix(ind.stock[c].toLong()); mix(ind.broughtBy[c].toLong()); mix(ind.broughtByLast[c].toLong()) }
            for (ind in industries) mix(ind.work.toLong())
            mix(contracts.size.toLong())
            for (k in contracts) {
                mix(k.cargo.toLong()); mix(k.industry.toLong()); mix(k.town.toLong()); mix(k.amount.toLong()); mix(k.months.toLong()); mix(k.season.toLong())
                mix(k.until.toLong()); mix(k.reward); mix(k.penalty); mix(k.status.toLong()); mix(k.company.toLong()); mix(k.offerUntil.toLong())
                mix(k.count.toLong()); mix(k.lastCount.toLong()); mix(k.met.toLong()); mix(k.misses.toLong()); mix(if (k.started) 1L else 0L)
                if (k.racers.isNotEmpty()) { mix(k.raceUntil.toLong()); for (a in k.racers) { mix(a.company.toLong()); mix(a.count.toLong()) } }
            }
        }
        // Era costs only when on, so older games keep their checksum.
        if (settings.eraCosts) mix(910L)
        if (records && rivalNewsOn != -RIVAL_NEWS_DAYS) mix(920L + rivalNewsOn)
        // Equipment only with handling, so older games keep their checksum.
        if (settings.handling) {
            mix(900L)
            for (s in stations) if (s != null && s.equipment != 0) { mix(s.id.toLong()); mix(s.equipment.toLong()) }
            for (c in companies) mix(c.handlingOwed)
        }
        if (records) recordsChecksum(::mix)
        energyChecksum(::mix)
        maglevChecksum(::mix)
        hyperloopChecksum(::mix)
        autonomyChecksum(::mix)
        futureIndustryChecksum(::mix)
        for (k in roadStops.keys.sorted()) mix(k.toLong() * 31 + roadStops.getValue(k))
        for (k in saltDepots.sorted()) mix(k.toLong() * 7)
        for (v in roadVehicles) if (v != null) { mix(v.depot.toLong()); mix(v.noDepotUntil); mix(v.wreckedFor.toLong()); mix(v.leave.toLong()) }
        for (v in ships) if (v != null) { mix(v.depot.toLong()); mix(v.noDepotUntil) }
        for (v in aircraft) if (v != null) { mix(v.depot.toLong()); mix(v.wreckedFor.toLong()) }
        for (v in roadVehicles) if (v != null) { mix(v.id.toLong()); mix(v.at.toLong()); mix(v.along.toLong()); mix(v.speed.toLong()); for (c in v.cargo) for (p in c) mix(p.count.toLong()) }
        for (k in sheds.sorted()) mix(-k.toLong() * 4099 - (shedYears[k] ?: 0))
        for (k in canals.sorted()) mix(k.toLong() * 3)
        for (k in locks.keys.sorted()) mix(k.toLong() * 5 + locks.getValue(k))
        for (k in docks.keys.sorted()) mix(k.toLong() * 11 + docks.getValue(k))
        for (k in buoys.keys.sorted()) mix(k.toLong() * 13 + buoys.getValue(k))
        for (v in ships) if (v != null) { mix(v.id.toLong()); mix(v.x.toLong()); mix(v.y.toLong()); mix(v.speed.toLong()); mix(v.waiting.toLong()); for (c in v.cargo) for (p in c) mix(p.count.toLong()) }
        for (a in airports) if (a != null) { mix(a.id.toLong()); mix(a.station.toLong()); mix(if (a.ils) 1L else 0L); mix(if (a.deice) 1L else 0L) }
        for (v in aircraft) if (v != null) { mix(v.id.toLong()); mix(v.x.toLong()); mix(v.y.toLong()); mix(v.altitude.toLong()); mix(v.heading.toLong()); mix(v.landing.toLong()); mix(v.route.toLong()); mix(v.node.toLong()); mix(v.stand.toLong()); mix(v.state.toLong()); mix(v.waiting.toLong()); for (c in v.cargo) for (p in c) mix(p.count.toLong()) }
        for (s in spans) if (s != null) { mix(s.x0.toLong()); mix(s.y0.toLong()); mix(s.x1.toLong()); mix(s.y1.toLong()); mix(s.height.toLong()); if (records) mix(s.owner.toLong()); if (s.road) mix(1000L + s.roadKind) }
        for (t in trains) if (t != null) {
            mix(t.formation.size.toLong())
            for (car in t.formation) { mix(car.model.toLong()); mix(car.cargo.toLong()) }
        }
        for (t in trains) {
            if (t == null) continue
            mix(t.id.toLong()); mix(t.nose.toLong()); mix(t.speed.toLong()); mix(t.waiting.toLong()); mix(t.order.toLong())
            for (c in t.cargo) for (p in c) { mix(p.dest.toLong()); mix(p.count.toLong()) }
            mix(t.profitThisYear); mix(t.reliability.toLong()); mix(t.brokenFor.toLong()); mix(t.depot.toLong()); mix(t.noDepotUntil)
            mix(t.headOn.toLong()); mix(if (t.stuck) 1L else 0L); mix(if (t.held) 1L else 0L); mix(t.aside.toLong()); mix(t.asideTicks.toLong())
            mix(t.turnIn.toLong()); mix(t.leave.toLong())
            mix(t.wreckedFor.toLong()); mix(if (t.signalled) 1L else 0L)
            for (st in t.steps) mix(st.toLong())
        }
        return h
    }

    companion object {
        const val MAX_HEIGHT = 24
        /** Tiles a side in a block the renderer redraws together; map sides are a multiple of it. */
        const val CHUNK = 16
        /** Tiles a side in a block whose changes are counted together, for the renderer: small, so building redraws little. */
        const val BLOCK = 4
    }
}

package com.rm.interchange.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.dp
import com.rm.interchange.map.Sheets
import com.rm.interchange.map.View
import com.rm.interchange.server.GameThread
import com.rm.interchange.sim.Autorenew
import com.rm.interchange.sim.Calendar
import com.rm.interchange.sim.VehicleKind
import com.rm.interchange.sim.World
import com.rm.interchange.sim.WorldView
import com.rm.interchange.sim.price
import com.rm.interchange.sim.vehicleRef
import kotlinx.coroutines.delay

/** What a card shows of the game at one moment. */
class CardFeed(val view: WorldView?, val network: WorldView?, val day: Int, val money: Long)

/**
 * What the game screen lends the cards and the full map, which on desktop are drawn over it by the window host: the
 * game, the camera and what's being picked on the map. Made anew with the game screen. On the UI thread.
 */
class GameCards internal constructor(
    val runner: GameThread, val world: World, val view: View, val sheets: Sheets, val windows: OpenWindows,
    private val copyPick: MutableState<CopyPick?>, internal val overview: OverviewOptions,
) {
    /** The vehicle having stops added by tapping the map, if any. */
    var adding by mutableStateOf<Selection?>(null)
    /** The map's size in pixels, and how many of them a dp is. */
    var mapSize by mutableStateOf(Size.Zero)
    var density = 1f
    /** Puts the tools away, for picking a vehicle to copy. */
    var inspect: () -> Unit = {}
    var listHeight by mutableStateOf(320.dp)
    val attention = AttentionFeed()
    /** Keeps the map on a vehicle, in the part with no window over it. */
    val follow = com.rm.interchange.map.Follow(world, view).also {
        it.spot = {
            if (mapSize.width <= 0f) 0f to 0f
            else windows.clearSpot(mapSize.width / density, mapSize.height / density).let { s -> s.x * density - mapSize.width / 2 to s.y * density - mapSize.height / 2 }
        }
    }
    /** The game for the cards on desktop, a few times a second. */
    var feed by mutableStateOf<CardFeed?>(null)
        private set

    /** Opens [pane]'s card, clear of [at], the point of the map tapped for it in pixels. */
    fun open(pane: Selection, at: Offset? = null) = windows.open(pane, at?.let { Spot(it.x / density, it.y / density) })

    /** Moves the map to ([x], [y]), to a part of it with no window over it. Returns where that is, in pixels. */
    fun go(x: Float, y: Float): Offset {
        view.focusX = x
        view.focusY = y
        val middle = Offset(mapSize.width / 2, mapSize.height / 2)
        if (mapSize.width <= 0f) return middle
        val spot = windows.clearSpot(mapSize.width / density, mapSize.height / density).let { Offset(it.x * density, it.y * density) }
        val by = spot - middle
        if (by.getDistance() < 2f) return middle
        view.pan(by.x, by.y)
        return spot
    }

    /** Shows tiles [a] and [b] of the map together. */
    fun frame(a: Int, b: Int) {
        if (mapSize.width <= 0f) return
        val w = world.width
        view.frame(a % w + 0.5f, a / w + 0.5f, b % w + 0.5f, b / w + 0.5f, mapSize.width, mapSize.height)
    }

    /** Goes to a vehicle and opens its card. */
    fun show(v: ShowVehicle) {
        copyPick.value = null
        adding = null
        val at = go(v.x, v.y)
        open(
            when (v.kind) {
                ShowVehicle.TRAIN -> Selection.Train(v.id)
                ShowVehicle.ROAD -> Selection.RoadVehicle(v.id)
                ShowVehicle.SHIP -> Selection.Ship(v.id)
                else -> Selection.Aircraft(v.id)
            },
            at,
        )
    }

    /** Follows the vehicle whose card is in front, or lets go; false with no such card. */
    fun followCard(): Boolean {
        if (follow.ref >= 0) { follow.stop(); return true }
        follow.start(when (val s = windows.card) {
            is Selection.Train -> vehicleRef(Autorenew.TRAIN, s.id)
            is Selection.RoadVehicle -> vehicleRef(Autorenew.ROAD, s.id)
            is Selection.Ship -> vehicleRef(Autorenew.SHIP, s.id)
            is Selection.Aircraft -> vehicleRef(Autorenew.AIRCRAFT, s.id)
            else -> return false
        })
        return true
    }

    /** Goes to station [id] and opens its card. */
    fun showStation(id: Int) {
        val s = runner.view?.stations?.firstOrNull { it.id == id } ?: return
        open(Selection.Station(id), go(s.x, s.y))
    }

    /** Starts copying vehicles of [kind] into depot [depot], or stops. */
    fun pickCopy(kind: Int, depot: Int, count: Int) {
        val active = copyPick.value
        copyPick.value = if (active?.kind == kind && active.depot == depot) null else CopyPick(kind, depot, count)
        adding = null
        inspect()
    }

    internal fun copying(kind: Int, depot: Int) = copyPick.value?.let { it.kind == kind && it.depot == depot } == true

    internal fun addTo(sel: Selection) {
        copyPick.value = null
        adding = if (adding == sel) null else sel
    }

    /** Lets go of adding stops or copying once the card doing it has closed. */
    fun dropClosed(airports: WorldView?) {
        adding?.let { if (!windows.isOpen(it)) adding = null }
        val c = copyPick.value ?: return
        val open = windows.any { p ->
            when (p) {
                is Selection.Depot -> c.kind == ShowVehicle.TRAIN && c.depot == p.id
                is Selection.Garage -> c.kind == ShowVehicle.ROAD && c.depot == p.id
                is Selection.Shipyard -> c.kind == ShowVehicle.SHIP && c.depot == p.id
                is Selection.Airport -> c.kind == ShowVehicle.AIRCRAFT && airports?.airports?.any { it.id == p.id && it.depot == c.depot } == true
                else -> false
            }
        }
        if (!open) copyPick.value = null
    }

    internal fun sample(network: State<WorldView?>) {
        val was = feed
        if (was == null || was.view !== runner.view || was.network !== network.value || was.day != runner.day || was.money != runner.money) {
            feed = CardFeed(runner.view, network.value, runner.day, runner.money)
        }
    }
}

/** Keeps the desktop's cards fed, and has the game thread work out only what something open shows. */
@Composable
internal fun FeedCards(cards: GameCards, network: State<WorldView?>) {
    val runner = cards.runner
    val world = cards.world
    val windows = cards.windows
    val framed = windows.desktop
    LaunchedEffect(cards, framed) {
        while (framed) {
            cards.sample(network)
            delay(CARD_MILLIS)
        }
    }
    val o = cards.overview
    val wantsNetwork = (windows.isOpen(Win.Map) && (o.links.value || o.link.value != null || o.demand.value || o.pair.value != null)) || windows.any {
        it is TownPane || it is Selection.Station || it is Selection.Train || it is Selection.RoadVehicle || it is Selection.Ship || it is Selection.Aircraft
    }
    LaunchedEffect(runner, wantsNetwork) { runner.showNetwork = wantsNetwork }
    // The forecast is worked out only while the weather card is open.
    val weatherOpen = windows.isOpen(Selection.Weather)
    LaunchedEffect(runner, weatherOpen) {
        if (!weatherOpen) { runner.forecastAt = -1; return@LaunchedEffect }
        while (true) {
            withFrameNanos {
                runner.forecastAt = world.index(cards.view.focusX.toInt().coerceIn(0, world.width - 1), cards.view.focusY.toInt().coerceIn(0, world.height - 1))
            }
        }
    }
    DisposableEffect(runner) { onDispose { runner.showNetwork = false; runner.forecastAt = -1 } }
}

/** The card for [sel], from [feed]. One whose subject is gone closes. */
@Composable
fun SelectionCard(cards: GameCards, sel: Selection, feed: CardFeed, modifier: Modifier) {
    val wv = feed.view
    val world = cards.world
    val windows = cards.windows
    val send = cards.runner::request
    val close = { windows.close(sel) }
    val year = Calendar.year(world.startYear, feed.day)
    val money = feed.money
    val price = { base: Long -> world.price(base) }
    val show = { x: Float, y: Float -> cards.go(x, y); windows.giveWay(sel) }
    val addStops = { cards.addTo(sel) }
    val adding = cards.adding == sel
    CompositionLocalProvider(
        LocalSheets provides cards.sheets, LocalBuyListHeight provides cards.listHeight, LocalPrices provides wv?.prices,
        LocalEnergy provides (wv?.energy == true), LocalNetwork provides feed.network, LocalCards provides cards,
    ) {
        if (sel is Selection.Tile) InspectCard(world, sel.x, sel.y, { windows.open(TownPane(it)) }, close, modifier)
        else if (wv != null) when (sel) {
            is Selection.Tile -> {}
            Selection.Weather -> wv.weather?.let { w ->
                val v = cards.view
                WeatherCard(world, w, v.focusX.toInt().coerceIn(0, world.width - 1), v.focusY.toInt().coerceIn(0, world.height - 1), wv.forecast, wv.droneOutlook, close, modifier)
            }
            is Selection.Train -> {
                val t = wv.trains.firstOrNull { it.id == sel.id }
                if (t == null) Gone(windows, sel)
                else {
                    if (t.wrecked) StopAdding(cards, sel)
                    TrainCard(wv, world.roster, t, year, money, price, adding, addStops, send, show, close, modifier)
                }
            }
            is Selection.RoadVehicle -> {
                val v = wv.roadVehicles.firstOrNull { it.id == sel.id }
                if (v == null) Gone(windows, sel)
                else {
                    if (v.wrecked) StopAdding(cards, sel)
                    RoadVehicleCard(wv, world.roster, v, year, money, price, adding, addStops, send, show, close, modifier)
                }
            }
            is Selection.Ship -> {
                val v = wv.ships.firstOrNull { it.id == sel.id }
                if (v == null) Gone(windows, sel)
                else ShipCard(wv, world.roster, v, year, money, price, adding, addStops, send, show, close, modifier)
            }
            is Selection.Aircraft -> {
                val v = wv.aircraft.firstOrNull { it.id == sel.id }
                if (v == null) Gone(windows, sel)
                else {
                    if (v.wrecked) StopAdding(cards, sel)
                    AircraftCard(wv, world.roster, v, year, money, price, adding, addStops, send, show, close, modifier)
                }
            }
            is Selection.Depot -> if (world.depots.getOrNull(sel.id) == null) Gone(windows, sel) else DepotCard(
                wv, world.roster, sel.id, year, money, price, send, { cards.open(Selection.Train(it)) },
                cards.copying(ShowVehicle.TRAIN, sel.id), { cards.pickCopy(ShowVehicle.TRAIN, sel.id, it) }, close, modifier,
            )
            is Selection.Garage -> if (world.depots.getOrNull(sel.id) == null) Gone(windows, sel) else GarageCard(
                wv, world.roster, sel.id, year, money, price, send, { cards.open(Selection.RoadVehicle(it)) },
                cards.copying(ShowVehicle.ROAD, sel.id), { cards.pickCopy(ShowVehicle.ROAD, sel.id, it) }, close, modifier,
            )
            is Selection.Shipyard -> if (world.depots.getOrNull(sel.id) == null) Gone(windows, sel) else ShipyardCard(
                wv, world.roster, sel.id, year, money, price, send, { cards.open(Selection.Ship(it)) },
                cards.copying(ShowVehicle.SHIP, sel.id), { cards.pickCopy(ShowVehicle.SHIP, sel.id, it) }, close, modifier,
            )
            is Selection.Airport -> {
                val a = wv.airports.firstOrNull { it.id == sel.id }
                if (a == null) Gone(windows, sel)
                else AirportCard(
                    wv, world.roster, a, year, money, price, send, { cards.open(Selection.Aircraft(it)) },
                    cards.copying(ShowVehicle.AIRCRAFT, a.depot), { cards.pickCopy(ShowVehicle.AIRCRAFT, a.depot, it) }, close, modifier,
                )
            }
            is Selection.Station -> {
                val s = wv.stations.firstOrNull { it.id == sel.id }
                if (s == null) Gone(windows, sel)
                else StationCard(wv, world.roster, s, s.handling, s.flows, money, send, { kind, id ->
                    cards.open(when (kind) {
                        VehicleKind.ROAD -> Selection.RoadVehicle(id)
                        VehicleKind.SHIP -> Selection.Ship(id)
                        VehicleKind.AIRCRAFT -> Selection.Aircraft(id)
                        else -> Selection.Train(id)
                    })
                }, close, modifier)
            }
        }
    }
}

/** A wreck takes no more stops. */
@Composable
private fun StopAdding(cards: GameCards, sel: Selection) { LaunchedEffect(sel) { if (cards.adding == sel) cards.adding = null } }

/** The full map, over [cards]' game. */
@Composable
fun OverviewPane(cards: GameCards, onClose: () -> Unit) {
    // The map's sheets, for the vehicle pictures in the link window.
    CompositionLocalProvider(LocalSheets provides cards.sheets) {
        OverviewWindow(
            cards.runner, cards.view, cards.mapSize, cards.overview, cards.world.roster,
            onVehicle = { mode, id ->
                val wv = cards.runner.networkView ?: cards.runner.view
                val at = when (mode) {
                    ShowVehicle.TRAIN -> wv?.trains?.firstOrNull { it.id == id }?.let { it.x to it.y }
                    ShowVehicle.ROAD -> wv?.roadVehicles?.firstOrNull { it.id == id }?.let { it.x to it.y }
                    ShowVehicle.SHIP -> wv?.ships?.firstOrNull { it.id == id }?.let { it.x to it.y }
                    else -> wv?.aircraft?.firstOrNull { it.id == id }?.let { it.x to it.y }
                }
                if (at != null) {
                    if (!cards.windows.desktop) cards.overview.link.value = null
                    cards.windows.giveWay(Win.Map)
                    cards.show(ShowVehicle(mode, id, at.first, at.second))
                }
            },
            onGo = { x, y -> cards.go(x, y); cards.windows.giveWay(Win.Map) },
            onClose = onClose,
        )
    }
}

/** How often the desktop's cards take up the game's latest view. */
private const val CARD_MILLIS = 100L

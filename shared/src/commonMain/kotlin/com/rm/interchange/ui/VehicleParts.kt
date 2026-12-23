package com.rm.interchange.ui

import com.rm.interchange.res.*
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringArrayResource
import org.jetbrains.compose.resources.stringResource
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.withFrameNanos
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.rm.interchange.sim.AircraftView
import com.rm.interchange.sim.Engine
import com.rm.interchange.sim.EnergyView
import com.rm.interchange.sim.Traction
import com.rm.interchange.sim.Drones
import com.rm.interchange.sim.Flight
import com.rm.interchange.sim.Order
import com.rm.interchange.sim.RoadVehicleView
import com.rm.interchange.sim.ShipView
import com.rm.interchange.sim.TrainView
import com.rm.interchange.sim.WorldView

/*
 * The pieces every vehicle's card is made of, so trains, road vehicles, ships and aircraft look alike: the picture
 * and what it's doing, its numbers under Heads, its orders as a numbered list and its buttons.
 */

/**
 * The top of a vehicle's card: [e]'s picture, its [model] and [status] in [statusColour], and [owner] if it's someone
 * else's. A status that ends in its speed, [kmh], stays on one line with a long name in it cut short.
 */
@Composable
fun VehicleHeader(e: Engine, model: String, status: String, statusColour: Color, kmh: Int, owner: String? = null) {
    val c = LocalColors.current
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(KitSpace.Inline)) {
        PictureBox { VehiclePicture(e, Modifier.fillMaxSize()) }
        Column(Modifier.weight(1f).semantics(mergeDescendants = true) {}, verticalArrangement = Arrangement.spacedBy(KitSpace.Tight)) {
            Text(model, color = c.text, style = KitType.RowTitle, maxLines = 2, overflow = TextOverflow.Ellipsis)
            val speed = ", " + stringResource(Res.string.kmh, kmh)
            if (status.endsWith(speed)) Row {
                Text(status.removeSuffix(speed), color = statusColour, style = KitType.Body, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                Text(speed, color = statusColour, style = KitType.Body, maxLines = 1, softWrap = false)
            } else Text(status, color = statusColour, style = KitType.Body, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (owner != null) Text(stringResource(Res.string.owned_by, owner), color = c.textDim, style = KitType.Dim, maxLines = 1)
        }
    }
}

/** What the vehicle can carry, as a cargo with how much it has on board. */
class VehicleLoad(val cargo: Int, val load: Int, val capacity: Int)

/**
 * A vehicle's numbers: under Running its speed [kmh] and [top] speed, its [age] (lit when [old]) and [reliability] in
 * percent, then [extra] facts; under Profit this year's and last year's; and under Load each of [loads].
 */
@Composable
fun VehicleStats(
    kmh: Int, top: Int, age: Int, old: Boolean, reliability: Int, profitThisYear: Long, profitLastYear: Long, loads: List<VehicleLoad>,
    extra: List<Pair<String, String>> = emptyList(), dieselTop: Int = top, curveKmh: Int = 0, energy: EnergyView? = null,
) {
    val c = LocalColors.current
    Head(stringResource(Res.string.head_running))
    StatColumns(
        listOf(
            stringResource(Res.string.speed) to stringResource(Res.string.kmh, kmh),
            stringResource(Res.string.top_speed) to if (dieselTop != top) stringResource(Res.string.kmh_dual, top, dieselTop) else stringResource(Res.string.kmh, top),
            stringResource(Res.string.age) to pluralStringResource(Res.plurals.years_n, age, age),
        ),
        valueColours = listOf(if (curveKmh > 0) c.warn else null, null, if (old) c.warn else null),
    )
    if (curveKmh > 0) InfoRow(stringResource(Res.string.curve_limit), stringResource(Res.string.kmh, curveKmh), valueColour = c.warn)
    FillBarRow(stringResource(Res.string.reliability), reliability / 100f)
    if (energy != null) {
        val hydrogen = energy.store == Traction.HYDROGEN
        val state = when {
            energy.flat -> stringResource(Res.string.energy_flat)
            energy.charging -> stringResource(if (hydrogen) Res.string.energy_refuelling else Res.string.energy_charging)
            else -> null
        }
        val level = if (energy.range > 0) energy.charge.toFloat() / energy.range else 0f
        val tiles = stringResource(Res.string.energy_tiles, energy.charge, energy.range)
        FillBarRow(
            stringResource(if (hydrogen) Res.string.tank else Res.string.charge), level,
            if (state != null) "$state, $tiles" else tiles,
            colour = if (energy.flat) c.bad else if (level < 0.25f) c.warn else null,
        )
    }
    for ((label, value) in extra) InfoRow(label, value)
    Head(stringResource(Res.string.head_profit))
    StatColumns(
        listOf(stringResource(Res.string.this_year) to money(profitThisYear), stringResource(Res.string.last_year) to money(profitLastYear)),
        valueColours = listOf(if (profitThisYear < 0) c.bad else null, if (profitLastYear < 0) c.bad else null),
    )
    if (loads.isNotEmpty()) {
        Head(stringResource(Res.string.head_load))
        for (l in loads) {
            CargoRow(l.cargo, stringResource(Res.string.load_of, l.load, l.capacity), share = if (l.capacity > 0) l.load.toFloat() / l.capacity else 0f)
        }
    }
}

/** A warning when a leg between charge points is longer than [energy]'s range. */
@Composable
fun RangeWarning(energy: EnergyView?) {
    val check = energy?.check ?: return
    if (!check.short) return
    val c = LocalColors.current
    Text(stringResource(Res.string.range_warning, check.longest, check.range), color = c.warn, style = KitType.Dim)
}

/** The value and next service rows for a vehicle's stats; the service line only for its owner. */
@Composable
fun worthRows(value: Long, nextService: Int, mine: Boolean): List<Pair<String, String>> = listOfNotNull(
    stringResource(Res.string.vehicle_value) to money(value),
    if (!mine) null else stringResource(Res.string.next_service) to when {
        nextService < 0 -> stringResource(Res.string.servicing_off)
        nextService == 0 -> stringResource(Res.string.service_due)
        else -> pluralStringResource(Res.plurals.work_days_n, nextService, nextService)
    },
)

/** A vehicle's autorenew switch (on follows the company, shown only while the company renews) and a button to centre the map on it. */
@Composable
fun VehicleMapControls(companyRenews: Boolean, renewOff: Boolean, x: Float, y: Float, onShow: (Float, Float) -> Unit, toggleRenew: () -> Unit) {
    if (companyRenews) SwitchRow(stringResource(Res.string.autorenew), !renewOff) { toggleRenew() }
    if (x != 0f || y != 0f) ActionButton(stringResource(Res.string.show_on_map), onClick = { onShow(x, y) })
}

/** The stop a vehicle is working towards, or null if its orders are empty or it's on a depot order. */
private fun nextStop(orders: IntArray, order: Int) = if (orders.isEmpty()) null else Order.station(orders[order % orders.size]).takeIf { it >= 0 }

/** Whether a vehicle's order now is to a depot. */
private fun toDepotOrder(orders: IntArray, order: Int) = orders.isNotEmpty() && Order.isDepot(orders[order % orders.size])

/** A depot in a vehicle's orders, by the town it's nearest. */
@Composable
fun depotName(view: WorldView, id: Int): String =
    view.depotTowns[id]?.let { town -> view.towns.firstOrNull { it.id == town } }?.let { stringResource(Res.string.depot_near, it.name) }
        ?: stringResource(Res.string.depot)

/** An order's name in a line of stops: its station's, or its depot's. */
@Composable
fun orderName(view: WorldView, o: Int): String = if (Order.isDepot(o)) depotName(view, Order.depot(o)) else stationName(view, Order.station(o))

/** What a train is doing, the same line its card shows. */
@Composable
fun trainStatus(view: WorldView, t: TrainView): String {
    val target = nextStop(t.orders, t.order)
    return when {
        t.wrecked -> stringResource(Res.string.wrecked)
        t.broken -> stringResource(Res.string.broken_down)
        t.needsWires -> stringResource(Res.string.needs_wires)
        t.inDepot && t.running -> stringResource(Res.string.waiting_to_leave)
        t.inDepot -> stringResource(Res.string.in_depot)
        !t.running -> stringResource(Res.string.stopped)
        t.servicing -> stringResource(Res.string.going_for_service, t.kmh)
        t.toDepot -> stringResource(Res.string.going_to_depot, t.kmh)
        t.waiting && target != null -> stringResource(Res.string.at_station, stationName(view, target))
        t.lost -> stringResource(Res.string.lost)
        toDepotOrder(t.orders, t.order) -> stringResource(Res.string.going_to_depot, t.kmh)
        target != null -> stringResource(Res.string.heading_for, stationName(view, target), t.kmh)
        else -> stringResource(Res.string.no_stops)
    }
}

/** Lost, broken down, or stuck without wires. */
fun trainWrong(t: TrainView) = t.lost || t.broken || t.needsWires

/** What a road vehicle is doing, the same line its card shows. */
@Composable
fun roadStatus(view: WorldView, v: RoadVehicleView): String {
    val target = nextStop(v.orders, v.order)
    return when {
        v.wrecked -> stringResource(Res.string.wrecked)
        v.slid -> stringResource(Res.string.in_the_ditch)
        v.broken -> stringResource(Res.string.broken_down)
        v.inDepot && v.running -> stringResource(Res.string.waiting_to_leave)
        v.inDepot -> stringResource(Res.string.in_garage)
        !v.running -> stringResource(Res.string.stopped)
        v.servicing -> stringResource(Res.string.going_for_service, v.kmh)
        v.toDepot -> stringResource(Res.string.going_to_garage, v.kmh)
        v.waiting && target != null -> stringResource(Res.string.at_station, stationName(view, target))
        v.lost -> stringResource(Res.string.lost)
        toDepotOrder(v.orders, v.order) -> stringResource(Res.string.going_to_garage, v.kmh)
        target != null -> stringResource(Res.string.heading_for, stationName(view, target), v.kmh)
        else -> stringResource(Res.string.no_stops)
    }
}

/** Lost, broken down, or in the ditch. */
fun roadWrong(v: RoadVehicleView) = v.lost || v.broken || v.slid

/** What a ship is doing, the same line its card shows. */
@Composable
fun shipStatus(view: WorldView, v: ShipView): String {
    val target = nextStop(v.orders, v.order)
    return when {
        v.broken -> stringResource(Res.string.broken_down)
        v.inDepot && v.running -> stringResource(Res.string.waiting_to_leave)
        v.inDepot -> stringResource(Res.string.in_shipyard)
        !v.running -> stringResource(Res.string.stopped)
        v.stormbound -> stringResource(Res.string.storm_in_port)
        v.servicing -> stringResource(Res.string.going_to_shipyard, v.kmh)
        v.toDepot -> stringResource(Res.string.going_to_shipyard, v.kmh)
        v.waiting && target != null -> stringResource(Res.string.at_station, stationName(view, target))
        v.iced -> stringResource(Res.string.iced_in)
        v.lost -> stringResource(Res.string.lost)
        target != null -> stringResource(Res.string.heading_for, stationName(view, target), v.kmh)
        else -> stringResource(Res.string.no_stops)
    }
}

/** Lost, broken down, or held up by ice. */
fun shipWrong(v: ShipView) = v.lost || v.broken || v.iced

/** What an aircraft is doing, the same line its card shows. */
@Composable
fun aircraftStatus(view: WorldView, v: AircraftView): String {
    val target = nextStop(v.orders, v.order)
    val reasons = stringArrayResource(Res.array.hold_reasons)
    val reason = when (v.holdingFor) { "storm" -> 0; "fog" -> 1; "gates" -> 2; "ice" -> 3; "gear" -> 4; "snow" -> 5; "wreck" -> 7; "busy" -> 8; else -> 6 }
    return when {
        v.wrecked -> stringResource(Res.string.wrecked)
        v.broken -> stringResource(Res.string.broken_down)
        v.inDepot && v.running -> stringResource(Res.string.waiting_to_leave)
        v.inDepot -> stringResource(Res.string.in_hangar)
        !v.running && v.state == Flight.GATE -> stringResource(Res.string.stopped)
        v.grounded != Drones.FLYING && v.state == Flight.GATE -> stringResource(if (v.grounded == Drones.GROUNDED_SNOW) Res.string.grounded_snow else Res.string.grounded_wind)
        v.state == Flight.HOLD && target != null -> stringResource(Res.string.holding_over, stationName(view, target), reasons.getOrElse(reason) { "" })
        v.state == Flight.TAKEOFF -> stringResource(Res.string.taking_off)
        v.state == Flight.TAXI_OUT || v.state == Flight.TAXI_IN -> stringResource(Res.string.taxiing)
        v.state == Flight.LANDING && target != null -> stringResource(Res.string.landing_at, stationName(view, target))
        v.toDepot -> stringResource(Res.string.going_to_hangar, v.kmh)
        v.state == Flight.GATE && target != null && v.waiting -> stringResource(Res.string.at_station, stationName(view, target))
        target != null -> stringResource(Res.string.heading_for, stationName(view, target), v.kmh)
        else -> stringResource(Res.string.no_stops)
    }
}

/** Broken down, or holding over an airport. */
fun aircraftWrong(v: AircraftView) = v.broken || v.state == Flight.HOLD

/** The colour a vehicle's status line is drawn in: red for a wreck, amber when something's wrong. */
@Composable
fun statusColour(wrecked: Boolean, trouble: Boolean): Color {
    val c = LocalColors.current
    return when {
        wrecked -> c.bad
        trouble -> c.warn
        else -> c.text
    }
}

/** Which of an order's flags a kind of vehicle can be given. */
enum class OrderFlags { TRAIN, ROAD, CRAFT }

/** What a depot order does, by its [Order.depotKind]. */
@Composable
private fun depotKindName(kind: Int) = when (kind) {
    Order.DEPOT_SERVICE -> stringResource(Res.string.service_if_due)
    Order.DEPOT_STOP -> stringResource(Res.string.stop_inside)
    else -> stringResource(Res.string.go_via)
}

/** What an order says to do besides stopping, as one short line, or null if nothing. */
@Composable
private fun orderLine(o: Int): String? {
    if (Order.isDepot(o)) return depotKindName(Order.depotKind(o))
    val parts = ArrayList<String>()
    if (Order.has(o, Order.VIA)) parts += stringResource(Res.string.go_via)
    if (Order.has(o, Order.FULL_LOAD)) parts += stringResource(Res.string.full_load)
    else if (Order.has(o, Order.FULL_LOAD_ANY)) parts += stringResource(Res.string.full_load_any)
    if (Order.has(o, Order.NO_LOAD)) parts += stringResource(Res.string.no_loading)
    if (Order.has(o, Order.UNLOAD)) parts += stringResource(Res.string.unload_all)
    if (Order.has(o, Order.TRANSFER)) parts += stringResource(Res.string.transfer)
    if (Order.waitDays(o) > 0) parts += pluralStringResource(Res.plurals.wait_days_n, Order.waitDays(o), Order.waitDays(o))
    if (Order.has(o, Order.SKIP_IF_NOTHING)) parts += stringResource(Res.string.skip_if_nothing)
    return parts.takeIf { it.isNotEmpty() }?.joinToString("  ·  ")
}

/**
 * One stop in a vehicle's orders: its number, lit when it's the [current] one, the kind of stop's [glyph], the
 * station's name and what to do there. Tapping it opens it, [open], with [below] under it.
 */
@Composable
private fun OrderRow(number: Int, name: String, line: String?, glyph: Glyph, current: Boolean, open: Boolean, onClick: () -> Unit, below: @Composable () -> Unit) {
    val c = LocalColors.current
    val shape = RoundedCornerShape(KitSpace.Corner)
    // Opened, the stop and what's under it scroll into sight, once they're laid out.
    val sight = remember { BringIntoViewRequester() }
    LaunchedEffect(open) {
        if (open) {
            withFrameNanos { }
            sight.bringIntoView()
        }
    }
    Column(
        Modifier
            .fillMaxWidth()
            .bringIntoViewRequester(sight)
            .clip(shape)
            .background(if (open) c.lit.copy(alpha = LIT_TINT).compositeOver(c.button) else c.button)
            .border(2.dp, if (open) c.lit else c.button, shape)
            .padding(horizontal = KitSpace.RowAcross, vertical = KitSpace.RowDown),
        verticalArrangement = Arrangement.spacedBy(KitSpace.Gap),
    ) {
        Row(
            Modifier.fillMaxWidth().semantics(mergeDescendants = true) { selected = open }.clickable(role = Role.Button, onClick = onClick),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(KitSpace.Inline),
        ) {
            Box(
                Modifier.size(24.dp).clip(CircleShape).background(if (current) c.lit else c.page),
                contentAlignment = Alignment.Center,
            ) {
                Text(number.toString(), color = if (current) c.onLit else c.text, style = KitType.Small, textAlign = TextAlign.Center)
            }
            GlyphIcon(glyph, c.textDim, Modifier.size(KitSpace.Glyph))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Text(name, color = c.text, style = KitType.RowTitle, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (line != null) Text(line, color = c.textDim, style = KitType.Dim, maxLines = 2)
            }
        }
        if (open) below()
    }
}

/**
 * Which stop is open: the [nth] time [place] comes in the orders, so it stays open as stops move or the orders change.
 * A place is a station id, -2 less a depot's id, or [Int.MIN_VALUE] for a conditional order.
 */
private data class OpenStop(val place: Int, val nth: Int)

/** Where order [o] goes, as an [OpenStop] place; conditional orders share one, told apart by their count. */
private fun placeOf(o: Int) = when {
    Order.isCond(o) -> Int.MIN_VALUE
    Order.isDepot(o) -> -2 - Order.depot(o)
    else -> Order.station(o)
}

/** Where [stop] is in [orders] now, or -1 if it's gone. */
private fun place(orders: IntArray, stop: OpenStop?): Int {
    if (stop == null) return -1
    var seen = 0
    for ((i, o) in orders.withIndex()) if (placeOf(o) == stop.place && seen++ == stop.nth) return i
    return -1
}

/** The stop at [i] in [orders], as an [OpenStop]. */
private fun stopAt(orders: IntArray, i: Int): OpenStop {
    val p = placeOf(orders[i])
    return OpenStop(p, (0 until i).count { placeOf(orders[it]) == p })
}

/** How long an edit to the orders waits to come back from the game before more edits are let through anyway. */
private const val EDIT_WAIT_MS = 1500L

/**
 * Sends edits of a vehicle's [orders] through [set]. The orders as they were when an edit was sent: until they
 * change, the next edit would work from old orders and undo it, so edits wait for it to come back.
 */
class OrderEdits(private val orders: IntArray, private val sentFrom: MutableState<IntArray?>, private val set: (IntArray) -> Unit) {
    val waiting get() = sentFrom.value?.contentEquals(orders) == true

    fun send(new: IntArray) {
        if (waiting) return
        sentFrom.value = orders
        set(new)
    }
}

/** The [OrderEdits] for [vehicle]'s [orders], letting edits through again after a while if the orders never change. */
@Composable
fun rememberOrderEdits(vehicle: Int, orders: IntArray, set: (IntArray) -> Unit): OrderEdits {
    val sentFrom = remember(vehicle) { mutableStateOf<IntArray?>(null) }
    LaunchedEffect(sentFrom.value) {
        if (sentFrom.value != null) {
            delay(EDIT_WAIT_MS)
            sentFrom.value = null
        }
    }
    return OrderEdits(orders, sentFrom, set)
}

/**
 * A vehicle's [orders] as a numbered list, the one at [order] lit, and a tap on one opening what can be changed about
 * it: what [flags] lets this kind of vehicle do there, how long to wait, moving it and taking it off. [set] sends the
 * new orders. [stopGlyph] marks each stop, the waypoint glyph for waypoints and buoys. [vehicle] keys what's open.
 */
@Composable
fun OrdersList(view: WorldView, vehicle: Int, orders: IntArray, order: Int, flags: OrderFlags, stopGlyph: Glyph, edits: OrderEdits? = null, set: (IntArray) -> Unit) {
    val c = LocalColors.current
    val edits = edits ?: rememberOrderEdits(vehicle, orders, set)
    var open by remember(vehicle) { mutableStateOf<OpenStop?>(null) }
    fun send(new: IntArray, opened: OpenStop?) {
        if (edits.waiting) return
        open = opened
        edits.send(new)
    }
    if (orders.isEmpty()) {
        Text(stringResource(Res.string.no_stops), color = c.textDim, style = KitType.Body)
        return
    }
    val stations = remember(view.stations) { view.stations.associateBy { it.id } }
    val at = place(orders, open)
    for ((i, o) in orders.withIndex()) {
        val s = stations[Order.station(o)]
        val depot = Order.isDepot(o)
        val cond = Order.isCond(o)
        OrderRow(
            i + 1,
            when {
                cond -> condText(view, o)
                depot -> depotName(view, Order.depot(o))
                else -> s?.name?.takeIf { it.isNotEmpty() } ?: stringResource(Res.string.station_n, Order.station(o) + 1)
            },
            if (cond) null else orderLine(o),
            if (depot || cond) Glyph.Depot else if (s?.waypoint == true) Glyph.Waypoint else stopGlyph,
            current = i == order % orders.size, open = i == at, onClick = { open = if (at == i) null else stopAt(orders, i) },
        ) {
            OrderEditor(view, o, flags, i, orders.size, change = { new -> send(orders.copyOf().also { a -> a[i] = new }, open) }, move = { to ->
                val a = ordersSwapped(orders, i, to)
                send(a, stopAt(a, to))
            }) {
                send(ordersWithout(orders, i), null)
            }
        }
    }
    // A condition needs orders to jump between, and the list can only grow by so much.
    if (orders.size < Order.ORDERS_MOST) {
        ActionButton(stringResource(Res.string.add_condition)) { send(orders + newCondition(), stopAt(orders + newCondition(), orders.size)) }
    }
}

/** What loading an order says: as usual, full of every cargo, full of any cargo or nothing. */
private val LOADING = listOf(0, Order.FULL_LOAD, Order.FULL_LOAD_ANY, Order.NO_LOAD)
/** What unloading an order says: as usual, everything off or everything off to change. */
private val UNLOADING = listOf(0, Order.UNLOAD, Order.TRANSFER)

/** The controls for order [o], at [at] of [count]: its flags, its wait, moving it up or down and removing it. */
@Composable
private fun OrderEditor(view: WorldView, o: Int, flags: OrderFlags, at: Int, count: Int, change: (Int) -> Unit, move: (Int) -> Unit, remove: () -> Unit) {
    val c = LocalColors.current
    if (Order.isDepot(o) || Order.isCond(o)) {
        if (Order.isCond(o)) CondEditor(view, o, count, change)
        else {
            val kinds = Order.DEPOT_KINDS.toList()
            val names = kinds.map { depotKindName(it) }
            SegmentedChoice(kinds, Order.depotKind(o), { names[kinds.indexOf(it)] }, perRow = 3) { change(Order.toDepot(Order.depot(o), it)) }
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(KitSpace.Gap)) {
            Box(Modifier.weight(1f))
            SquareButton(Glyph.Up, stringResource(Res.string.move_up), 32.dp, enabled = at > 0) { move(at - 1) }
            SquareButton(Glyph.Down, stringResource(Res.string.move_down), 32.dp, enabled = at < count - 1) { move(at + 1) }
            SquareButton(Glyph.Remove, stringResource(Res.string.remove_stop), 32.dp, onClick = remove)
        }
        return
    }
    if (flags != OrderFlags.CRAFT) {
        val loading = LOADING.firstOrNull { it != 0 && Order.has(o, it) } ?: 0
        val names = listOf(stringResource(Res.string.load_as_usual), stringResource(Res.string.full_load), stringResource(Res.string.full_load_any), stringResource(Res.string.no_loading))
        SegmentedChoice(LOADING, loading, { names[LOADING.indexOf(it)] }, perRow = 2) { change((o and (Order.FULL_LOAD or Order.FULL_LOAD_ANY or Order.NO_LOAD).inv()) or it) }
    }
    if (flags == OrderFlags.TRAIN) {
        val unloading = UNLOADING.firstOrNull { it != 0 && Order.has(o, it) } ?: 0
        val names = listOf(stringResource(Res.string.unload_as_usual), stringResource(Res.string.unload_all), stringResource(Res.string.transfer))
        SegmentedChoice(UNLOADING, unloading, { names[UNLOADING.indexOf(it)] }, perRow = 3) { change((o and (Order.UNLOAD or Order.TRANSFER).inv()) or it) }
    }
    if (flags == OrderFlags.TRAIN || flags == OrderFlags.ROAD) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(KitSpace.Gap)) {
            if (flags == OrderFlags.TRAIN) {
                TogglePill(stringResource(Res.string.go_via), Order.has(o, Order.VIA), Modifier.weight(1f)) { change(Order.toggle(o, Order.VIA)) }
            }
            TogglePill(stringResource(Res.string.skip_if_nothing), Order.has(o, Order.SKIP_IF_NOTHING), Modifier.weight(1f)) { change(Order.toggle(o, Order.SKIP_IF_NOTHING)) }
        }
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(KitSpace.Gap)) {
        val wait = Order.waitDays(o)
        SquareButton(Glyph.Minus, stringResource(Res.string.wait_less), 32.dp, enabled = wait > 0) { change(Order.withWait(o, wait - 1)) }
        Text(
            pluralStringResource(Res.plurals.wait_days_n, wait, wait), color = c.text, style = KitType.Value,
            textAlign = TextAlign.Center, maxLines = 1, modifier = Modifier.weight(1f),
        )
        SquareButton(Glyph.Plus, stringResource(Res.string.wait_more), 32.dp, enabled = wait < Order.MAX_WAIT_DAYS) { change(Order.withWait(o, wait + 1)) }
        Box(Modifier.size(KitSpace.Gap))
        SquareButton(Glyph.Up, stringResource(Res.string.move_up), 32.dp, enabled = at > 0) { move(at - 1) }
        SquareButton(Glyph.Down, stringResource(Res.string.move_down), 32.dp, enabled = at < count - 1) { move(at + 1) }
        SquareButton(Glyph.Remove, stringResource(Res.string.remove_stop), 32.dp, onClick = remove)
    }
}

/** The button under a vehicle's orders that starts and ends adding stops by tapping stations on the map, gone when [full]. */
@Composable
fun addStopsTile(adding: Boolean, full: Boolean, onClick: () -> Unit) =
    if (full && !adding) null else TileButton(Glyph.Plus, stringResource(if (adding) Res.string.done_adding else Res.string.add_stops), lit = adding, onClick = onClick)

/**
 * A vehicle's card while stops are added from the map: its [title], its [orders] in a short list that keeps the
 * newest in view and still opens a stop to change it, and buttons to finish and to take off the last stop. The
 * rest of the card comes back after [onDone].
 */
@Composable
fun AddingStopsCard(
    title: String,
    view: WorldView,
    vehicle: Int,
    orders: IntArray,
    order: Int,
    flags: OrderFlags,
    stopGlyph: Glyph,
    set: (IntArray) -> Unit,
    onDone: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier,
) {
    val edits = rememberOrderEdits(vehicle, orders, set)
    SlimCard(title, onClose, modifier, follow = orders.size, list = {
        OrdersList(view, vehicle, orders, order, flags, stopGlyph, edits, set)
    }) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(KitSpace.Gap)) {
            BigButton(stringResource(Res.string.done_adding), primary = true, glyph = Glyph.Tick, modifier = Modifier.weight(1f), onClick = onDone)
            BigButton(
                stringResource(Res.string.remove_last_stop), glyph = Glyph.Back, enabled = orders.isNotEmpty() && !edits.waiting,
                modifier = Modifier.weight(1f),
            ) { edits.send(ordersWithout(orders, orders.size - 1)) }
        }
    }
}

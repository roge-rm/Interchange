package com.rm.interchange.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.rm.interchange.server.GameThread
import com.rm.interchange.res.*
import com.rm.interchange.sim.Order
import com.rm.interchange.sim.Roster
import com.rm.interchange.sim.WorldView
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.stringResource

/** A vehicle in the desktop's list, with what it's sorted by. */
internal class FleetRow(
    val kind: Int, val id: Int, val glyph: Glyph, val name: String, val model: String, val status: @Composable () -> String,
    val wrecked: Boolean, val wrong: Boolean, val stopped: Boolean, val target: String,
    val thisYear: Long, val lastYear: Long, val age: Int, val old: Boolean, val reliability: Int,
    /** How full it is in percent, null with no room for anything. */
    val load: Int?,
    /** Ticks late, null outside a service with a timetable. */
    val late: Int?,
    val x: Float, val y: Float,
) {
    val listName = ListName(name)
    /** Troubles first, then those stopped, then by where they're going. */
    val statusOrder = (if (wrecked) "0" else if (wrong) "1" else if (stopped) "2" else "3") + target.lowercase()
}

/** What each kind of vehicle is called with no name of its own, "%s" for its number. */
private class NumberNames(val train: String, val road: String, val ship: String, val aircraft: String)

/** The company's vehicles in [view] of [kind] and [group] (-1 for any), by kind and number. */
private fun fleetRows(view: WorldView, roster: Roster, me: Int, kind: Int, group: Int, lang: String, names: NumberNames): List<FleetRow> {
    val stations = view.stations.associate { it.id to it.name }
    val timetabled = view.services.filter { it.timetabled }.mapTo(HashSet()) { it.id }
    fun shows(k: Int, owner: Int, g: Int) = owner == me && (kind == ShowVehicle.ALL || kind == k) && (group == -1 || g == group)
    fun target(orders: IntArray, order: Int) = if (orders.isEmpty()) "" else stations[Order.station(orders[order % orders.size])].orEmpty()
    fun named(name: String, pattern: String, number: Int, id: Int) = name.ifEmpty { pattern.replace("%s", (if (number > 0) number else id + 1).toString()) }
    fun full(load: Int, capacity: Int) = if (capacity > 0) (load * 100L / capacity).toInt() else null
    fun <T> List<T>.byNumber(number: (T) -> Int, id: (T) -> Int) = sortedWith(compareBy({ val n = number(it); if (n > 0) n else id(it) + 1 }, id))
    val out = ArrayList<FleetRow>()
    for (t in view.trains.filter { shows(ShowVehicle.TRAIN, it.owner, it.group) }.byNumber({ it.number }, { it.id })) out += FleetRow(
        ShowVehicle.TRAIN, t.id, Glyph.Train, named(t.name, names.train, t.number, t.id), roster[t.engine].name(lang), { trainStatus(view, t) },
        t.wrecked, trainWrong(t), !t.running, target(t.orders, t.order), t.profitThisYear, t.profitLastYear, t.age, t.old, t.reliability,
        full(t.load.sum(), t.capacity.sum()), t.late.takeIf { t.serviceId in timetabled }, t.x, t.y,
    )
    for (v in view.roadVehicles.filter { shows(ShowVehicle.ROAD, it.owner, it.group) }.byNumber({ it.number }, { it.id })) out += FleetRow(
        ShowVehicle.ROAD, v.id, Glyph.Bus, named(v.name, names.road, v.number, v.id), roster[v.model].name(lang), { roadStatus(view, v) },
        v.wrecked, roadWrong(v), !v.running, target(v.orders, v.order), v.profitThisYear, v.profitLastYear, v.age, false, v.reliability,
        full(v.load, v.capacity), v.late.takeIf { v.serviceId in timetabled }, v.x, v.y,
    )
    for (v in view.ships.filter { shows(ShowVehicle.SHIP, it.owner, it.group) }.byNumber({ it.number }, { it.id })) out += FleetRow(
        ShowVehicle.SHIP, v.id, Glyph.Ship, named(v.name, names.ship, v.number, v.id), roster[v.model].name(lang), { shipStatus(view, v) },
        false, shipWrong(v), !v.running, target(v.orders, v.order), v.profitThisYear, v.profitLastYear, v.age, false, v.reliability,
        full(v.load, v.capacity), v.late.takeIf { v.serviceId in timetabled }, v.x, v.y,
    )
    for (v in view.aircraft.filter { shows(ShowVehicle.AIRCRAFT, it.owner, it.group) }.byNumber({ it.number }, { it.id })) out += FleetRow(
        ShowVehicle.AIRCRAFT, v.id, Glyph.Air, named(v.name, names.aircraft, v.number, v.id), roster[v.model].name(lang), { aircraftStatus(view, v) },
        v.wrecked, aircraftWrong(v), !v.running, target(v.orders, v.order), v.profitThisYear, v.profitLastYear, v.age, false, v.reliability,
        full(v.load, v.capacity), v.late.takeIf { v.serviceId in timetabled }, v.x, v.y,
    )
    return out
}

/** Every vehicle the company has of [kind] and [group] as a table, its figures taken once a second. */
@Composable
internal fun FleetTable(runner: GameThread, roster: Roster, kind: Int, group: Int, settings: Settings, onOpen: (ShowVehicle) -> Unit) {
    val me = LocalCompany.current
    val c = LocalColors.current
    val lang = languageCode()
    val names = NumberNames(stringResource(Res.string.train_n, "%s"), stringResource(Res.string.road_vehicle_n, "%s"), stringResource(Res.string.ship_n, "%s"), stringResource(Res.string.aircraft_n, "%s"))
    val view by produceState(runner.view, runner) {
        while (true) {
            delay(TABLE_MILLIS)
            value = runner.view
        }
    }
    val v = view ?: return
    val rows = remember(v, roster, me, kind, group, lang) { fleetRows(v, roster, me, kind, group, lang, names) }
    if (rows.isEmpty()) return Text(stringResource(Res.string.no_vehicles), color = c.textDim, style = KitType.Body)
    val columns = listOf<TableColumn<FleetRow>>(
        TableColumn("name", stringResource(Res.string.column_name), 80.dp, 1.2f, value = { it.listName }) { Cell(it.name) },
        TableColumn("kind", stringResource(Res.string.column_kind), 104.dp, 2f, value = { "${it.kind}${it.model.lowercase()}" }) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                GlyphIcon(it.glyph, c.textDim, Modifier.size(15.dp))
                Cell(it.model, c.textDim)
            }
        },
        TableColumn("status", stringResource(Res.string.column_status), 96.dp, 3f, value = { it.statusOrder }) {
            val status = it.status()
            Cell(status, statusColour(it.wrecked, it.wrong), tip = true)
        },
        TableColumn("profit", stringResource(Res.string.head_profit), 68.dp, 0.5f, end = true, value = { it.thisYear }) { MoneyCell(it.thisYear) },
        TableColumn("last", stringResource(Res.string.last_year), 68.dp, 0.5f, end = true, value = { it.lastYear }) { MoneyCell(it.lastYear) },
        TableColumn("age", stringResource(Res.string.age), 34.dp, end = true, value = { it.age }) { Cell(it.age.toString(), if (it.old) c.warn else c.text, end = true) },
        TableColumn("reliability", stringResource(Res.string.reliability), 60.dp, end = true, down = false, value = { it.reliability }) {
            Cell(stringResource(Res.string.percent, it.reliability), if (it.reliability < 34) c.bad else c.text, end = true)
        },
        TableColumn("load", stringResource(Res.string.head_load), 78.dp, end = true, value = { it.load }) { r ->
            r.load?.let { Cell(stringResource(Res.string.percent, it), end = true) }
        },
        TableColumn("late", stringResource(Res.string.column_late), 56.dp, 0.9f, end = true, value = { it.late }) { r ->
            r.late?.let { Cell(lateText(it), lateColour(it, c), end = true) }
        },
    )
    val sort = settings.sorts["Vehicles"] ?: TableSort("name")
    DataTable(columns, rows, { it.kind to it.id }, sort, { settings.sortBy("Vehicles", it) }, filter = kind to group) { onOpen(ShowVehicle(it.kind, it.id, it.x, it.y)) }
}

private const val TABLE_MILLIS = 1_000L

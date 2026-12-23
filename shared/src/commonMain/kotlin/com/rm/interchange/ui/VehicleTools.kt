package com.rm.interchange.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.unit.dp
import com.rm.interchange.res.*
import com.rm.interchange.sim.Autorenew
import com.rm.interchange.sim.Calendar
import com.rm.interchange.sim.Command
import com.rm.interchange.sim.Named
import com.rm.interchange.sim.PLACE_NAME_MOST
import com.rm.interchange.sim.TOWN_NAME_MOST
import com.rm.interchange.sim.VehicleEvent
import com.rm.interchange.sim.WorldView
import com.rm.interchange.sim.cleanName
import com.rm.interchange.sim.placeNameLength
import com.rm.interchange.sim.vehicleOf
import com.rm.interchange.sim.vehicleRef
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.stringResource

/** What the game screen lends the cards, for the cards themselves. */
val LocalCards = staticCompositionLocalOf<GameCards?> { null }

/** A vehicle's buttons to follow it, see its history and, for the player's own, name it; [kind] is an [Autorenew] kind. */
@Composable
fun VehicleTools(view: WorldView, kind: Int, id: Int, name: String, mine: Boolean, send: (Command) -> Unit) {
    val cards = LocalCards.current ?: return
    val ref = vehicleRef(kind, id)
    var open by remember(ref) { mutableStateOf(Opened.None) }
    fun show(o: Opened) { open = if (open == o) Opened.None else o }
    ButtonTiles(listOfNotNull(
        TileButton(Glyph.Inspect, stringResource(Res.string.follow), lit = cards.follow.ref == ref) { cards.follow.toggle(ref) },
        TileButton(Glyph.Graph, stringResource(Res.string.history), lit = open == Opened.History) { show(Opened.History) },
        if (mine) TileButton(Glyph.Rename, stringResource(Res.string.rename), lit = open == Opened.Name) { show(Opened.Name) } else null,
    ))
    when (open) {
        Opened.History -> VehicleHistory(cards, ref)
        Opened.Name -> {
            val me = LocalCompany.current
            val taken = when (kind) {
                Autorenew.TRAIN -> view.trains.filter { it.id != id && it.owner == me }.map { it.name }
                Autorenew.ROAD -> view.roadVehicles.filter { it.id != id && it.owner == me }.map { it.name }
                Autorenew.SHIP -> view.ships.filter { it.id != id && it.owner == me }.map { it.name }
                else -> view.aircraft.filter { it.id != id && it.owner == me }.map { it.name }
            }
            RenameField(Named.vehicle(kind), id, name, taken, send) { open = Opened.None }
        }
        Opened.None -> {}
    }
}

private enum class Opened { None, History, Name }

/**
 * A field to rename thing [id] of a [Named] kind, called [name], to anything none of [taken] is. A vehicle or station
 * left blank goes back to the name it had by itself.
 */
@Composable
fun RenameField(what: Int, id: Int, name: String, taken: List<String>, send: (Command) -> Unit, done: () -> Unit) {
    val me = LocalCompany.current
    var text by remember(what, id) { mutableStateOf(name) }
    /** The name as it'd be, or null if it can't be. Reads what's typed now, as Enter can come before the next draw. */
    fun wanted(): String? = cleanName(what, text).takeIf { n -> n != name && if (n.isEmpty()) what != Named.TOWN else taken.none { it.equals(n, ignoreCase = true) } }
    fun rename() {
        send(Command.Rename(me, what, id, wanted() ?: return))
        done()
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        // A keyboard's Enter doesn't reach the field's own action.
        Box(Modifier.weight(1f).onPreviewKeyEvent { if (it.key == Key.Enter && it.type == KeyEventType.KeyDown) { rename(); true } else false }) {
            Field(text, stringResource(Res.string.column_name), { text = it }, ready = true, most = if (what == Named.TOWN) TOWN_NAME_MOST else PLACE_NAME_MOST, length = ::placeNameLength, onDone = ::rename)
        }
        ActionButton(stringResource(Res.string.rename), enabled = wanted() != null, strong = true, onClick = ::rename)
    }
}

/** A button that opens a [RenameField] under it. */
@Composable
fun RenameTile(what: Int, id: Int, name: String, taken: List<String>, send: (Command) -> Unit) {
    var open by remember(what, id) { mutableStateOf(false) }
    ButtonTiles(listOf(TileButton(Glyph.Rename, stringResource(Res.string.rename), lit = open) { open = !open }))
    if (open) RenameField(what, id, name, taken, send) { open = false }
}

/** A vehicle's log, copied on the game thread. */
private class HistoryData(val years: List<Long>, val lastYear: Int, val total: Long, val events: List<VehicleEvent>, val best: Long)

@Composable
private fun VehicleHistory(cards: GameCards, ref: Int) {
    val c = LocalColors.current
    val world = cards.world
    val log by produceState<HistoryData?>(null, cards, ref) {
        while (true) {
            value = mapRead(cards.runner) { w -> w.vehicleOf(ref)?.log?.let { HistoryData(it.years.toList(), it.lastYear, it.total, it.events.toList(), it.best) } }
            delay(HISTORY_MILLIS)
        }
    }
    val h = log ?: return
    if (h.years.isEmpty()) Text(stringResource(Res.string.history_no_year), color = c.textDim, style = KitType.Dim)
    else {
        InfoRow(stringResource(Res.string.history_total), money(h.total), valueColour = if (h.total < 0) c.bad else null)
        if (h.years.size > 1) {
            YearBars(h.years, Modifier.fillMaxWidth().height(56.dp))
            YearEnds(h.lastYear - h.years.size + 1, h.lastYear)
        }
    }
    val lang = languageCode()
    for (e in h.events.sortedByDescending { it.day }) {
        val text = when (e.kind) {
            VehicleEvent.BOUGHT -> stringResource(Res.string.history_bought)
            VehicleEvent.AS_NEW -> stringResource(Res.string.history_as_new)
            VehicleEvent.FIRST_DELIVERY -> stringResource(Res.string.history_first, cargoNames()[e.value])
            VehicleEvent.BEST_YEAR -> stringResource(Res.string.history_best, money(h.best))
            VehicleEvent.WORST_YEAR -> stringResource(Res.string.history_worst, e.value)
            VehicleEvent.CRASH -> stringResource(Res.string.history_crash)
            VehicleEvent.RENEWED -> stringResource(Res.string.history_renewed)
            else -> stringResource(Res.string.history_upgraded, world.roster.getOrNull(e.value)?.name(lang) ?: "")
        }
        // A year's own events are for the whole of it.
        val whole = e.kind == VehicleEvent.BEST_YEAR || e.kind == VehicleEvent.WORST_YEAR
        InfoRow(text, if (whole) Calendar.year(world.startYear, e.day).toString() else date(e.day, world.startYear))
    }
}

/** Each year's profit as a bar up from a line at nothing, or a loss down from it. */
@Composable
private fun YearBars(years: List<Long>, modifier: Modifier) {
    val c = LocalColors.current
    Canvas(modifier) {
        val most = years.max().coerceAtLeast(0)
        val least = years.min().coerceAtMost(0)
        val span = (most - least).coerceAtLeast(1).toFloat()
        val zero = size.height * most / span
        // A few years don't make bars as wide as the card.
        val step = size.width / years.size.coerceAtLeast(FEW_YEARS)
        for ((k, v) in years.withIndex()) {
            val tall = (size.height * kotlin.math.abs(v) / span).coerceAtLeast(if (v == 0L) 0f else 1f)
            drawRect(if (v >= 0) c.good else c.bad, Offset(k * step + step * 0.12f, if (v >= 0) zero - tall else zero), Size(step * 0.76f, tall))
        }
        drawLine(c.chromeEdge, Offset(0f, zero), Offset(size.width, zero), 1.dp.toPx())
    }
}

/** The first and last years under a graph. */
@Composable
internal fun YearEnds(first: Int, last: Int) {
    val c = LocalColors.current
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(first.toString(), color = c.textDim, style = KitType.Dim)
        Text(last.toString(), color = c.textDim, style = KitType.Dim)
    }
}

private const val FEW_YEARS = 10
private const val HISTORY_MILLIS = 1_000L

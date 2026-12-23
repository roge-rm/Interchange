package com.rm.interchange.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.rm.interchange.res.*
import com.rm.interchange.server.GameThread
import com.rm.interchange.sim.Attention
import com.rm.interchange.sim.Autorenew
import com.rm.interchange.sim.Cause
import com.rm.interchange.sim.StopKind
import com.rm.interchange.sim.Trouble
import com.rm.interchange.sim.World
import com.rm.interchange.sim.WorldView
import com.rm.interchange.sim.contractView
import com.rm.interchange.sim.needsAttention
import com.rm.interchange.sim.refKind
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/** What needs attention in the game, for its window and the count on its buttons. Read on the UI thread. */
class AttentionFeed {
    /** Null till it's first worked out. */
    var rows by mutableStateOf<List<Attention>?>(null)
        internal set

    val count get() = rows?.size ?: 0
}

/** Keeps [feed] up to date while [on], worked out on the game thread whenever the game has changed. */
@Composable
internal fun KeepAttention(runner: GameThread, feed: AttentionFeed, on: Boolean) {
    LaunchedEffect(runner, feed, on) {
        var seen: WorldView? = null
        while (on) {
            val now = runner.view
            if (now !== seen && runner.company >= 0) {
                seen = now
                feed.rows = mapRead(runner) { it.needsAttention(runner.company) }
            }
            delay(ATTENTION_MILLIS)
        }
    }
}

private const val ATTENTION_MILLIS = 2_000L

/** A row with its words worked out. [rank] is its place with the most serious first. */
private class AttentionRow(val of: Attention, val rank: Int, val glyph: Glyph, val name: String, val trouble: String, val figure: String, val causes: String)

/** What needs attention, the most serious first, each with its likely causes. A click goes to it and opens it. */
@Composable
fun AttentionWindow(cards: GameCards, runner: GameThread, world: World, settings: Settings, onVehicle: (ShowVehicle) -> Unit, onStation: (Int) -> Unit, onContract: (Int) -> Unit, onClose: () -> Unit) {
    val c = LocalColors.current
    val table = LocalFrame.current != null
    val view = runner.view
    val rows = cards.attention.rows?.mapIndexed { i, a -> attentionRow(world, view, a, i) }
    fun open(r: AttentionRow) {
        val a = r.of
        if (a.ref >= 0) vehicleRefPlace(runner.view, a.ref)?.let(onVehicle)
        else if (a.station >= 0) onStation(a.station)
        else onContract(a.contract)
    }
    Window(stringResource(Res.string.attention), onClose, Glyph.Alert, maxWidth = if (table) 960.dp else 640.dp, share = TABLE_SHARE, scrollable = !table) {
        if (rows == null) return@Window
        if (rows.isEmpty()) return@Window Text(stringResource(Res.string.attention_none), color = c.textDim, style = KitType.Body)
        if (!table) {
            for (r in rows) ListRow(r.glyph, r.name, listOf(r.figure, r.causes).filter { it.isNotEmpty() }.joinToString("\n").ifEmpty { null }, { open(r) }) {
                Text(r.trouble, color = troubleColour(r.of.trouble), style = KitType.ListLine, maxLines = 1)
            }
            return@Window
        }
        val columns = listOf<TableColumn<AttentionRow>>(
            TableColumn("name", stringResource(Res.string.column_name), 130.dp, 1f, value = { ListName(it.name) }) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    GlyphIcon(it.glyph, c.textDim, Modifier.size(15.dp))
                    Cell(it.name, tip = true)
                }
            },
            TableColumn("trouble", stringResource(Res.string.column_trouble), 130.dp, 0.6f, value = { it.rank }) { Cell(it.trouble, troubleColour(it.of.trouble), tip = true) },
            TableColumn("figure", stringResource(Res.string.column_figure), 150.dp, 1f, value = { it.figure.lowercase() }) { Cell(it.figure, tip = true) },
            TableColumn("cause", stringResource(Res.string.column_cause), 200.dp, 3f, value = { it.causes.lowercase().ifEmpty { null } }) { Cell(it.causes, c.textDim, tip = true, lines = 2) },
        )
        val sort = settings.sorts["Attention"] ?: TableSort("trouble")
        DataTable(columns, rows, { it.of.key }, sort, { settings.sortBy("Attention", it) }, Modifier.fillMaxWidth()) { open(it) }
    }
}

@Composable
private fun troubleColour(t: Trouble) = LocalColors.current.let { if (t <= Trouble.Losing) it.bad else it.warn }

@Composable
private fun attentionRow(world: World, view: WorldView?, a: Attention, rank: Int): AttentionRow {
    val contract = if (a.contract >= 0) world.contractView(a.contract) else null
    val name = when {
        a.ref >= 0 -> vehicleRefName(view, a.ref)
        a.station >= 0 -> place(view, a.station)
        contract != null -> contractText(world, contract)
        else -> ""
    }
    val glyph = when {
        a.station >= 0 -> Glyph.Station
        a.contract >= 0 -> Glyph.Package
        else -> when (refKind(a.ref)) {
            Autorenew.TRAIN -> Glyph.Train
            Autorenew.ROAD -> Glyph.Bus
            Autorenew.SHIP -> Glyph.Ship
            else -> Glyph.Air
        }
    }
    val n = a.figure.toInt()
    val trouble = stringResource(when (a.trouble) {
        Trouble.Stuck -> Res.string.trouble_stuck
        Trouble.Lost -> Res.string.trouble_lost
        Trouble.Waiting -> Res.string.trouble_waiting
        Trouble.Losing -> Res.string.trouble_losing
        Trouble.Breaking -> Res.string.trouble_breaking
        Trouble.Cargo -> Res.string.trouble_cargo
        Trouble.Contract -> Res.string.trouble_contract
        Trouble.Old -> Res.string.trouble_old
    })
    val figure = when (a.trouble) {
        Trouble.Stuck -> if (n > 0) pluralStringResource(Res.plurals.days_n, n, n) else ""
        Trouble.Lost -> if (a.extra >= 0) stringResource(Res.string.lost_to, place(view, a.extra)) else stringResource(Res.string.lost_to_depot)
        Trouble.Waiting -> stringResource(Res.string.waited_at, pluralStringResource(Res.plurals.days_n, n, n), place(view, a.extra))
        Trouble.Losing -> stringResource(Res.string.lost_last_year, money(a.figure))
        Trouble.Breaking -> stringResource(Res.string.broke_times, n, pluralStringResource(Res.plurals.years_n, a.extra, a.extra))
        Trouble.Cargo -> cargoAmount(a.extra, n)
        Trouble.Contract -> stringResource(Res.string.contract_short, cargoAmount(contract?.cargo ?: 0, n), a.extra)
        Trouble.Old -> stringResource(Res.string.old_for, n, a.extra)
    }
    return AttentionRow(a, rank, glyph, name, trouble, figure, a.causes.map { causeText(it) }.joinToString(" · "))
}

@Composable
private fun place(view: WorldView?, station: Int) = view?.let { stationName(it, station) } ?: ""

/** A likely cause as words, with the figures that show it. */
@Composable
private fun causeText(k: Cause): String = when (k.kind) {
    Cause.Kind.NoOrders -> stringResource(Res.string.cause_no_orders)
    Cause.Kind.Stopped -> stringResource(Res.string.cause_stopped)
    Cause.Kind.NoCargo -> stringResource(Res.string.cause_no_cargo)
    Cause.Kind.NoTrips -> stringResource(Res.string.cause_no_trips)
    Cause.Kind.Held -> stringResource(Res.string.cause_held, k.a)
    Cause.Kind.TooMany -> stringResource(Res.string.cause_too_many, k.a, k.b)
    Cause.Kind.OneWay -> stringResource(Res.string.cause_one_way, k.a, k.b)
    Cause.Kind.EmptyBack -> stringResource(Res.string.cause_empty_back)
    Cause.Kind.Empty -> (if (k.b >= 0) k.b else k.a).let { load ->
        if (load < 15) stringResource(Res.string.cause_almost_empty)
        else if (load <= 40) stringResource(Res.string.cause_mostly_empty)
        else stringResource(Res.string.cause_empty, k.a)
    }
    Cause.Kind.NotTaken -> stringResource(Res.string.cause_not_taken, cargoAmount(k.b, k.a))
    Cause.Kind.NotPaid -> stringResource(Res.string.cause_not_paid)
    Cause.Kind.LongStops -> stringResource(Res.string.cause_long_stops, k.a)
    Cause.Kind.Short -> stringResource(Res.string.cause_short, k.a)
    Cause.Kind.Slow -> stringResource(Res.string.cause_slow, k.a, k.b)
    Cause.Kind.Aged -> stringResource(Res.string.cause_aged, k.a)
    Cause.Kind.HeadOn -> stringResource(Res.string.cause_head_on)
    Cause.Kind.Snow -> stringResource(Res.string.cause_snow)
    Cause.Kind.Broken -> stringResource(Res.string.cause_broken)
    Cause.Kind.Filling -> stringResource(Res.string.cause_filling)
    Cause.Kind.Queue -> stringResource(Res.string.cause_queue, k.a)
    Cause.Kind.LittleCargo -> stringResource(Res.string.cause_little_cargo, cargoAmount(k.b, k.a))
    Cause.Kind.MixedLoad -> stringResource(Res.string.cause_mixed, cargoNames()[k.a])
    Cause.Kind.NoService -> stringResource(Res.string.cause_no_service)
    Cause.Kind.Overdue -> stringResource(Res.string.cause_overdue, pluralStringResource(Res.plurals.work_days_n, k.a, k.a))
    Cause.Kind.NotCarried -> stringResource(Res.string.cause_not_carried)
    Cause.Kind.LeaveFull -> stringResource(Res.string.cause_leave_full, k.a)
    Cause.Kind.FewCalls -> pluralStringResource(Res.plurals.cause_few_calls, k.a, k.a)
    Cause.Kind.NoneYet -> stringResource(Res.string.cause_none_yet)
    Cause.Kind.NoMoney -> stringResource(Res.string.cause_no_money)
    Cause.Kind.NoRenewal -> stringResource(Res.string.cause_no_renewal)
}

/** What each kind of stop is called in Settings. */
@Composable
internal fun stopTitle(k: StopKind): String = stringResource(when (k) {
    StopKind.Blocked -> Res.string.stop_blocked
    StopKind.Lost -> Res.string.stop_lost
    StopKind.Losing -> Res.string.stop_losing
    StopKind.Contracts -> Res.string.contracts
    StopKind.Goals -> Res.string.goals
    StopKind.NewVehicle -> Res.string.stop_new_vehicle
    StopKind.Disasters -> Res.string.stop_disasters
    StopKind.Renewal -> Res.string.stop_renewal
    StopKind.Subsidies -> Res.string.subsidies
    StopKind.Industries -> Res.string.industries
    StopKind.Companies -> Res.string.companies
    StopKind.Weather -> Res.string.weather
    StopKind.Milestones -> Res.string.milestones
    StopKind.Decade -> Res.string.stop_decade
})

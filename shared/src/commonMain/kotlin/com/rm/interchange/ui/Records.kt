package com.rm.interchange.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.rm.interchange.map.companyColour
import com.rm.interchange.res.*
import com.rm.interchange.server.GameThread
import com.rm.interchange.sim.Asked
import com.rm.interchange.sim.Autorenew
import com.rm.interchange.sim.Calendar
import com.rm.interchange.sim.CompanyRecord
import com.rm.interchange.sim.DecadeRow
import com.rm.interchange.sim.Milestone
import com.rm.interchange.sim.News
import com.rm.interchange.sim.StopKind
import com.rm.interchange.sim.VehicleResult
import com.rm.interchange.sim.World
import com.rm.interchange.sim.WorldView
import com.rm.interchange.sim.YearRow
import com.rm.interchange.sim.canReach
import com.rm.interchange.sim.refKind
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.stringResource

/** What a milestone asks, as words. */
@Composable
fun milestoneText(m: Milestone): String {
    fun n(v: Long) = Numbers.grouped(v)
    return when (m) {
        Milestone.FIRST_DELIVERY -> stringResource(Res.string.milestone_first_delivery)
        Milestone.FIRST_RAIL -> stringResource(Res.string.milestone_first_rail)
        Milestone.FIRST_SHIP -> stringResource(Res.string.milestone_first_ship)
        Milestone.FIRST_AIR -> stringResource(Res.string.milestone_first_air)
        Milestone.FIRST_ELECTRIC -> stringResource(Res.string.milestone_first_electric)
        Milestone.FIRST_CONTRACT -> stringResource(Res.string.milestone_first_contract)
        Milestone.FIRST_WINTER -> stringResource(Res.string.milestone_first_winter)
        Milestone.DEEP_COLD -> stringResource(Res.string.milestone_deep_cold)
        Milestone.YEAR_PROFIT -> stringResource(Res.string.milestone_year_profit)
        Milestone.DEBT_FREE -> stringResource(Res.string.milestone_debt_free)
        Milestone.TEN_TRAINS -> stringResource(Res.string.milestone_ten_trains, n(Asked.TRAINS.toLong()))
        Milestone.FIFTY_VEHICLES -> stringResource(Res.string.milestone_fifty_vehicles, n(Asked.VEHICLES.toLong()))
        Milestone.FIVE_TOWNS -> stringResource(Res.string.milestone_five_towns, n(Asked.TOWNS.toLong()))
        Milestone.EVERY_TOWN -> stringResource(Res.string.milestone_every_town)
        Milestone.ACROSS_MAP -> stringResource(Res.string.milestone_across_map)
        Milestone.GRAIN -> stringResource(Res.string.milestone_grain, n(Asked.GRAIN))
        Milestone.PASSENGERS -> stringResource(Res.string.milestone_passengers, n(Asked.PASSENGERS))
        Milestone.FREIGHT -> stringResource(Res.string.milestone_freight, n(Asked.FREIGHT))
        Milestone.CARGOES -> stringResource(Res.string.milestone_cargoes, n(Asked.CARGOES.toLong()))
        Milestone.TOWN_1000 -> stringResource(Res.string.milestone_town_1000, n(Asked.TOWN.toLong()))
        Milestone.TOWN_3000 -> stringResource(Res.string.milestone_town_3000, n(Asked.BIG_TOWN.toLong()))
        Milestone.TEN_TIMES -> stringResource(Res.string.milestone_ten_times, n(Asked.TIMES.toLong()))
        Milestone.TOP_COMPANY -> stringResource(Res.string.milestone_top_company)
        Milestone.CENTURY -> stringResource(Res.string.milestone_century, n(Asked.YEARS.toLong()))
    }
}

/** The news of a milestone or a decade's summary, empty for another company's. */
@Composable
internal fun recordNews(n: News, me: Int): String {
    if (n.kind == News.DECADE) return stringResource(Res.string.news_decade, n.about - 10)
    val m = Milestone.entries.getOrNull(n.about and 255)?.takeIf { n.about shr 8 == me } ?: return ""
    return stringResource(Res.string.news_milestone, milestoneText(m))
}

/** What the milestones and decades windows show, copied on the game thread. */
private class RecordData(val reached: IntArray, val open: List<Milestone>, val decades: List<DecadeRow>)

@Composable
private fun recordOf(runner: GameThread, company: Int): RecordData? {
    val data by produceState<RecordData?>(null, runner, company) {
        while (true) {
            value = mapRead(runner) { w ->
                w.companies.getOrNull(company)?.record?.let { r -> RecordData(r.reached.copyOf(), Milestone.entries.filter { w.canReach(it) || r.reached[it.ordinal] != CompanyRecord.NOT }, r.decades.toList()) }
            }
            delay(RECORD_MILLIS)
        }
    }
    return data
}

/** The player's milestones, those reached first with when, the newest at the top, and the decades to look back at. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MilestonesWindow(runner: GameThread, world: World, onDecade: (Int) -> Unit, onClose: () -> Unit) {
    val c = LocalColors.current
    val d = recordOf(runner, LocalCompany.current)
    Window(stringResource(Res.string.milestones), onClose, Glyph.Trophy) {
        // As tall as it's about to be, so the window's put where it fits.
        if (d == null) {
            Box(Modifier.height(480.dp))
            return@Window
        }
        val done = d.open.filter { d.reached[it.ordinal] != CompanyRecord.NOT }.sortedWith(compareByDescending<Milestone> { d.reached[it.ordinal] }.thenBy { it.ordinal })
        if (d.decades.isNotEmpty()) {
            Head(stringResource(Res.string.decades))
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(KitSpace.Gap), verticalArrangement = Arrangement.spacedBy(KitSpace.Gap)) {
                for (row in d.decades.asReversed()) ActionButton(stringResource(Res.string.decade_title, row.year - 10)) { onDecade(row.year) }
            }
        }
        Head(stringResource(Res.string.milestones_count, done.size, d.open.size))
        for (m in done) {
            val at = d.reached[m.ordinal]
            InfoRow(milestoneText(m), if (at >= 0) date(at, world.startYear) else stringResource(Res.string.milestone_before), Glyph.Tick)
        }
        val left = d.open - done.toSet()
        if (left.isNotEmpty()) Head(stringResource(Res.string.milestone_open))
        for (m in left) Text(milestoneText(m), color = c.textDim, style = KitType.Body)
    }
}

/** How the player's company did in the decade up to [year]. */
@Composable
fun DecadeWindow(runner: GameThread, world: World, year: Int, onMilestones: () -> Unit, onClose: () -> Unit) {
    val c = LocalColors.current
    val d = recordOf(runner, LocalCompany.current)
    Window(stringResource(Res.string.decade_title, year - 10), onClose, Glyph.Calendar) {
        // As tall as it's about to be, so the window's put where it fits.
        if (d == null) {
            Box(Modifier.height(480.dp))
            return@Window
        }
        val row = d.decades.firstOrNull { it.year == year }
        if (row == null) {
            Text(stringResource(Res.string.decade_none), color = c.textDim, style = KitType.Body)
            return@Window
        }
        StatGrid(
            listOf(
                stringResource(Res.string.rank) to stringResource(Res.string.rank_of, row.rank, row.of),
                stringResource(Res.string.stat_value) to money(row.value),
                stringResource(Res.string.head_profit) to money(row.profit),
            ),
            valueColours = listOf(null, if (row.value < 0) c.bad else null, if (row.profit < 0) c.bad else null), least = 100.dp,
        )
        for ((title, v) in listOf(Res.string.decade_best to row.best, Res.string.decade_worst to row.worst)) if (v != null) {
            Head(stringResource(title))
            VehicleResultRow(world, v)
        }
        val town = world.towns.getOrNull(row.town)
        if (town != null) {
            Head(stringResource(Res.string.decade_town))
            InfoRow(
                stringResource(Res.string.decade_town_line, town.name, Numbers.grouped(row.townFrom.toLong()), Numbers.grouped(row.townTo.toLong())),
                (if (row.townTo > row.townFrom) "+" else "") + Numbers.grouped((row.townTo - row.townFrom).toLong()), Glyph.Home,
                valueColour = if (row.townTo > row.townFrom) c.good else c.bad,
            )
        }
        val moved = row.cargo.indices.filter { row.cargo[it] > 0 }.sortedByDescending { row.cargo[it] }
        if (moved.isNotEmpty()) {
            Head(stringResource(Res.string.graph_delivered))
            for (k in moved) CargoRow(k, Numbers.grouped(row.cargo[k]))
        }
        val reached = d.open.filter { m -> d.reached[m.ordinal].let { it >= 0 && Calendar.year(world.startYear, it) in year - 10 until year } }.sortedBy { d.reached[it.ordinal] }
        Head(stringResource(Res.string.milestones))
        if (reached.isEmpty()) Text(stringResource(Res.string.decade_none), color = c.textDim, style = KitType.Body)
        for (m in reached) InfoRow(milestoneText(m), date(d.reached[m.ordinal], world.startYear), Glyph.Tick)
        ActionButton(stringResource(Res.string.milestones), onClick = onMilestones)
    }
}

@Composable
private fun VehicleResultRow(world: World, v: VehicleResult) {
    val c = LocalColors.current
    val model = world.roster.getOrNull(v.model)
    val name = v.name.ifEmpty {
        stringResource(when (refKind(v.ref)) { Autorenew.TRAIN -> Res.string.train_n; Autorenew.ROAD -> Res.string.road_vehicle_n; Autorenew.SHIP -> Res.string.ship_n; else -> Res.string.aircraft_n }, v.number)
    }
    PictureRow(
        name, picture = model?.let { e -> { VehiclePicture(e, it) } }, line = model?.name(languageCode()),
        below = { Text(money(v.profit), color = if (v.profit < 0) c.bad else c.text, style = KitType.ListLine) },
    )
}

/**
 * Opens the summary when a decade turns: playing alone, with its setting on and no window that needs an answer up. The
 * news line opens it any other time.
 */
@Composable
internal fun DecadePopup(runner: GameThread, view: WorldView?, settings: Settings, windows: OpenWindows) {
    val latest = view?.news?.lastOrNull { it.kind == News.DECADE }
    var seen by remember(runner) { mutableStateOf<News?>(null) }
    var first by remember(runner) { mutableStateOf(true) }
    LaunchedEffect(latest, view == null) {
        if (view == null) return@LaunchedEffect
        val fresh = !first && latest != null && latest !== seen
        first = false
        seen = latest
        if (!fresh || settings.stops and StopKind.Decade.bit == 0 || runner.company < 0) return@LaunchedEffect
        if (runner.remote != null || runner.game?.broadcast != null) return@LaunchedEffect
        // On a phone one window's open at a time, so it doesn't take another's place.
        if (windows.any { it.modal || !windows.desktop && !it.card }) return@LaunchedEffect
        windows.open(DecadePane(latest!!.about))
    }
}

/** A company's line in a graph. */
class CompanyLine(val id: Int, val name: String, val years: List<YearRow>)

private enum class Figure { Value, Profit, Delivered }

/** The companies' value, profit or cargo by year as lines in their colours, the player's thicker. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CompanyGraphs(lines: List<CompanyLine>) {
    val c = LocalColors.current
    val me = LocalCompany.current
    var figure by remember { mutableIntStateOf(0) }
    val shown = lines.filter { it.years.size > 0 }
    if (shown.isEmpty()) {
        Text(stringResource(Res.string.history_no_year), color = c.textDim, style = KitType.Dim)
        return
    }
    val f = Figure.entries[figure]
    fun of(y: YearRow): Long = when (f) { Figure.Value -> y.value; Figure.Profit -> y.profit; Figure.Delivered -> y.people + y.freight }
    FillChips(Figure.entries, f, { stringResource(when (it) { Figure.Value -> Res.string.stat_value; Figure.Profit -> Res.string.head_profit; Figure.Delivered -> Res.string.graph_delivered }) }) { figure = it.ordinal }
    val first = shown.minOf { it.years.first().year }
    val last = shown.maxOf { it.years.last().year }
    val most = maxOf(0L, shown.maxOf { l -> l.years.maxOf(::of) })
    val least = minOf(0L, shown.minOf { l -> l.years.minOf(::of) })
    @Composable fun amount(v: Long) = if (f == Figure.Delivered) Numbers.grouped(v) else money(v)
    if (last > first) Column {
        Text(amount(most), color = c.textDim, style = KitType.Dim)
        Canvas(Modifier.fillMaxWidth().height(120.dp)) {
            val span = (most - least).coerceAtLeast(1).toFloat()
            fun x(year: Int) = size.width * (year - first) / (last - first)
            fun y(v: Long) = size.height * (1f - (v - least) / span)
            drawLine(c.chromeEdge, Offset(0f, y(0)), Offset(size.width, y(0)), 1.dp.toPx())
            // The player's last, over the others.
            for (l in shown.sortedBy { it.id == me }) {
                val path = Path()
                for ((k, p) in l.years.withIndex()) if (k == 0) path.moveTo(x(p.year), y(of(p))) else path.lineTo(x(p.year), y(of(p)))
                val dash = if (dashed(l.id)) PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx())) else null
                drawPath(path, companyColour(l.id), style = Stroke((if (l.id == me) 3 else 2).dp.toPx(), pathEffect = dash))
                if (l.years.size == 1) drawCircle(companyColour(l.id), 3.dp.toPx(), Offset(x(l.years[0].year), y(of(l.years[0]))))
            }
        }
        if (least < 0) Text(amount(least), color = c.textDim, style = KitType.Dim)
        YearEnds(first, last)
    }
    // Which line is whose, with its last figure.
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        for (l in shown.sortedByDescending { of(it.years.last()) }) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (dashed(l.id)) Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) { repeat(2) { Box(Modifier.size(6.dp, 4.dp).background(companyColour(l.id))) } }
            else Box(Modifier.size(15.dp, 4.dp).background(companyColour(l.id)))
            Text(l.name, color = c.text, style = KitType.Dim)
            Text(amount(of(l.years.last())), color = c.textDim, style = KitType.Dim)
        }
    }
}

/** With the safe colours the second four companies' lines are dashed, so near colours still tell apart. */
private fun dashed(company: Int) = Palette.safe && company >= 4

private const val RECORD_MILLIS = 1_000L

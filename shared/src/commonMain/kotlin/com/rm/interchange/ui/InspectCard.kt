package com.rm.interchange.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.rm.interchange.res.*
import com.rm.interchange.sim.Calendar
import com.rm.interchange.sim.Cargo
import com.rm.interchange.sim.Closure
import com.rm.interchange.sim.Industry
import com.rm.interchange.sim.PAVED
import com.rm.interchange.sim.Spans
import com.rm.interchange.sim.Surface
import com.rm.interchange.sim.TRAM
import com.rm.interchange.sim.Track
import com.rm.interchange.sim.World
import com.rm.interchange.sim.approvalLevel
import com.rm.interchange.sim.houseOf
import com.rm.interchange.sim.industryAt
import com.rm.interchange.sim.mud
import com.rm.interchange.sim.oneWayOf
import com.rm.interchange.sim.roadDeckAt
import com.rm.interchange.sim.roadSpanAt
import com.rm.interchange.sim.surfaceOf
import com.rm.interchange.sim.stockView
import com.rm.interchange.sim.trackLimit
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringArrayResource
import org.jetbrains.compose.resources.stringResource

/** The tile looked at: what's on it, the ground and its town, or the industry there. */
@Composable
fun InspectCard(world: World, x: Int, y: Int, onTown: (Int) -> Unit, onClose: () -> Unit, modifier: Modifier) {
    val c = LocalColors.current
    val water = world.isWater(x, y)
    val t = world.trackAt(x, y)
    val i = world.index(x, y)
    val industry = world.industryAt(i)
    if (industry != null) {
        IndustryCard(world, industry, x, y, onClose, modifier)
        return
    }
    val grounds = stringArrayResource(Res.array.grounds)
    val levels = stringArrayResource(Res.array.approval_levels)
    val house = world.roster.houses.getOrNull(houseOf(world.house[i].toInt()))
    val road = world.road[i].toInt()
    val town = world.towns.getOrNull(world.townOf[i].toInt())
    val title = tileTitle(world, x, y)
    Card(title, onClose, modifier) {
        Head(stringResource(Res.string.head_tile), Glyph.Land)
        InfoRow(stringResource(Res.string.tile_label), stringResource(Res.string.tile_xy, x, y), Glyph.Grid)
        if (house != null) {
            InfoRow(stringResource(Res.string.built_label), world.houseYear[i].toInt().toString(), Glyph.Calendar)
            if (house.residents > 0) InfoRow(stringResource(Res.string.residents_label), Numbers.grouped(house.residents.toLong()), Glyph.People)
            if (house.jobs > 0) InfoRow(stringResource(Res.string.jobs_label), Numbers.grouped(house.jobs.toLong()), Glyph.Package)
        } else if (!water) {
            val h = minOf(world.heightAt(x, y), world.heightAt(x + 1, y), world.heightAt(x + 1, y + 1), world.heightAt(x, y + 1))
            InfoRow(stringResource(Res.string.height_label), h.toString(), Glyph.Heights)
            if (road == 0) InfoRow(stringResource(Res.string.ground_label), grounds.getOrElse(world.ground[i].toInt()) { "" }, Glyph.Tree)
        }
        // Snow, ice and mud, as the weather card has them.
        val snow = world.weather.snow[i].toInt() and 255
        val ice = world.weather.ice[i].toInt() and 255
        val mud = if (water) 0 else world.mud(i)
        if ((water && ice >= 5) || snow > 0 || mud > 0) {
            Head(stringResource(Res.string.weather_ground), Glyph.Snow)
            if (water && ice >= 5) InfoRow(stringResource(Res.string.ice), stringResource(Res.string.centimetres, ice), Glyph.Water)
            if (snow > 0) InfoRow(stringResource(Res.string.snow_depth), stringResource(Res.string.centimetres, snow), Glyph.Snow)
            if (mud > 0) FillBarRow(stringResource(Res.string.mud_label), mud / 255f, glyph = Glyph.Land, colour = c.warn)
        }
        if (t != 0) {
            Head(stringResource(Res.string.kind_track), Glyph.Rail)
            val pieces = listOf(
                Track.X to Res.string.piece_x, Track.Y to Res.string.piece_y, Track.N to Res.string.piece_n,
                Track.E to Res.string.piece_e, Track.S to Res.string.piece_s, Track.W to Res.string.piece_w,
            )
            val pieceNames = pieces.filter { t and it.first != 0 }.map { stringResource(it.second) }
            InfoRow(stringResource(Res.string.pieces_label), pieceNames.joinToString(stringResource(Res.string.list_join)), Glyph.TrackAuto)
            FillBarRow(stringResource(Res.string.condition_label), (world.condition[i].toInt() and 255) / 255f, glyph = Glyph.Renew)
            val limit = world.trackLimit(i)
            if (limit > 0) InfoRow(stringResource(Res.string.slow_order_label), stringResource(Res.string.kmh, limit), Glyph.Speed, c.warn)
            world.closed[i]?.let { v ->
                val days = v and 0xffff
                InfoRow(
                    stringResource(if (v shr 16 == Closure.FIRE) Res.string.closed_fire_label else Res.string.closed_washout_label),
                    pluralStringResource(Res.plurals.open_in_days, days, days), Glyph.Alert, c.bad,
                )
            }
            if (world.owner[i].toInt() == LocalCompany.current) InfoRow(stringResource(Res.string.owner_label), stringResource(Res.string.your_company), Glyph.Flag)
        }
        val span = world.roadSpanAt(i) ?: world.roadDeckAt(i)
        if (span != null) {
            Head(stringResource(if (span.tunnel) Res.string.tool_tunnel else Res.string.tool_bridge), if (span.tunnel) Glyph.Tunnel else Glyph.Bridge)
            val styles = stringArrayResource(Res.array.bridge_styles)
            val surfaces = stringArrayResource(Res.array.surfaces)
            val made = listOfNotNull(
                styles.getOrNull(span.style).takeUnless { span.tunnel }, surfaces.getOrNull(surfaceOf(span.roadKind)),
                stringResource(Res.string.tool_tram).takeIf { span.roadKind and TRAM != 0 }, stringResource(Res.string.tool_one_way).takeIf { oneWayOf(span.roadKind) != 0 },
            )
            InfoRow(stringResource(Res.string.group_road), made.joinToString(stringResource(Res.string.list_join)), Glyph.Road)
            InfoRow(stringResource(Res.string.top_speed), stringResource(Res.string.kmh, minOf(Surface.SPEED[surfaceOf(span.roadKind)], Spans.ROAD_SPEED[span.style])), Glyph.Speed)
            if (span.owner == LocalCompany.current) InfoRow(stringResource(Res.string.owner_label), stringResource(Res.string.your_company), Glyph.Flag)
        }
        if (town != null) {
            Head(town.name, Glyph.Home)
            InfoRow(stringResource(Res.string.population_label), Numbers.grouped(town.population.toLong()), Glyph.People)
            InfoRow(stringResource(Res.string.picked_up_label), Numbers.grouped(town.servedLastMonth.toLong()), Glyph.Station)
            InfoRow(stringResource(Res.string.standing_label), levels.getOrElse(approvalLevel(town.approval[0])) { "" }, Glyph.Flag)
            ButtonTiles(listOf(TileButton(Glyph.Home, stringResource(Res.string.town_hall)) { onTown(town.id) }))
        }
    }
}

/** An industry: what it made last month and how much of it was carried, and what it takes. */
@Composable
private fun IndustryCard(world: World, ind: Industry, x: Int, y: Int, onClose: () -> Unit, modifier: Modifier) {
    val lang = languageCode()
    val kind = world.roster.industries[ind.kind]
    Card(industryName(world, ind, lang), onClose, modifier) {
        PictureRow(
            kind.name(lang), picture = { IndustryPicture(kind, it) },
            line = world.towns.getOrNull(ind.town)?.name, lineEnd = stringResource(Res.string.tile_xy, x, y),
        )
        if (ind.closing > 0) InfoRow(stringResource(Res.string.closing_label), pluralStringResource(Res.plurals.closing_in, ind.closing, ind.closing), Glyph.Alert, valueColour = LocalColors.current.bad)
        Head(stringResource(Res.string.head_made), Glyph.Up)
        for (cg in 0 until Cargo.MAX) {
            if (kind.outputs and (1 shl cg) == 0) continue
            val made = ind.madeLastMonth[cg]
            CargoRow(cg, Numbers.grouped(made.toLong()), share = if (made == 0) 0f else ind.movedLastMonth[cg].toFloat() / made, percent = if (made == 0) "-" else null)
        }
        if (kind.secondary) {
            Head(stringResource(Res.string.head_takes), Glyph.Down)
            for (cg in 0 until Cargo.MAX) if (kind.takes(cg)) CargoRow(cg, "")
            InfoRow(stringResource(Res.string.brought_label), Numbers.grouped(ind.broughtLastMonth.toLong()), Glyph.Package)
        }
        val stock = world.stockView(ind)
        if (stock != null) {
            val names = cargoNames()
            val stored = (0 until Cargo.MAX).filter { stock.stored and (1 shl it) != 0 }
            if (stored.isNotEmpty()) {
                Head(stringResource(Res.string.head_stores), Glyph.Package)
                for (cg in stored) {
                    val n = stock.stores.getOrElse(cg) { 0 }
                    // One delivery can take a store past its cap, so the bar stops at full.
                    val share = if (stock.storeCap > 0) (n.toFloat() / stock.storeCap).coerceIn(0f, 1f) else 0f
                    CargoRow(cg, Numbers.grouped(n.toLong()), share = 1f - share, percent = stringResource(Res.string.percent, (share * 100).toInt()))
                }
                val recipe = (0 until Cargo.MAX).filter { stock.recipeIn.getOrElse(it) { 0 } > 0 }
                if (recipe.isNotEmpty()) {
                    fun part(list: IntArray, cg: Int) = "${list[cg]} ${names.getOrElse(cg) { "" }}"
                    val out = (0 until Cargo.MAX).filter { stock.recipeOut.getOrElse(it) { 0 } > 0 }
                    InfoRow(stringResource(Res.string.recipe_label), stringResource(Res.string.recipe_line, recipe.joinToString(" + ") { part(stock.recipeIn, it) }, out.joinToString(" + ") { part(stock.recipeOut, it) }), Glyph.Factory)
                }
                InfoRow(stringResource(Res.string.rate_label), stringResource(Res.string.rate_line, Numbers.grouped(stock.rate.toLong())), Glyph.Speed)
            }
            val waiting = (0 until Cargo.MAX).filter { stock.stock.getOrElse(it) { 0 } > 0 }
            if (waiting.isNotEmpty()) {
                Head(stringResource(Res.string.head_stock), Glyph.Up)
                for (cg in waiting) {
                    val n = stock.stock[cg]
                    val cap = stock.stockCaps.getOrElse(cg) { 0 }
                    val share = if (cap > 0) (n.toFloat() / cap).coerceIn(0f, 1f) else 0f
                    CargoRow(cg, Numbers.grouped(n.toLong()), share = 1f - share, percent = stringResource(Res.string.percent, (share * 100).toInt()))
                }
            }
        }
    }
}

/** What's on tile ([x], [y]), as the inspect card's title has it, past an industry's. */
@Composable
private fun tileTitle(world: World, x: Int, y: Int): String = tileKind(world, x, y, languageCode()).let { if (it is StringResource) stringResource(it) else it as String }

/** What's on tile ([x], [y]): a house's name in [lang], or the string for the rest. */
internal fun tileKind(world: World, x: Int, y: Int, lang: String): Any {
    val i = world.index(x, y)
    val road = world.road[i].toInt()
    val house = world.roster.houses.getOrNull(houseOf(world.house[i].toInt()))
    return when {
        house != null -> house.name(lang)
        world.canals.contains(i) -> Res.string.kind_canal
        world.locks.containsKey(i) -> Res.string.kind_lock
        world.roadSpanAt(i) != null -> if (world.roadSpanAt(i)!!.tunnel) Res.string.tool_tunnel else Res.string.tool_bridge
        road != 0 -> if (road and PAVED != 0) Res.string.paved_street else Res.string.dirt_road
        world.trackAt(x, y) != 0 -> Res.string.kind_track
        world.isWater(x, y) -> Res.string.kind_water
        else -> Res.string.kind_land
    }
}

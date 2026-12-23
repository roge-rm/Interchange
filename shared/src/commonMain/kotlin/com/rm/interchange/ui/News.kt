package com.rm.interchange.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.rm.interchange.res.*
import com.rm.interchange.sim.Aircraft
import com.rm.interchange.sim.Autorenew
import com.rm.interchange.sim.CLOSING_NOTICE
import com.rm.interchange.sim.Carrier
import com.rm.interchange.sim.ClimateLine
import com.rm.interchange.sim.Crash
import com.rm.interchange.sim.Goal
import com.rm.interchange.sim.Industry
import com.rm.interchange.sim.News
import com.rm.interchange.sim.RivalMove
import com.rm.interchange.sim.RoadVehicle
import com.rm.interchange.sim.Ship
import com.rm.interchange.sim.StopKind
import com.rm.interchange.sim.Stopped
import com.rm.interchange.sim.Train
import com.rm.interchange.sim.UpgradeWhy
import com.rm.interchange.sim.Warning
import com.rm.interchange.sim.World
import com.rm.interchange.sim.WorldView
import com.rm.interchange.sim.contractView
import com.rm.interchange.sim.crashFor
import com.rm.interchange.sim.nearestTown
import com.rm.interchange.sim.refId
import com.rm.interchange.sim.refKind
import com.rm.interchange.sim.vehicleOf
import com.rm.interchange.sim.vehicleRef
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringArrayResource
import org.jetbrains.compose.resources.stringResource

/** How long a piece of news shows, in milliseconds. */
private const val NEWS_MILLIS = 5000L

/**
 * Under the strip: what stopped the clock till it's set going again, or the latest news in [view] for a few seconds
 * after it comes. A tap goes to where it happened.
 */
@Composable
internal fun NewsChip(world: World, view: WorldView?, clock: GameClock, cards: GameCards, windows: OpenWindows, modifier: Modifier) {
    val me = LocalCompany.current
    val latest = view?.news?.lastOrNull { newsForMe(world, it, me) }
    var shown by remember(world) { mutableStateOf<News?>(null) }
    var seen by remember(world) { mutableStateOf<News?>(null) }
    LaunchedEffect(latest) {
        // The news there when the game opens is old, so only what comes after shows.
        if (seen == null) {
            seen = latest ?: return@LaunchedEffect
            return@LaunchedEffect
        }
        if (latest == null || latest === seen) return@LaunchedEffect
        seen = latest
        shown = latest
        delay(NEWS_MILLIS)
        shown = null
    }
    val stopped = clock.stopped
    if (stopped != null) return Box(modifier) {
        // The desktop's windows move down out of its way while it's up.
        val density = LocalDensity.current.density
        DisposableEffect(windows) { onDispose { windows.letGo("stop") } }
        Box(Modifier.onGloballyPositioned { windows.keepOff("stop", it.boundsInRoot(), density) }) {
            MessageChip(stoppedText(world, view, stopped), { GlyphIcon(Glyph.Pause, LocalColors.current.text, Modifier.padding(4.dp).size(18.dp)) }) {
                clock.seen()
                goToStop(world, view, stopped, cards, windows)
            }
        }
    }
    AnimatedVisibility(shown != null, enter = fadeIn(), exit = fadeOut(), modifier = modifier) {
        val n = shown ?: seen ?: return@AnimatedVisibility
        val about = newsCompany(world, n)
        MessageChip(newsText(world, n), about?.let { co -> { CompanyInsignia(co, 28.dp) } }) { goToNews(world, view, n, cards) }
    }
}

/** What stopped the clock, as words. */
@Composable
private fun stoppedText(world: World, view: WorldView?, s: Stopped): String {
    s.news?.let { return newsText(world, it) }
    if (s.kind == StopKind.Losing) return pluralStringResource(Res.plurals.stopped_losing, s.about, s.about)
    return stringResource(if (s.kind == StopKind.Blocked) Res.string.stopped_blocked else Res.string.stopped_lost, vehicleRefName(view, s.about))
}

/** The name of the vehicle [ref] stands for (see [com.rm.interchange.sim.vehicleRef]), empty if it's gone. */
@Composable
internal fun vehicleRefName(view: WorldView?, ref: Int): String {
    val id = refId(ref)
    return when (refKind(ref)) {
        Autorenew.TRAIN -> view?.trains?.firstOrNull { it.id == id }?.let { trainName(it) }
        Autorenew.ROAD -> view?.roadVehicles?.firstOrNull { it.id == id }?.let { roadVehicleName(it) }
        Autorenew.SHIP -> view?.ships?.firstOrNull { it.id == id }?.let { shipName(it) }
        else -> view?.aircraft?.firstOrNull { it.id == id }?.let { aircraftName(it) }
    } ?: ""
}

/** The vehicle [ref] stands for and where it is, for the map to open, or null if it's gone. */
internal fun vehicleRefPlace(view: WorldView?, ref: Int): ShowVehicle? {
    val id = refId(ref)
    return when (refKind(ref)) {
        Autorenew.TRAIN -> view?.trains?.firstOrNull { it.id == id }?.let { ShowVehicle(ShowVehicle.TRAIN, id, it.x, it.y) }
        Autorenew.ROAD -> view?.roadVehicles?.firstOrNull { it.id == id }?.let { ShowVehicle(ShowVehicle.ROAD, id, it.x, it.y) }
        Autorenew.SHIP -> view?.ships?.firstOrNull { it.id == id }?.let { ShowVehicle(ShowVehicle.SHIP, id, it.x, it.y) }
        else -> view?.aircraft?.firstOrNull { it.id == id }?.let { ShowVehicle(ShowVehicle.AIRCRAFT, id, it.x, it.y) }
    }
}

/** Opens what stopped the clock: the vehicle, the place in the news, or the window that lists it. */
private fun goToStop(world: World, view: WorldView?, s: Stopped, cards: GameCards, windows: OpenWindows) {
    val n = s.news
    when {
        s.kind == StopKind.Losing -> windows.open(if (n == null) Win.Attention else Win.Finances)
        n == null -> vehicleRefPlace(view, s.about)?.let { cards.show(it) }
        else -> {
            goToNews(world, view, n, cards)
            if (s.kind == StopKind.Contracts) windows.open(Win.Contracts)
            if (s.kind == StopKind.Goals) windows.open(Win.Goals)
            if (s.kind == StopKind.Companies && n.kind != News.GRUDGE && n.kind != News.RIVAL_MOVE) windows.open(Win.Companies)
            if (s.kind == StopKind.Subsidies) windows.open(Win.Subsidies)
        }
    }
}

/** Moves the map to where news [n] happened, and opens the card of the vehicle it's about. */
private fun goToNews(world: World, view: WorldView?, n: News, cards: GameCards) {
    if (n.kind < News.PROSPECTING_FAILED || n.kind == News.INDUSTRY_CLOSING) world.industries.getOrNull(n.about)?.let { cards.go(it.x + 1f, it.y + 1f) }
    when (n.kind) {
        News.SNOWBOUND, News.TRAIN_OLD, News.TRAIN_STUCK -> vehicleRef(Autorenew.TRAIN, n.about)
        News.SLID -> vehicleRef(Autorenew.ROAD, n.about)
        News.DIVERTED -> vehicleRef(Autorenew.AIRCRAFT, n.about)
        News.RENEW_FAILED, News.UPGRADE_FAILED, News.RAN_FLAT -> n.about
        else -> null
    }?.let { vehicleRefPlace(view, it) }?.let { cards.show(it) }
    if (n.kind == News.SUBSIDY_OFFERED || n.kind == News.SUBSIDY_AWARDED) subsidyStart(world, n.about).let { (x, y) -> cards.go(x, y) }
    if (n.kind in News.CONTRACT_OFFERED..News.CONTRACT_DONE || n.kind == News.RACE_WON || n.kind == News.RACE_NOBODY) contractMapPlace(world, n.about)?.let { (x, y) -> cards.go(x, y) }
    if (n.kind == News.GOAL_MET || n.kind == News.GOAL_FAILED) goalPlace(world, n.about)?.let { (x, y) -> cards.go(x, y) }
    if (n.kind == News.WASHOUT || n.kind == News.FIRE || n.kind == News.AVALANCHE || n.kind == News.BIG_FIRE || n.kind == News.FLOOD) cards.go(n.about % world.width + 0.5f, n.about / world.width + 0.5f)
    if (n.kind == News.MILESTONE) cards.windows.open(Win.Milestones)
    if (n.kind == News.GRUDGE) cards.windows.open(OwnerPane(n.about and 255))
    if (n.kind == News.RIVAL_MOVE) movePlace(world, n.about)?.let { (x, y) -> cards.go(x, y) }
    if (n.kind == News.DECADE) cards.windows.open(DecadePane(n.about))
    if (News.isWarning(n.kind)) warnPlace(world, n.about)?.let { (x, y) -> cards.go(x, y) }
    if (n.kind == News.CRASH) world.crashFor(n.about)?.let { k -> cards.go(k.tile % world.width + 0.5f, k.tile / world.width + 0.5f) }
}

/** Where a rival opened what [about] tells of, or null if the station's gone. */
internal fun movePlace(world: World, about: Int): Pair<Float, Float>? =
    world.stations.getOrNull(RivalMove.station(about))?.let { it.signX + 0.5f to it.signY + 0.5f }

/** The company a piece of news is about, if it's about one: for one bought, the buyer. */
internal fun newsCompany(world: World, n: News): com.rm.interchange.sim.Company? = when (n.kind) {
    News.COMPANY_TROUBLE, News.COMPANY_FOR_SALE, News.COMPANY_BANKRUPT, News.COMPANY_RESTARTED, News.COMPANY_STARTED -> world.companies.getOrNull(n.about)
    News.COMPANY_BOUGHT -> world.companies.getOrNull(n.about shr 8)
    News.SUBSIDY_AWARDED -> world.companies.getOrNull(world.subsidies.getOrNull(n.about)?.company ?: -1)
    News.GOAL_MET -> world.companies.getOrNull(world.goals.getOrNull(n.about)?.by ?: -1)
    News.GRUDGE, News.RIVAL_MOVE -> world.companies.getOrNull(n.about and 255)
    in News.CONTRACT_MET..News.CONTRACT_DONE, News.RACE_WON -> world.companies.getOrNull(world.contracts.getOrNull(n.about)?.company ?: -1)
    News.CRASH -> world.companies.getOrNull(world.crashFor(n.about)?.vehicles?.firstOrNull()?.owner ?: -1)
    else -> null
}

/** Whether news [n] has anything to say to company [me]: its own start doesn't, nor does what happens to another company's vehicles and contracts. */
internal fun newsForMe(world: World, n: News, me: Int): Boolean = when (n.kind) {
    News.WARN_SNOW, News.WARN_ICE, News.WARN_STORM, News.WARN_COLD, News.WARN_FIRE, News.WARN_FLOOD, News.WARN_THAW -> Warning.company(n.about) == me
    News.COMPANY_STARTED -> n.about != me
    News.MILESTONE -> n.about shr 8 == me
    News.DECADE -> me >= 0
    in News.CONTRACT_MET..News.CONTRACT_DONE -> world.contractView(n.about)?.company == me
    News.RACE_NOBODY -> world.contractView(n.about)?.racers.orEmpty().any { it.company == me }
    News.RENEW_FAILED, News.UPGRADE_FAILED, News.RAN_FLAT -> world.vehicleOf(n.about)?.owner == me
    News.DIVERTED -> world.aircraft.getOrNull(n.about)?.owner == me
    News.SLID -> world.roadVehicles.getOrNull(n.about)?.owner == me
    else -> true
}

/** What a piece of news says. */
@Composable
internal fun newsText(world: World, n: News): String {
    val me = LocalCompany.current
    if (n.kind == News.MILESTONE || n.kind == News.DECADE) return recordNews(n, me)
    if (n.kind == News.COMPANY_RESTARTED) return if (n.about == me) stringResource(Res.string.news_you_restart)
        else stringResource(Res.string.news_company_restart, world.companies.getOrNull(n.about)?.name ?: "")
    if (n.kind == News.COMPANY_STARTED) return if (n.about == me) "" else stringResource(Res.string.news_company_started, world.companies.getOrNull(n.about)?.name ?: "")
    if (n.kind == News.NEW_VEHICLE) {
        val e = world.roster.getOrNull(n.about) ?: return ""
        val lang = languageCode()
        return stringResource(Res.string.news_new_vehicle, e.name(lang), e.type(lang).lowercase())
    }
    if (n.kind in News.COMPANY_TROUBLE..News.COMPANY_BANKRUPT) {
        @Composable fun name(id: Int) = if (id == me) stringResource(Res.string.your_company) else world.companies.getOrNull(id)?.name ?: ""
        return when (n.kind) {
            News.COMPANY_TROUBLE -> if (n.about == me) stringResource(Res.string.news_your_trouble) else stringResource(Res.string.news_company_trouble, name(n.about))
            News.COMPANY_FOR_SALE -> stringResource(Res.string.news_company_for_sale, name(n.about))
            News.COMPANY_BOUGHT -> if (n.about and 255 == me) stringResource(Res.string.news_you_were_bought, name(n.about shr 8))
                else stringResource(Res.string.news_company_bought, name(n.about shr 8), name(n.about and 255))
            else -> stringResource(Res.string.news_company_bankrupt, name(n.about))
        }
    }
    if (n.kind == News.SUBSIDY_OFFERED) return stringResource(Res.string.news_subsidy_offered, subsidyRoute(world, n.about))
    if (n.kind == News.SUBSIDY_AWARDED) {
        val co = world.companies.getOrNull(world.subsidies.getOrNull(n.about)?.company ?: -1)
        val name = if (co == null || co.id == me) stringResource(Res.string.your_company) else co.name
        return stringResource(Res.string.news_subsidy_won, name, subsidyRoute(world, n.about))
    }
    if (n.kind == News.GOAL_MET || n.kind == News.GOAL_FAILED) {
        val g = world.goals.getOrNull(n.about) ?: return ""
        if (n.kind == News.GOAL_FAILED) return stringResource(Res.string.news_goal_failed, goalText(world, g))
        val name = if (g.by == me) stringResource(Res.string.your_company) else world.companies.getOrNull(g.by)?.name ?: ""
        return stringResource(Res.string.news_goal_met, name, goalText(world, g))
    }
    if (n.kind in News.CONTRACT_OFFERED..News.CONTRACT_DONE) {
        val k = world.contractView(n.about) ?: return ""
        if (n.kind != News.CONTRACT_OFFERED && k.company != me) return ""
        val text = contractText(world, k)
        return when (n.kind) {
            News.CONTRACT_OFFERED -> racersText(world, k, me).let { if (it.isEmpty()) stringResource(Res.string.news_contract_offered, text) else stringResource(Res.string.news_contract_offered_after, text, it) }
            News.CONTRACT_MET -> stringResource(Res.string.news_contract_met, text)
            News.CONTRACT_MISSED -> stringResource(Res.string.news_contract_missed, text)
            News.CONTRACT_FAILED -> stringResource(Res.string.news_contract_failed, text, money(k.penalty))
            else -> stringResource(Res.string.news_contract_done, text)
        }
    }
    if (n.kind == News.RACE_WON || n.kind == News.RACE_NOBODY) {
        val k = world.contractView(n.about) ?: return ""
        val text = contractText(world, k)
        val mine = k.racers.any { it.company == me }
        return when {
            n.kind == News.RACE_NOBODY -> if (mine) stringResource(Res.string.news_race_nobody, text) else ""
            k.racers.size < 2 -> if (k.company == me) stringResource(Res.string.news_race_left, text) else stringResource(Res.string.news_contract_taken, ownerOf(world, k.company), text)
            k.company == me -> stringResource(Res.string.news_race_yours, racersText(world, k, me), text)
            mine -> stringResource(Res.string.news_race_lost, ownerOf(world, k.company), text)
            else -> stringResource(Res.string.news_race_won, ownerOf(world, k.company), text)
        }
    }
    if (n.kind == News.GRUDGE) {
        val reason = stringArrayResource(Res.array.feeling_reasons).getOrElse(n.about shr 16) { "" }
        val against = n.about shr 8 and 255
        return if (against == me) stringResource(Res.string.news_grudge_you, ownerOf(world, n.about and 255), reason)
        else stringResource(Res.string.news_grudge, ownerOf(world, n.about and 255), world.companies.getOrNull(against)?.name ?: "", reason)
    }
    if (n.kind == News.RIVAL_MOVE) {
        val at = world.stations.getOrNull(RivalMove.station(n.about)) ?: return ""
        val town = world.towns.getOrNull(world.nearestTown(at.signY * world.width + at.signX))?.name ?: return ""
        return stringResource(
            when (RivalMove.kind(n.about)) { RivalMove.RAIL -> Res.string.news_move_rail; RivalMove.SHIP -> Res.string.news_move_ship; else -> Res.string.news_move_air },
            ownerOf(world, RivalMove.company(n.about)), town,
        )
    }
    if (n.kind == News.FUEL_SHOCK) return stringResource(Res.string.news_fuel_shock, com.rm.interchange.sim.EraCosts.SHOCKS.getOrElse(n.about) { 0 })
    if (n.kind == News.SCENARIO_WON || n.kind == News.SCENARIO_LOST) {
        val title = world.scenario?.title?.ifBlank { null } ?: stringResource(Res.string.untitled)
        return stringResource(if (n.kind == News.SCENARIO_WON) Res.string.news_scenario_won else Res.string.news_scenario_lost, title)
    }
    if (News.isWarning(n.kind)) {
        if (Warning.company(n.about) != me) return ""
        val place = world.towns.getOrNull(Warning.town(n.about))?.name ?: stringResource(Res.string.warn_line)
        val days = Warning.days(n.about).coerceAtLeast(1)
        val when_ = pluralStringResource(Res.plurals.warn_when, days, days)
        return stringResource(when (n.kind) { News.WARN_SNOW -> Res.string.news_warn_snow; News.WARN_ICE -> Res.string.news_warn_ice; News.WARN_STORM -> Res.string.news_warn_storm; News.WARN_FIRE -> Res.string.news_warn_fire; News.WARN_FLOOD -> Res.string.news_warn_flood; News.WARN_THAW -> Res.string.news_warn_thaw; else -> Res.string.news_warn_cold }, place, when_)
    }
    if (n.kind == News.BIG_FIRE || n.kind == News.FLOOD) {
        val town = world.nearestTown(n.about)
        val place = world.towns.getOrNull(town)?.name
        return if (place == null) stringResource(if (n.kind == News.BIG_FIRE) Res.string.news_big_fire_far else Res.string.news_flood_far)
        else stringResource(if (n.kind == News.BIG_FIRE) Res.string.news_big_fire else Res.string.news_flood, place)
    }
    if (n.kind == News.CLIMATE_DECADE) {
        val later = ClimateLine.later(n.about)
        val sooner = ClimateLine.sooner(n.about)
        val open = ClimateLine.open(n.about)
        if (later == ClimateLine.NO_FREEZE) return stringResource(Res.string.news_climate_none)
        return when {
            later == 0 && sooner == 0 && open == 0 -> stringResource(Res.string.news_climate_same)
            later == 0 && sooner == 0 -> stringResource(Res.string.news_climate_open, open)
            later > 0 && sooner > 0 -> stringResource(Res.string.news_climate_season, later, sooner)
            later > 0 -> stringResource(Res.string.news_climate_later, later)
            else -> stringResource(Res.string.news_climate_sooner, sooner)
        }
    }
    if (n.kind == News.PROSPECTING_FAILED) return stringResource(Res.string.news_prospect_failed, world.roster.industries.getOrNull(n.about)?.name(languageCode()) ?: "")
    if (n.kind == News.WASHOUT || n.kind == News.FIRE || n.kind == News.AVALANCHE) return stringResource(when (n.kind) { News.FIRE -> Res.string.news_fire; News.AVALANCHE -> Res.string.news_avalanche; else -> Res.string.news_washout })
    if (n.kind == News.DIVERTED) {
        if (world.aircraft.getOrNull(n.about)?.owner != me) return ""
        val craft = world.aircraft.getOrNull(n.about)
        val name = craft?.name?.takeIf { it.isNotEmpty() } ?: stringResource(Res.string.aircraft_n, craft?.number?.takeIf { it > 0 } ?: n.about + 1)
        return stringResource(Res.string.news_diverted, name)
    }
    if (n.kind == News.RENEW_FAILED || n.kind == News.UPGRADE_FAILED || n.kind == News.RAN_FLAT) {
        val id = n.about and ((1 shl Autorenew.KIND_SHIFT) - 1)
        val v: Carrier = when (n.about shr Autorenew.KIND_SHIFT) {
            Autorenew.TRAIN -> world.trains.getOrNull(id)
            Autorenew.ROAD -> world.roadVehicles.getOrNull(id)
            Autorenew.SHIP -> world.ships.getOrNull(id)
            else -> world.aircraft.getOrNull(id)
        }?.takeIf { it.owner == me } ?: return ""
        val name = when (v) {
            is Train -> v.name.ifEmpty { stringResource(Res.string.train_n, if (v.number > 0) v.number else id + 1) }
            is RoadVehicle -> v.name.ifEmpty { stringResource(Res.string.road_vehicle_n, if (v.number > 0) v.number else id + 1) }
            is Ship -> v.name.ifEmpty { stringResource(Res.string.ship_n, if (v.number > 0) v.number else id + 1) }
            is Aircraft -> v.name.ifEmpty { stringResource(Res.string.aircraft_n, if (v.number > 0) v.number else id + 1) }
            else -> return ""
        }
        // The reason kept is the one the news was about till it changes.
        return when {
            n.kind == News.RENEW_FAILED -> stringResource(Res.string.news_renew_failed, name)
            n.kind == News.RAN_FLAT -> stringResource(Res.string.news_ran_flat, name)
            v.upgradeWhy > UpgradeWhy.OK -> stringResource(Res.string.news_upgrade_failed, name, upgradeWhyText(v.upgradeWhy))
            else -> stringResource(Res.string.news_upgrade_failed_was, name)
        }
    }
    if (n.kind == News.SLID) {
        if (world.roadVehicles.getOrNull(n.about)?.owner != me) return ""
        val road = world.roadVehicles.getOrNull(n.about)
        val name = road?.name?.takeIf { it.isNotEmpty() } ?: stringResource(Res.string.road_vehicle_n, road?.number?.takeIf { it > 0 } ?: n.about + 1)
        return stringResource(Res.string.news_slid, name)
    }
    if (n.kind == News.CRASH) {
        val k = world.crashFor(n.about) ?: return ""
        val names = k.vehicles.map { v ->
            val company = world.companies.getOrNull(v.owner)?.name ?: ""
            when {
                v.name.isNotEmpty() -> v.name
                v.kind == Crash.ROAD -> world.roadVehicles.getOrNull(v.id)?.number.let { n -> val shown = if (n != null && n > 0) n else v.id + 1; if (v.owner == me) stringResource(Res.string.road_vehicle_n, shown) else stringResource(Res.string.company_road_vehicle, company, shown) }
                v.kind == Crash.AIRCRAFT -> world.aircraft.getOrNull(v.id)?.number.let { n -> val shown = if (n != null && n > 0) n else v.id + 1; if (v.owner == me) stringResource(Res.string.aircraft_n, shown) else stringResource(Res.string.company_aircraft, company, shown) }
                v.owner == me -> stringResource(Res.string.train_n, world.trains.getOrNull(v.id)?.number.let { n -> if (n != null && n > 0) n else v.id + 1 })
                else -> stringResource(Res.string.company_train, company, world.trains.getOrNull(v.id)?.number.let { n -> if (n != null && n > 0) n else v.id + 1 })
            }
        }
        val name = if (names.size < 2) names.firstOrNull() ?: "" else stringResource(Res.string.name_and, names.dropLast(1).joinToString(", "), names.last())
        val place = world.towns.getOrNull(k.town)?.name ?: "${k.tile % world.width}, ${k.tile / world.width}"
        return if (k.lost > 0) stringResource(Res.string.news_crash_lost, name, place, k.lost) else stringResource(Res.string.news_crash, name, place)
    }
    if (n.kind == News.SNOWBOUND || n.kind == News.TRAIN_OLD || n.kind == News.TRAIN_STUCK) {
        if (world.trains.getOrNull(n.about)?.owner != me) return ""
        val train = world.trains.getOrNull(n.about)
        val name = train?.name?.takeIf { it.isNotEmpty() } ?: stringResource(Res.string.train_n, train?.number?.takeIf { it > 0 } ?: n.about + 1)
        return stringResource(when (n.kind) { News.SNOWBOUND -> Res.string.news_snowbound; News.TRAIN_STUCK -> Res.string.news_stuck; else -> Res.string.news_old }, name)
    }
    val ind = world.industries.getOrNull(n.about) ?: return ""
    val name = industryName(world, ind, languageCode())
    if (n.kind == News.INDUSTRY_CLOSING) return pluralStringResource(Res.plurals.news_closing, CLOSING_NOTICE, name, CLOSING_NOTICE)
    return stringResource(
        when (n.kind) {
            News.INDUSTRY_OPENS -> Res.string.news_opens
            News.INDUSTRY_CLOSES -> Res.string.news_closes
            News.PRODUCTION_UP -> Res.string.news_more
            else -> Res.string.news_less
        },
        name,
    )
}

/** Subsidy [i]'s route as words: what, from where, to where. */
@Composable
fun subsidyRoute(world: World, i: Int): String {
    val s = world.subsidies.getOrNull(i) ?: return ""
    val lang = languageCode()
    val cargo = cargoNames().getOrElse(s.cargo) { "" }
    fun place(id: Int) = if (s.towns) world.towns.getOrNull(id)?.name ?: "" else world.industries.getOrNull(id)?.let { industryName(world, it, lang) } ?: ""
    return stringResource(Res.string.subsidy_route, cargo, place(s.from), place(s.to))
}

/** What goal [g] asks, as words: the town to grow, what to deliver where, and so on, and by when. */
@Composable
fun goalText(world: World, g: Goal): String {
    fun town(id: Int) = world.towns.getOrNull(id)?.name ?: ""
    val amount = Numbers.grouped(g.amount)
    return when (g.kind) {
        Goal.TOWN_POP -> stringResource(Res.string.goal_town, town(g.town), amount, g.deadline)
        Goal.DELIVER -> {
            val cargo = cargoNames().getOrElse(g.cargo) { "" }
            val place = if (g.industry >= 0) world.industries.getOrNull(g.industry)?.let { industryName(world, it, languageCode()) } ?: "" else town(g.town)
            stringResource(Res.string.goal_deliver, amount, cargo, place, g.deadline)
        }
        Goal.CONNECT -> stringResource(Res.string.goal_connect, amount, town(g.town), town(g.town2), g.deadline)
        Goal.COMPANY_VALUE -> stringResource(Res.string.goal_value, money(g.amount), g.deadline)
        else -> stringResource(Res.string.goal_profit, money(g.amount), g.deadline)
    }
}

/** Where goal [i] is on the map, its town or industry, or null for one about a company. */
fun goalPlace(world: World, i: Int): Pair<Float, Float>? {
    val g = world.goals.getOrNull(i) ?: return null
    if (g.industry >= 0) return world.industries.getOrNull(g.industry)?.let { it.x + 1f to it.y + 1f }
    return world.towns.getOrNull(g.town)?.let { it.x + 0.5f to it.y + 0.5f }
}

/** Where subsidy [i]'s route starts, as a map spot to go to. */
fun subsidyStart(world: World, i: Int): Pair<Float, Float> {
    val s = world.subsidies.getOrNull(i) ?: return 0f to 0f
    return if (s.towns) world.towns.getOrNull(s.from)?.let { it.x + 0.5f to it.y + 0.5f } ?: (0f to 0f)
    else world.industries.getOrNull(s.from)?.let { it.x + 1f to it.y + 1f } ?: (0f to 0f)
}

/**
 * An industry's name with its town's, as each language puts it: Elmbrook Coal
 * Mine, or Mine de charbon d'Elmbrook.
 */
fun industryName(world: World, ind: Industry, lang: String): String =
    // A second of a kind by the same town is numbered.
    industryName(world, ind, lang, world.industries.count { it.id < ind.id && it.kind == ind.kind && it.town == ind.town } + 1)

/** [ind]'s name, the [n]th of its kind by its town. */
fun industryName(world: World, ind: Industry, lang: String, n: Int): String {
    val kind = world.roster.industries[ind.kind].name(lang)
    return industryName(world.towns.getOrNull(ind.town)?.name ?: "", kind, lang, n)
}

/** The name of the [n]th [kind] by [town], or by none if that's empty. */
fun industryName(town: String, kind: String, lang: String, n: Int): String {
    val number = if (n > 1) " $n" else ""
    if (town.isEmpty()) return kind + number
    if (lang != "fr") return "$town $kind$number"
    val vowel = town.firstOrNull()?.lowercaseChar()?.let { it in "aeiouyhéèêàâîôû" } == true
    return (if (vowel) "$kind d'$town" else "$kind de $town") + number
}

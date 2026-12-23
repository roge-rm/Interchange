package com.rm.interchange.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.rm.interchange.map.companyColour
import com.rm.interchange.res.*
import com.rm.interchange.server.GameThread
import com.rm.interchange.sim.Contract
import com.rm.interchange.sim.OwnerView
import com.rm.interchange.sim.RivalStyle
import com.rm.interchange.sim.Why
import com.rm.interchange.sim.World
import com.rm.interchange.sim.contractView
import com.rm.interchange.sim.feelLevel
import com.rm.interchange.sim.ownerView
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.stringArrayResource
import org.jetbrains.compose.resources.stringResource

/** How often an open owner's card looks again, in milliseconds. */
private const val OWNER_MILLIS = 1000L

/** A computer company by its owner, "Ada Fraser of Kenora Freight", or a player's by its name. */
@Composable
internal fun ownerOf(world: World, company: Int): String {
    val co = world.companies.getOrNull(company) ?: return ""
    return if (co.owner.isEmpty()) co.name else stringResource(Res.string.owner_of, co.owner, co.name)
}

/** The word for a feeling, from a grudge to respect. */
@Composable
internal fun feelingWord(feel: Int): String = stringArrayResource(Res.array.feelings).getOrElse(feelLevel(feel)) { "" }

@Composable
internal fun feelingColour(feel: Int): Color? = when (feelLevel(feel)) {
    0 -> LocalColors.current.bad
    1 -> LocalColors.current.warn
    2 -> null
    else -> LocalColors.current.good
}

/** What the reason [why] is about, by name, or empty. */
@Composable
private fun whyPlace(world: World, why: Int, about: Int): String = when (why) {
    Why.CONTRACT, Why.KEPT -> world.contractView(about)?.let { contractText(world, it) }
    Why.TOWN, Why.CRASH -> world.towns.getOrNull(about)?.name
    Why.INDUSTRY -> world.industries.getOrNull(about)?.let { industryName(world, it, languageCode()) }
    Why.BOUGHT -> world.companies.getOrNull(about)?.name
    else -> null
} ?: ""

/** Why a rival feels as it does, "Because of the same towns: Kenora", or null with nothing to say. */
@Composable
internal fun whyText(world: World, feel: Int, why: Int, about: Int): String? {
    if (feelLevel(feel) == 2 || why == Why.NONE) return null
    val reason = stringResource(Res.string.feeling_why, stringArrayResource(Res.array.feeling_reasons).getOrElse(why) { "" })
    val place = whyPlace(world, why, about)
    return if (place.isEmpty()) reason else stringResource(Res.string.feeling_why_place, reason, place)
}

/** A sentence or two on how an owner runs their company. */
@Composable
private fun ownerWays(o: OwnerView): String {
    val runs = stringResource(
        when (o.style) {
            RivalStyle.HAULER -> Res.string.owner_hauler
            RivalStyle.SHIPPING -> if (o.freight) Res.string.owner_shipping_freight else Res.string.owner_shipping
            RivalStyle.AIRLINE -> if (o.freight) Res.string.owner_airline_mail else Res.string.owner_airline
            else -> Res.string.owner_general
        },
    )
    return runs + " " + stringArrayResource(Res.array.owner_borrows).getOrElse(o.borrow) { "" }
}

/** A computer company's owner: their company, how they run it, how they feel about each other one and why, and the contracts they're after or have. */
@Composable
fun OwnerWindow(runner: GameThread, world: World, company: Int, onGo: (Float, Float) -> Unit, onContracts: () -> Unit, onCompanies: () -> Unit, onClose: () -> Unit) {
    val c = LocalColors.current
    val me = LocalCompany.current
    val o by produceState<OwnerView?>(null, runner, company) {
        while (true) {
            value = mapRead(runner) { it.ownerView(company) }
            delay(OWNER_MILLIS)
        }
    }
    val co = world.companies.getOrNull(company)
    Window(co?.owner?.ifEmpty { co.name } ?: "", onClose, Glyph.Briefcase) {
        val own = o
        if (co == null || own == null) {
            if (co?.gone == true) Text(stringResource(Res.string.company_gone), color = c.textDim, style = KitType.Body)
            return@Window
        }
        val home = world.towns.getOrNull(own.home)
        val style = stringArrayResource(Res.array.company_styles).getOrElse(own.style) { "" }
        ListRow(
            Glyph.Home, co.name, home?.let { stringResource(Res.string.company_based_style, it.name, style) },
            home?.let { t -> { onGo(t.x + 0.5f, t.y + 0.5f) } }, companyColour(company), co.insignia,
        )
        Text(ownerWays(own), color = c.text, style = KitType.Body)
        Head(stringResource(Res.string.owner_feels))
        // The player's company first.
        for (f in own.feelings.sortedBy { it.company != me }) {
            val other = world.companies.getOrNull(f.company) ?: continue
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                MeterRow(
                    if (f.company == me) stringResource(Res.string.your_company) else other.name, (f.feel + 100) / 200f, feelingWord(f.feel),
                    lead = { Badge(Glyph.Home, companyColour(f.company), other.insignia, 24.dp) }, colour = feelingColour(f.feel) ?: c.textDim,
                )
                whyText(world, f.feel, f.why, f.about)?.let { Text(it, color = c.textDim, style = KitType.Dim, modifier = Modifier.padding(start = 34.dp)) }
            }
        }
        if (own.contracts.isNotEmpty()) Head(stringResource(Res.string.contracts))
        for (k in own.contracts) {
            val line = stringResource(if (k.status == Contract.RUNNING) Res.string.owner_has_contract else Res.string.owner_after_contract)
            ListRow(Glyph.Package, contractText(world, k), line, onContracts)
        }
        ActionButton(stringResource(Res.string.companies), onClick = onCompanies)
    }
}

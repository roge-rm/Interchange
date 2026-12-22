package com.rm.interchange.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rm.interchange.map.Atlas
import com.rm.interchange.map.StaticCells
import com.rm.interchange.map.Zoom
import com.rm.interchange.map.Sheets
import com.rm.interchange.res.Res
import com.rm.interchange.res.cargoes
import com.rm.interchange.res.percent
import com.rm.interchange.sim.Engine
import com.rm.interchange.sim.House
import com.rm.interchange.sim.IndustryKind
import org.jetbrains.compose.resources.stringArrayResource
import org.jetbrains.compose.resources.stringResource
import kotlin.math.min
import kotlin.math.roundToInt

/*
 * The kit for laying out what windows and cards show, so every one looks alike. Use only these, with KitType for
 * text and KitSpace for gaps, rather than sizing text or padding by hand.
 *
 * - Head (Kit.kt): small capitals over each group of rows. Every group of facts gets one.
 * - InfoRow: a label with its value right-aligned, and a glyph before it if it helps. For single facts:
 *   temperature, money, a date, a count.
 * - StatColumns: a few short facts side by side, each a dim label over its value, lined up from row to row. For
 *   numbers read together: speed, capacity, power, or a company's value, money and loan.
 *   StatGrid is the same wrapped into even rows when the width is short.
 * - CargoRow: a cargo's colour, its name and an amount right-aligned, with an optional bar and percent. For what a
 *   station has waiting, what an industry makes or a vehicle carries.
 * - FillBar and FillBarRow: a bar filled to a share, coloured from bad to good. For ratings, % carried, approval.
 *   MeterRow is a compact one on a single line, a bar and a word at its end, for a town's approval of each company.
 * - ActionRow: something to pay for or do, a glyph, its name and a price or how it stands right-aligned, or a
 *   button or tick at its end. For town actions and airport facilities.
 * - Badge (Kit.kt): a company's insignia in its colour, or a glyph on a tile.
 * - Grid: short items in two or more even columns. PlaceCell is a tile for one, a place's name over cargo amounts,
 *   for where a station's passengers and mail are going.
 * - PictureRow: a picture in a box, a title with a value at its end, a dim line, a stats line and anything under
 *   them, tappable and lit when selected. For lists of vehicles, industries, buildings, companies (a Badge for the
 *   picture) and anything else with a picture. ListRow (Kit.kt) is the same for a glyph instead of a picture.
 * - PictureGroup: one picture beside a group of rows of the same kind, each an AmountsRow, a name with cargo
 *   amounts in columns that line up. For the industries of each kind.
 * - VehiclePicture, IndustryPicture, HousePicture: the game's drawings, for a PictureRow's picture.
 * - OptionGroup: one of a few choices, each a glyph with a short label, across the width or in even rows.
 * - PictureChip: one of many kinds with pictures, a picture over its name, for a scrolling row in the tool tray.
 * - BulletRow: a sentence with a glyph or insignia as its bullet, tapped to go somewhere if it has a chevron. For
 *   news in the chronicle.
 * - OptionButton (Chrome.kt) and StepSliderRow (Kit.kt): the tool tray's rows of choices, a glyph on each button
 *   sharing the width, and a stepped value on one line. For track pieces, road surface, airport kind, bridge style,
 *   signal kind, signal spacing and town size.
 * - SegmentedChoice: one of many choices as even segments, wrapped into rows. For cargo choices.
 * - ButtonTiles: a card's actions as even tiles, each a glyph over a short label, lit when on. For what a vehicle
 *   or a building can be told to do.
 * - DataTable (Table.kt): many things of a kind as lines under column titles that sort them. For the desktop's lists of
 *   vehicles, industries and companies.
 * - SlimCard (Kit.kt): a card cut down to its title, a short scrolling list and its controls, for while the map
 *   is being tapped. For a vehicle's orders while adding stops.
 * - SwitchRow: a setting that's on or off, its label with a small switch at the end, as tall as an InfoRow.
 * - FillChips, StepSlider, VolumeSlider, TogglePill, BigButton (Kit.kt): one of a few words, a stepped value, a
 *   level from 0 to 100, on or off, and a window's main actions.
 */

/** The type scale. Colours come from [LocalColors]: [Colors.text] for titles and values, [Colors.textDim] for the rest. */
object KitType {
    /** A window's title. */
    val WindowTitle = TextStyle(fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
    /** A card's title, over the map. */
    val CardTitle = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
    /** A [Head], written in capitals. */
    val Head = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.6.sp)
    /** The title of a row in a list. */
    val RowTitle = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
    /** Labels and plain text. */
    val Body = TextStyle(fontSize = 14.sp)
    /** A value, with figures of one width so amounts line up. */
    val Value = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.SemiBold, fontFeatureSettings = "tnum")
    /** A row's second lines and stats. */
    val Dim = TextStyle(fontSize = 12.sp, fontFeatureSettings = "tnum")
    /** A line of a [DataTable], with figures of one width. */
    val Cell = TextStyle(fontSize = 13.sp, fontFeatureSettings = "tnum")
    /** Labels over values in [StatColumns], percents by a bar. */
    val Small = TextStyle(fontSize = 11.sp, fontFeatureSettings = "tnum")
    /** The title of a [ListRow], a goal or a company's money in a window. */
    val ListTitle = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
    /** The line under a [ListRow]'s title, notes and warnings under a control, the rows of a finance table. */
    val ListLine = TextStyle(fontSize = 13.sp)
    /** A setting's label in a window or screen, a [StepSlider]'s, and a scenario's briefing. */
    val Label = TextStyle(fontSize = 15.sp)
    /** The words on a [BigButton], a server or address to join, a scenario's title on its result. */
    val Lead = TextStyle(fontSize = 16.sp)
}

/** Paddings, gaps and sizes. */
object KitSpace {
    /** Inside a card or window's edge. */
    val Card = 10.dp
    /** Inside a row with a background, across and down. */
    val RowAcross = 8.dp
    val RowDown: Dp @Composable @ReadOnlyComposable get() = if (dense) 3.dp else 6.dp
    /** Between rows, and between a row's parts side by side. */
    val Gap: Dp @Composable @ReadOnlyComposable get() = if (dense) 4.dp else 6.dp
    val Inline = 10.dp
    /** Between the lines in a row. */
    val Tight = 2.dp
    /** Rounded corners of a row, and of what's in it. */
    val Corner = 10.dp
    val InnerCorner = 8.dp
    /** A glyph in a row. */
    val Glyph = 16.dp
    /** A picture's box in a [PictureRow]. */
    val PictureWidth: Dp @Composable @ReadOnlyComposable get() = if (dense) 58.dp else 76.dp
    val PictureHeight: Dp @Composable @ReadOnlyComposable get() = if (dense) 40.dp else 52.dp
    /** A bar in a [CargoRow] and its percent beside it. */
    val BarWidth = 48.dp
    val PercentWidth = 36.dp
    /** A [MeterRow]'s bar and the word after it, wide enough for the longest approval in French. */
    val MeterWidth = 56.dp
    val MeterText = 92.dp
    /** A cargo's swatch and amount in an [AmountsRow]. */
    val AmountWidth = 60.dp
    /** A [PictureChip], wide enough for two short lines of its name. */
    val ChipWidth = 76.dp
}

/** [label] with [value] right-aligned, and [glyph] before it; [valueColour] for a value to stand out, like a warning. */
@Composable
fun InfoRow(label: String, value: String, glyph: Glyph? = null, valueColour: Color? = null, modifier: Modifier = Modifier) {
    val c = LocalColors.current
    Row(
        modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(KitSpace.Gap),
    ) {
        glyph?.let { GlyphIcon(it, c.textDim, Modifier.size(KitSpace.Glyph)) }
        Text(label, color = c.textDim, style = KitType.Body, modifier = Modifier.weight(1f))
        // A long value wraps past 180 dp, so the label keeps its room.
        Text(value, color = valueColour ?: c.text, style = KitType.Value, textAlign = TextAlign.End, modifier = Modifier.widthIn(max = 180.dp))
    }
}

/**
 * [stats] side by side, each a label over its value, in [columns] equal shares so rows of them line up; blank shares
 * fill out a short row. [valueColours] picks out values, by place, like a loss in red; [weights] widen some shares, like
 * money beside short counts.
 */
@Composable
fun StatColumns(stats: List<Pair<String, String>>, columns: Int = stats.size, modifier: Modifier = Modifier, valueColours: List<Color?> = emptyList(), weights: List<Float> = emptyList()) {
    val c = LocalColors.current
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(KitSpace.Gap)) {
        for ((i, stat) in stats.withIndex()) {
            val (label, value) = stat
            Column(Modifier.weight(weights.getOrElse(i) { 1f }).semantics(mergeDescendants = true) {}) {
                Text(label, color = c.textDim, style = KitType.Small, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(value, color = valueColours.getOrNull(i) ?: c.text, style = KitType.Value, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        repeat(columns - stats.size) { Box(Modifier.weight(1f)) }
    }
}

/**
 * [stats] as [StatColumns], in as few even rows as fit when each needs [least] across, so rows of them line up from
 * one item to the next at any width.
 */
@Composable
fun StatGrid(stats: List<Pair<String, String>>, least: Dp = 72.dp, valueColours: List<Color?> = emptyList(), weights: List<Float> = emptyList()) {
    if (stats.isEmpty()) return
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val fit = ((maxWidth + KitSpace.Gap) / (least + KitSpace.Gap)).toInt().coerceIn(1, stats.size)
        val rows = (stats.size + fit - 1) / fit
        val across = (stats.size + rows - 1) / rows
        Column(verticalArrangement = Arrangement.spacedBy(KitSpace.Gap)) {
            for ((r, row) in stats.chunked(across).withIndex()) {
                StatColumns(row, across, valueColours = valueColours.drop(r * across), weights = if (rows == 1) weights else emptyList())
            }
        }
    }
}


/** A small square in [cargo]'s colour, edged so dark ones show on the panel. */
@Composable
fun CargoSwatch(cargo: Int, modifier: Modifier = Modifier) = ColourSwatch(cargoColour(cargo), modifier)

/** A small square in [colour], edged so dark ones show on the panel. */
@Composable
fun ColourSwatch(colour: Color, modifier: Modifier = Modifier) {
    val c = LocalColors.current
    val shape = RoundedCornerShape(3.dp)
    Box(modifier.size(12.dp).clip(shape).background(colour).border(1.dp, c.chromeEdge, shape))
}

/**
 * A cargo's swatch and name, with [amount] right-aligned, and when [share] is given a bar filled to it with [percent]
 * beside. [name] is the cargo's own unless given.
 */
@Composable
fun CargoRow(cargo: Int, amount: String, share: Float? = null, percent: String? = null, name: String? = null, modifier: Modifier = Modifier) {
    val c = LocalColors.current
    val names = cargoNames()
    Row(
        modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(KitSpace.Gap),
    ) {
        CargoSwatch(cargo)
        Text(name ?: names.getOrElse(cargo) { "" }, color = c.text, style = KitType.Body, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        Text(amount, color = c.text, style = KitType.Value, maxLines = 1, textAlign = TextAlign.End)
        if (share != null) {
            FillBar(share, Modifier.width(KitSpace.BarWidth))
            Text(percent ?: stringResource(Res.string.percent, (share.coerceIn(0f, 1f) * 100).roundToInt()), color = c.textDim, style = KitType.Small, textAlign = TextAlign.End, modifier = Modifier.width(KitSpace.PercentWidth))
        }
    }
}

/** A bar filled to [share], 0 to 1, red when low, amber in the middle and green when high, unless [colour] is given. */
@Composable
fun FillBar(share: Float, modifier: Modifier = Modifier, colour: Color? = null) {
    val c = LocalColors.current
    val s = share.coerceIn(0f, 1f)
    val fill = colour ?: when {
        s < 1f / 3 -> c.bad
        s < 2f / 3 -> c.warn
        else -> c.good
    }
    Box(modifier.height(6.dp).clip(RoundedCornerShape(3.dp)).background(c.textDim.copy(alpha = 0.25f))) {
        if (s > 0f) Box(Modifier.fillMaxHeight().fillMaxWidth(s).clip(RoundedCornerShape(3.dp)).background(fill))
        // Notches at the thirds, so low, middle and high show without the colour.
        if (colour == null) Row(Modifier.fillMaxSize()) {
            for (k in 0 until 3) {
                Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.CenterEnd) {
                    if (k < 2) Box(Modifier.width(1.dp).fillMaxHeight().background(c.page.copy(alpha = 0.7f)))
                }
            }
        }
    }
}

/** [label] over a bar filled to [share], with [text] (the share as a percent unless given) right-aligned beside the label. */
@Composable
fun FillBarRow(label: String, share: Float, text: String? = null, glyph: Glyph? = null, colour: Color? = null) {
    Column(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}, verticalArrangement = Arrangement.spacedBy(3.dp)) {
        InfoRow(label, text ?: stringResource(Res.string.percent, (share.coerceIn(0f, 1f) * 100).roundToInt()), glyph)
        FillBar(share, Modifier.fillMaxWidth(), colour)
    }
}

/** [lead] (a badge, say), [label], a bar filled to [share] and [text] at the end, all on one line; bars line up from row to row. */
@Composable
fun MeterRow(label: String, share: Float, text: String, lead: (@Composable () -> Unit)? = null, colour: Color? = null) {
    val c = LocalColors.current
    Row(
        Modifier.fillMaxWidth().heightIn(min = 28.dp).semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(KitSpace.Gap),
    ) {
        lead?.invoke()
        Text(label, color = c.text, style = KitType.Body, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        FillBar(share, Modifier.width(KitSpace.MeterWidth), colour)
        Text(text, color = c.textDim, style = KitType.Dim, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.width(KitSpace.MeterText))
    }
}

/**
 * Something to pay for or do: [glyph], [label], and [value] (a price, or how it stands) right-aligned, or [end] in its
 * place. A tap does [onClick]; the row is dimmed when [dim], as when it can't be done now.
 */
@Composable
fun ActionRow(
    glyph: Glyph, label: String, value: String? = null, onClick: (() -> Unit)? = null, dim: Boolean = onClick == null,
    valueColour: Color? = null, end: (@Composable () -> Unit)? = null,
) {
    val c = LocalColors.current
    val shape = RoundedCornerShape(KitSpace.Corner)
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = tapHeight)
            .clip(shape)
            .background(c.button)
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier.semantics(mergeDescendants = true) {})
            .padding(horizontal = KitSpace.RowAcross, vertical = KitSpace.RowDown),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(KitSpace.Inline),
    ) {
        GlyphIcon(glyph, if (dim) c.textDim else c.accent, Modifier.size(22.dp))
        Text(label, color = if (dim) c.textDim else c.text, style = KitType.Body, modifier = Modifier.weight(1f))
        if (end != null) end()
        else if (value != null) Text(value, color = valueColour ?: if (dim) c.textDim else c.text, style = KitType.Value, textAlign = TextAlign.End, maxLines = 2)
    }
}

/** [items] in [columns] equal columns, row by row, each drawn by [cell]; blank shares fill out the last row. */
@Composable
fun <T> Grid(items: List<T>, columns: Int = 2, cell: @Composable (T) -> Unit) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(KitSpace.Gap)) {
        for (row in items.chunked(columns)) {
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(KitSpace.Gap)) {
                for (item in row) Box(Modifier.weight(1f).fillMaxHeight()) { cell(item) }
                repeat(columns - row.size) { Box(Modifier.weight(1f)) }
            }
        }
    }
}

/**
 * A place's [name] on a tile, a dim [line] under it if given, and how much of each cargo goes there, a swatch by each
 * amount; [amounts] are cargo to amount; [warning] under it all in amber. For a [Grid] of where things are going.
 */
@Composable
@OptIn(ExperimentalLayoutApi::class)
fun PlaceCell(name: String, amounts: List<Pair<Int, Int>>, line: String? = null, warning: String? = null) {
    val c = LocalColors.current
    val cargoNames = cargoNames()
    val spoken = amounts.joinToString(", ") { (cargo, n) -> "${cargoNames.getOrElse(cargo) { "" }} ${Numbers.grouped(n.toLong())}" }
    Column(
        Modifier.fillMaxSize().clip(RoundedCornerShape(KitSpace.InnerCorner)).background(c.button)
            .padding(horizontal = KitSpace.RowAcross, vertical = KitSpace.RowDown)
            .semantics(mergeDescendants = true) { contentDescription = listOfNotNull(name, line, spoken, warning).joinToString(", ") },
        verticalArrangement = Arrangement.spacedBy(KitSpace.Tight),
    ) {
        Text(name, color = c.text, style = KitType.Body, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (line != null) Text(line, color = c.textDim, style = KitType.Dim, maxLines = 1, overflow = TextOverflow.Ellipsis)
        FlowRow(verticalArrangement = Arrangement.spacedBy(KitSpace.Tight), horizontalArrangement = Arrangement.spacedBy(KitSpace.Gap)) {
            for ((cargo, n) in amounts) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(KitSpace.Tight)) {
                CargoSwatch(cargo)
                Text(Numbers.grouped(n.toLong()), color = c.text, style = KitType.Value, maxLines = 1)
            }
        }
        if (warning != null) Text(warning, color = c.warn, style = KitType.Dim, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

/**
 * A row for a list with a picture: [picture] in a box or [icon] as it is, [title] with [titleEnd] (a price, say) at its end, a dim [line]
 * with [lineEnd], a [stats] line, [end] at the far right, and [below] under it all. Lit when [selected]; tapping does
 * [onClick], as a choice of one when [role] is a radio button.
 */
@Composable
fun PictureRow(
    title: String,
    modifier: Modifier = Modifier,
    picture: (@Composable (Modifier) -> Unit)? = null,
    icon: (@Composable () -> Unit)? = null,
    titleEnd: String? = null,
    line: String? = null,
    lineEnd: String? = null,
    stats: String? = null,
    selected: Boolean = false,
    onClick: (() -> Unit)? = null,
    role: Role = Role.Button,
    end: (@Composable () -> Unit)? = null,
    below: (@Composable () -> Unit)? = null,
) {
    val c = LocalColors.current
    val shape = RoundedCornerShape(KitSpace.Corner)
    val tap = when {
        onClick == null -> Modifier
        role == Role.RadioButton -> Modifier.selectable(selected = selected, role = role, onClick = onClick)
        else -> Modifier.clickable(role = role, onClick = onClick)
    }
    Column(
        modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (selected) c.lit.copy(alpha = LIT_TINT).compositeOver(c.button) else c.button)
            .border(2.dp, if (selected) c.lit else c.button, shape)
            .then(tap)
            .padding(horizontal = KitSpace.RowAcross, vertical = KitSpace.RowDown),
        verticalArrangement = Arrangement.spacedBy(KitSpace.Gap),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(KitSpace.Inline)) {
            if (picture != null) PictureBox { picture(Modifier.fillMaxSize()) }
            icon?.invoke()
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(title, color = c.text, style = KitType.RowTitle, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    if (titleEnd != null) Text(titleEnd, color = c.text, style = KitType.Value, maxLines = 1, modifier = Modifier.padding(start = 8.dp))
                }
                if (line != null || lineEnd != null) LineWithEnd(
                    { Text(line ?: "", color = c.textDim, style = KitType.Dim, maxLines = 3, overflow = TextOverflow.Ellipsis) },
                    lineEnd?.let { { Text(it, color = c.textDim, style = KitType.Dim, maxLines = 2) } },
                )
                if (!stats.isNullOrEmpty()) Text(stats, color = c.text, style = KitType.Dim, maxLines = 2)
            }
            end?.let { CompositionLocalProvider(LocalOnRow provides true, it) }
        }
        below?.let { CompositionLocalProvider(LocalOnRow provides true, it) }
    }
}

/**
 * [line] with [end] at its right when both fit whole on one line, else [end] under it, so neither is squeezed into
 * broken words.
 */
@Composable
private fun LineWithEnd(line: @Composable () -> Unit, end: (@Composable () -> Unit)?) {
    val gap = 8.dp
    Layout(contents = listOf(line, end ?: {})) { (lines, ends), cs ->
        val width = cs.maxWidth
        val g = gap.roundToPx()
        val endWidth = ends.maxOfOrNull { it.maxIntrinsicWidth(Constraints.Infinity) } ?: 0
        val lineWidth = lines.maxOfOrNull { it.maxIntrinsicWidth(Constraints.Infinity) } ?: 0
        val loose = Constraints(maxWidth = width)
        val beside = endWidth == 0 || lineWidth + g + endWidth <= width
        if (beside) {
            val e = ends.map { it.measure(loose) }
            val eW = e.maxOfOrNull { it.width } ?: 0
            val l = lines.map { it.measure(Constraints(maxWidth = (width - eW - (if (eW > 0) g else 0)).coerceAtLeast(0))) }
            val h = maxOf(l.maxOfOrNull { it.height } ?: 0, e.maxOfOrNull { it.height } ?: 0)
            layout(width, h) {
                l.forEach { it.place(0, (h - it.height) / 2) }
                e.forEach { it.place(width - it.width, (h - it.height) / 2) }
            }
        } else {
            val l = lines.map { it.measure(loose) }
            val e = ends.map { it.measure(loose) }
            val lh = l.maxOfOrNull { it.height } ?: 0
            layout(width, lh + (e.maxOfOrNull { it.height } ?: 0)) {
                l.forEach { it.place(0, 0) }
                e.forEach { it.place(0, lh) }
            }
        }
    }
}

/** How strongly a tile that's lit is tinted, under its edge. */
internal const val LIT_TINT = 0.3f

/** True inside a row on the button colour, so an [ActionButton] there draws lighter and still reads as a button. */
val LocalOnRow = staticCompositionLocalOf { false }

/** [picture] in a box at the left of a group of rows, [content], on one background. */
@Composable
fun PictureGroup(picture: @Composable (Modifier) -> Unit, content: @Composable () -> Unit) {
    val c = LocalColors.current
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(KitSpace.Corner)).background(c.button)
            .padding(horizontal = KitSpace.RowAcross, vertical = KitSpace.RowDown),
        horizontalArrangement = Arrangement.spacedBy(KitSpace.Inline),
    ) {
        PictureBox { picture(Modifier.fillMaxSize()) }
        Column(Modifier.weight(1f)) { content() }
    }
}

/**
 * [title], and each of [amounts] (cargo to amount) by its swatch in a column [columns] wide, so amounts line up from
 * row to row; a tap does [onClick].
 */
@Composable
fun AmountsRow(title: String, amounts: List<Pair<Int, Int>>, onClick: (() -> Unit)? = null, columns: Int = amounts.size) {
    val c = LocalColors.current
    val names = cargoNames()
    Row(
        Modifier.fillMaxWidth().heightIn(min = if (onClick != null) tapHeight else 32.dp).clip(RoundedCornerShape(KitSpace.InnerCorner))
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .semantics(mergeDescendants = true) {
                contentDescription = listOf(title).plus(amounts.map { (cargo, n) -> "${names.getOrElse(cargo) { "" }} ${Numbers.grouped(n.toLong())}" }).joinToString(", ")
            }
            .padding(horizontal = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(KitSpace.Gap),
    ) {
        Text(title, color = c.text, style = KitType.Body, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        for ((cargo, n) in amounts) Row(Modifier.width(KitSpace.AmountWidth), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(KitSpace.Tight)) {
            CargoSwatch(cargo)
            Text(Numbers.grouped(n.toLong()), color = c.text, style = KitType.Value, maxLines = 1, textAlign = TextAlign.End, modifier = Modifier.weight(1f))
        }
        repeat(columns - amounts.size) { Box(Modifier.width(KitSpace.AmountWidth)) }
    }
}

/** The box a picture sits in, on the page's colour. */
@Composable
fun PictureBox(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val c = LocalColors.current
    Box(
        modifier.size(KitSpace.PictureWidth, KitSpace.PictureHeight).clip(RoundedCornerShape(KitSpace.InnerCorner)).background(c.page).padding(2.dp),
        contentAlignment = Alignment.Center,
    ) { content() }
}

/**
 * One of [options] across the width, each a glyph with its short [label] under it, the [selected] one lit, in even
 * rows of up to [perRow]. With [labels] off only the glyphs show, the label read out instead.
 */
@Composable
fun <T> OptionGroup(options: List<T>, selected: T, glyph: (T) -> Glyph, label: (T) -> String, labels: Boolean = true, perRow: Int = options.size, onSelect: (T) -> Unit) {
    val c = LocalColors.current
    if (options.isEmpty()) return
    val rows = (options.size + perRow - 1) / perRow
    val across = (options.size + rows - 1) / rows
    Column(Modifier.fillMaxWidth().selectableGroup(), verticalArrangement = Arrangement.spacedBy(KitSpace.Gap)) {
    for (row in options.chunked(across)) Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(KitSpace.Gap)) {
        for (o in row) {
            val on = o == selected
            val tint = if (on) c.onLit else c.text
            Column(
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .heightIn(min = tapHeight)
                    .clip(RoundedCornerShape(KitSpace.InnerCorner))
                    .background(if (on) c.lit else c.button)
                    .then(if (labels) Modifier else Modifier.tooltip(label(o)).semantics { contentDescription = label(o) })
                    .selectable(selected = on, role = Role.RadioButton) { onSelect(o) }
                    .padding(horizontal = 4.dp, vertical = 5.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
            ) {
                GlyphIcon(glyph(o), tint, Modifier.size(if (labels) 20.dp else 24.dp))
                if (labels) Text(label(o), color = tint, style = KitType.Small, textAlign = TextAlign.Center, maxLines = 2)
            }
        }
        repeat(across - row.size) { Box(Modifier.weight(1f)) }
    }
    }
}

/**
 * A sentence with a glyph, or [lead] such as a company's insignia, before it as its bullet, in [style]. With
 * [onClick] the whole row is tapped and a chevron at its end shows it goes somewhere; without, it's only read.
 */
@Composable
fun BulletRow(text: String, glyph: Glyph? = null, lead: (@Composable () -> Unit)? = null, onClick: (() -> Unit)? = null, style: TextStyle = KitType.Body) {
    val c = LocalColors.current
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = if (onClick != null) tapHeight else 30.dp)
            .clip(RoundedCornerShape(KitSpace.InnerCorner))
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier.semantics(mergeDescendants = true) {})
            .padding(horizontal = 2.dp, vertical = KitSpace.Tight),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(KitSpace.Gap + 2.dp),
    ) {
        Box(Modifier.size(22.dp), contentAlignment = Alignment.Center) {
            if (lead != null) lead() else if (glyph != null) GlyphIcon(glyph, c.accent, Modifier.size(KitSpace.Glyph + 2.dp))
        }
        Text(text, color = c.text, style = style, modifier = Modifier.weight(1f))
        if (onClick != null) GlyphIcon(Glyph.Chevron, c.textDim, Modifier.size(14.dp))
    }
}

/**
 * A choice with a picture: [picture] over its [label] on a small tile, lit when [on]. For a scrolling row of kinds in
 * the tool tray, such as industries to place.
 */
@Composable
fun PictureChip(label: String, on: Boolean, picture: @Composable (Modifier) -> Unit, onClick: () -> Unit) {
    val c = LocalColors.current
    val shape = RoundedCornerShape(KitSpace.InnerCorner)
    Column(
        Modifier
            .width(KitSpace.ChipWidth)
            .clip(shape)
            .background(if (on) c.lit.copy(alpha = LIT_TINT).compositeOver(c.button) else c.button)
            .border(2.dp, if (on) c.lit else c.button, shape)
            .selectable(selected = on, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(KitSpace.Tight),
    ) {
        Box(Modifier.size(KitSpace.ChipWidth - 8.dp, 34.dp).clip(RoundedCornerShape(6.dp)).background(c.page), contentAlignment = Alignment.Center) {
            picture(Modifier.fillMaxSize().padding(2.dp))
        }
        Text(label, color = c.text, style = KitType.Small, textAlign = TextAlign.Center, maxLines = 2, minLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

/** A button for [ButtonTiles]: [glyph] over [label], edged when [lit] (on), filled with the accent when [strong] (the main action). */
class TileButton(val glyph: Glyph, val label: String, val lit: Boolean = false, val strong: Boolean = false, val enabled: Boolean = true, val onClick: () -> Unit)

/** [buttons] as tiles of one size, in as few even rows of up to [perRow] as they need. */
@Composable
fun ButtonTiles(buttons: List<TileButton>, perRow: Int = 4) {
    val c = LocalColors.current
    if (buttons.isEmpty()) return
    val rows = (buttons.size + perRow - 1) / perRow
    val across = (buttons.size + rows - 1) / rows
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(KitSpace.Gap)) {
        for (row in buttons.chunked(across)) {
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(KitSpace.Gap)) {
                for (b in row) {
                    val tint = if (b.strong) c.onAccent else c.text
                    val shape = RoundedCornerShape(KitSpace.InnerCorner)
                    Column(
                        Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .heightIn(min = tapHeight)
                            .alpha(if (b.enabled) 1f else 0.4f)
                            .clip(shape)
                            .background(if (b.strong) c.accent else if (b.lit) c.lit.copy(alpha = LIT_TINT).compositeOver(c.button) else c.button)
                            .border(2.dp, if (b.lit && !b.strong) c.lit else Color.Transparent, shape)
                            .semantics { selected = b.lit }
                            .clickable(enabled = b.enabled, role = Role.Button, onClick = b.onClick)
                            .padding(horizontal = 4.dp, vertical = if (dense) 3.dp else 6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterVertically),
                    ) {
                        GlyphIcon(b.glyph, tint, Modifier.size(18.dp))
                        Text(b.label, color = tint, style = KitType.Small, textAlign = TextAlign.Center, maxLines = 2)
                    }
                }
                repeat(across - row.size) { Box(Modifier.weight(1f)) }
            }
        }
    }
}

/** [label] with a small switch at its end showing [on]; a tap anywhere on the row does [onChange]. */
@Composable
fun SwitchRow(label: String, on: Boolean, modifier: Modifier = Modifier, onChange: (Boolean) -> Unit) {
    val c = LocalColors.current
    Row(
        modifier.fillMaxWidth().heightIn(min = tapHeight).clip(RoundedCornerShape(KitSpace.InnerCorner))
            .toggleable(value = on, role = Role.Switch, onValueChange = onChange),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(KitSpace.Gap),
    ) {
        Text(label, color = c.text, style = KitType.Body, modifier = Modifier.weight(1f))
        Box(
            Modifier.size(36.dp, 20.dp).clip(RoundedCornerShape(10.dp)).background(if (on) c.lit else c.button).padding(2.dp),
            contentAlignment = if (on) Alignment.CenterEnd else Alignment.CenterStart,
        ) {
            Box(Modifier.size(16.dp).clip(RoundedCornerShape(8.dp)).background(if (on) Color.White else c.textDim))
        }
    }
}

/** One of [options] as segments of one size, in as few even rows of up to [perRow] as they need, the [selected] one lit. */
@Composable
fun <T> SegmentedChoice(options: List<T>, selected: T, label: (T) -> String, perRow: Int = 4, onSelect: (T) -> Unit) {
    val c = LocalColors.current
    if (options.isEmpty()) return
    val rows = (options.size + perRow - 1) / perRow
    val across = (options.size + rows - 1) / rows
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(KitSpace.InnerCorner)).background(c.page).padding(2.dp).selectableGroup(),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        for (row in options.chunked(across)) {
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                for (o in row) {
                    val on = o == selected
                    Box(
                        Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(6.dp))
                            .background(if (on) c.lit else c.page)
                            .selectable(selected = on, role = Role.RadioButton) { onSelect(o) }
                            .heightIn(min = tapHeight)
                            .padding(horizontal = 4.dp, vertical = 6.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(label(o), color = if (on) c.onLit else c.text, fontSize = 13.sp, maxLines = 2, textAlign = TextAlign.Center)
                    }
                }
                // Blanks keep a short last row's segments the size of the rest.
                repeat(across - row.size) { Box(Modifier.weight(1f)) }
            }
        }
    }
}

/** The game's sheets, for drawing pictures in windows; null outside a game. */
val LocalSheets = staticCompositionLocalOf<Sheets?> { null }

/** The drawing of each vehicle shown in a picture: facing down and to the left, three quarters on. */
private const val PICTURE_CELL = 2

/** The smallest sheet level, a halving each, still at least as big as a sprite [w0] by [h0] at level 0 is drawn. */
private fun DrawScope.levelFor(w0: Int, h0: Int, least: Int = 0): Pair<Int, Float> {
    val scale = min(size.width / w0, size.height / h0)
    var level = least
    while (level + 1 < Atlas.LEVELS && scale * (1 shl (level + 1)) <= 1f) level++
    return level to scale
}

/**
 * Static sprite [sprite], [w0] by [h0] at level 0, drawn from [image] at [level] scaled by [scale] and centred. The
 * sheet holds it trimmed, moved in from its box as [StaticCells.levelRects] says.
 */
private fun DrawScope.drawSprite(image: ImageBitmap, sprite: Int, w0: Int, h0: Int, level: Int, scale: Float) {
    val shrink = 1 shl level
    val lr = (sprite * Atlas.LEVELS + level) * 6
    val sw = StaticCells.levelRects[lr + 2]
    val sh = StaticCells.levelRects[lr + 3]
    if (sw == 0 || sh == 0) return
    val dw = (w0 * scale).toInt()
    val dh = (h0 * scale).toInt()
    val f = shrink * scale
    val left = ((size.width - dw) / 2).toInt() + StaticCells.levelRects[lr + 4] * f
    val top = ((size.height - dh) / 2).toInt() + StaticCells.levelRects[lr + 5] * f
    drawImage(
        image, IntOffset(StaticCells.levelRects[lr], StaticCells.levelRects[lr + 1]), IntSize(sw, sh),
        IntOffset(left.toInt(), top.toInt()), IntSize((sw * f).toInt(), (sh * f).toInt()),
        filterQuality = FilterQuality.Medium,
    )
}

/** [e]'s drawing from the map's sheets, scaled to fit the box and centred, or [turned] round; blank until its sheet is unpacked. */
@Composable
fun VehiclePicture(e: Engine, modifier: Modifier, turned: Boolean = false) =
    SheetPicture(e.sprite, if (turned) (PICTURE_CELL + 4) % 8 else PICTURE_CELL, modifier)

/** Cell [cell] of the roster's sprite [sprite] from the map's sheets, scaled to fit the box and centred; blank until its sheet is unpacked. */
@Composable
fun SheetPicture(sprite: Int, cell: Int, modifier: Modifier) {
    val sheets = LocalSheets.current
    // The sheet last drawn, kept so the picture doesn't blink if Sheets lets it go while this stays on screen.
    val held = remember(sprite) { arrayOfNulls<ImageBitmap>(6) }
    Canvas(modifier) {
        sheets ?: return@Canvas
        // Read here so the picture draws again once the sheet below is unpacked.
        sheets.revision.intValue
        val rects = sheets.vehicleRects(sprite) ?: return@Canvas
        val r = cell * 6
        val w0 = rects[r + 2]
        val h0 = rects[r + 3]
        if (w0 == 0 || h0 == 0) return@Canvas
        val (level, scale) = levelFor(w0, h0, Zoom.SHARPEST)
        val image = sheets.vehicle(sprite, level)?.also { held[level] = it } ?: held[level] ?: return@Canvas
        val at = sheets.vehicleRects(sprite, level) ?: return@Canvas
        // The level's own rect, placed where it sits in level 0's, which is centred.
        val f = 1 shl level
        val sw = at[r + 2]
        val sh = at[r + 3]
        if (sw == 0 || sh == 0) return@Canvas
        val left = (size.width - (w0 * scale).toInt()) / 2 + (at[r + 4] * f - rects[r + 4]) * scale
        val top = (size.height - (h0 * scale).toInt()) / 2 + (at[r + 5] * f - rects[r + 5]) * scale
        drawImage(
            image, IntOffset(at[r], at[r + 1]), IntSize(sw, sh),
            IntOffset(left.toInt(), top.toInt()), IntSize((sw * f * scale).toInt(), (sh * f * scale).toInt()),
            filterQuality = FilterQuality.Medium,
        )
    }
}

/** Static sprite [sprite] (a place in [StaticCells.rects]), scaled to fit the box and centred; blank until its sheet is unpacked. */
@Composable
fun StaticPicture(sprite: Int, modifier: Modifier) {
    val sheets = LocalSheets.current
    Canvas(modifier) {
        sheets ?: return@Canvas
        sheets.revision.intValue
        if (sprite < 0 || sprite * 6 + 3 >= StaticCells.rects.size) return@Canvas
        val r = sprite * 6
        val w0 = StaticCells.rects[r + 2]
        val h0 = StaticCells.rects[r + 3]
        if (w0 == 0 || h0 == 0) return@Canvas
        // Level 2 at the sharpest, as Sheets keeps it for pictures.
        val (level, scale) = levelFor(w0, h0, least = 2)
        val image = sheets.staticImage(level) ?: return@Canvas
        drawSprite(image, sprite, w0, h0, level, scale)
    }
}

/** The view edge pictures of buildings face, from [Atlas.PART] and [Atlas.HOUSE]'s four. */
private const val PICTURE_FACING = 3

/** An industry of [kind], as the biggest drawn piece of its layout; blank if none of its pieces are drawn. */
@Composable
fun IndustryPicture(kind: IndustryKind, modifier: Modifier) {
    val sheets = LocalSheets.current
    // A pack's own piece, the biggest, if the industry has any.
    val own = kind.parts.values.maxByOrNull { s -> sheets?.vehicleRects(s)?.let { it[PICTURE_FACING * 6 + 2] * it[PICTURE_FACING * 6 + 3] } ?: 0 }
    if (own != null) {
        SheetPicture(own, PICTURE_FACING, modifier)
        return
    }
    BasePartsPicture(kind.layout.flatten(), modifier)
}

/** The biggest of the base pack's layout [parts] that it has a drawing of; blank if none. */
@Composable
fun BasePartsPicture(parts: List<String>, modifier: Modifier) {
    val sprite = remember(parts) {
        parts.distinct()
            .map { Atlas.PART_KEYS.indexOf(it.removePrefix("base:")) }
            .filter { it >= 0 }
            .map { Atlas.PART[it * 4 + PICTURE_FACING] }
            .maxByOrNull { StaticCells.rects[it * 6 + 2] * StaticCells.rects[it * 6 + 3] } ?: -1
    }
    StaticPicture(sprite, modifier)
}

/** A town building from a pack, by its drawing. */
@Composable
fun HousePicture(house: House, modifier: Modifier) {
    if (house.sprite >= 0) SheetPicture(house.sprite, PICTURE_FACING, modifier) else HousePicture(house.key, modifier)
}

/** A town building, by its key in the base pack's houses.json; blank for one the game has no drawing of. */
@Composable
fun HousePicture(key: String, modifier: Modifier) {
    val at = Atlas.HOUSE_KEYS.indexOf(key.removePrefix("base:"))
    StaticPicture(if (at < 0) -1 else Atlas.HOUSE[at * 4 + PICTURE_FACING], modifier)
}

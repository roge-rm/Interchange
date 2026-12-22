package com.rm.interchange.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rm.interchange.res.*
import org.jetbrains.compose.resources.stringResource

/** Map controls use the same selected tiles as the top bar, with names on a long press or under the mouse. */
@Composable
internal fun MapTile(glyph: Glyph, label: String, selected: Boolean, side: Dp, enabled: Boolean = true, onClick: () -> Unit) {
    val c = LocalColors.current
    Box(Modifier.size(side).tooltip(label, longPress = true).clip(RoundedCornerShape(9.dp)).background(if (selected) c.lit else c.button)
        .semantics { contentDescription = label; this.selected = selected }
        .clickable(enabled = enabled, role = Role.Button, onClick = onClick), contentAlignment = Alignment.Center) {
        GlyphIcon(glyph, if (selected) c.onLit else if (enabled) c.text else c.textDim.copy(alpha = 0.4f), Modifier.size(20.dp))
    }
}

/** A [MapTile] with its name on it: next to the drawing in a side column, [under] it in a row. */
@Composable
internal fun MapToggle(glyph: Glyph, label: String, on: Boolean, under: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val c = LocalColors.current
    val ink = if (on) c.onLit else c.text
    val base = modifier.tooltip(label, longPress = true).clip(RoundedCornerShape(9.dp)).background(if (on) c.lit else c.button)
        .semantics(mergeDescendants = true) { selected = on }.clickable(role = Role.Button, onClick = onClick)
    if (under) Column(base.padding(horizontal = 2.dp, vertical = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        GlyphIcon(glyph, ink, Modifier.size(18.dp))
        WordFitText(label, TextStyle(fontSize = 10.sp, lineHeight = 11.sp), ink, textAlign = TextAlign.Center, maxLines = 2)
    } else Row(base.heightIn(min = 32.dp).padding(horizontal = 7.dp, vertical = 3.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        GlyphIcon(glyph, ink, Modifier.size(18.dp))
        WordFitText(label, TextStyle(fontSize = 13.sp, lineHeight = 14.sp), ink, textAlign = TextAlign.Start, maxLines = 2)
    }
}

/** A compact filter with its choices in a menu instead of a full-width slider. */
@Composable
internal fun MapChoice(label: String, description: String, glyph: Glyph, modifier: Modifier,
    ids: List<Int>, name: @Composable (Int) -> String, selected: Int, colour: ((Int) -> Color?)? = null, onSelect: (Int) -> Unit) {
    val c = LocalColors.current
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        Row(Modifier.fillMaxWidth().heightIn(min = tapHeight).clip(RoundedCornerShape(10.dp)).background(c.button)
            .semantics { contentDescription = description }.clickable { open = true }.padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            GlyphIcon(glyph, colour?.invoke(selected) ?: c.accent, Modifier.size(17.dp))
            Text(label, color = c.text, style = KitType.Dim, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            GlyphIcon(Glyph.Down, c.textDim, Modifier.size(12.dp))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }, containerColor = c.chrome) {
            for (id in ids) DropdownMenuItem(text = { Text(name(id), color = c.text, style = KitType.Dim) },
                onClick = { onSelect(id); open = false },
                leadingIcon = { colour?.invoke(id)?.let { tint -> Box(Modifier.size(12.dp).clip(RoundedCornerShape(3.dp)).background(tint)) } },
                trailingIcon = { if (selected == id) GlyphIcon(Glyph.Tick, c.text, Modifier.size(16.dp)) })
        }
    }
}

@Composable
internal fun MapControlsHelp(onClose: () -> Unit) {
    val c = LocalColors.current
    Window(stringResource(Res.string.map_controls), onClose, Glyph.Map) {
        Text(stringResource(Res.string.map_controls_hint), color = c.textDim, style = KitType.Dim)
        Text(stringResource(Res.string.map_help), color = c.text, style = KitType.Dim)
        val labels = listOf(Res.string.map_rail, Res.string.map_roads, Res.string.map_stations, Res.string.industries,
            Res.string.map_town_names, Res.string.map_company_colours, Res.string.map_trains, Res.string.map_road_vehicles,
            Res.string.map_ships, Res.string.map_aircraft, Res.string.map_cargo_flow, Res.string.map_coverage, Res.string.map_links)
        val glyphs = listOf(Glyph.Rail, Glyph.Road, Glyph.Station, Glyph.Factory, Glyph.Home, Glyph.Flag,
            Glyph.Train, Glyph.Bus, Glyph.Ship, Glyph.Air, Glyph.Graph, Glyph.People, Glyph.Links)
        Grid(labels.indices.toList()) { i ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GlyphIcon(glyphs[i], c.accent, Modifier.size(20.dp))
                Text(stringResource(labels[i]), color = c.text, style = KitType.Dim)
            }
        }
        Text(stringResource(Res.string.map_coverage_help), color = c.textDim, style = KitType.Dim)
        Text(stringResource(Res.string.map_on_board), color = c.textDim, style = KitType.Dim)
    }
}

/** Compact banks beside a square map, or rows above and below it. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun MapTileGroup(sidebar: Boolean, content: @Composable () -> Unit) {
    FlowRow(Modifier.fillMaxWidth(), maxItemsInEachRow = if (sidebar) 2 else 7,
        horizontalArrangement = if (sidebar) Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally) else Arrangement.SpaceBetween,
        verticalArrangement = Arrangement.spacedBy(10.dp)) { content() }
}

package com.rm.interchange.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.rm.interchange.res.*
import com.rm.interchange.sim.Command
import com.rm.interchange.sim.WorldView
import com.rm.interchange.sim.capGroupName
import com.rm.interchange.sim.cleanGroupName
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun VehicleGroupControls(view: WorldView, kind: Int, vehicle: Int, group: Int, send: (Command) -> Unit, join: (Int) -> Unit) {
    val me = LocalCompany.current
    val groups = view.groups.getOrNull(me)?.getOrNull(kind).orEmpty().sortedBy { it.id }
    if (dense) return GroupChoice(groups.map { it.id to it.name }, group, join) { send(Command.CreateGroup(me, kind, vehicle, it)) }
    FillChips(listOf(-1) + groups.map { it.id }, group, { id ->
        if (id == -1) stringResource(Res.string.no_group) else groups.first { it.id == id }.name
    }, join)
    var text by remember(me, kind, vehicle) { mutableStateOf("") }
    val clean = cleanGroupName(text)
    val ok = clean.isNotEmpty() && groups.none { it.name.equals(clean, ignoreCase = true) }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(Modifier.weight(1f)) {
            Field(text, stringResource(Res.string.vehicle_group), { text = capGroupName(it) })
        }
        ActionButton(stringResource(Res.string.new_group), enabled = ok, strong = true) {
            send(Command.CreateGroup(me, kind, vehicle, clean))
            text = ""
        }
    }
}

/** The vehicle's group on one line: a small button with the [groups] to pick from and one to make, by its name. */
@Composable
private fun GroupChoice(groups: List<Pair<Int, String>>, group: Int, join: (Int) -> Unit, create: (String) -> Unit) {
    val c = LocalColors.current
    var open by remember { mutableStateOf(false) }
    var naming by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(KitSpace.Gap)) {
        Text(stringResource(Res.string.vehicle_group), color = c.textDim, style = KitType.Body, modifier = Modifier.weight(1f))
        Box {
            Row(
                Modifier.heightIn(min = 26.dp).clip(RoundedCornerShape(6.dp)).background(c.button).clickable(role = Role.Button) { open = true }.padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(groups.firstOrNull { it.first == group }?.second ?: stringResource(Res.string.no_group), color = c.text, style = KitType.Cell, maxLines = 1)
                GlyphIcon(Glyph.Down, c.textDim, Modifier.size(10.dp))
            }
            DropdownMenu(expanded = open, onDismissRequest = { open = false }, containerColor = c.chrome.copy(alpha = 1f)) {
                @Composable
                fun item(text: String, on: Boolean, pick: () -> Unit) = DropdownMenuItem(
                    text = { Text(text, color = c.text, style = KitType.Cell) }, onClick = { open = false; pick() }, modifier = Modifier.heightIn(max = 36.dp),
                    trailingIcon = { if (on) GlyphIcon(Glyph.Tick, c.text, Modifier.size(14.dp)) },
                )
                item(stringResource(Res.string.no_group), groups.none { it.first == group }) { join(-1) }
                for ((id, name) in groups) item(name, id == group) { join(id) }
                item(stringResource(Res.string.new_group_named), false) { naming = true }
            }
        }
    }
    if (!naming) return
    var text by remember { mutableStateOf("") }
    val clean = cleanGroupName(text)
    val ok = clean.isNotEmpty() && groups.none { it.second.equals(clean, ignoreCase = true) }
    val done = { if (ok) { create(clean); naming = false } }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(Modifier.weight(1f)) { Field(text, stringResource(Res.string.new_group), { text = capGroupName(it) }, onDone = done) }
        ActionButton(stringResource(Res.string.new_group), enabled = ok, strong = true, onClick = done)
        SquareButton(Glyph.Remove, stringResource(Res.string.cancel), 28.dp) { naming = false }
    }
}

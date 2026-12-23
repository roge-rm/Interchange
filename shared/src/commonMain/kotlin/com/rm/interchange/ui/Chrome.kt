package com.rm.interchange.ui

import com.rm.interchange.res.*
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.compose.resources.stringArrayResource
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.ceil
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.Layout
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue

private val BarShape = RoundedCornerShape(12.dp)
private val ButtonShape = RoundedCornerShape(8.dp)

/** A bar or panel floating over the map; the desktop's windows and cards are solid, as they can lie over each other. */
@Composable
fun ChromeBox(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val c = LocalColors.current
    Box(modifier.clip(BarShape).background(if (LocalFrame.current != null) c.chrome.copy(alpha = 1f) else c.chrome).border(1.dp, c.chromeEdge, BarShape)) { content() }
}

/** A square button with a glyph, lit while [selected]. Taps just outside it still count, up to the view's minimum touch target. */
@Composable
fun SquareButton(
    glyph: Glyph, description: String, side: Dp, selected: Boolean = false, enabled: Boolean = true,
    /** The key actions that do the same, for the tooltip. */
    keys: Array<KeyAction> = emptyArray(), onClick: () -> Unit,
) {
    val c = LocalColors.current
    Box(
        Modifier
            .size(side)
            .tooltip(description, *keys)
            .clip(ButtonShape)
            .background(if (selected) c.lit else c.button)
            .semantics { contentDescription = description; this.selected = selected }
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        GlyphIcon(glyph, if (selected) c.onLit else if (enabled) c.text else c.textDim.copy(alpha = 0.4f), Modifier.size(side * 0.55f))
    }
}

@Composable
fun StatusStrip(
    onMenu: () -> Unit,
    clock: GameClock,
    /** Runs until something happens, or stops doing so. */
    onUntil: () -> Unit,
    overlaysOn: Boolean,
    onOverlays: () -> Unit,
    date: String,
    money: String,
    moneyLow: Boolean,
    onTurnLeft: () -> Unit,
    onTurnRight: () -> Unit,
    onMap: () -> Unit,
    onMoney: () -> Unit,
    weather: String,
    onWeather: () -> Unit,
    compact: Boolean,
    twoLines: Boolean,
    modifier: Modifier = Modifier,
    cameras: List<ClosedFloatingPointRange<Float>> = emptyList(),
    /** Off for a player who joined: the server keeps the time. */
    timeControls: Boolean = true,
    /** Off for someone watching, who has no money. */
    showMoney: Boolean = true,
    /** Opens the chat, in multiplayer only; lit when there's something not read. */
    onChat: (() -> Unit)? = null,
    chatUnread: Boolean = false,
    /** How many things need attention, for its button; null for no button, as on a phone. */
    attention: Int? = null,
    onAttention: () -> Unit = {},
) {
    val c = LocalColors.current
    val preferredSide = if (compact) 36.dp else 40.dp
    val gap = if (compact) (if (twoLines) 4.dp else 6.dp) else 8.dp
    val width = with(LocalDensity.current) {
        LocalWindowInfo.current.containerSize.width.toDp() - cameras.sumOf { (it.endInclusive - it.start).toDouble() }.toFloat().toDp()
    } - 32.dp
    val buttons = (if (timeControls) (if (clock.fast) 5 else 4) else 2) + (if (onChat != null) 1 else 0) + (if (attention != null) 1 else 0) + 3
    val side = if (twoLines) minOf(preferredSide, ((width - gap * (buttons - 1)) / buttons).coerceAtLeast(28.dp)) else preferredSide
    val textSize = if (compact) 13.sp else 15.sp
    val time = @Composable {
        SquareButton(Glyph.Menu, stringResource(Res.string.menu), side, keys = arrayOf(KeyAction.Close), onClick = onMenu)
        if (timeControls) {
            SquareButton(if (clock.paused) Glyph.Play else Glyph.Pause, stringResource(if (clock.paused) Res.string.play else Res.string.pause), side, selected = clock.paused, keys = arrayOf(KeyAction.Pause), onClick = clock::togglePause)
            Box(contentAlignment = Alignment.BottomEnd) {
                SquareButton(Glyph.Speed, stringResource(Res.string.speed), side, keys = SPEED_KEYS.copyOf(if (clock.fast) SPEEDS.size else USUAL_SPEEDS).requireNoNulls(), onClick = clock::next)
                Text("${clock.reached}×", color = if (clock.reached < SPEEDS[clock.speed]) c.warn else c.textDim, fontSize = 9.sp, modifier = Modifier.padding(end = 3.dp))
            }
            if (clock.fast) SquareButton(Glyph.RunUntil, stringResource(Res.string.run_until), side, selected = clock.until, keys = arrayOf(KeyAction.RunUntil), onClick = onUntil)
        }
        SquareButton(Glyph.Layers, stringResource(Res.string.overlays), side, selected = overlaysOn, keys = arrayOf(KeyAction.Overlays), onClick = onOverlays)
        onChat?.let { SquareButton(Glyph.Chat, stringResource(Res.string.chat), side, selected = chatUnread, onClick = it) }
        if (attention != null) Box(contentAlignment = Alignment.BottomEnd) {
            SquareButton(Glyph.Alert, stringResource(Res.string.attention), side, keys = arrayOf(KeyAction.Attention), onClick = onAttention)
            if (attention > 0) Text(if (attention > 99) "99+" else "$attention", color = c.warn, fontSize = 9.sp, modifier = Modifier.padding(end = 3.dp))
        }
    }
    val readings = @Composable {
        Text(date, color = c.text, fontSize = textSize, fontWeight = FontWeight.SemiBold, maxLines = 1)
        Text(
            weather, color = c.text, fontSize = textSize, maxLines = 1,
            modifier = Modifier.clip(RoundedCornerShape(6.dp)).clickable(onClickLabel = stringResource(Res.string.weather), role = Role.Button, onClick = onWeather).padding(2.dp),
        )
        if (showMoney) Text(
            money, color = if (moneyLow) c.bad else c.text, fontSize = textSize, maxLines = 1,
            modifier = Modifier.clip(RoundedCornerShape(6.dp)).clickable(onClickLabel = stringResource(Res.string.finances), role = Role.Button, onClick = onMoney).padding(2.dp),
        )
    }
    val turns = @Composable {
        Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
            SquareButton(Glyph.Map, stringResource(Res.string.overview_map), side, keys = arrayOf(KeyAction.Map), onClick = onMap)
            SquareButton(Glyph.ViewLeft, stringResource(Res.string.turn_left), side, keys = arrayOf(KeyAction.TurnLeft), onClick = onTurnLeft)
            SquareButton(Glyph.ViewRight, stringResource(Res.string.turn_right), side, keys = arrayOf(KeyAction.TurnRight), onClick = onTurnRight)
        }
    }
    CapFontScale { ChromeBox(modifier) {
        if (twoLines) {
            // Across the whole width: the buttons on the left and turning on the right, clear of the cameras, then
            // the date and money spread out under them.
            Column(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                ClearOf(cameras, gap, Modifier.fillMaxWidth(), pinLast = true) {
                    time()
                    turns()
                }
                Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) { readings() }
            }
        } else {
            Row(Modifier.padding(horizontal = 6.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(gap * 1.5f), verticalAlignment = Alignment.CenterVertically) {
                time()
                readings()
                turns()
            }
        }
    } }
}

/**
 * A row of [content] spaced by [spacing], each moved along past any of the
 * [cameras] (stretches across the window, in pixels) it would sit over. With
 * [pinLast], the last one goes at the far end, or as near it as the cameras let it.
 */
@Composable
private fun ClearOf(
    cameras: List<ClosedFloatingPointRange<Float>>,
    spacing: Dp,
    modifier: Modifier = Modifier,
    pinLast: Boolean = false,
    content: @Composable () -> Unit,
) {
    var left by remember { mutableFloatStateOf(0f) }
    val sorted = remember(cameras) { cameras.sortedBy { it.start } }
    Layout(content, modifier.onGloballyPositioned { left = it.positionInWindow().x }) { measurables, constraints ->
        val placeables = measurables.map { it.measure(constraints.copy(minWidth = 0, minHeight = 0)) }
        val space = spacing.roundToPx()
        val xs = IntArray(placeables.size)
        var x = 0
        for ((k, pl) in placeables.withIndex()) {
            for (cam in sorted) {
                val from = cam.start - left - space
                val to = cam.endInclusive - left + space
                if (x < to && x + pl.width > from) x = ceil(to).toInt()
            }
            xs[k] = x
            x += pl.width + space
        }
        if (pinLast && placeables.isNotEmpty() && constraints.hasBoundedWidth) {
            val k = placeables.size - 1
            val w = placeables[k].width
            var end = constraints.maxWidth - w
            // Back from the far end past any camera, but never back over the one before.
            for (cam in sorted.reversed()) {
                val from = cam.start - left - space
                val to = cam.endInclusive - left + space
                if (end < to && end + w > from) end = (from - w).toInt()
            }
            if (end > xs[k]) xs[k] = end
            x = maxOf(x, xs[k] + w + space)
        }
        val width = (if (pinLast && constraints.hasBoundedWidth) constraints.maxWidth else x - space).coerceIn(constraints.minWidth, constraints.maxWidth)
        val height = placeables.maxOfOrNull { it.height } ?: 0
        layout(width, height) { placeables.forEachIndexed { k, pl -> pl.place(xs[k], (height - pl.height) / 2) } }
    }
}

private val SPEED_KEYS = arrayOf(KeyAction.Speed1, KeyAction.Speed2, KeyAction.Speed3, KeyAction.Speed4, KeyAction.Speed5, KeyAction.Speed6)

/** The tool buttons, in a row along the bottom or a column down the side, with Remove after the groups. The row shares out the width. */
@Composable
fun ToolBar(
    selected: ToolGroup,
    onSelect: (ToolGroup) -> Unit,
    vertical: Boolean,
    compact: Boolean,
    remove: Boolean,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier,
    editor: Boolean = false,
) {
    val groups = ToolGroup.entries.filter { editor || !it.editorOnly }
    val removeLabel = stringResource(Res.string.tool_remove)
    CapFontScale {
    if (vertical) {
        ChromeBox(modifier) {
            // Scrolls only on a screen too short for the whole rail.
            Column(Modifier.verticalScroll(rememberScrollState()).padding(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                val width = Modifier.width(if (compact) 56.dp else 64.dp)
                for (g in groups) GroupButton(g.glyph, stringResource(g.title), groupKey(g), g == selected && !remove, compact, width) { onSelect(g) }
                GroupButton(Glyph.Remove, removeLabel, KeyAction.Remove, remove, compact, width, onRemove)
            }
        }
    } else {
        ChromeBox(modifier.fillMaxWidth()) {
            Row(Modifier.padding(4.dp).height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                for (g in groups) GroupButton(g.glyph, stringResource(g.title), groupKey(g), g == selected && !remove, compact, Modifier.weight(1f).fillMaxHeight()) { onSelect(g) }
                GroupButton(Glyph.Remove, removeLabel, KeyAction.Remove, remove, compact, Modifier.weight(1f).fillMaxHeight(), onRemove)
            }
        }
    }
    }
}

@Composable
private fun GroupButton(glyph: Glyph, label: String, key: KeyAction, selected: Boolean, compact: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val c = LocalColors.current
    Column(
        modifier
            .tooltip(label, key)
            .clip(ButtonShape)
            .background(if (selected) c.lit else c.button)
            .semantics(mergeDescendants = true) { this.selected = selected }
            .clickable(role = Role.Tab, onClick = onClick)
            .heightIn(min = tapHeight)
            .padding(horizontal = 2.dp, vertical = if (compact) 4.dp else 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        GlyphIcon(glyph, if (selected) c.onLit else c.text, Modifier.size(if (compact) 24.dp else 28.dp))
        WordFitText(label, TextStyle(fontSize = if (compact) 10.sp else 11.sp, lineHeight = if (compact) 11.sp else 12.sp), if (selected) c.onLit else c.textDim, textAlign = TextAlign.Center, maxLines = 2)
    }
}

/** The key that picks a tool group. */
private fun groupKey(group: ToolGroup) = KeyAction.entries.first { it.group == group }

/**
 * The chosen group's tools as tabs, with a line under them naming the tool,
 * what it costs and its toggles ([extras]). Tools still to come are dimmed.
 * Folded, it's only the line, which opens it again. On a [compact] screen the
 * tabs are only their drawings, and [upright], beside the tools, they go two to
 * a row with their names next to them.
 */
@Composable
fun ToolTray(
    tool: Tool,
    onTool: (Tool) -> Unit,
    detail: String?,
    folded: Boolean,
    onFold: (Boolean) -> Unit,
    compact: Boolean,
    modifier: Modifier = Modifier,
    /** Rows of choices for the tool, under its tabs, shown while the tray's open. */
    options: List<@Composable RowScope.() -> Unit> = emptyList(),
    /** In the scenario editor: its own tools are shown and ready. */
    editor: Boolean = false,
    /** [detail] is a warning, shown in the warning colour. */
    warning: Boolean = false,
    upright: Boolean = false,
    extras: @Composable RowScope.() -> Unit = {},
) {
    val c = LocalColors.current
    // Remove keeps this cost line and skips the land tabs.
    val tools = if (tool == Tool.Remove) emptyList() else Tool.of(tool.group, editor)
    CapFontScale { ChromeBox(modifier) {
        Column(Modifier.padding(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (tools.size > 1 && !folded && upright) for (pair in tools.chunked(2)) {
                Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    for (t in pair) UprightTab(t, t == tool, t.ready(editor), Modifier.weight(1f).fillMaxHeight()) { onTool(t) }
                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                }
            } else if (tools.size > 1 && !folded) {
                Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    for (t in tools) {
                        val on = t == tool
                        val toolTitle = stringResource(t.title)
                        Column(
                            Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .tooltip(toolTitle, groupKey(t.group))
                                .alpha(if (t.ready(editor)) 1f else 0.4f)
                                .clip(ButtonShape)
                                .background(if (on) c.lit else c.button)
                                .semantics(mergeDescendants = true) { selected = on }
                                // Named by its label, or by a description when compact shows only the drawing.
                                .then(if (compact) Modifier.semantics { contentDescription = toolTitle } else Modifier)
                                .clickable(enabled = t.ready(editor), role = Role.Tab) { onTool(t) }
                                .padding(vertical = 4.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            GlyphIcon(t.glyph, if (on) c.onLit else c.text, Modifier.size(22.dp))
                            if (!compact) WordFitText(toolTitle, TextStyle(fontSize = 10.sp, lineHeight = 11.sp), if (on) c.onLit else c.textDim, textAlign = TextAlign.Center, maxLines = 2)
                        }
                    }
                }
            }
            if (!folded) for (row in options) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically, content = row)
            Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 36.dp)
                    .clip(ButtonShape)
                    .clickable(role = Role.Button, onClickLabel = stringResource(if (folded) Res.string.show_tools else Res.string.hide_tools)) { onFold(!folded) }
                    .padding(start = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (folded) GlyphIcon(tool.glyph, c.text, Modifier.size(24.dp))
                Column(Modifier.weight(1f)) {
                    Text(stringResource(tool.title), color = c.text, style = KitType.RowTitle, maxLines = 1)
                    detail?.let { Text(it, color = if (warning) c.warn else c.textDim, style = KitType.Dim, maxLines = if (upright) 3 else 1, overflow = TextOverflow.Ellipsis) }
                }
                extras()
            }
        }
    } }
}

/** A tool in the tray beside the tools, its name next to its drawing. */
@Composable
private fun UprightTab(tool: Tool, on: Boolean, ready: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val c = LocalColors.current
    val title = stringResource(tool.title)
    Row(
        modifier
            .tooltip(title, groupKey(tool.group))
            .alpha(if (ready) 1f else 0.4f)
            .clip(ButtonShape)
            .background(if (on) c.lit else c.button)
            .semantics(mergeDescendants = true) { selected = on }
            .clickable(enabled = ready, role = Role.Tab, onClick = onClick)
            .heightIn(min = 36.dp)
            .padding(horizontal = 6.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        GlyphIcon(tool.glyph, if (on) c.onLit else c.text, Modifier.size(22.dp))
        WordFitText(title, TextStyle(fontSize = 13.sp, lineHeight = 14.sp), if (on) c.onLit else c.text, textAlign = TextAlign.Start, maxLines = 2)
    }
}

/** One of a row of choices across the tray, sharing the width with the others. */
@Composable
fun RowScope.OptionButton(glyph: Glyph, label: String, on: Boolean, onClick: () -> Unit) {
    val c = LocalColors.current
    Box(
        Modifier
            .weight(1f)
            .heightIn(min = tapHeight)
            .tooltip(label)
            .clip(ButtonShape)
            .background(if (on) c.lit else c.button)
            .semantics { contentDescription = label; selected = on }
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        GlyphIcon(glyph, if (on) c.onLit else c.text, Modifier.size(24.dp))
    }
}

/** A small on or off button for the tray's line, such as removing instead of building. */
@Composable
fun TrayToggle(glyph: Glyph, label: String, on: Boolean, onClick: () -> Unit) {
    SquareButton(glyph, label, 32.dp, selected = on, onClick = onClick)
}

/** An amount of money as $250,000, or as the language writes it; owing as −$861. */
@Composable
fun money(amount: Long): String =
    stringResource(if (amount < 0) Res.string.money_owed else Res.string.money, Numbers.grouped(kotlin.math.abs(amount)))

/** Game day [day] of a game starting in [startYear], as 4 Mar 1852 or as the language writes it. */
@Composable
fun date(day: Int, startYear: Int): String {
    val months = stringArrayResource(Res.array.months)
    return stringResource(
        Res.string.date, com.rm.interchange.sim.Calendar.dayOfMonth(startYear, day),
        months.getOrElse(com.rm.interchange.sim.Calendar.month(startYear, day)) { "" }, com.rm.interchange.sim.Calendar.year(startYear, day),
    )
}

/** Game day [day] with its day of the week, as Thu 4 Mar 1852, for the status strip. */
@Composable
fun weekdayDate(day: Int, startYear: Int): String {
    val days = stringArrayResource(Res.array.weekdays)
    return stringResource(Res.string.weekday_date, days.getOrElse(com.rm.interchange.sim.Calendar.weekday(startYear, day)) { "" }, date(day, startYear))
}

/** A message over the map under the strip, which does [onClick] when tapped. */
@Composable
fun MessageChip(text: String, lead: (@Composable () -> Unit)? = null, onClick: () -> Unit) {
    val c = LocalColors.current
    ChromeBox(Modifier.clickable(role = Role.Button, onClick = onClick)) {
        if (lead == null) Text(text, color = c.text, style = KitType.Body, modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp))
        else Row(Modifier.padding(start = 8.dp, end = 14.dp, top = 5.dp, bottom = 5.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            lead()
            Text(text, color = c.text, style = KitType.Body)
        }
    }
}

/** A button with words on it, for what a card can do. [strong] is the main action, [lit] one that's on. */
@Composable
fun ActionButton(label: String, enabled: Boolean = true, strong: Boolean = false, lit: Boolean = false, onClick: () -> Unit) {
    val c = LocalColors.current
    Box(
        Modifier
            .alpha(if (enabled) 1f else 0.4f)
            .clip(ButtonShape)
            .background(if (strong) c.accent else if (lit) c.lit else if (LocalOnRow.current) c.text.copy(alpha = 0.12f).compositeOver(c.button) else c.button)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .heightIn(min = tapHeight)
            .padding(horizontal = 12.dp, vertical = if (dense) 5.dp else 8.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        Text(label, color = if (strong) c.onAccent else if (lit) c.onLit else c.text, style = KitType.ListLine, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

/**
 * A card with a title, a close button and whatever goes under them, which scrolls if the card is cut short, unless
 * [scrolls] is off for a body that fits itself to the height, like [BuyPanel].
 */
@Composable
fun Card(title: String, onClose: () -> Unit, modifier: Modifier = Modifier, scrolls: Boolean = true, content: @Composable () -> Unit) {
    val c = LocalColors.current
    ChromeBox(modifier.cardFrame(onClose)) {
        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(KitSpace.Gap)) {
            Row(Modifier.dragsFrame(), verticalAlignment = Alignment.CenterVertically) {
                Text(title, color = c.text, style = KitType.CardTitle, modifier = Modifier.weight(1f), maxLines = 1)
                SquareButton(Glyph.Remove, stringResource(Res.string.close), 28.dp, keys = arrayOf(KeyAction.Close), onClick = onClose)
            }
            Column(
                if (scrolls) Modifier.verticalScroll(rememberScrollState()) else Modifier,
                verticalArrangement = Arrangement.spacedBy(KitSpace.Gap),
            ) { content() }
        }
    }
}

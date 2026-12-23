package com.rm.interchange.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.runtime.getValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rm.interchange.audio.Sounds
import com.rm.interchange.res.Res
import com.rm.interchange.res.close
import com.rm.interchange.res.back
import com.rm.interchange.res.percent
import org.jetbrains.compose.resources.stringResource
import kotlin.math.roundToInt

/** Whether rows and buttons are drawn close together: in the desktop's windows and cards, worked with a mouse. */
internal val dense: Boolean @Composable @ReadOnlyComposable get() = LocalFrame.current != null

/** The least height of a row or button that's pressed. */
val tapHeight: Dp @Composable @ReadOnlyComposable get() = if (dense) 32.dp else 48.dp

/** A wide button for the screens and windows, with a glyph before its words. [primary] is the one most likely wanted, [lit] one that's chosen. */
@Composable
fun BigButton(text: String, primary: Boolean = false, lit: Boolean = false, enabled: Boolean = true, glyph: Glyph? = null, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val c = LocalColors.current
    val tint = if (primary) c.onAccent else if (lit) c.onLit else c.text
    Row(
        modifier
            .fillMaxWidth()
            .alpha(if (enabled) 1f else 0.45f)
            .clip(RoundedCornerShape(10.dp))
            .background(if (primary) c.accent else if (lit) c.lit else c.button)
            .clickable(enabled = enabled, role = Role.Button) {
                Sounds.click()
                onClick()
            }
            .heightIn(min = tapHeight)
            .padding(horizontal = 16.dp, vertical = if (dense) 5.dp else 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        glyph?.let { GlyphIcon(it, tint, Modifier.size(20.dp)) }
        val style = KitType.Lead.copy(fontWeight = if (primary || lit) FontWeight.SemiBold else FontWeight.Normal)
        WordFitText(text, style, tint)
    }
}

/**
 * [text] in [style], made smaller when its longest word wouldn't fit the width or it runs past [maxLines], so lines
 * break between words only. Not drawn until it has settled, so a broken word never shows.
 */
@Composable
fun WordFitText(text: String, style: TextStyle, color: Color, modifier: Modifier = Modifier, textAlign: TextAlign? = null, maxLines: Int = Int.MAX_VALUE) {
    val measurer = rememberTextMeasurer()
    var scale by remember(text, style) { mutableFloatStateOf(1f) }
    var settled by remember(text, style) { mutableStateOf(false) }
    // A little more off when rounding still breaks a word at the widest word's scale, for the width it was taken off at.
    var extra by remember(text, style) { mutableFloatStateOf(1f) }
    var extraRoom by remember(text, style) { mutableStateOf(-1) }
    Text(
        text, color = color, style = if (scale < 1f) style.copy(fontSize = style.fontSize * scale) else style,
        textAlign = textAlign, maxLines = maxLines, overflow = TextOverflow.Ellipsis,
        modifier = modifier.drawWithContent { if (settled) drawContent() },
        onTextLayout = { r ->
            val room = r.layoutInput.constraints.maxWidth
            if (room == Constraints.Infinity || room <= 0) { settled = true; return@Text }
            if (room != extraRoom) { extra = 1f; extraRoom = room }
            // The scale the widest word needs at full size, a touch under so rounding can't break it. A hyphen stays
            // with the part before it, as a line can break after one.
            val widest = text.split(' ', '\n', '\u00A0').flatMap(::hyphenParts).filter { it.isNotEmpty() }
                .maxOfOrNull { measurer.measure(it, style, softWrap = false).size.width } ?: 0
            val fit = if (widest > room) room * 0.97f / widest else 1f
            val broken = r.hasVisualOverflow || (0 until r.lineCount - 1).any { breaksWord(text, r.getLineEnd(it)) }
            if ((fit * extra).coerceIn(0.3f, 1f) == scale && extra > 0.5f && broken) extra -= 0.05f
            val target = (fit * extra).coerceIn(0.3f, 1f)
            if (kotlin.math.abs(target - scale) > 0.001f) { scale = target; settled = false } else settled = true
        },
    )
}

/** [word] split after each hyphen, the hyphen kept with the part before it. */
internal fun hyphenParts(word: String): List<String> {
    val out = ArrayList<String>()
    var from = 0
    for (i in word.indices) if (word[i] == '-') { out += word.substring(from, i + 1); from = i + 1 }
    if (from < word.length) out += word.substring(from)
    return out
}

/** Whether a line ending at [end] in [text] breaks inside a word. */
private fun breaksWord(text: String, end: Int) =
    end in 1 until text.length && !text[end - 1].isWhitespace() && !text[end].isWhitespace() && text[end - 1] != '-'

/**
 * A window over whatever's behind it, or with a [LocalFrame] one that floats among others there. Tapping the backdrop or pressing Esc or B goes back when [onBack] is set
 * or closes the window. It keeps clear of the camera cutout and the bars, and scrolls if the screen is short.
 */
@Composable
fun Window(
    title: String,
    onClose: () -> Unit,
    glyph: Glyph? = null,
    maxWidth: Dp = WINDOW_WIDTH,
    /** The most of the desktop's width it takes. */
    share: Float = WIDEST,
    scrollable: Boolean = true,
    onBack: (() -> Unit)? = null,
    header: (@Composable () -> Unit)? = null,
    footer: (@Composable () -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    val c = LocalColors.current
    val frame = LocalFrame.current
    if (frame == null) ClosesWithEsc(onBack ?: onClose)
    // With a gamepad, focus goes into the window as it opens, for the d-pad.
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { if (Gamepad.shown.value) runCatching { focus.requestFocus() } }
    val around = if (frame == null) Modifier.fillMaxSize() else Modifier.framed(frame, maxWidth, share, onBack ?: onClose)
    Box(around.rightClick(onBack ?: onClose), contentAlignment = Alignment.Center) {
        if (frame == null) Box(
            Modifier
                .matchParentSize()
                .background(Color(0x66000000))
                .focusProperties { canFocus = false }
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onBack ?: onClose)
                .clearAndSetSemantics { },
        )
        ChromeBox(
            (if (frame == null) Modifier.windowInsetsPadding(WindowInsets.safeDrawing).padding(12.dp).widthIn(max = maxWidth) else Modifier)
                .focusRequester(focus)
                // The d-pad and Tab keep focus in the window, off the buttons behind it. Focus asked for elsewhere, as by
                // a window opening over this one, still goes.
                .focusProperties { onExit = { if (frame == null && requestedFocusDirection in STEPS) cancelFocusChange() } }
                .focusGroup()
                // Taps on the window stay in it.
                .pointerInput(Unit) { detectTapGestures { } }
                .semantics { paneTitle = title },
        ) {
            Column(Modifier.padding(16.dp)) {
                Row(Modifier.dragsFrame(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (onBack != null) {
                        SquareButton(Glyph.Back, stringResource(Res.string.back), 34.dp, keys = arrayOf(KeyAction.Close), onClick = onBack)
                    } else glyph?.let {
                        Box(Modifier.size(34.dp).clip(RoundedCornerShape(9.dp)).background(c.accent), contentAlignment = Alignment.Center) {
                            GlyphIcon(it, c.onAccent, Modifier.size(20.dp))
                        }
                    }
                    Text(
                        title, color = c.text, style = KitType.WindowTitle,
                        modifier = Modifier.weight(1f).semantics { heading() }, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                    SquareButton(Glyph.Remove, stringResource(Res.string.close), 34.dp, keys = if (onBack == null) arrayOf(KeyAction.Close) else emptyArray(), onClick = onClose)
                }
                if (header != null) Column(Modifier.padding(top = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { header() }
                Column(
                    Modifier.padding(top = 14.dp)
                        .then(if (footer != null) Modifier.weight(1f, fill = false) else Modifier)
                        .then(if (scrollable) Modifier.verticalScroll(rememberScrollState()) else Modifier),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) { content() }
                if (footer != null) {
                    Column(Modifier.padding(top = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Spacer(Modifier.fillMaxWidth().height(1.dp).background(c.chromeEdge))
                        footer()
                    }
                }
            }
        }
    }
}

/** The actions for the whole window, below its scrolling contents. */
@Composable
internal fun WindowActions(content: @Composable () -> Unit) {
    FlowRow(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) { content() }
}

@Composable
internal fun WindowAction(label: String, enabled: Boolean = true, strong: Boolean = false, onClick: () -> Unit) {
    ActionButton(label, enabled, strong) {
        Sounds.click()
        onClick()
    }
}

/** The width left after the window's margins and padding. */
internal val WindowPaneWidth = 720.dp
internal val WindowPaneGap = 20.dp

/** Two independently scrolling panes on wide windows, one scroll on narrow windows. */
@Composable
internal fun WindowPanes(first: @Composable () -> Unit, second: @Composable () -> Unit, firstShare: Float = 0.5f) {
    val firstContent by rememberUpdatedState(first)
    val secondContent by rememberUpdatedState(second)
    val firstPane = remember { movableContentOf { firstContent() } }
    val secondPane = remember { movableContentOf { secondContent() } }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        if (maxWidth >= WindowPaneWidth) {
            Row(horizontalArrangement = Arrangement.spacedBy(WindowPaneGap)) {
                WindowPane(Modifier.weight(firstShare), firstPane)
                WindowPane(Modifier.weight(1f - firstShare), secondPane)
            }
        } else {
            WindowPane(Modifier.fillMaxWidth()) {
                firstPane()
                Spacer(Modifier.height(4.dp))
                secondPane()
            }
        }
    }
}

@Composable
internal fun WindowPane(modifier: Modifier, content: @Composable () -> Unit) {
    Column(modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) { content() }
}

/** Focus moves the d-pad, arrows and Tab make. */
private val STEPS = setOf(FocusDirection.Up, FocusDirection.Down, FocusDirection.Left, FocusDirection.Right, FocusDirection.Next, FocusDirection.Previous)

/** A small heading in capitals over a group of rows, settings or choices, with a glyph. See KitInfo.kt for the rest of the kit. */
@Composable
fun Head(text: String, glyph: Glyph? = null) {
    val c = LocalColors.current
    Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        glyph?.let { GlyphIcon(it, c.accent, Modifier.size(15.dp)) }
        Text(
            text.uppercase(), color = c.textDim, style = KitType.Head,
            modifier = Modifier.semantics { heading(); contentDescription = text },
        )
    }
}

/**
 * A row for a list in a window: a glyph in a tile, or a company's [insignia] in its colour [tint], a title and a line
 * under it, and what can be done with it at the end. [lineColour] draws the line in that colour, dim if it's left out.
 */
@Composable
fun ListRow(
    glyph: Glyph, title: String, line: String?, onClick: (() -> Unit)?, tint: Color? = null, insignia: ByteArray? = null,
    lineColour: Color? = null,
    end: @Composable () -> Unit = {},
) {
    val c = LocalColors.current
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(c.button)
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .heightIn(min = tapHeight)
            .padding(horizontal = 10.dp, vertical = if (dense) 3.dp else 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Badge(glyph, tint, insignia, if (dense) 26.dp else 36.dp)
        Column(Modifier.weight(1f)) {
            Text(title, color = c.text, style = KitType.ListTitle)
            if (line != null) Text(line, color = lineColour ?: c.textDim, style = KitType.ListLine)
        }
        end()
    }
}

/**
 * A tile [size] across with a company's [insignia] in its colour [tint], or [glyph] on [tint] (the accent if none)
 * for a company with no insignia or a row that isn't a company's.
 */
@Composable
fun Badge(glyph: Glyph, tint: Color? = null, insignia: ByteArray? = null, size: androidx.compose.ui.unit.Dp = 36.dp) {
    val c = LocalColors.current
    val shape = RoundedCornerShape(size * 0.22f)
    if (tint != null && insignia != null && com.rm.interchange.sim.Insignia.valid(insignia)) {
        Box(Modifier.size(size).clip(shape).background(c.page), contentAlignment = Alignment.Center) {
            InsigniaImage(insignia, tint, Modifier.size(size * 0.89f))
        }
    } else Box(Modifier.size(size).clip(shape).background(tint ?: c.accent), contentAlignment = Alignment.Center) {
        GlyphIcon(glyph, if (tint != null) Color.White else c.onAccent, Modifier.size(size / 2))
    }
}

/** A labelled slider that stops at each of [options], the one chosen named beside the label. */
@Composable
fun <T> StepSlider(label: String, options: List<T>, value: T, name: @Composable (T) -> String, set: (T) -> Unit) {
    val c = LocalColors.current
    val at = options.indexOf(value).coerceAtLeast(0)
    val shown = name(value)
    Column {
        // The slider reads out its name and value itself, so this line is for the eyes only.
        Row(Modifier.fillMaxWidth().clearAndSetSemantics { }, verticalAlignment = Alignment.CenterVertically) {
            Text(label, color = c.text, style = KitType.Label, modifier = Modifier.weight(1f))
            Text(shown, color = c.text, style = KitType.Label, fontWeight = FontWeight.SemiBold)
        }
        Slider(
            value = at.toFloat(),
            onValueChange = { v -> options.getOrNull(v.roundToInt())?.let { if (it != value) set(it) } },
            valueRange = 0f..(options.size - 1).toFloat(),
            steps = (options.size - 2).coerceAtLeast(0),
            modifier = Modifier.semantics { contentDescription = label; stateDescription = shown },
            colors = SliderDefaults.colors(
                thumbColor = c.lit, activeTrackColor = c.lit, inactiveTrackColor = c.button,
                activeTickColor = c.onLit, inactiveTickColor = c.textDim,
            ),
        )
    }
}

/** A level from 0 to 100. [set] follows the finger and [settled] runs when it lifts. */
@Composable
fun VolumeSlider(label: String, value: Int, set: (Int) -> Unit, settled: () -> Unit) {
    val c = LocalColors.current
    val clamped = value.coerceIn(0, 100)
    val shown = stringResource(Res.string.percent, clamped)
    var dragging by remember { mutableStateOf(false) }
    var dragged by remember { mutableFloatStateOf(clamped / 100f) }
    val position = if (dragging) dragged else clamped / 100f
    Column {
        // The slider reads out its name and value itself, so this line is for the eyes only.
        Row(Modifier.fillMaxWidth().clearAndSetSemantics { }, verticalAlignment = Alignment.CenterVertically) {
            Text(label, color = c.text, style = KitType.Label, modifier = Modifier.weight(1f))
            Text(shown, color = c.text, style = KitType.Value)
        }
        Slider(
            value = position,
            onValueChange = { v ->
                dragging = true
                dragged = v
                val n = (v * 100f).roundToInt().coerceIn(0, 100)
                if (n != clamped) set(n)
            },
            onValueChangeFinished = {
                dragging = false
                settled()
            },
            modifier = Modifier.semantics { contentDescription = label; stateDescription = shown },
            colors = SliderDefaults.colors(
                thumbColor = c.lit, activeTrackColor = c.lit, inactiveTrackColor = c.button,
            ),
        )
    }
}

/**
 * [StepSlider] on one line, for the tool tray: [glyph], the slider, then the one chosen named at the end. The slider
 * reads out [label] and the value.
 */
@Composable
fun <T> StepSliderRow(glyph: Glyph, label: String, options: List<T>, value: T, name: @Composable (T) -> String, modifier: Modifier = Modifier, set: (T) -> Unit) {
    val c = LocalColors.current
    val at = options.indexOf(value).coerceAtLeast(0)
    val shown = name(value)
    Row(modifier.fillMaxWidth().heightIn(min = tapHeight).padding(start = 6.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        GlyphIcon(glyph, c.textDim, Modifier.size(20.dp).clearAndSetSemantics { })
        Slider(
            value = at.toFloat(),
            onValueChange = { v -> options.getOrNull(v.roundToInt())?.let { if (it != value) set(it) } },
            valueRange = 0f..(options.size - 1).toFloat(),
            steps = (options.size - 2).coerceAtLeast(0),
            modifier = Modifier.weight(1f).semantics { contentDescription = label; stateDescription = shown },
            colors = SliderDefaults.colors(
                thumbColor = c.lit, activeTrackColor = c.lit, inactiveTrackColor = c.button,
                activeTickColor = c.onLit, inactiveTickColor = c.textDim,
            ),
        )
        // As wide as the widest name, so the slider keeps its length as the value changes.
        Box(Modifier.clearAndSetSemantics { }, contentAlignment = Alignment.CenterEnd) {
            for (o in options) Text(name(o), style = KitType.Value, maxLines = 1, modifier = Modifier.alpha(0f))
            Text(shown, color = c.text, style = KitType.Value, maxLines = 1)
        }
    }
}

/** Padding inside a chip each side, and the gap between chips and between their rows. */
private val CHIP_PAD = 6.dp
private val CHIP_GAP = 6.dp

/**
 * One of a set across the whole width, each as wide as its label in proportion and all in a row as tall as the
 * tallest. A chip is never narrower than its longest word, so no word breaks; when even that doesn't fit, whole
 * chips go on to more rows, about as many in each.
 */
@Composable
fun <T> FillChips(options: List<T>, selected: T, label: @Composable (T) -> String, onSelect: (T) -> Unit) {
    val c = LocalColors.current
    val texts = options.map { label(it) }
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    // Each chip's width with its label on one line, and with only its longest word, in pixels without padding.
    // Measured again only when the labels or the density change.
    val measured = remember(texts, density) {
        fun width(s: String) = measurer.measure(s, KitType.Body, softWrap = false, maxLines = 1, density = density).size.width
        texts.map { t -> width(t) to t.split(' ').maxOf { width(it) } }
    }
    Layout(
        content = {
            for ((i, o) in options.withIndex()) {
                val on = o == selected
                Box(
                    Modifier.clip(RoundedCornerShape(8.dp))
                        .background(if (on) c.lit else c.button)
                        .selectable(selected = on, role = Role.RadioButton) { onSelect(o) }
                        .heightIn(min = tapHeight)
                        .padding(horizontal = CHIP_PAD, vertical = if (dense) 4.dp else 8.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(texts[i], color = if (on) c.onLit else c.text, style = KitType.Body, textAlign = TextAlign.Center)
                }
            }
        },
        modifier = Modifier.fillMaxWidth().selectableGroup(),
    ) { measurables, constraints ->
        val pad = (CHIP_PAD * 2).roundToPx() + 1
        val gap = CHIP_GAP.roundToPx()
        val whole = measured.map { it.first + pad }
        val least = measured.map { it.second + pad }
        val room = if (constraints.hasBoundedWidth) constraints.maxWidth else whole.sum() + gap * (whole.size - 1).coerceAtLeast(0)
        val rows = chipRows(least, room, gap)
        val widths = IntArray(options.size)
        for (row in rows) {
            val shares = chipWidths(row.map { whole[it] }, row.map { least[it] }, room - gap * (row.size - 1))
            // No wider than the row, so a word too long for it breaks rather than being cut off.
            for ((k, i) in row.withIndex()) widths[i] = minOf(shares[k], room)
        }
        val heights = rows.map { row -> row.maxOf { measurables[it].minIntrinsicHeight(widths[it]) } }
        val placeables = rows.mapIndexed { r, row -> row.map { measurables[it].measure(Constraints.fixed(widths[it], heights[r])) } }
        val height = heights.sum() + gap * (rows.size - 1).coerceAtLeast(0)
        layout(room, height) {
            var y = 0
            for ((r, row) in placeables.withIndex()) {
                var x = 0
                for (p in row) {
                    p.place(x, y)
                    x += p.width + gap
                }
                y += heights[r] + gap
            }
        }
    }
}

/**
 * The chips by row, as indices, so each row's [least] widths fit in [room]: as few rows as fit, then about as many
 * chips in each where that fits too. A chip wider than [room] gets a row to itself.
 */
private fun chipRows(least: List<Int>, room: Int, gap: Int): List<List<Int>> {
    fun fits(row: List<Int>) = row.sumOf { least[it] } + gap * (row.size - 1) <= room
    val greedy = mutableListOf<MutableList<Int>>()
    for (i in least.indices) {
        val last = greedy.lastOrNull()
        if (last != null && fits(last + i)) last += i else greedy += mutableListOf(i)
    }
    if (greedy.size <= 1) return greedy
    val per = (least.size + greedy.size - 1) / greedy.size
    val even = least.indices.chunked(per)
    return if (even.size == greedy.size && even.all(::fits)) even else greedy
}

/**
 * Widths for one row of chips sharing [room]: in proportion to their [whole] widths, but none below its [least],
 * the rest shared among the others.
 */
private fun chipWidths(whole: List<Int>, least: List<Int>, room: Int): IntArray {
    val fixed = BooleanArray(whole.size)
    val out = FloatArray(whole.size)
    while (true) {
        val left = room - whole.indices.filter { fixed[it] }.sumOf { least[it] }
        val free = whole.indices.filter { !fixed[it] }
        val total = free.sumOf { whole[it] }.coerceAtLeast(1)
        var changed = false
        for (i in whole.indices) out[i] = if (fixed[i]) least[i].toFloat() else whole[i].toFloat() * left / total
        for (i in free) if (out[i] < least[i]) { fixed[i] = true; changed = true }
        if (!changed || free.isEmpty()) break
    }
    // Whole pixels, the last taking what rounding leaves, so the row ends at the edge.
    val px = IntArray(whole.size) { out[it].toInt().coerceAtLeast(0) }
    if (px.isNotEmpty()) px[px.size - 1] = (room - px.sum() + px[px.size - 1]).coerceAtLeast(0)
    return px
}

/** A choice that's on or off, edged and ticked when on. */
@Composable
fun TogglePill(text: String, on: Boolean, modifier: Modifier = Modifier, onChange: (Boolean) -> Unit) {
    val c = LocalColors.current
    Box(
        modifier.clip(RoundedCornerShape(8.dp)).background(if (on) c.lit.copy(alpha = LIT_TINT).compositeOver(c.button) else c.button)
            .border(2.dp, if (on) c.lit else c.button, RoundedCornerShape(8.dp))
            .semantics(mergeDescendants = true) {}
            .toggleable(value = on, role = Role.Switch, onValueChange = onChange)
            .heightIn(min = tapHeight)
            .padding(horizontal = 6.dp, vertical = if (dense) 5.dp else 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        // The words keep clear of the tick at the end, on or off, so they don't move when it's ticked.
        if (on) GlyphIcon(Glyph.Tick, c.text, Modifier.align(Alignment.TopEnd).size(10.dp))
        Text(text, Modifier.padding(horizontal = 11.dp), color = c.text, style = KitType.Body, textAlign = TextAlign.Center, maxLines = 2)
    }
}

/** [first] and [second] side by side, an equal share each, when [wide]; else one above the other. */
@Composable
fun SideBySide(
    wide: Boolean,
    first: @Composable () -> Unit,
    second: @Composable () -> Unit,
    verticalAlignment: Alignment.Vertical = Alignment.CenterVertically,
) {
    if (wide) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = verticalAlignment) {
        Box(Modifier.weight(1f)) { first() }
        Box(Modifier.weight(1f)) { second() }
    } else {
        first()
        second()
    }
}

/**
 * A card cut down to a [list] and the [controls] under it, for while the map is being tapped, like adding stops. It's
 * only as tall as it needs, and the list scrolls once it's taller than [listMax], a share of a short screen or the
 * room left. It scrolls to its end when it opens and each time [follow] changes, so what was just added is in view.
 */
@Composable
fun SlimCard(title: String, onClose: () -> Unit, modifier: Modifier = Modifier, follow: Any? = null, listMax: Dp = 150.dp, list: @Composable () -> Unit, controls: @Composable () -> Unit) {
    val c = LocalColors.current
    val scroll = rememberScrollState()
    LaunchedEffect(follow) {
        // After the list is laid out, so its new end is known.
        withFrameNanos { }
        scroll.animateScrollTo(scroll.maxValue)
    }
    ChromeBox(modifier.cardFrame(onClose)) {
        Column(Modifier.padding(KitSpace.Card), verticalArrangement = Arrangement.spacedBy(KitSpace.Gap)) {
            Row(Modifier.dragsFrame(), verticalAlignment = Alignment.CenterVertically) {
                Text(title, color = c.text, style = KitType.CardTitle, modifier = Modifier.weight(1f), maxLines = 1)
                SquareButton(Glyph.Remove, stringResource(Res.string.close), 28.dp, keys = arrayOf(KeyAction.Close), onClick = onClose)
            }
            // On a short screen, like a phone on its side, the list gets less, so most of the map stays clear.
            val screen = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() }
            Column(
                Modifier.weight(1f, fill = false).heightIn(max = minOf(listMax, maxOf(screen * 0.22f, 110.dp))).verticalScroll(scroll),
                verticalArrangement = Arrangement.spacedBy(KitSpace.Gap),
            ) { list() }
            controls()
        }
    }
}

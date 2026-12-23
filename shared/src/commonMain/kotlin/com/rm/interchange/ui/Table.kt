package com.rm.interchange.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeMark
import kotlin.time.TimeSource

/** Which column a table is sorted by, by its key, and whether from the most [down]. */
data class TableSort(val column: String, val down: Boolean = false) {
    companion object {
        /** Sorts by table as kept in the settings file: "Vehicles:profit:down;Industries:name:up". */
        fun write(sorts: Map<String, TableSort>) = sorts.entries.joinToString(";") { "${it.key}:${it.value.column}:${if (it.value.down) "down" else "up"}" }

        fun read(text: String): Map<String, TableSort> = text.split(";").mapNotNull { part ->
            val p = part.split(":")
            if (p.size != 3 || p.any { it.isEmpty() }) null else p[0] to TableSort(p[1], p[2] == "down")
        }.toMap()
    }
}

/**
 * A column of a [DataTable]: at least [min] wide with [weight] shares of the width left over. Rows are sorted by
 * [value], those with none last, from the most first when [down] until the title is pressed again.
 */
class TableColumn<T>(
    val key: String, val title: String, val min: Dp, val weight: Float = 0f, val end: Boolean = false, val down: Boolean = end,
    val value: (T) -> Comparable<*>?, val cell: @Composable (T) -> Unit,
)

/** [rows] by [value], those with none last either way, and otherwise in the order they came. */
internal fun <T> sortedRows(rows: List<T>, down: Boolean, value: (T) -> Comparable<*>?): List<T> {
    val (some, none) = rows.map { it to value(it) }.partition { it.second != null }
    val by = Comparator<Pair<T, Comparable<*>?>> { a, b -> if (down) compareValues(b.second, a.second) else compareValues(a.second, b.second) }
    return (some.sortedWith(by) + none).map { it.first }
}

/** Keeps a table's rows in place while what they're sorted by changes. */
internal class HeldOrder<T>(private val id: (T) -> Any) {
    private var order: List<Any> = emptyList()

    /** [rows] by [sort], or with null as they were last, new ones at the end. */
    fun take(rows: List<T>, sort: ((List<T>) -> List<T>)?): List<T> {
        val out = if (sort != null) sort(rows) else {
            val at = HashMap<Any, Int>(order.size * 2)
            order.forEachIndexed { i, k -> at[k] = i }
            rows.sortedBy { at[id(it)] ?: Int.MAX_VALUE }
        }
        order = out.map(id)
        return out
    }
}

/** What a [DataTable] last sorted for. */
private class Sorted<T>(val held: HeldOrder<T>) {
    var sort: TableSort? = null
    var filter: Any? = null
    var at: TimeMark = TimeSource.Monotonic.markNow()
    /** The mouse is over the rows. */
    var hovered = false
    /** The rows moved by themselves, so the list stays where it's scrolled to rather than following one. */
    var moved = false
}

/**
 * [rows] under the titles of [columns], each a line that [onClick] opens. Pressing a title sorts by it, with [onSort].
 * New figures don't move the rows until a few seconds have gone by with the mouse off them; a new sort or [filter] does
 * at once. Rows are told apart by [id].
 */
@Composable
fun <T : Any> DataTable(
    columns: List<TableColumn<T>>, rows: List<T>, id: (T) -> Any, sort: TableSort, onSort: (TableSort) -> Unit,
    modifier: Modifier = Modifier, filter: Any? = null, enabled: (T) -> Boolean = { true }, onClick: (T) -> Unit,
) {
    val c = LocalColors.current
    val by = columns.firstOrNull { it.key == sort.column } ?: columns.first()
    val sorted = remember { Sorted(HeldOrder(id)) }
    val shown = remember(rows, sort, filter) {
        val asked = sorted.sort != sort || sorted.filter != filter
        val again = asked || !sorted.hovered && sorted.at.elapsedNow() > RESORT_AFTER
        if (again) {
            sorted.moved = !asked
            sorted.sort = sort
            sorted.filter = filter
            sorted.at = TimeSource.Monotonic.markNow()
        }
        sorted.held.take(rows, if (again) { r -> sortedRows(r, sort.down, by.value) } else null)
    }
    val list = rememberLazyListState()
    SideEffect {
        if (sorted.moved) list.requestScrollToItem(list.firstVisibleItemIndex, list.firstVisibleItemScrollOffset)
        sorted.moved = false
    }
    LaunchedEffect(sort, filter) { list.scrollToItem(0) }
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val grow = LocalDensity.current.fontScale.coerceAtLeast(1f)
        val spare = (maxWidth - CELL_GAP * (columns.size - 1) - ROW_PAD * 2 - columns.fold(0.dp) { a, k -> a + k.min * grow }).coerceAtLeast(0.dp)
        val shares = columns.sumOf { it.weight.toDouble() }.toFloat().coerceAtLeast(1f)
        fun width(k: TableColumn<T>) = k.min * grow + spare * (k.weight / shares)
        Column {
            Row(Modifier.padding(horizontal = ROW_PAD), horizontalArrangement = Arrangement.spacedBy(CELL_GAP), verticalAlignment = Alignment.CenterVertically) {
                for (k in columns) {
                    val on = k === by
                    val arrow = @Composable { GlyphIcon(if (sort.down) Glyph.Down else Glyph.Up, c.text, Modifier.size(9.dp)) }
                    Row(
                        Modifier.width(width(k)).heightIn(min = 28.dp).clip(RoundedCornerShape(6.dp))
                            .semantics { selected = on }
                            .clickable(role = Role.Button) { onSort(if (on) sort.copy(down = !sort.down) else TableSort(k.key, k.down)) },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp, if (k.end) Alignment.End else Alignment.Start),
                    ) {
                        if (on && k.end) arrow()
                        Text(k.title, color = if (on) c.text else c.textDim, style = KitType.Small, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                        if (on && !k.end) arrow()
                    }
                }
            }
            LazyColumn(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(KitSpace.InnerCorner)).pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) when (awaitPointerEvent(PointerEventPass.Initial).type) {
                            PointerEventType.Enter, PointerEventType.Move -> sorted.hovered = true
                            PointerEventType.Exit -> sorted.hovered = false
                        }
                    }
                },
                state = list,
            ) {
                itemsIndexed(shown, key = { _, r -> id(r) }) { i, r ->
                    Row(
                        Modifier.fillMaxWidth()
                            .background(if (i % 2 == 0) c.button.copy(alpha = 0.55f) else Color.Transparent)
                            .then(if (enabled(r)) Modifier.clickable(role = Role.Button) { onClick(r) } else Modifier)
                            .heightIn(min = 32.dp).padding(horizontal = ROW_PAD),
                        horizontalArrangement = Arrangement.spacedBy(CELL_GAP), verticalAlignment = Alignment.CenterVertically,
                    ) {
                        for (k in columns) Box(Modifier.width(width(k)), contentAlignment = if (k.end) Alignment.CenterEnd else Alignment.CenterStart) { k.cell(r) }
                    }
                }
            }
        }
    }
}

/** Words or a figure in a table's row, on one line or up to [lines], with all of it in a [tip] under the mouse if it's cut short. */
@Composable
fun Cell(text: String, colour: Color = LocalColors.current.text, end: Boolean = false, tip: Boolean = false, lines: Int = 1) {
    var cut by remember { mutableStateOf(false) }
    Text(
        text, if (tip && cut) Modifier.tooltip(text) else Modifier, color = colour, style = KitType.Cell, maxLines = lines, overflow = TextOverflow.Ellipsis,
        textAlign = if (end) TextAlign.End else null, onTextLayout = if (tip) { r -> cut = r.hasVisualOverflow } else null,
    )
}

/** [amount] of money in a table's row, red for a loss. */
@Composable
fun MoneyCell(amount: Long) = Cell(money(amount), if (amount < 0) LocalColors.current.bad else LocalColors.current.text, end = true)

/** A name in the order people list them, "Train 2" before "Train 10". */
internal class ListName(text: String) : Comparable<ListName> {
    private val parts = Regex("\\d+|\\D+").findAll(text.lowercase()).map { it.value }.toList()

    override fun compareTo(other: ListName): Int {
        for (i in 0 until minOf(parts.size, other.parts.size)) {
            val a = parts[i]
            val b = other.parts[i]
            val m = a.toLongOrNull()
            val n = b.toLongOrNull()
            val by = if (m != null && n != null) m.compareTo(n) else a.compareTo(b)
            if (by != 0) return by
        }
        return parts.size - other.parts.size
    }
}

private val CELL_GAP = 6.dp
private val ROW_PAD = 8.dp

/** How long rows stay put while their figures change. */
private val RESORT_AFTER = 5.seconds

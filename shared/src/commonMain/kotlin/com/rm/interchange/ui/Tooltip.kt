package com.rm.interchange.ui

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

/** The one tooltip showing, drawn by [TooltipHost]. */
private object Tooltips {
    var shown by mutableStateOf<Shown?>(null)

    class Shown(val owner: Any, val text: String, val at: Rect)
}

/** The keys bound to [actions] now, the first of each, as printed on them. */
@Composable
fun keyHint(vararg actions: KeyAction): String {
    val labels = ArrayList<String>()
    for (a in actions) KeyMap.keysOf(a).firstOrNull { !KeyMap.isPad(it) }?.let { labels.add(keyLabel(it)) }
    return labels.joinToString(" ")
}

/**
 * Names what this is by the pointer once a mouse rests on it, with the keys bound to [keys]. With [longPress] a finger
 * held on it shows the name too, and doesn't press it.
 */
@Composable
fun Modifier.tooltip(label: String, vararg keys: KeyAction, longPress: Boolean = false): Modifier {
    val hint = keyHint(*keys)
    val name = label.replaceFirstChar { it.uppercase() }
    val text = if (hint.isEmpty()) name else "$name ($hint)"
    val owner = remember { Any() }
    val at = remember { arrayOf(Rect.Zero) }
    var hovered by remember { mutableStateOf(false) }
    var held by remember { mutableStateOf(false) }
    // A tooltip shown by a finger stays a moment after it lifts.
    val linger = remember { booleanArrayOf(false) }
    LaunchedEffect(hovered, held, text) {
        if (hovered || held) {
            if (hovered) delay(TOOLTIP_DELAY)
            linger[0] = held
            Tooltips.shown = Tooltips.Shown(owner, text, at[0])
        } else {
            if (linger[0]) delay(TOOLTIP_LINGER)
            linger[0] = false
            if (Tooltips.shown?.owner === owner) Tooltips.shown = null
        }
    }
    DisposableEffect(owner) { onDispose { if (Tooltips.shown?.owner === owner) Tooltips.shown = null } }
    var out = onGloballyPositioned { at[0] = it.boundsInWindow() }.pointerInput(Unit) {
        awaitPointerEventScope {
            while (true) {
                val e = awaitPointerEvent(PointerEventPass.Initial)
                if (e.changes.firstOrNull()?.type != PointerType.Mouse) continue
                // A click hides it till the mouse comes back.
                when (e.type) {
                    PointerEventType.Enter -> hovered = true
                    PointerEventType.Exit, PointerEventType.Press -> hovered = false
                }
            }
        }
    }
    if (longPress) out = out.pointerInput(Unit) {
        awaitEachGesture {
            val down = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull() ?: return@awaitEachGesture
            if (down.type == PointerType.Mouse || !down.pressed) return@awaitEachGesture
            var released = false
            withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                waitForUpOrCancellation(PointerEventPass.Initial)
                released = true
            }
            if (released) return@awaitEachGesture
            held = true
            try {
                // The press is taken, so letting go doesn't click.
                do {
                    val e = awaitPointerEvent(PointerEventPass.Initial)
                    e.changes.forEach { it.consume() }
                } while (e.changes.any { it.pressed })
            } finally {
                held = false
            }
        }
    }
    return out
}

/** Draws the tooltip over everything, above what it names or below where there's no room. */
@Composable
fun TooltipHost(modifier: Modifier = Modifier) {
    val origin = remember { arrayOf(Offset.Zero) }
    val shown = Tooltips.shown
    val c = LocalColors.current
    Layout(
        content = {
            if (shown != null) ChromeBox { Text(shown.text, color = c.text, style = KitType.Body, maxLines = 1, modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)) }
        },
        modifier = modifier.onGloballyPositioned { origin[0] = it.positionInWindow() },
    ) { measurables, constraints ->
        val tip = measurables.firstOrNull()?.measure(constraints.copy(minWidth = 0, minHeight = 0))
        layout(constraints.maxWidth, constraints.maxHeight) {
            if (tip != null && shown != null) {
                val a = shown.at.translate(-origin[0].x, -origin[0].y)
                val gap = 6.dp.roundToPx()
                val x = (a.center.x - tip.width / 2).toInt().coerceIn(0, (constraints.maxWidth - tip.width).coerceAtLeast(0))
                var y = a.top.toInt() - gap - tip.height
                if (y < 0) y = a.bottom.toInt() + gap
                tip.place(x, y)
            }
        }
    }
}

private const val TOOLTIP_DELAY = 500L
private const val TOOLTIP_LINGER = 1500L

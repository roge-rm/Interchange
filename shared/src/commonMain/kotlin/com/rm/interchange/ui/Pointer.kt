package com.rm.interchange.ui

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.changedToDown
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp

/** Whether there's a mouse to work with: on desktop, and in a browser that has one. */
expect fun hasMouse(): Boolean

/** Whether the key bindings call Ctrl is Cmd, as on a Mac. */
expect val commandIsMeta: Boolean

/** Whether the browser keeps [name] for itself, so it can't be given to the game. */
expect fun reservedKey(name: String): Boolean

/** How far a mouse moves with a button down before it's a drag, in dp. */
internal val MOUSE_SLOP = 4.dp

/** Calls [action] on a right click: the button pressed and let go without moving. */
@Composable
fun Modifier.rightClick(action: () -> Unit): Modifier {
    val current by rememberUpdatedState(action)
    return pointerInput(Unit) {
        awaitEachGesture {
            var event = awaitPointerEvent()
            val down = event.changes.firstOrNull() ?: return@awaitEachGesture
            if (down.type != PointerType.Mouse || !event.buttons.isSecondaryPressed || !down.changedToDown()) return@awaitEachGesture
            down.consume()
            var moved = false
            while (true) {
                event = awaitPointerEvent()
                val p = event.changes.firstOrNull { it.id == down.id } ?: break
                if ((p.position - down.position).getDistance() > MOUSE_SLOP.toPx()) moved = true
                p.consume()
                if (!p.pressed) {
                    if (!moved) current()
                    break
                }
            }
        }
    }
}

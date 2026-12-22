package com.rm.interchange.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.changedToDown
import androidx.compose.ui.input.pointer.isPrimaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.compose.foundation.gestures.awaitEachGesture
import com.rm.interchange.server.GameThread
import com.rm.interchange.sim.WorldView
import kotlinx.coroutines.delay

/** The frame a window or card is drawn in on desktop; null for a modal one, and on a phone. */
val LocalFrame = compositionLocalOf<Frame?> { null }

val LocalWindows = staticCompositionLocalOf<OpenWindows?> { null }

/**
 * Changes about once a second while the game does, for what reads the world as it's composed. Static, so everything in
 * the window is composed again.
 */
private val LocalBeat = staticCompositionLocalOf { 0 }

/** Over the game screen: every window open and, on desktop, every card, each drawn by [content]. */
@Composable
fun WindowHost(windows: OpenWindows, runner: GameThread?, playing: Boolean, content: @Composable (Pane) -> Unit) {
    CompositionLocalProvider(LocalWindows provides windows) {
        Box(Modifier.fillMaxSize()) {
            for (f in windows.frames) {
                val pane = f.pane ?: continue
                // The rest wait while another screen shows, as when a new game is being set up.
                if (!pane.modal && !playing) continue
                if (pane.card && !windows.desktop) continue
                val frame = f.takeIf { windows.desktop && !pane.modal }
                key(pane.key) {
                    CompositionLocalProvider(LocalFrame provides frame) {
                        // Over every frame, dimming them and keeping clicks off them.
                        if (frame == null) Box(Modifier.fillMaxSize().zIndex(OVER_FRAMES)) { content(pane) }
                        else if (runner == null) content(pane)
                        else CompositionLocalProvider(LocalBeat provides beat(runner, pane)) { content(pane) }
                    }
                }
            }
        }
    }
}

/** Counts up while the game changes, for a window left open. Those with a view of the game of their own don't need it. */
@Composable
private fun beat(runner: GameThread, pane: Pane): Int {
    val millis = when (pane) {
        Win.Companies, Win.Subsidies, Win.Goals, is TownPane, is Selection.Tile -> 1_000L
        Win.Industries, Win.Chronicle -> 5_000L
        else -> return 0
    }
    val count by produceState(0, runner, millis) {
        var seen = runner.view
        while (true) {
            delay(millis)
            val now = runner.view
            if (now !== seen) {
                seen = now
                value++
            }
        }
    }
    return count
}

/** A window another one opens. On desktop it has a frame of its own, with its place kept under [place]. */
@Composable
fun SubFrame(place: String, content: @Composable () -> Unit) {
    val windows = LocalWindows.current
    if (LocalFrame.current == null || windows == null) return content()
    val child = remember { windows.addChild(place) }
    DisposableEffect(child) { onDispose { windows.remove(child) } }
    CompositionLocalProvider(LocalFrame provides child) { content() }
}

/** Closes [pane] once what it's about is gone. */
@Composable
fun Gone(windows: OpenWindows, pane: Pane) { LaunchedEffect(pane) { windows.close(pane) } }

/** The game's latest view, each frame it changes, or a few times a second in a window that stays open. */
@Composable
fun gameView(runner: GameThread): State<WorldView?> {
    val framed = LocalFrame.current != null
    return produceState(runner.view, runner, framed) {
        while (true) {
            if (framed) delay(LIST_MILLIS) else withFrameNanos { }
            value = runner.view
        }
    }
}

/**
 * Lays a window or card out at its [frame]'s place, no wider than [maxWidth] and short of the screen's height. Pressing
 * it brings it forward, and [onClose] is what closing it does.
 */
@Composable
fun Modifier.framed(frame: Frame, maxWidth: Dp, onClose: () -> Unit): Modifier {
    val windows = LocalWindows.current ?: return this
    val close by rememberUpdatedState(onClose)
    DisposableEffect(frame) {
        val action = { close() }
        frame.onClose = action
        onDispose { if (frame.onClose === action) frame.onClose = null }
    }
    return zIndex(frame.order.toFloat())
        .layout { measurable, constraints ->
            val screenW = constraints.maxWidth
            val screenH = constraints.maxHeight
            val edge = OpenWindows.MARGIN.dp.roundToPx()
            val width = minOf(maxWidth, maxOf(screenW.toDp() / 2, WINDOW_WIDTH)).roundToPx().coerceIn(0, (screenW - 2 * edge).coerceAtLeast(0))
            val placeable = measurable.measure(Constraints(maxWidth = width, maxHeight = (screenH * TALLEST).toInt()))
            layout(screenW, screenH) {
                val at = windows.arrange(frame, placeable.width.toDp().value, placeable.height.toDp().value, screenW.toDp().value, screenH.toDp().value)
                placeable.place(at.x.dp.roundToPx(), at.y.dp.roundToPx())
            }
        }
        .pointerInput(frame) {
            awaitPointerEventScope {
                while (true) {
                    val e = awaitPointerEvent(PointerEventPass.Initial)
                    if (e.type == PointerEventType.Press) windows.front(frame)
                    // The keys go back to the map, unless a text field has them.
                    if (e.type == PointerEventType.Release) {
                        awaitPointerEvent(PointerEventPass.Final)
                        if (KeyInput.typing == 0 && !Gamepad.shown.value) KeyInput.focusRoot?.invoke()
                    }
                }
            }
        }
}

/** A card's place: in its frame on desktop, or where this puts it. A right click closes it. */
@Composable
fun Modifier.cardFrame(onClose: () -> Unit): Modifier {
    val frame = LocalFrame.current
    return (if (frame == null) this else Modifier.framed(frame, CARD_WIDTH, onClose).then(this).fillMaxWidth()).rightClick(onClose)
}

/** Drags the frame by what this is on, its title. */
@Composable
fun Modifier.dragsFrame(): Modifier {
    val frame = LocalFrame.current ?: return this
    val windows = LocalWindows.current ?: return this
    return pointerInput(frame) {
        awaitEachGesture {
            val first = awaitPointerEvent()
            val down = first.changes.firstOrNull() ?: return@awaitEachGesture
            // A button in the title takes its own press.
            if (!down.changedToDown() || !first.buttons.isPrimaryPressed) return@awaitEachGesture
            var dragging = false
            while (true) {
                val p = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                if (!p.pressed) break
                if (!dragging && (p.position - down.position).getDistance() < MOUSE_SLOP.toPx()) continue
                // From where it was pressed, so the title stays under the pointer.
                val by = if (dragging) p.positionChange() else p.position - down.position
                dragging = true
                p.consume()
                windows.drag(frame, by.x.toDp().value, by.y.toDp().value)
            }
            if (dragging) windows.dragged(frame)
        }
    }
}

/** A window's ordinary width, and a card's on desktop. */
internal val WINDOW_WIDTH = 480.dp
internal val CARD_WIDTH = 380.dp

/** The most of the screen's height a frame takes. */
private const val TALLEST = 0.8f

private const val OVER_FRAMES = 1_000_000f

private const val LIST_MILLIS = 250L

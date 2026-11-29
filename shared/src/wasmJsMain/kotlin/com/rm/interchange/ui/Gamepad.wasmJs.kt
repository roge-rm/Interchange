package com.rm.interchange.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.input.key.KeyEvent

actual fun KeyEvent.fromGamepad(): Boolean = false

@Composable
actual fun GamepadSticks() {
    val connected = remember { mutableStateOf(browserPad() != null) }
    DisposableEffect(Unit) {
        val listener = watchGamepads { connected.value = browserPad() != null }
        Gamepad.pressFocused = { down -> focusKey("Enter", 13, down) }
        onDispose {
            unwatchGamepads(listener)
            Gamepad.pressFocused = null
            Gamepad.release()
            Gamepad.map?.cancel()
        }
    }
    LaunchedEffect(connected.value) {
        if (!connected.value) {
            Gamepad.release()
            Gamepad.map?.cancel()
            return@LaunchedEffect
        }
        val pressed = BooleanArray(16)
        val repeatAt = LongArray(16)
        var tappedMap = false
        while (true) withFrameMillis { now ->
            val pad = browserPad()
            if (pad == null) {
                if (pressed[0] && !tappedMap) Gamepad.pressFocused?.invoke(false)
                connected.value = false
                return@withFrameMillis
            }
            Gamepad.sticks(axis(pad, 0), axis(pad, 1), axis(pad, 2), button(pad, 6), button(pad, 7))
            for (i in pressed.indices) {
                if (i == 6 || i == 7) continue
                val down = button(pad, i) > 0.5f
                val changed = down != pressed[i]
                pressed[i] = down
                if (changed && i == 0) {
                    if (down) {
                        Gamepad.used()
                        tappedMap = KeyInput.cursorMode
                        if (tappedMap) Gamepad.map?.press() else Gamepad.pressFocused?.invoke(true)
                    } else if (tappedMap) {
                        if (KeyInput.cursorMode) Gamepad.map?.release() else Gamepad.map?.cancel()
                    } else Gamepad.pressFocused?.invoke(false)
                }
                val action = padActions[i] ?: continue
                val repeats = i == 4 || i == 5 || i >= 12
                if (!down || !changed && (!repeats || now < repeatAt[i])) continue
                repeatAt[i] = now + if (changed) 300 else 100
                Gamepad.used()
                if (i >= 12 && !KeyInput.cursorMode) {
                    val (key, code) = arrows[i - 12]
                    focusKey(key, code, true)
                    focusKey(key, code, false)
                } else if (action == KeyAction.Close && !KeyInput.cursorMode && !KeyInput.windowOpen) {
                    KeyInput.focusRoot?.invoke()
                } else KeyInput.pad(action)
            }
        }
    }
}

private val padActions = mapOf(
    1 to KeyAction.Close, 3 to KeyAction.Tools, 4 to KeyAction.ZoomOut, 5 to KeyAction.ZoomIn,
    8 to KeyAction.Map, 9 to KeyAction.Pause, 12 to KeyAction.CursorUp, 13 to KeyAction.CursorDown,
    14 to KeyAction.CursorLeft, 15 to KeyAction.CursorRight,
)

private val arrows = listOf("ArrowUp" to 38, "ArrowDown" to 40, "ArrowLeft" to 37, "ArrowRight" to 39)

private fun browserPad(): JsAny? = js(
    "Array.from(navigator.getGamepads?.() || []).find(pad => pad?.connected && pad.mapping === 'standard') ?? null",
)

private fun button(pad: JsAny, index: Int): Float = js("pad.buttons[index]?.value || 0")
private fun axis(pad: JsAny, index: Int): Float = js("pad.axes[index] || 0")

private fun focusKey(key: String, code: Int, down: Boolean): Unit = js("""{
    let target = document.activeElement;
    while (target?.shadowRoot?.activeElement) target = target.shadowRoot.activeElement;
    if (!target) return;
    const event = new KeyboardEvent(down ? 'keydown' : 'keyup', { key, code: key, bubbles: true, composed: true });
    Object.defineProperty(event, 'keyCode', { get: () => code });
    Object.defineProperty(event, 'which', { get: () => code });
    target.dispatchEvent(event);
}""")

private fun watchGamepads(check: () -> Unit): JsAny = js("""{
    const listener = () => check();
    window.addEventListener('gamepadconnected', listener);
    return listener;
}""")

private fun unwatchGamepads(listener: JsAny): Unit = js("""{
    window.removeEventListener('gamepadconnected', listener);
}""")

package com.rm.interchange.ui

import androidx.compose.foundation.focusable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.Alignment
import androidx.compose.material3.Text
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import com.rm.interchange.platform.Lifecycle
import com.rm.interchange.res.*
import org.jetbrains.compose.resources.stringResource

/**
 * Where key presses go, on the UI thread. Esc closes the top window; with a window open only the actions that are
 * [KeyAction.overWindows] work (see [press]), and the rest go to the game screen's [game], which says whether it used
 * them.
 */
object KeyInput {
    /** Each open window's close, the top one last. */
    private val windows = ArrayList<State<() -> Unit>>()
    /** The game screen's handler, while it shows. */
    var game: ((KeyAction) -> Boolean)? = null
    /** The [KeyAction.held] actions whose keys are down now. */
    val held = HashSet<KeyAction>()
    /**
     * The keys down now with what each did when pressed, to tell a key held from one pressed again, and those whose
     * press was used. By the key alone, as Ctrl can be let go of first.
     */
    private val down = HashMap<String, KeyAction>()
    private val taken = HashSet<String>()
    /** Text fields with focus. Keys do nothing while there's one, but for Esc to leave it or close the window it's in. */
    internal var typing = 0

    val windowOpen get() = windows.isNotEmpty()

    /** Whether the app's outermost box has focus itself, not a button or field in it. */
    internal var rootFocused = false
    /** Gives focus back to the outermost box. */
    internal var focusRoot: (() -> Unit)? = null
    /** Whether the scenario intro shows. It holds time still itself, so pause doesn't work over it. */
    internal var intro = false
    /** Whether the gamepad's A went to the map when pressed. */
    private var tapOnMap = false
    private var tapDown = false

    /** Whether a gamepad's d-pad and A work the map cursor, rather than moving focus and pressing. */
    val cursorMode get() = rootFocused && windows.isEmpty() && game != null && typing == 0

    /** Set while Settings waits for a key to bind, with what to do with it. */
    var capture: ((String) -> Unit)? = null

    /** The key waited for by [capture], before focus or a button can act on it. Esc gives up. */
    fun preview(event: KeyEvent): Boolean {
        val take = capture ?: return false
        val key = KEY_NAMES[event.key] ?: return false
        if (KeyMap.isPad(key) || key in ARROWS && event.fromGamepad()) return false
        if (event.type != KeyEventType.KeyDown) return false
        // Its key up is taken too.
        taken.add(key)
        if (key == "esc") {
            capture = null
            return true
        }
        val name = nameOf(event, key) ?: return true
        if (!reservedKey(name)) {
            capture = null
            take(name)
        }
        return true
    }

    /** [key] with Ctrl (Cmd on a Mac) in front if it's held; null with Alt or the other of the two. */
    private fun nameOf(event: KeyEvent, key: String): String? {
        val command = if (commandIsMeta) event.isMetaPressed else event.isCtrlPressed
        val other = if (commandIsMeta) event.isCtrlPressed else event.isMetaPressed
        if (other || event.isAltPressed) return null
        return if (command) KeyMap.CTRL + key else key
    }

    fun handle(event: KeyEvent): Boolean {
        if (commandIsMeta && event.type == KeyEventType.KeyUp && (event.key == Key.MetaLeft || event.key == Key.MetaRight)) {
            commandUp()
            return false
        }
        var key = KEY_NAMES[event.key] ?: return false
        if (key in ARROWS && event.fromGamepad()) key = KeyMap.PAD + key
        if (key == "pad_a") return tap(event)
        if (event.type == KeyEventType.KeyUp) {
            val action = down.remove(key)
            // Another key may still be down for the same thing.
            if (action != null && action !in down.values) held.remove(action)
            // A key let go of is taken if its press was, so the system doesn't act on it as well, as Esc for back.
            return taken.remove(key)
        }
        if (event.type != KeyEventType.KeyDown) return false
        val name = nameOf(event, key) ?: return false
        val action = KeyMap.action(name) ?: return false
        val pad = KeyMap.isPad(name)
        if (pad) Gamepad.used()
        // The d-pad moves focus, as Compose does with it, unless the map cursor's out.
        val step = action == KeyAction.CursorUp || action == KeyAction.CursorDown || action == KeyAction.CursorLeft || action == KeyAction.CursorRight
        if (step && !cursorMode) return false
        // The arrows move focus while it's off the map, as in the tool bar.
        if (action.held && !rootFocused && key in ARROWS) return false
        val again = down.put(key, action) != null
        // A key held down repeats only for zooming and stepping the cursor.
        if (again && action != KeyAction.ZoomIn && action != KeyAction.ZoomOut && !step) return key in taken
        if (!again && (name == "pad_l2" || name == "pad_r2") && !Gamepad.triggerTurn(name == "pad_r2")) {
            taken.add(key)
            return true
        }
        val used = if (pad && action == KeyAction.Close && windows.isEmpty() && !rootFocused) {
            // B out of the tool bar gives the map back.
            focusRoot?.invoke()
            true
        } else press(action)
        if (used) taken.add(key) else taken.remove(key)
        return used
    }

    /** Cmd was let go of: a Mac browser doesn't say when a key pressed with it is, so every key counts as up. */
    internal fun commandUp() {
        held.clear()
        down.clear()
        taken.clear()
    }

    /** A gamepad's A: a tap at the cursor while it's out, otherwise a press of what has focus. */
    private fun tap(event: KeyEvent): Boolean {
        if (event.type == KeyEventType.KeyDown) {
            if (tapDown) return true
            tapDown = true
            tapOnMap = cursorMode
            if (tapOnMap) Gamepad.map?.press() else Gamepad.pressFocused?.invoke(true)
            return true
        }
        if (event.type != KeyEventType.KeyUp) return false
        if (!tapDown) return true
        tapDown = false
        // A window opened while A was down covers the map, so the press is dropped.
        if (tapOnMap) { if (cursorMode) Gamepad.map?.release() else Gamepad.map?.cancel() }
        else Gamepad.pressFocused?.invoke(false)
        tapOnMap = false
        return true
    }

    /** An action from a gamepad's stick or trigger. */
    fun pad(action: KeyAction): Boolean = press(action)

    private fun press(action: KeyAction): Boolean {
        if (typing > 0 && action != KeyAction.Close) return false
        if (typing > 0 && windows.isEmpty()) {
            // Out of a field in a window beside the map, which gets the keys back. The next press closes the window.
            val leave = focusRoot ?: return false
            leave()
            return true
        }
        if (action == KeyAction.Close && windows.isNotEmpty()) {
            windows.last().value()
            return true
        }
        if (action == KeyAction.FullScreen) {
            val window = Lifecycle.window ?: return false
            window.fullScreen = !window.fullScreen
            return true
        }
        if (windows.isNotEmpty() && (!action.overWindows || action == KeyAction.Pause && intro)) return false
        val g = game ?: return false
        if (action.held) {
            held.add(action)
            return true
        }
        return g(action)
    }

    /** Lets go of every key, as when focus goes elsewhere. */
    fun release() {
        held.clear()
        down.clear()
        taken.clear()
        tapDown = false
        if (tapOnMap) Gamepad.map?.cancel()
        tapOnMap = false
    }

    internal fun opened(close: State<() -> Unit>) { windows.add(close) }
    internal fun closed(close: State<() -> Unit>) { windows.remove(close) }
}

/** Closes the window with Esc, while it shows. Called by [Window]. */
@Composable
internal fun ClosesWithEsc(onClose: () -> Unit) {
    val close = rememberUpdatedState(onClose)
    DisposableEffect(close) {
        KeyInput.opened(close)
        onDispose { KeyInput.closed(close) }
    }
}

/** Takes the keys for [KeyInput], keeping focus here or in what's inside, for the app's outermost box. */
@Composable
fun Modifier.gameKeys(): Modifier {
    val focus = remember { FocusRequester() }
    var inside by remember { mutableStateOf(false) }
    LaunchedEffect(inside) {
        if (!inside) {
            KeyInput.release()
            runCatching { focus.requestFocus() }
        }
    }
    DisposableEffect(focus) {
        val back = { runCatching { focus.requestFocus() }; Unit }
        KeyInput.focusRoot = back
        onDispose { if (KeyInput.focusRoot === back) KeyInput.focusRoot = null }
    }
    GamepadSticks()
    return this
        .hidesCursor()
        .keysAfterClick()
        .onPreviewKeyEvent { KeyInput.preview(it) }
        .onKeyEvent { KeyInput.handle(it) }
        .focusRequester(focus)
        .onFocusChanged {
            inside = it.hasFocus
            KeyInput.rootFocused = it.isFocused
        }
        .focusable()
}

/**
 * Gives the keys back to the map once the mouse is let go of, so space pauses rather than pressing the button clicked
 * last. A text field keeps them, and so does a window that blocks the map.
 */
private fun Modifier.keysAfterClick(): Modifier = pointerInput(Unit) {
    awaitPointerEventScope {
        while (true) {
            val e = awaitPointerEvent(PointerEventPass.Initial)
            if (e.type != PointerEventType.Release || e.changes.none { it.type == PointerType.Mouse }) continue
            awaitPointerEvent(PointerEventPass.Final)
            if (KeyInput.typing == 0 && !KeyInput.windowOpen && !Gamepad.shown.value) KeyInput.focusRoot?.invoke()
        }
    }
}

/** Hides the gamepad's cursor when the screen's touched or a mouse moves or presses. */
private fun Modifier.hidesCursor(): Modifier = pointerInput(Unit) {
    awaitPointerEventScope {
        while (true) {
            val e = awaitPointerEvent(PointerEventPass.Initial)
            if (!Gamepad.shown.value) continue
            if (e.type == PointerEventType.Press || e.type == PointerEventType.Scroll ||
                e.type == PointerEventType.Move && e.changes.any { it.type == PointerType.Mouse }
            ) Gamepad.hide()
        }
    }
}

/** Marks a text field, so keys do nothing while it has focus. */
@Composable
fun Modifier.typing(): Modifier {
    val focused = remember { booleanArrayOf(false) }
    DisposableEffect(Unit) {
        onDispose {
            if (focused[0]) KeyInput.typing--
            focused[0] = false
        }
    }
    return onFocusChanged {
        if (it.isFocused != focused[0]) {
            focused[0] = it.isFocused
            KeyInput.typing += if (it.isFocused) 1 else -1
        }
    }
}

private val ARROWS = setOf("up", "down", "left", "right")

/** The name [KeyMap] knows a key by. */
private val KEY_NAMES: Map<Key, String> by lazy {
    val letters = listOf(
        Key.A, Key.B, Key.C, Key.D, Key.E, Key.F, Key.G, Key.H, Key.I, Key.J, Key.K, Key.L, Key.M,
        Key.N, Key.O, Key.P, Key.Q, Key.R, Key.S, Key.T, Key.U, Key.V, Key.W, Key.X, Key.Y, Key.Z,
    )
    val digits = listOf(Key.Zero, Key.One, Key.Two, Key.Three, Key.Four, Key.Five, Key.Six, Key.Seven, Key.Eight, Key.Nine)
    val pad = listOf(Key.NumPad0, Key.NumPad1, Key.NumPad2, Key.NumPad3, Key.NumPad4, Key.NumPad5, Key.NumPad6, Key.NumPad7, Key.NumPad8, Key.NumPad9)
    buildMap {
        letters.forEachIndexed { i, k -> put(k, ('a' + i).toString()) }
        digits.forEachIndexed { i, k -> put(k, i.toString()) }
        pad.forEachIndexed { i, k -> put(k, i.toString()) }
        put(Key.Spacebar, "space")
        put(Key.Escape, "esc")
        put(Key.Delete, "delete")
        put(Key.Backspace, "backspace")
        put(Key.Plus, "plus")
        put(Key.NumPadAdd, "plus")
        put(Key.Equals, "equals")
        put(Key.Minus, "minus")
        put(Key.NumPadSubtract, "minus")
        val functions = listOf(Key.F1, Key.F2, Key.F3, Key.F4, Key.F5, Key.F6, Key.F7, Key.F8, Key.F9, Key.F10, Key.F11, Key.F12)
        functions.forEachIndexed { i, k -> put(k, "f${i + 1}") }
        put(Key.Tab, "tab")
        put(Key.Enter, "enter")
        put(Key.Comma, "comma")
        put(Key.Period, "period")
        put(Key.Slash, "slash")
        put(Key.Semicolon, "semicolon")
        put(Key.Apostrophe, "quote")
        put(Key.LeftBracket, "leftbracket")
        put(Key.RightBracket, "rightbracket")
        put(Key.Backslash, "backslash")
        put(Key.Grave, "grave")
        put(Key.MoveHome, "home")
        put(Key.MoveEnd, "end")
        put(Key.PageUp, "pageup")
        put(Key.PageDown, "pagedown")
        put(Key.Insert, "insert")
        put(Key.DirectionUp, "up")
        put(Key.DirectionDown, "down")
        put(Key.DirectionLeft, "left")
        put(Key.DirectionRight, "right")
        put(Key.ButtonA, "pad_a")
        put(Key.ButtonB, "pad_b")
        put(Key.ButtonY, "pad_y")
        put(Key.ButtonStart, "pad_start")
        put(Key.ButtonSelect, "pad_select")
        put(Key.ButtonL1, "pad_l1")
        put(Key.ButtonR1, "pad_r1")
        put(Key.ButtonL2, "pad_l2")
        put(Key.ButtonR2, "pad_r2")
    }
}

/** A key's name as printed on it. */
@Composable
fun keyLabel(name: String): String = if (name.startsWith(KeyMap.CTRL)) {
    (if (commandIsMeta) "Cmd+" else "Ctrl+") + keyLabel(name.removePrefix(KeyMap.CTRL))
} else when (name) {
    "space" -> stringResource(Res.string.key_space)
    "esc" -> stringResource(Res.string.key_esc)
    "delete" -> stringResource(Res.string.key_delete)
    "backspace" -> stringResource(Res.string.key_backspace)
    "plus" -> "+"
    "equals" -> "="
    "minus" -> "-"
    "up" -> "↑"
    "down" -> "↓"
    "left" -> "←"
    "right" -> "→"
    "comma" -> ","
    "period" -> "."
    "slash" -> "/"
    "semicolon" -> ";"
    "quote" -> "'"
    "leftbracket" -> "["
    "rightbracket" -> "]"
    "backslash" -> "\\"
    "grave" -> "`"
    "tab", "enter", "home", "end", "insert" -> name.replaceFirstChar { it.uppercase() }
    "pageup" -> "Page up"
    "pagedown" -> "Page down"
    "pad_start" -> stringResource(Res.string.pad_start)
    "pad_select" -> stringResource(Res.string.pad_select)
    "pad_up", "pad_down", "pad_left", "pad_right" -> stringResource(Res.string.pad_dpad)
    else -> name.removePrefix(KeyMap.PAD).uppercase()
}

/** An action's title, with its speed. */
@Composable
private fun actionTitle(action: KeyAction): String =
    stringResource(action.title) + if (action.speed >= 0) " ${SPEEDS[action.speed]}×" else ""

/**
 * Every action and its keys, a row each, actions of the same title on one row: the keyboard's, or with [pad] the
 * gamepad's, with its sticks.
 */
@Composable
fun KeyList(pad: Boolean = false) {
    val desktop = desktopUi()
    for ((title, actions) in KeyAction.entries.groupBy { it.title }) {
        if (!pad && actions.first() == KeyAction.FullScreen && Lifecycle.window == null) continue
        val keys = actions.filter { desktop || !it.desktop }.flatMap { KeyMap.keysOf(it) }.filter { KeyMap.isPad(it) == pad }.map { keyLabel(it) }.distinct()
        if (keys.isEmpty()) continue
        InfoRow(stringResource(title), keys.joinToString("  "))
    }
    if (pad) {
        InfoRow(stringResource(Res.string.key_cursor), stringResource(Res.string.pad_left_stick))
        InfoRow(stringResource(Res.string.key_turn), stringResource(Res.string.pad_right_stick))
    }
}

/**
 * The keyboard's keys, a button each: pressing one waits for the key to put in its place. A key something else has
 * asks whether to swap them. [changed] saves the change.
 */
@Composable
fun KeyEditor(changed: () -> Unit) {
    val c = LocalColors.current
    // The action and key being replaced, null for one with no key; and the key pressed for it, if another has it.
    var waiting by remember { mutableStateOf<Pair<KeyAction, String?>?>(null) }
    var clash by remember { mutableStateOf<String?>(null) }
    DisposableEffect(Unit) { onDispose { KeyInput.capture = null } }
    fun bind(at: Pair<KeyAction, String?>, name: String) {
        KeyMap.bindings = KeyMap.bindings.bind(at.first, at.second, name)
        waiting = null
        clash = null
        changed()
    }
    fun ask(at: Pair<KeyAction, String?>) {
        waiting = at
        clash = null
        KeyInput.capture = { name ->
            val owner = KeyMap.action(name)
            when {
                owner == null || owner == at.first -> bind(at, name)
                else -> clash = name
            }
        }
    }
    fun cancel() {
        KeyInput.capture = null
        waiting = null
        clash = null
    }
    for (action in KeyAction.entries) {
        if (action != KeyAction.Close && !action.rebindable) continue
        if (action == KeyAction.FullScreen && Lifecycle.window == null) continue
        val keys = KeyMap.keysOf(action).filter { !KeyMap.isPad(it) }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(actionTitle(action), color = c.text, style = KitType.ListLine, modifier = Modifier.weight(1f))
            if (action == KeyAction.Close) Text(keys.map { keyLabel(it) }.joinToString("  "), color = c.textDim, style = KitType.ListLine)
            else for (key in keys.ifEmpty { listOf(null) }) {
                val on = waiting?.first == action && waiting?.second == key && KeyInput.capture != null
                ActionButton(if (on) stringResource(Res.string.key_press) else key?.let { keyLabel(it) } ?: "—", lit = on) {
                    ask(action to key)
                }
            }
        }
        val name = clash
        val at = waiting
        if (name != null && at?.first == action) KeyMap.action(name)?.let { owner ->
            Text(stringResource(Res.string.key_used, keyLabel(name), actionTitle(owner)), color = c.warn, style = KitType.Dim)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ActionButton(stringResource(Res.string.key_swap), strong = true) { bind(at, name) }
                ActionButton(stringResource(Res.string.cancel)) { cancel() }
            }
        }
    }
    ActionButton(stringResource(Res.string.keys_reset), enabled = KeyMap.bindings.changed.isNotEmpty()) {
        cancel()
        KeyMap.bindings = KeyBindings()
        changed()
    }
}

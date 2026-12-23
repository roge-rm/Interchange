package com.rm.interchange.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.rm.interchange.res.*
import org.jetbrains.compose.resources.StringResource

/**
 * What a key does. Actions with the same [title] share a row in the key list. [group] is the tool group a key picks;
 * [held] actions keep going while the key's down, and [desktop] ones are only there on desktop.
 */
enum class KeyAction(val title: StringResource, val group: ToolGroup? = null, val held: Boolean = false, val speed: Int = -1, val desktop: Boolean = false) {
    Pause(Res.string.key_pause),
    Speed1(Res.string.speed, speed = 0),
    Speed2(Res.string.speed, speed = 1),
    Speed3(Res.string.speed, speed = 2),
    Speed4(Res.string.speed, speed = 3),
    Speed5(Res.string.speed, speed = 4, desktop = true),
    Speed6(Res.string.speed, speed = 5, desktop = true),
    RunUntil(Res.string.run_until, desktop = true),
    Close(Res.string.key_close),
    ZoomIn(Res.string.map_zoom_in),
    ZoomOut(Res.string.map_zoom_out),
    TurnLeft(Res.string.turn_left),
    TurnRight(Res.string.turn_right),
    PanUp(Res.string.key_pan_up, held = true),
    PanDown(Res.string.key_pan_down, held = true),
    PanLeft(Res.string.key_pan_left, held = true),
    PanRight(Res.string.key_pan_right, held = true),
    Map(Res.string.overview_map),
    Finances(Res.string.finances),
    Overlays(Res.string.overlays),
    Minimap(Res.string.minimap),
    Vehicles(Res.string.vehicles),
    Industries(Res.string.industries),
    Companies(Res.string.companies),
    Attention(Res.string.attention),
    Follow(Res.string.follow_vehicle),
    Save(Res.string.save),
    FullScreen(Res.string.full_screen),
    Inspect(Res.string.group_inspect, ToolGroup.Inspect),
    Rail(Res.string.group_rail, ToolGroup.Rail),
    Road(Res.string.group_road, ToolGroup.Road),
    Water(Res.string.group_water, ToolGroup.Water),
    Air(Res.string.group_air, ToolGroup.Air),
    Land(Res.string.group_land, ToolGroup.Land),
    Towns(Res.string.group_towns, ToolGroup.Towns),
    Industry(Res.string.group_industry, ToolGroup.Industry),
    Remove(Res.string.tool_remove),
    /** A gamepad's A: a tap at the cursor, or held while the cursor moves, a drag. */
    Tap(Res.string.key_tap),
    CursorUp(Res.string.key_cursor),
    CursorDown(Res.string.key_cursor),
    CursorLeft(Res.string.key_cursor),
    CursorRight(Res.string.key_cursor),
    /** Moves focus into the tool bar, for the d-pad. */
    Tools(Res.string.key_tools),
    ;

    /** Whether it still works with a window open. */
    val overWindows get() = this == Pause || speed >= 0 || this == Close || this == FullScreen

    /** Whether its key can be changed. Esc stays with [Close], as it also cancels a change. */
    val rebindable get() = this != Close && this != Tap && this != Tools &&
        this != CursorUp && this != CursorDown && this != CursorLeft && this != CursorRight
}

/**
 * The keys, by name: lower case letters and digits, f1 to f12, and names such as space, esc, plus and up, with ctrl+
 * in front for a key held with Ctrl (Cmd on a Mac). A gamepad's start with pad_: its buttons, its shoulders l1 and r1,
 * its triggers l2 and r2 and its d-pad. A tool group's key picks the tool last used in it, and pressed again goes on to
 * the group's next tool.
 */
object KeyMap {
    val DEFAULT: List<Pair<String, KeyAction>> = listOf(
        "space" to KeyAction.Pause,
        "1" to KeyAction.Speed1, "2" to KeyAction.Speed2, "3" to KeyAction.Speed3, "4" to KeyAction.Speed4,
        "5" to KeyAction.Speed5, "6" to KeyAction.Speed6, "g" to KeyAction.RunUntil,
        "esc" to KeyAction.Close,
        "plus" to KeyAction.ZoomIn, "equals" to KeyAction.ZoomIn, "minus" to KeyAction.ZoomOut,
        "q" to KeyAction.TurnLeft, "e" to KeyAction.TurnRight,
        "w" to KeyAction.PanUp, "s" to KeyAction.PanDown, "a" to KeyAction.PanLeft, "d" to KeyAction.PanRight,
        "up" to KeyAction.PanUp, "down" to KeyAction.PanDown, "left" to KeyAction.PanLeft, "right" to KeyAction.PanRight,
        "m" to KeyAction.Map, "f" to KeyAction.Finances, "v" to KeyAction.Overlays, "k" to KeyAction.Minimap,
        "h" to KeyAction.Vehicles, "u" to KeyAction.Industries, "c" to KeyAction.Companies, "j" to KeyAction.Attention, "y" to KeyAction.Follow,
        "ctrl+s" to KeyAction.Save, "f11" to KeyAction.FullScreen,
        "i" to KeyAction.Inspect, "r" to KeyAction.Rail, "o" to KeyAction.Road, "b" to KeyAction.Water,
        "p" to KeyAction.Air, "l" to KeyAction.Land, "t" to KeyAction.Towns, "n" to KeyAction.Industry,
        "x" to KeyAction.Remove, "delete" to KeyAction.Remove, "backspace" to KeyAction.Remove,
        "pad_a" to KeyAction.Tap, "pad_b" to KeyAction.Close, "pad_y" to KeyAction.Tools,
        "pad_start" to KeyAction.Pause, "pad_select" to KeyAction.Map,
        "pad_l1" to KeyAction.ZoomOut, "pad_r1" to KeyAction.ZoomIn, "pad_l2" to KeyAction.TurnLeft, "pad_r2" to KeyAction.TurnRight,
        "pad_up" to KeyAction.CursorUp, "pad_down" to KeyAction.CursorDown, "pad_left" to KeyAction.CursorLeft, "pad_right" to KeyAction.CursorRight,
    )

    /** Whether [name] is a gamepad's. */
    fun isPad(name: String) = name.startsWith(PAD)

    const val PAD = "pad_"
    const val CTRL = "ctrl+"

    /** The keys in use: the defaults with the player's changes. */
    var bindings by mutableStateOf(KeyBindings())

    fun action(name: String): KeyAction? = bindings.action(name)

    fun keysOf(action: KeyAction): List<String> = bindings.keysOf(action)
}

/**
 * The default keys with [changed] in place of the keyboard keys of the actions there. One key has one action. A
 * gamepad's buttons don't change.
 */
data class KeyBindings(val changed: Map<KeyAction, List<String>> = emptyMap()) {
    private val byAction: Map<KeyAction, List<String>>
    private val byName: Map<String, KeyAction>

    init {
        // A changed key is taken off whatever has it by default.
        val claimed = changed.values.flatten().toHashSet()
        byAction = KeyAction.entries.associateWith { a ->
            val own = defaults(a)
            val keyboard = changed[a] ?: own.filter { !KeyMap.isPad(it) && it !in claimed }
            keyboard + own.filter { KeyMap.isPad(it) }
        }
        byName = buildMap { for ((a, list) in byAction) for (k in list) put(k, a) }
    }

    fun action(name: String): KeyAction? = byName[name]

    fun keysOf(action: KeyAction): List<String> = byAction.getValue(action)

    /**
     * [name] given to [action] in place of [old], or added when [old] is null. An action that had [name] gets [old]
     * for it, so the two swap.
     */
    fun bind(action: KeyAction, old: String?, name: String): KeyBindings {
        if (old == name) return this
        val owner = action(name)
        val mine = keysOf(action).filter { !KeyMap.isPad(it) }.toMutableList()
        mine.remove(name)
        val at = mine.indexOf(old)
        if (at < 0) mine.add(name) else mine[at] = name
        val next = HashMap(changed)
        next[action] = mine.distinct()
        if (owner != null && owner != action) {
            val theirs = keysOf(owner).filter { !KeyMap.isPad(it) }
            next[owner] = theirs.mapNotNull { if (it == name) old else it }.distinct()
        }
        // What matches the defaults isn't kept.
        next.entries.removeAll { (a, list) -> list == defaults(a).filter { !KeyMap.isPad(it) } }
        return KeyBindings(next)
    }

    /** The changes as one line for the settings file: action=key,key;... */
    fun write(): String = changed.entries.sortedBy { it.key.ordinal }.joinToString(";") { (a, list) -> "${a.name}=${list.joinToString(",")}" }

    companion object {
        private fun defaults(action: KeyAction) = KeyMap.DEFAULT.filter { it.second == action }.map { it.first }

        /** What [write] gave; anything it doesn't know is left out, and a key given twice stays with the first. */
        fun parse(text: String): KeyBindings {
            val changed = HashMap<KeyAction, List<String>>()
            val used = HashSet<String>()
            for (part in text.split(";")) {
                val (name, list) = part.split("=", limit = 2).takeIf { it.size == 2 } ?: continue
                val action = KeyAction.entries.firstOrNull { it.name == name && it.rebindable } ?: continue
                changed[action] = list.split(",").filter { it.isNotEmpty() && it != "esc" && !KeyMap.isPad(it) && used.add(it) }
            }
            return KeyBindings(changed)
        }
    }
}

/**
 * The tool a group's key picks: the group's tool last used if it's not in use, or the next ready one after the one
 * in use. Null if the group isn't there, as the editor's groups outside it.
 */
fun keyTool(current: Tool, group: ToolGroup, editor: Boolean, last: Tool?): Tool? {
    if (group.editorOnly && !editor) return null
    val tools = Tool.of(group, editor).filter { it.ready(editor) }
    if (tools.isEmpty()) return null
    val at = tools.indexOf(current)
    if (at >= 0) return tools[(at + 1) % tools.size]
    return last?.takeIf { it in tools } ?: tools.first()
}

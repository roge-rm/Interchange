package com.rm.interchange.ui

import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class KeyMapTest {
    @Test
    fun noKeyDoesTwoThings() {
        val names = KeyMap.DEFAULT.map { it.first }
        assertEquals(names.size, names.toSet().size, "keys used twice: ${names.groupBy { it }.filter { it.value.size > 1 }.keys}")
    }

    @Test
    fun everyActionHasAKey() {
        for (a in KeyAction.entries) assertTrue(KeyMap.keysOf(a).isNotEmpty(), "$a has no key")
    }

    @Test
    fun everyGroupHasAKey() {
        for (g in ToolGroup.entries) assertNotNull(KeyAction.entries.firstOrNull { it.group == g }, "$g has no key")
    }

    @Test
    fun speedKeysCoverEverySpeed() {
        assertEquals(SPEEDS.indices.toSet(), KeyAction.entries.filter { it.speed >= 0 }.map { it.speed }.toSet())
    }

    @Test
    fun everyToolIsReachable() {
        for (editor in listOf(false, true)) {
            val reached = HashSet<Tool>()
            for (action in KeyAction.entries) {
                val g = action.group ?: continue
                // Pressed over and over from the inspect tool, as many times as there are tools.
                var tool = Tool.Inspect
                repeat(Tool.entries.size + 1) {
                    val next = keyTool(tool, g, editor, null) ?: return@repeat
                    tool = next
                    reached += tool
                }
            }
            if (KeyMap.keysOf(KeyAction.Remove).isNotEmpty()) reached += Tool.Remove
            val wanted = Tool.entries.filter { it.ready(editor) && (editor || !it.editorOnly) }
            for (t in wanted) assertTrue(t in reached, "$t can't be reached by keys, editor $editor")
        }
    }

    @Test
    fun editorGroupsAreOutsideTheEditor() {
        assertNull(keyTool(Tool.Inspect, ToolGroup.Towns, editor = false, last = null))
        assertEquals(Tool.PlaceTown, keyTool(Tool.Inspect, ToolGroup.Towns, editor = true, last = null))
    }

    @Test
    fun groupKeyOpensTheToolLastUsed() {
        assertEquals(Tool.Signals, keyTool(Tool.Inspect, ToolGroup.Rail, editor = false, last = Tool.Signals))
        // Pressed again it goes on to the next.
        assertEquals(Tool.Station, keyTool(Tool.Signals, ToolGroup.Rail, editor = false, last = Tool.Signals))
    }

    @Test
    fun keysThatWorkOverWindows() {
        assertTrue(KeyAction.Pause.overWindows)
        assertTrue(KeyAction.Close.overWindows)
        assertTrue(!KeyAction.Rail.overWindows)
        assertTrue(!KeyAction.PanUp.overWindows)
    }

    @Test
    fun defaultsPanAndSave() {
        val d = KeyBindings()
        for (k in listOf("w", "up")) assertEquals(KeyAction.PanUp, d.action(k))
        assertEquals(KeyAction.PanLeft, d.action("a"))
        assertEquals(KeyAction.Water, d.action("b"))
        assertEquals(KeyAction.Air, d.action("p"))
        assertEquals(KeyAction.Save, d.action("ctrl+s"))
        assertEquals(KeyAction.PanDown, d.action("s"))
        assertEquals(KeyAction.FullScreen, d.action("f11"))
        assertNull(d.action("ctrl+w"))
    }

    @Test
    fun aFreeKeyTakesTheOldOnesPlace() {
        val b = KeyBindings().bind(KeyAction.Rail, "r", "z")
        assertEquals(KeyAction.Rail, b.action("z"))
        assertNull(b.action("r"))
        assertEquals(listOf("z"), b.keysOf(KeyAction.Rail))
        // The other keys of an action with more than one stay.
        val pan = KeyBindings().bind(KeyAction.PanUp, "w", "z")
        assertEquals(listOf("z", "up"), pan.keysOf(KeyAction.PanUp))
    }

    @Test
    fun aKeyInUseSwaps() {
        val b = KeyBindings().bind(KeyAction.Rail, "r", "o")
        assertEquals(KeyAction.Rail, b.action("o"))
        assertEquals(KeyAction.Road, b.action("r"))
        assertEquals(KeyBindings(), b.bind(KeyAction.Rail, "o", "r"), "swapping back is the defaults")
    }

    @Test
    fun oneKeyHasOneAction() {
        var b = KeyBindings()
        for ((action, key) in listOf(KeyAction.Save to "r", KeyAction.PanLeft to "ctrl+s", KeyAction.Vehicles to "w", KeyAction.Rail to "a")) {
            b = b.bind(action, b.keysOf(action).firstOrNull(), key)
            val names = KeyAction.entries.flatMap { b.keysOf(it) }
            assertEquals(names.size, names.toSet().size, "after $key for $action")
        }
    }

    @Test
    fun gamepadButtonsStayThroughAChange() {
        val b = KeyBindings().bind(KeyAction.ZoomIn, "plus", "k")
        assertTrue("pad_r1" in b.keysOf(KeyAction.ZoomIn))
    }

    @Test
    fun bindingsAreSavedAndRead() {
        val b = KeyBindings().bind(KeyAction.Rail, "r", "o").bind(KeyAction.Save, "ctrl+s", "f5").bind(KeyAction.PanUp, "w", "equals")
        val read = KeyBindings.parse(b.write())
        assertEquals(b, read)
        for (a in KeyAction.entries) assertEquals(b.keysOf(a), read.keysOf(a), "$a")
        assertEquals("", KeyBindings().write())
        assertEquals(KeyBindings(), KeyBindings.parse(""))
    }

    @Test
    fun badLinesAreLeftOut() {
        val b = KeyBindings.parse("Nothing=k;Close=k;Rail=esc,pad_a,j;Road=j;junk")
        assertEquals(listOf("j"), b.keysOf(KeyAction.Rail))
        assertEquals(KeyAction.Close, b.action("esc"))
        assertTrue(b.keysOf(KeyAction.Road).isEmpty())
    }

    @Test
    fun aNewDefaultGivesWayToTheSavedKey() {
        val b = KeyBindings.parse("Rail=w")
        assertEquals(KeyAction.Rail, b.action("w"))
        assertEquals(listOf("up"), b.keysOf(KeyAction.PanUp))
    }

    @Test
    fun desktopNeedsRoom() {
        assertTrue(!isDesktop(999.dp, 700.dp))
        assertTrue(!isDesktop(1200.dp, 599.dp))
    }

    @Test
    fun escLeavesAFieldBesideTheMap() {
        var left = 0
        KeyInput.focusRoot = { left++; KeyInput.typing = 0 }
        try {
            KeyInput.typing = 1
            assertTrue(!KeyInput.pad(KeyAction.Pause))
            assertEquals(0, left)
            assertTrue(KeyInput.pad(KeyAction.Close))
            assertEquals(1, left)
        } finally {
            KeyInput.focusRoot = null
            KeyInput.typing = 0
        }
    }

    @Test
    fun escClosesAWindowFromItsField() {
        var closed = 0
        var left = 0
        val close = androidx.compose.runtime.mutableStateOf<() -> Unit>({ closed++ })
        KeyInput.focusRoot = { left++ }
        KeyInput.opened(close)
        KeyInput.typing = 1
        try {
            assertTrue(!KeyInput.pad(KeyAction.Pause))
            assertEquals(0, closed)
            assertTrue(KeyInput.pad(KeyAction.Close))
            assertEquals(1, closed)
            assertEquals(0, left)
        } finally {
            KeyInput.closed(close)
            KeyInput.focusRoot = null
            KeyInput.typing = 0
        }
    }
}

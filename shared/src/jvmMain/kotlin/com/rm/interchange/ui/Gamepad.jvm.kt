package com.rm.interchange.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.input.key.KeyEvent
import com.rm.interchange.platform.DesktopGlfw
import java.awt.KeyboardFocusManager
import java.awt.event.KeyEvent as AwtKey
import kotlinx.coroutines.delay
import org.lwjgl.glfw.GLFW
import org.lwjgl.glfw.GLFWGamepadState

actual fun KeyEvent.fromGamepad(): Boolean = false

@Composable
actual fun GamepadSticks() {
    LaunchedEffect(Unit) {
        if (!DesktopGlfw.available) return@LaunchedEffect
        GLFWGamepadState.calloc().use { state ->
            val pad = DesktopPad()
            try {
                while (true) {
                    GLFW.glfwPollEvents()
                    val active = KeyboardFocusManager.getCurrentKeyboardFocusManager().activeWindow != null
                    val id = if (active) (GLFW.GLFW_JOYSTICK_1..GLFW.GLFW_JOYSTICK_LAST)
                        .firstOrNull(GLFW::glfwJoystickIsGamepad) else null
                    if (id != null && GLFW.glfwGetGamepadState(id, state)) {
                        pad.update(state)
                        delay(16)
                    } else {
                        pad.disconnect()
                        delay(100)
                    }
                }
            } finally {
                pad.disconnect()
            }
        }
    }
}

private class DesktopPad {
    private val held = BooleanArray(GLFW.GLFW_GAMEPAD_BUTTON_LAST + 1)
    private val repeats = Array(held.size) { KeyRepeat(350, 100) }
    private var seen = false
    private var mapTap = false

    fun update(state: GLFWGamepadState) {
        seen = true
        Gamepad.sticks(state.axes(0), state.axes(1), state.axes(2), (state.axes(4) + 1) / 2, (state.axes(5) + 1) / 2)
        val now = System.currentTimeMillis()
        for (i in held.indices) {
            val down = state.buttons(i).toInt() == GLFW.GLFW_PRESS
            if (down != held[i]) {
                held[i] = down
                if (down) repeats[i].start(now) else repeats[i].stop()
                button(i, down)
            } else if (down && i in repeating && repeats[i].due(now)) {
                button(i, true)
            }
        }
    }

    fun disconnect() {
        if (!seen) return
        seen = false
        if (mapTap) Gamepad.map?.cancel()
        mapTap = false
        for (i in held.indices) {
            if (held[i] && i in arrows) arrow(arrows.getValue(i).second, false)
            held[i] = false
            repeats[i].stop()
        }
        Gamepad.release()
    }

    private fun button(i: Int, down: Boolean) {
        when (i) {
            GLFW.GLFW_GAMEPAD_BUTTON_A -> {
                if (down) {
                    mapTap = KeyInput.cursorMode
                    if (mapTap) {
                        Gamepad.used()
                        Gamepad.map?.press()
                    } else arrow(AwtKey.VK_ENTER, true)
                } else {
                    if (mapTap) {
                        if (KeyInput.cursorMode) Gamepad.map?.release() else Gamepad.map?.cancel()
                    } else arrow(AwtKey.VK_ENTER, false)
                    mapTap = false
                }
            }
            in arrows -> {
                val (action, code) = arrows.getValue(i)
                if (KeyInput.cursorMode) {
                    if (down) {
                        Gamepad.used()
                        KeyInput.pad(action)
                    }
                } else arrow(code, down)
            }
            else -> if (down) actions[i]?.let(KeyInput::pad)
        }
    }

    private fun arrow(code: Int, down: Boolean) {
        val target = KeyboardFocusManager.getCurrentKeyboardFocusManager().focusOwner ?: return
        val id = if (down) AwtKey.KEY_PRESSED else AwtKey.KEY_RELEASED
        target.dispatchEvent(AwtKey(target, id, System.currentTimeMillis(), 0, code, AwtKey.CHAR_UNDEFINED))
    }

    private val actions = mapOf(
        GLFW.GLFW_GAMEPAD_BUTTON_B to KeyAction.Close,
        GLFW.GLFW_GAMEPAD_BUTTON_Y to KeyAction.Tools,
        GLFW.GLFW_GAMEPAD_BUTTON_START to KeyAction.Pause,
        GLFW.GLFW_GAMEPAD_BUTTON_BACK to KeyAction.Map,
        GLFW.GLFW_GAMEPAD_BUTTON_LEFT_BUMPER to KeyAction.ZoomOut,
        GLFW.GLFW_GAMEPAD_BUTTON_RIGHT_BUMPER to KeyAction.ZoomIn,
    )
    private val arrows = mapOf(
        GLFW.GLFW_GAMEPAD_BUTTON_DPAD_UP to (KeyAction.CursorUp to AwtKey.VK_UP),
        GLFW.GLFW_GAMEPAD_BUTTON_DPAD_DOWN to (KeyAction.CursorDown to AwtKey.VK_DOWN),
        GLFW.GLFW_GAMEPAD_BUTTON_DPAD_LEFT to (KeyAction.CursorLeft to AwtKey.VK_LEFT),
        GLFW.GLFW_GAMEPAD_BUTTON_DPAD_RIGHT to (KeyAction.CursorRight to AwtKey.VK_RIGHT),
    )
    private val repeating = arrows.keys + listOf(GLFW.GLFW_GAMEPAD_BUTTON_LEFT_BUMPER, GLFW.GLFW_GAMEPAD_BUTTON_RIGHT_BUMPER)
}

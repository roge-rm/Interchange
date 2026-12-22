package com.rm.interchange.desktop

import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.WindowState
import com.rm.interchange.platform.files
import java.awt.GraphicsEnvironment
import java.awt.Rectangle

/** Where the window was, kept in a file of its own: its size and position when floating, maximised and full screen. */
internal data class WindowPlace(
    val x: Int? = null, val y: Int? = null, val width: Int = 1280, val height: Int = 800,
    val maximised: Boolean = false, val fullScreen: Boolean = false,
) {
    fun state(): WindowState {
        val screens = GraphicsEnvironment.getLocalGraphicsEnvironment().screenDevices.map { it.defaultConfiguration.bounds }
        // It goes back where it was only if enough of its title bar would be on a screen to drag it by.
        val there = x != null && y != null && screens.any {
            val seen = it.intersection(Rectangle(x, y, width, TITLE))
            seen.width >= GRAB && seen.height >= TITLE / 2
        }
        val screen = screens.firstOrNull()
        val size = if (there || screen == null) DpSize(width.dp, height.dp) else DpSize(minOf(width, screen.width).dp, minOf(height, screen.height).dp)
        return WindowState(
            placement = if (fullScreen) WindowPlacement.Fullscreen else if (maximised) WindowPlacement.Maximized else WindowPlacement.Floating,
            position = if (there) WindowPosition(x!!.dp, y!!.dp) else WindowPosition.PlatformDefault,
            size = size,
        )
    }

    /** This with what [state] shows now. */
    fun after(state: WindowState): WindowPlace = when (state.placement) {
        WindowPlacement.Fullscreen -> copy(fullScreen = true)
        WindowPlacement.Maximized -> copy(maximised = true, fullScreen = false)
        WindowPlacement.Floating -> {
            val at = state.position as? WindowPosition.Absolute
            val size = state.size.takeIf { it.width.value >= 200 && it.height.value >= 150 }
            copy(
                x = at?.x?.value?.toInt() ?: x, y = at?.y?.value?.toInt() ?: y,
                width = size?.width?.value?.toInt() ?: width, height = size?.height?.value?.toInt() ?: height,
                maximised = false, fullScreen = false,
            )
        }
    }

    fun save() {
        runCatching {
            files.write(
                FILE,
                ((if (x != null && y != null) "x=$x\ny=$y\n" else "") + "width=$width\nheight=$height\nmaximised=$maximised\nfullScreen=$fullScreen\n").encodeToByteArray(),
            )
        }
    }

    companion object {
        private const val FILE = "window"
        /** A title bar's height, and the least of it that has to show across. */
        private const val TITLE = 40
        private const val GRAB = 120

        fun load(): WindowPlace {
            val v = runCatching { files.read(FILE)?.decodeToString() }.getOrNull().orEmpty().lines()
                .mapNotNull { l -> l.split("=", limit = 2).takeIf { it.size == 2 }?.let { it[0] to it[1] } }.toMap()
            val d = WindowPlace()
            return WindowPlace(
                v["x"]?.toIntOrNull(), v["y"]?.toIntOrNull(),
                v["width"]?.toIntOrNull()?.coerceIn(200, 20000) ?: d.width, v["height"]?.toIntOrNull()?.coerceIn(150, 20000) ?: d.height,
                v["maximised"] == "true", v["fullScreen"] == "true",
            )
        }
    }
}

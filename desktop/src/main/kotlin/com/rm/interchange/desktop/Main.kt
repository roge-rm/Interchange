package com.rm.interchange.desktop

import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.application
import com.rm.interchange.audio.AudioEngine
import com.rm.interchange.platform.AppWindow
import com.rm.interchange.platform.DesktopGlfw
import com.rm.interchange.platform.Lifecycle
import com.rm.interchange.platform.files
import com.rm.interchange.platform.picker
import com.rm.interchange.platform.pictures
import com.rm.interchange.ui.App
import com.rm.interchange.ui.appIcon
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import java.awt.event.WindowAdapter
import java.awt.event.WindowEvent
import javax.swing.SwingUtilities

fun main() {
    DesktopGlfw.available
    files = DesktopFiles(dataFolder())
    pictures = DesktopPictures
    application {
        var place = remember { WindowPlace.load() }
        val state = remember { place.state() }
        val closing = remember { booleanArrayOf(false) }
        val scope = rememberCoroutineScope()
        fun close() {
            if (closing[0]) return
            closing[0] = true
            val finish = {
                place.after(state).save()
                AudioEngine.stop()
                exitApplication()
            }
            val done = { SwingUtilities.invokeLater(finish) }
            val stay = { closing[0] = false }
            Lifecycle.onQuit?.invoke(done, stay) ?: done()
        }
        val controls = remember {
            object : AppWindow {
                // What full screen goes back to.
                private var before = if (place.maximised) WindowPlacement.Maximized else WindowPlacement.Floating
                override var fullScreen: Boolean
                    get() = state.placement == WindowPlacement.Fullscreen
                    set(on) {
                        if (on == fullScreen) return
                        if (on) {
                            before = state.placement
                            state.placement = WindowPlacement.Fullscreen
                        } else {
                            // Only floating takes a window out of full screen, so maximising comes after.
                            state.placement = WindowPlacement.Floating
                            if (before == WindowPlacement.Maximized) scope.launch {
                                delay(200)
                                state.placement = before
                            }
                        }
                    }

                override fun quit() = close()
            }.also { Lifecycle.window = it }
        }
        // Kept as it changes too, once it's settled, in case the app is killed.
        LaunchedEffect(state) {
            snapshotFlow { Triple(state.placement, state.position, state.size) }.collectLatest {
                delay(500)
                place = place.after(state)
                place.save()
            }
        }
        Window(
            title = "Interchange",
            icon = appIcon(),
            state = state,
            onCloseRequest = ::close,
            onPreviewKeyEvent = {
                if (it.key != Key.F11) false
                else {
                    if (it.type == KeyEventType.KeyDown) controls.fullScreen = !controls.fullScreen
                    true
                }
            },
        ) {
            picker = DesktopPicker(window)
            // X11 only learns how big the frame is once the window shows, and keeps a few pixels more than asked for
            // until the size is set again.
            LaunchedEffect(Unit) {
                val asked = state.size
                delay(300)
                if (state.placement == WindowPlacement.Floating) window.setSize(asked.width.value.toInt(), asked.height.value.toInt())
            }
            DisposableEffect(window) {
                val listener = object : WindowAdapter() {
                    override fun windowIconified(e: WindowEvent) { Lifecycle.onHide?.invoke() }
                    override fun windowDeiconified(e: WindowEvent) { Lifecycle.onShow?.invoke() }
                }
                window.addWindowListener(listener)
                onDispose { window.removeWindowListener(listener) }
            }
            App()
        }
    }
}

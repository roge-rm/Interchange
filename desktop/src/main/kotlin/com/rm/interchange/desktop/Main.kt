package com.rm.interchange.desktop

import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import com.rm.interchange.audio.AudioEngine
import com.rm.interchange.platform.DesktopGlfw
import com.rm.interchange.platform.Lifecycle
import com.rm.interchange.platform.files
import com.rm.interchange.platform.picker
import com.rm.interchange.platform.pictures
import com.rm.interchange.ui.App
import java.awt.event.WindowAdapter
import java.awt.event.WindowEvent
import javax.swing.SwingUtilities
import javax.swing.Timer

fun main() {
    DesktopGlfw.available
    files = DesktopFiles(dataFolder())
    pictures = DesktopPictures
    application {
        val closing = remember { booleanArrayOf(false) }
        Window(
            title = "Interchange",
            state = rememberWindowState(width = 1280.dp, height = 800.dp),
            onCloseRequest = {
                if (!closing[0]) {
                    closing[0] = true
                    var finished = false
                    val timeout = Timer(30_000, null).apply { isRepeats = false }
                    val finish = {
                        if (!finished) {
                            finished = true
                            timeout.stop()
                            AudioEngine.stop()
                            exitApplication()
                        }
                    }
                    // A crashed game thread cannot answer the save request.
                    timeout.addActionListener { finish() }
                    timeout.start()
                    val quit = { SwingUtilities.invokeLater(finish) }
                    Lifecycle.onQuit?.invoke(quit) ?: quit()
                }
            },
        ) {
            picker = DesktopPicker(window)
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

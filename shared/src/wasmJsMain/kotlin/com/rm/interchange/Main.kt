package com.rm.interchange

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.window.ComposeViewport
import com.rm.interchange.platform.BrowserFiles
import com.rm.interchange.platform.BrowserPicker
import com.rm.interchange.platform.BrowserPictures
import com.rm.interchange.platform.Lifecycle
import com.rm.interchange.platform.files
import com.rm.interchange.platform.picker
import com.rm.interchange.platform.pictures
import com.rm.interchange.sim.BaseData
import com.rm.interchange.ui.App
import kotlinx.browser.document
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch

@OptIn(ExperimentalComposeUiApi::class)
fun main() {
    MainScope().launch {
        val loading = document.getElementById("loading")
        try {
            BaseData.load()
            files = BrowserFiles.open()
            picker = BrowserPicker
            pictures = BrowserPictures
            document.addEventListener("visibilitychange", {
                if (pageHidden()) Lifecycle.onHide?.invoke() else Lifecycle.onShow?.invoke()
            })
            mapMouse()
            ComposeViewport(checkNotNull(document.getElementById("game"))) { App() }
            loading?.remove()
        } catch (e: Exception) {
            loading?.textContent = "Could not start Interchange. ${e.message.orEmpty()}"
        }
    }
}

private fun pageHidden(): Boolean = js("document.hidden")

private fun mapMouse(): Unit = js("""{
    const game = document.getElementById('game');
    const onCanvas = event => event.composedPath().some(node => node instanceof HTMLCanvasElement);
    game.addEventListener('contextmenu', event => { if (onCanvas(event)) event.preventDefault(); });
    game.addEventListener('mousedown', event => {
        if (event.button === 1 && onCanvas(event)) event.preventDefault();
    });
}""")

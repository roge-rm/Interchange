package com.rm.interchange.map.gl

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import com.rm.interchange.platform.logLine

/** WebGL draws to the canvas under Compose, which keeps the map's input and UI. */
@Composable
internal actual fun GlMapSurface(scene: GlScene, page: Int, modifier: Modifier) {
    val surface = remember(scene, page) { BrowserMapSurface(scene, page) }
    DisposableEffect(surface) {
        scene.loadLevelsOnDemand = true
        surface.start()
        onDispose { surface.stop() }
    }
    Canvas(modifier.onSizeChanged(surface::resize)) {
        // Skiko clears its canvas to white. Let the WebGL map show through.
        drawRect(Color.Transparent, blendMode = BlendMode.Clear)
    }
}

private class BrowserMapSurface(private val scene: GlScene, private val page: Int) {
    private val canvas = mapCanvas()
    private var context: JsAny? = null
    private var gl: WebGl? = null
    private var renderer: GlMapRenderer? = null
    private var listeners: JsAny? = null
    private var size = IntSize.Zero
    private var frame: Int? = null
    private var lost = false
    private var needsResize = true

    fun start() {
        val context = webGlContext(canvas)
        if (context == null) {
            failed("WebGL2 is unavailable")
            return
        }
        this.context = context
        val gl = WebGl(context)
        this.gl = gl
        renderer = GlMapRenderer(scene, page, gl)
        listeners = watchContext(canvas, {
            lost = true
            logLine("Interchange map: WebGL2 context lost")
        }, ::restore)
        scene.requestRender = ::request
        showCanvas(canvas, true)
        restore()
    }

    private fun restore() {
        lost = false
        needsResize = true
        gl?.lost()
        try {
            renderer?.surfaceCreated()
            request()
        } catch (e: Exception) {
            failed(e.message.orEmpty())
        }
    }

    fun resize(size: IntSize) {
        if (this.size == size) return
        this.size = size
        needsResize = true
        request()
    }

    private fun request() {
        if (frame != null || lost || context == null || size.width == 0 || size.height == 0) return
        frame = nextFrame {
            frame = null
            if (!lost && !contextLost(context)) {
                try {
                    if (needsResize) {
                        sizeCanvas(canvas, size.width, size.height)
                        renderer?.surfaceChanged(size.width, size.height)
                        needsResize = false
                    }
                    renderer?.drawFrame()
                } catch (e: Exception) {
                    failed(e.message.orEmpty())
                }
            }
        }
    }

    fun stop() {
        scene.requestRender = {}
        frame?.let(::cancelFrame)
        frame = null
        listeners?.let { unwatchContext(canvas, it) }
        if (!contextLost(context)) renderer?.release()
        gl?.lost()
        renderer = null
        context = null
        sizeCanvas(canvas, 1, 1)
        showCanvas(canvas, false)
    }

    private fun failed(reason: String) {
        logLine("Interchange map: $reason")
        lost = true
        scene.surfaceFailed()
    }
}

private fun mapCanvas(): JsAny = js("document.getElementById('map')")
private fun webGlContext(canvas: JsAny): JsAny? = js(
    "canvas.getContext('webgl2', { alpha: false, depth: true, antialias: false, preserveDrawingBuffer: true })",
)
private fun showCanvas(canvas: JsAny, visible: Boolean): Unit = js("canvas.hidden = !visible")
private fun sizeCanvas(canvas: JsAny, width: Int, height: Int): Unit = js("""{
    if (canvas.width !== width) canvas.width = width;
    if (canvas.height !== height) canvas.height = height;
}""")
private fun contextLost(gl: JsAny?): Boolean = js("!gl || gl.isContextLost()")
private fun nextFrame(draw: () -> Unit): Int = js("requestAnimationFrame(() => draw())")
private fun cancelFrame(frame: Int): Unit = js("cancelAnimationFrame(frame)")

private fun watchContext(canvas: JsAny, lost: () -> Unit, restore: () -> Unit): JsAny = js("""{
    const onLost = event => { event.preventDefault(); lost(); };
    const onRestore = () => restore();
    canvas.addEventListener('webglcontextlost', onLost);
    canvas.addEventListener('webglcontextrestored', onRestore);
    return { onLost, onRestore };
}""")

private fun unwatchContext(canvas: JsAny, listeners: JsAny): Unit = js("""{
    canvas.removeEventListener('webglcontextlost', listeners.onLost);
    canvas.removeEventListener('webglcontextrestored', listeners.onRestore);
}""")

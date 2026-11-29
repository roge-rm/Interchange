package com.rm.interchange.map.gl

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asComposeImageBitmap
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import com.rm.interchange.platform.DesktopGlfw
import com.rm.interchange.platform.logLine
import java.nio.ByteBuffer
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import javax.swing.SwingUtilities
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.ImageInfo
import org.lwjgl.glfw.GLFW
import org.lwjgl.opengl.GL
import org.lwjgl.opengl.GLCapabilities
import org.lwjgl.opengl.GL11C
import org.lwjgl.opengl.GL14C
import org.lwjgl.opengl.GL30C

@Composable
internal actual fun GlMapSurface(scene: GlScene, page: Int, modifier: Modifier) {
    val image = remember(scene, page) { mutableStateOf<ImageBitmap?>(null) }
    val size = remember { mutableStateOf(IntSize.Zero) }
    val surface = remember(scene, page) {
        DesktopSurface(scene, page) { image.value = it }
    }
    DisposableEffect(surface) {
        surface.start()
        surface.resize(size.value)
        scene.requestRender = surface::requestRender
        surface.requestRender()
        onDispose {
            scene.requestRender = {}
            surface.close()
        }
    }
    Canvas(modifier.onSizeChanged {
        size.value = it
        surface.resize(it)
    }) {
        // GL reads rows from the bottom. Flip here without copying the rows.
        image.value?.let { frame -> scale(1f, -1f) { drawImage(frame) } }
    }
}

private val glThread = Executors.newSingleThreadExecutor { work ->
    Thread(work, "interchange-map").apply { isDaemon = true }
}

/** The hidden context is made on the window thread. Rendering and readback are on the GL thread. */
private class DesktopSurface(
    private val scene: GlScene,
    page: Int,
    private val present: (ImageBitmap) -> Unit,
) {
    private val gl = DesktopGl()
    private val renderer = GlMapRenderer(scene, page, gl)
    private val queued = AtomicBoolean()
    @Volatile private var closed = false
    @Volatile private var size = IntSize.Zero

    private var window = 0L
    private var capabilities: GLCapabilities? = null
    private var drawnSize = IntSize.Zero
    private var colour = 0
    private var depth = 0
    private var readback = ByteBuffer.allocateDirect(0)
    private var pixels = ByteArray(0)

    fun start() {
        window = if (DesktopGlfw.available) {
            GLFW.glfwDefaultWindowHints()
            GLFW.glfwWindowHint(GLFW.GLFW_VISIBLE, GLFW.GLFW_FALSE)
            GLFW.glfwWindowHint(GLFW.GLFW_CONTEXT_VERSION_MAJOR, 4)
            GLFW.glfwWindowHint(GLFW.GLFW_CONTEXT_VERSION_MINOR, 2)
            GLFW.glfwWindowHint(GLFW.GLFW_OPENGL_PROFILE, GLFW.GLFW_OPENGL_CORE_PROFILE)
            GLFW.glfwCreateWindow(1, 1, "Interchange map", 0, 0)
        } else 0
        if (window == 0L) {
            closed = true
            scene.surfaceFailed()
        }
    }

    fun resize(newSize: IntSize) {
        size = newSize
        requestRender()
    }

    fun requestRender() {
        if (!closed && window != 0L && queued.compareAndSet(false, true)) glThread.execute {
            queued.set(false)
            val at = size
            if (closed || at.width <= 0 || at.height <= 0) return@execute
            try {
                GLFW.glfwMakeContextCurrent(window)
                if (capabilities == null) {
                    capabilities = GL.createCapabilities()
                    renderer.surfaceCreated()
                } else GL.setCapabilities(capabilities)
                if (drawnSize != at) resizeFramebuffer(at)
                renderer.drawFrame()
                val frame = readFrame(at)
                SwingUtilities.invokeLater { if (!closed && size == at) present(frame) }
            } catch (e: RuntimeException) {
                fail(e)
            } catch (e: OutOfMemoryError) {
                fail(e)
            } finally {
                GL.setCapabilities(null)
                GLFW.glfwMakeContextCurrent(0)
            }
        }
    }

    private fun fail(e: Throwable) {
        closed = true
        logLine("gl desktop ${e.message}")
        scene.surfaceFailed()
    }

    private fun resizeFramebuffer(at: IntSize) {
        val w = at.width
        val h = at.height
        if (gl.screenFramebuffer == 0) {
            gl.screenFramebuffer = GL30C.glGenFramebuffers()
            colour = GL11C.glGenTextures()
            depth = GL30C.glGenRenderbuffers()
        }
        GL30C.glBindFramebuffer(GL_FRAMEBUFFER, gl.screenFramebuffer)
        GL11C.glBindTexture(GL_TEXTURE_2D, colour)
        GL11C.glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, w, h, 0, GL_RGBA, GL_UNSIGNED_BYTE, null as ByteBuffer?)
        GL30C.glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, colour, 0)
        GL30C.glBindRenderbuffer(GL30C.GL_RENDERBUFFER, depth)
        GL30C.glRenderbufferStorage(GL30C.GL_RENDERBUFFER, GL14C.GL_DEPTH_COMPONENT24, w, h)
        GL30C.glFramebufferRenderbuffer(GL_FRAMEBUFFER, GL30C.GL_DEPTH_ATTACHMENT, GL30C.GL_RENDERBUFFER, depth)
        check(GL30C.glCheckFramebufferStatus(GL_FRAMEBUFFER) == GL_FRAMEBUFFER_COMPLETE) { "incomplete map framebuffer" }
        GL11C.glBindTexture(GL_TEXTURE_2D, 0)
        GL30C.glBindRenderbuffer(GL30C.GL_RENDERBUFFER, 0)
        renderer.surfaceChanged(w, h)
        val bytes = w * h * 4
        readback = ByteBuffer.allocateDirect(bytes)
        pixels = ByteArray(bytes)
        drawnSize = at
    }

    private fun readFrame(at: IntSize): ImageBitmap {
        GL30C.glBindFramebuffer(GL_FRAMEBUFFER, gl.screenFramebuffer)
        GL11C.glReadPixels(0, 0, at.width, at.height, GL_RGBA, GL_UNSIGNED_BYTE, readback)
        readback.get(0, pixels)
        val bitmap = Bitmap()
        val info = ImageInfo(at.width, at.height, ColorType.RGBA_8888, ColorAlphaType.OPAQUE)
        check(bitmap.installPixels(info, pixels, at.width * 4))
        return bitmap.asComposeImageBitmap()
    }

    fun close() {
        closed = true
        val handle = window
        if (handle == 0L) return
        // Destroying the context releases all its textures, buffers and programs.
        glThread.execute {
            SwingUtilities.invokeLater { GLFW.glfwDestroyWindow(handle) }
        }
    }
}

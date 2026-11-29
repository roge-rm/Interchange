package com.rm.interchange.platform

import org.lwjgl.glfw.GLFW

/** Initialised before the desktop window so GLFW and AWT can set up X11 in turn. */
object DesktopGlfw {
    val available: Boolean by lazy {
        runCatching { GLFW.glfwInit() }
            .onFailure { logLine("GLFW: ${it.message}") }
            .getOrDefault(false)
    }
}

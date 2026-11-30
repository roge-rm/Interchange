package com.rm.interchange.platform

import org.lwjgl.glfw.GLFW
import org.lwjgl.system.MemoryStack
import org.lwjgl.system.MemoryUtil
import org.lwjgl.system.Platform

/** Initialised before the desktop window so GLFW and AWT can set up X11 in turn. */
object DesktopGlfw {
    val available: Boolean by lazy {
        runCatching { initialise().also { if (!it) logError("initialisation") } }
            .onFailure { logLine("GLFW: ${it.message}") }
            .getOrDefault(false)
    }

    private fun initialise(): Boolean {
        // The hidden map context uses GLX when AWT and GLFW share X11 or XWayland.
        if (Platform.get() == Platform.LINUX && !System.getenv("DISPLAY").isNullOrBlank() &&
            GLFW.glfwPlatformSupported(GLFW.GLFW_PLATFORM_X11)
        ) {
            GLFW.glfwInitHint(GLFW.GLFW_PLATFORM, GLFW.GLFW_PLATFORM_X11)
            if (GLFW.glfwInit()) {
                val probe = createMapWindow()
                if (probe != 0L) {
                    GLFW.glfwDestroyWindow(probe)
                    logLine("GLFW using X11 for the map")
                    return true
                }
                logError("X11 OpenGL 4.2 context creation")
                GLFW.glfwTerminate()
            } else {
                logError("X11 initialisation")
            }
            GLFW.glfwInitHint(GLFW.GLFW_PLATFORM, GLFW.GLFW_ANY_PLATFORM)
        }
        return GLFW.glfwInit()
    }

    fun createMapWindow(): Long {
        GLFW.glfwDefaultWindowHints()
        GLFW.glfwWindowHint(GLFW.GLFW_VISIBLE, GLFW.GLFW_FALSE)
        GLFW.glfwWindowHint(GLFW.GLFW_CONTEXT_VERSION_MAJOR, 4)
        GLFW.glfwWindowHint(GLFW.GLFW_CONTEXT_VERSION_MINOR, 2)
        GLFW.glfwWindowHint(GLFW.GLFW_OPENGL_PROFILE, GLFW.GLFW_OPENGL_CORE_PROFILE)
        return GLFW.glfwCreateWindow(1, 1, "Interchange map", 0, 0)
    }

    fun logError(operation: String) {
        MemoryStack.stackPush().use { stack ->
            val description = stack.callocPointer(1)
            val code = GLFW.glfwGetError(description)
            val address = description[0]
            val message = if (address == 0L) "no error description" else MemoryUtil.memUTF8(address)
            logLine("GLFW $operation failed (0x${code.toString(16)}): $message")
        }
    }
}

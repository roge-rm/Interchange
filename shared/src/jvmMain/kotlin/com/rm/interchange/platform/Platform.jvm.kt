package com.rm.interchange.platform

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Rect
import com.sun.management.OperatingSystemMXBean
import java.lang.management.ManagementFactory

actual fun logLine(text: String) { System.err.println(text) }

@Composable
actual fun cameraCutouts(): List<Rect> = emptyList()

@Composable
actual fun deviceMemory(): DeviceMemory? = remember {
    val mb = 1024 * 1024
    val heap = (Runtime.getRuntime().maxMemory() / mb).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
    val os = ManagementFactory.getOperatingSystemMXBean() as? OperatingSystemMXBean
    val total = ((os?.totalMemorySize ?: Runtime.getRuntime().maxMemory()) / mb).toInt()
    DeviceMemory(heap, heap, heap, total)
}

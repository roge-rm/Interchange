package com.rm.interchange.platform

import androidx.compose.runtime.Composable
import com.rm.interchange.map.browserHeapMb

@Composable
actual fun deviceMemory(): DeviceMemory? {
    val heap = browserHeapMb()
    return DeviceMemory(heap, heap, heap, heap * 4)
}

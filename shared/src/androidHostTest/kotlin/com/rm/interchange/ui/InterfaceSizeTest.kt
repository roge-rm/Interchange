package com.rm.interchange.ui

import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class InterfaceSizeTest {
    @Test
    fun theDesktopTestAgreesBeforeAndAfterScaling() {
        for (w in 320..3840 step 40) for (h in 320..2160 step 40) for (size in INTERFACE_SIZES) {
            val scale = interfacePercent(size, w.dp, h.dp) / 100f
            assertEquals(desktopRoom(w.dp, h.dp), desktopRoom((w / scale).dp, (h / scale).dp), " x  at ")
        }
    }

    @Test
    fun sizesStopWhereTheRoomDoes() {
        assertEquals(175, interfacePercent(175, 1920.dp, 1080.dp))
        assertEquals(180, interfacePercent(200, 1920.dp, 1080.dp))
        assertEquals(128, interfacePercent(200, 1280.dp, 800.dp))
        assertEquals(80, interfacePercent(80, 1000.dp, 600.dp))
        assertEquals(100, interfacePercent(125, 1000.dp, 600.dp))
        // A window too small for the desktop is left alone, at small sizes too.
        assertEquals(100, interfacePercent(80, 900.dp, 560.dp))
        assertEquals(100, interfacePercent(200, 400.dp, 850.dp))
        assertTrue(largestInterface(1000.dp, 600.dp) == 100)
    }
}

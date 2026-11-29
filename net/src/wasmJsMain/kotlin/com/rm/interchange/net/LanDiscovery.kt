package com.rm.interchange.net

actual object LanDiscovery {
    actual val available = false
    actual const val GAME_PORT = 45_688
    actual const val WEBSOCKET_PORT = 45_689

    actual fun listen(stop: () -> Boolean, heard: (Beacon) -> Unit) = Unit
    actual fun addresses(): List<String> = emptyList()
}

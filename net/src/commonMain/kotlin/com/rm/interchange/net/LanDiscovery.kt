package com.rm.interchange.net

/** A game heard on the local network, at [address] (filled in by whoever heard it) and [port]. */
data class Beacon(
    val name: String,
    val port: Int,
    val players: Int,
    val protocol: Int,
    /** Whether it needs a password. */
    val locked: Boolean,
    /** Made once per hosted game, so one heard on two networks is listed once. */
    val host: String,
    val year: Int,
    val mapSize: Int,
    val address: String = "",
)

expect object LanDiscovery {
    val available: Boolean
    val GAME_PORT: Int
    val WEBSOCKET_PORT: Int

    fun listen(stop: () -> Boolean, heard: (Beacon) -> Unit)
    fun addresses(): List<String>
}

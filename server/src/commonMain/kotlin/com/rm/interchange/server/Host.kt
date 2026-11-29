package com.rm.interchange.server

import com.rm.interchange.net.CompanyInfo
import com.rm.interchange.net.Heartbeat
import com.rm.interchange.net.LanDiscovery
import com.rm.interchange.net.Player
import com.rm.interchange.net.Reject
import com.rm.interchange.sim.PackRef

expect class Host(
    runner: GameThread,
    name: String,
    port: Int = LanDiscovery.GAME_PORT,
    password: String = "",
    hostName: String = "",
    hostCompany: Int = 0,
    free: List<Int> = emptyList(),
    claimed: Map<String, Int> = emptyMap(),
    passwords: Map<Int, String> = emptyMap(),
    announce: Boolean = true,
    packBytes: (PackRef) -> ByteArray? = { null },
    beat: Heartbeat = Heartbeat(),
    maxBacklog: Long = 64L shl 20,
    webSocketPort: Int? = if (port == LanDiscovery.GAME_PORT) LanDiscovery.WEBSOCKET_PORT else 0,
) {
    val name: String
    val port: Int
    val webSocketPort: Int?
    val players: List<Player>
    val companies: List<CompanyInfo>
    val chat: List<ChatLine>
    var log: (String) -> Unit

    fun start()
    fun stop(reason: Int = Reject.CLOSED)
    fun say(text: String, from: String? = null)
    fun lock(company: Int, password: String)

    companion object {
        val NAME_MOST: Int
        val CHAT_MOST: Int
        val PASSWORD_MOST: Int
    }
}

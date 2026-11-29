package com.rm.interchange.server

import com.rm.interchange.net.CompanyInfo
import com.rm.interchange.net.Heartbeat
import com.rm.interchange.net.Player
import com.rm.interchange.sim.PackRef

actual class Host actual constructor(
    runner: GameThread,
    actual val name: String,
    actual val port: Int,
    password: String,
    hostName: String,
    hostCompany: Int,
    free: List<Int>,
    claimed: Map<String, Int>,
    passwords: Map<Int, String>,
    announce: Boolean,
    packBytes: (PackRef) -> ByteArray?,
    beat: Heartbeat,
    maxBacklog: Long,
    actual val webSocketPort: Int?,
) {
    actual val players: List<Player> get() = emptyList()
    actual val companies: List<CompanyInfo> get() = emptyList()
    actual val chat: List<ChatLine> get() = emptyList()
    actual var log: (String) -> Unit = {}

    actual fun start(): Unit = error("Hosting requires a desktop or Android app")
    actual fun stop(reason: Int) = Unit
    actual fun say(text: String, from: String?) = Unit
    actual fun lock(company: Int, password: String) = Unit

    actual companion object {
        actual const val NAME_MOST = 24
        actual const val CHAT_MOST = 300
        actual const val PASSWORD_MOST = 64
    }
}

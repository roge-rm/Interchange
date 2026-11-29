package com.rm.interchange.net

interface WireConnection {
    var onMessage: (Message) -> Unit
    var onClosed: (String) -> Unit
    val address: String
    val isClosed: Boolean
    val backlog: Long
    fun start()
    fun send(m: Message)
    fun close(why: String = "closed")
    fun closeWith(m: Message, why: String)
    fun cut()
}

const val MAX_MESSAGE = 512 shl 20

expect suspend fun connectWire(host: String, port: Int, beat: Heartbeat = Heartbeat()): WireConnection
expect open class NetworkFailure(message: String) : Exception

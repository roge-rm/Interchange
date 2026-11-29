package com.rm.interchange.server

internal expect class GameLoop(run: suspend () -> Unit) {
    fun start()
    fun stop()
    fun join(millis: Long)
}

internal expect fun gameNanos(): Long
internal expect suspend fun waitForFrame(nanos: Long)

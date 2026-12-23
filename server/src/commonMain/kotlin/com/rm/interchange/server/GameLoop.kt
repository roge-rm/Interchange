package com.rm.interchange.server

internal expect class GameLoop(run: suspend () -> Unit) {
    fun start()
    fun stop()
    fun join(millis: Long)
}

internal expect fun gameNanos(): Long
internal expect suspend fun waitForFrame(nanos: Long)

/** How long a frame may go on running ticks before it stops to publish and take commands, in nanoseconds. */
internal expect val frameBudgetNanos: Long

package com.rm.interchange.server

import kotlinx.coroutines.runBlocking

internal actual class GameLoop actual constructor(run: suspend () -> Unit) {
    private val thread = Thread({
        try {
            runBlocking { run() }
        } catch (_: InterruptedException) {}
    }, "interchange-game").apply {
        isDaemon = true
        priority = Thread.NORM_PRIORITY + 1
    }

    actual fun start() = thread.start()
    actual fun stop() = thread.interrupt()
    actual fun join(millis: Long) = thread.join(millis)
}

internal actual fun gameNanos() = System.nanoTime()

internal actual suspend fun waitForFrame(nanos: Long) {
    if (nanos > 0) Thread.sleep(nanos / 1_000_000, (nanos % 1_000_000).toInt())
}

// Most of a frame: the rest is for publishing.
internal actual val frameBudgetNanos = 28_000_000L

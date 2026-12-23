package com.rm.interchange.server

import kotlin.time.TimeSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

internal actual class GameLoop actual constructor(run: suspend () -> Unit) {
    private val job = CoroutineScope(Dispatchers.Main).launch(start = CoroutineStart.LAZY) { run() }

    actual fun start() {
        job.start()
    }

    actual fun stop() = job.cancel()
    actual fun join(millis: Long) = Unit
}

private val startedAt = TimeSource.Monotonic.markNow()
internal actual fun gameNanos() = startedAt.elapsedNow().inWholeNanoseconds

internal actual suspend fun waitForFrame(nanos: Long) {
    // Give the browser a turn for drawing, input and networking even when a frame ran long.
    delay((nanos / 1_000_000).coerceAtLeast(1))
}

// The screen is drawn on the same thread, so it's given the bigger half.
internal actual val frameBudgetNanos = 14_000_000L

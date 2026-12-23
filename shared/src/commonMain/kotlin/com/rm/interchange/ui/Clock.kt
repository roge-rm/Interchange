package com.rm.interchange.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.rm.interchange.server.GameThread
import com.rm.interchange.sim.Stopped

/** How many ticks run for each one at normal speed. The last two are for desktop, playing alone. */
val SPEEDS = intArrayOf(1, 2, 4, 8, 16, 32)

/** How many of [SPEEDS] there are without the desktop's. */
const val USUAL_SPEEDS = 4

/**
 * The strip's time buttons over [runner]: pause, the speed, and running until something happens. The game thread stops
 * the clock by itself when it does, so [follow] is called each frame. On the UI thread.
 */
class GameClock(private val runner: GameThread) {
    var paused by mutableStateOf(runner.paused)
        private set
    /** The place in [SPEEDS] of the speed picked. */
    var speed by mutableIntStateOf(SPEEDS.indexOf(runner.speed).coerceAtLeast(0))
        private set
    /** The speed to show, below the one picked while the machine can't reach it. */
    var reached by mutableIntStateOf(runner.speed)
        private set
    /** Whether 16x and 32x, and running until something happens, are there. */
    var fast by mutableStateOf(false)
        private set
    /** Whether it's running until something happens. */
    var until by mutableStateOf(false)
        private set
    /** What stopped it, till it's gone to or time goes on. */
    var stopped by mutableStateOf<Stopped?>(null)
        private set
    private var gone: Stopped? = null

    /** Whether it's too fast for the sum of each payment to be read as it goes by. */
    val blurred get() = !paused && SPEEDS[speed] > SPEEDS[USUAL_SPEEDS - 1]

    fun follow(desktop: Boolean) {
        fast = desktop && runner.remote == null && runner.game?.broadcast == null
        if (!fast && speed >= USUAL_SPEEDS) pick(USUAL_SPEEDS - 1)
        paused = runner.paused
        reached = if (paused) SPEEDS[speed] else minOf(runner.speedShown, SPEEDS[speed])
        until = runner.watching
        stopped = runner.stopped.takeIf { it !== gone }
    }

    fun togglePause() {
        paused = !paused
        runner.paused = paused
    }

    /** Picks speed [to] of [SPEEDS]; false if it's not there. */
    fun pick(to: Int): Boolean {
        if (to >= (if (fast) SPEEDS.size else USUAL_SPEEDS)) return false
        speed = to
        runner.speed = SPEEDS[to]
        reached = SPEEDS[to]
        return true
    }

    fun next() {
        if (!pick(speed + 1)) pick(0)
    }

    /** Sets it going until something in [kinds] happens, or if it is already, has it just run on. */
    fun toggleUntil(kinds: Int): Boolean {
        if (!fast) return false
        runner.runUntil(if (runner.watching) 0 else kinds)
        return true
    }

    /** What stopped it has been gone to. */
    fun seen() {
        gone = stopped
        stopped = null
    }
}

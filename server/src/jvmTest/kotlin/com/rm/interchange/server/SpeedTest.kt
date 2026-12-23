package com.rm.interchange.server

import com.rm.interchange.sim.Command
import com.rm.interchange.sim.NewGame
import com.rm.interchange.sim.News
import com.rm.interchange.sim.Region
import com.rm.interchange.sim.StopKind
import com.rm.interchange.sim.World
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class SpeedTest {
    private val frame = 1_000_000_000L / Game.TICKS_PER_SECOND

    private fun waitFor(what: () -> Boolean) {
        val until = System.nanoTime() + 20_000_000_000L
        while (!what()) {
            assertTrue(System.nanoTime() < until, "timed out")
            Thread.sleep(2)
        }
    }

    private fun world() = World(NewGame(64, 64, 3, 1930, Region.MIXED, towns = 3, industries = 3, rivals = 0))

    @Test
    fun theSpeedShownIsTheOneReached() {
        val m = SpeedMeter()
        var now = 0L
        fun second(ran: Int, asked: Int) = repeat(Game.TICKS_PER_SECOND + 1) { m.frame(ran, asked, now); now += frame }
        second(32, 32)
        assertEquals(32, m.shown)
        // Only 20 ticks fit in each frame.
        second(20, 32)
        second(20, 32)
        assertEquals(20, m.shown)
        assertTrue(m.perSecond in 590..610, "${m.perSecond}")
        // A slower speed shows at once, and it catches up once the machine does.
        m.frame(8, 8, now)
        assertEquals(8, m.shown)
        second(32, 32)
        second(32, 32)
        assertEquals(32, m.shown)
        // Paused, it's the one asked for.
        m.frame(0, 32, now)
        assertEquals(32, m.shown)
        assertEquals(0, m.perSecond)
    }

    /** With ticks too slow for the speed asked for, a frame ends when its time is up. */
    @Test
    fun aSlowMachineStaysResponsive() {
        // Each tick held up 5 ms, so about 5 fit in a frame of 28.
        val g = Game(world())
        val t0 = System.nanoTime()
        val until = t0 + 28_000_000L
        val ran = g.frameUntil(32) { Thread.sleep(5); System.nanoTime() >= until }
        assertTrue(ran in 1..6, "$ran ticks")
        assertTrue(System.nanoTime() - t0 < 100_000_000L)
        assertEquals(ran.toLong(), g.world.tick)
    }

    @Test
    fun commandsRunAtFullSpeed() {
        val runner = GameThread(::world)
        runner.speed = 32
        runner.start()
        try {
            waitFor { runner.tick > 200 }
            val money = runner.money
            val loan = runner.view!!.company!!.loan
            runner.request(Command.Loan(0, true))
            waitFor { runner.view!!.company!!.loan != loan }
            assertTrue(money != 0L)
            waitFor { runner.ticksPerSecond > 0 }
            assertTrue(runner.speedShown in 1..32)
        } finally {
            runner.stop()
            runner.join(5000)
        }
    }

    /** It stops on the very tick the news came, and going on clears what it said. */
    @Test
    fun runningUntilNewsPausesOnItsTick() {
        val runner = GameThread(::world)
        runner.paused = true
        runner.speed = 32
        runner.start()
        try {
            waitFor { runner.view != null }
            // News dated ahead, as if it came on that tick.
            runner.onGameThread { g -> g.world.news += News(News.PRODUCTION_UP, 0, g.world.tick + 100) }
            runner.runUntil(StopKind.Industries.bit)
            waitFor { runner.stopped != null }
            val s = runner.stopped!!
            assertEquals(StopKind.Industries, s.kind)
            waitFor { runner.paused && !runner.watching }
            val at = s.news!!.tick
            waitFor { runner.tick == at }
            Thread.sleep(200)
            assertEquals(at, runner.tick)
            assertSame(s, runner.stopped)
            runner.paused = false
            waitFor { runner.tick > at + 40 }
            assertNull(runner.stopped)
        } finally {
            runner.stop()
            runner.join(5000)
        }
    }
}

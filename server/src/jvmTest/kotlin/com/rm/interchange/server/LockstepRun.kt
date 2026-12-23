package com.rm.interchange.server

import com.rm.interchange.net.Message
import com.rm.interchange.sim.Calendar
import com.rm.interchange.sim.Cargo
import com.rm.interchange.sim.Command
import com.rm.interchange.sim.Contract
import com.rm.interchange.sim.Named
import com.rm.interchange.sim.NewGame
import com.rm.interchange.sim.Racer
import com.rm.interchange.sim.Region
import com.rm.interchange.sim.Rival
import com.rm.interchange.sim.RivalLevel
import com.rm.interchange.sim.Save
import com.rm.interchange.sim.Spans
import com.rm.interchange.sim.Surface
import com.rm.interchange.sim.World
import com.rm.interchange.sim.canTakeOver
import com.rm.interchange.sim.mayRenameTown
import com.rm.interchange.sim.roadBridgeCost
import com.rm.interchange.sim.roadSpanAt
import com.rm.interchange.sim.roadTunnelCost
import com.rm.interchange.sim.takeoverPrice
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * A hosted game with rivals and two players building in it, over real sockets, run as long as INTERCHANGE_LOCKSTEP says
 * in minutes: joining part way through a day while rivals plan, dropping and coming back, renaming a town, racing for
 * contracts, buying a rival, pausing, and a decade turning. Fails when any copy differs from the host's. Skipped without it.
 *
 *     INTERCHANGE_LOCKSTEP=15 heavy build ./gradlew :server:jvmTest --tests '*LockstepRun*' --rerun
 */
class LockstepRun {
    private fun log(line: String) = println("LOCKSTEP $line")

    private lateinit var host: GameThread

    /** Whether rival [r] has a railway or ship line planned, which only the sim sees. */
    private fun planning(r: Rival) = PLANS.any { it.invoke(r) != null }

    private fun <T> onHost(f: (Game) -> T): T {
        val done = CompletableFuture<T>()
        host.readOnGameThread { g -> done.complete(f(g)) }
        return done.get(60, TimeUnit.SECONDS)
    }

    private fun date(w: World) = "%d-%02d-%02d".format(Calendar.year(w.startYear, w.day), Calendar.month(w.startYear, w.day) + 1, Calendar.dayOfMonth(w.startYear, w.day))

    /** The news from [since] on and the whole Chronicle, to compare as well as the checksum, which leaves them out. */
    private fun told(w: World, since: Long = 0) = w.news.filter { it.tick > since }.map { Triple(it.kind, it.about, it.tick) } to
        w.chronicle.map { listOf(it.kind, it.about, it.year, it.month) }

    /** Checksums and news of the host and [players] after the same frame, all the same. */
    private fun same(what: String, vararg players: Client) {
        val at = onHost { it.frame } + 40
        // News isn't saved, so a copy only has what's come since it joined.
        val since = players.maxOf { Save.read(it.remote.welcome!!.save).tick }
        val sums = ConcurrentHashMap<String, Pair<Long, Any>>()
        fun hook(name: String) = { g: Game ->
            g.afterFrame = { f ->
                if (f.frame >= at) {
                    sums[name] = f.world.checksum() to (f.frame to told(f.world, since))
                    f.afterFrame = null
                }
            }
        }
        host.readOnGameThread(hook("host"))
        for (p in players) p.runner.readOnGameThread(hook(p.label))
        val until = System.nanoTime() + 60_000_000_000L
        while (sums.size <= players.size && System.nanoTime() < until) Thread.sleep(20)
        assertEquals(players.size + 1, sums.size, "$what: a copy never got to frame $at")
        for (p in players) assertEquals(sums["host"], sums[p.label], "$what: ${p.label} isn't as the host")
        for (p in players) assertEquals(0, p.resyncs.get(), "$what: ${p.label} went out of step")
    }

    private fun waitFor(what: String, seconds: Int = 60, f: () -> Boolean): Boolean {
        val until = System.nanoTime() + seconds * 1_000_000_000L
        while (System.nanoTime() < until) {
            if (f()) return true
            Thread.sleep(30)
        }
        log("$what: not in $seconds s")
        return false
    }

    /** A road tunnel or short bridge [company] can afford somewhere, with the tile of its first head. */
    private fun spanSite(w: World, company: Int): Pair<Command, Int>? {
        val co = w.companies[company]
        repeat(6000) {
            val x = Random.nextInt(4, w.width - 20)
            val y = Random.nextInt(4, w.height - 4)
            val tunnel = w.roadTunnelCost(co, x, y, Surface.GRAVEL)
            if (tunnel in 1..co.money) return Command.RoadTunnel(company, x, y, Surface.GRAVEL) to w.index(x, y)
            for (n in 3..9 step 2) {
                val c = Command.RoadBridge(company, x, y, x + n, y, Spans.TRESTLE, Surface.GRAVEL)
                if (w.roadBridgeCost(co, c) in 1..co.money) return c to w.index(x, y)
            }
        }
        return null
    }

    @Test
    fun aHostAndTwoPlayersStayInStep() {
        val minutes = System.getenv("INTERCHANGE_LOCKSTEP")?.toDouble() ?: return
        val world = World(NewGame(256, 256, 11, 1948, Region.MIXED, towns = 3, industries = 3, rivals = 4, rivalLevel = RivalLevel.HARD).inSpring())
        // Money enough for the host to buy a rival, and passenger contracts to its towns with a rival after each, so players can race.
        world.companies[0].money = 50_000_000
        val rival = world.rivals[0].company
        for (t in world.towns.sortedByDescending { it.population }.take(8)) {
            world.contracts += Contract(Cargo.PASSENGERS, -1, t.id, 40, 12, Contract.ALL_YEAR, 0, 5_000, 1_000).also {
                it.racers = listOf(Racer(rival))
                it.offerUntil = 1949 * 12 + 11
            }
        }
        host = GameThread({ world })
        host.speed = 32
        host.start()
        val server = Host(host, "Lockstep", port = 0, hostName = "Host", announce = false)
        server.start()
        val run = System.nanoTime().toString(16)
        val a = Client("A", "127.0.0.1", server.port, "", "a-$run", ::log)
        val b = Client("B", "127.0.0.1", server.port, "", "b-$run", ::log)
        val c = Client("C", "127.0.0.1", server.port, "", "c-$run", ::log)
        val end = System.nanoTime() + (minutes * 60e9).toLong()
        try {
            a.join(Message.NEW_COMPANY, 1)
            b.join(Message.NEW_COMPANY, 2)
            same("joined", a, b)
            val (t0, n0) = onHost { it.world.tick to System.nanoTime() }
            Thread.sleep(5000)
            val (t1, n1) = onHost { it.world.tick to System.nanoTime() }
            val rate = (t1 - t0) * 1e9 / (n1 - n0)
            log("asked for 32x, ran ${"%.0f".format(rate)} ticks a second, shown ${host.speedShown}x")
            assertTrue(rate < 8 * 30 * 1.1, "hosting ran faster than 8x")

            // The race: both take on the same contracts a rival is after.
            for (k in 0 until 8) { a.runner.request(Command.AcceptContract(a.company, k)); b.runner.request(Command.AcceptContract(b.company, k)) }
            assertTrue(waitFor("races begun") { onHost { g -> (0 until 8).all { k -> g.world.contracts[k].racers.count { it.company == a.company || it.company == b.company } == 2 } } })
            same("racing", a, b)

            // Who a town thinks better of names it; the other is refused, and so is a name that's taken.
            var renamed = false
            fun tryRename() {
                val pick = onHost { g -> g.world.towns.firstNotNullOfOrNull { t -> listOf(a, b).firstOrNull { g.world.mayRenameTown(it.company, t) }?.let { t.id to it } } } ?: return
                val (town, who) = pick
                val other = if (who === a) b else a
                other.runner.request(Command.Rename(other.company, Named.TOWN, town, "Wrongly Named"))
                who.runner.request(Command.Rename(who.company, Named.TOWN, town, "Port Lockstep"))
                if (!waitFor("rename", 10) { onHost { it.world.towns[town].name == "Port Lockstep" } }) return
                assertEquals("Port Lockstep", other.read { it.world.towns[town].name })
                renamed = true
                same("town $town renamed by ${who.label}", a, b)
            }

            var joins = 0
            var planning = 0
            var bought = false
            var drops = 0
            var round = 0
            var spans = 0
            var cleared = 0
            while (System.nanoTime() < end) {
                round++
                if (!renamed) tryRename()
                // Joins with a rival's railway or ship line being planned, if one comes up soon.
                waitFor("a rival planning", 15) { onHost { g -> g.world.rivals.any { planning(it) } && g.world.tick % Calendar.TICKS_PER_DAY != 0L } }
                c.join(if (round % 2 == 0) a.company else Message.SPECTATE, 10L + round)
                val had = Save.read(c.remote.welcome!!.save)
                joins++
                val plans = had.rivals.any { planning(it) }
                if (plans) planning++
                log("join $joins at ${date(had)}, tick ${had.tick % Calendar.TICKS_PER_DAY} of the day${if (plans) ", a rival planning" else ""}")
                Thread.sleep(12_000)
                same("join $joins", a, b, c)
                c.leave()

                if (round % 3 == 2) {
                    drops++
                    val was = b.company
                    if (drops % 2 == 0) b.leave() else b.drop()
                    Thread.sleep(1500)
                    b.join(was, 2)
                    assertEquals(was, b.company, "B came back to another company")
                    Thread.sleep(6000)
                    same("drop $drops", a, b)
                }
                if (round % 2 == 0) for (who in listOf(a, b)) {
                    who.runner.request(Command.Loan(who.company, true))
                    val head = who.read { spanSite(it.world, who.company) } ?: continue
                    who.runner.request(head.first)
                    if (!waitFor("span", 5) { onHost { it.world.roadSpanAt(head.second) != null } }) continue
                    spans++
                    if (spans % 2 == 0) {
                        who.runner.request(Command.Clear(who.company, head.second % 256, head.second / 256))
                        if (waitFor("span down", 5) { onHost { it.world.roadSpanAt(head.second) == null } }) cleared++
                    }
                    same("span $spans by ${who.label}", a, b)
                }
                if (round % 4 == 1) {
                    host.paused = true
                    Thread.sleep(1000)
                    val tick = onHost { it.world.tick }
                    a.runner.request(Command.Loan(a.company, true))
                    host.request(Command.Loan(0, true))
                    Thread.sleep(1500)
                    assertEquals(tick, onHost { it.world.tick }, "it ran on while paused")
                    same("paused", a, b)
                    host.paused = false
                }
                if (!bought && onHost { it.world.day } > 500) {
                    val target = onHost { g -> g.world.companies.filter { g.world.canTakeOver(it) }.minByOrNull { g.world.takeoverPrice(it) }?.id }
                    if (target != null) {
                        host.request(Command.BuyCompany(0, target))
                        bought = waitFor("buying a company", 10) { onHost { it.world.companies[target].gone } }
                        same("company $target bought", a, b)
                    }
                }
            }
            for (k in listOf(a, b)) k.stopBot()
            same("the end", a, b)
            val news = onHost { g -> told(g.world).first.groupingBy { it.first }.eachCount().toSortedMap() }
            log("end ${onHost { date(it.world) + ", frame " + it.frame }}: $joins joins, $planning with a rival planning, $drops drops, $spans road spans up and $cleared down, renamed $renamed, bought $bought")
            log("contracts ${onHost { g -> g.world.contracts.take(8).map { it.status to it.company } }}; A is ${a.company}, B ${b.company}")
            for (k in listOf(a, b)) log("${k.label} milestones ${onHost { g -> g.world.companies[k.company].record.reached.count { it >= 0 } }}, decades ${onHost { g -> g.world.companies[k.company].record.decades.size }}, ${k.stats}")
            log("news by kind $news")
            assertTrue(renamed, "no town was renamed")
            assertTrue(bought, "no company was bought")
        } finally {
            for (k in listOf(a, b, c)) k.leave()
            server.stop()
            host.stop()
        }
    }

    private companion object {
        val PLANS = Rival::class.java.methods.filter { it.name.startsWith("getJob") || it.name.startsWith("getShipJob") }
    }
}

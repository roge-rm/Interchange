package com.rm.interchange.sim

import java.io.File
import kotlin.test.Test

/**
 * How many ticks a second saves run at flat out, which part of a tick takes the time, and what needs attention in them.
 * Runs only when asked: `./gradlew :sim:jvmTest --tests '*TickRun*' -Pinterchange.tickSaves=a.ichg,b.ichg`, with
 * optionally interchange.tickCount (20000). With interchange.tickGrow=years a 512 map with six hard rivals is grown that
 * many years first and measured too, and kept in interchange.tickOut if that's given.
 */
class TickRun {
    @Test
    fun run() {
        val count = Integer.getInteger("interchange.tickCount", 20_000)
        for (path in System.getProperty("interchange.tickSaves")?.split(',').orEmpty()) measure(File(path).name, Save.read(File(path).readBytes()), count)
        val years = Integer.getInteger("interchange.tickGrow") ?: return
        val w = World(NewGame(512, 512, 7, 1930, rivals = 6, rivalLevel = RivalLevel.HARD))
        repeat(years * 365 * Calendar.TICKS_PER_DAY) { w.step() }
        System.getProperty("interchange.tickOut")?.let { File(it).writeBytes(Save.write(w)) }
        measure("grown $years years", w, count)
    }

    private fun measure(name: String, w: World, count: Int) {
        val me = w.companies.first { !it.gone }.id
        val out = StringBuilder("TICKS $name ${w.width}x${w.height} ${Calendar.year(w.startYear, w.day)} trains ${w.trains.count { it != null }} road ${w.roadVehicles.count { it != null }} ships ${w.ships.count { it != null }} aircraft ${w.aircraft.count { it != null }} stations ${w.stations.count { it != null }}\n")
        repeat(3000) { w.step() }
        val parts = HashMap<String, Int>()
        val inside = HashMap<String, Int>()
        val thread = Thread.currentThread()
        var done = false
        val sampler = Thread {
            while (!done) {
                val s = thread.stackTrace
                val at = s.indexOfFirst { it.methodName == "step" && it.className.endsWith(".World") }
                if (at > 0) {
                    parts.merge(s[at - 1].methodName, 1, Int::plus)
                    for (m in s.take(at - 1).filter { it.className.startsWith("com.rm") }.map { it.methodName }.toSet()) inside.merge(m, 1, Int::plus)
                }
                Thread.sleep(1)
            }
        }.also { it.start() }
        var most = 0L
        val t0 = System.nanoTime()
        repeat(count) {
            val t = System.nanoTime()
            w.step()
            most = maxOf(most, System.nanoTime() - t)
        }
        val nanos = System.nanoTime() - t0
        done = true
        sampler.join()
        out.append("  ${count * 1_000_000_000L / nanos} ticks a second, longest ${most / 1000} us, checksum ${w.checksum()}\n")
        val all = parts.values.sum().coerceAtLeast(1)
        for ((k, n) in parts.entries.sortedByDescending { it.value }.take(6)) out.append("  ${n * 100 / all}% $k\n")
        out.append("  inside those: ${inside.entries.sortedByDescending { it.value }.take(14).joinToString { "${it.key} ${it.value * 100 / all}%" }}\n")
        val a0 = System.nanoTime()
        var rows = emptyList<Attention>()
        for (c in w.companies) if (!c.gone && (c.id == me || w.trains.any { it?.owner == c.id })) {
            rows = w.needsAttention(c.id)
            out.append("  company ${c.id} (${w.carriers().count { it.owner == c.id }} vehicles): ${rows.size} rows\n")
            for (r in rows.take(16)) {
                out.append("    ${r.trouble} ${r.figure} ${r.extra} ref ${r.ref} station ${r.station}: ${r.causes.joinToString { "${it.kind} ${it.a} ${it.b}" }}")
                val v = w.vehicleOf(r.ref)
                if (v != null && r.ref >= 0) w.roundTrip(v, RouteRuns(w))?.let { t ->
                    out.append(" [py ${profitLastYear(v)} cost/y ${w.yearlyCost(v)} load ${t.fullest}/${t.emptiest} round ${t.round} travel ${t.travel} held ${t.held} counted ${t.counted} apart ${t.apart} bare ${t.bare} earn ${t.couldEarn} cost ${t.costs}]")
                }
                out.append('\n')
            }
        }
        out.append("  attention took ${(System.nanoTime() - a0) / 1000} us\n")
        println(out)
    }
}

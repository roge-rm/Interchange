package com.rm.interchange.sim

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Writes saved games of road bridges and tunnels, road_spans_summer and road_spans_winter (.ichg with its .info), into
 * the folder -Pinterchange.roadSpans names. Skipped without it. Each row has buses and trucks or streetcars going back
 * and forth. From the north: a trestle, a truss with tram rails and a concrete one-way pair over water, a truss
 * over a railway and another road from flat land, a railway bridge over a road, and tunnels through a hill, one with
 * tram rails.
 */
class RoadSpanShowcase {
    @Test
    fun write() {
        val out = System.getProperty("interchange.roadSpans")?.let { File(it) } ?: return
        out.mkdirs()
        val w = World(NewGame(64, 64, 5, 1968, Region.MIXED, sea = 0, hills = 0, trees = 0, towns = 0, industries = 0, collisions = false))
        // A river between x = 24 and 38 down to y = 30, flat to y = 46, and a hill from there on.
        for (cy in 0..w.height) for (cx in 0..w.width) {
            // Narrower at the north end, for a trestle to reach.
            val bank = (12 - cy).coerceIn(0, 3)
            val across = minOf(cx - 24 - bank, 38 - bank - cx)
            w.corners[w.corner(cx, cy)] = when {
                cy < 34 -> (4 - minOf(across, 34 - cy)).coerceIn(0, 4)
                cy > 46 -> (4 + minOf(across, cy - 46)).coerceIn(4, 9)
                else -> 4
            }.toByte()
        }
        w.landShaped()
        for (i in w.trees.indices) w.trees[i] = 0
        w.shoreChanged()
        w.companies[0].money = 500_000_000
        fun road(x0: Int, y0: Int, x1: Int, y1: Int, surface: Int = Surface.PAVED, tram: Boolean = false) {
            w.apply(Command.Road(0, x0, y0, x1, y1, surface, remove = false))
            if (tram) w.apply(Command.Road(0, x0, y0, x1, y1, surface, remove = false, tram = true))
        }
        val notes = StringBuilder()
        fun row(y: Int, a: Int, b: Int, surface: Int, tram: Boolean, buses: List<String>, span: () -> Unit) {
            road(12, y, a, y, surface, tram)
            road(b, y, 50, y, surface, tram)
            val depot = w.depots.size
            w.apply(Command.Garage(0, 11, y, Track.XP))
            if (tram) w.apply(Command.Road(0, 11, y, 12, y, surface, remove = false, tram = true))
            val from = w.stations.size
            w.apply(Command.RoadStop(0, 15, y))
            w.apply(Command.RoadStop(0, 47, y))
            val before = w.spans.size
            span()
            notes.append("row $y: spans ${w.spans.size - before}, stations ${w.stations.size - from}, depots ${w.depots.size - depot}\n")
            for ((n, key) in buses.withIndex()) {
                val model = w.roster.engines.first { it.key == "base:$key" }
                val id = w.roadVehicles.size
                w.apply(Command.BuyRoadVehicle(0, depot, model.id))
                w.apply(Command.RoadOrder(0, id, Command.TrainOrder.ORDERS, if (n % 2 == 0) intArrayOf(from, from + 1) else intArrayOf(from + 1, from)))
                w.apply(Command.RoadOrder(0, id, Command.TrainOrder.START_STOP))
                repeat(500) { w.step() }
            }
        }
        val kinds = w.roster.engines.filter { it.kind == VehicleKind.ROAD && 1968 in it.from until it.until && it.capacity > 0 }
        val streetcars = kinds.filter { it.tram }.map { it.key.removePrefix("base:") }.take(1).let { it + it }
        val trucks = kinds.filter { !it.tram && it.carries.none { c -> c.lowercase().startsWith("passenger") } }.map { it.key.removePrefix("base:") }
        val mixed = listOf("new_look", trucks.first(), "new_look", trucks.last())
        notes.append("streetcars $streetcars trucks $trucks\n")
        fun bridge(y: Int, style: Int, surface: Int) = w.apply(Command.RoadBridge(0, 23, y, 38, y, style, surface))
        row(6, 26, 35, Surface.GRAVEL, false, mixed) { w.apply(Command.RoadBridge(0, 26, 6, 35, 6, Spans.TRESTLE, Surface.GRAVEL)) }
        row(12, 23, 38, Surface.PAVED, true, streetcars + mixed) { bridge(12, Spans.TRUSS, Surface.PAVED) }
        row(18, 23, 38, Surface.GRAVEL, false, mixed) { bridge(18, Spans.TRUSS, Surface.GRAVEL) }
        row(24, 23, 38, Surface.HIGHWAY, false, mixed) { bridge(24, Spans.CONCRETE, Surface.HIGHWAY) }
        // Over a railway and a road, from flat land.
        w.apply(Command.Rail(0, 30, 35, 30, 43, Track.Y, remove = false))
        w.apply(Command.Rail(0, 31, 35, 31, 43, Track.Y, remove = false))
        road(33, 35, 33, 42)
        row(38, 27, 36, Surface.PAVED, false, mixed) { w.apply(Command.RoadBridge(0, 27, 38, 36, 38, Spans.TRUSS, Surface.PAVED)) }
        row(41, 27, 36, Surface.PAVED, true, streetcars + mixed) { w.apply(Command.RoadBridge(0, 27, 41, 36, 41, Spans.CONCRETE, Surface.PAVED)) }
        // A rail bridge over the first road there.
        w.apply(Command.Bridge(0, 20, 36, 20, 40, Spans.TRUSS))
        fun tunnel(y: Int) = w.apply(Command.RoadTunnel(0, 24, y, Surface.PAVED))
        row(52, 23, 38, Surface.PAVED, false, mixed) { tunnel(52) }
        row(56, 23, 38, Surface.PAVED, true, streetcars + mixed) { tunnel(56) }
        // Plain road to compare with.
        row(44, 31, 30, Surface.PAVED, true, streetcars + mixed) {}
        // A one-way pair, joined at both ends.
        road(12, 18, 12, 24)
        road(50, 18, 50, 24)
        w.apply(Command.RoadOneWay(0, 23, 18))
        w.apply(Command.RoadOneWay(0, 23, 24))
        w.apply(Command.RoadOneWay(0, 23, 24))
        for (s in w.spans) if (s != null) notes.append("span ${s.id} road ${s.road} kind ${s.roadKind} style ${s.style} ${s.x0},${s.y0} to ${s.x1},${s.y1} at ${s.height}\n")
        fun save(name: String) {
            val g = w.settings
            File(out, "$name.ichg").writeBytes(Save.write(w, Save.VERSION))
            File(out, "$name.info").writeText("day=${w.day}\nstartYear=${g.startYear}\nmoney=${w.companies[0].money}\nwidth=${g.width}\nheight=${g.height}\nregion=${g.region.ordinal}\n")
            notes.append("$name: ${w.roadVehicles.count { it != null && roadStepUp(it.at) }} of ${w.roadVehicles.size} up, lost ${w.roadVehicles.count { it != null && it.lostUntil > w.tick }}\n")
            for (v in w.roadVehicles) if (v != null && (v.lostUntil > w.tick || v.inDepot)) {
                val at = roadStepTile(v.at)
                notes.append("  ${v.id} ${w.roster.engines[v.model].key} depot ${v.depot} in ${v.inDepot} at ${at % w.width},${at / w.width} lost ${v.lostUntil > w.tick}\n")
            }
        }
        while (Calendar.month(1968, w.day) != 6) w.step()
        save("road_spans_summer")
        while (Calendar.month(1968, w.day) != 0) w.step()
        repeat(20 * Calendar.TICKS_PER_DAY) { w.step() }
        save("road_spans_winter")
        // How many ticks each spent lost and how many calls each made over the next 40 days.
        val lost = IntArray(w.roadVehicles.size)
        val calls = IntArray(w.roadVehicles.size)
        repeat(40 * Calendar.TICKS_PER_DAY) {
            w.step()
            for (v in w.roadVehicles) if (v != null) {
                if (v.lostUntil > w.tick) lost[v.id]++
                if (v.waiting == Calendar.TICKS_PER_DAY - 1) calls[v.id]++
            }
        }
        for (v in w.roadVehicles) if (v != null) notes.append("${v.id} ${w.roster.engines[v.model].key} garage ${v.depot} lost ${lost[v.id]} calls ${calls[v.id]}\n")
        File(out, "road_spans.txt").writeText(notes.toString())
    }

    /** Loads every save under the folder -Pinterchange.oldSaves names, runs it on and saves it again. Skipped without it. */
    @Test
    fun oldSavesLoad() {
        val dir = System.getProperty("interchange.oldSaves")?.let { File(it) } ?: return
        val files = dir.walk().filter { it.extension == "ichg" }.sorted().toList()
        assertTrue(files.isNotEmpty())
        for (f in files) {
            val w = Save.read(f.readBytes())
            repeat(1000) { w.step() }
            val again = Save.read(Save.write(w))
            assertEquals(w.checksum(), again.checksum(), f.name)
            println("${f.name} day ${w.day} spans ${w.spans.size} road ${w.spans.count { it?.road == true }}")
        }
    }
}

package com.rm.interchange.map

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import com.rm.interchange.map.gl.LIVE_PLAIN
import com.rm.interchange.map.gl.LIVE_SHADOW
import com.rm.interchange.map.gl.LIVE_WRECK
import com.rm.interchange.map.gl.LiveBuilder
import com.rm.interchange.map.gl.SIGNALS
import com.rm.interchange.map.gl.depthSpan
import com.rm.interchange.sim.CarOrder
import com.rm.interchange.sim.Calendar
import com.rm.interchange.sim.Climate
import com.rm.interchange.sim.Signals
import com.rm.interchange.sim.SpanView
import com.rm.interchange.sim.Spans
import com.rm.interchange.sim.edgeHeight
import com.rm.interchange.sim.rampEdge
import com.rm.interchange.sim.Surface
import com.rm.interchange.sim.TRAM
import com.rm.interchange.sim.oneWayOf
import com.rm.interchange.sim.surfaceOf
import com.rm.interchange.sim.burning
import com.rm.interchange.sim.keyLevel
import com.rm.interchange.sim.keyPiece
import com.rm.interchange.sim.keyTile
import com.rm.interchange.sim.pieceKey
import com.rm.interchange.sim.closedTile
import com.rm.interchange.sim.crossing
import com.rm.interchange.sim.straightRoad
import com.rm.interchange.sim.trackLimit
import com.rm.interchange.sim.TileCurve
import com.rm.interchange.sim.Track
import com.rm.interchange.sim.TrackCurves
import com.rm.interchange.sim.WorldView
import com.rm.interchange.sim.World
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.round
import kotlin.math.sqrt

/** What moves, as the game last published it, the tick before, and how far it is between them. */
class Moving(val now: WorldView, val before: WorldView?, val between: Float)

/** For sorting train cars, reused every frame so they allocate nothing once grown. Drawing only, on the UI thread. */
private val carChain = CarOrder.Chain()
private val carChainItems = ArrayList<FloatArray>()
/**
 * Near crossing gates to put in front of the train cars passing their post, as the gate's item and post x, y, view depth,
 * 1 if the road runs along x, and the run's first and last tile along the road; train cars on the ground, as x, y, half length
 * and their item; other vehicles on the ground, as x, y and their item. Reused every frame like [carChain].
 */
private val gateItems = ArrayList<FloatArray>()
private val gateSpots = FloatBuffer()
private val railItems = ArrayList<FloatArray>()
private val railSpots = FloatBuffer()
private val roadItems = ArrayList<FloatArray>()
private val roadSpots = FloatBuffer()
/**
 * The tunnel mouths on screen that open away from the viewer, by their tile and the one the track comes from: the
 * mouth's middle, the way out of it in the world, and the line its wall stands on, as a point on screen and how far down it goes a pixel across.
 */
private val backMouths = HashMap<Int, FloatArray>()
private val gateCars = FloatBuffer()

/** A list of floats that keeps its array between frames. */
internal class FloatBuffer {
    var data = FloatArray(64)
        private set
    var size = 0
        private set

    fun clear() {
        size = 0
    }

    fun add(v: Float) {
        if (size == data.size) data = data.copyOf(size * 2)
        data[size++] = v
    }
}
/** The angles ships are drawn at, turning toward their sim headings. */
private val turnEase = TurnEase()

/** The bridges and tunnels drawn last frame by their ends' tiles ([spanKey]), and this frame's, swapped each frame. */
private var spansDrawn = HashSet<Long>()
private var spansDrawing = HashSet<Long>()

private fun spanKey(world: World, s: SpanView) = world.index(s.x0, s.y0).toLong() shl 32 or world.index(s.x1, s.y1).toLong()

/**
 * Puts signals and trains into [live], the GPU map's moving layer, nearest last. Trains are placed between where
 * they were on the last two ticks, so they glide. While [holdNewSpans], a bridge or tunnel not drawn last frame stays
 * out, so a player's new one shows with its track once the GPU map has it. [look] is the time of year the map shows. With [night]
 * over 0, vehicles have their lights on.
 */
internal fun DrawScope.drawMoving(world: World, view: View, sheets: Sheets, moving: Moving, live: LiveBuilder, holdNewSpans: Boolean = false, look: Int = Climate.SUMMER, night: Float = 0f) {
    // The level's sheet, or the nearest one unpacked while it isn't yet, or the level itself while none is: what moves
    // then goes in uncut, under the loading cover, so the vehicle sheets go up alongside the static ones.
    val start = Zoom.levelFor(view.halfWidth)
    moving.now.vehicles.let { sheets.askVehicles(it, start, view.focusX, view.focusY) }
    val level = sheets.nearest(start) ?: start
    val hw = Zoom.LEVELS[level]
    val painter = LandPainter(world, view, hw)
    val scale = view.halfWidth / hw
    // Everything to draw, as depth, x, y, sprite, and which vehicle's sheet it's on (-1 for the signals').
    val items = ArrayList<FloatArray>()
    gateItems.clear()
    gateSpots.clear()
    railItems.clear()
    railSpots.clear()
    roadItems.clear()
    roadSpots.clear()
    val lines = DrawLines.of(world)
    for (s in moving.now.signals) {
        val p = signalPoint(world, s.tile, s.piece, s.facing, lines.lineOf(s.tile % world.width, s.tile / world.width, s.piece))
        val heads = if ((moving.now.weather?.year ?: 0) >= Atlas.SIGNAL_LIGHTS_FROM) Atlas.SIGNAL_LIGHT else Atlas.SIGNAL
        val item = add(items, world, view, p.first, p.second, (if (s.red) heads[1] else heads[0]).toFloat(), if (onRamp(world, p.first, p.second)) ON_DECK else 0f)
        // The kind's band, painted on the mast as the signal's drawn: kind + 1, as 0 is the plain sprite.
        if (item != null && s.kind != Signals.TWO_WAY && s.kind != Signals.ONE_WAY) item[5] = s.kind + 1f
    }
    for (tile in moving.now.waypoints) add(items, world, view, tile % world.width + 0.5f, tile / world.width + 0.5f, 0f, 0f, WAYPOINT)
    for (tile in moving.now.buoys) add(items, world, view, tile % world.width + 0.5f, tile / world.width + 0.5f, 0f, 0f, BUOY)
    // Bridges a tile at a time, a step of pier at a time up from the ground, just in front of what's on the tile
    // under them; trains on a bridge are put further forward still. Tunnel mouths like engine houses.
    spansDrawing.clear()
    backMouths.clear()
    for (s in moving.now.spans) {
        val key = spanKey(world, s)
        if (holdNewSpans && key !in spansDrawn) continue
        spansDrawing.add(key)
        val dx = (s.x1 - s.x0).coerceIn(-1, 1)
        val dy = (s.y1 - s.y0).coerceIn(-1, 1)
        val guide = s.maglev
        val tube = s.tube
        if (s.tunnel) {
            // A bore for tube shows only as an entry hall at each head.
            val portals = if (tube) Atlas.TUBE_PORTAL else if (guide) Atlas.GUIDE_PORTAL else Atlas.PORTAL
            for ((hx, hy, out) in listOf(Triple(s.x0, s.y0, edgeOf(-dx, -dy)), Triple(s.x1, s.y1, edgeOf(dx, dy)))) {
                tileItem(items, view, hx, hy, s.height.toFloat(), DEPOT_DEPTH, portals[painter.viewEdge(out)])
                backMouth(world, view, hx, hy, out, painter.viewEdge(out), s.height.toFloat())
                if (s.road) {
                    val floor = Atlas.ROAD_FLOOR[(if (surfaceOf(s.roadKind) >= Surface.PAVED) 4 else 0) + painter.viewEdge(out)]
                    tileItem(items, view, hx, hy, s.height.toFloat(), ROAD_FLOOR_DEPTH, floor)
                    roadMarks(items, view, painter, s, hx, hy, dx, dy, s.height, ROAD_FLOOR_DEPTH, mouth = out)
                }
            }
            continue
        }
        // A head on flat ground is a ramp up a step to the deck, on an abutment of the bridge's kind.
        for ((hx, hy, inward) in listOf(Triple(s.x0, s.y0, edgeOf(dx, dy)), Triple(s.x1, s.y1, edgeOf(-dx, -dy)))) {
            if (world.rampEdge(hx, hy) < 0) continue
            val ramp = if (s.road) Atlas.ROAD_RAMP[roadway(s) * 4 + painter.viewEdge(inward)] else if (tube) Atlas.TUBE_RAMP[painter.viewEdge(inward)]
            else if (guide) Atlas.GUIDE_RAMP[painter.viewEdge(inward)] else Atlas.SPAN_RAMP[s.style * 4 + painter.viewEdge(inward)]
            tileItem(items, view, hx, hy, (s.height - 1).toFloat(), DECK_DEPTH, ramp)
            if (s.road) roadMarks(items, view, painter, s, hx, hy, dx, dy, s.height - 1, DECK_DEPTH, inward)
        }
        val along = alongOf(painter, dx)
        val len = maxOf(kotlin.math.abs(s.x1 - s.x0), kotlin.math.abs(s.y1 - s.y0)) - 1
        val truss = s.style == Spans.TRUSS
        // Whether the bridge's start is on the -u or -v half of its tiles' drawings.
        val startLow = painter.viewEdge(edgeOf(-dx, -dy)).let { it == Track.XM || it == Track.YM }
        for (k in 1..len) {
            val x = s.x0 + dx * k
            val y = s.y0 + dy * k
            val ground = minOf(minOf(world.heightAt(x, y), world.heightAt(x + 1, y)), minOf(world.heightAt(x + 1, y + 1), world.heightAt(x, y + 1)))
            // A trestle stands on bents every tile; trusses and girders on piers every other, a truss on its last tile too
            // so each span ends on a pier. The top step carries the cap, the one on the ground the footing. Concrete steps
            // widen by how far below the cap they are, so the shaft tapers all the way up.
            val pier = s.style == Spans.TRESTLE || k % 2 == 1 || (truss && k == len)
            if (pier) for (z in ground until s.height) {
                val sprite = if (z == s.height - 1) Atlas.SPAN_PIER_TOP[s.style * 2 + along]
                else if (s.style == Spans.CONCRETE) {
                    val level = minOf(s.height - 1 - z, Atlas.CONCRETE_PIER_LEVELS)
                    (if (z == ground) Atlas.CONCRETE_PIER_FOOT else Atlas.CONCRETE_PIER)[(level - 1) * 2 + along]
                } else (if (z == ground) Atlas.SPAN_PIER_FOOT else Atlas.SPAN_PIER)[s.style * 2 + along]
                tileItem(items, view, x, y, z.toFloat(), DECK_DEPTH - 0.01f, sprite)
            }
            val sprite = if (tube) Atlas.TUBE_DECK[along] else if (guide) Atlas.GUIDE_DECK[along] else if (!truss) (if (s.road) Atlas.ROAD_DECK[roadway(s) * 10 + along] else Atlas.SPAN_DECK[s.style * 2 + along]) else {
                // Truss spans run between piers, with a plate girder from the end piers out to the abutments.
                val kind = when {
                    !pier -> 0
                    k == 1 && k == len -> 4
                    k == 1 -> if (startLow) 2 else 3
                    k == len -> if (startLow) 3 else 2
                    else -> 1
                }
                if (s.road) Atlas.ROAD_DECK[(roadway(s) * 5 + kind) * 2 + along] else Atlas.TRUSS_DECK[kind * 2 + along]
            }
            tileItem(items, view, x, y, s.height.toFloat(), DECK_DEPTH, sprite)
            if (s.road) roadMarks(items, view, painter, s, x, y, dx, dy, s.height, DECK_DEPTH)
        }
    }
    spansDrawn = spansDrawing.also { spansDrawing = spansDrawn }
    // Fires, and boards by worn or closed track, close enough in to make out.
    if (view.halfWidth >= 8f) forTilesOnScreen(world, view) { x, y ->
        val i = world.index(x, y)
        if (world.burning(i)) add(items, world, view, x + 0.5f, y + 0.5f, i.toFloat(), 0.2f, FIRE)
        if (world.track[i].toInt() != 0 && view.halfWidth >= 16f) {
            val sign = when {
                world.closedTile(i) -> 2
                world.trackLimit(i) > 0 -> 1
                else -> 0
            }
            if (sign != 0) add(items, world, view, x + 0.2f, y + 0.2f, sign.toFloat(), 0f, BOARD)
        }
    }
    // Level crossings, close enough in to make out: a post with two red lamps and a gate arm on the right of each way in,
    // lamps flashing and arms down while a train is near.
    if (view.halfWidth >= 8f) {
        val lit = moving.now.crossings
        // Game time in thousandths of a tick, so the arms hold still while paused.
        val v = moving.now
        val before = (moving.before?.tick ?: v.tick).toDouble()
        val now = ((before + (v.tick - before) * moving.between) * 1000.0).toLong()
        if (gates.size > 512) gates.clear()
        forTilesOnScreen(world, view) { x, y ->
            val i = world.index(x, y)
            if (!world.crossing(i)) return@forTilesOnScreen
            // Tracks side by side along the road go down together: any of the run lit.
            val alongX = world.straightRoad(i) == Track.X
            var down = false
            var r0 = if (alongX) x else y
            var r1 = r0
            while (world.inside(if (alongX) r0 - 1 else x, if (alongX) y else r0 - 1) && world.crossing(if (alongX) world.index(r0 - 1, y) else world.index(x, r0 - 1))) r0--
            while (world.inside(if (alongX) r1 + 1 else x, if (alongX) y else r1 + 1) && world.crossing(if (alongX) world.index(r1 + 1, y) else world.index(x, r1 + 1))) r1++
            for (dir in intArrayOf(-1, 1)) {
                var cx = x
                var cy = y
                while (!down && world.inside(cx, cy) && world.crossing(world.index(cx, cy))) {
                    if (lit.containsSorted(world.index(cx, cy))) down = true
                    if (alongX) cx += dir else cy += dir
                }
            }
            val was = gates[i]
            // A game loaded from earlier leaves a change time ahead of now.
            if (was != null && was >= 0 && (was shr 1) > now) gates[i] = (now shl 1) or (was and 1L)
            if (was == null) gates[i] = if (down) -1L else -2L
            else if ((was == -1L || (was >= 0 && (was and 1L) == 1L)) != down) gates[i] = (now shl 1) or (if (down) 1L else 0L)
            val g = gates[i]!!
            // How far down the arms are, 0 up to 1 down, moving over GATE_TICKS after the lamps change.
            val lowered = if (g < 0) (if (g == -1L) 1f else 0f) else {
                val f = ((now - (g shr 1)) / GATE_TICKS.toFloat()).coerceIn(0f, 1f)
                if ((g and 1L) == 1L) f else 1f - f
            }
            // Keep right: along x the ways in are from x- on y+ and from x+ on y-, along y from y- on x- and y+ on x+.
            for (k in 0 until 2) {
                // Several tracks side by side get gates only on the outside.
                val nx = x + if (alongX) (if (k == 0) -1 else 1) else 0
                val ny = y + if (alongX) 0 else (if (k == 0) -1 else 1)
                if (world.inside(nx, ny) && world.crossing(world.index(nx, ny))) continue
                val px = x + if (k == 0) 0.18f else 0.82f
                val py = y + if ((k == 0) == alongX) 0.82f else 0.18f
                // The arm reaches across its lane to just short of the road's middle.
                val ex = if (alongX) px else x + 0.48f + (if (k == 0) 0f else 0.04f)
                val ey = if (alongX) y + 0.48f + (if (k == 0) 0.04f else 0f) else py
                val post = add(items, world, view, px, py, 0f, 0f, CROSSING) ?: continue
                items.removeAt(items.size - 1)
                val h = groundHeight(world, px, py)
                val dx = view.screenX(view.toViewX(ex, ey), view.toViewY(ex, ey), size.width) - post[1]
                val dy = view.screenY(view.toViewX(ex, ey), view.toViewY(ex, ey), h, size.height) - post[2]
                // The post and its lamps go with the arm: on the viewer's side in front of anything on the tile, the other behind it.
                val centre = view.toViewX(x + 0.5f, y + 0.5f) + view.toViewY(x + 0.5f, y + 0.5f)
                val mx = (px + ex) / 2
                val my = (py + ey) / 2
                val near = view.toViewX(mx, my) + view.toViewY(mx, my) > centre
                items += floatArrayOf(centre + (if (near) ARM_NEAR else -ARM_NEAR), post[1], post[2], if (down) 1f else 0f, CROSSING_ARM.toFloat(), 0f, -1f, -1f,
                    dx, dy, lowered, ARM_REACH * TILE_UPRIGHT * view.halfWidth, k.toFloat())
                if (near) {
                    gateItems += items[items.size - 1]
                    gateSpots.add(px)
                    gateSpots.add(py)
                    gateSpots.add(view.toViewX(px, py) + view.toViewY(px, py))
                    gateSpots.add(if (alongX) 1f else 0f)
                    gateSpots.add(r0.toFloat())
                    gateSpots.add(r1.toFloat())
                }
            }
        }
    }
    // Wires over electrified track, close enough in to make out: straight from mast to mast, with a mast at each corner of a curve.
    if (view.halfWidth >= 12f) forTilesOnScreen(world, view) { x, y ->
        val i = world.index(x, y)
        val wired = world.wires[i].toInt()
        if (wired == 0) return@forTilesOnScreen
        val here = lines.at(x, y)
        val masts = !world.crossing(i)
        for (p in Track.PIECES) {
            if (wired and p == 0) continue
            var curved = false
            for (c in here) if (c.sim == p) {
                wireItem(items, world, view, x, y, c, c.from, c.to, masts)
                curved = true
            }
            if (!curved) {
                val e = Track.edges(p)
                wireItem(items, world, view, x, y, null, e and 3, e shr 2, masts)
            }
        }
    }
    // Snow sheds over their track like engine houses, and snow fences, a run of slats parallel to the track nearby.
    val year = Calendar.year(world.startYear, world.day)
    for ((n, tile) in moving.now.sheds.withIndex()) {
        val x = tile % world.width
        val y = tile / world.width
        val along = if (painter.viewEdge(if (world.track[tile].toInt() == Track.X) Track.XP else Track.YP) <= Track.XP) 0 else 1
        val base = minOf(minOf(world.heightAt(x, y), world.heightAt(x + 1, y)), minOf(world.heightAt(x + 1, y + 1), world.heightAt(x, y + 1)))
        // Each shed keeps the look of the year it went up; one from an older save follows the game's year.
        val built = moving.now.shedYears.getOrElse(n) { 0 }.takeIf { it > 0 } ?: year
        val era = if (built >= Atlas.SHED_CONCRETE_FROM) 1 else 0
        tileItem(items, view, x, y, base.toFloat(), DEPOT_DEPTH, Atlas.SHED[era * 2 + along])
    }
    if (view.halfWidth >= 8f) for (tile in moving.now.fences) {
        val x = tile % world.width
        val y = tile / world.width
        val alongX = fenceAlongX(world, x, y)
        val (ax, ay, bx, by) = if (alongX) listOf(x + 0.1f, y + 0.5f, x + 0.9f, y + 0.5f) else listOf(x + 0.5f, y + 0.1f, x + 0.5f, y + 0.9f)
        val h = groundHeight(world, x + 0.5f, y + 0.5f)
        fun sx(px: Float, py: Float) = view.screenX(view.toViewX(px, py), view.toViewY(px, py), size.width)
        fun sy(px: Float, py: Float, ph: Float) = view.screenY(view.toViewX(px, py), view.toViewY(px, py), ph, size.height)
        items += floatArrayOf(view.toViewX(x + 0.5f, y + 0.5f) + view.toViewY(x + 0.5f, y + 0.5f), sx(ax, ay), sy(ax, ay, h), 0f, FENCE.toFloat(), sx(bx, by), sy(bx, by, h), view.step)
    }
    // Engine houses go just in front of everything on their own tile and behind anything on the tile in front.
    for (d in moving.now.depots) {
        val wx = d.tile % world.width
        val wy = d.tile / world.width
        val vx = view.toViewX(wx + 0.5f, wy + 0.5f)
        val vy = view.toViewY(wx + 0.5f, wy + 0.5f)
        val sx = view.screenX(vx - 0.5f, vy - 0.5f, size.width)
        val base = world.heightAt(wx, wy).toFloat()
        // The sprite is anchored on the tile's top corner, half a tile above where a standing thing's would be.
        val sy = view.screenY(vx - 0.5f, vy - 0.5f, base, size.height) + view.halfHeight
        val margin = view.halfWidth * 3
        if (sx < -margin || sx > size.width + margin || sy < -margin || sy > size.height + margin * 2) continue
        val over = if (d.tube) Atlas.TUBE_DEPOT_OVER[painter.viewEdge(d.edge)]
        else if (d.maglev) Atlas.GUIDE_DEPOT_OVER[painter.viewEdge(d.edge)]
        else Atlas.DEPOT_OVER[TileRecorder.depotEra(d.built.takeIf { it > 0 } ?: year) * 4 + painter.viewEdge(d.edge)]
        items += floatArrayOf(vx + vy + DEPOT_DEPTH, sx, sy, over.toFloat(), -1f)
    }
    val v = moving.now.vehicles
    val before = moving.before?.vehicles
    // Where each wagon was on the tick before, by its key.
    val was = HashMap<Int, Int>()
    if (before != null) for (i in 0 until before.count) was[before.key(i)] = i
    // Neighbouring cars of one train, set in the order they show where they meet (CarOrder).
    val chain = carChain
    val chainItems = carChainItems
    chain.clear()
    chainItems.clear()
    var chainKey = -2
    fun settle() {
        chain.settle()
        for (k in 0 until chain.size) chainItems[k][0] = chain.depth[k]
        chain.clear()
        chainItems.clear()
    }
    val lamps = night > 0f && view.halfWidth >= LAMPS_FROM
    lampItems.clear()
    // Sim time in ticks, between the last two views, for turning ships; it stands still while paused.
    val beforeTick = before?.tick ?: v.tick
    turnEase.begin(beforeTick + (v.tick - beforeTick) * moving.between.toDouble(), v.count)
    val gap = maxOf(1L, v.tick - beforeTick).toFloat()
    for (i in 0 until v.count) {
        var x = v.x(i)
        var y = v.y(i)
        var angle = v.angle(i)
        val j = was[v.key(i)]
        var jumped = true
        if (j != null && before != null) {
            val bx = before.x(j)
            val by = before.y(j)
            val far = (x - bx) * (x - bx) + (y - by) * (y - by)
            // Up to a tile a tick (faster than anything flies) is a move, not a jump, for turning.
            jumped = far >= gap * gap
            // Only glide over a short way; a train that's jumped (out of a depot, turned round) just shows where it is.
            // Several ticks a view, it'd cut across the curves in between, so it's shown only where it's been.
            if (far < 1f && gap <= GLIDE_TICKS) {
                x = bx + (x - bx) * moving.between
                y = by + (y - by) * moving.between
                // The angle the short way round, in eighths.
                var turn = angle - before.angle(j)
                if (turn > 4f) turn -= 8f
                if (turn < -4f) turn += 8f
                if (turn > -1.5f && turn < 1.5f) angle = ((before.angle(j) + turn * moving.between) % 8f + 8f) % 8f
            }
        }
        // Ships face whole eighths in the sim; drawn, they turn through the sixteenths toward it. Aircraft turn
        // smoothly in the sim and are drawn at the sixteenth nearest their angle.
        val key = v.key(i)
        if (v.ship(i) >= 0) angle = turnEase.angle(key, v.angle(i), TurnEase.SHIP_RATE, jumped)
        val heading = painter.viewHeading(v.heading(i))
        // On a slope, the straight headings have drawings tilted up or down: sprites 8 on in the vehicle's sheet.
        // Up in the air, an aircraft's drawings with no shadow, at the nearest of 16 headings; its shadow goes on the ground.
        val slope = v.slope(i)
        val h16 = painter.viewHeading16(kotlin.math.round(angle * 2).toInt() % 16)
        if (v.flying(i)) {
            val fly = sheets.flyingCell(v.sprite(i), h16).toFloat()
            add(items, world, view, x, y, fly, FLYING_DEPTH, v.sprite(i), v.deck(i))
            if (lamps) flyingLamps(world, view, items, x, y, angle, v.length(i), v.deck(i))
            add(items, world, view, x + SUN_X * v.deck(i), y + SUN_Y * v.deck(i), fly, -0.4f, v.sprite(i), shadow = true)
            continue
        }
        // Flat, the nearest of 16 headings to its angle; train cars on a curve fall between eighths.
        val cell = if (slope != 0 && heading % 2 == 0) 8 + heading / 2 * 2 + (if (slope > 0) 0 else 1) else sheets.flatCell(v.sprite(i), h16)
        // Sorted by its nearest footprint corner rather than its middle, so a long car in front covers what's behind it;
        // but a car in an engine house stays behind the house. A hangar is drawn with the ground, so an aircraft at its
        // door isn't held back.
        val viewAngle = (angle + 2 * view.turn) * (kotlin.math.PI.toFloat() / 4)
        var reach = CarOrder.reach(v.length(i) / 2, viewAngle)
        val inShed = v.aircraft(i) < 0 && world.depotTiles.containsKey(world.index(x.toInt().coerceIn(0, world.width - 1), y.toInt().coerceIn(0, world.height - 1)))
        if (inShed) {
            reach = minOf(reach, DEPOT_DEPTH - 0.1f - (view.toViewX(x, y) + view.toViewY(x, y) - (view.toViewX(x.toInt() + 0.5f, y.toInt() + 0.5f) + view.toViewY(x.toInt() + 0.5f, y.toInt() + 0.5f))))
        }
        // On a bridge, at its deck's height and in front of the deck.
        val deck = v.deck(i)
        if (deck >= 0f || onRamp(world, x, y)) reach += ON_DECK
        // Going into a tunnel that opens away from the viewer, what's past the mouth's wall is under the hill, and the
        // rest shows behind the wall.
        val mouth = if (backMouths.isEmpty() || deck >= 0f || v.ship(i) >= 0 || v.aircraft(i) >= 0) null
            else backMouths[world.index(x.toInt().coerceIn(0, world.width - 1), y.toInt().coerceIn(0, world.height - 1))]
                ?.takeIf { m -> (x - m[0]) * m[2] + (y - m[1]) * m[3] - v.length(i) / 2 < -MOUTH_IN }
        if (mouth != null) reach = minOf(reach, view.toViewX(mouth[0], mouth[1]) + view.toViewY(mouth[0], mouth[1]) + DEPOT_DEPTH - 0.1f - view.toViewX(x, y) - view.toViewY(x, y))
        val item = add(items, world, view, x, y, cell.toFloat(), reach, v.sprite(i), deck, wreck = v.wrecked(i), mouth = mouth)
        if (lamps && item != null && !inShed && !v.wrecked(i)) lampsOf(world, view, moving.now.spans, item, key, x, y, angle, v.length(i), deck)
        // Train cars on the ground in a row join the chain; anything else ends it.
        val joins = item != null && key >= 0 && deck < 0f && !inShed && mouth == null
        if (!joins || key != chainKey + 1 || key / 256 != chainKey / 256) settle()
        if (joins) {
            railItems += item!!
            railSpots.add(x)
            railSpots.add(y)
            railSpots.add(v.length(i) / 2)
            chain.add(view.toViewX(x, y), view.toViewY(x, y), viewAngle, v.length(i) / 2, item!![0])
            chainItems += item
            chainKey = key
        } else {
            chainKey = -2
            if (item != null && deck < 0f) {
                roadItems += item
                roadSpots.add(x)
                roadSpots.add(y)
            }
        }
    }
    settle()
    turnEase.end()
    if (gateItems.isNotEmpty()) {
        // Sort depths are read after the chains have settled.
        gateCars.clear()
        for (c in railItems.indices) {
            for (k in 0 until 3) gateCars.add(railSpots.data[c * 3 + k])
            gateCars.add(railItems[c][0])
        }
        val s = gateSpots.data
        if (railItems.isNotEmpty()) for (g in gateItems.indices) {
            val o = g * 6
            gateItems[g][0] = gateDepth(gateItems[g][0], s[o], s[o + 1], s[o + 3] == 1f, s[o + 4].toInt(), s[o + 5].toInt(), gateCars.data, gateCars.size / 4)
        }
        // Road vehicles waiting at a near gate go just in front of it, once its depth is set.
        for (c in roadItems.indices) {
            val x = roadSpots.data[c * 2]
            val y = roadSpots.data[c * 2 + 1]
            for (g in gateItems.indices) {
                val o = g * 6
                if (abs(x - s[o]) >= ROAD_NEAR || abs(y - s[o + 1]) >= ROAD_NEAR) continue
                roadItems[c][0] = waitingDepth(roadItems[c][0], x, y, gateItems[g][0], s[o], s[o + 1], s[o + 2], s[o + 3] == 1f, s[o + 4].toInt(), s[o + 5].toInt())
            }
        }
    }
    // Lamps go by their vehicle's depth once it's settled.
    for (l in lampItems) {
        l.item[0] = l.of[0] + l.item[0]
        items += l.item
    }
    lampItems.clear()
    val lit = if (view.halfWidth >= LIT_FROM) litPieces(world, view, moving, items) else emptyList()
    items.sortBy { it[0] }
    val cover = sheets.get(level)?.let { Cover(world, view, level, it, look) }
    live.begin(level, hw, scale, depthSpan(view.viewWidth, view.viewHeight))
    if (cover != null) live.inGarage = cover::inGarage
    val w = size.width
    val h = size.height
    val hidden = live::hide
    val hide = { vx: Float, vy: Float, l: Float, t: Float, r: Float, b: Float -> cover?.standing(vx, vy, l, t, r, b, w, h, hidden); Unit }
    liveItems(items, lit, view.halfWidth, live, hide) { vx, vy, l, t, r, b -> cover?.rects(vx, vy, l, t, r, b, w, h, live::takeCover, live::cover) }
}

/** Draws [it] if it's one of the items drawn as shapes, and returns whether it was. */
private fun Pen.drawShape(it: FloatArray, hw: Float): Boolean {
    when (val model = it[4].toInt()) {
        WIRE -> drawWire(it, hw)
        LIT -> {
            drawLit(it[1], it[2], it[5], it[6], hw, true, StrokeCap.Butt)
            drawLit(it[1], it[2], it[5], it[6], hw, false, StrokeCap.Butt)
        }
        FENCE -> drawFence(it)
        FIRE -> drawFire(it[3].toInt(), it[1], it[2], hw)
        BOARD -> drawBoard(it[3].toInt(), it[1], it[2], hw)
        WAYPOINT -> drawWaypoint(it[1], it[2], hw)
        BUOY -> drawBuoy(it[1], it[2], hw)
        CROSSING_ARM -> {
            drawCrossingGate(it, hw)
            drawCrossingArm(it, hw)
        }
        else -> return false
    }
    return true
}

/**
 * The sorted [items] and the reserved track on the ground, [lit], into [live] in the order the canvas draws them:
 * the track first, edges then lights, then the items. Vehicles on the ground and the track are cut by the buildings
 * [cut] puts in front of their view point, near enough to the rect given (left, top, right, bottom) to matter, as
 * the canvas clips them. Signals on the ground are cut by the rects [hide] gives [LiveBuilder.hide], everything
 * standing in front of their view point.
 */
internal fun liveItems(
    items: List<FloatArray>, lit: List<FloatArray>, hw: Float, live: LiveBuilder,
    hide: (Float, Float, Float, Float, Float, Float) -> Unit = { _, _, _, _, _, _ -> },
    cut: (Float, Float, Float, Float, Float, Float) -> Unit,
) {
    for (l in lit) cut(l[0], l[1], minOf(l[2], l[4]) - hw, minOf(l[3], l[5]) - hw, maxOf(l[2], l[4]) + hw, maxOf(l[3], l[5]) + hw)
    live.bright = true
    for (edge in EDGE_FIRST) for (l in lit) {
        live.z = live.cut(l[0], l[1])
        live.drawLit(l[2], l[3], l[4], l[5], hw, edge, StrokeCap.Round)
    }
    live.z = 1f
    for (it in items) {
        if (it[4].toInt() == GLOW) {
            val low = it[12] >= 0f
            val rx = abs(it[5]) + abs(it[7])
            val ry = abs(it[6]) + abs(it[8])
            if (low) cut(it[12], it[13], it[1] - rx, it[2] - ry, it[1] + rx, it[2] + ry)
            live.z = if (low) live.cut(it[12], it[13]) else 1f
            live.glow(Color(it[9], it[10], it[11]), it[1], it[2], it[5], it[6], it[7], it[8])
            live.z = 1f
            continue
        }
        // Signals, boards, fires and lit track are read or shine by night too.
        live.bright = it[4].toInt().let { m -> if (m == SIGNALS) it[3].toInt() in SIGNAL_CELLS else m < 0 && m != WIRE && m != FENCE }
        if (live.drawShape(it, hw)) continue
        val model = it[4].toInt()
        if (model < 0) {
            // A signal on the ground, close enough in to make out, and its band are cut on the CPU by whatever stands
            // in front, so the trees that cut it don't cut the vehicles; the rest of the sheet isn't cut.
            val low = it.size > 7 && it[6] >= 0f && hw >= SIGNAL_CUT_FROM
            if (low) hide(it[6], it[7], it[1] - hw, it[2] - hw * 3f, it[1] + hw, it[2] + hw * 0.5f)
            val drawn = live.sprite(SIGNALS, it[3].toInt(), it[1], it[2])
            if (drawn && it.size > 5 && it[5] > 0f) live.drawBand(it[5].toInt() - 1, it[3].toInt(), it[1], it[2], hw)
            live.clearHidden()
            continue
        }
        val low = it[6] >= 0f
        if (low) cut(it[6], it[7], it[1] - hw * 1.5f, it[2] - hw * 2f, it[1] + hw * 1.5f, it[2] + hw)
        val mode = if (it[5] == 1f) LIVE_SHADOW else if (it[5] == 2f) LIVE_WRECK else LIVE_PLAIN
        if (it.size > 10) hideBelow(live, it, hw)
        live.sprite(model, it[3].toInt(), it[1], it[2], mode, if (low) it[6] else -1f, if (low) it[7] else -1f)
        live.clearHidden()
    }
}

/** The signals' own cells on the signals sheet, which bridges and tunnel mouths share. */
private val SIGNAL_CELLS = (Atlas.SIGNAL + Atlas.SIGNAL_LIGHT).toHashSet()

private val EDGE_FIRST = booleanArrayOf(true, false)

/** Items that aren't sprites: a waypoint's post, wires over a piece of track, etc. */
private const val WAYPOINT = -3
private const val WIRE = -4
private const val FIRE = -5
private const val BOARD = -6
private const val FENCE = -7
private const val BUOY = -8
private const val LIT = -9
private const val CROSSING = -10
private const val CROSSING_ARM = -11
/** A lamp or its light on the ground: depth, x, y, 0, GLOW, two half axes on screen, red, green, blue, and the view point it's cut at or -1. */
internal const val GLOW = -12
/** Aircraft in the air go over everything; their shadows fall a little off from under them, by height, as the sun stands. */
private const val FLYING_DEPTH = 1000f
private const val SUN_X = 0.06f
private const val SUN_Y = 0.1f

/** Signals are cut by what stands in front from this zoom in. */
private const val SIGNAL_CUT_FROM = 8f

/** Reserved track is drawn from this zoom in. */
private const val LIT_FROM = 8f

/** The reserved pieces as world numbers, nine to a run: tile x and y, the two ends' x, y and height, and 1 on a bridge. */
private class LitCache(var world: World?, var reserved: Int, var touches: Int, var geometry: FloatArray, var size: Int)

private val litCache = LitCache(null, 0, 0, FloatArray(0), 0)

/** The reserved keys of the last rebuild, for looking up whether a piece is reserved. */
private val litKeys = IntSet()

/**
 * The geometry of the pieces in [keys], worked out again only when they or the map change, into [LitCache.geometry]
 * up to [LitCache.size].
 */
private fun litGeometry(world: World, keys: IntArray): LitCache {
    val reserved = keys.contentHashCode()
    val touches = world.touches
    litCache.let { if (it.world === world && it.reserved == reserved && it.touches == touches) return it }
    litKeys.clear()
    for (k in keys) litKeys.add(k)
    val lines = DrawLines.of(world)
    val need = keys.size * 18 * MAX_SEGMENTS
    if (litCache.geometry.size < need) litCache.geometry = FloatArray(maxOf(need, litCache.geometry.size * 2))
    val out = litCache.geometry
    var n = 0
    for (k in keys) {
        val tile = keyTile(k)
        val x = tile % world.width
        val y = tile / world.width
        // On a bridge, at its deck's height; the sim leaves out those in tunnels.
        val deck = if (keyLevel(k) == 1) (world.deck[tile]?.let { world.spans.getOrNull(it) }?.takeIf { !it.tunnel } ?: continue) else null
        val e = Track.edges(keyPiece(k))
        val a = e and 3
        val b = e shr 2
        val pieces = world.track[tile].toInt()
        val ha = (deck?.height ?: world.edgeHeight(x, y, pieces, a)) + RAIL_TOP
        val hb = (deck?.height ?: world.edgeHeight(x, y, pieces, b)) + RAIL_TOP
        // A straight with a branch line (an eased turnout) lights the line the reserved path takes: the branch if the piece
        // past the switch is reserved, else the through line, both if both are.
        var through: TileCurve? = lines.lineOf(x, y, keyPiece(k))
        var branch: TileCurve? = null
        if (deck == null) for (c in lines.at(x, y)) if (c.sim == keyPiece(k) && c.via != 0) branch = c
        if (branch != null) {
            val far = tile + Track.dx(branch.to) + Track.dy(branch.to) * world.width
            val taken = litKeys.contains(pieceKey(far, branch.via))
            val straight = litKeys.contains(pieceKey(far, keyPiece(k)))
            if (taken && !straight) through = null else if (!taken) branch = null
        }
        for (pass in 0..1) {
            val curve = if (pass == 0) through else branch
            if (curve == null && (pass == 1 || branch != null && through == null)) continue
            val parts = if (curve == null) 1 else segments(curve)
            val from = curve?.from ?: a
            val h0 = if (from == a) ha else hb
            val h1 = if (from == a) hb else ha
            var px = x + (if (curve == null) Track.edgeX4(a) / 4f else curve.ctrl[0].toFloat())
            var py = y + (if (curve == null) Track.edgeY4(a) / 4f else curve.ctrl[1].toFloat())
            for (j in 1..parts) {
                val qx: Float
                val qy: Float
                if (curve == null) {
                    qx = x + Track.edgeX4(b) / 4f
                    qy = y + Track.edgeY4(b) / 4f
                } else {
                    curve.poseInto(from, curve.length * j / parts, pose)
                    qx = x + pose[0].toFloat()
                    qy = y + pose[1].toFloat()
                }
                out[n] = x.toFloat()
                out[n + 1] = y.toFloat()
                out[n + 2] = px
                out[n + 3] = py
                out[n + 4] = h0 + (h1 - h0) * (j - 1) / parts
                out[n + 5] = qx
                out[n + 6] = qy
                out[n + 7] = h0 + (h1 - h0) * j / parts
                out[n + 8] = if (deck != null) 1f else 0f
                n += 9
                px = qx
                py = qy
            }
        }
    }
    litCache.world = world
    litCache.reserved = reserved
    litCache.touches = touches
    litCache.size = n
    return litCache
}

/** A set of ints, open addressed, cleared and filled again without making garbage. */
private class IntSet {
    private var slots = IntArray(64)
    private var used = BooleanArray(64)
    private var count = 0

    fun clear() {
        used.fill(false)
        count = 0
    }

    fun add(v: Int) {
        if ((count + 1) * 2 > slots.size) grow()
        var i = slot(v)
        while (used[i]) {
            if (slots[i] == v) return
            i = (i + 1) and (slots.size - 1)
        }
        used[i] = true
        slots[i] = v
        count++
    }

    fun contains(v: Int): Boolean {
        var i = slot(v)
        while (used[i]) {
            if (slots[i] == v) return true
            i = (i + 1) and (slots.size - 1)
        }
        return false
    }

    private fun slot(v: Int) = (v * -0x61c88647 ushr 7) and (slots.size - 1)

    private fun grow() {
        val oldSlots = slots
        val oldUsed = used
        slots = IntArray(oldSlots.size * 2)
        used = BooleanArray(oldSlots.size * 2)
        count = 0
        for (i in oldSlots.indices) if (oldUsed[i]) add(oldSlots[i])
    }
}

/**
 * The reserved pieces on screen, each from one end to the other along its middle at the height of the rails. Those on
 * the ground come back as view x, view y and the ends on screen; those on a bridge go into [items], just over its deck.
 */
private fun DrawScope.litPieces(world: World, view: View, moving: Moving, items: ArrayList<FloatArray>): List<FloatArray> {
    val keys = moving.now.reserved
    if (keys.isEmpty()) return emptyList()
    val lit = litGeometry(world, keys)
    val g = lit.geometry
    val out = ArrayList<FloatArray>()
    val margin = view.halfWidth * 2
    val w = size.width
    val h = size.height
    var n = 0
    while (n < lit.size) {
        val ax = g[n + 2]
        val ay = g[n + 3]
        val bx = g[n + 5]
        val by = g[n + 6]
        val x1 = view.screenX(view.toViewX(ax, ay), view.toViewY(ax, ay), w)
        val y1 = view.screenY(view.toViewX(ax, ay), view.toViewY(ax, ay), g[n + 4], h)
        val x2 = view.screenX(view.toViewX(bx, by), view.toViewY(bx, by), w)
        val y2 = view.screenY(view.toViewX(bx, by), view.toViewY(bx, by), g[n + 7], h)
        if (maxOf(x1, x2) >= -margin && minOf(x1, x2) <= w + margin && maxOf(y1, y2) >= -margin && minOf(y1, y2) <= h + margin) {
            val vx = view.toViewX(g[n] + 0.5f, g[n + 1] + 0.5f)
            val vy = view.toViewY(g[n] + 0.5f, g[n + 1] + 0.5f)
            if (g[n + 8] > 0f) items += floatArrayOf(vx + vy + DECK_DEPTH + 0.05f, x1, y1, 0f, LIT.toFloat(), x2, y2)
            else out += floatArrayOf(vx, vy, x1, y1, x2, y2)
        }
        n += 9
    }
    return out
}

/** A lit line along a reserved piece from ([x1], [y1]) to ([x2], [y2]) on screen: its dark [edge], or the light over it. */
private fun Pen.drawLit(x1: Float, y1: Float, x2: Float, y2: Float, hw: Float, edge: Boolean, cap: StrokeCap) {
    val w = maxOf(1.2f, hw * 0.06f)
    if (edge) line(LIT_EDGE, x1, y1, x2, y2, w * 2.2f, cap)
    else line(LIT_LIGHT, x1, y1, x2, y2, w, cap)
}

/** Reserved track's light, warm white to read on grass and in the dark, and its edge, to read on snow. */
private val LIT_LIGHT = Color(0xfffff4c0)
private val LIT_EDGE = Color(0xa0302010)
/** How far above the bed the rails' tops are, in steps. */
private const val RAIL_TOP = 0.15f

/** A buoy: a red can on the water, with a white band. */
private fun Pen.drawBuoy(x: Float, y: Float, hw: Float) {
    val u = hw / 16f
    rect(Color(0xffc8302a), x - 1.6f * u, y - 5f * u, 3.2f * u, 5f * u)
    rect(Color(0xfff4f4f0), x - 1.6f * u, y - 3.4f * u, 3.2f * u, 1f * u)
    rectEdge(Color(0xff2a2a2a), x - 1.6f * u, y - 5f * u, 3.2f * u, 5f * u, 0.4f * u)
}

/**
 * A level crossing's gate arm, red and white, pivoted low on its post. Item: depth, the post's foot on screen, lit, CROSSING_ARM,
 * cut-away, two unused, the lowered arm's reach on screen as x and y, how far down it is (0 up to 1 down), its length
 * standing up and which post.
 */
private fun Pen.drawCrossingArm(it: FloatArray, hw: Float) {
    val x = it[1]
    val y = it[2]
    val u = hw / 32f
    // The arm swings in the upright plane over its lowered line.
    val a = (1f - it[10]) * (kotlin.math.PI.toFloat() / 2f)
    val c = kotlin.math.cos(a)
    val s = kotlin.math.sin(a)
    // Pivot about 1 m up and a little out from the post towards the road, so the raised arm stands beside it.
    val reach = maxOf(kotlin.math.hypot(it[8], it[9]), 0.001f)
    val pivot = Offset(x + it[8] / reach * 1.8f * u, y + it[9] / reach * 1.8f * u - 2.8f * u)
    val end = Offset(pivot.x + it[8] * c, pivot.y + it[9] * c - it[11] * s)
    val wide = maxOf(1.5f * u, 1f)
    line(Color(0xff2a2a2a), pivot.x, pivot.y, end.x, end.y, wide + maxOf(0.6f * u, 0.5f), StrokeCap.Round)
    val n = 6
    for (k in 0 until n) {
        val f0 = k / n.toFloat()
        val f1 = (k + 1) / n.toFloat()
        line(if (k % 2 == 0) Color(0xfff4f4f0) else Color(0xffd03028), pivot.x + (end.x - pivot.x) * f0, pivot.y + (end.y - pivot.y) * f0,
            pivot.x + (end.x - pivot.x) * f1, pivot.y + (end.y - pivot.y) * f1, wide, StrokeCap.Butt)
    }
}

/**
 * A level crossing's post with two red lamps, flashing in turn about once a second while lit. Drawn from the arm item: depth,
 * foot on screen, lit and which post (cells 3 and 12 of the arm item that draws it).
 */
private fun Pen.drawCrossingGate(it: FloatArray, hw: Float) {
    val x = it[1]
    val y = it[2]
    val u = hw / 32f
    val lit = it[3] == 1f
    if (lit) ClockDrawn.any = true
    line(Color(0xff3a3a3a), x, y, x, y - 12f * u, 1.2f * u)
    line(Color(0xff2a2a2a), x - 3.5f * u, y - 12f * u, x + 3.5f * u, y - 12f * u, 1.6f * u)
    // The posts across the road flash opposite each other.
    val left = ((flicker.elapsedNow().inWholeMilliseconds / 500) % 2 == 0L) == (it[12] == 0f)
    for (k in 0 until 2) {
        val on = lit && (k == 0) == left
        val lx = x + (if (k == 0) -3f else 3f) * u
        val ly = y - 12f * u
        if (on) circle(Color(0x60ff3020), 3.2f * u, lx, ly)
        circle(if (on) Color(0xffff3a28) else Color(0xff5a1810), 1.5f * u, lx, ly)
    }
}

private fun IntArray.containsSorted(tile: Int): Boolean {
    var first = 0
    var last = size - 1
    while (first <= last) {
        val mid = (first + last) ushr 1
        val found = this[mid]
        if (found < tile) first = mid + 1
        else if (found > tile) last = mid - 1
        else return true
    }
    return false
}

/**
 * Each level crossing's gate on screen, by tile: -1 down and -2 up since first seen, or when it last changed in
 * thousandths of a game tick shifted up one, with 1 in the low bit going down. Drawing only, on the UI thread.
 */
private val gates = HashMap<Int, Long>()
/** How long a gate arm takes to go down or up, in game ticks (1.2 s at normal speed). */
private const val GATE_TICKS = 36
/** How far in front of or behind the tile's middle a gate arm is drawn, in view depth. */
private const val ARM_NEAR = 0.9f

/**
 * A near level crossing gate's [depth], moved in front of the train cars whose footprint passes its post at
 * ([postX], [postY]), as the post stands beside the track on the viewer's side. The road runs along x if [alongX], over
 * a run of crossing tiles from [r0] to [r1] along it. [cars] holds x, y, half length and depth for [carCount] cars.
 */
internal fun gateDepth(depth: Float, postX: Float, postY: Float, alongX: Boolean, r0: Int, r1: Int, cars: FloatArray, carCount: Int): Float {
    var d = depth
    for (c in 0 until carCount) {
        val across = if (alongX) cars[c * 4] else cars[c * 4 + 1]
        val along = if (alongX) cars[c * 4 + 1] - postY else cars[c * 4] - postX
        if (across < r0 || across >= r1 + 1 || abs(along) >= cars[c * 4 + 2] + CarOrder.HALF_WIDTH) continue
        d = maxOf(d, cars[c * 4 + 3] + CarOrder.NUDGE)
    }
    return d
}

/**
 * The [depth] of a road vehicle at ([x], [y]) next to a near gate at [gate] depth with its post at ([postX], [postY]),
 * [postDepth] deep, on a crossing run like [gateDepth]'s: just in front of the gate if it's within [ROAD_NEAR] tiles of
 * the post, off the run on the post's side and with its nearest corner nearer than the post, as one waiting there is.
 */
internal fun waitingDepth(depth: Float, x: Float, y: Float, gate: Float, postX: Float, postY: Float, postDepth: Float, alongX: Boolean,
                          r0: Int, r1: Int): Float {
    if (depth <= postDepth || (x - postX) * (x - postX) + (y - postY) * (y - postY) >= ROAD_NEAR * ROAD_NEAR) return depth
    val across = if (alongX) x else y
    // A waiting vehicle's middle is on the run's edge; one past the post is on the run.
    // The post is in the high half of its tile at the run's high end, the low half at its low end.
    val outside = if ((if (alongX) postX else postY) >= r1 + 0.5f) across >= r1 + 1 - EDGE_SLACK else across <= r0 + EDGE_SLACK
    // Nearer ones stay in front of those ahead of them in the queue.
    return if (outside) maxOf(depth, gate + CarOrder.NUDGE + (depth - postDepth) * CarOrder.NUDGE) else depth
}
/** How near a gate's post a road vehicle is put in front of it, in tiles: one waiting on the next road tile. */
private const val ROAD_NEAR = 1.5f
/** How far onto the run a waiting vehicle's middle may be, in tiles, for rounding. */
private const val EDGE_SLACK = 0.02f
/** A gate arm's length, in tiles, and a tile's length stood upright on screen, in half widths (sqrt 2 times cos 30). */
private const val ARM_REACH = 0.3f
private const val TILE_UPRIGHT = 1.225f

/** Whether a snow fence on ([x], [y]) runs along x: the way the nearest track does, or across the wind if there's none near. */
private fun fenceAlongX(world: World, x: Int, y: Int): Boolean {
    for (r in 1..4) for (dy in -r..r) for (dx in -r..r) {
        if (maxOf(kotlin.math.abs(dx), kotlin.math.abs(dy)) != r || !world.inside(x + dx, y + dy)) continue
        val t = world.track[world.index(x + dx, y + dy)].toInt()
        if (t == Track.X) return true
        if (t == Track.Y) return false
    }
    return false
}

/** A fence item: two rails between its ends, slats along them, 0.6 step high (about 2 m). */
private fun Pen.drawFence(it: FloatArray) {
    val step = it[7]
    val tall = step * 0.6f
    val wood = Color(0xff6a5038)
    val n = 9
    for (k in 0..n) {
        val t = k / n.toFloat()
        val x = it[1] + (it[5] - it[1]) * t
        val y = it[2] + (it[6] - it[2]) * t
        line(wood, x, y, x, y - tall, step / 6f)
    }
    for (f in floatArrayOf(0.3f, 0.8f)) line(Color(0xff4a3828), it[1], it[2] - tall * f, it[5], it[6] - tall * f, step / 10f)
}

/** Flames licking up from a burning tile, flickering, and smoke rising off it; [seed] keeps tiles from flickering together. */
private fun Pen.drawFire(seed: Int, x: Float, y: Float, hw: Float) {
    ClockDrawn.any = true
    val u = hw / 16f
    val t = (flicker.elapsedNow().inWholeMilliseconds % 100_000) / 1000f
    for (k in 0 until 5) {
        val r = ((seed * 31 + k * 17) and 255) / 255f
        val fx = x + (r - 0.5f) * 12f * u
        val tall = (4f + 3f * kotlin.math.sin(t * 9f + k * 1.7f + seed)) * u
        corners[0] = fx - 1.6f * u; corners[1] = y
        corners[2] = fx; corners[3] = y - tall
        corners[4] = fx + 1.6f * u; corners[5] = y
        shape(if (k % 2 == 0) Color(0xe0f06a1a) else Color(0xd0f8c030), corners, 3)
    }
    for (k in 0 until 3) {
        val rise = ((t * 0.6f + k / 3f + (seed and 7) / 8f) % 1f)
        circle(Color(0x50606060).copy(alpha = 0.35f * (1f - rise)), (2f + rise * 6f) * u, x + rise * 6f * u, y - 6f * u - rise * 22f * u)
    }
}

/** A board beside the track: yellow for a slow order, red and white across it for a closure. */
private fun Pen.drawBoard(kind: Int, x: Float, y: Float, hw: Float) {
    val u = hw / 32f
    line(Color(0xff3a3a3a), x, y, x, y - 9f * u, 1.2f * u)
    if (kind == 1) {
        rect(Color(0xfff0c030), x - 3f * u, y - 13f * u, 6f * u, 5f * u)
        rectEdge(Color(0xff2a2a2a), x - 3f * u, y - 13f * u, 6f * u, 5f * u, 0.6f * u)
    } else {
        for (k in 0 until 4) rect(if (k % 2 == 0) Color(0xffd03a2a) else Color(0xfff4f4f0), x - 8f * u + k * 4f * u, y - 9f * u, 4f * u, 2.5f * u)
    }
}

private val flicker = kotlin.time.TimeSource.Monotonic.markNow()
/** Corners of a flame or a waypoint's diamond, reused; drawing only, on the UI thread. */
private val corners = FloatArray(8)
/** How high the contact wire hangs over the rails, in steps: on top of a raised pantograph (2.26-2.27). */
private const val WIRE_HEIGHT = 2.28f

/** Calls [block] with every tile that could show on screen, from the screen's corners on the map at sea level and the highest land. */
private inline fun DrawScope.forTilesOnScreen(world: World, view: View, block: (Int, Int) -> Unit) {
    var minX = Float.MAX_VALUE; var maxX = -Float.MAX_VALUE
    var minY = Float.MAX_VALUE; var maxY = -Float.MAX_VALUE
    for (px in floatArrayOf(0f, size.width)) for (py in floatArrayOf(0f, size.height)) for (ht in floatArrayOf(0f, World.MAX_HEIGHT.toFloat())) {
        val a = (px - size.width / 2) / view.halfWidth
        val b = (py - size.height / 2 + ht * view.step) / view.halfHeight
        val vx = view.focusViewX() + (a + b) / 2
        val vy = view.focusViewY() + (b - a) / 2
        val wx = view.toWorldX(vx, vy)
        val wy = view.toWorldY(vx, vy)
        minX = minOf(minX, wx); maxX = maxOf(maxX, wx); minY = minOf(minY, wy); maxY = maxOf(maxY, wy)
    }
    for (y in maxOf(0, minY.toInt() - 1)..minOf(world.height - 1, maxY.toInt() + 1)) for (x in maxOf(0, minX.toInt() - 1)..minOf(world.width - 1, maxX.toInt() + 1)) block(x, y)
}

private val pose = DoubleArray(4)
private val pose2 = DoubleArray(4)
private val wx = DoubleArray(MAX_SPANS + 1)
private val wy = DoubleArray(MAX_SPANS + 1)
private val wf = DoubleArray(MAX_SPANS + 1)
private val wd = DoubleArray(2 * (MAX_SPANS + 1))

/**
 * A piece's wire on tile ([x], [y]) from edge [a] to edge [b]. The wire runs straight from mast to mast: a straight piece
 * has one run, a curve is split in as many runs as keep each within WIRE_SAG of the drawn line (two at least on a sharp
 * bend), with a mast at each corner, on the outside of the bend and its arm out to the wire over the track. No masts on a
 * level crossing tile. Item: depth, first point on screen, 0, WIRE, mast count, point count, then per mast its x, foot, top
 * and wire point on screen, then the wire's points on screen, x and y.
 */
private fun DrawScope.wireItem(items: ArrayList<FloatArray>, world: World, view: View, x: Int, y: Int, curve: TileCurve?, a: Int, b: Int, masts: Boolean) {
    fun sx(px: Float, py: Float) = view.screenX(view.toViewX(px, py), view.toViewY(px, py), size.width)
    fun sy(px: Float, py: Float, h: Float) = view.screenY(view.toViewX(px, py), view.toViewY(px, py), h, size.height)
    val pieces = world.track[world.index(x, y)].toInt()
    val ha = world.edgeHeight(x, y, pieces, a) + WIRE_HEIGHT
    val hb = world.edgeHeight(x, y, pieces, b) + WIRE_HEIGHT
    val ax = x + Track.edgeX4(a) / 4f
    val ay = y + Track.edgeY4(a) / 4f
    val x1 = sx(ax, ay)
    val y1 = sy(ax, ay, ha)
    if (x1 < -view.halfWidth * 2 || x1 > size.width + view.halfWidth * 2 || y1 < -view.halfWidth * 2 || y1 > size.height + view.halfWidth * 4) return
    // The wire's corners in tile terms, and how far along each is.
    var n = 1
    if (curve == null) {
        wx[0] = ax.toDouble() - x; wy[0] = ay.toDouble() - y; wf[0] = 0.0
        wx[1] = Track.edgeX4(b) / 4.0; wy[1] = Track.edgeY4(b) / 4.0; wf[1] = 1.0
    } else {
        val c = wireCorners(curve)
        n = c[0].toInt()
        val rev = curve.from != a
        for (k in 0..n) {
            val j = if (rev) n - k else k
            wx[k] = c[1 + 2 * j]; wy[k] = c[2 + 2 * j]; wf[k] = k.toDouble() / n
        }
    }
    // The far end also gets a mast where the tile past it is a level crossing, which takes none.
    val nx = x + Track.dx(b)
    val ny = y + Track.dy(b)
    val beforeCrossing = world.inside(nx, ny) && world.crossing(world.index(nx, ny))
    var count = 0
    for (k in 0..n) if (masts && wantsMast(k, n, b, beforeCrossing)) count++
    val item = FloatArray(7 + 5 * count + 2 * (n + 1))
    val base = 7 + 5 * count
    for (k in 0..n) {
        val px = x + wx[k].toFloat()
        val py = y + wy[k].toFloat()
        item[base + 2 * k] = sx(px, py)
        item[base + 2 * k + 1] = sy(px, py, ha + (hb - ha) * wf[k].toFloat())
    }
    var m = 0
    for (k in 0..n) {
        if (!masts || !wantsMast(k, n, b, beforeCrossing)) continue
        // The wire's direction here and which way the track bends, to put the mast outside.
        val i0 = maxOf(k - 1, 0)
        val i1 = minOf(k + 1, n)
        var dx0 = wx[k] - wx[i0]
        var dy0 = wy[k] - wy[i0]
        var dx1 = wx[i1] - wx[k]
        var dy1 = wy[i1] - wy[k]
        var l0 = hypot(dx0, dy0)
        var l1 = hypot(dx1, dy1)
        if (l0 < 1e-9) { dx0 = dx1; dy0 = dy1; l0 = l1 }
        if (l1 < 1e-9) { dx1 = dx0; dy1 = dy0; l1 = l0 }
        dx0 /= l0; dy0 /= l0; dx1 /= l1; dy1 /= l1
        var turn = dx0 * dy1 - dy0 * dx1
        if (curve != null && (k == 0 || k == n)) {
            // At an end the bend is read from the curve's own direction there, going on from a, against the run.
            val c = wireCorners(curve)
            val ends = 3 + 2 * n
            val at = if ((k == 0) != (curve.from != a)) ends else ends + 2
            val sign = if (curve.from != a) -1.0 else 1.0
            val ex = sign * c[at]
            val ey = sign * c[at + 1]
            turn = if (k == 0) ex * dy1 - ey * dx1 else dx0 * ey - dy0 * ex
        }
        val side = if (turn > 0.05) -1f else 1f
        var ux = dx0 + dx1
        var uy = dy0 + dy1
        val ul = hypot(ux, uy)
        if (ul < 1e-9) { ux = dx1; uy = dy1 } else { ux /= ul; uy /= ul }
        val mx = x + wx[k].toFloat() - uy.toFloat() * MAST_OFF * side
        val my = y + wy[k].toFloat() + ux.toFloat() * MAST_OFF * side
        val hv = ha + (hb - ha) * wf[k].toFloat()
        val o = 7 + 5 * m
        item[o] = sx(mx, my)
        item[o + 1] = sy(mx, my, hv - WIRE_HEIGHT)
        item[o + 2] = sy(mx, my, hv + 0.3f)
        item[o + 3] = item[base + 2 * k]
        item[o + 4] = item[base + 2 * k + 1]
        m++
    }
    val midK = n / 2
    val mid = x + wx[midK].toFloat()
    val midY = y + wy[midK].toFloat()
    item[0] = view.toViewX(mid, midY) + view.toViewY(mid, midY) + 0.3f
    item[1] = item[base]
    item[2] = item[base + 1]
    item[4] = WIRE.toFloat()
    item[5] = count.toFloat()
    item[6] = (n + 1).toFloat()
    items += item
}

/**
 * Whether corner [k] of [n] runs gets a mast: the first end and inner corners, and the second end, at edge [b], where
 * that is a low edge (the tile on the other side owns a high one) or the tile past it is a level crossing.
 */
private fun wantsMast(k: Int, n: Int, b: Int, beforeCrossing: Boolean): Boolean = k < n || b and 1 == 0 || beforeCrossing

/**
 * The corners of [curve]'s wire from its [TileCurve.from] end, kept on the curve: the run count n, each corner's x and
 * y, then the curve's direction at its from end and at its far end.
 */
private fun wireCorners(curve: TileCurve): DoubleArray {
    curve.drawCache?.let { return it }
    val n = wireRuns(curve, curve.from)
    val c = DoubleArray(3 + 2 * n + 4)
    c[0] = n.toDouble()
    for (k in 0..n) {
        curve.poseInto(curve.from, curve.length * wd[k], pose)
        c[1 + 2 * k] = pose[0]
        c[2 + 2 * k] = pose[1]
    }
    curve.poseInto(curve.from, 0.0, pose)
    curve.poseInto(curve.from, curve.length, pose2)
    c[3 + 2 * n] = pose[2]
    c[4 + 2 * n] = pose[3]
    c[5 + 2 * n] = pose2[2]
    c[6 + 2 * n] = pose2[3]
    curve.drawCache = c
    return c
}

/**
 * Splits [curve], measured from edge [from], into straight runs: the fewest that keep the line within WIRE_SAG of the
 * curve, two at least where it turns more than 60 degrees. Fills [wd] with each corner's share of the length (0 to 1)
 * and returns the number of runs.
 */
private fun wireRuns(curve: TileCurve, from: Int): Int {
    curve.poseInto(from, 0.0, pose)
    curve.poseInto(from, curve.length, pose2)
    val chord = hypot(curve.ctrl[6] - curve.ctrl[0], curve.ctrl[7] - curve.ctrl[1])
    var n = 1
    if (curve.length - chord >= 0.002) {
        val minRuns = if (pose[2] * pose2[2] + pose[3] * pose2[3] < 0.5) 2 else 1
        n = MAX_SPANS
        for (m in minRuns..MAX_SPANS) if (wireSag(curve, from, m) <= WIRE_SAG) { n = m; break }
    }
    for (k in 0..n) wd[k] = k.toDouble() / n
    return n
}

/** The furthest the straight runs of [curve] cut into [m] equal runs stray from it. */
private fun wireSag(curve: TileCurve, from: Int, m: Int): Double {
    var worst = 0.0
    curve.poseInto(from, 0.0, pose)
    var x0 = pose[0]
    var y0 = pose[1]
    for (j in 1..m) {
        curve.poseInto(from, curve.length * j / m, pose)
        val x1 = pose[0]
        val y1 = pose[1]
        val len = hypot(x1 - x0, y1 - y0)
        if (len > 1e-9) for (q in 1..3) {
            curve.poseInto(from, curve.length * (j - 1 + q / 4.0) / m, pose2)
            worst = maxOf(worst, abs((pose2[0] - x0) * (y1 - y0) - (pose2[1] - y0) * (x1 - x0)) / len)
        }
        x0 = x1
        y0 = y1
    }
    return worst
}

private const val MAX_SPANS = 8
private const val WIRE_SAG = 0.12
private const val MAST_OFF = 0.32f
private const val MAX_SEGMENTS = 10

/** How many straight pieces a curve is drawn in: one for a straight line, else about eight to the tile. */
private fun segments(c: TileCurve): Int {
    val chord = hypot(c.ctrl[6] - c.ctrl[0], c.ctrl[7] - c.ctrl[1])
    return if (c.length - chord < 0.002) 1 else (c.length * 8).toInt().coerceIn(3, MAX_SEGMENTS)
}

/** Draws a wire item: the mast from the ground up, its arm out to the wire, and the wire. */
private fun Pen.drawWire(it: FloatArray, hw: Float) {
    val u = hw / 40f
    val mast = Color(0xff4a4e52)
    val masts = it[5].toInt()
    for (m in 0 until masts) {
        val o = 7 + 5 * m
        line(mast, it[o], it[o + 1], it[o], it[o + 2], 2.2f * u)
        line(mast, it[o], it[o + 2], it[o + 3], it[o + 4], 1.2f * u)
    }
    val wire = Color(0xff2a2c2e)
    var k = 7 + 5 * masts
    while (k + 3 < it.size) {
        line(wire, it[k], it[k + 1], it[k + 2], it[k + 3], 1f * u)
        k += 2
    }
}

/** A waypoint's post with a diamond on top, standing at ([x], [y]) on screen. */
private fun Pen.drawWaypoint(x: Float, y: Float, hw: Float) {
    val u = hw / 16f
    line(Color(0xff3a3a3a), x, y, x, y - 7 * u, 1.2f * u)
    corners[0] = x; corners[1] = y - 11 * u
    corners[2] = x + 2.5f * u; corners[3] = y - 8.5f * u
    corners[4] = x; corners[5] = y - 6 * u
    corners[6] = x - 2.5f * u; corners[7] = y - 8.5f * u
    shape(Color(0xfff0c030), corners, 4)
    shape(Color(0xff3a3a3a), corners, 4, 0.6f * u)
}

/**
 * A signal [kind]'s band, painted across the mast just under the head of signal sprite [cell] standing at ([x], [y])
 * on screen. In the sharpest sheet's pixels, hw / 128 on screen: the sprite's corner is 32 left of and 96 up from
 * where it stands, snapped down to whole pixels as [LiveBuilder.sprite] does; the mast is columns 30 to 33 of it and
 * the band 2 rows from row 33 on a semaphore, 36 on a colour light, whose head hangs lower. Left out once the mast is
 * under a pixel wide.
 */
private fun Pen.drawBand(kind: Int, cell: Int, x: Float, y: Float, hw: Float) {
    val px = hw / 128f
    if (4 * px < 1f) return
    val (light, dark) = when (kind) {
        Signals.ENTRY -> BAND_ENTRY
        Signals.EXIT -> BAND_EXIT
        Signals.COMBO -> BAND_COMBO
        else -> BAND_PATH
    }
    val left = (x - 32 * px).toInt().toFloat()
    val top = (y - 96 * px).toInt().toFloat()
    val row = if (cell == Atlas.SIGNAL_LIGHT[0] || cell == Atlas.SIGNAL_LIGHT[1]) 36 else 33
    val l = round(left + 30 * px)
    val r = round(left + 34 * px)
    val t = round(top + row * px)
    val b = maxOf(t + 1f, round(top + (row + 2) * px))
    // The mast's shaded right side, where it's a whole pixel of its own.
    val shade = round(left + 33 * px).coerceAtMost(r)
    if (shade > l) rect(light, l, t, shade - l, b - t)
    if (r > shade) rect(dark, shade, t, r - shade, b - t)
}

private fun bandColours(c: Long) = Color(c).let { it to it.copy(red = it.red * 0.78f, green = it.green * 0.78f, blue = it.blue * 0.78f) }
private val BAND_ENTRY = bandColours(0xffb08a3c)
private val BAND_EXIT = bandColours(0xff6e9460)
private val BAND_COMBO = bandColours(0xff6a82a4)
private val BAND_PATH = bandColours(0xffd6d6cc)

/** A sprite from the signals sheet anchored on tile ([x], [y])'s top corner at height [h], at [depth] in front of the tile's middle. */
private fun DrawScope.tileItem(items: ArrayList<FloatArray>, view: View, x: Int, y: Int, h: Float, depth: Float, cell: Int) {
    val vx = view.toViewX(x + 0.5f, y + 0.5f)
    val vy = view.toViewY(x + 0.5f, y + 0.5f)
    val sx = view.screenX(vx - 0.5f, vy - 0.5f, size.width)
    val sy = view.screenY(vx - 0.5f, vy - 0.5f, h, size.height) + view.halfHeight
    val margin = view.halfWidth * 3
    if (sx < -margin || sx > size.width + margin || sy < -margin || sy > size.height + margin * 2) return
    items += floatArrayOf(vx + vy + depth, sx, sy, cell.toFloat(), -1f)
}

/** Notes the tunnel mouth on tile ([x], [y]) at height [h] in [backMouths] if it opens away from the viewer: world edge [out], view edge [viewOut]. */
private fun DrawScope.backMouth(world: World, view: View, x: Int, y: Int, out: Int, viewOut: Int, h: Float) {
    if (viewOut != Track.XM && viewOut != Track.YM) return
    val dx = if (out == Track.XP) 1 else if (out == Track.XM) -1 else 0
    val dy = if (out == Track.YP) 1 else if (out == Track.YM) -1 else 0
    val mx = x + 0.5f
    val my = y + 0.5f
    val vx = view.toViewX(mx - dx * MOUTH_IN, my - dy * MOUTH_IN)
    val vy = view.toViewY(mx - dx * MOUTH_IN, my - dy * MOUTH_IN)
    val sx = view.screenX(vx, vy, size.width)
    val sy = view.screenY(vx, vy, h, size.height)
    val margin = view.halfWidth * 4
    if (sx < -margin || sx > size.width + margin || sy < -margin || sy > size.height + margin) return
    // The wall stands across the track, so along v for a track along u.
    val m = floatArrayOf(mx, my, dx.toFloat(), dy.toFloat(), sx, sy, (if (viewOut == Track.XM) -1f else 1f) * view.halfHeight / view.halfWidth)
    backMouths[world.index(x, y)] = m
    if (world.inside(x + dx, y + dy)) backMouths[world.index(x + dx, y + dy)] = m
}

/** Hides what of vehicle [it] is below the line of the tunnel mouth it's going into. The steps of the line are within the wall, drawn over them. */
private fun hideBelow(live: LiveBuilder, it: FloatArray, hw: Float) {
    val step = maxOf(2f, hw / 32)
    var x = it[1] - hw * 1.5f
    while (x < it[1] + hw * 1.5f) {
        live.hide(x, it[9] + (x + step / 2 - it[8]) * it[10], x + step, it[2] + hw * 2f)
        x += step
    }
}

/** Whether world point ([x], [y]) is on a bridge's ramp head, drawn in front of the ramp as on a deck. */
private fun onRamp(world: World, x: Float, y: Float): Boolean {
    val tx = x.toInt()
    val ty = y.toInt()
    return world.inside(tx, ty) && world.spanHeads.containsKey(world.index(tx, ty)) && world.rampEdge(tx, ty) >= 0
}

/** 0 for a span along view u, 1 along view v, from its step [dx] along world x. */
private fun alongOf(painter: LandPainter, dx: Int) = if (painter.viewEdge(if (dx != 0) Track.XP else Track.YP) <= Track.XP) 0 else 1

/** Which of [Atlas.ROAD_DECK]'s roadways road bridge [s] has. */
private fun roadway(s: SpanView) = when (s.style) {
    Spans.TRESTLE -> 0
    Spans.TRUSS -> if (surfaceOf(s.roadKind) >= Surface.PAVED) 2 else 1
    else -> 3
}

/**
 * The tram rails and one-way arrow on tile ([x], [y]) of road span [s], which runs ([dx], [dy]): at height [h], just in
 * front of the road drawn at [depth] and behind what drives on it. [inward] is the deck's edge on a ramp and [mouth] the edge a
 * tunnel opens to at its head, else -1.
 */
private fun DrawScope.roadMarks(items: ArrayList<FloatArray>, view: View, painter: LandPainter, s: SpanView, x: Int, y: Int, dx: Int, dy: Int, h: Int, depth: Float, inward: Int = -1, mouth: Int = -1) {
    if (s.roadKind and TRAM != 0) {
        tileItem(items, view, x, y, h.toFloat(), depth + 0.01f, when {
            mouth >= 0 -> Atlas.ROAD_FLOOR_RAILS[painter.viewEdge(mouth)]
            inward >= 0 -> Atlas.ROAD_RAMP_RAILS[painter.viewEdge(inward)]
            else -> Atlas.ROAD_RAILS[alongOf(painter, dx)]
        })
    }
    val way = oneWayOf(s.roadKind)
    if (way == 0) return
    val exit = if (dx != 0) (if (way == 1) Track.XP else Track.XM) else (if (way == 1) Track.YP else Track.YM)
    val lean = if (inward < 0) 0 else if (exit == inward) 1 else 2
    tileItem(items, view, x, y, h.toFloat(), depth + 0.02f, Atlas.ROAD_ARROW[lean * 4 + painter.viewEdge(exit)])
}

/** The edge a step of ([dx], [dy]) goes out through. */
private fun edgeOf(dx: Int, dy: Int) = when {
    dx > 0 -> Track.XP
    dx < 0 -> Track.XM
    dy > 0 -> Track.YP
    else -> Track.YM
}

/** How far in front of its tile's middle a bridge deck is drawn, and how much further cars on it. */
private const val DECK_DEPTH = 0.45f
private const val ON_DECK = 0.9f

/** How far the road into a tunnel is drawn from its tile's middle: behind anything on it. */
private const val ROAD_FLOOR_DEPTH = -0.95f

/** How far in front of its tile's middle an engine house is drawn, in view depth: past anything on the tile, short of the tile in front. */
private const val DEPOT_DEPTH = 0.95f

/** How far in from its tile's middle a tunnel mouth's wall stands, as the art has it. */
private const val MOUTH_IN = 0.1f

/** The most ticks between two views that vehicles are drawn gliding between them. */
internal const val GLIDE_TICKS = 8f

private fun DrawScope.add(items: ArrayList<FloatArray>, world: World, view: View, x: Float, y: Float, cell: Float, reach: Float = 0f, model: Int = -1, deck: Float = -1f, shadow: Boolean = false, wreck: Boolean = false, mouth: FloatArray? = null): FloatArray? {
    val vx = view.toViewX(x, y)
    val vy = view.toViewY(x, y)
    val sx = view.screenX(vx, vy, size.width)
    val sy = view.screenY(vx, vy, if (deck >= 0f) deck else groundHeight(world, x, y), size.height)
    val margin = view.halfWidth * 2
    if (sx < -margin || sx > size.width + margin || sy < -margin || sy > size.height + margin * 2) return null
    // Where it stands in the view, for cutting away what's behind a building; up off the ground, nothing's in front.
    val low = !shadow && deck < 0f
    var item = floatArrayOf(vx + vy + reach, sx, sy, cell, model.toFloat(), if (shadow) 1f else if (wreck) 2f else 0f, if (low) vx else -1f, if (low) vy else -1f)
    if (mouth != null) item += floatArrayOf(mouth[4], mouth[5], mouth[6])
    items += item
    return item
}

/** Where a signal on [piece] of [tile] facing [facing] stands: just in from that edge, beside the track on the right of trains it faces, along its drawn [curve] if it has one. */
fun signalPoint(world: World, tile: Int, piece: Int, facing: Int, curve: TileCurve? = null): Pair<Float, Float> {
    if (curve != null) {
        // The same 0.2 in and 0.3 to the right, measured along the drawn line.
        curve.poseInto(facing, 0.2, pose)
        val x = (tile % world.width + pose[0]).toFloat()
        val y = (tile / world.width + pose[1]).toFloat()
        return (x - pose[3].toFloat() * 0.3f) to (y + pose[2].toFloat() * 0.3f)
    }
    val other = Track.other(piece, facing)
    val ax = tile % world.width + Track.edgeX4(facing) / 4f
    val ay = tile / world.width + Track.edgeY4(facing) / 4f
    val bx = tile % world.width + Track.edgeX4(other) / 4f
    val by = tile / world.width + Track.edgeY4(other) / 4f
    val len = sqrt((bx - ax) * (bx - ax) + (by - ay) * (by - ay))
    val dx = (bx - ax) / len
    val dy = (by - ay) / len
    return (ax + dx * 0.2f - dy * 0.3f) to (ay + dy * 0.2f + dx * 0.3f)
}

/** The car key of the vehicle under screen point ([px], [py]): a train's car (its id times 256 and up), or a road vehicle, ship or aircraft (below zero, as [com.rm.interchange.sim.VehicleView.key] makes them); [NO_VEHICLE] for none. */
fun vehicleAt(world: World, view: View, moving: Moving?, px: Float, py: Float, w: Float, h: Float): Int {
    val v = moving?.now?.vehicles ?: return NO_VEHICLE
    var best = NO_VEHICLE
    var bestD = view.halfWidth * view.halfWidth * 0.5f
    for (i in 0 until v.count) {
        val vx = view.toViewX(v.x(i), v.y(i))
        val vy = view.toViewY(v.x(i), v.y(i))
        val sx = view.screenX(vx, vy, w)
        // Aimed at the car's middle, a little above the ground.
        val sy = view.screenY(vx, vy, (if (v.deck(i) >= 0f) v.deck(i) else groundHeight(world, v.x(i), v.y(i))) + 1f, h)
        val d = (sx - px) * (sx - px) + (sy - py) * (sy - py)
        if (d < bestD) {
            bestD = d
            best = v.key(i)
        }
    }
    return best
}

const val NO_VEHICLE = Int.MIN_VALUE

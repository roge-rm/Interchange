package com.rm.interchange.map

import androidx.compose.ui.graphics.drawscope.DrawScope
import com.rm.interchange.sim.SpanView
import com.rm.interchange.sim.VehicleView
import com.rm.interchange.sim.World
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin

/** A lamp or pool of light to draw, its depth so far only how far it is in front of [of], the vehicle it's on. */
internal class LampItem(val item: FloatArray, val of: FloatArray)

/** This frame's, kept between frames. Drawing only, on the UI thread. */
internal val lampItems = ArrayList<LampItem>()

/** Lamps are drawn from this zoom in. */
internal const val LAMPS_FROM = 8f

/** A pool of headlight, from [from] to [to] tiles past the nose and [wide] to each side, for trains and road vehicles. */
private class Beam(val from: Float, val to: Float, val wide: Float)
private val TRAIN_BEAM = Beam(0.0f, 1.5f, 0.34f)
private val ROAD_BEAM = Beam(0.0f, 0.85f, 0.22f)

/** How far up a headlight is, in steps. */
private const val LAMP_HEIGHT = 0.5f

/**
 * The lights of the train car, road vehicle or ship drawn as [item] with key [key] at ([x], [y]), facing [angle] (in
 * eighths of a turn): a lamp at the nose and light on the ground ahead, only on a train's first car; a white light over
 * a ship and one at its stern. [deck] is its bridge's height, or -1.
 */
internal fun DrawScope.lampsOf(world: World, view: View, spans: List<SpanView>, item: FloatArray, key: Int, x: Float, y: Float, angle: Float, length: Float, deck: Float) {
    if (key >= 0 && key % 256 != 0 || VehicleView.craft(key, VehicleView.AIRCRAFT) >= 0) return
    val a = angle * PI.toFloat() / 4
    val dx = cos(a)
    val dy = sin(a)
    val nose = length / 2
    fun height(px: Float, py: Float) = if (deck >= 0f) deck else groundHeight(world, px, py)
    val here = height(x, y)
    val low = deck < 0f
    if (VehicleView.craft(key, VehicleView.SHIP) >= 0) {
        lampItems += LampItem(lamp(view, x, y, here + 1.0f, 0.14f, WHITE, 0.01f, low), item)
        lampItems += LampItem(lamp(view, x - dx * nose * 0.8f, y - dy * nose * 0.8f, here + 0.6f, 0.1f, RED, 0.01f, low), item)
        return
    }
    // A lamp facing away is behind its vehicle.
    val facing = view.toViewX(x + dx, y + dy) + view.toViewY(x + dx, y + dy) > view.toViewX(x, y) + view.toViewY(x, y) - 0.1f
    val nx = x + dx * nose
    val ny = y + dy * nose
    lampItems += LampItem(lamp(view, nx, ny, here + LAMP_HEIGHT, 0.13f, WHITE, if (facing) 0.01f else -0.01f, low), item)
    val beam = if (key >= 0) TRAIN_BEAM else ROAD_BEAM
    val fx = nx + dx * beam.to
    val fy = ny + dy * beam.to
    val sx = nx + dx * beam.from
    val sy = ny + dy * beam.from
    if (!lightReaches(world, spans, x, y, (sx + fx) / 2, (sy + fy) / 2) || !lightReaches(world, spans, x, y, fx, fy)) return
    val h0 = height(sx, sy)
    val h1 = height(fx, fy)
    // No light over a ledge, only up or down a bank.
    if (abs(h1 - h0) > 1.5f) return
    val x0 = view.screenX(view.toViewX(sx, sy), view.toViewY(sx, sy), size.width)
    val y0 = view.screenY(view.toViewX(sx, sy), view.toViewY(sx, sy), h0, size.height)
    val x1 = view.screenX(view.toViewX(fx, fy), view.toViewY(fx, fy), size.width)
    val y1 = view.screenY(view.toViewX(fx, fy), view.toViewY(fx, fy), h1, size.height)
    val wx = sx - dy * beam.wide
    val wy = sy + dx * beam.wide
    val x2 = view.screenX(view.toViewX(wx, wy), view.toViewY(wx, wy), size.width)
    val y2 = view.screenY(view.toViewX(wx, wy), view.toViewY(wx, wy), h0, size.height)
    val mx = (sx + fx) / 2
    val my = (sy + fy) / 2
    lampItems += LampItem(
        floatArrayOf(
            -0.02f, (x0 + x1) / 2, (y0 + y1) / 2, 0f, GLOW.toFloat(), (x1 - x0) / 2, (y1 - y0) / 2, x2 - x0, y2 - y0, BEAM[0], BEAM[1], BEAM[2],
            if (low) view.toViewX(mx, my) else -1f, if (low) view.toViewY(mx, my) else -1f,
        ),
        item,
    )
}

/** An aircraft's lights in the air: red on its left wing, green on its right and white at the nose. [up] is its height from sea level, in steps. */
internal fun DrawScope.flyingLamps(view: View, items: ArrayList<FloatArray>, x: Float, y: Float, angle: Float, length: Float, up: Float) {
    val a = angle * PI.toFloat() / 4
    val dx = cos(a)
    val dy = sin(a)
    val h = up + 0.3f
    val r = length * 0.42f
    fun put(px: Float, py: Float, colour: FloatArray) {
        items += lamp(view, px, py, h, 0.12f, colour, FLYING_LAMPS, false)
    }
    // World y runs down the map, so right of the way it faces is a quarter turn on.
    put(x + dy * r, y - dx * r, RED)
    put(x - dy * r, y + dx * r, GREEN)
    put(x + dx * r, y + dy * r, WHITE)
}

/** Whether light from a vehicle at ([x], [y]) gets to ([tx], [ty]): on the map and not in, or over, the tunnel it's at the mouth of. */
internal fun lightReaches(world: World, spans: List<SpanView>, x: Float, y: Float, tx: Float, ty: Float): Boolean {
    val ax = floor(x).toInt()
    val ay = floor(y).toInt()
    val bx = floor(tx).toInt()
    val by = floor(ty).toInt()
    if (!world.inside(bx, by)) return false
    for (s in spans) {
        if (!s.tunnel || bx !in minOf(s.x0, s.x1)..maxOf(s.x0, s.x1) || by !in minOf(s.y0, s.y1)..maxOf(s.y0, s.y1)) continue
        fun head(px: Int, py: Int) = px == s.x0 && py == s.y0 || px == s.x1 && py == s.y1
        if (head(bx, by) && (ax != bx || ay != by) || head(ax, ay) && !head(bx, by)) return false
    }
    return true
}

/** A round lamp [size] tiles across at [h] steps up, [over] in depth in front of what it's on, and behind nearer buildings if [cut]. */
private fun DrawScope.lamp(view: View, x: Float, y: Float, h: Float, size: Float, colour: FloatArray, over: Float, cut: Boolean): FloatArray {
    val vx = view.toViewX(x, y)
    val vy = view.toViewY(x, y)
    val r = maxOf(2f, view.halfWidth * size)
    return floatArrayOf(over, view.screenX(vx, vy, this.size.width), view.screenY(vx, vy, h, this.size.height), 0f, GLOW.toFloat(), r, 0f, 0f, r, colour[0], colour[1], colour[2], if (cut) vx else -1f, if (cut) vy else -1f)
}

private val WHITE = floatArrayOf(1f, 0.92f, 0.70f)
private val RED = floatArrayOf(1f, 0.18f, 0.12f)
private val GREEN = floatArrayOf(0.15f, 0.9f, 0.35f)
private val BEAM = floatArrayOf(0.44f, 0.37f, 0.20f)
/** Over the aircraft, which are over everything else. */
private const val FLYING_LAMPS = 100_000f

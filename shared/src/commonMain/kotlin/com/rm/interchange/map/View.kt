package com.rm.interchange.map

import com.rm.interchange.sim.CORNER_E
import com.rm.interchange.sim.CORNER_N
import com.rm.interchange.sim.CORNER_S
import com.rm.interchange.sim.CORNER_W
import com.rm.interchange.sim.World
import com.rm.interchange.sim.surfaceHeight
import kotlin.math.abs
import kotlin.math.floor

/**
 * Where the camera looks from: one of four directions, turned a quarter at a
 * time. View coordinates are the world's turned so that view x runs down to
 * the right on screen and view y down to the left. Points are continuous, in
 * tiles; tile (vx, vy) covers vx to vx + 1.
 */
class View(val mapWidth: Int, val mapHeight: Int) {
    /** 0 to 3, a quarter turn each. */
    var turn = 0
        private set

    /** The world point at the centre of the screen, in tiles. */
    var focusX = mapWidth / 2f
    var focusY = mapHeight / 2f

    /** The screen point the last [zoomAt] zoomed about, in pixels; NaN before any. */
    var zoomedX = Float.NaN
    var zoomedY = Float.NaN

    /** Whether it's kept on a vehicle by a [Follow], so zooming stays put, and what the [Follow] does once it has turned. */
    var following = false
    internal var onTurned: (() -> Unit)? = null

    /** Whether a finger moved the view ([pan], [zoomAt]) since this was last cleared, by the GPU map once a frame. */
    var gestured = false
    /** Focus x, y and zoom before a finger first moved the view since [gestured] was cleared, and after its last move. */
    private val fingerFrom = FloatArray(3)
    private val fingerTo = FloatArray(3)

    internal fun fingerStart() {
        if (gestured) return
        gestured = true
        fingerFrom[0] = focusX; fingerFrom[1] = focusY; fingerFrom[2] = halfWidth
    }

    internal fun fingerEnd() {
        fingerTo[0] = focusX; fingerTo[1] = focusY; fingerTo[2] = halfWidth
    }

    /** Whether only a finger moved the view since [gestured] was cleared, from focus ([x], [y]) at zoom [hw]. */
    fun movedOnlyByFinger(x: Float, y: Float, hw: Float): Boolean =
        gestured && fingerFrom[0] == x && fingerFrom[1] == y && fingerFrom[2] == hw &&
            fingerTo[0] == focusX && fingerTo[1] == focusY && fingerTo[2] == halfWidth

    /** Half a tile's width on screen, in pixels. A tile is twice as wide as it is tall. */
    var halfWidth = START_HALF_WIDTH
    val halfHeight get() = halfWidth / 2
    /** One step of height on screen. */
    val step get() = halfWidth / 4

    val viewWidth get() = if (turn % 2 == 0) mapWidth else mapHeight
    val viewHeight get() = if (turn % 2 == 0) mapHeight else mapWidth

    fun turnBy(quarters: Int) {
        turn = (turn + quarters).mod(4)
    }

    /** Quarter turns asked for with [askTurn] and not made yet, 0 to 3. */
    var turnsAsked = 0
        private set

    /** Asks for a turn the map makes with [takeTurns] once it has something to show every part of the screen with. */
    fun askTurn(quarters: Int) {
        turnsAsked = (turnsAsked + quarters).mod(4)
    }

    /** The turn [takeTurns] would make. */
    val askedTurn get() = (turn + turnsAsked).mod(4)

    fun takeTurns() {
        turnBy(turnsAsked)
        turnsAsked = 0
        onTurned?.invoke()
    }

    /** The world x of view tile ([vx], [vy]). */
    fun worldX(vx: Int, vy: Int) = when (turn) {
        0 -> vx
        1 -> vy
        2 -> mapWidth - 1 - vx
        else -> mapWidth - 1 - vy
    }

    fun worldY(vx: Int, vy: Int) = when (turn) {
        0 -> vy
        1 -> mapHeight - 1 - vx
        2 -> mapHeight - 1 - vy
        else -> vx
    }

    /** The world corner x of view corner ([vx], [vy]). */
    fun cornerX(vx: Int, vy: Int) = when (turn) {
        0 -> vx
        1 -> vy
        2 -> mapWidth - vx
        else -> mapWidth - vy
    }

    fun cornerY(vx: Int, vy: Int) = when (turn) {
        0 -> vy
        1 -> mapHeight - vx
        2 -> mapHeight - vy
        else -> vx
    }

    /** A world point in view coordinates. */
    fun toViewX(x: Float, y: Float) = when (turn) {
        0 -> x
        1 -> mapHeight - y
        2 -> mapWidth - x
        else -> y
    }

    fun toViewY(x: Float, y: Float) = when (turn) {
        0 -> y
        1 -> x
        2 -> mapHeight - y
        else -> mapWidth - x
    }

    /** A view point in world coordinates. */
    fun toWorldX(vx: Float, vy: Float) = when (turn) {
        0 -> vx
        1 -> vy
        2 -> mapWidth - vx
        else -> mapWidth - vy
    }

    fun toWorldY(vx: Float, vy: Float) = when (turn) {
        0 -> vy
        1 -> mapHeight - vx
        2 -> mapHeight - vy
        else -> vx
    }

    fun focusViewX() = toViewX(focusX, focusY)
    fun focusViewY() = toViewY(focusX, focusY)

    /** Screen position of view point ([vx], [vy]) at height [h], for a screen [w] by [hgt] pixels. */
    fun screenX(vx: Float, vy: Float, w: Float) = w / 2 + ((vx - vy) - (focusViewX() - focusViewY())) * halfWidth
    fun screenY(vx: Float, vy: Float, h: Float, hgt: Float) = hgt / 2 + ((vx + vy) - (focusViewX() + focusViewY())) * halfHeight - h * step

    /** Moves the focus by a drag of ([dx], [dy]) pixels, so the map follows the finger. */
    fun pan(dx: Float, dy: Float) {
        fingerStart()
        val a = -dx / halfWidth
        val b = -dy / halfHeight
        val vx = focusViewX() + (a + b) / 2
        val vy = focusViewY() + (b - a) / 2
        focusX = toWorldX(vx, vy).coerceIn(0f, mapWidth.toFloat())
        focusY = toWorldY(vx, vy).coerceIn(0f, mapHeight.toFloat())
        fingerEnd()
    }

    fun zoom(by: Float) {
        halfWidth = (halfWidth * by).coerceIn(MIN_HALF_WIDTH, MAX_HALF_WIDTH * Zoom.LEVELS[Zoom.SHARPEST] / Zoom.LEVELS[0])
    }

    /** Puts tiles ([ax], [ay]) and ([bx], [by]) both on a screen [w] by [hgt] pixels with room round them, no closer than a game opens at. */
    fun frame(ax: Float, ay: Float, bx: Float, by: Float, w: Float, hgt: Float) {
        focusX = (ax + bx) / 2
        focusY = (ay + by) / 2
        val dx = toViewX(ax, ay) - toViewX(bx, by)
        val dy = toViewY(ax, ay) - toViewY(bx, by)
        val across = kotlin.math.abs(dx - dy) + FRAME_TILES
        // Half as tall as it's wide.
        val down = (kotlin.math.abs(dx + dy) + FRAME_TILES) / 2
        halfWidth = minOf(w * FRAMED / across, hgt * FRAMED / down).coerceIn(MIN_HALF_WIDTH, START_HALF_WIDTH)
    }

    /**
     * The world point under screen point ([px], [py]), on the land: the
     * frontmost point whose ground is as high as the line of sight there.
     * Null off the map.
     */
    fun pick(world: World, px: Float, py: Float, w: Float, hgt: Float): Pick? {
        val a = (px - w / 2) / halfWidth
        var h = World.MAX_HEIGHT.toFloat()
        while (h >= 0f) {
            val b = (py - hgt / 2 + h * step) / halfHeight
            val vx = focusViewX() + (a + b) / 2
            val vy = focusViewY() + (b - a) / 2
            if (vx >= 0 && vy >= 0 && vx < viewWidth && vy < viewHeight) {
                val x = toWorldX(vx, vy)
                val y = toWorldY(vx, vy)
                if (groundHeight(world, x, y) >= h - 0.125f) return Pick(x, y, px, py)
            }
            h -= 0.125f
        }
        return null
    }

    /** Where the view is now: turn, focus and zoom. */
    internal fun at() = ViewAt(turn, focusX, focusY, halfWidth)

    /** Puts the view at [at]'s turn, focus and zoom. */
    internal fun moveTo(at: ViewAt) {
        turn = at.turn; focusX = at.focusX; focusY = at.focusY; halfWidth = at.halfWidth
    }

    companion object {
        /** The zoom a game opens at. */
        const val START_HALF_WIDTH = 64f
        const val MIN_HALF_WIDTH = 3f
        /** The part of the screen [frame] fits two places in, and the tiles it leaves round them. */
        private const val FRAMED = 0.7f
        private const val FRAME_TILES = 6f
        const val MAX_HALF_WIDTH = 192f
    }
}

/** A [View]'s turn, focus and zoom ([View.halfWidth]). */
internal data class ViewAt(val turn: Int, val focusX: Float, val focusY: Float, val halfWidth: Float)

/**
 * The tile whose building is under [picked]'s screen point: the picked tile, or one in front of it whose building
 * reaches up over it, the frontmost first. [stands] says which tiles have one. Picking goes by the land, so a tap on a
 * roof would otherwise land on the tile behind. Null if none is there.
 */
fun View.buildingAt(world: World, picked: Pick, w: Float, hgt: Float, stands: (Int) -> Boolean): Int? {
    val vx0 = floor(toViewX(picked.x, picked.y)).toInt()
    val vy0 = floor(toViewY(picked.x, picked.y)).toInt()
    for ((dx, dy) in FRONT) {
        val vx = vx0 + dx
        val vy = vy0 + dy
        if (vx < 0 || vy < 0 || vx >= viewWidth || vy >= viewHeight) continue
        val tx = worldX(vx, vy)
        val ty = worldY(vx, vy)
        val i = world.index(tx, ty)
        if (!stands(i)) continue
        val cx = screenX(vx + 0.5f, vy + 0.5f, w)
        val ground = screenY(vx + 0.5f, vy + 0.5f, groundHeight(world, tx + 0.5f, ty + 0.5f), hgt)
        if (abs(picked.screenX - cx) <= halfWidth && picked.screenY <= ground + halfHeight && picked.screenY >= ground - BUILDING_TALL * halfWidth) return i
    }
    return null
}

/** The view tiles a building could reach up over a picked tile from, frontmost first, the picked tile last. */
private val FRONT = listOf(2 to 2, 2 to 1, 1 to 2, 1 to 1, 1 to 0, 0 to 1, 0 to 0)

/** How tall a building can be, in half tile widths: the control tower's cab. */
private const val BUILDING_TALL = 1.6f

/** A world point picked on the land, in tiles, and the screen point it was picked at. */
class Pick(val x: Float, val y: Float, val screenX: Float = 0f, val screenY: Float = 0f) {
    val tileX get() = floor(x).toInt()
    val tileY get() = floor(y).toInt()
    /** Where in its tile, 0 to 1. */
    val fx get() = x - floor(x)
    val fy get() = y - floor(y)
}

/** The height at world point ([x], [y]) of the land, or of the foundation built on it. */
fun groundHeight(world: World, x: Float, y: Float): Float {
    val tx = floor(x).toInt().coerceIn(0, world.width - 1)
    val ty = floor(y).toInt().coerceIn(0, world.height - 1)
    val fx = (x - tx).coerceIn(0f, 1f)
    val fy = (y - ty).coerceIn(0f, 1f)
    val p = world.trackAt(tx, ty)
    val n = world.surfaceHeight(tx, ty, p, CORNER_N)
    val e = world.surfaceHeight(tx, ty, p, CORNER_E)
    val s = world.surfaceHeight(tx, ty, p, CORNER_S)
    val w = world.surfaceHeight(tx, ty, p, CORNER_W)
    return (n * (1 - fx) + e * fx) * (1 - fy) + (w * (1 - fx) + s * fx) * fy
}

/**
 * Puts the ground at world point ([x], [y]) in the middle of a screen [w] by [h] pixels, moved the least that keeps the
 * screen on the map; the map's middle on a map narrower than the screen.
 */
fun View.startAt(world: World, x: Float, y: Float, w: Float, h: Float) {
    // How far a screen corner reaches from the middle along view x and y.
    val reach = (w / 2 / halfWidth + h / 2 / halfHeight) / 2
    fun keep(v: Float, size: Int) = if (size < 2 * reach) size / 2f else v.coerceIn(reach, size - reach)
    // Land h steps up is drawn h * step higher: a quarter of a view tile on each of view x and y per step.
    val lift = groundHeight(world, x, y) * step / halfHeight / 2
    val vx = keep(toViewX(x, y), viewWidth) - lift
    val vy = keep(toViewY(x, y), viewHeight) - lift
    focusX = toWorldX(vx, vy)
    focusY = toWorldY(vx, vy)
}

/** Zooms by [by] keeping the point under ([px], [py]) where it is, on a screen [w] by [h]. */
fun View.zoomAt(by: Float, px: Float, py: Float, w: Float, h: Float) {
    fingerStart()
    zoomedX = px
    zoomedY = py
    if (following) {
        // The vehicle stays where it is on the screen.
        zoom(by)
        return fingerEnd()
    }
    val a0 = (px - w / 2) / halfWidth
    val b0 = (py - h / 2) / halfHeight
    zoom(by)
    val a1 = (px - w / 2) / halfWidth
    val b1 = (py - h / 2) / halfHeight
    // The view point under the finger before, less where it would be now.
    val dvx = ((a0 + b0) - (a1 + b1)) / 2
    val dvy = ((b0 - a0) - (b1 - a1)) / 2
    val vx = focusViewX() + dvx
    val vy = focusViewY() + dvy
    focusX = toWorldX(vx, vy).coerceIn(0f, mapWidth.toFloat())
    focusY = toWorldY(vx, vy).coerceIn(0f, mapHeight.toFloat())
    fingerEnd()
}

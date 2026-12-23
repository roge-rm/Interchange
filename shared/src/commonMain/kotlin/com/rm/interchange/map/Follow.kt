package com.rm.interchange.map

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import com.rm.interchange.sim.Autorenew
import com.rm.interchange.sim.VehicleView
import com.rm.interchange.sim.World
import com.rm.interchange.sim.WorldView
import com.rm.interchange.sim.refId
import com.rm.interchange.sim.refKind
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.time.TimeSource

/** The tile the vehicle [ref] stands for (see [com.rm.interchange.sim.vehicleRef]) is on in this view, or null if it's gone. */
private fun WorldView.tileOf(ref: Int): Pair<Float, Float>? {
    val id = refId(ref)
    return when (refKind(ref)) {
        Autorenew.TRAIN -> trains.firstOrNull { it.id == id }?.let { it.x to it.y }
        Autorenew.ROAD -> roadVehicles.firstOrNull { it.id == id }?.let { it.x to it.y }
        Autorenew.SHIP -> ships.firstOrNull { it.id == id }?.let { it.x to it.y }
        else -> aircraft.firstOrNull { it.id == id }?.let { it.x to it.y }
    }
}

/** Where [ref] is among those drawn, a train by its first car, or -1 while it's under a roof. */
private fun VehicleView.placeOf(ref: Int): Int {
    val id = refId(ref)
    val key = when (refKind(ref)) {
        Autorenew.TRAIN -> id * 256
        Autorenew.ROAD -> VehicleView.key(VehicleView.ROAD, id)
        Autorenew.SHIP -> VehicleView.key(VehicleView.SHIP, id)
        else -> VehicleView.key(VehicleView.AIRCRAFT, id)
    }
    for (i in 0 until count) if (key(i) == key) return i
    return -1
}

/**
 * Keeps [view] on a vehicle. The map calls [aim] before each frame and [held] once the frame has settled where the view
 * is: anything else that moved the view in between, as a pan or a jump to another place, lets go. On the UI thread.
 */
class Follow(private val world: World, private val view: View) {
    /** The vehicle followed, as [com.rm.interchange.sim.vehicleRef] has it, or -1 for none. */
    var ref by mutableIntStateOf(NONE)
        private set
    /** Where on the screen to keep it, in pixels from the middle. */
    var spot: () -> Pair<Float, Float> = { 0f to 0f }

    /** Where the view was left. */
    private var heldX = Float.NaN
    private var heldY = Float.NaN
    /** How far the view still is from the vehicle, in tiles, easing to nothing. */
    private var offX = 0f
    private var offY = 0f
    private var atX = Float.NaN
    private var atY = 0f
    private var lift = 0f
    private var spotX = 0f
    private var spotY = 0f
    private var last = TimeSource.Monotonic.markNow()

    fun start(of: Int) {
        ref = of
        view.following = true
        view.onTurned = { place() }
        heldX = Float.NaN
        atX = Float.NaN
    }

    fun stop() {
        ref = NONE
        view.following = false
        view.onTurned = null
    }

    fun toggle(of: Int) = if (ref == of) stop() else start(of)

    fun aim(moving: Moving?) {
        if (ref == NONE) return
        if (!heldX.isNaN() && (view.focusX != heldX || view.focusY != heldY)) return stop()
        val now = moving?.now ?: return
        val tile = now.tileOf(ref) ?: return stop()
        val dt = (last.elapsedNow().inWholeMicroseconds / 1e6f).coerceIn(0f, 0.1f)
        last = TimeSource.Monotonic.markNow()
        var (x, y) = tile
        var deck = -1f
        // As the vehicle is drawn: gliding between the last two ticks, over a short way.
        val glides = now.tick - (moving.before?.tick ?: now.tick) <= GLIDE_TICKS
        val i = now.vehicles.placeOf(ref)
        if (i >= 0) {
            x = now.vehicles.x(i)
            y = now.vehicles.y(i)
            deck = now.vehicles.deck(i)
            val was = moving.before?.vehicles
            val j = was?.placeOf(ref) ?: -1
            if (glides && was != null && j >= 0 && hypot(x - was.x(j), y - was.y(j)) < 1f) {
                x = was.x(j) + (x - was.x(j)) * moving.between
                y = was.y(j) + (y - was.y(j)) * moving.between
            }
        }
        val ground = if (deck >= 0) deck else groundHeight(world, x.coerceIn(0f, world.width - 0.01f), y.coerceIn(0f, world.height - 0.01f))
        val (sx, sy) = spot()
        if (atX.isNaN()) {
            atX = x; atY = y; lift = ground; spotX = sx; spotY = sy
            val wasX = view.focusX
            val wasY = view.focusY
            place()
            offX = wasX - view.focusX
            offY = wasY - view.focusY
            // Too far to slide over there.
            if (hypot(offX, offY) > SLIDE_TILES) { offX = 0f; offY = 0f }
        } else {
            if (hypot(x - atX, y - atY) > JUMP_TILES) { offX = 0f; offY = 0f; atX = x; atY = y }
            // Going faster than it glides, it moves in hops, so the view goes after it evenly.
            val pull = if (glides) 1f else 1f - exp(-dt / HOP_SECONDS)
            atX += (x - atX) * pull
            atY += (y - atY) * pull
            val ease = exp(-dt / EASE_SECONDS)
            offX *= ease
            offY *= ease
            if (hypot(offX, offY) < 0.002f) { offX = 0f; offY = 0f }
            lift += (ground - lift) * (1f - ease)
            spotX += (sx - spotX) * (1f - ease)
            spotY += (sy - spotY) * (1f - ease)
        }
        place()
    }

    fun held() {
        if (ref == NONE) return
        heldX = view.focusX
        heldY = view.focusY
    }

    /** Puts the view where the vehicle is at its spot on the screen. */
    private fun place() {
        if (atX.isNaN()) return
        view.fingerStart()
        val up = lift * view.step / view.halfHeight / 2
        val a = spotX / view.halfWidth
        val b = spotY / view.halfHeight
        val vx = view.toViewX(atX, atY) - up - (a + b) / 2
        val vy = view.toViewY(atX, atY) - up - (b - a) / 2
        view.focusX = (view.toWorldX(vx, vy) + offX).coerceIn(0f, view.mapWidth.toFloat())
        view.focusY = (view.toWorldY(vx, vy) + offY).coerceIn(0f, view.mapHeight.toFloat())
        view.fingerEnd()
    }

    companion object {
        const val NONE = -1
        private const val EASE_SECONDS = 0.18f
        private const val HOP_SECONDS = 0.2f
        private const val SLIDE_TILES = 24f
        /** Further than anything goes between two frames, as out of a hangar. */
        private const val JUMP_TILES = 12f
    }
}

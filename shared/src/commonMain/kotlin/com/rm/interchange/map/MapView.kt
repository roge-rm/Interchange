package com.rm.interchange.map

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toArgb
import com.rm.interchange.map.gl.GlMapSurface
import com.rm.interchange.map.gl.GlScene
import com.rm.interchange.map.gl.MapLabels
import com.rm.interchange.map.gl.MapName
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.geometry.isSpecified
import com.rm.interchange.ui.CursorTarget
import com.rm.interchange.ui.Gamepad
import com.rm.interchange.ui.MOUSE_SLOP
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isPrimaryPressed
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.isTertiaryPressed
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.changedToDownIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.rememberTextMeasurer
import com.rm.interchange.res.Res
import com.rm.interchange.res.loading_drawing
import com.rm.interchange.res.loading_failed
import com.rm.interchange.res.loading_sending
import com.rm.interchange.res.loading_trains
import com.rm.interchange.res.loading_unpacking
import com.rm.interchange.sim.Calendar
import com.rm.interchange.sim.World
import org.jetbrains.compose.resources.stringResource
import kotlin.math.pow
import kotlin.time.TimeSource

/** What the map does with a finger, for the tool in use. */
interface MapInput {
    /** Whether a one finger drag uses the tool. Otherwise it moves the map. */
    val drags: Boolean
    fun tap(at: Pick) {}
    /** Whether a tap on a town's, station's or industry's name takes it over what's behind. */
    val names: Boolean get() = false
    /** A tap on [name] at [at], in pixels, by a [mouse] or a finger; false to leave it to [tap]. */
    fun tapName(name: MapName, at: Offset, mouse: Boolean): Boolean = false
    fun dragStart(at: Pick) {}
    fun dragTo(at: Pick) {}
    fun dragEnd() {}
    fun dragCancel() {}
    /** Goes up with each build or remove command a tap or drag sends, so the map can hold its preview till it's drawn. */
    val builds: Int get() = 0
    /**
     * The world tiles (x0, y0, x1, y1) a tap or drag from [from] to [to] would build on where they reach past the box
     * of the two, as a diagonal line, an industry or a tunnel's far end do; null for that box. Asked before it's sent.
     */
    fun buildArea(from: Pick, to: Pick): IntArray? = null
}

/**
 * The map: drawn on the GPU by a [GlScene] on a surface under the Compose map,
 * which draws what moves into it and whatever the tool in use draws over it
 * ([overlay]). One finger uses the tool, or moves the map if the tool doesn't
 * drag. Two fingers move and pinch to zoom; the strip's buttons turn the view.
 * A mouse's left button works as a finger, its wheel zooms round the pointer,
 * a right or middle drag moves the map and a right click cancels. A gamepad's
 * cursor is drawn over it all, and its A taps or drags at the cursor
 * ([Gamepad.map]).
 *
 * The canvas draws again only when something needs it, so a still map, as
 * when paused, draws nothing: when [latest] gives another object (the game
 * published a new view, each tick while it runs), the view's turn, focus or
 * zoom changed, a turn's asked for, or the cover's up; and for
 * [SETTLE_MILLIS] after any of those, for what moves between ticks and the
 * GPU map's checks. Rain, snow, fire and flashing crossings on screen draw at
 * [CLOCK_FRAME_MILLIS]. Snapshot state read while drawing ([GlScene.revision],
 * the sheets', the gamepad's cursor and what's passed in) draws again by itself.
 */
@Composable
fun MapView(
    world: World,
    sheets: Sheets,
    view: View,
    latest: () -> Any?,
    input: MapInput,
    moving: () -> Moving?,
    modifier: Modifier = Modifier,
    overlay: (DrawScope.(LandPainter) -> Unit)? = null,
    /** Equal while [overlay] would draw the same; it's drawn again when this changes. Null to go by [overlay] itself. */
    overlayKey: Any? = null,
    /** The overlays drawn into the ground, as [MapOverlays] bits. */
    overlays: Int = 0,
    /** Night over the map, and whether the game's paused, which holds it. */
    night: NightMode = NightMode.Off,
    paused: () -> Boolean = { false },
    /** Town names, signs and payments, put into the GPU map's frame to draw over everything else at its view. */
    labels: (DrawScope.(MapLabels) -> Unit)? = null,
    /** Over even those: what the drag would cost, by the finger. */
    label: (DrawScope.() -> Unit)? = null,
    /** What shows while the map first loads. */
    page: Color = Color.Black,
    /** The train and step name drawn on the page while the map first loads; the page alone if null. */
    loading: LoadingLook? = null,
    /** Called once, when the first screen has everything it needs and the cover starts to lift. */
    onSharp: () -> Unit = {},
    /** Where a mouse rests over the map with no button down, in pixels; null once it goes, presses or zooms. */
    onHover: (Offset?) -> Unit = {},
    /** Whether rain, snow, fire and lit crossings draw by the clock; off while a window like the overview covers the map. */
    clockFrames: Boolean = true,
    /** Keeps the view on a vehicle. */
    follow: Follow? = null,
    /** A right click: the right button pressed and let go without moving. */
    onRightClick: () -> Unit = {},
) {
    val scope = rememberCoroutineScope()
    // The lines drawn over the map keep their world, so let go of it when the map shows another.
    DisposableEffect(world) { onDispose { DrawLines.drop(world) } }
    val currentInput by rememberUpdatedState(input)
    val currentHover by rememberUpdatedState(onHover)
    val currentRightClick by rememberUpdatedState(onRightClick)
    val currentLatest by rememberUpdatedState(latest)
    val currentClock by rememberUpdatedState(clockFrames)
    val gl = remember(world) { GlScene(world, scope) }
    DisposableEffect(gl) { onDispose { gl.close() } }
    gl.onSharp = onSharp
    gl.overlays = overlays
    gl.nights = night != NightMode.Off
    val nightClock = remember(world) { NightClock() }
    val measurer = com.rm.interchange.ui.rememberCappedMeasurer()
    val steps = arrayOf(
        stringResource(Res.string.loading_unpacking), stringResource(Res.string.loading_drawing),
        stringResource(Res.string.loading_sending), stringResource(Res.string.loading_trains),
        stringResource(Res.string.loading_failed),
    )
    val train = remember(world) { LoadingTrain() }
    val clock = remember(world) { TimeSource.Monotonic.markNow() }
    // When the GPU map last had everything for the screen, to fade the cover from; -1 while it waits.
    val glReadyAt = remember(world) { longArrayOf(-1L) }
    // The tool's drawing goes to the GPU map as an image, so the last of a drag can stay on screen as it was till the
    // GPU map draws what it built.
    val planHeld = remember(world) { booleanArrayOf(false, false) }
    // A tap on the tile at [it], from a finger or the gamepad's cursor.
    fun tapAt(it: Pick) {
        gl.lastEdit = it.tileX to it.tileY
        planHeld[0] = false
        val mark = gl.editMark(view.turn)
        val builds = currentInput.builds
        val area = editArea(currentInput, it, it)
        currentInput.tap(it)
        if (currentInput.builds != builds) gl.edited(view.turn, area[0], area[1], area[2], area[3], mark)
    }
    // The name drawn at a point, within [reach] of it, if a tap there would take it.
    fun nameAt(x: Float, y: Float, w: Float, h: Float, reach: Float): MapName? {
        if (!currentInput.names) return null
        val s = gl.shown ?: return null
        return s.labels?.nameAt(s.at, w.toInt(), h.toInt(), x, y, reach)
    }
    // The end of a drag that used the tool from [a] to [b].
    fun dragEnd(a: Pick?, b: Pick?) {
        val mark = gl.editMark(view.turn)
        val builds = currentInput.builds
        val drawn = planHeld[1]
        val area = if (a != null && b != null) editArea(currentInput, a, b) else null
        currentInput.dragEnd()
        // What the drag showed stays till what it built is drawn ([planHeld]: held, drawn last frame).
        planHeld[0] = drawn && currentInput.builds != builds && area != null
        if (planHeld[0] && area != null) gl.edited(view.turn, area[0], area[1], area[2], area[3], mark)
    }
    // The map's size in pixels, as last drawn, for the gamepad's cursor.
    val drawn = remember(world) { FloatArray(2) }
    // Goes up for each frame the canvas should draw; the loop below says when.
    val redraw = remember(world) { mutableLongStateOf(0L) }
    // Set by the last draw: whether the cover's up, and whether what's on screen moves by the clock.
    val covered = remember(world) { booleanArrayOf(true) }
    val clocked = remember(world) { booleanArrayOf(false) }
    LaunchedEffect(world, view, gl) {
        var seen: Any? = null
        var turn = -1
        var x = Float.NaN
        var y = Float.NaN
        var zoom = Float.NaN
        var busyUntil = 0L
        var lastClock = 0L
        while (true) withFrameNanos { t ->
            val now = t / 1_000_000
            val l = currentLatest()
            if (l !== seen || view.turn != turn || view.focusX != x || view.focusY != y || view.halfWidth != zoom || view.turnsAsked != 0 || covered[0]) {
                seen = l
                turn = view.turn
                x = view.focusX
                y = view.focusY
                zoom = view.halfWidth
                busyUntil = now + SETTLE_MILLIS
            }
            if (now < busyUntil || (clocked[0] && currentClock && now - lastClock >= CLOCK_FRAME_MILLIS)) {
                lastClock = now
                redraw.longValue++
            }
        }
    }
    // A at the cursor taps, or held while the cursor goes to another tile, drags as a finger would.
    DisposableEffect(world, view, gl) {
        val target = object : CursorTarget {
            var down = false
            var using = false
            var from: Pick? = null
            var to: Pick? = null

            fun at(): Pick? {
                val c = Gamepad.cursor.value
                if (!c.isSpecified || drawn[0] <= 0f) return null
                return view.pick(world, c.x, c.y, drawn[0], drawn[1])
            }

            override fun press() {
                down = true
                using = false
                from = at()
                to = from
            }

            override fun moved() {
                if (!down) return
                val a = from ?: return
                val p = at() ?: return
                if (!using) {
                    if (!currentInput.drags || p.tileX == a.tileX && p.tileY == a.tileY) return
                    using = true
                    currentInput.dragStart(a)
                }
                gl.lastEdit = p.tileX to p.tileY
                to = p
                currentInput.dragTo(p)
            }

            override fun release() {
                if (!down) return
                down = false
                if (using) dragEnd(from, to) else {
                    val c = Gamepad.cursor.value
                    val name = if (c.isSpecified && drawn[0] > 0f) nameAt(c.x, c.y, drawn[0], drawn[1], 0f) else null
                    if (name == null || !currentInput.tapName(name, c, mouse = false)) (at() ?: from)?.let { tapAt(it) }
                }
                using = false
            }

            override fun cancel() {
                if (using) currentInput.dragCancel()
                down = false
                using = false
            }
        }
        Gamepad.map = target
        onDispose {
            target.cancel()
            if (Gamepad.map === target) Gamepad.map = null
        }
    }
    val touch = Modifier.pointerInput(world, view) {
            awaitEachGesture {
                // The first press, of a finger or any mouse button.
                var first = awaitPointerEvent()
                while (!first.changes.all { it.changedToDownIgnoreConsumed() }) first = awaitPointerEvent()
                val down = first.changes[0]
                val start = down.position
                val w = size.width.toFloat()
                val h = size.height.toFloat()
                val buttons = first.buttons
                if (down.type == PointerType.Mouse && !buttons.isPrimaryPressed && (buttons.isSecondaryPressed || buttons.isTertiaryPressed)) {
                    // A right or middle drag moves the map; a right button let go of without moving cancels.
                    var moving = !buttons.isSecondaryPressed
                    var last = start
                    down.consume()
                    while (true) {
                        val event = awaitPointerEvent()
                        val p = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!moving && (p.position - start).getDistance() > MOUSE_SLOP.toPx()) moving = true
                        if (moving) {
                            view.pan(p.position.x - last.x, p.position.y - last.y)
                            last = p.position
                        }
                        event.changes.forEach { it.consume() }
                        if (!p.pressed) {
                            if (!moving) currentRightClick()
                            break
                        }
                    }
                    return@awaitEachGesture
                }
                var mode = Mode.Undecided
                var lastCentre = Offset.Unspecified
                var twoFrom = Offset.Zero
                var pinched = false
                var lastSpan = 0f
                // The drag's first and last tiles.
                var from: Pick? = null
                var to: Pick? = null
                while (true) {
                    val event = awaitPointerEvent()
                    val pressed = event.changes.filter { it.pressed }
                    if (pressed.isEmpty()) break
                    if (pressed.size >= 2) {
                        if (mode == Mode.Using) currentInput.dragCancel()
                        val a = pressed[0].position
                        val b = pressed[1].position
                        val centre = (a + b) / 2f
                        val span = (a - b).getDistance()
                        if (mode == Mode.Two && lastCentre != Offset.Unspecified) {
                            // Fingers drift while they pinch, so a vehicle is only let go of once they've moved some way.
                            if (!view.following || (centre - twoFrom).getDistance() > PINCH_DRIFT.toPx()) view.pan(centre.x - lastCentre.x, centre.y - lastCentre.y)
                            if (lastSpan > 0f && span > 0f) view.zoomAt(span / lastSpan, centre.x, centre.y, w, h)
                        }
                        if (mode != Mode.Two) twoFrom = centre
                        mode = Mode.Two
                        lastCentre = centre
                        lastSpan = span
                    } else {
                        val p = pressed[0]
                        if (mode == Mode.Two) {
                            // Down to one finger after two: it moves the map until it lifts.
                            mode = Mode.Moving
                            twoFrom = p.position
                            pinched = true
                        } else if (mode == Mode.Undecided && (p.position - start).getDistance() > viewConfiguration.touchSlop) {
                            if (currentInput.drags) {
                                val at = view.pick(world, start.x, start.y, w, h)
                                if (at != null) {
                                    mode = Mode.Using
                                    from = at
                                    to = at
                                    currentInput.dragStart(at)
                                } else mode = Mode.Moving
                            } else mode = Mode.Moving
                        }
                        when (mode) {
                            Mode.Using -> view.pick(world, p.position.x, p.position.y, w, h)?.let { gl.lastEdit = it.tileX to it.tileY; to = it; currentInput.dragTo(it) }
                            // The last finger of a pinch slips as it lifts, so it too lets a vehicle go only once it's moved some way.
                            Mode.Moving -> if (!pinched || !view.following || (p.position - twoFrom).getDistance() > PINCH_DRIFT.toPx()) p.positionChange().let { view.pan(it.x, it.y) }
                            else -> {}
                        }
                    }
                    event.changes.forEach { it.consume() }
                }
                when (mode) {
                    Mode.Undecided -> {
                        val mouse = down.type == PointerType.Mouse
                        val name = nameAt(start.x, start.y, w, h, if (mouse) 0f else NAME_REACH.dp.toPx())
                        if (name == null || !currentInput.tapName(name, start, mouse)) view.pick(world, start.x, start.y, w, h)?.let { tapAt(it) }
                    }
                    Mode.Using -> dragEnd(from, to)
                    else -> {}
                }
            }
        }
    // Whether the mouse is over a name it would open.
    val overName = remember(world) { mutableStateOf(false) }
    // The mouse wheel and the pointer resting over the map.
    val mouse = Modifier.pointerInput(world, view) {
        awaitPointerEventScope {
            while (true) {
                val event = awaitPointerEvent()
                val p = event.changes.firstOrNull() ?: continue
                when (event.type) {
                    PointerEventType.Scroll -> {
                        val dy = mapWheelSteps(p.scrollDelta.y)
                        if (dy != 0f) {
                            view.zoomAt(WHEEL_ZOOM.pow(-dy), p.position.x, p.position.y, size.width.toFloat(), size.height.toFloat())
                            p.consume()
                        }
                        currentHover(null)
                    }
                    PointerEventType.Enter, PointerEventType.Move ->
                        if (p.type == PointerType.Mouse && !p.pressed) {
                            val name = nameAt(p.position.x, p.position.y, size.width.toFloat(), size.height.toFloat(), 0f)
                            overName.value = name != null
                            // A name says what it is.
                            currentHover(if (name == null) p.position else null)
                        } else currentHover(null)
                    // Sent when the screen lays itself out again, with the mouse where it was.
                    PointerEventType.Unknown -> {}
                    else -> currentHover(null)
                }
            }
        }
    }
    val paint: DrawScope.() -> Unit = {
        sheets.revision.intValue
        redraw.longValue
        gl.revision.intValue
        val snap = moving()
        follow?.aim(snap)
        gl.show(view, sheets, size.width.toInt(), size.height.toInt())
        follow?.held()
        val movingNow = if (gl.wantsMoving()) snap else null
        ClockDrawn.any = false
        // Darkness would muddle the bands of colour, so the map's as by day under them.
        val dark = nightClock.level(night, clock.elapsedNow().inWholeMilliseconds, paused(), isWinter(world))
        gl.night = if (overlays and MapOverlays.BANDS != 0) 0f else dark
        movingNow?.let { drawMoving(world, view, sheets, it, gl.live, gl.editWaiting, gl.showingLook, gl.night) }
        labels?.invoke(this, gl.labels)
        // The rain and snow draw here at the view as it is; the shades go to the GPU map.
        movingNow?.let { drawSky(world, view, it, gl.shades, gl.night) }
        val now = clock.elapsedNow().inWholeMilliseconds
        val draw = overlay
        val w = size.width.toInt()
        val h = size.height.toInt()
        if (draw != null) {
            gl.overlayShot = gl.toolOverlay.shot(this, layoutDirection, overlayKey ?: draw, view, w, h, now) { ox, oy ->
                val painter = LandPainter(world, view, view.halfWidth)
                painter.originX = ox
                painter.originY = oy
                draw(painter)
            }
            planHeld[0] = false
            planHeld[1] = true
        } else {
            planHeld[1] = false
            // Held as it was while the edit waits, moved with a pan; a zoom or turn lets it go.
            val held = gl.toolOverlay.held()
            if (planHeld[0] && gl.holdingEdit && held != null && held.place.at.halfWidth == view.halfWidth && held.place.at.turn == view.turn) {
                gl.overlayShot = held
            } else {
                planHeld[0] = false
                gl.toolOverlay.idle()
            }
        }
        // The GPU map takes the frame with what moves in it, so they show together, then the cover fades.
        if (!gl.finish()) glReadyAt[0] = -1L
        else if (glReadyAt[0] < 0L) glReadyAt[0] = now
        val cover = if (glReadyAt[0] < 0L) 1f else (1f - (now - glReadyAt[0]) / FADE_MILLIS.toFloat()).coerceIn(0f, 1f)
        label?.invoke(this)
        clocked[0] = ClockDrawn.any
        drawn[0] = size.width
        drawn[1] = size.height
        if (Gamepad.shown.value) Gamepad.cursor.value.let { if (it.isSpecified) drawCursor(it) }
        // The train stands still if the map can't be drawn.
        val failed = gl.step == LoadStep.FAILED
        if (!failed) train.advance(gl.progress, cover, now)
        covered[0] = cover > 0f
        if (cover > 0f) {
            if (loading != null) drawLoadingCover(cover, page, loading, train, measurer, steps[gl.step], if (failed) 0L else now)
            else drawRect(page.copy(alpha = cover))
        }
    }
    Box(modifier) {
        GlMapSurface(gl, page.toArgb(), Modifier.matchParentSize())
        // Its own layer, so its frames draw only the map, not the GL surface's view or what's over it, as the overview.
        Canvas(Modifier.matchParentSize().graphicsLayer {}.pointerHoverIcon(if (overName.value) PointerIcon.Hand else PointerIcon.Default).then(mouse).then(touch), onDraw = paint)
    }
}

/** Whether it's November to February in [world], for a longer night. */
private fun isWinter(world: World) = Calendar.month(world.startYear, world.day).let { it >= 10 || it <= 1 }

/** The box round [from], [to] and what [input] says it'd build past them, as x0, y0, x1, y1. */
private fun editArea(input: MapInput, from: Pick, to: Pick): IntArray {
    val box = intArrayOf(minOf(from.tileX, to.tileX), minOf(from.tileY, to.tileY), maxOf(from.tileX, to.tileX), maxOf(from.tileY, to.tileY))
    val more = input.buildArea(from, to) ?: return box
    return intArrayOf(
        minOf(box[0], more[0], more[2]), minOf(box[1], more[1], more[3]),
        maxOf(box[2], more[0], more[2]), maxOf(box[3], more[1], more[3]),
    )
}

/** The gamepad's cursor at [at]: a ring with a dot, white edged in black so it shows on any ground. */
private fun DrawScope.drawCursor(at: Offset) {
    val r = CURSOR_DP.dp.toPx()
    val line = 2.dp.toPx()
    drawCircle(Color.Black, r, at, style = Stroke(line * 2.5f))
    drawCircle(Color.White, r, at, style = Stroke(line))
    drawCircle(Color.Black, line * 1.6f, at)
    drawCircle(Color.White, line, at)
}

/** The overlays the GPU map draws into the ground, as bits. */
object MapOverlays {
    /** A line along each tile's top two edges, at the closer zooms. */
    const val GRID = 1
    /** Bands of colour by height, with a contour line where a slope crosses one. */
    const val HEIGHTS = 2
    /** Bands of colour by snow depth, and ice on the water. */
    const val SNOW = 4
    /** Track tiles coloured by how worn they are. */
    const val CONDITION = 8
    /** The colour-blind safe colours for the bands above; only drawn along with one of them. */
    const val SAFE = 16
    /** Those that colour the ground. */
    const val BANDS = HEIGHTS or SNOW or CONDITION
}

/**
 * Set while the map draws when something on screen moves by the clock rather than by the game: rain, snow, fire and
 * crossing lamps. Main thread only.
 */
internal object ClockDrawn {
    var any = false
}

/**
 * How long the map keeps drawing every display frame after the view or the game last changed, in milliseconds: past
 * the GPU map's look for changes every quarter second ([GlScene]'s CHECK_MILLIS), so what a change moved is drawn.
 */
/** How far two fingers move together before the map lets go of a vehicle it follows. */
private val PINCH_DRIFT = 48.dp

private const val SETTLE_MILLIS = 400L

/** How often the map draws for what moves by the clock alone, as rain while paused: about 20 a second. */
private const val CLOCK_FRAME_MILLIS = 50L

/** How long the cover takes to fade once the map's ready, in milliseconds. */
private const val FADE_MILLIS = 180

/** How much a notch of the mouse wheel zooms by. */
private const val WHEEL_ZOOM = 1.15f

/** How far outside a name a finger still taps it, in dp. */
private const val NAME_REACH = 4

/** The gamepad cursor's radius, in dp. */
private const val CURSOR_DP = 11

private enum class Mode { Undecided, Using, Moving, Two }


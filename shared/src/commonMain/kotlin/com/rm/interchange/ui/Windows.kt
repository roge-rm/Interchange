package com.rm.interchange.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlin.math.abs

/** What a window or card shows, with its subject. Panes with the same [key] are one window. */
sealed interface Pane {
    val key: Any get() = this
    /** The name its place on the screen is kept under. */
    val place: String
    /** Whether it needs an answer, so it blocks what's behind it. */
    val modal: Boolean get() = false
    /** Whether it's a card about something on the map. */
    val card: Boolean get() = false
}

/** The windows there's one of each of. */
enum class Win(override val modal: Boolean = false) : Pane {
    Menu(true), Load(true), Settings(true), Packs(true), Overlays, Map, Finances, Vehicles, Attention, Services, Upgrades, Industries, Contracts,
    Values, Companies, Milestones, Insignia, Subsidies, Goals, Chronicle, Multiplayer(true), Players(true), Chat, Scenarios(true), Campaign(true),
    Scenario(true), SaveScenario(true), SaveName(true), Intro(true), Outcome(true);

    override val place get() = name
}

/** A town's hall. */
data class TownPane(val id: Int) : Pane { override val place get() = "Town" }

/** The owner of computer company [company]. */
data class OwnerPane(val company: Int) : Pane { override val place get() = "Owner" }

/** The summary of the ten years before [year]. */
data class DecadePane(val year: Int) : Pane {
    override val key get() = "Decade"
    override val place get() = "Decade"
}

/** A service and its timetable. */
data class ServicePane(val id: Int) : Pane { override val place get() = "Service" }

/** What a tap in Inspect picked, and its card. */
sealed interface Selection : Pane {
    override val card get() = true

    /** The tile card is one card, moved to each tile looked at. */
    data class Tile(val x: Int, val y: Int) : Selection {
        override val key get() = "Tile"
        override val place get() = "Tile"
    }
    data class Train(val id: Int) : Selection { override val place get() = "Train" }
    data class Depot(val id: Int) : Selection { override val place get() = "Depot" }
    data class Station(val id: Int) : Selection { override val place get() = "Station" }
    data class RoadVehicle(val id: Int) : Selection { override val place get() = "RoadVehicle" }
    data class Garage(val id: Int) : Selection { override val place get() = "Garage" }
    data class Shipyard(val id: Int) : Selection { override val place get() = "Shipyard" }
    data class Airport(val id: Int) : Selection { override val place get() = "Airport" }
    data class Ship(val id: Int) : Selection { override val place get() = "Ship" }
    data class Aircraft(val id: Int) : Selection { override val place get() = "Aircraft" }
    data object Weather : Selection { override val place get() = "Weather" }
}

/** A point on the screen, in dp from its top left. */
data class Spot(val x: Float, val y: Float)

/** A window or card that's open. Its place is in dp; [order] goes up from the back to the front. */
class Frame internal constructor(pane: Pane?, val place: String) {
    /** What it shows; null for one a window opened, which draws it itself. */
    var pane by mutableStateOf(pane)
        internal set
    var order by mutableIntStateOf(0)
        internal set
    var x by mutableFloatStateOf(0f)
        internal set
    var y by mutableFloatStateOf(0f)
        internal set
    /** Whether it's been given a place, which waits for its size. */
    internal var placed = false
    /** What it was opened by clicking on, to keep clear of. */
    internal var anchor: Spot? = null
    internal var width = 0f
    internal var height = 0f
    /** What closing its window does, set while it's drawn. */
    internal var onClose: (() -> Unit)? = null

    val modal get() = pane?.modal == true
}

/**
 * What's open: on [desktop] any number of windows and cards, back to front by [Frame.order], and on a phone one window
 * and one card. [places] holds where each kind was last dragged to, and [moved] is called when that changes. All on the
 * UI thread.
 */
class OpenWindows(desktop: Boolean, val places: MutableMap<String, Spot> = HashMap(), private val moved: () -> Unit = {}) {
    var desktop by mutableStateOf(desktop)
        private set
    /** In the order opened. */
    private val list = mutableStateListOf<Frame>()
    val frames: List<Frame> get() = list
    /** Put aside while the window is too small for them. */
    private val aside = ArrayList<Frame>()
    private var last = 0
    /** Kept free of windows: the top bar's height and the tool column's width from their edges, gaps with them, in dp. */
    var top by mutableFloatStateOf(TOP)
        private set
    var side by mutableFloatStateOf(SIDE)
        private set
    /** Kept free too: what else the game screen shows, as the tools' options and the small map, by name. */
    private val kept = mutableStateMapOf<String, Box>()
    private var screenWidth = 0f
    private var screenHeight = 0f

    /** The card on a phone, or the front one. */
    val card: Selection? get() = list.filter { it.pane?.card == true }.maxByOrNull { it.order }?.pane as? Selection

    fun isOpen(pane: Pane) = list.any { it.pane?.key == pane.key }

    fun any(match: (Pane) -> Boolean) = list.any { f -> f.pane?.let(match) == true }

    /** Opens [pane], or brings it forward if it's open. It keeps clear of [anchor], if it was opened by clicking there. */
    fun open(pane: Pane, anchor: Spot? = null) {
        aside.clear()
        list.removeAll { f ->
            val p = f.pane
            p != null && p.key != pane.key && if (desktop) p.modal else p.card == pane.card
        }
        val old = list.firstOrNull { it.pane?.key == pane.key }
        if (old != null) {
            old.pane = pane
            front(old)
            return
        }
        val f = Frame(pane, pane.place)
        f.anchor = anchor
        list.add(f)
        front(f)
        while (list.count { it.pane != null && !it.modal } > MOST) {
            list.remove(list.filter { it.pane != null && !it.modal && it !== f }.minBy { it.order })
        }
    }

    fun close(pane: Pane) { list.removeAll { it.pane?.key == pane.key } }

    /** Closes [pane] on a phone, so the map shows. */
    fun giveWay(pane: Pane) { if (!desktop) close(pane) }

    /** Closes [pane], and on a phone goes back to [to], which it took the place of. */
    fun back(pane: Pane, to: Pane) {
        close(pane)
        if (!desktop) open(to)
    }

    fun closeModal() { list.removeAll { it.modal } }

    fun closeCards() {
        aside.removeAll { it.pane?.card == true }
        list.removeAll { it.pane?.card == true }
    }

    fun clear() {
        aside.clear()
        list.clear()
    }

    fun front(frame: Frame) {
        if (frame.order != last || last == 0) frame.order = ++last
    }

    /** Closes the front frame that isn't modal; false with none. */
    fun closeFront(): Boolean {
        val f = floating().maxByOrNull { it.order } ?: return false
        val close = f.onClose
        if (close != null) close() else remove(f)
        return true
    }

    /** A window opened from within another, which draws it and closes it. */
    fun addChild(place: String) = Frame(null, place).also { list.add(it); front(it) }

    fun remove(frame: Frame) { list.remove(frame) }

    /** Goes by the desktop's rules or the phone's, as the app's window changes size. */
    fun use(desktop: Boolean) {
        if (desktop == this.desktop) return
        this.desktop = desktop
        if (desktop) {
            // Behind what stayed, in the order they were.
            list.addAll(0, aside.filter { f -> list.none { it.pane?.key == f.pane?.key } })
            aside.clear()
            return
        }
        val front = list.filter { it.pane != null }.maxByOrNull { it.order }
        val card = list.filter { it.pane?.card == true }.maxByOrNull { it.order }
        val keep = list.filter { it === front || it === card }
        aside.addAll(list.filter { it.pane != null && it !in keep })
        list.removeAll { it !in keep }
    }

    /** Keeps windows below [top] and left of [side] from the right edge, where the game screen's bars are. */
    fun keepClear(top: Float, side: Float) {
        this.top = maxOf(top, MARGIN)
        this.side = maxOf(side, MARGIN)
    }

    /** Keeps windows off the box at ([x], [y]), [w] by [h] dp, for as long as [name] has it. */
    fun keepOff(name: String, x: Float, y: Float, w: Float, h: Float) {
        val b = kept[name]
        if (b == null || b.x != x || b.y != y || b.w != w || b.h != h) kept[name] = Box(x, y, w, h)
    }

    fun letGo(name: String) { kept.remove(name) }

    private fun floating() = list.filter { !it.modal }

    private fun boxes(but: Frame?) = floating().filter { it !== but && it.placed }.map { f ->
        val at = shownAt(f)
        Box(at.x, at.y, f.width, f.height)
    }

    /** Where [frame] is drawn now it's [width] by [height] on a screen of [screenW] by [screenH]: its place, or as near as fits. */
    fun arrange(frame: Frame, width: Float, height: Float, screenW: Float, screenH: Float): Spot {
        screenWidth = screenW
        screenHeight = screenH
        frame.width = width
        frame.height = height
        if (!frame.placed) {
            val at = landing(width, height, screenW, screenH, top, side, boxes(frame), places[frame.place], frame.pane?.card == true, frame.anchor, kept.values)
            frame.x = at.x
            frame.y = at.y
            frame.placed = true
        }
        return shownAt(frame)
    }

    private fun shownAt(f: Frame) = within(Spot(f.x, f.y), f.width, f.height, screenWidth, screenHeight, top, side, kept.values)

    /** Drags [frame] by ([dx], [dy]) from where it's drawn. */
    fun drag(frame: Frame, dx: Float, dy: Float) {
        val at = shownAt(frame)
        val to = within(Spot(at.x + dx, at.y + dy), frame.width, frame.height, screenWidth, screenHeight, top, side, kept.values)
        frame.x = to.x
        frame.y = to.y
    }

    /** Keeps where [frame] was dragged to for the next of its kind. */
    fun dragged(frame: Frame) {
        places[frame.place] = Spot(frame.x, frame.y)
        moved()
    }

    /** The part of the map nearest the middle with no frame over it, the middle itself if there's none. */
    fun clearSpot(screenW: Float, screenH: Float): Spot {
        val middle = Spot(screenW / 2, screenH / 2)
        if (!desktop) return middle
        val over = boxes(null) + kept.values
        fun clear(s: Spot) = over.none { it.covers(s) }
        if (clear(middle)) return middle
        var best = middle
        var least = Float.MAX_VALUE
        val left = MARGIN + ANCHOR
        val top = top + ANCHOR
        for (i in 0..CLEAR_ACROSS) for (j in 0..CLEAR_DOWN) {
            val s = Spot(left + (screenW - side - ANCHOR - left) * i / CLEAR_ACROSS, top + (screenH - ANCHOR * 2 - top) * j / CLEAR_DOWN)
            val far = (s.x - middle.x) * (s.x - middle.x) + (s.y - middle.y) * (s.y - middle.y)
            if (far < least && clear(s)) {
                least = far
                best = s
            }
        }
        return best
    }

    internal class Box(val x: Float, val y: Float, val w: Float, val h: Float) {
        fun covers(s: Spot) = s.x > x - ANCHOR && s.x < x + w + ANCHOR && s.y > y - ANCHOR && s.y < y + h + ANCHOR
        fun shared(o: Box) = (minOf(x + w, o.x + o.w) - maxOf(x, o.x)).coerceAtLeast(0f) * (minOf(y + h, o.y + o.h) - maxOf(y, o.y)).coerceAtLeast(0f)
    }

    companion object {
        /** The most open at once. */
        const val MOST = 12
        /** From the screen's edges, and between frames placed side by side. */
        const val MARGIN = 10f
        /** What the bars take before they've been measured. */
        internal const val TOP = 66f
        internal const val SIDE = 92f
        /** How far a frame keeps from what was clicked. */
        private const val ANCHOR = 40f
        private const val CLEAR_ACROSS = 16
        private const val CLEAR_DOWN = 10

        /** [within] the bars, and moved as little as it takes to be off [blocks]; over the least of them if it can't be. */
        internal fun within(s: Spot, w: Float, h: Float, screenW: Float, screenH: Float, top: Float, side: Float, blocks: Collection<Box>): Spot {
            val at = within(s, w, h, screenW, screenH, top, side)
            fun over(p: Spot) = Box(p.x, p.y, w, h).let { b -> blocks.fold(0f) { a, o -> a + b.shared(o) } }
            if (over(at) == 0f) return at
            val xs = arrayListOf(at.x)
            val ys = arrayListOf(at.y)
            for (o in blocks) {
                xs += o.x - w - MARGIN
                xs += o.x + o.w + MARGIN
                ys += o.y - h - MARGIN
                ys += o.y + o.h + MARGIN
            }
            var best = at
            var covered = Float.MAX_VALUE
            var moved = Float.MAX_VALUE
            for (x in xs) for (y in ys) {
                val p = within(Spot(x, y), w, h, screenW, screenH, top, side)
                val c = over(p)
                val m = abs(p.x - at.x) + abs(p.y - at.y)
                if (c < covered || c == covered && m < moved) {
                    best = p
                    covered = c
                    moved = m
                }
            }
            return best
        }

        internal fun within(s: Spot, w: Float, h: Float, screenW: Float, screenH: Float, top: Float, side: Float) = Spot(
            s.x.coerceAtMost(screenW - w - side).coerceAtLeast(minOf(MARGIN, (screenW - w).coerceAtLeast(0f))),
            s.y.coerceAtMost(screenH - h - MARGIN).coerceAtLeast(minOf(top, (screenH - h).coerceAtLeast(0f))),
        )

        /**
         * Where a new frame [w] by [h] goes: its [kept] place unless that covers the [anchor] or a third of another
         * frame or of itself, else the place by an edge, another frame or the anchor that covers least, nearest to it.
         * It keeps off [blocks] if there's room.
         */
        internal fun landing(w: Float, h: Float, screenW: Float, screenH: Float, top: Float, side: Float, others: List<Box>, kept: Spot?, card: Boolean, anchor: Spot?, blocks: Collection<Box> = emptyList()): Spot {
            fun box(s: Spot) = Box(s.x, s.y, w, h)
            if (kept != null) {
                val at = within(kept, w, h, screenW, screenH, top, side, blocks)
                val b = box(at)
                if ((anchor == null || !b.covers(anchor)) && others.none { b.shared(it) * 3 > minOf(w * h, it.w * it.h) }) return at
            }
            val left = MARGIN
            val right = (screenW - side - w).coerceAtLeast(left)
            val bottom = (screenH - MARGIN - h).coerceAtLeast(MARGIN)
            val top = top.coerceAtMost(bottom)
            val from = kept ?: Spot(if (card) right else left, top)
            val xs = arrayListOf(from.x, left, right)
            val ys = arrayListOf(from.y, top, bottom)
            for (o in others + blocks) {
                xs += o.x + o.w + MARGIN
                xs += o.x - w - MARGIN
                ys += o.y
                ys += o.y + o.h + MARGIN
                ys += o.y - h - MARGIN
            }
            if (anchor != null) {
                xs += anchor.x + ANCHOR + 1f
                xs += anchor.x - ANCHOR - 1f - w
                ys += anchor.y + ANCHOR + 1f
                ys += anchor.y - ANCHOR - 1f - h
            }
            var best = from
            var least = Float.MAX_VALUE
            for (x0 in xs) for (y0 in ys) {
                val at = Spot(x0.coerceIn(left, right), y0.coerceIn(top, bottom))
                val b = box(at)
                // What's covered counts for more than being far from where it would have gone.
                var cost = (abs(at.x - from.x) + abs(at.y - from.y)) / (screenW + screenH)
                for (o in others) {
                    val s = b.shared(o)
                    if (s > 0f) cost += 1f + 10f * s / (w * h)
                }
                for (o in blocks) {
                    val s = b.shared(o)
                    if (s > 0f) cost += 40f + 10f * s / (w * h)
                }
                if (anchor != null && b.covers(anchor)) cost += 20f
                if (cost < least) {
                    least = cost
                    best = at
                }
            }
            return best
        }

        /** Places as kept in the settings file: "Train:80,120;Station:500,66". */
        fun write(places: Map<String, Spot>) = places.entries.joinToString(";") { "${it.key}:${it.value.x.toInt()},${it.value.y.toInt()}" }

        fun read(text: String): Map<String, Spot> = text.split(";").mapNotNull { part ->
            val name = part.substringBefore(":", "").ifEmpty { return@mapNotNull null }
            val (x, y) = part.substringAfter(":").split(",").map { it.toIntOrNull() }.takeIf { it.size == 2 } ?: return@mapNotNull null
            if (x == null || y == null) null else name to Spot(x.toFloat(), y.toFloat())
        }.toMap()
    }
}

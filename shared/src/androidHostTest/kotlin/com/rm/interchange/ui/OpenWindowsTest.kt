package com.rm.interchange.ui

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val W = 1600f
private const val H = 900f

class OpenWindowsTest {
    private fun OpenWindows.frame(pane: Pane) = frames.first { it.pane?.key == pane.key }
    private fun OpenWindows.lay(pane: Pane, w: Float = 380f, h: Float = 400f, screenW: Float = W, screenH: Float = H) =
        arrange(frame(pane), w, h, screenW, screenH)
    private fun OpenWindows.panes() = frames.sortedBy { it.order }.map { it.pane }

    private val train = Selection.Train(4)
    private val station = Selection.Station(2)

    private fun apart(a: Spot, aw: Float, ah: Float, b: Spot, bw: Float, bh: Float) =
        a.x + aw <= b.x || b.x + bw <= a.x || a.y + ah <= b.y || b.y + bh <= a.y

    @Test
    fun desktopKeepsEachSubjectOpen() {
        val w = OpenWindows(true)
        w.open(train)
        w.open(Selection.Train(5))
        w.open(TownPane(1))
        w.open(Win.Vehicles)
        w.open(train)
        assertEquals(listOf(Selection.Train(5), TownPane(1), Win.Vehicles, train), w.panes())
        // The tile card is one card that moves.
        w.open(Selection.Tile(1, 1))
        w.open(Selection.Tile(2, 2))
        assertEquals(5, w.frames.size)
        assertEquals(Selection.Tile(2, 2), w.frame(Selection.Tile(0, 0)).pane)
    }

    @Test
    fun phoneHasOneWindowAndOneCard() {
        val w = OpenWindows(false)
        w.open(train)
        w.open(TownPane(1))
        assertEquals(listOf(train, TownPane(1)), w.panes())
        w.open(Win.Vehicles)
        w.open(station)
        assertEquals(listOf(Win.Vehicles, station), w.panes())
        w.back(Win.Services.also { w.open(it) }, Win.Vehicles)
        assertTrue(w.isOpen(Win.Vehicles))
        w.giveWay(Win.Vehicles)
        assertEquals(listOf<Pane?>(station), w.panes())
    }

    @Test
    fun closesFrontFirst() {
        val w = OpenWindows(true)
        w.open(train)
        w.open(station)
        w.open(Win.Vehicles)
        w.front(w.frame(train))
        assertTrue(w.closeFront())
        assertEquals(listOf(station, Win.Vehicles), w.panes())
        w.closeFront()
        w.closeFront()
        assertFalse(w.closeFront())
    }

    @Test
    fun aModalWindowGivesWayToTheNextAndLeavesTheRest() {
        val w = OpenWindows(true)
        w.open(train)
        w.open(Win.Menu)
        w.open(Win.Settings)
        assertEquals(listOf(train, Win.Settings), w.panes())
        w.closeModal()
        w.open(Win.Menu)
        w.open(Win.Vehicles)
        assertEquals(listOf(train, Win.Vehicles), w.panes())
        w.back(Win.Vehicles, Win.Menu)
        assertEquals(listOf<Pane?>(train), w.panes())
    }

    @Test
    fun theOneFurthestBackMakesRoom() {
        val w = OpenWindows(true)
        for (i in 0 until OpenWindows.MOST) w.open(Selection.Train(i))
        w.front(w.frame(Selection.Train(0)))
        w.open(station)
        assertEquals(OpenWindows.MOST, w.frames.size)
        assertTrue(w.isOpen(Selection.Train(0)))
        assertFalse(w.isOpen(Selection.Train(1)))
    }

    @Test
    fun newOnesLandClearOfTheClickAndEachOther() {
        val w = OpenWindows(true)
        val click = Spot(1300f, 200f)
        w.open(train, click)
        val a = w.lay(train)
        assertFalse(click.x in a.x..a.x + 380f && click.y in a.y..a.y + 400f)
        w.open(station)
        val b = w.lay(station)
        w.open(Win.Vehicles)
        val c = w.lay(Win.Vehicles, 700f, 600f)
        assertTrue(apart(a, 380f, 400f, b, 380f, 400f))
        assertTrue(apart(a, 380f, 400f, c, 700f, 600f))
        assertTrue(apart(b, 380f, 400f, c, 700f, 600f))
    }

    @Test
    fun staysClearOfTheBarsHoweverItGotThere() {
        val top = 110f
        val side = 130f
        val w = OpenWindows(true, hashMapOf("Vehicles" to Spot(1500f, 0f)))
        w.keepClear(top, side)
        for (p in listOf(train, station, TownPane(1), Win.Vehicles, Win.Industries, Win.Companies)) {
            w.open(p)
            val at = w.lay(p, 500f, 420f)
            assertTrue(at.y >= top && at.x + 500f <= W - side, "$p at $at")
        }
        w.lay(train)
        w.drag(w.frame(train), 4000f, -4000f)
        assertEquals(Spot(W - 380f - side, top), w.lay(train))
        // A taller bar moves those already there.
        w.keepClear(200f, side)
        assertEquals(200f, w.lay(train).y)
        // With no tools only the margin's left.
        w.keepClear(top, 0f)
        w.drag(w.frame(train), 4000f, 0f)
        assertEquals(W - 380f - OpenWindows.MARGIN, w.lay(train).x)
    }

    @Test
    fun aDraggedPlaceIsKeptByKind() {
        var saved = 0
        val w = OpenWindows(true, HashMap()) { saved++ }
        w.open(train)
        w.lay(train)
        w.drag(w.frame(train), -500f, 100f)
        val at = w.lay(train)
        w.dragged(w.frame(train))
        assertEquals(1, saved)
        w.close(train)
        val again = OpenWindows(true, HashMap(OpenWindows.read(OpenWindows.write(w.places))))
        again.open(Selection.Train(9))
        assertEquals(at, again.lay(Selection.Train(9)))
        // A second train doesn't go on top of the first.
        again.open(train)
        assertTrue(apart(at, 380f, 400f, again.lay(train), 380f, 400f))
    }

    @Test
    fun staysOnASmallerScreenAndGoesBack() {
        val w = OpenWindows(true)
        w.open(train)
        w.lay(train)
        w.drag(w.frame(train), 5000f, 5000f)
        val at = w.lay(train)
        assertEquals(Spot(W - 380f - OpenWindows.SIDE, H - 400f - OpenWindows.MARGIN), at)
        val small = w.lay(train, screenW = 1000f, screenH = 600f)
        assertEquals(Spot(1000f - 380f - OpenWindows.SIDE, 600f - 400f - OpenWindows.MARGIN), small)
        assertEquals(at, w.lay(train))
    }

    @Test
    fun shrinkingToAPhoneKeepsTheFrontAndGrowingBringsTheRest() {
        val w = OpenWindows(true)
        w.open(train)
        w.open(Win.Vehicles)
        w.open(station)
        w.open(TownPane(1))
        w.use(false)
        assertEquals(listOf(station, TownPane(1)), w.panes())
        w.close(TownPane(1))
        w.use(true)
        assertEquals(listOf(train, Win.Vehicles, station), w.panes())
        // A card in front leaves every window behind, and something opened since lets go of them.
        w.use(false)
        assertEquals(listOf<Pane?>(station), w.panes())
        w.open(Win.Finances)
        w.use(true)
        assertEquals(listOf(station, Win.Finances), w.panes())
    }

    @Test
    fun staysOffTheToolsOptionsAndTheSmallMap() {
        val w = OpenWindows(true)
        w.keepClear(66f, 92f)
        val small = Spot(10f, H - 150f)
        w.keepOff("minimap", small.x, small.y, 268f, 140f)
        for (p in listOf(train, station, TownPane(1), Win.Vehicles)) {
            w.open(p)
            assertTrue(apart(w.lay(p), 380f, 400f, small, 268f, 140f), "$p lands on the small map")
        }
        // Dragged at it, it stops at the edge.
        w.drag(w.frame(train), -4000f, 4000f)
        assertTrue(apart(w.lay(train), 380f, 400f, small, 268f, 140f))
        // The options open where one is, so it moves over, and goes back once they're put away.
        w.drag(w.frame(station), 4000f, -4000f)
        val before = w.lay(station)
        val options = Spot(W - 92f - 296f, 200f)
        w.keepOff("tools", options.x, options.y, 296f, 300f)
        assertTrue(apart(w.lay(station), 380f, 400f, options, 296f, 300f))
        assertTrue(apart(w.lay(station), 380f, 400f, small, 268f, 140f))
        w.letGo("tools")
        assertEquals(before, w.lay(station))
        // With no room beside them it covers as little as it can and stays on the screen.
        w.keepOff("tools", options.x, options.y, 296f, 300f)
        w.open(Win.Finances)
        val big = w.lay(Win.Finances, 1400f, 800f)
        assertTrue(big.x >= OpenWindows.MARGIN && big.y >= 66f)
    }

    @Test
    fun goingSomewhereFindsAClearPartOfTheMap() {
        val w = OpenWindows(true)
        assertEquals(Spot(W / 2, H / 2), w.clearSpot(W, H))
        w.open(Win.Vehicles)
        w.lay(Win.Vehicles, 900f, 700f)
        val s = w.clearSpot(W, H)
        val at = w.lay(Win.Vehicles, 900f, 700f)
        assertNotEquals(Spot(W / 2, H / 2), s)
        assertFalse(s.x in at.x..at.x + 900f && s.y in at.y..at.y + 700f)
    }

    @Test
    fun badPlacesAreSkipped() {
        assertEquals(mapOf("Train" to Spot(5f, 6f)), OpenWindows.read("Train:5,6;x;:1,2;Town:a,3;Menu:4"))
        assertTrue(OpenWindows.read("").isEmpty())
        assertNull(OpenWindows(true).card)
    }
}

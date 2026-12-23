package com.rm.interchange.ui

import com.rm.interchange.platform.Files
import com.rm.interchange.map.NightMode
import com.rm.interchange.platform.files
import com.rm.interchange.sim.NewGame
import com.rm.interchange.sim.Region
import com.rm.interchange.sim.World
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

private class MemoryFiles : Files {
    private val kept = LinkedHashMap<String, Pair<ByteArray, Long>>()
    private var clock = 0L
    override fun write(name: String, data: ByteArray) { kept[name] = data to ++clock }
    override fun read(name: String) = kept[name]?.first
    override fun delete(name: String) { kept.remove(name) }
    override fun list(prefix: String) = kept.keys.filter { it.startsWith(prefix) }.sortedByDescending { kept[it]!!.second }
    override fun modified(name: String) = kept[name]?.second ?: 0
}

class SavedGamesTest {
    private val world = World(NewGame(64, 64, 3, 1930, Region.MIXED, towns = 3, industries = 3, rivals = 0))

    @BeforeTest
    fun emptyFolder() { files = MemoryFiles() }

    private fun autosave(game: String) {
        SavedGames.autosave(byteArrayOf(1), world, 0, game)
        val day = world.day
        while (world.day == day) world.step()
    }

    private fun games() = SavedGames.list().filter { it.auto }.map { it.game }

    @Test
    fun theNightSettingIsKeptOncePicked() {
        val s = Settings.load()
        assertEquals(NightMode.usual(), s.night)
        s.save()
        assertFalse("night=" in files.read("settings.txt")!!.decodeToString())
        for (m in NightMode.entries) {
            s.pickNight(m)
            assertEquals(m, Settings.load().night)
        }
    }

    @Test
    fun theNewestFiveAreKept() {
        repeat(8) { autosave("a") }
        assertEquals((4..8).map { "autosave_$it" }.reversed(), SavedGames.list().map { it.name })
    }

    @Test
    fun theNewestOfEachOfTheLastThreeGamesStays() {
        autosave("a")
        autosave("b")
        repeat(9) { autosave("c") }
        assertEquals(listOf("c", "c", "c", "b", "a"), games())
        // A fourth game puts the oldest of the three out of its place.
        repeat(5) { autosave("d") }
        assertEquals(listOf("d", "d", "d", "c", "b"), games())
    }

    @Test
    fun evictionGoesByNumberWhateverTheOrder() {
        val all = listOf(1 to "a", 7 to "c", 2 to "b", 3 to "c", 4 to "c", 5 to "c", 6 to "c")
        assertEquals(setOf(3, 4), SavedGames.evicted(all).toSet())
        assertTrue(SavedGames.evicted(emptyList()).isEmpty())
    }

    @Test
    fun theSameGameOnTheSameDayTakesItsOwnPlace() {
        SavedGames.autosave(byteArrayOf(1), world, 0, "a")
        SavedGames.autosave(byteArrayOf(2), world, 0, "a")
        SavedGames.autosave(byteArrayOf(3), world, 0, "b")
        assertEquals(listOf("autosave_3", "autosave_2"), SavedGames.list().map { it.name })
    }

    @Test
    fun oldNotesStillRead() {
        val old = "day=400\nstartYear=1900\nmoney=1234\nwidth=256\nheight=128\nregion=1\n".encodeToByteArray()
        for (name in listOf(SavedGames.AUTOSAVE, "save_2")) {
            files.write("$name.ichg", byteArrayOf(1))
            files.write("$name.info", old)
        }
        val list = SavedGames.list()
        assertEquals(listOf("save_2", "autosave"), list.map { it.name })
        for (s in list) {
            assertEquals(listOf(400, 1900, 256, 128, 1), listOf(s.day, s.startYear, s.width, s.height, s.region))
            assertEquals(1234L, s.money)
            assertNull(s.title)
            assertNull(s.company)
            assertNull(s.game)
        }
        assertEquals(listOf(false, true), list.map { it.auto })
        // The old autosave is outside the rotation.
        repeat(9) { autosave("a") }
        assertTrue(SavedGames.list().any { it.name == SavedGames.AUTOSAVE })
    }

    @Test
    fun namesAreKeptFoundAndChanged() {
        world.companies[0].name = "A=B Lines"
        SavedGames.write(null, byteArrayOf(1), world, 0, "a", "  My =\ngame ")
        SavedGames.write(null, byteArrayOf(2), world, 0, "a", "Other")
        var list = SavedGames.list()
        assertEquals(listOf("save_2", "save_1"), list.map { it.name })
        assertEquals("My = game", list[1].title)
        assertEquals("A=B Lines", list[1].company)
        assertEquals("save_1", SavedGames.titled(list, "my = GAME")?.name)
        assertNull(SavedGames.titled(list, "My = game", except = "save_1"))
        assertTrue(SavedGames.rename("save_1", "Renamed"))
        list = SavedGames.list()
        assertEquals("Renamed", list[1].title)
        assertEquals("a", list[1].game)
        assertEquals("A=B Lines 1930", SavedGames.suggestedTitle(world, 0))
        assertEquals(SavedGames.TITLE_MOST, SavedGames.clean("x".repeat(200)).length)
    }
}

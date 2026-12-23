package com.rm.interchange.ui

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import com.rm.interchange.sim.Named
import com.rm.interchange.sim.PLACE_NAME_MOST
import com.rm.interchange.sim.TOWN_NAME_MOST
import com.rm.interchange.sim.cleanCompanyName
import com.rm.interchange.sim.cleanName
import com.rm.interchange.sim.nameLength
import com.rm.interchange.sim.placeNameLength
import kotlin.test.Test
import kotlin.test.assertEquals

class FitTypedTest {
    /** [before] with [put] typed or pasted at [at], over [over] letters. */
    private fun edit(before: String, at: Int, put: String, over: Int = 0, most: Int = 32, length: (String) -> Int = ::nameLength) =
        fitTyped(before, TextFieldValue(before.replaceRange(at, at + over, put), TextRange(at + put.length)), most, length)

    @Test
    fun typingStopsAtTheLimit() {
        var name = ""
        for (i in 0 until 40) name = edit(name, name.length, ('a' + i % 26).toString()).text
        assertEquals(32, name.length)
        assertEquals(name, cleanCompanyName(name))
    }

    @Test
    fun aFullNameKeepsItsEndAndItsCursor() {
        val full = "abcdefghijklmnopqrstuvwxyz012345"
        val kept = edit(full, 5, "X")
        assertEquals(full, kept.text)
        assertEquals(TextRange(5), kept.selection)
        assertEquals(TextRange(3), edit("a".repeat(32), 3, "a").selection)
        assertEquals("abcdeXYhijklmnopqrstuvwxyz012345", edit(full, 5, "XYZ", over = 2).text)
    }

    @Test
    fun aPasteIsCutToTheRoomThereIs() {
        val kept = edit("Port Albert", 5, "x".repeat(50))
        assertEquals("Port " + "x".repeat(21) + "Albert", kept.text)
        assertEquals(TextRange(26), kept.selection)
        assertEquals("Port " + "x".repeat(21) + "Albert", edit("Port Albert", 5, "x".repeat(1_000_000)).text)
    }

    @Test
    fun picturesCountAsOneAndStayWhole() {
        val train = "\uD83D\uDE82"
        val bus = "\uD83D\uDE8C"
        var name = ""
        for (i in 0 until 40) name = edit(name, name.length, train).text
        assertEquals(train.repeat(32), name)
        assertEquals(name, cleanName(Named.STATION, name))
        assertEquals(name, edit(name, 0, bus).text)
        assertEquals(name, edit(name, name.length, bus).text)
        assertEquals("a".repeat(31) + bus, edit("a".repeat(31), 31, bus + train).text)
    }

    @Test
    fun placesCountAsTheSimDoes() {
        for ((what, most) in listOf(Named.STATION to PLACE_NAME_MOST, Named.TRAIN to PLACE_NAME_MOST, Named.TOWN to TOWN_NAME_MOST)) {
            val name = edit("", 0, " a  b\u200b" + "c".repeat(60), most = most, length = ::placeNameLength).text
            assertEquals("a b" + "c".repeat(most - 3), cleanName(what, name))
            assertEquals(name, edit(name, name.length, "d", most = most, length = ::placeNameLength).text)
            assertEquals(name, edit(name, name.length, " ", most = most, length = ::placeNameLength).text)
        }
    }

    @Test
    fun aNameAlreadyTooLongOnlyGetsShorter() {
        val long = "a".repeat(40)
        assertEquals(long, edit(long, 40, "b").text)
        assertEquals(39, edit(long, 39, "", over = 1).text.length)
    }

    @Test
    fun saveTitlesCountTheSame() {
        val name = edit("", 0, "\uD83D\uDE82".repeat(60), most = SavedGames.TITLE_MOST).text
        assertEquals(name, SavedGames.clean(name))
        assertEquals(SavedGames.TITLE_MOST, nameLength(name))
    }
}

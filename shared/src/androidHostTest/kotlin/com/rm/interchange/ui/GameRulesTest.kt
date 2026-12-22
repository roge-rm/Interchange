package com.rm.interchange.ui

import com.rm.interchange.sim.Breakdowns
import com.rm.interchange.sim.GoalSet
import com.rm.interchange.sim.NewGame
import com.rm.interchange.sim.RivalLevel
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class GameRulesTest {
    @Test
    fun eachPresetIsItself() {
        for (p in Preset.entries) assertEquals(p, Preset.of(p.rules))
        for (p in Preset.entries) assertTrue(p.rules.goals != GoalSet.NONE)
    }

    @Test
    fun aChangeIsCustomAndChangingBackIsnt() {
        val changed = Preset.STANDARD.rules.copy(inflation = false)
        assertNull(Preset.of(changed))
        assertEquals(Preset.STANDARD, Preset.of(changed.copy(inflation = true)))
        assertNull(Preset.of(Preset.STANDARD.rules.copy(dayLength = 4)))
    }

    @Test
    fun whatMakesNoDifferenceIsntAChange() {
        assertEquals(Preset.RELAXED, Preset.of(Preset.RELAXED.rules.copy(contracts = true)))
        assertEquals(Preset.RELAXED, Preset.of(Preset.RELAXED.rules.copy(rivalLevel = RivalLevel.HARD)))
    }

    @Test
    fun theRulesGoIntoTheGame() {
        val map = NewGame(width = 128, height = 512, seed = 9, startYear = 1950)
        val easy = Preset.RELAXED.rules.on(map)
        assertEquals(128 to 512, easy.width to easy.height)
        assertEquals(1950, easy.startYear)
        assertEquals(0, easy.rivals)
        assertEquals(Breakdowns.NONE, easy.breakdowns)
        assertFalse(easy.inflation || easy.collisions || easy.handling || easy.energy || easy.contracts)
        val all = Preset.EVERYTHING.rules.on(map)
        assertTrue(all.inflation && all.weather && all.sharing && all.collisions && all.stockpiles && all.contracts && all.eraCosts && all.handling && all.energy && all.future)
        assertFalse(Preset.STANDARD.rules.copy(stockpiles = false).on(map).contracts)
    }
}

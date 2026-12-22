package com.rm.interchange.ui

import com.rm.interchange.sim.Breakdowns
import com.rm.interchange.sim.GoalSet
import com.rm.interchange.sim.NewGame
import com.rm.interchange.sim.RivalLevel
import com.rm.interchange.sim.TownGrowth

/** How a new game plays: everything the New game screen sets but the map and its start year. */
data class GameRules(
    val rivals: Int = 2,
    val rivalLevel: Int = RivalLevel.NORMAL,
    val goals: GoalSet = GoalSet.MIXED,
    val breakdowns: Int = Breakdowns.REDUCED,
    val townGrowth: TownGrowth = TownGrowth.NORMAL,
    val dayLength: Int = 10,
    val inflation: Boolean = true,
    val weather: Boolean = true,
    val sharing: Boolean = true,
    val collisions: Boolean = true,
    val stockpiles: Boolean = true,
    val contracts: Boolean = true,
    val eraCosts: Boolean = true,
    val handling: Boolean = false,
    val energy: Boolean = false,
    val future: Boolean = true,
) {
    /** [map] played by these rules. */
    fun on(map: NewGame) = map.copy(
        rivals = rivals, rivalLevel = rivalLevel, goals = goals, breakdowns = breakdowns, townGrowth = townGrowth, dayLength = dayLength,
        inflation = inflation, weather = weather, sharing = sharing, collisions = collisions, stockpiles = stockpiles,
        contracts = contracts && stockpiles, eraCosts = eraCosts, handling = handling, energy = energy, future = future,
    )

    /** With what makes no difference set one way: contracts without stockpiles, and how hard no rivals play. */
    internal fun settled() = copy(contracts = contracts && stockpiles, rivalLevel = if (rivals == 0) RivalLevel.NORMAL else rivalLevel)
}

/** A set of [rules] to start from. */
enum class Preset(val rules: GameRules) {
    RELAXED(
        GameRules(
            rivals = 0, goals = GoalSet.TOWNS, breakdowns = Breakdowns.NONE, inflation = false, collisions = false,
            stockpiles = false, contracts = false, eraCosts = false,
        ),
    ),
    STANDARD(GameRules()),
    EVERYTHING(GameRules(rivals = 4, breakdowns = Breakdowns.NORMAL, handling = true, energy = true)),
    ;

    companion object {
        /** The preset [rules] are, or null once something's been changed. */
        fun of(rules: GameRules): Preset? = entries.firstOrNull { it.rules.settled() == rules.settled() }
    }
}

/** What a new scenario starts with: everything on and no goals, which the editor sets. */
internal val EDITOR_RULES = GameRules(goals = GoalSet.NONE, handling = true, energy = true)

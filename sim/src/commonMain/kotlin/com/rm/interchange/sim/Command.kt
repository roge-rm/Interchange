package com.rm.interchange.sim

const val MAX_AT_ONCE = 20

/**
 * Everything a player does to the world goes through a command, in single
 * player too. In a multiplayer game the server puts every player's commands in
 * order and each copy of the world runs them on the same tick.
 */
sealed interface Command {
    /** The company giving the command. */
    val company: Int

    /** Raises or lowers the corner ([x], [y]) a step, and the land round it as far as it has to. */
    data class Terraform(override val company: Int, val x: Int, val y: Int, val up: Boolean) : Command

    /**
     * Levels the corners of the tiles from ([x0], [y0]) to ([x1], [y1]) to [height], and the land round them
     * as far as it has to. Each corner that moves costs what raising one does.
     */
    data class Level(override val company: Int, val x0: Int, val y0: Int, val x1: Int, val y1: Int, val height: Int) : Command

    /** Plants trees on the open tiles from ([x0], [y0]) to ([x1], [y1]). Each tile that takes one costs what felling a tree does. */
    data class PlantTrees(override val company: Int, val x0: Int, val y0: Int, val x1: Int, val y1: Int) : Command

    /**
     * Lays or lifts a line of track, as [Track.line] makes it. With [JOIN] in [join] the line joins track it meets with
     * junctions; the other bits say which way a curve at the start or the end turns, to the low x or y side or the high.
     */
    data class Rail(
        override val company: Int,
        val sx: Int, val sy: Int, val ex: Int, val ey: Int,
        val first: Int,
        val remove: Boolean,
        val join: Int = 0,
        /** Guideway rather than rail, by [Maglev]. */
        val maglev: Boolean = false,
        /** Tube rather than rail, by [Hyperloop]. */
        val tube: Boolean = false,
    ) : Command {
        /** The [TrackKind] it lays or lifts. */
        val kind get() = TrackKind.of(maglev, tube)
        companion object {
            const val JOIN = 1
            const val START_X_LOW = 2
            const val START_Y_LOW = 4
            const val END_X_LOW = 8
            const val END_Y_LOW = 16
        }
    }

    /**
     * Lays platforms over a rectangle, running along [axis]. [join] is [NEXT_TO] to join the station next to it, [NEW]
     * for a new station, or a station's id to join that one when it's within [STATION_SPREAD].
     */
    data class Station(override val company: Int, val x0: Int, val y0: Int, val x1: Int, val y1: Int, val axis: Int, val join: Int = NEXT_TO, val maglev: Boolean = false, val tube: Boolean = false) : Command {
        /** The [TrackKind] its platforms stand on. */
        val kind get() = TrackKind.of(maglev, tube)

        companion object {
            const val NEXT_TO = -1
            const val NEW = -2
        }
    }

    /** Builds a depot open at [edge], on guideway with [maglev], on tube with [tube]. */
    data class Depot(override val company: Int, val x: Int, val y: Int, val edge: Int, val maglev: Boolean = false, val tube: Boolean = false) : Command {
        val kind get() = TrackKind.of(maglev, tube)
    }

    /** Puts a signal of [kind] on a piece facing [facing], or changes the one there to it; the same again makes it one-way, then takes it away. */
    data class Signal(override val company: Int, val x: Int, val y: Int, val piece: Int, val facing: Int, val kind: Int = Signals.TWO_WAY) : Command

    /**
     * Along the line [Rail] would lay, puts a signal of [kind] on every [spacing]th tile that takes one, facing the way the
     * line goes, or with [remove] takes the company's signals off every tile of it.
     */
    data class SignalRun(
        override val company: Int,
        val sx: Int, val sy: Int, val ex: Int, val ey: Int,
        val first: Int, val kind: Int, val spacing: Int, val remove: Boolean,
    ) : Command

    /**
     * Builds a bridge of [style] from head ([x0], [y0]) to head ([x1], [y1]), for guideway with [maglev]. For tube with
     * [tube]: a concrete span, or with style [Spans.TUNNEL] a bore under anything between two flat heads.
     */
    data class Bridge(override val company: Int, val x0: Int, val y0: Int, val x1: Int, val y1: Int, val style: Int, val maglev: Boolean = false, val tube: Boolean = false) : Command {
        val kind get() = TrackKind.of(maglev, tube)
    }

    /** Digs a tunnel into the hill from the portal at ([x], [y]), through to where it comes out, for guideway with [maglev]; tube is bored by [Bridge]. */
    data class Tunnel(override val company: Int, val x: Int, val y: Int, val maglev: Boolean = false) : Command

    /** Builds a road bridge of [style], a [Spans] one, from head ([x0], [y0]) to head ([x1], [y1]) with road of [surface] on it. */
    data class RoadBridge(override val company: Int, val x0: Int, val y0: Int, val x1: Int, val y1: Int, val style: Int, val surface: Int) : Command

    /** Digs a road tunnel as [Tunnel] does, with road of [surface] in it. */
    data class RoadTunnel(override val company: Int, val x: Int, val y: Int, val surface: Int) : Command

    /** Hangs wires over a line of track, as [Rail]'s line goes, or takes them down; a bridge or tunnel on the line is wired whole. */
    data class Wire(override val company: Int, val sx: Int, val sy: Int, val ex: Int, val ey: Int, val first: Int, val remove: Boolean) : Command

    /**
     * Marks the company's own track along the line [Rail] would lay as priority, or with [road] its own road along a
     * straight line as [Road] lays it; with [on] false clears it.
     */
    data class Priority(
        override val company: Int,
        val sx: Int, val sy: Int, val ex: Int, val ey: Int,
        val first: Int, val road: Boolean, val on: Boolean,
    ) : Command

    /** Lays road of [surface] along a straight line, or lifts the company's own. */
    data class Road(override val company: Int, val sx: Int, val sy: Int, val ex: Int, val ey: Int, val surface: Int, val remove: Boolean, val tram: Boolean = false) : Command

    /** Turns a straight road one-way, the other way, or back to both. */
    data class RoadOneWay(override val company: Int, val x: Int, val y: Int) : Command

    /** A drive-through road stop on straight road. */
    data class RoadStop(override val company: Int, val x: Int, val y: Int) : Command

    /** A garage for road vehicles, its door at [edge] onto a road. */
    data class Garage(override val company: Int, val x: Int, val y: Int, val edge: Int) : Command

    /** Buys road vehicle [model] in a garage, set to carry [cargo] if it can; with [inherit], given the orders kept from the last one sold. */
    data class BuyRoadVehicle(override val company: Int, val depot: Int, val model: Int, val cargo: Int = -1, val count: Int = 1, val inherit: Boolean = false) : Command

    /** Tells a road vehicle what to do, as [TrainOrder] does a train, or turns its seasonal tires on or off. */
    class RoadOrder(override val company: Int, val vehicle: Int, val what: Int, val stations: IntArray = IntArray(0)) : Command {
        companion object {
            const val TIRES = 20
        }
    }

    /** Builds a salt depot by the company's road, or takes it down. */
    data class SaltDepot(override val company: Int, val x: Int, val y: Int) : Command

    /** Digs a canal along a straight line on flat land, or fills in the company's own. */
    data class Canal(override val company: Int, val sx: Int, val sy: Int, val ex: Int, val ey: Int, val remove: Boolean) : Command

    /** A lock on a straight slope, lifting ships a step. */
    data class Lock(override val company: Int, val x: Int, val y: Int) : Command

    /** A dock on the shore, facing the water. */
    data class Dock(override val company: Int, val x: Int, val y: Int) : Command

    /** A shipyard on the shore, launching onto the water in front. */
    data class Shipyard(override val company: Int, val x: Int, val y: Int) : Command

    /** A buoy on open water, a waypoint for ships. */
    data class Buoy(override val company: Int, val x: Int, val y: Int) : Command

    /** An airport of [kind] ([Airports]) with its corner at ([x], [y]), its runway along [axis]. */
    data class Airport(override val company: Int, val x: Int, val y: Int, val kind: Int, val axis: Int) : Command

    /** Adds landing aids ([what] 0) or de-icing (1) to an airport. */
    data class AirportUpgrade(override val company: Int, val airport: Int, val what: Int) : Command

    /** Buys a ship at a shipyard, or an aircraft in a hangar, set to carry [cargo] if it can; [inherit] as for [BuyRoadVehicle]. */
    data class BuyCraft(override val company: Int, val depot: Int, val model: Int, val cargo: Int = -1, val count: Int = 1, val inherit: Boolean = false) : Command

    /** Tells a ship ([aircraft] false) or an aircraft what to do, as [TrainOrder] does a train, or turns a bush plane's seasonal gear on or off. */
    class CraftOrder(override val company: Int, val aircraft: Boolean, val vehicle: Int, val what: Int, val stations: IntArray = IntArray(0)) : Command {
        companion object {
            const val GEAR = 21
        }
    }

    /** Puts up a snow shed over track at ([x], [y]), or a snow fence on open land there; again takes it down. */
    data class SnowWorks(override val company: Int, val x: Int, val y: Int, val shed: Boolean) : Command

    /** How much the company spends keeping its track up, an [Upkeep] level. */
    data class SetUpkeep(override val company: Int, val level: Int) : Command

    /** Autorenew on or off, [months] work months from the end of a vehicle's life (before if negative), keeping [floor] dollars in hand. */
    data class SetAutorenew(override val company: Int, val on: Boolean, val months: Int, val floor: Long) : Command

    /**
     * Adds an upgrade rule: vehicles of [kind] ([CopyVehicle]'s kinds) of model [from] in [group], -1 for the whole
     * fleet, become [to]. One there already for that kind, group and model is changed to [to]; [remove] takes it out.
     */
    data class Upgrade(override val company: Int, val kind: Int, val from: Int, val to: Int, val group: Int = -1, val remove: Boolean = false) : Command

    /** Upgrades by the company's rules on or off. */
    data class SetUpgrade(override val company: Int, val on: Boolean) : Command

    /** Marks a tile of straight track as a waypoint, for orders to route trains through. */
    data class Waypoint(override val company: Int, val x: Int, val y: Int) : Command

    /** The bulldozer: the company's own things on a tile, its trees, or a town building. Selling that property pays scrap, about half what it cost. */
    data class Clear(override val company: Int, val x: Int, val y: Int) : Command

    /** Clears every tile from ([x0], [y0]) to ([x1], [y1]) as [Clear] does one. */
    data class ClearArea(override val company: Int, val x0: Int, val y0: Int, val x1: Int, val y1: Int) : Command

    /** Sells the company's own property on tile ([x], [y]) for scrap, about half what it cost. Trees, town buildings and other companies' property stay. */
    data class Remove(override val company: Int, val x: Int, val y: Int) : Command

    /** Sells the company's own property on every tile from ([x0], [y0]) to ([x1], [y1]) as [Remove] does one. */
    data class RemoveArea(override val company: Int, val x0: Int, val y0: Int, val x1: Int, val y1: Int) : Command

    /** Buys a train in a depot, its wagons set to carry [cargo] if they can, or their first; [inherit] as for [BuyRoadVehicle]. */
    data class BuyTrain(override val company: Int, val depot: Int, val engine: Int, val wagon: Int, val wagons: Int, val cargo: Int = -1, val count: Int = 1, val inherit: Boolean = false) : Command

    /** Changes a train's ordered cars together, while it is in its depot. */
    data class EditTrain(override val company: Int, val train: Int, val cars: List<TrainCar>) : Command

    /** Builds the same vehicle in the given [depot] and shares its orders and gap. The source can be out on the line. */
    data class CopyVehicle(override val company: Int, val kind: Int, val vehicle: Int, val depot: Int, val count: Int = 1) : Command {
        companion object {
            const val TRAIN = 0
            const val ROAD = 1
            const val SHIP = 2
            const val AIRCRAFT = 3
        }
    }

    data class CreateGroup(override val company: Int, val kind: Int, val vehicle: Int, val name: String) : Command

    /**
     * Acts on the service of vehicle [vehicle] of [kind] ([CopyVehicle]'s kinds), making one for a vehicle that has
     * none: [values] carries the timetable or spacing on (1) or off, an order and its planned travel and wait in
     * ticks, -1 to keep one as it is, or a connection's order, other service key and most wait in ticks.
     */
    class ServiceOrder(override val company: Int, val kind: Int, val vehicle: Int, val what: Int, val values: IntArray = IntArray(0), val name: String = "") : Command {
        companion object {
            /** A service for a vehicle not sharing, a service of one. */
            const val START = 0
            const val NAME = 1
            const val TIMETABLE = 2
            /** Plans each order's times from what was measured. */
            const val AUTOFILL = 3
            const val CLEAR = 4
            const val PLAN = 5
            const val SPACED = 6
            /** Values: order, the other service's key, most wait in ticks; sets the wait of one already there. */
            const val CONNECT = 7
            /** Values: order, the other service's key. */
            const val DISCONNECT = 8
        }
    }

    /** Sets company value [index] to [value] (0 to [Order.COND_VALUE_MOST], else kept) and, unless null, its [name]. */
    data class CompanyValue(override val company: Int, val index: Int, val value: Int, val name: String? = null) : Command

    /** Pays for a new industry of [kind] somewhere on the map: built for sure if it takes cargo, prospected if not. */
    data class FundIndustry(override val company: Int, val kind: Int) : Command

    /** Pays town [town]'s authority for [action], a [TownActions] kind. */
    data class TownAction(override val company: Int, val town: Int, val action: Int) : Command

    /** Buys company [target], offered for sale, with all it has and owes. */
    data class BuyCompany(override val company: Int, val target: Int) : Command

    /**
     * A player's company in a multiplayer game, in slot [company]: the next one after the last, or one gone under
     * or bought out, started again. Only the server gives it.
     */
    data class NewCompany(override val company: Int, val name: String) : Command

    /** Renames the company giving it; a blank name or one another company has is left undone. */
    data class RenameCompany(override val company: Int, val name: String) : Command

    /** Names station, town or vehicle [id], by [what] of [Named]; one it may not or that's taken is left undone. */
    data class Rename(override val company: Int, val what: Int, val id: Int, val name: String) : Command

    /** Sets the company's insignia to [pixels], packed as [Insignia] has them; any that aren't one is left undone. */
    class SetInsignia(override val company: Int, val pixels: ByteArray) : Command {
        override fun equals(other: Any?) = other is SetInsignia && other.company == company && other.pixels.contentEquals(pixels)
        override fun hashCode() = company * 31 + pixels.contentHashCode()
    }

    /** Builds terminal equipment [part], an [Equipment] part, at [station], or with [remove] takes it away. */
    data class Equip(override val company: Int, val station: Int, val part: Int, val remove: Boolean = false) : Command

    /** Takes on [contract], its place in [World.contracts], if it's still on offer. */
    data class AcceptContract(override val company: Int, val contract: Int) : Command

    /** Borrows a step more from the bank, or repays one. */
    data class Loan(override val company: Int, val borrow: Boolean) : Command

    /** A command for the scenario editor, refused in a world that isn't [World.editor]. */
    sealed interface Edit : Command

    /**
     * Raises ([how] [RAISE]) or lowers every corner of the tiles from ([x0], [y0]) to ([x1], [y1]) a step, or
     * levels them all to [height] ([LEVEL]), the land round about following. Nothing moves if any tile that would
     * change has something built on it.
     */
    data class EditTerrain(override val company: Int, val x0: Int, val y0: Int, val x1: Int, val y1: Int, val how: Int, val height: Int = 0) : Edit {
        companion object {
            const val RAISE = 0
            const val LOWER = 1
            const val LEVEL = 2
        }
    }

    /** A new town with its middle at ([x], [y]), named [name] or given a name if that's blank, grown to [size], a [TownSize]. */
    data class PlaceTown(override val company: Int, val x: Int, val y: Int, val name: String, val size: Int) : Edit

    /** Grows town [town] by about as many buildings as a new one of [size] has. */
    data class GrowTown(override val company: Int, val town: Int, val size: Int) : Edit

    /** An industry of the kind with key [kind] with its top corner at ([x], [y]), its layout turned by [turn], 0 to 3. */
    data class PlaceIndustry(override val company: Int, val kind: String, val x: Int, val y: Int, val turn: Int) : Edit

    /** Takes industry [industry] off the map, with any goals about it. */
    data class RemoveIndustry(override val company: Int, val industry: Int) : Edit

    /** Plants trees on the open land from ([x0], [y0]) to ([x1], [y1]), the kinds that grow on its ground, or clears them. */
    data class EditTrees(override val company: Int, val x0: Int, val y0: Int, val x1: Int, val y1: Int, val plant: Boolean) : Edit

    /** Sets the game's goals to [goals], all open; only what each asks for is used, not how far it's got. */
    class SetGoals(override val company: Int, val goals: List<Goal>) : Edit

    /**
     * Sets the scenario's [title], [intro], the [money] and [loan] each player's company starts with, its [win] rule
     * ([Scenario.ALL] or [Scenario.ANY]), the year it starts and its campaign [chapter], blank for none.
     */
    data class SetScenario(
        override val company: Int,
        val title: String,
        val intro: String,
        val money: Long,
        val loan: Long,
        val win: Int,
        val startYear: Int,
        val chapter: String = "",
    ) : Edit

    /** Tells a train what to do; [stations] carries orders, a share target, gap days or a cargo id. */
    class TrainOrder(override val company: Int, val train: Int, val what: Int, val stations: IntArray = IntArray(0)) : Command {
        companion object {
            const val START_STOP = 0
            const val ORDERS = 1
            const val TO_DEPOT = 2
            const val TURN = 3
            const val SELL = 4
            /** Share orders with the train in [stations]'s first place. */
            const val SHARE = 5
            const val UNSHARE = 6
            /** Turn servicing at the depot on or off. */
            const val SERVICE = 7
            /** Make it new again, in its depot, for its price less what it's worth. */
            const val RENEW = 8
            const val GAP = 9
            const val REFIT = 10
            const val REPLACE = 11
            const val GROUP = 12
            /** Turn autorenew off for this vehicle, or back to following its company. */
            const val AUTORENEW = 13
        }
    }
}

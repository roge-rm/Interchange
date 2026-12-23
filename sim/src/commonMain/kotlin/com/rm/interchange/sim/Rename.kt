package com.rm.interchange.sim

/** Longest a station's or vehicle's name can be, and a town's, in characters as seen (code points). */
const val PLACE_NAME_MOST = 32
const val TOWN_NAME_MOST = 40

/** What [Command.Rename] names. */
object Named {
    const val STATION = 0
    const val TOWN = 1
    const val TRAIN = 2
    const val ROAD = 3
    const val SHIP = 4
    const val AIRCRAFT = 5

    /** The kind for vehicles of an [Autorenew] kind. */
    fun vehicle(kind: Int) = TRAIN + kind
}

/**
 * [name] with runs of spaces made one, and marks that don't show or turn the text round left out, so two names can't
 * look the same and differ. A space at the end stays.
 */
private fun plain(name: String): String {
    val out = StringBuilder()
    for (ch in name) when (ch) {
        ' ', '\t', '\n', '\r', '\u00a0', '\u202f', '\u205f', '\u3000', in '\u2000'..'\u200a' -> if (out.isNotEmpty() && out.last() != ' ') out.append(' ')
        '\u00ad', '\ufeff', in '\u0080'..'\u009f', in '\u200b'..'\u200f', in '\u2028'..'\u202e', in '\u2060'..'\u206f' -> {}
        else -> out.append(ch)
    }
    return out.toString()
}

/** How long [name] counts as for [cleanName], with a space at its end counted too, as more may follow it. */
fun placeNameLength(name: String): Int = nameLength(plain(name))

/** [name] as a [Named] thing of [what] would be called. */
fun cleanName(what: Int, name: String): String = capName(plain(name).trim(), if (what == Named.TOWN) TOWN_NAME_MOST else PLACE_NAME_MOST).trim()

/** Whether [company] may rename town [t]: anyone playing alone, else the company the town thinks best of, with none as good. */
fun World.mayRenameTown(company: Int, t: Town): Boolean {
    if (!human(company)) return false
    if (editor || companies.count { !it.gone && human(it.id) } == 1) return true
    val mine = t.approval.getOrElse(company) { return false }
    return companies.none { it.id != company && !it.gone && t.approval[it.id] >= mine }
}

private fun vehiclesOf(world: World, what: Int): List<Carrier?> = when (what) {
    Named.TRAIN -> world.trains
    Named.ROAD -> world.roadVehicles
    Named.SHIP -> world.ships
    else -> world.aircraft
}

/** Whether [clean] is free for thing [id] of [what]: no other station, town or vehicle of its kind and company has it, in any case. */
fun World.nameFree(what: Int, id: Int, clean: String): Boolean = when (what) {
    Named.STATION -> stations.none { it != null && it.id != id && it.name.equals(clean, ignoreCase = true) }
    Named.TOWN -> towns.none { it.id != id && it.name.equals(clean, ignoreCase = true) }
    else -> {
        val list = vehiclesOf(this, what)
        val owner = list.getOrNull(id)?.owner
        list.none { it != null && it.id != id && it.owner == owner && it.name.equals(clean, ignoreCase = true) }
    }
}

/**
 * Renames what [c] says for [company], if it may and the name's free. Blank puts a station back to a name from its
 * town and a vehicle back to its number; a town keeps its name.
 */
internal fun World.rename(company: Company, c: Command.Rename) {
    if (c.what !in Named.STATION..Named.AIRCRAFT) return
    val clean = cleanName(c.what, c.name)
    if (clean.isNotEmpty() && !nameFree(c.what, c.id, clean)) return
    when (c.what) {
        Named.STATION -> {
            val s = stations.getOrNull(c.id) ?: return
            if (s.owner != company.id || clean.isEmpty() && !s.renamed) return
            // Its own name is out of the way while it's given one again.
            if (clean.isEmpty()) s.name = ""
            s.name = clean.ifEmpty { stationName(s.signX, s.signY) }
            s.renamed = clean.isNotEmpty()
        }
        Named.TOWN -> {
            val t = towns.getOrNull(c.id) ?: return
            if (clean.isEmpty() || !mayRenameTown(company.id, t)) return
            t.name = clean
            t.renamed = true
            townsChanged = true
        }
        else -> {
            val v = vehiclesOf(this, c.what).getOrNull(c.id) ?: return
            if (v.owner == company.id) v.name = clean
        }
    }
}

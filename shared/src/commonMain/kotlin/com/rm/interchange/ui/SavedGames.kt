package com.rm.interchange.ui

import com.rm.interchange.platform.PlatformLock
import com.rm.interchange.platform.files
import com.rm.interchange.platform.logLine
import com.rm.interchange.platform.withLock
import com.rm.interchange.server.GameThread
import com.rm.interchange.sim.Calendar
import com.rm.interchange.sim.NewGame
import com.rm.interchange.sim.Save
import com.rm.interchange.sim.World
import com.rm.interchange.sim.capName
import kotlin.random.Random

/**
 * The saved games: each a save file, NAME.ichg, and beside it NAME.info, a few
 * name=value lines about it for the list, so the list needn't read whole saves.
 *
 * Saves the player makes are save_N with a title of their own. Autosaves are autosave_N, N counting up, and only
 * the newest few are kept. A plain "autosave" is from before there were several; it's left alone. Which game a save
 * is of is only in its .info, so it has no part in the save or its checksum.
 */
object SavedGames {
    const val AUTOSAVE = "autosave"
    private const val NUMBERED = "${AUTOSAVE}_"
    private const val SAVE = "save_"

    /** Autosaves kept in all, and how many of the games last played keep their newest one whatever else there is. */
    const val KEPT = 5
    const val KEPT_GAMES = 3

    /** The longest title a save takes, in code points. */
    const val TITLE_MOST = 48

    class Entry(
        val name: String, val day: Int, val startYear: Int, val money: Long, val width: Int, val height: Int, val region: Int, val savedAt: Long,
        val title: String?, val company: String?,
        /** The id of the game it's a save of, or null for one from before there were ids. */
        val game: String?,
    ) {
        val auto get() = name == AUTOSAVE || name.startsWith(NUMBERED)
    }

    /** Held while files are numbered, written and cleared, on the game thread or the screen's. */
    private val lock = PlatformLock()

    /** An id for a new game. */
    fun newGame(): String = Random.nextLong().toULong().toString(16)

    /** The id for a loaded game whose save has none: the same each time the same map is loaded. */
    fun gameOf(settings: NewGame): String = "map-${settings.seed}-${settings.width}x${settings.height}-${settings.startYear}-${settings.region.ordinal}"

    /** What a save of [world] is called unless the player says otherwise: the company and the year. */
    fun suggestedTitle(world: World, company: Int): String {
        val year = Calendar.year(world.settings.startYear, world.day)
        return clean("${world.companies.getOrNull(company)?.name.orEmpty()} $year")
    }

    /** A title as it's kept: one line, not too long. */
    fun clean(title: String): String = title.replace(Regex("[\\r\\n]+"), " ").trim().let { capName(it, TITLE_MOST) }.trim()

    /**
     * Saves the game running in [runner] called [title], over the save [over] if there is one, or as a new one.
     * [done] is called off the main thread with whether it was written.
     */
    fun save(runner: GameThread, title: String, game: String, over: String? = null, done: (Boolean) -> Unit) {
        runner.onGameThread { g ->
            done(attempt { write(over, Save.write(g.world), g.world, runner.company, game, title) })
        }
    }

    /** Runs a write, returning whether it worked. */
    fun attempt(write: () -> Unit): Boolean = try {
        write()
        true
    } catch (e: Exception) {
        logLine("save: ${e.message}")
        false
    }

    /** Writes a save the player asked for, as [name] or the next free save_N. */
    fun write(name: String?, bytes: ByteArray, world: World, company: Int, game: String, title: String) = lock.withLock {
        val file = name ?: "$SAVE${(numbers(SAVE).maxOrNull() ?: 0) + 1}"
        files.write("$file.ichg", bytes)
        files.write("$file.info", info(world, company, game, clean(title)))
    }

    /**
     * Writes an autosave of [game], then clears the ones no longer kept. It takes the place of that game's last
     * autosave if that was from the same day, so putting the app away and then closing it leaves one.
     */
    fun autosave(bytes: ByteArray, world: World, company: Int, game: String) = lock.withLock {
        val before = autosaves()
        val number = (before.maxOfOrNull { it.first } ?: 0) + 1
        val file = "$NUMBERED$number"
        files.write("$file.ichg", bytes)
        files.write("$file.info", info(world, company, game, null))
        val last = before.filter { it.second == game }.maxOfOrNull { it.first }
        val replaced = last?.takeIf { notes("$NUMBERED$it")["day"] == world.day.toString() }
        if (replaced != null) delete("$NUMBERED$replaced")
        for (old in evicted(before.filter { it.first != replaced } + (number to game))) delete("$NUMBERED$old")
    }

    /**
     * Which autosaves to clear, given each one's number and game: all but the [KEPT] newest, except that the newest
     * of each of the [KEPT_GAMES] games last autosaved stays.
     */
    fun evicted(autosaves: List<Pair<Int, String>>): List<Int> {
        val newest = autosaves.sortedByDescending { it.first }
        val kept = newest.distinctBy { it.second }.take(KEPT_GAMES).mapTo(HashSet()) { it.first }
        for ((number, _) in newest) {
            if (kept.size >= KEPT) break
            kept.add(number)
        }
        return newest.map { it.first }.filter { it !in kept }
    }

    private fun numbers(prefix: String): List<Int> = files.list(prefix).mapNotNull { it.removePrefix(prefix).substringBefore('.').toIntOrNull() }

    /** The numbered autosaves, each with its game. */
    private fun autosaves(): List<Pair<Int, String>> = files.list(NUMBERED).filter { it.endsWith(".ichg") }.mapNotNull { f ->
        val number = f.removePrefix(NUMBERED).removeSuffix(".ichg").toIntOrNull() ?: return@mapNotNull null
        number to (notes("$NUMBERED$number")["game"] ?: "")
    }

    /** A save's notes for the list, with the money and name of [company], the one played. */
    fun info(world: World, company: Int, game: String, title: String?): ByteArray {
        val g = world.settings
        val played = world.companies.getOrNull(company)
        return ("day=${world.day}\nstartYear=${g.startYear}\nmoney=${played?.money ?: 0L}\n" +
            "width=${g.width}\nheight=${g.height}\nregion=${g.region.ordinal}\ngame=$game\n" +
            (played?.let { "company=${it.name.replace('\n', ' ')}\n" } ?: "") +
            (title?.takeIf { it.isNotEmpty() }?.let { "title=$it\n" } ?: "")).encodeToByteArray()
    }

    private fun notes(name: String): Map<String, String> = files.read("$name.info")?.decodeToString().orEmpty().lines()
        .mapNotNull { l -> l.split("=", limit = 2).takeIf { it.size == 2 }?.let { it[0] to it[1] } }.toMap()

    /** Every saved game, newest first, the autosaves among them. */
    fun list(): List<Entry> = files.list("").filter { it.endsWith(".ichg") }.mapNotNull { f ->
        val name = f.removeSuffix(".ichg")
        val v = notes(name)
        if (v.isEmpty()) return@mapNotNull null
        Entry(
            name, v["day"]?.toIntOrNull() ?: 0, v["startYear"]?.toIntOrNull() ?: 1850, v["money"]?.toLongOrNull() ?: 0,
            v["width"]?.toIntOrNull() ?: 0, v["height"]?.toIntOrNull() ?: 0, v["region"]?.toIntOrNull() ?: 0, files.modified(f),
            v["title"]?.takeIf { it.isNotBlank() }, v["company"]?.takeIf { it.isNotBlank() }, v["game"],
        )
    }

    /** The player's save called [title], other than [except]; autosaves don't count. */
    fun titled(saves: List<Entry>, title: String, except: String? = null): Entry? =
        saves.firstOrNull { !it.auto && it.name != except && it.title.equals(clean(title), ignoreCase = true) }

    /** Gives the save [name] a new title, leaving the save itself and its place in the list as they are. */
    fun rename(name: String, title: String): Boolean = attempt {
        lock.withLock {
            val lines = files.read("$name.info")?.decodeToString().orEmpty().lines().filter { it.isNotEmpty() && !it.startsWith("title=") }
            files.write("$name.info", (lines + "title=${clean(title)}").joinToString("") { "$it\n" }.encodeToByteArray())
        }
    }

    fun read(name: String): ByteArray? = files.read("$name.ichg")

    fun delete(name: String) {
        files.delete("$name.ichg")
        files.delete("$name.info")
    }
}

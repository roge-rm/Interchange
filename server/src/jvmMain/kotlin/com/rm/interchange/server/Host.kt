package com.rm.interchange.server

import com.rm.interchange.net.Beacon
import com.rm.interchange.net.ChatEvent
import com.rm.interchange.net.CompanyInfo
import com.rm.interchange.net.WireConnection
import com.rm.interchange.net.WebSocketListener
import com.rm.interchange.net.Heartbeat
import com.rm.interchange.net.LanDiscovery
import com.rm.interchange.net.Listener
import com.rm.interchange.net.Message
import com.rm.interchange.net.Player
import com.rm.interchange.net.Reject
import com.rm.interchange.net.Wire
import com.rm.interchange.sim.Calendar
import com.rm.interchange.sim.Command
import com.rm.interchange.sim.Insignia
import com.rm.interchange.sim.MAX_COMPANIES
import com.rm.interchange.sim.PackRef
import com.rm.interchange.sim.Packs
import com.rm.interchange.sim.World
import com.rm.interchange.sim.human
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/**
 * Hosts the game [runner] plays for players on the network: lets them in,
 * gives each a company, sends them the world, then every command and frame.
 * A phone hosting plays [hostCompany] itself as [hostName]; a dedicated server
 * plays none (-1). Several players may share a company, and a company may
 * have a password, needed to join it unless it's the one you played last
 * since the password was set. Players missing a pack the game uses can
 * download it from here first.
 *
 * A player whose connection drops keeps their company. A [Message.Hello] from
 * a client already in replaces their old session once it's let in, so a player
 * who reconnects before the old connection has timed out isn't in twice; the
 * old one is told [Reject.REPLACED].
 *
 * Network threads only read and pass things on; everything touching the world
 * runs on the game thread.
 */
actual class Host actual constructor(
    private val runner: GameThread,
    /** The game's name, as players see it in the list. */
    actual val name: String,
    port: Int,
    /** Needed to join, or empty for none. */
    private val password: String,
    private val hostName: String,
    private val hostCompany: Int,
    /** Players' companies nobody has played yet, given out first to new players. */
    free: List<Int>,
    /** The company each client last played, from before the server was last stopped. */
    claimed: Map<String, Int>,
    /** Each company's password, as [hash] makes it, from before the server was last stopped. */
    passwords: Map<Int, String>,
    /** Whether to announce the game on the local network. */
    private val announce: Boolean,
    /** The zip of a pack, for players who haven't got it; null if there's none. Called off the game thread. */
    private val packBytes: (PackRef) -> ByteArray?,
    /** How often players are pinged and how long one can go quiet before they're let go. */
    beat: Heartbeat,
    /** Bytes waiting to go to a player before they're let go; lower in tests. */
    private val maxBacklog: Long,
    webSocketPort: Int?,
) {
    private class Session(val connection: WireConnection) {
        @Volatile var name = ""
        @Volatile var client = ""
        @Volatile var company = -1
        /** Sent the world and getting every frame; only changed on the game thread. */
        @Volatile var joined = false
        @Volatile var helloed = false
        /** Its client joined again on another connection, so this one ending isn't them leaving. */
        @Volatile var replaced = false
        /** Sending a pack; one at a time on a connection. */
        val sending = AtomicBoolean(false)
    }

    private val sessions = CopyOnWriteArrayList<Session>()
    /** The company each client last played, so they get it back on rejoining. */
    private val claims = ConcurrentHashMap(claimed)
    /** Clients that have played in this game, so one coming back is said to be back. */
    private val seen: MutableSet<String> = ConcurrentHashMap.newKeySet<String>().apply { addAll(claimed.keys) }

    /** The company each client last played, to keep for next time. */
    val claimsNow: Map<String, Int> get() = HashMap(claims)

    /** Each company's password hashed, kept here and never in the world, so it isn't in saves or checksums. */
    private val passwords = ConcurrentHashMap(passwords)

    /** Each company's password hashed, to keep for next time. */
    val passwordsNow: Map<Int, String> get() = HashMap(passwords)

    /** The companies players can play, as last sent to everyone. */
    @Volatile private var currentCompanies: List<CompanyInfo> = emptyList()
    actual val companies: List<CompanyInfo> get() = currentCompanies
    private val free = ArrayList(free)
    /** Slots promised to new companies whose commands haven't run yet, with the frame each runs in. */
    private val promised = HashMap<Int, Long>()
    /** The last frame a company is renamed or given a new insignia in, so the companies are sent again once it's run; -1 if none. Game thread only. */
    private var renamedIn = -1L
    private val listener = Listener(port, beat, ::connected)
    private val webSocket = try {
        webSocketPort?.let { WebSocketListener(it, beat, ::connected) }
    } catch (e: Exception) {
        listener.close()
        throw e
    }
    actual val webSocketPort: Int? get() = webSocket?.port
    private val id = UUID.randomUUID().toString()
    /** Packs being sent now, each on a thread of its own. */
    private val senders = AtomicInteger()
    @Volatile private var closed = false

    /** Something to say about what's happening, for the log. */
    actual var log: (String) -> Unit = {}

    actual val port get() = listener.port

    /** Who's playing now, the host first. */
    actual val players: List<Player>
        get() = (if (hostCompany >= 0 || hostName.isNotEmpty()) listOf(Player(hostName, hostCompany)) else emptyList()) +
            sessions.filter { it.joined }.map { Player(it.name, it.company) }

    @Volatile private var recentChat: List<ChatLine> = emptyList()
    actual val chat: List<ChatLine> get() = recentChat

    actual fun start() {
        runner.onGameThread { g -> g.broadcast = ::broadcast }
        sendPlayers()
        listener.start()
        webSocket?.start()
        if (announce) LanDiscovery.announce({ closed }) {
            val w = runner.game?.world
            Beacon(name, port, players.size, Wire.PROTOCOL, password.isNotEmpty(), id,
                w?.let { Calendar.year(it.startYear, runner.day) } ?: 0, w?.width ?: 0)
        }
        log("Hosting $name on port $port" + (webSocketPort?.let { ", WebSocket on $it" } ?: ""))
    }

    /** Closes the game, telling everyone in why: [Reject.CLOSED], or [Reject.RESTARTING] for a new game they can join. */
    actual fun stop(reason: Int) {
        synchronized(sessions) { closed = true }
        listener.close()
        webSocket?.close()
        for (s in sessions) {
            if (s.joined) s.connection.send(Message.Rejected(reason))
            s.connection.close("server closed")
        }
        runner.onGameThread { g -> g.broadcast = null }
    }

    /** Says [text] to everyone, from the host, or as [from] with no company. */
    actual fun say(text: String, from: String?) {
        tell(if (from != null) Message.Chat(from, -1, text.take(CHAT_MOST)) else Message.Chat(hostName, hostCompany, text.take(CHAT_MOST)))
    }

    /** Keeps [m] and sends it to everyone in, in the same order for all. */
    @Synchronized private fun tell(m: Message.Chat) {
        recentChat = (recentChat + ChatLine(m.name, m.company, m.text, m.event)).takeLast(Remote.CHAT_KEPT)
        for (s in sessions) if (s.joined) s.connection.send(m)
    }

    /** Sets the password for [company], or clears it if [password] is empty. */
    actual fun lock(company: Int, password: String) {
        if (company < 0) return
        if (password.isEmpty()) passwords.remove(company)
        else {
            passwords[company] = hash(password)
            // Only those on the company now keep coming back to it without the new password.
            val on = sessions.filter { it.joined && it.company == company }.map { it.client }.toSet()
            claims.entries.removeAll { it.value == company && it.key !in on }
        }
        log("The password for company $company was ${if (password.isEmpty()) "cleared" else "set"}")
        sendPlayers()
    }

    /** Sends the player called [name] away; true if there was one. */
    fun kick(name: String): Boolean {
        val s = sessions.firstOrNull { it.joined && it.name == name } ?: return false
        s.connection.send(Message.Rejected(Reject.KICKED))
        s.connection.close("kicked")
        return true
    }

    private fun connected(c: WireConnection) {
        synchronized(sessions) {
            if (closed || sessions.size >= MAX_CONNECTIONS) return c.cut()
            val s = Session(c)
            c.onMessage = { m -> take(s, m) }
            c.onClosed = { why -> left(s, why) }
            sessions += s
            c.start()
        }
    }

    private fun take(s: Session, m: Message) {
        when (m) {
            is Message.Hello -> if (!s.helloed) {
                s.helloed = true
                runner.onGameThread { g -> admit(s, m, g) }
            }
            is Message.Look -> if (!s.helloed) {
                s.helloed = true
                runner.onGameThread { g ->
                    if (m.protocol != Wire.PROTOCOL) refuse(s, Reject.VERSION)
                    else {
                        s.connection.send(Message.Players(players, companiesOf(g.world), g.world.roster.packs.filter { it.id != Packs.BASE_ID }))
                        s.connection.close("looked")
                    }
                }
            }
            // Another asked for while one is sending is ignored.
            is Message.PackGet -> if (!s.helloed && s.sending.compareAndSet(false, true)) runner.onGameThread { g ->
                when {
                    m.protocol != Wire.PROTOCOL -> refuse(s, Reject.VERSION)
                    // Only packs this game uses; the base pack comes with the game.
                    m.ref.id == Packs.BASE_ID || m.ref !in g.world.roster.packs -> refuse(s, Reject.NO_PACK)
                    senders.incrementAndGet() > MAX_PACK_SENDERS -> {
                        senders.decrementAndGet()
                        refuse(s, Reject.FULL)
                    }
                    else -> Thread({
                        try {
                            sendPack(s, m.ref)
                        } finally {
                            senders.decrementAndGet()
                            s.sending.set(false)
                        }
                    }, "interchange-pack").apply { isDaemon = true }.start()
                }
            }
            is Message.Lock -> if (s.joined && s.company >= 0) lock(s.company, m.password.take(PASSWORD_MOST))
            is Message.Request -> {
                val c = m.command
                if (s.joined && s.company >= 0 && c.company == s.company && c !is Command.NewCompany &&
                    (c !is Command.SetInsignia || Insignia.valid(c.pixels))
                ) runner.request(c)
            }
            is Message.Say -> if (s.joined) tell(Message.Chat(s.name, s.company, m.text.take(CHAT_MOST)))
            Message.Resync -> if (s.joined) runner.onGameThread { g ->
                log("${s.name} went out of step at frame ${g.frame}, sending the world again")
                welcome(s, g)
            }
            else -> {}
        }
    }

    /**
     * Sends [ref]'s zip to [s] in parts, waiting while they're slow to read so it isn't all held at once. A player
     * who stops reading for [PACK_STALL_MILLIS] is let go.
     */
    private fun sendPack(s: Session, ref: PackRef) {
        val c = s.connection
        if (c.isClosed) return
        val zip = try { packBytes(ref) } catch (e: Exception) { null }
        if (zip == null || zip.size > Packs.MAX_TOTAL) return refuse(s, Reject.NO_PACK)
        log("Sending pack ${ref.id} ${ref.version} to ${c.address}")
        var at = 0
        do {
            val since = System.nanoTime()
            while (c.backlog > PACK_PART * 4L) {
                if (c.isClosed) return
                if (System.nanoTime() - since > PACK_STALL_MILLIS * 1_000_000) return c.close("stopped reading")
                Thread.sleep(20)
            }
            if (c.isClosed) return
            val n = minOf(PACK_PART, zip.size - at)
            c.send(Message.PackPart(ref, at, zip.size, zip.copyOfRange(at, at + n)))
            at += n
        } while (at < zip.size)
    }

    /** On the game thread: lets [s] in if it may come, with a company. */
    private fun admit(s: Session, hello: Message.Hello, g: Game) {
        val w = g.world
        val reason = when {
            hello.protocol != Wire.PROTOCOL -> Reject.VERSION
            password.isNotEmpty() && hello.password != password -> Reject.PASSWORD
            else -> 0
        }
        if (reason != 0) return refuse(s, reason)
        // The same client on an older connection doesn't count, as it's let go once this one is let in.
        val same = { o: Session -> o !== s && hello.client.isNotEmpty() && o.client == hello.client }
        if (sessions.count { it.joined && !same(it) } >= MAX_PLAYERS) return refuse(s, Reject.FULL)
        promised.values.removeAll { it < g.frame }
        // A company nobody played yet, from [free], or a slot for a new one; -1 for neither.
        var unplayed = -1
        var slot = -1
        val company = when {
            hello.join == Message.SPECTATE -> -1
            hello.join >= 0 -> when {
                !playable(w, hello.join) && hello.join !in promised -> return refuse(s, Reject.NO_COMPANY)
                // The company played last is theirs to come back to; any other needs its password.
                claims[hello.client] != hello.join && !opens(hello.join, hello.companyPassword) -> return refuse(s, Reject.COMPANY_PASSWORD)
                else -> hello.join
            }
            else -> {
                free.removeAll { !playable(w, it) }
                unplayed = free.firstOrNull() ?: -1
                if (unplayed < 0) {
                    slot = newSlot(w)
                    if (slot < 0) return refuse(s, Reject.FULL)
                }
                if (unplayed >= 0) unplayed else slot
            }
        }
        // Let in: the same client on an older connection, perhaps one that went quiet without closing, is let go.
        for (o in sessions) if (same(o)) {
            o.replaced = true
            o.joined = false
            sessions.remove(o)
            o.connection.send(Message.Rejected(Reject.REPLACED))
            o.connection.close("replaced")
            log("${o.name} joined again, closing their old connection")
        }
        val back = hello.client.isNotEmpty() && !seen.add(hello.client)
        s.name = hello.name.take(NAME_MOST).ifBlank { "Player" }
        s.client = hello.client
        if (unplayed >= 0) free.removeAt(0)
        if (slot >= 0) {
            promised[slot] = g.frame + Game.DELAY
            g.request(Command.NewCompany(slot, ""))
        }
        if (unplayed >= 0 || slot >= 0) forget(company, g)
        s.company = company
        if (company >= 0) claims[hello.client] = company
        welcome(s, g)
        s.joined = true
        log("${s.name} ${if (back) "is back" else "joined"} from ${s.connection.address}, playing company $company")
        tell(Message.Chat(s.name, company, "", if (back) ChatEvent.BACK else ChatEvent.JOINED))
        sendPlayers()
    }

    /**
     * On the game thread: a slot given to a new company starts clean, with no password, no claims, and anyone
     * still on the company that went under there moved to watching.
     */
    private fun forget(slot: Int, g: Game) {
        passwords.remove(slot)
        claims.values.removeAll { it == slot }
        for (o in sessions) if (o.joined && o.company == slot) {
            o.company = -1
            welcome(o, g)
            log("${o.name} is watching now, as company $slot went under")
        }
    }

    private fun refuse(s: Session, reason: Int) {
        log("Turned away ${s.connection.address}: $reason")
        s.connection.send(Message.Rejected(reason))
        s.connection.close("refused")
    }

    /** Whether company [id] is one a player may play: a player's and still going. */
    private fun playable(w: World, id: Int) = w.human(id) && !w.companies[id].gone

    /** Whether [password] lets someone into [company]: right, or none needed. */
    private fun opens(company: Int, password: String) = passwords[company]?.let { it == hash(password) } ?: true

    /** The companies players can play, with those promised to new players that haven't started yet. */
    private fun companiesOf(w: World): List<CompanyInfo> {
        val joined = sessions.filter { it.joined }
        val ids = (w.companies.filter { playable(w, it.id) }.map { it.id } + promised.keys.filter { !playable(w, it) }).sorted()
        return ids.map { id ->
            val co = w.companies.getOrNull(id)?.takeIf { !it.gone }
            val name = co?.name ?: joined.firstOrNull { it.company == id }?.name ?: ""
            val on = joined.count { it.company == id } + if (id == hostCompany) 1 else 0
            CompanyInfo(id, name, on, passwords.containsKey(id), co?.insignia?.copyOf() ?: ByteArray(0))
        }
    }

    /** A slot for a new company: one gone under, or the next, and not promised; -1 if there's none. */
    private fun newSlot(w: World): Int {
        for (c in w.companies) if (c.gone && c.id !in promised && w.human(c.id)) return c.id
        var next = w.companies.size
        while (next in promised) next++
        return if (next < MAX_COMPANIES) next else -1
    }

    private fun welcome(s: Session, g: Game) {
        val (save, pending) = g.joining()
        s.connection.send(Message.Welcome(s.company, name, g.frame, save, pending))
    }

    /** On the game thread: sends [m] to everyone in. A player far behind on reading is let go. */
    private fun broadcast(m: Message) {
        if (m is Message.Scheduled && (m.command is Command.RenameCompany || m.command is Command.SetInsignia)) renamedIn = maxOf(renamedIn, m.frame)
        if (m is Message.Frame && renamedIn in 0..m.frame) {
            renamedIn = -1
            sendPlayers()
        }
        for (s in sessions) {
            if (!s.joined) continue
            if (s.connection.backlog > maxBacklog) {
                s.connection.closeWith(Message.Rejected(Reject.TOO_SLOW), "too far behind")
                continue
            }
            s.connection.send(m)
        }
    }

    private fun left(s: Session, why: String) {
        sessions.remove(s)
        if (s.joined && !s.replaced) {
            log("${s.name} left: $why")
            if (!closed) tell(Message.Chat(s.name, s.company, "", ChatEvent.LEFT))
            sendPlayers()
        }
    }

    /** Sends who's playing and the companies to everyone in, from the game thread where the world can be read. */
    private fun sendPlayers() = runner.onGameThread { g ->
        val m = Message.Players(players, companiesOf(g.world))
        currentCompanies = m.companies
        for (s in sessions) if (s.joined) s.connection.send(m)
    }

    actual companion object {
        const val MAX_PLAYERS = 16
        /** Connections at once, joined or not. */
        const val MAX_CONNECTIONS = 32
        actual const val NAME_MOST = 24
        actual const val CHAT_MOST = 300
        actual const val PASSWORD_MOST = 64
        /** Bytes of a pack sent in each message. */
        const val PACK_PART = 1 shl 20
        /** Packs sent at once, to different players. */
        const val MAX_PACK_SENDERS = 4
        const val PACK_STALL_MILLIS = 30_000L

        /** A password as it's kept: hashed, so the dedicated server's state folder doesn't hold it as typed. */
        fun hash(password: String): String =
            MessageDigest.getInstance("SHA-256").digest(("interchange:" + password).toByteArray()).joinToString("") { "%02x".format(it) }
        /** Bytes waiting to go to a player before they're let go. */
        const val MAX_BACKLOG = 64L shl 20
    }
}

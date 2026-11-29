package com.rm.interchange.server

import com.rm.interchange.net.CompanyInfo
import com.rm.interchange.net.WireConnection
import com.rm.interchange.net.NetworkFailure
import com.rm.interchange.net.connectWire
import com.rm.interchange.net.Heartbeat
import com.rm.interchange.net.Message
import com.rm.interchange.net.Player
import com.rm.interchange.net.Reject
import com.rm.interchange.net.Wire
import com.rm.interchange.sim.BadData
import com.rm.interchange.sim.PackRef
import com.rm.interchange.sim.Packs
import kotlin.concurrent.Volatile
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.selects.onTimeout
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.withTimeoutOrNull

/** A server wouldn't let us in, for a [com.rm.interchange.net.Reject] reason. */
class Refused(val reason: Int) : NetworkFailure("refused: $reason")

/** A download was stopped part way, as asked. */
class Cancelled : NetworkFailure("cancelled")

/**
 * A line of chat: who said it, the company they play (-1 for none) and what they said. With an [event] from
 * [com.rm.interchange.net.ChatEvent] it's the host saying player [name] joined, left or is back, with no [text].
 */
data class ChatLine(val name: String, val company: Int, val text: String, val event: Int = 0)

/**
 * A game hosted somewhere else, as one player sees it. Made by [joinAsync], which
 * waits until it's let in; then hand it to a [GameThread] to follow the game.
 * [host], [port] and [hello] are what it joined with, for joining again.
 */
class Remote private constructor(
    private val connection: WireConnection, val host: String, val port: Int, val hello: Message.Hello,
) {
    /** Messages for the game thread, in the order they came. */
    private val inbox = Channel<Message>(Channel.UNLIMITED)
    internal fun next(): Message? = inbox.tryReceive().getOrNull()

    /** The first welcome: the world as it was when we joined. */
    @Volatile var welcome: Message.Welcome? = null
        private set

    /** The company we play, -1 watching, as the latest welcome says; the server may move us to watching. */
    @Volatile var company = -1
        private set
    /** The server's name. */
    val server get() = welcome?.server ?: ""

    @Volatile var players: List<Player> = emptyList()
        private set
    /** The companies players can play, with how many are on each and which need a password. */
    @Volatile var companies: List<CompanyInfo> = emptyList()
        private set
    @Volatile var chat: List<ChatLine> = emptyList()
        private set

    /** Why the connection ended, or null while it's up. */
    @Volatile var lost: String? = null
        private set

    /**
     * After joining, the [Reject] reason the server gave for ending it, such as [Reject.KICKED], [Reject.CLOSED] or
     * [Reject.RESTARTING]; 0 if it gave none.
     */
    @Volatile var ended: Int = 0
        private set

    /** Whether we left it ourselves. */
    @Volatile var left = false
        private set

    /**
     * Whether the connection ended without us leaving, being kicked or the game closing, as when the network went
     * away, the server stopped answering or it's starting a new game; worth joining again.
     */
    val dropped: Boolean get() = lost != null && (ended == 0 || ended == Reject.RESTARTING) && !left

    @Volatile private var refused: Int = 0
    private val answered = CompletableDeferred<Unit>()

    fun send(m: Message) = connection.send(m)

    fun say(text: String) = send(Message.Say(text))

    /** Sets the password for the company we play, or clears it with an empty one. */
    fun lock(password: String) = send(Message.Lock(password))

    fun leave() {
        left = true
        connection.close("left")
    }

    /** Drops the connection at once, as the network going away would; for tests. */
    internal fun cut() = connection.cut()

    private fun take(m: Message) {
        when (m) {
            is Message.Welcome -> {
                company = m.company
                if (welcome == null) {
                    welcome = m
                    answered.complete(Unit)
                } else {
                    inbox.trySend(m)
                }
            }
            is Message.Rejected -> {
                if (welcome != null) ended = m.reason else refused = m.reason
                answered.complete(Unit)
            }
            is Message.Chat -> chat = (chat + ChatLine(m.name, m.company, m.text, m.event)).takeLast(CHAT_KEPT)
            is Message.Players -> { players = m.players; companies = m.companies }
            else -> inbox.trySend(m)
        }
    }

    companion object {
        /** Lines of chat kept. */
        const val CHAT_KEPT = 100

        /**
         * Asks the game at [host] on [port] who's playing what, without joining, for picking a company to join.
         * Throws [Refused] if it's another version, or [NetworkFailure] if the server can't be reached.
         */
        suspend fun lookAsync(host: String, port: Int, timeoutMillis: Long = 15_000): Message.Players {
            val c = connectWire(host, port)
            val answer = CompletableDeferred<Message>()
            c.onMessage = { m -> answer.complete(m) }
            c.onClosed = { why -> answer.completeExceptionally(NetworkFailure(why)) }
            try {
                c.start()
                c.send(Message.Look(Wire.PROTOCOL))
                return when (val m = withTimeoutOrNull(timeoutMillis) { answer.await() }) {
                    is Message.Players -> m
                    is Message.Rejected -> throw Refused(m.reason)
                    null -> throw NetworkFailure("timed out")
                    else -> throw Refused(Reject.VERSION)
                }
            } finally {
                c.close("looked")
            }
        }

        /**
         * Downloads packs [refs] from the game at [host] on [port] without joining, each checked to be the very one
         * asked for, and gives back their zips. [progress] hears each pack's bytes so far of its total; [cancelled]
         * stops it between parts. Throws [Refused] ([Reject.NO_PACK] for a pack the server won't send),
         * [NetworkFailure] if the server can't be reached or stops sending, [Cancelled], or [BadData] if what came
         * isn't the pack asked for.
         */
        @OptIn(ExperimentalCoroutinesApi::class)
        suspend fun fetchPacksAsync(
            host: String, port: Int, refs: List<PackRef>,
            progress: (PackRef, Int, Int) -> Unit = { _, _, _ -> }, cancelled: () -> Boolean = { false }, timeoutMillis: Long = 30_000,
        ): Map<PackRef, ByteArray> {
            val c = connectWire(host, port)
            val inbox = Channel<Message>(Channel.UNLIMITED)
            c.onMessage = { inbox.trySend(it) }
            c.onClosed = { why -> inbox.close(NetworkFailure(why)) }
            try {
                c.start()
                val got = LinkedHashMap<PackRef, ByteArray>()
                for (ref in refs) {
                    c.send(Message.PackGet(Wire.PROTOCOL, ref))
                    var zip: ByteArray? = null
                    var at = 0
                    var waited = 0L
                    while (zip == null || at < zip.size) {
                        if (cancelled()) throw Cancelled()
                        val m = select<Message?> {
                            inbox.onReceive { it }
                            onTimeout(POLL_MILLIS) { null }
                        }
                        if (m == null) {
                            waited += POLL_MILLIS
                            if (waited > timeoutMillis) throw NetworkFailure("timed out")
                            continue
                        }
                        waited = 0
                        when (m) {
                            is Message.Rejected -> throw Refused(m.reason)
                            is Message.PackPart -> {
                                if (m.ref != ref || m.total !in 0..Packs.MAX_TOTAL || m.offset != at || (zip != null && m.total != zip.size) ||
                                    m.bytes.size > m.total - at || (m.bytes.isEmpty() && m.total > 0)
                                ) throw BadData("a broken download of ${ref.id}")
                                if (zip == null) zip = ByteArray(m.total)
                                val into = zip
                                m.bytes.copyInto(into, at)
                                at += m.bytes.size
                                progress(ref, at, into.size)
                            }
                            else -> {}
                        }
                    }
                    val bytes = zip ?: ByteArray(0)
                    val pack = try {
                        Packs.unzip(bytes)
                    } catch (e: Exception) {
                        throw BadData("the ${ref.id} pack sent can't be read")
                    }
                    if (pack.ref != ref) throw BadData("the ${ref.id} pack sent isn't the one asked for")
                    got[ref] = bytes
                }
                return got
            } finally {
                c.close("fetched")
            }
        }

        private const val POLL_MILLIS = 250L

        /**
         * Connects to [host] on [port] and asks to join as [hello] says, waiting up to [timeoutMillis] to be let in.
         * Throws [Refused] if we're turned away, or [NetworkFailure] if the server can't be reached.
         */
        suspend fun joinAsync(
            host: String, port: Int, hello: Message.Hello, timeoutMillis: Long = 60_000, beat: Heartbeat = Heartbeat(),
        ): Remote {
            val c = connectWire(host, port, beat)
            val r = Remote(c, host, port, hello.copy(protocol = Wire.PROTOCOL))
            c.onMessage = r::take
            c.onClosed = { why ->
                r.lost = why
                r.answered.complete(Unit)
            }
            var joined = false
            try {
                c.start()
                c.send(r.hello)
                withTimeoutOrNull(timeoutMillis) { r.answered.await() } ?: throw NetworkFailure("timed out")
                if (r.refused != 0) throw Refused(r.refused)
                if (r.welcome == null) throw NetworkFailure(r.lost ?: "closed")
                joined = true
                return r
            } finally {
                if (!joined) c.close()
            }
        }
    }
}

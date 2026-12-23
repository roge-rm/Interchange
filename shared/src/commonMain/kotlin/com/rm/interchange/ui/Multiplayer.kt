@file:OptIn(kotlin.concurrent.atomics.ExperimentalAtomicApi::class)

package com.rm.interchange.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rm.interchange.map.companyColour
import com.rm.interchange.net.Beacon
import com.rm.interchange.net.CompanyInfo
import com.rm.interchange.net.LanDiscovery
import com.rm.interchange.net.Message
import com.rm.interchange.net.Player
import com.rm.interchange.net.ChatEvent
import com.rm.interchange.net.Reject
import com.rm.interchange.net.Wire
import com.rm.interchange.platform.MapLimits
import com.rm.interchange.platform.MapTooBig
import com.rm.interchange.platform.Network
import com.rm.interchange.platform.deviceMemory
import com.rm.interchange.platform.ioDispatcher
import com.rm.interchange.res.*
import com.rm.interchange.server.Cancelled
import com.rm.interchange.server.ChatLine
import com.rm.interchange.server.Reconnect
import com.rm.interchange.server.GameThread
import com.rm.interchange.server.Host
import com.rm.interchange.server.Refused
import com.rm.interchange.server.Remote
import com.rm.interchange.sim.BadData
import com.rm.interchange.sim.BadPack
import com.rm.interchange.sim.MissingPacks
import com.rm.interchange.sim.PackRef
import com.rm.interchange.sim.Packs
import com.rm.interchange.sim.Save
import com.rm.interchange.sim.World
import com.rm.interchange.sim.nameLength
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import kotlin.concurrent.atomics.AtomicBoolean
import kotlin.time.TimeSource
import kotlin.time.Duration.Companion.seconds

/** A game heard nearby is dropped from the list this long after its last beacon. */
private val heardFor = 4.seconds

private fun megabytes(bytes: Long): String {
    val tenths = (bytes + 50_000) / 100_000
    return "${tenths / 10}.${tenths % 10}"
}

/**
 * A text box in the game's colours. With [ready], on desktop it's typed in from the start, over what's there.
 * It takes no more than [most] characters, counted by [length].
 */
@Composable
internal fun Field(value: String, label: String, onChange: (String) -> Unit, secret: Boolean = false, keyboard: KeyboardType = KeyboardType.Text, ready: Boolean = false, most: Int = Int.MAX_VALUE, length: (String) -> Int = ::nameLength, onDone: (() -> Unit)? = null) {
    val c = LocalColors.current
    val typeNow = ready && desktopUi()
    val focus = remember { FocusRequester() }
    var typed by remember { mutableStateOf(TextFieldValue(value, if (typeNow) TextRange(0, value.length) else TextRange.Zero)) }
    LaunchedEffect(Unit) { if (typeNow) runCatching { focus.requestFocus() } }
    OutlinedTextField(
        typed.copy(text = value), { typed = fitTyped(value, it, most, length); if (typed.text != value) onChange(typed.text) }, label = { Text(label) }, singleLine = true,
        visualTransformation = if (secret) PasswordVisualTransformation() else VisualTransformation.None,
        keyboardOptions = KeyboardOptions(keyboardType = if (secret) KeyboardType.Password else keyboard, imeAction = if (onDone != null) ImeAction.Done else ImeAction.Default),
        keyboardActions = KeyboardActions(onDone = onDone?.let { done -> { done() } }),
        colors = OutlinedTextFieldDefaults.colors(
            focusedTextColor = c.text, unfocusedTextColor = c.text, focusedBorderColor = c.lit, unfocusedBorderColor = c.chromeEdge,
            focusedLabelColor = c.text, unfocusedLabelColor = c.textDim, cursorColor = c.text,
        ),
        modifier = Modifier.fillMaxWidth().focusRequester(focus).typing(),
    )
}

/** What came of trying to join: in, with the world read, or why not. */
private sealed interface Joining {
    class In(val remote: Remote, val world: World) : Joining
    class Turned(val reason: Int) : Joining
    class NeedsPacks(val packs: String) : Joining
    /** Let in, but missing [packs] the host can send; [company] is the one we were given, to come back to. */
    class Download(val company: Int, val packs: List<PackRef>) : Joining
    class Unreachable(val why: String) : Joining
}

/** A game looked at, to pick what to join as: where it is, its name, the companies in it and who's playing. */
private class Looked(val address: String, val port: Int, val name: String, val companies: List<CompanyInfo>, val players: List<Player>, val packs: List<PackRef>)

/** The address and port typed, "host" or "host:port". */
private fun parseAddress(text: String): Pair<String, Int> {
    val t = text.trim()
    if (!LanDiscovery.available) return t to 0
    val colon = t.lastIndexOf(':')
    // More than one colon is an IPv6 address without a port.
    if (colon > 0 && t.indexOf(':') == colon) t.substring(colon + 1).toIntOrNull()?.let { return t.substring(0, colon) to it }
    return t to LanDiscovery.GAME_PORT
}

/**
 * Joining a game on the network, from the title screen: your name, the games
 * heard nearby, or one by its address. Picking a game lists its companies, to
 * join one, start a new one or watch. A game or company that wants a password
 * asks for it once it's turned you away. Packs the game uses that you
 * haven't got are downloaded from the host, then it joins again. Joined, the
 * remote and the world it sent go to [onJoined].
 */
@Composable
fun MultiplayerWindow(settings: Settings, onJoined: (Remote, World) -> Unit, onClose: () -> Unit) {
    val c = LocalColors.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var looked by remember { mutableStateOf<Looked?>(null) }
    // What was last asked to join as, so a password goes with it.
    var choice by remember { mutableStateOf(Message.NEW_COMPANY) }
    var asked by remember { mutableStateOf(false) }
    var password by remember { mutableStateOf("") }
    var rejoining by remember { mutableStateOf<Int?>(null) }
    var askedCompany by remember { mutableStateOf(false) }
    var companyPassword by remember { mutableStateOf("") }
    // Set while packs are downloading, to stop them.
    var cancel by remember { mutableStateOf<AtomicBoolean?>(null) }
    // Closing the window stops a download, and the joining after it.
    DisposableEffect(Unit) { onDispose { cancel?.store(true) } }

    // Games heard, by their host's id, with when each was last heard.
    val heard = remember { mutableStateMapOf<String, Pair<Beacon, TimeSource.Monotonic.ValueTimeMark>>() }
    DisposableEffect(Unit) {
        val stop = AtomicBoolean(false)
        if (LanDiscovery.available) {
            Network.listening(true)
            LanDiscovery.listen({ stop.load() }) { b -> scope.launch { heard[b.host] = b to TimeSource.Monotonic.markNow() } }
        }
        onDispose {
            stop.store(true)
            if (LanDiscovery.available) Network.listening(false)
        }
    }
    LaunchedEffect(Unit) {
        while (LanDiscovery.available) {
            delay(1_000)
            heard.filterValues { it.second.elapsedNow() > heardFor }.keys.forEach { heard.remove(it) }
        }
    }

    val fallbackName = stringResource(Res.string.player)
    val needsPassword = stringResource(Res.string.needs_password)
    val needsCompanyPassword = stringResource(Res.string.needs_company_password)
    val wrongPassword = stringResource(Res.string.wrong_password)
    val otherVersion = stringResource(Res.string.refused_version)
    val full = stringResource(Res.string.refused_full)
    val noCompany = stringResource(Res.string.refused_company)
    val kicked = stringResource(Res.string.refused_kicked)
    val cantReach = stringResource(Res.string.cant_reach, "%s")
    val needsPacks = stringResource(Res.string.needs_packs, "%s")
    val cantLoad = stringResource(Res.string.cant_load, "%s")
    val mapTooBig = stringResource(Res.string.map_too_big, "%1", "%2")
    val memory = deviceMemory()
    val lookingText = stringResource(Res.string.looking)
    val joiningText = stringResource(Res.string.joining)
    val downloading = stringResource(Res.string.downloading_packs, "%1", "%2")
    val notSent = stringResource(Res.string.pack_not_sent, "%s")
    val broken = stringResource(Res.string.pack_broken, "%s")

    fun where(address: String, port: Int) = if (port == 0 || port == LanDiscovery.GAME_PORT) address else "$address:$port"

    /** Asks the game what companies it has, to pick one. */
    fun look(address: String, port: Int, name: String, thenJoin: Int? = null) {
        if (busy != null || address.isBlank()) return
        settings.save()
        busy = lookingText
        error = null
        scope.launch {
            try {
                val seen = withContext(ioDispatcher) { runCatching { Remote.lookAsync(address, port) } }
                seen.onSuccess { m ->
                    if (looked?.let { it.address == address && it.port == port } != true) {
                        asked = false; password = ""; askedCompany = false; companyPassword = ""
                    }
                    looked = Looked(address, port, name, m.companies, m.players, m.packs)
                    rejoining = thenJoin
                }.onFailure { e ->
                    error = if ((e as? Refused)?.reason == Reject.VERSION) otherVersion else cantReach.replace("%s", where(address, port))
                }
            } finally {
                busy = null
            }
        }
    }

    fun join(game: Looked, join: Int) {
        if (busy != null) return
        settings.save()
        if (join != choice) { askedCompany = false; companyPassword = "" }
        choice = join
        busy = joiningText
        error = null
        val hello = Message.Hello(Wire.PROTOCOL, settings.client, settings.playerName.trim().ifBlank { fallbackName }, password, join, companyPassword)
        fun names(packs: List<PackRef>) = packs.joinToString { p -> "${p.id} ${p.version}" }
        scope.launch {
            var got: Remote? = null
            var handed = false
            /** Joins as [h] and reads the world sent, with only the very packs it names. */
            suspend fun enter(h: Message.Hello): Joining = try {
                val r = Remote.joinAsync(game.address, game.port, h).also { got = it }
                val w = MapLimits.read(r.welcome!!.save, memory, mapTooBig) { Save.read(it, InstalledPacks::findExact) }
                InstalledPacks.prepare(w.roster, InstalledPacks::findExact)
                Joining.In(r, w)
            } catch (e: Refused) {
                Joining.Turned(e.reason)
            } catch (e: MissingPacks) {
                val company = got?.company ?: -1
                got?.leave()
                got = null
                // The base pack comes with the game, so missing it means another version.
                if (e.packs.any { it.id == Packs.BASE_ID }) Joining.Turned(Reject.VERSION) else Joining.Download(company, e.packs)
            } catch (e: MapTooBig) {
                Joining.Unreachable(e.message ?: "")
            } catch (e: BadData) {
                Joining.Unreachable(cantLoad.replace("%s", e.message ?: ""))
            } catch (e: Exception) {
                Joining.Unreachable(cantReach.replace("%s", where(game.address, game.port)))
            }
            try {
                // Connecting, downloading and reading the world all take a while, so none holds up the screen.
                val outcome = withContext(ioDispatcher) {
                    /** Fetches [packs] and keeps them; null if it worked, otherwise why not (also null with [stop] set, for cancelling). */
                    suspend fun download(packs: List<PackRef>): Joining? {
                        val stop = AtomicBoolean(false).also { cancel = it }
                        try {
                            val zips = Remote.fetchPacksAsync(game.address, game.port, packs, progress = { _, at, total ->
                                busy = downloading.replace("%1", megabytes(at.toLong())).replace("%2", megabytes(total.toLong()))
                            }, cancelled = { stop.load() })
                            for ((ref, zip) in zips) InstalledPacks.keepDownloaded(ref, zip)
                            return null
                        } catch (e: Cancelled) {
                            return null
                        } catch (e: Refused) {
                            return Joining.Unreachable(notSent.replace("%s", names(packs)))
                        } catch (e: BadData) {
                            return Joining.Unreachable(broken.replace("%s", e.message ?: ""))
                        } catch (e: BadPack) {
                            return Joining.Unreachable(broken.replace("%s", e.problems.first()))
                        } catch (e: Exception) {
                            return Joining.Unreachable(cantReach.replace("%s", where(game.address, game.port)))
                        } finally {
                            cancel = null
                        }
                    }
                    // Packs the game uses are fetched before joining, so a new company isn't made and left.
                    val missing = game.packs.filter { InstalledPacks.findExact(it) == null }
                    if (missing.isNotEmpty()) {
                        download(missing)?.let { return@withContext it }
                        if (missing.any { InstalledPacks.findExact(it) == null }) return@withContext null
                        busy = joiningText
                    }
                    val first = enter(hello)
                    if (first !is Joining.Download) return@withContext first
                    download(first.packs)?.let { return@withContext it }
                    if (first.packs.any { InstalledPacks.findExact(it) == null }) return@withContext null
                    busy = joiningText
                    // Back as the same client, to the company we were given.
                    when (val again = enter(hello.copy(join = if (first.company >= 0) first.company else Message.SPECTATE))) {
                        is Joining.Download -> Joining.NeedsPacks(names(again.packs))
                        else -> again
                    }
                }
                when (outcome) {
                    null -> {}
                    is Joining.Download -> error = needsPacks.replace("%s", names(outcome.packs))
                    is Joining.In -> { handed = true; onJoined(outcome.remote, outcome.world) }
                    is Joining.Turned -> when (outcome.reason) {
                        Reject.PASSWORD -> {
                            error = if (asked && password.isNotEmpty()) wrongPassword else needsPassword
                            asked = true
                        }
                        Reject.COMPANY_PASSWORD -> {
                            error = if (askedCompany && companyPassword.isNotEmpty()) wrongPassword else needsCompanyPassword
                            askedCompany = true
                        }
                        Reject.VERSION -> error = otherVersion
                        Reject.FULL -> error = full
                        Reject.NO_COMPANY -> error = noCompany
                        Reject.KICKED -> error = kicked
                        else -> error = cantReach.replace("%s", where(game.address, game.port))
                    }
                    is Joining.NeedsPacks -> error = needsPacks.replace("%s", outcome.packs)
                    is Joining.Unreachable -> error = outcome.why
                }
            } finally {
                if (!handed) got?.leave()
                busy = null
            }
        }
    }

    // Set by Rejoin: once the game has been looked at, joins as the company played before.
    LaunchedEffect(rejoining, looked, busy) {
        val game = looked
        val co = rejoining
        if (co != null && game != null && busy == null) { rejoining = null; join(game, co) }
    }

    val game = looked
    Window(
        stringResource(Res.string.multiplayer), onClose, Glyph.People,
        footer = {
            WindowActions {
                if (game != null) {
                    WindowAction(stringResource(Res.string.back), enabled = busy == null) {
                        looked = null
                        error = null
                    }
                    cancel?.let { stop -> WindowAction(stringResource(Res.string.cancel)) { stop.store(true) } }
                    if (asked || askedCompany) {
                        WindowAction(stringResource(Res.string.join), enabled = busy == null, strong = true) { join(game, choice) }
                    }
                } else {
                    WindowAction(stringResource(Res.string.join), enabled = busy == null && settings.lastAddress.isNotBlank(), strong = true) {
                        val (a, p) = parseAddress(settings.lastAddress)
                        look(a, p, where(a, p))
                    }
                }
            }
        },
    ) {
        Field(settings.playerName, stringResource(Res.string.your_name), { settings.playerName = it.take(Host.NAME_MOST) })
        if (game != null) {
            val passwordLabel = stringResource(Res.string.password)
            Head(game.name)
            ListRow(Glyph.Plus, stringResource(Res.string.new_company), null, if (busy == null) ({ join(game, Message.NEW_COMPANY) }) else null)
            for (co in game.companies) {
                // Who's playing it.
                val names = game.players.filter { it.company == co.id }.joinToString(", ") { it.name }
                val line = listOfNotNull(names.ifEmpty { pluralStringResource(Res.plurals.players_count, co.players, co.players) }, passwordLabel.takeIf { co.locked })
                    .joinToString(" · ")
                ListRow(Glyph.People, co.name.ifBlank { fallbackName }, line, if (busy == null) ({ join(game, co.id) }) else null, tint = companyColour(co.id), insignia = co.insignia)
            }
            ListRow(Glyph.Inspect, stringResource(Res.string.watch), null, if (busy == null) ({ join(game, Message.SPECTATE) }) else null)
            if (asked) Field(password, passwordLabel, { password = it }, secret = true)
            if (askedCompany) Field(companyPassword, stringResource(Res.string.company_password), { companyPassword = it.take(Host.PASSWORD_MOST) }, secret = true)
            if (error != null) Text(error ?: "", color = c.bad, style = KitType.Body)
            busy?.let { Text(it, color = c.textDim, style = KitType.Body) }
        } else {
            if (error != null) Text(error ?: "", color = c.bad, style = KitType.Body)
            busy?.let { Text(it, color = c.textDim, style = KitType.Body) }

            val last = settings.rejoin
            if (last.address.isNotBlank()) {
                ListRow(Glyph.Play, stringResource(Res.string.rejoin), listOfNotNull(last.server.takeIf { it.isNotBlank() }, where(last.address, last.port)).joinToString(" · "),
                    if (busy == null) ({ look(last.address, last.port, last.server.ifBlank { where(last.address, last.port) }, last.company.takeIf { it >= 0 } ?: Message.SPECTATE) }) else null)
            }

            if (LanDiscovery.available) {
                Head(stringResource(Res.string.games_nearby))
                if (heard.isEmpty()) Text(stringResource(Res.string.looking_for_games), color = c.textDim, style = KitType.Body)
                for ((b, _) in heard.values.sortedBy { it.first.name }) {
                    val line = listOfNotNull(
                        b.address,
                        b.year.takeIf { it > 0 }?.toString(),
                        pluralStringResource(Res.plurals.players_count, b.players, b.players),
                        if (b.locked) stringResource(Res.string.password) else null,
                        if (b.protocol != Wire.PROTOCOL) otherVersion else null,
                    ).joinToString(" · ")
                    ListRow(Glyph.People, b.name, line, if (busy != null) null else ({ look(b.address, b.port, b.name) }))
                }
            }

            Head(stringResource(Res.string.join_by_address))
            Field(settings.lastAddress, stringResource(if (LanDiscovery.available) Res.string.address else Res.string.websocket_url), { settings.lastAddress = it.trim() }, keyboard = KeyboardType.Uri)
        }
    }
}

/** Who's in: a row each, named, with the company they play in its colour, or watching. */
@Composable
private fun PlayerRows(players: List<Player>, world: World?) {
    val watching = stringResource(Res.string.watching)
    for (p in players) {
        val co = world?.companies?.getOrNull(p.company)
        ListRow(Glyph.People, p.name, co?.name ?: watching, null, tint = co?.let { companyColour(it.id) }, insignia = co?.insignia)
    }
}

/** The password for the company played here: whether it has one, and setting or clearing it. */
@Composable
private fun CompanyPassword(locked: Boolean, lock: (String) -> Unit) {
    val c = LocalColors.current
    var text by remember { mutableStateOf("") }
    Head(stringResource(Res.string.company_password))
    Text(stringResource(if (locked) Res.string.has_password else Res.string.no_password), color = c.textDim, style = KitType.Body)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        androidx.compose.foundation.layout.Box(Modifier.weight(1f)) {
            Field(text, stringResource(Res.string.password), { text = it.take(Host.PASSWORD_MOST) }, secret = true)
        }
        ActionButton(stringResource(Res.string.set_password), enabled = text.isNotEmpty(), strong = true) {
            lock(text)
            text = ""
        }
        ActionButton(stringResource(Res.string.clear_password), enabled = locked) { lock("") }
    }
}

/** [read]'s latest, picked up twice a second. */
@Composable
private fun <T> polled(key: Any?, read: () -> T): T = produceState(read(), key) {
    while (true) {
        value = read()
        delay(500)
    }
}.value

/**
 * Playing with others, from the game menu. Alone, opening the game to
 * players on the network, with a password if wanted. Hosting, the addresses
 * players can join at and who's in, and closing it again. Joined, the
 * server's name, who's in and leaving. Playing a company with others, its
 * password.
 */
@Composable
fun PlayersWindow(
    runner: GameThread,
    host: Host?,
    settings: Settings,
    opening: Boolean,
    problem: String?,
    onOpen: (password: String) -> Unit,
    onShut: () -> Unit,
    onLeave: () -> Unit,
    onClose: () -> Unit,
) {
    val c = LocalColors.current
    val remote = runner.remote
    val world = runner.game?.world
    var password by remember(remote, host) { mutableStateOf("") }
    val actions: (@Composable () -> Unit)? = if (remote == null && host == null && !LanDiscovery.available) null else {
        {
            WindowActions {
                when {
                    remote != null -> WindowAction(stringResource(Res.string.leave), onClick = onLeave)
                    host != null -> WindowAction(stringResource(Res.string.close_to_players), onClick = onShut)
                    else -> WindowAction(stringResource(Res.string.open_to_players), enabled = !opening, strong = true) {
                        settings.save()
                        onOpen(password)
                    }
                }
            }
        }
    }
    Window(stringResource(Res.string.multiplayer), onClose, Glyph.People, footer = actions) {
        when {
            remote != null -> {
                Text(remote.server, color = c.text, style = KitType.Lead, fontWeight = FontWeight.SemiBold)
                Head(stringResource(Res.string.players))
                PlayerRows(polled(remote) { remote.players }, world)
                if (runner.company >= 0) {
                    val locked = polled(remote) { remote.companies.any { it.id == runner.company && it.locked } }
                    CompanyPassword(locked) { remote.lock(it) }
                }
            }
            host != null -> {
                Head(stringResource(Res.string.players_join_at))
                val addresses = produceState<List<String>?>(null, host) {
                    while (true) {
                        value = withContext(ioDispatcher) { LanDiscovery.addresses() }
                        delay(3_000)
                    }
                }.value
                if (addresses?.isEmpty() == true) Text(stringResource(Res.string.no_network), color = c.bad, style = KitType.Body)
                for (a in addresses.orEmpty()) {
                    Text(if (host.port == LanDiscovery.GAME_PORT) a else "$a:${host.port}", color = c.text, style = KitType.Lead, fontWeight = FontWeight.SemiBold)
                    host.webSocketPort?.let { port ->
                        val address = if (':' in a) "[$a]" else a
                        Text("ws://$address:$port/", color = c.textDim, style = KitType.Body)
                    }
                }
                Head(stringResource(Res.string.players))
                PlayerRows(polled(host) { host.players }, world)
                if (runner.company >= 0) {
                    val locked = polled(host) { host.companies.any { it.id == runner.company && it.locked } }
                    CompanyPassword(locked) { host.lock(runner.company, it) }
                }
            }
            LanDiscovery.available -> {
                Field(settings.playerName, stringResource(Res.string.your_name), { settings.playerName = it.take(Host.NAME_MOST) })
                Field(password, stringResource(Res.string.password), { password = it }, secret = true)
                if (problem != null) Text(problem, color = c.bad, style = KitType.Body)
            }
        }
    }
}

/** What's been said, the latest at the bottom, each name in its company's colour, and a box to say something. */
@Composable
fun ChatWindow(read: () -> List<ChatLine>, say: (String) -> Unit, onClose: () -> Unit) {
    val c = LocalColors.current
    val lines = polled(Unit) { read() }
    var text by remember { mutableStateOf("") }
    Window(
        stringResource(Res.string.chat), onClose, Glyph.Chat, maxWidth = 700.dp, scrollable = false,
        footer = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                androidx.compose.foundation.layout.Box(Modifier.weight(1f)) {
                    Field(text, stringResource(Res.string.message), { text = it.take(Host.CHAT_MOST) })
                }
                ActionButton(stringResource(Res.string.send), enabled = text.isNotBlank(), strong = true) {
                    say(text.trim())
                    text = ""
                }
            }
        },
    ) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val columns = maxWidth >= 500.dp
            Column(
                Modifier.fillMaxWidth()
                    .then(if (columns) Modifier.heightIn(max = 480.dp) else Modifier)
                    .verticalScroll(rememberScrollState(), reverseScrolling = true),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (lines.isEmpty()) Text(stringResource(Res.string.no_chat), color = c.textDim, style = KitType.Body)
                for (line in lines) {
                    val nameColour = if (line.company >= 0) companyColour(line.company) else c.textDim
                    when {
                        line.event != 0 -> {
                            val event = when (line.event) {
                                ChatEvent.JOINED -> Res.string.chat_joined
                                ChatEvent.LEFT -> Res.string.chat_left
                                else -> Res.string.chat_back
                            }
                            Text(stringResource(event, line.name), color = c.textDim, style = KitType.Body)
                        }
                        columns -> Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text(line.name, color = nameColour, style = KitType.Body, fontWeight = FontWeight.SemiBold, modifier = Modifier.width(112.dp))
                            Text(line.text, color = c.text, style = KitType.Body, modifier = Modifier.weight(1f))
                        }
                        else -> Text(
                            buildAnnotatedString {
                                withStyle(SpanStyle(color = nameColour, fontWeight = FontWeight.SemiBold)) { append(line.name) }
                                append("  ")
                                append(line.text)
                            },
                            color = c.text, style = KitType.Body,
                        )
                    }
                }
            }
        }
    }
}

/**
 * The game on the other end can't be reached: while [state] is trying again, the try and when the next is; once it's
 * given up, why, with a way to [onTryAgain] where that could help. Closing goes back to the title screen.
 */
@Composable
fun LostWindow(state: Reconnect.State?, onTryAgain: () -> Unit, onClose: () -> Unit) {
    val c = LocalColors.current
    when (state) {
        is Reconnect.State.Trying -> Window(
            stringResource(Res.string.reconnecting), onClose, Glyph.People,
            footer = { WindowActions { WindowAction(stringResource(Res.string.cancel), strong = true, onClick = onClose) } },
        ) {
            // Ticks so the seconds count down.
            val seconds by produceState(state.secondsToNext(), state) {
                while (true) { value = state.secondsToNext(); delay(250) }
            }
            Text(stringResource(Res.string.reconnect_try, state.tries), color = c.text, style = KitType.Body)
            Text(
                if (seconds > 0) stringResource(Res.string.reconnect_next, seconds) else stringResource(Res.string.reconnect_now),
                color = c.textDim, style = KitType.Body,
            )
        }
        else -> {
            val gave = state as? Reconnect.State.GaveUp
            val canRetry = gave != null && gave.reason in setOf(Reconnect.TIMED_OUT, Reconnect.CANT_LOAD, Reject.FULL, Reject.TOO_SLOW)
            Window(
                stringResource(Res.string.connection_lost), onClose, Glyph.People,
                footer = {
                    WindowActions {
                        WindowAction(stringResource(Res.string.title_screen), strong = !canRetry, onClick = onClose)
                        if (canRetry) WindowAction(stringResource(Res.string.try_again), strong = true, onClick = onTryAgain)
                    }
                },
            ) {
                val why = when (gave?.reason) {
                    null -> stringResource(Res.string.connection_lost_line)
                    Reconnect.TIMED_OUT -> stringResource(Res.string.reconnect_timed_out)
                    Reconnect.CANT_LOAD -> stringResource(Res.string.cant_load, gave.detail)
                    Reject.VERSION -> stringResource(Res.string.refused_version)
                    Reject.PASSWORD -> stringResource(Res.string.needs_password)
                    Reject.COMPANY_PASSWORD -> stringResource(Res.string.needs_company_password)
                    Reject.FULL -> stringResource(Res.string.refused_full)
                    Reject.NO_COMPANY -> stringResource(Res.string.refused_company)
                    Reject.KICKED -> stringResource(Res.string.refused_kicked)
                    Reject.CLOSED -> stringResource(Res.string.reconnect_closed)
                    Reject.REPLACED -> stringResource(Res.string.reconnect_replaced)
                    Reject.TOO_SLOW -> stringResource(Res.string.reconnect_too_slow)
                    else -> stringResource(Res.string.reconnect_gave_up)
                }
                Text(why, color = c.text, style = KitType.Body)
            }
        }
    }
}

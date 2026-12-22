package com.rm.interchange.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.runtime.LaunchedEffect
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import androidx.compose.runtime.State
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.material3.Text
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.ImageBitmap
import com.rm.interchange.map.MapInput
import com.rm.interchange.map.MapOverlays
import com.rm.interchange.map.Moving
import com.rm.interchange.map.vehicleAt
import com.rm.interchange.map.NO_VEHICLE
import com.rm.interchange.net.Message
import com.rm.interchange.map.BuildingArt
import com.rm.interchange.map.Sheets
import androidx.compose.runtime.rememberCoroutineScope
import com.rm.interchange.map.MapView
import com.rm.interchange.map.zoomAt
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.isSpecified
import com.rm.interchange.map.LoadingLook
import com.rm.interchange.map.Pick
import com.rm.interchange.map.LandPainter
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.foundation.layout.RowScope
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.StringResource
import com.rm.interchange.sim.Traction
import com.rm.interchange.sim.removeQuote
import com.rm.interchange.sim.TrainView
import com.rm.interchange.sim.VehicleKind
import com.rm.interchange.sim.Autorenew
import com.rm.interchange.sim.Aircraft
import com.rm.interchange.sim.Carrier
import com.rm.interchange.sim.RoadVehicle
import com.rm.interchange.sim.Ship
import com.rm.interchange.sim.Train
import com.rm.interchange.sim.UpgradeWhy
import com.rm.interchange.sim.Crash
import com.rm.interchange.sim.contractView
import com.rm.interchange.sim.stockView
import com.rm.interchange.sim.contractsOn
import com.rm.interchange.sim.crashFor
import com.rm.interchange.sim.railCost
import com.rm.interchange.sim.Maglev
import com.rm.interchange.sim.maglevOpen
import com.rm.interchange.sim.hyperloopOpen
import com.rm.interchange.sim.kindOpen
import com.rm.interchange.sim.TrackKind
import com.rm.interchange.sim.Hyperloop
import com.rm.interchange.sim.canalCost
import com.rm.interchange.sim.bridgeCost
import com.rm.interchange.sim.bridgeRefusal
import com.rm.interchange.sim.stationsToJoin
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Row
import com.rm.interchange.sim.tunnelFrom
import com.rm.interchange.sim.airportRefusal
import com.rm.interchange.sim.Refusal
import com.rm.interchange.sim.roadCost
import com.rm.interchange.sim.clearCost
import com.rm.interchange.sim.removeCost
import com.rm.interchange.sim.levelCost
import com.rm.interchange.sim.plantCost
import com.rm.interchange.map.Zoom
import com.rm.interchange.map.View
import com.rm.interchange.map.startAt
import com.rm.interchange.map.buildingAt
import com.rm.interchange.platform.logLine
import com.rm.interchange.server.Game
import com.rm.interchange.server.GameThread
import com.rm.interchange.platform.MapLimits
import com.rm.interchange.platform.MapTooBig
import com.rm.interchange.platform.Network
import com.rm.interchange.platform.deviceMemory
import com.rm.interchange.server.Host
import com.rm.interchange.server.ChatLine
import com.rm.interchange.server.Reconnect
import com.rm.interchange.server.Remote
import com.rm.interchange.map.VehicleSource
import com.rm.interchange.platform.cameraCutouts
import com.rm.interchange.platform.picker
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.rm.interchange.sim.BadData
import com.rm.interchange.sim.BadPack
import com.rm.interchange.sim.NewerPack
import com.rm.interchange.sim.Calendar
import com.rm.interchange.sim.Cargo
import com.rm.interchange.sim.CargoTable
import com.rm.interchange.sim.Command
import com.rm.interchange.sim.MissingPacks
import com.rm.interchange.sim.Pack
import com.rm.interchange.sim.Packs
import com.rm.interchange.sim.Roster
import com.rm.interchange.sim.Save
import com.rm.interchange.sim.Prices
import com.rm.interchange.sim.price
import com.rm.interchange.sim.Track
import com.rm.interchange.sim.PAVED
import com.rm.interchange.sim.houseOf
import com.rm.interchange.sim.Industry
import com.rm.interchange.sim.CLOSING_NOTICE
import com.rm.interchange.sim.News
import com.rm.interchange.sim.Goal
import com.rm.interchange.sim.Campaign
import com.rm.interchange.sim.Scenario
import com.rm.interchange.sim.Scenarios
import com.rm.interchange.sim.TownSize
import com.rm.interchange.sim.newEditor
import com.rm.interchange.sim.industryFitsAt
import androidx.compose.ui.graphics.drawscope.DrawScope
import com.rm.interchange.sim.across
import com.rm.interchange.sim.along
import androidx.compose.foundation.layout.size
import androidx.compose.ui.layout.onSizeChanged
import com.rm.interchange.sim.industryAt
import com.rm.interchange.sim.approvalLevel
import com.rm.interchange.map.rememberTownLabels
import com.rm.interchange.sim.World
import com.rm.interchange.sim.WorldView
import com.rm.interchange.sim.Warning
import com.rm.interchange.sim.ClimateLine
import com.rm.interchange.sim.nearestTown
import com.rm.interchange.sim.SIGNAL_SPACING_MAX
import com.rm.interchange.sim.SIGNAL_SPACING_MIN
import com.rm.interchange.sim.Signals
import com.rm.interchange.sim.signalRunCost
import com.rm.interchange.sim.Surface
import com.rm.interchange.sim.saltDepotCost
import com.rm.interchange.sim.Mix
import com.rm.interchange.sim.CostMark
import com.rm.interchange.sim.build
import com.rm.interchange.sim.costMark
import com.rm.interchange.sim.woodBuild
import com.rm.interchange.sim.Airports
import com.rm.interchange.sim.Depots
import com.rm.interchange.sim.Order
import com.rm.interchange.sim.VehicleView
import com.rm.interchange.sim.CANAL_COST
import com.rm.interchange.sim.LOCK_DOLLARS
import com.rm.interchange.sim.DOCK_COST
import com.rm.interchange.sim.SHIPYARD_COST
import com.rm.interchange.sim.BUOY_COST
import com.rm.interchange.sim.FENCE_COST
import com.rm.interchange.sim.SHED_COST
import com.rm.interchange.sim.trackLimit
import com.rm.interchange.sim.Closure
import com.rm.interchange.sim.Spans
import com.rm.interchange.sim.mud
import kotlin.math.roundToInt
import androidx.compose.runtime.key
import com.rm.interchange.audio.AudioEngine
import com.rm.interchange.audio.Sounds
import com.rm.interchange.platform.Lifecycle
import com.rm.interchange.sim.sound.Buses
import com.rm.interchange.sim.sound.Recipes
import com.rm.interchange.sim.sound.WorldSound
import com.rm.interchange.sim.sound.newsShot
import kotlin.time.TimeSource
import com.rm.interchange.res.*
import com.rm.interchange.net.LanDiscovery
import com.rm.interchange.platform.ioDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.stringArrayResource
import org.jetbrains.compose.resources.stringResource

@Composable
fun App() {
    val settings = remember { Settings.load() }
    // Opening the stream waits on the device, so it stays off the UI thread. Bus gains follow the volume sliders.
    LaunchedEffect(Unit) {
        withContext(Dispatchers.Default) { AudioEngine.start(32, settings.audioOutput) }
        snapshotFlow { listOf(settings.sound, settings.world, settings.tools, settings.music) }.collect { (sound, world, tools, music) ->
            val gains = soundBusGains(sound, world, tools, music)
            withContext(Dispatchers.Default) { AudioEngine.busGains(gains) }
        }
    }
    InLanguage(settings.language) {
        SideEffect { Palette.safe = settings.safeColours }
        CompositionLocalProvider(LocalColors provides if (settings.safeColours) SafeColors else DarkColors) { Root(settings) }
    }
}

/** The four bus levels, each 0 to 100 and scaled by the master. Music at 0 is off and costs nothing. */
private fun soundBusGains(sound: Int, world: Int, tools: Int, music: Int): FloatArray {
    val master = sound.coerceIn(0, 100) / 100f
    val worldGain = world.coerceIn(0, 100) / 100f
    val toolsGain = tools.coerceIn(0, 100) / 100f
    val gains = FloatArray(Buses.COUNT)
    gains[Buses.TOWN] = master * worldGain
    gains[Buses.EFFECTS] = master * toolsGain
    gains[Buses.UI] = master * toolsGain
    gains[Buses.MUSIC] = master * music.coerceIn(0, 100) / 100f
    return gains
}

/** Where the app is: one of its screens, or playing. */
private enum class Screen { Title, NewGame, Playing }

/** A window open over the screen. */
/**
 * The game screen's camera, [shown], and one to [carry] over to the next game screen when the same game comes back,
 * after joining again or being sent the world again. [rejoined] keeps the service window open over a rejoin.
 */
private class KeptView {
    var shown: View? = null
    var carry: View? = null
    var rejoined = false
}

private enum class Win { Menu, Load, Settings, Packs, Overlays, Map, Finances, Vehicles, Services, Upgrades, Industries, Contracts, Values, Companies, Insignia, Town, Subsidies, Goals, Chronicle, Multiplayer, Players, Chat, Scenarios, Campaign, Scenario, SaveScenario, SaveName, Intro, Outcome }

/** A game being autosaved before it's left: [go] once it's written, [stay] if it can't be and the player stays. */
private class Leaving(val go: () -> Unit, val stay: () -> Unit, val resume: () -> Unit) {
    var failed by mutableStateOf(false)
    /** Whether it's been long enough to say it's saving. */
    var slow by mutableStateOf(false)
}

/** Picking a place by tapping the map: what to tell the player, what a tapped tile does (false if nothing there will do), and giving up. */
class MapPick(val prompt: String, val onTile: (Int) -> Boolean, val onCancel: () -> Unit)

class CopyPick(val kind: Int, val depot: Int, val count: Int)

private fun WorldView.canCopy(company: Int, kind: Int, id: Int): Boolean = when (kind) {
    ShowVehicle.TRAIN -> trains.any { it.id == id && it.owner == company && !it.wrecked }
    ShowVehicle.ROAD -> roadVehicles.any { it.id == id && it.owner == company && !it.wrecked }
    ShowVehicle.SHIP -> ships.any { it.id == id && it.owner == company }
    ShowVehicle.AIRCRAFT -> aircraft.any { it.id == id && it.owner == company && !it.wrecked }
    else -> false
}

@Composable
private fun Root(settings: Settings) {
    val scope = rememberCoroutineScope()
    val sheets = remember(scope) { Sheets(scope) }
    var screen by remember { mutableStateOf(Screen.Title) }
    var window by remember { mutableStateOf<Win?>(null) }
    var town by remember { mutableIntStateOf(-1) }
    // A world point for the map to go to, set from a window and taken by the game screen.
    val goTo = remember { mutableStateOf<Pair<Float, Float>?>(null) }
    // A vehicle the list asked the map to open.
    val showVehicle = remember { mutableStateOf<ShowVehicle?>(null) }
    // The id of the service whose window is open.
    val openService = remember { mutableStateOf<Int?>(null) }
    // The game screen's camera, and the one to carry over to the next game screen when the same game comes back.
    val kept = remember { KeptView() }
    val copyPick = remember { mutableStateOf<CopyPick?>(null) }
    // Saved from the menu since it was opened.
    var saved by remember { mutableStateOf(false) }
    var runner by remember { mutableStateOf<GameThread?>(null) }
    // Which game it is, for its saves.
    var gameId by remember { mutableStateOf("") }
    var leaving by remember { mutableStateOf<Leaving?>(null) }
    var saveFailed by remember { mutableStateOf(false) }
    // Saving was asked for by its key, so it goes back to the game rather than the menu.
    var savingByKey by remember { mutableStateOf(false) }
    // A game loaded or quit takes its service window with it.
    LaunchedEffect(runner) {
        if (!kept.rejoined) openService.value = null
        kept.rejoined = false
    }
    // The game opened to players on the network, while it is; and whether it's being opened, or why it couldn't be.
    var host by remember { mutableStateOf<Host?>(null) }
    var opening by remember { mutableStateOf(false) }
    var hostProblem by remember { mutableStateOf<String?>(null) }
    // The game joined stopped answering, and won't be joined again by itself.
    var lost by remember { mutableStateOf(false) }
    // Joining again after the connection dropped, and where it's got to; kept after giving up, for the reason.
    var reconnect by remember { mutableStateOf<Reconnect?>(null) }
    var reconnectState by remember { mutableStateOf<Reconnect.State?>(null) }
    // Counts rejoins, to say "Back in the game" for a few seconds.
    var backCount by remember { mutableIntStateOf(0) }
    var backShown by remember { mutableStateOf(false) }
    LaunchedEffect(backCount) { if (backCount > 0) { backShown = true; delay(3000); backShown = false } }
    // A connection that dropped while the app was in the background, joined again once it's shown.
    var droppedAway by remember { mutableStateOf<Remote?>(null) }
    var shown by remember { mutableStateOf(true) }
    val cantOpen = stringResource(Res.string.cant_open, "%s")
    val gameOf = stringResource(Res.string.game_of, "%s")
    var saves by remember { mutableStateOf(SavedGames.list()) }
    // The scenario editor: whether the new game screen makes a map to edit, whether the game running is one being
    // edited, and the scenario being tried from it, to go back to.
    var editorNew by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf(false) }
    var testing by remember { mutableStateOf<ByteArray?>(null) }
    var scenarios by remember { mutableStateOf(emptyList<SavedScenarios.Entry>()) }
    var editorKept by remember { mutableStateOf(false) }
    var scenarioError by remember { mutableStateOf<String?>(null) }
    // A goal being added in the editor, and which of its places the map is being tapped for.
    var goalDraft by remember { mutableStateOf<GoalDraft?>(null) }
    var picking by remember { mutableStateOf<GoalSlot?>(null) }
    var loadError by remember { mutableStateOf<String?>(null) }
    val cantLoad = stringResource(Res.string.cant_load, "%s")
    val mapTooBig = stringResource(Res.string.map_too_big, "%1", "%2")
    val memory = deviceMemory()
    val needsPacks = stringResource(Res.string.needs_packs, "%s")
    val cantAdd = stringResource(Res.string.cant_add_pack, "%s")
    val newerPack = stringResource(Res.string.pack_newer_format, "%1", "%2")
    val added = stringResource(Res.string.pack_added, "%s")
    val warning = stringResource(Res.string.pack_warning, "%s")
    val lang = languageCode()
    // The packs added, read off the main thread since each is unzipped; null until they're read.
    var packs by remember { mutableStateOf<List<Pack>?>(null) }
    var adding by remember { mutableStateOf(false) }
    var packMessage by remember { mutableStateOf<Pair<String, Boolean>?>(null) }
    fun readPacks() {
        scope.launch { packs = withContext(Dispatchers.Default) { InstalledPacks.list() } }
    }
    LaunchedEffect(Unit) { readPacks() }

    // The game saves itself when the app is put away, and sound pauses until it's brought back.
    DisposableEffect(Unit) {
        // A world being edited goes to the editor's own autosave, and a scenario being tried isn't saved at all.
        Lifecycle.onHide = {
            shown = false
            AudioEngine.pause(true)
            runner?.takeIf { it.remote == null }?.let { r ->
                if (editing) r.onGameThread { g -> SavedScenarios.autosaveEditor(g.world) }
                else if (testing == null) {
                    val id = gameId
                    r.onGameThread { g -> SavedGames.attempt { SavedGames.autosave(Save.write(g.world), g.world, r.company, id) } }
                }
            }
        }
        Lifecycle.onShow = {
            shown = true
            AudioEngine.pause(false)
        }
        onDispose {
            Lifecycle.onHide = null
            Lifecycle.onShow = null
        }
    }
    LaunchedEffect(runner, settings.reserved) { runner?.showReserved = settings.reserved }
    // Autosave follows the setting while a game runs.
    LaunchedEffect(runner, settings.autosave) { runner?.takeIf { it.remote == null && !editing && testing == null }?.autosaveDays = settings.autosaveDays }
    // The world being edited is kept every few minutes, in case the app's closed.
    LaunchedEffect(runner, editing) {
        val r = runner ?: return@LaunchedEffect
        if (!editing) return@LaunchedEffect
        while (true) {
            delay(EDITOR_AUTOSAVE_MILLIS)
            r.onGameThread { g -> SavedScenarios.autosaveEditor(g.world) }
        }
    }

    // The host last closed, stopping on a thread of its own; opening again waits for it so the port is free.
    var closing by remember { mutableStateOf<Job?>(null) }

    /** Stops [h] off the main thread, after any host already stopping, so waiting on the last waits on them all. */
    fun stopHost(h: Host) {
        val before = closing
        closing = CoroutineScope(ioDispatcher).launch {
            before?.join()
            h.stop()
        }
    }

    /** Closes the game to players, off the main thread. */
    fun closeHost() {
        val h = host ?: return
        host = null
        Network.hosting(null, 0)
        stopHost(h)
    }

    // The platform keeps the app running while the game is open to players, and shows how many are playing.
    DisposableEffect(Unit) {
        Network.stopHosting = ::closeHost
        onDispose { Network.stopHosting = null; Network.hosting(null, 0) }
    }
    LaunchedEffect(host) {
        val h = host
        if (h == null) { Network.hosting(null, 0); return@LaunchedEffect }
        // Checks host itself, since this effect isn't restarted while the app is in the background.
        while (host === h) {
            Network.hosting(h.name, h.players.size)
            delay(5000)
        }
    }

    /** Stops the game running: closes it to players or leaves the game joined, then stops its thread. */
    fun stopGame() {
        closeHost()
        hostProblem = null
        lost = false
        reconnect?.cancel()
        reconnect = null
        reconnectState = null
        droppedAway = null
        kept.carry = null
        runner?.remote?.leave()
        runner?.stop()
        runner = null
    }

    /** Where a player who doesn't leave after all goes back to. */
    fun stayHere() {
        window = null
        if (runner != null) screen = Screen.Playing
    }

    /**
     * Does [go], which drops the game running, once that game is autosaved; [stay] instead if it can't be written and
     * the player stays. A game joined or a scenario being tried isn't saved, and a world being edited only when
     * [quitting], to the editor's own autosave. The write is on the game thread, and the screen doesn't wait on it.
     */
    fun leave(stay: () -> Unit = ::stayHere, quitting: Boolean = false, go: () -> Unit) {
        if (leaving != null) return stay()
        val r = runner
        val id = gameId
        val edited = editing
        if (r == null || r.remote != null || r.game == null || (if (edited) !quitting else testing != null)) return go()
        val days = r.autosaveDays
        val paused = r.paused
        val now = Leaving(go, stay) { r.autosaveDays = days; r.paused = paused }
        leaving = now
        // Nothing more happens in the game, and no timed autosave is cut off when its thread stops.
        r.autosaveDays = 0
        r.paused = true
        r.onGameThread { g ->
            val written = SavedGames.attempt {
                if (edited) SavedScenarios.autosaveEditor(g.world)
                else SavedGames.autosave(Save.write(g.world), g.world, r.company, id)
            }
            scope.launch {
                if (leaving !== now) return@launch
                if (written) {
                    leaving = null
                    now.go()
                } else now.failed = true
            }
        }
        scope.launch {
            delay(300)
            now.slow = true
            // A crashed game thread never answers.
            delay(30_000)
            if (leaving === now) now.failed = true
        }
    }

    // The desktop window closing saves the same way.
    DisposableEffect(Unit) {
        Lifecycle.onQuit = { done, stay -> leave(stay, quitting = true, go = done) }
        onDispose { Lifecycle.onQuit = null }
    }

    // The app closing stops the game too. The stop waits behind anything already asked of the game thread, such as
    // the save made when the app was put away.
    DisposableEffect(Unit) {
        onDispose {
            closeHost()
            runner?.let { r ->
                r.remote?.leave()
                r.onGameThread { r.stop() }
            }
            runner = null
        }
    }

    /**
     * Plays the world [make] makes; [editor] for one being edited, [test] the scenario being tried from the editor,
     * [intro] to show a scenario's intro first, [game] the id of a game loaded.
     */
    fun play(make: () -> World, editor: Boolean = false, test: ByteArray? = null, intro: Boolean = false, game: String? = null) = leave {
        stopGame()
        val id = game ?: SavedGames.newGame()
        gameId = id
        val r = GameThread(make)
        // Neither a world being edited nor a scenario being tried takes the game's autosave.
        r.autosaveDays = if (editor || test != null) 0 else settings.autosaveDays
        if (editor) SavedScenarios.keepEditor()
        r.onAutosave = { bytes -> r.game?.let { SavedGames.attempt { SavedGames.autosave(bytes, it.world, r.company, id) } } }
        // Time waits while the intro is read.
        r.paused = intro
        r.start()
        runner = r
        editing = editor
        testing = test
        goalDraft = null
        picking = null
        screen = Screen.Playing
        window = if (intro) Win.Intro else null
    }

    /**
     * Follows a game joined on the network, playing the company it gave us, with no autosaves. Joined [again] after
     * the connection dropped, the camera and the open window stay as they were, if what the window shows is still there.
     */
    fun joined(remote: Remote, world: World, again: Boolean = false) = leave(stay = { remote.leave(); stayHere() }) {
        val keepWindow = window
        val view = kept.shown
        stopGame()
        settings.rejoin = LastGame(remote.host, remote.port, if (remote.company >= 0) remote.company else Message.SPECTATE, remote.server)
        settings.save()
        if (again) {
            kept.carry = view
            kept.rejoined = true
        }
        editing = false
        testing = null
        val r = GameThread({ world }, remote)
        r.company = remote.company
        r.autosaveDays = 0
        // A world sent again after going out of step needs the same packs found.
        r.onGameThread { g -> g.findPack = InstalledPacks::findExact; g.log = ::logLine }
        r.start()
        runner = r
        lost = false
        screen = Screen.Playing
        window = if (again && !(keepWindow == Win.Town && world.towns.getOrNull(town) == null)) keepWindow else null
    }

    /** Joins again where [remote] was, now its connection has dropped. */
    fun startReconnect(remote: Remote) {
        droppedAway = null
        reconnect?.cancel()
        val again = Reconnect.of(remote, { r ->
            val w = MapLimits.read(r.welcome!!.save, memory, mapTooBig) { Save.read(it, InstalledPacks::findExact) }
            InstalledPacks.prepare(w.roster, InstalledPacks::findExact)
            w
        })
        reconnect = again
        reconnectState = again.state
        again.start()
    }

    /** Opens the game to players on the network, as the company played here; the port is taken off the main thread. */
    fun openToPlayers(password: String) {
        val r = runner ?: return
        if (!LanDiscovery.available || opening || host != null || r.remote != null) return
        opening = true
        hostProblem = null
        val company = r.game?.world?.companies?.getOrNull(r.company)?.name ?: "Interchange"
        val player = settings.playerName.trim()
        // Listed by the host's name, or the company's if there's none.
        val name = if (player.isEmpty()) company else gameOf.replace("%s", player)
        val me = player.ifBlank { company }
        scope.launch {
            var made: Host? = null
            var kept = false
            try {
                closing?.join()
                val result = withContext(ioDispatcher) {
                    runCatching {
                        Host(
                            r, name, password = password, hostName = me, hostCompany = r.company,
                            packBytes = InstalledPacks::zip, webSocketPort = 0,
                        ).also { h ->
                            h.log = ::logLine
                            made = h
                            h.start()
                        }
                    }
                }
                // Kept only if the game it was opened for is still running.
                result.onSuccess { h -> if (runner === r) { host = h; kept = true } }
                    .onFailure { hostProblem = cantOpen.replace("%s", it.message ?: "") }
            } finally {
                opening = false
                if (!kept) made?.let { stopHost(it) }
            }
        }
    }

    // Watches a game joined for its connection dropping. A drop joins again, at once or when the app is next shown;
    // a kick, the game closing or leaving it opens the lost window.
    LaunchedEffect(runner) {
        val r = runner ?: return@LaunchedEffect
        val remote = r.remote ?: return@LaunchedEffect
        while (remote.lost == null) delay(500)
        if (runner !== r) return@LaunchedEffect
        if (!remote.dropped) {
            // The lost window says why the server ended it, if it said.
            if (remote.ended != 0) reconnectState = Reconnect.State.GaveUp(remote.ended)
            lost = true
        } else if (shown) startReconnect(remote)
        else droppedAway = remote
    }
    LaunchedEffect(shown, droppedAway) {
        val remote = droppedAway ?: return@LaunchedEffect
        if (shown && runner?.remote === remote) startReconnect(remote)
    }
    // Follows the reconnect: back in, the game carries on; given up, the lost window says why.
    LaunchedEffect(reconnect) {
        val again = reconnect ?: return@LaunchedEffect
        while (reconnect === again) {
            when (val st = again.state) {
                is Reconnect.State.Back -> {
                    reconnect = null
                    reconnectState = null
                    backCount++
                    // A new game the server started is a different world, so the view starts afresh.
                    joined(st.remote, st.world, again = !again.restarting)
                    return@LaunchedEffect
                }
                is Reconnect.State.GaveUp -> {
                    reconnectState = st
                    lost = true
                    return@LaunchedEffect
                }
                Reconnect.State.Cancelled -> return@LaunchedEffect
                else -> reconnectState = st
            }
            delay(250)
        }
    }

    // The latest line of chat, and the latest one read, for lighting the strip's chat button.
    val lastChat by androidx.compose.runtime.produceState<ChatLine?>(null, runner, host) {
        while (true) {
            value = (host?.chat ?: runner?.remote?.chat)?.lastOrNull()
            delay(500)
        }
    }
    /** A key for one of the menu's windows, or to save; false where it can't be done. */
    fun windowKey(action: KeyAction): Boolean {
        window = when (action) {
            KeyAction.Vehicles -> Win.Vehicles
            KeyAction.Industries -> Win.Industries
            KeyAction.Companies -> Win.Companies
            KeyAction.Save -> when {
                editing -> Win.SaveScenario
                runner?.remote != null || testing != null -> return false
                else -> {
                    saves = SavedGames.list()
                    saveFailed = false
                    savingByKey = true
                    Win.SaveName
                }
            }
            else -> return false
        }
        saved = false
        return true
    }

    var readChat by remember { mutableStateOf<ChatLine?>(null) }
    LaunchedEffect(window, lastChat) { if (window == Win.Chat) readChat = lastChat }
    val inMultiplayer = host != null || runner?.remote != null

    /** Reads a save off the main thread, with the packs it needs, and plays it, or says why it can't. */
    fun load(entry: SavedGames.Entry) {
        scope.launch {
            // The level the game opens at decodes alongside the save's read.
            sheets.get(Zoom.levelFor(View.START_HALF_WIDTH))
            val world = withContext(Dispatchers.Default) {
                try {
                    val bytes = SavedGames.read(entry.name) ?: throw BadData("missing")
                    val w = MapLimits.read(bytes, memory, mapTooBig) { Save.read(it, InstalledPacks::find) }
                    InstalledPacks.prepare(w.roster)
                    Result.success(w)
                } catch (e: BadData) {
                    Result.failure(e)
                }
            }
            world.onSuccess { w -> loadError = null; play({ w }, game = entry.game ?: SavedGames.gameOf(w.settings)) }.onFailure {
                loadError = if (it is MapTooBig) it.message else if (it is MissingPacks) needsPacks.replace("%s", it.packs.joinToString { p -> "${p.id} ${p.version}" })
                else cantLoad.replace("%s", it.message ?: "")
            }
        }
    }

    val cantOpenScenario = stringResource(Res.string.cant_load, "%s")

    /** Reads a scenario off the main thread, with the packs it needs, and plays it or edits it ([edit]), or says why it can't. */
    fun openScenario(read: () -> ByteArray?, edit: Boolean, test: ByteArray? = null) {
        scope.launch {
            val world = withContext(Dispatchers.Default) {
                try {
                    val bytes = read() ?: throw BadData("missing")
                    val w = MapLimits.read(bytes, memory, mapTooBig) { if (edit) Scenarios.edit(it, InstalledPacks::find) else Scenarios.play(it, InstalledPacks::find) }
                    InstalledPacks.prepare(w.roster)
                    Result.success(w)
                } catch (e: BadData) {
                    Result.failure(e)
                }
            }
            world.onSuccess { w -> scenarioError = null; play({ w }, editor = edit, test = test, intro = !edit) }.onFailure {
                scenarioError = if (it is MapTooBig) it.message else if (it is MissingPacks) needsPacks.replace("%s", it.packs.joinToString { p -> "${p.id} ${p.version}" })
                else cantOpenScenario.replace("%s", it.message ?: "")
                if (screen == Screen.Title) window = Win.Scenarios
            }
        }
    }

    /** Makes campaign chapter [id] off the main thread, called [title] with [intro], and plays it from its intro. */
    fun playChapter(id: String, title: String, intro: String) {
        scope.launch {
            val world = withContext(Dispatchers.Default) {
                try {
                    val w = Campaign.play(id, title, intro, InstalledPacks::find) ?: throw BadData("no chapter $id")
                    InstalledPacks.prepare(w.roster)
                    Result.success(w)
                } catch (e: BadData) {
                    Result.failure(e)
                }
            }
            world.onSuccess { w -> scenarioError = null; play({ w }, intro = true) }.onFailure {
                scenarioError = if (it is MissingPacks) needsPacks.replace("%s", it.packs.joinToString { p -> "${p.id} ${p.version}" })
                else cantOpenScenario.replace("%s", it.message ?: "")
            }
        }
    }

    /**
     * Back to the title screen: a game is saved and stopped, so Continue loads it again. A world being edited, or a
     * scenario tried from it, is only stopped, and the editor's autosave goes.
     */
    fun toTitle() = leave {
        if (editing || testing != null) SavedScenarios.clearEditor()
        stopGame()
        editing = false
        testing = null
        window = null
        screen = Screen.Title
        saves = SavedGames.list()
    }

    // A scenario won or lost while it's played says so, once.
    LaunchedEffect(runner) {
        val r = runner ?: return@LaunchedEffect
        var last = -1
        while (true) {
            delay(500)
            val w = r.game?.world ?: continue
            val o = w.scenario?.outcome ?: continue
            if (last == Scenario.OPEN && o != Scenario.OPEN && !w.editor) {
                window = Win.Outcome
                // A campaign chapter won in your own game opens the next.
                val chapter = w.scenario?.chapter.orEmpty()
                if (o == Scenario.WON && testing == null && r.remote == null && Campaign.chapter(chapter) != null && chapter !in settings.chaptersWon) {
                    settings.chaptersWon = settings.chaptersWon + chapter
                    settings.save()
                }
            }
            last = o
        }
    }

    val tapTown = stringResource(Res.string.tap_a_town)
    val tapPlace = stringResource(Res.string.tap_a_place)
    val pick = picking?.let { slot ->
        MapPick(
            if (slot == GoalSlot.Place) tapPlace else tapTown,
            { i ->
                val w = runner?.game?.world
                val d = goalDraft
                if (w != null && d != null && pickInto(w, d, slot, i)) {
                    picking = null
                    window = Win.Goals
                    true
                } else false
            },
            { picking = null; window = Win.Goals },
        )
    }

    /** Asks for a pack's file and adds it, checked off the main thread. */
    fun addPack() {
        picker.pickFile { bytes ->
            if (bytes == null) return@pickFile
            adding = true
            scope.launch {
                packMessage = withContext(Dispatchers.Default) {
                    try {
                        val pack = InstalledPacks.add(bytes)
                        (listOf(added.replace("%s", pack.name(lang))) + pack.warnings.map { warning.replace("%s", it) }).joinToString("\n") to false
                    } catch (e: BadPack) {
                        cantAdd.replace("%s", if (e is NewerPack) newerPack.replace("%1", e.format.toString()).replace("%2", e.supported.toString()) else e.problems.joinToString("\n")) to true
                    }
                }
                adding = false
                readPacks()
            }
        }
    }

    CompositionLocalProvider(LocalCompany provides (runner?.company ?: 0), LocalOpenService provides { openService.value = it }, LocalCargo provides (runner?.game?.world?.let { w -> remember(w.roster, w.cargoCount) { cargoInPlay(w) } } ?: CargoTable.BASE)) { Box(Modifier.fillMaxSize().gameKeys()) {
        when (screen) {
            Screen.Title -> TitleScreen(
                continueLine = saves.firstOrNull()?.let { date(it.day, it.startYear) + " · " + saveLine(it) },
                onContinue = { saves.firstOrNull()?.let { load(it) } },
                onNew = { editorNew = false; screen = Screen.NewGame },
                onLoad = { saves = SavedGames.list(); window = Win.Load },
                onScenarios = { scenarios = SavedScenarios.list(); editorKept = SavedScenarios.editorKept(); scenarioError = null; window = Win.Scenarios },
                onMultiplayer = { window = Win.Multiplayer },
                onPacks = { packMessage = null; window = Win.Packs },
                onSettings = { window = Win.Settings },
                onQuit = Lifecycle.window?.let { it::quit },
            )
            Screen.NewGame -> NewGameScreen(
                packs.orEmpty(),
                onStart = { ng, chosen ->
                    val editor = editorNew
                    play({
                        val roster = Roster.build(listOf(Packs.BASE) + chosen)
                        InstalledPacks.prepare(roster)
                        if (editor) World.newEditor(ng, roster) else World(ng, roster)
                    }, editor = editor)
                },
                // Back to the game it was opened from, if there is one, or to the scenarios it came from.
                onBack = {
                    screen = if (runner != null) Screen.Playing else Screen.Title
                    if (runner == null && editorNew) window = Win.Scenarios
                },
                editor = editorNew,
            )
            Screen.Playing -> {
                val r = runner
                val s = sheets
                if (r == null) {
                    Box(Modifier.fillMaxSize().background(LocalColors.current.page))
                } else {
                    Playing(r, s, settings, kept, pick, copyPick, onMenu = { saved = false; window = Win.Menu }, onOverlays = { window = Win.Overlays }, onFinances = { window = Win.Finances }, onTown = { town = it; window = Win.Town }, goTo = goTo, showVehicle = showVehicle,
                        onWindowKey = ::windowKey,
                        onMap = { window = Win.Map }, overview = window == Win.Map, townOpen = window == Win.Town, onCloseOverview = { window = null },
                        onChat = if (inMultiplayer) ({ window = Win.Chat }) else null, chatUnread = lastChat != null && lastChat !== readChat)
                }
            }
        }
        when (window) {
            Win.Menu -> if (editing) EditorMenuWindow(
                saved,
                onMap = { window = Win.Map },
                onScenario = { window = Win.Scenario },
                onGoals = { window = Win.Goals },
                onSave = { window = Win.SaveScenario },
                onTest = {
                    runner?.onGameThread { g ->
                        val bytes = Scenarios.export(g.world)
                        SavedScenarios.writeEditor(bytes)
                        scope.launch { openScenario({ bytes }, edit = false, test = bytes) }
                    }
                },
                onSettings = { window = Win.Settings },
                onTitle = { toTitle() },
                onQuit = Lifecycle.window?.let { it::quit },
                onClose = { window = null },
            ) else MenuWindow(
                saved,
                canSave = runner?.remote == null && testing == null,
                onEditor = testing?.let { bytes -> { openScenario({ bytes }, edit = true) } },
                onSave = { saves = SavedGames.list(); saveFailed = false; savingByKey = false; window = Win.SaveName },
                onLoad = { saves = SavedGames.list(); window = Win.Load },
                onNew = { window = null; editorNew = false; screen = Screen.NewGame },
                onPlayers = if (LanDiscovery.available || runner?.remote != null) ({ hostProblem = null; window = Win.Players }) else null,
                onSettings = { window = Win.Settings },
                onMap = { window = Win.Map },
                onFinances = { window = Win.Finances },
                onVehicles = { window = Win.Vehicles },
                onIndustries = { window = Win.Industries },
                onCompanies = { window = Win.Companies },
                onSubsidies = { window = Win.Subsidies },
                onGoals = { window = Win.Goals },
                onContracts = if (runner?.game?.world?.contractsOn == true) ({ window = Win.Contracts }) else null,
                onChronicle = { window = Win.Chronicle },
                onTitle = { toTitle() },
                onQuit = Lifecycle.window?.let { it::quit },
                onClose = { window = null },
            )
            Win.SaveName -> runner?.let { r ->
                r.game?.world?.let { w ->
                    val suggested = remember(r) { SavedGames.suggestedTitle(w, r.company) }
                    SaveNameWindow(suggested, saves, saveFailed, onSave = { title, over ->
                        SavedGames.save(r, title, gameId, over) { written ->
                            scope.launch {
                                if (written) {
                                    saves = SavedGames.list()
                                    saved = true
                                    window = if (savingByKey) null else Win.Menu
                                } else saveFailed = true
                            }
                        }
                    }) { window = if (savingByKey) null else Win.Menu }
                }
            }
            Win.Load -> LoadWindow(
                saves, loadError, onLoad = { load(it) },
                onRename = { entry, title -> SavedGames.rename(entry.name, title); saves = SavedGames.list() },
                onDelete = { SavedGames.delete(it.name); saves = SavedGames.list() },
                onClose = { loadError = null; window = null },
            )
            Win.Settings -> SettingsWindow(settings) { window = null }
            // The map's sheets, for industries a pack builds from base parts.
            Win.Packs -> CompositionLocalProvider(LocalSheets provides sheets) {
                PacksWindow(
                    packs.orEmpty(), adding, packMessage?.first, packMessage?.second == true,
                    onAdd = ::addPack,
                    onRemove = { p ->
                        scope.launch {
                            withContext(Dispatchers.Default) { InstalledPacks.remove(p.id) }
                            packMessage = null
                            readPacks()
                        }
                    },
                    onClose = { window = null },
                )
            }
            Win.Map -> Unit
            Win.Overlays -> OverlaysWindow(settings) { window = null }
            Win.Finances -> runner?.let { r -> FinanceWindow(r) { window = null } }
            Win.Vehicles -> runner?.let { r -> VehiclesWindow(r, { vehicle ->
                val copying = copyPick.value
                if (copying == null) {
                    showVehicle.value = vehicle
                    window = null
                } else if (vehicle.kind == copying.kind && r.view?.canCopy(r.company, vehicle.kind, vehicle.id) == true) {
                    r.request(Command.CopyVehicle(r.company, copying.kind, vehicle.id, copying.depot, copying.count))
                    copyPick.value = null
                    window = null
                }
            }, { window = Win.Services }, { window = Win.Upgrades }) { window = null } }
            Win.Services -> runner?.let { r -> ServicesWindow(r, { openService.value = it; window = null }, { window = Win.Values }) { window = Win.Vehicles } }
            Win.Upgrades -> runner?.let { r -> UpgradesWindow(r) { window = Win.Vehicles } }
            Win.Values -> runner?.let { r -> ValuesWindow(r) { window = Win.Services } }
            Win.Industries -> runner?.game?.world?.let { w ->
                // The map's sheets, for the pictures of each kind.
                CompositionLocalProvider(LocalSheets provides sheets) {
                    IndustriesWindow(w, { x, y -> goTo.value = x to y; window = null }, { runner?.request(it) }) { window = null }
                }
            }
            Win.Companies -> runner?.game?.world?.let { w -> CompaniesWindow(w, { x, y -> goTo.value = x to y; window = null }, { runner?.request(it) }, { window = Win.Insignia }) { window = null } }
            Win.Insignia -> runner?.game?.world?.let { w ->
                val own = w.companies.getOrNull(LocalCompany.current)?.takeIf { !it.gone }
                if (own != null) InsigniaWindow(own, { runner?.request(it) }) { window = Win.Companies }
                else LaunchedEffect(Unit) { window = null }
            }
            Win.Chronicle -> runner?.game?.world?.let { w -> ChronicleWindow(w, { x, y -> goTo.value = x to y; window = null }) { window = null } }
            Win.Subsidies -> runner?.game?.world?.let { w -> SubsidiesWindow(w, { x, y -> goTo.value = x to y; window = null }) { window = null } }
            Win.Contracts -> runner?.let { r -> r.game?.world?.let { w -> ContractsWindow(r, w, { x, y -> goTo.value = x to y; window = null }, { runner?.request(it) }) { window = null } } }
            Win.Goals -> runner?.game?.world?.let { w ->
                if (editing) CompositionLocalProvider(LocalSheets provides sheets) {
                    EditorGoalsWindow(w, goalDraft, { goalDraft = it }, { slot -> picking = slot; window = null }, { runner?.request(it) }) { window = null }
                }
                else GoalsWindow(w, { x, y -> goTo.value = x to y; window = null }) { window = null }
            }
            Win.Scenarios -> ScenariosWindow(
                scenarios, scenarioError,
                onContinue = if (editorKept) ({ openScenario(SavedScenarios::readEditor, edit = true) }) else null,
                onCampaign = { scenarioError = null; window = Win.Campaign },
                onNew = { window = null; editorNew = true; screen = Screen.NewGame },
                onPlay = { e -> openScenario({ SavedScenarios.read(e) }, edit = false) },
                onEdit = { e -> openScenario({ SavedScenarios.read(e) }, edit = true) },
                onDelete = { e -> SavedScenarios.delete(e.name); scenarios = SavedScenarios.list() },
                onClose = { scenarioError = null; window = null },
            )
            Win.Campaign -> CampaignWindow(settings.chaptersWon, scenarioError, ::playChapter) { scenarioError = null; window = Win.Scenarios }
            Win.Scenario -> runner?.game?.world?.let { w -> ScenarioWindow(w, { runner?.request(it) }) { window = Win.Menu } }
            Win.SaveScenario -> runner?.let { r ->
                r.game?.world?.let { w ->
                    SaveScenarioWindow(w, { name -> SavedScenarios.save(r, name) { scope.launch { saved = true; window = Win.Menu } } }) { window = Win.Menu }
                }
            }
            Win.Intro -> runner?.let { r ->
                DisposableEffect(Unit) {
                    KeyInput.intro = true
                    onDispose { KeyInput.intro = false }
                }
                // The world may still be being made.
                val w by androidx.compose.runtime.produceState(r.game?.world, r) { while (value == null) { delay(50); value = r.game?.world } }
                w?.let {
                    if (it.scenario != null) IntroWindow(it) { r.paused = false; window = null }
                    else LaunchedEffect(Unit) { r.paused = false; window = null }
                }
            }
            Win.Outcome -> runner?.game?.world?.let { w -> OutcomeWindow(w, { window = null }, { toTitle() }) }
            Win.Town -> runner?.game?.world?.let { w -> w.towns.getOrNull(town)?.let { t ->
                val net = remember(runner) { mutableStateOf(runner?.networkView) }
                LaunchedEffect(runner) { while (true) { net.value = runner?.networkView; delay(500) } }
                TownWindow(w, t, net.value, { runner?.request(it) }) { window = null } } }
            Win.Multiplayer -> MultiplayerWindow(settings, ::joined) { window = null }
            Win.Players -> runner?.let { r ->
                PlayersWindow(
                    r, host, settings, opening, hostProblem,
                    onOpen = ::openToPlayers,
                    onShut = {
                        closeHost()
                    },
                    onLeave = {
                        stopGame()
                        window = null
                        screen = Screen.Title
                    },
                    onClose = { window = null },
                )
            }
            Win.Chat -> {
                val h = host
                val remote = runner?.remote
                if (h != null) ChatWindow({ h.chat }, h::say) { window = null }
                else if (remote != null) ChatWindow({ remote.chat }, { remote.say(it) }) { window = null }
            }
            null -> {}
        }
        if (screen == Screen.Playing) openService.value?.let { id ->
            runner?.let { r -> ServiceWindow(r, id, { showVehicle.value = it; openService.value = null; window = null }) { openService.value = null } }
        }
        // Over the game only: a new game being set up stays, and the window waits for the game to come back.
        if ((lost || reconnect != null) && screen == Screen.Playing) LostWindow(reconnectState, onTryAgain = {
            val remote = runner?.remote
            if (remote != null) { lost = false; startReconnect(remote) }
        }) {
            lost = false
            stopGame()
            window = null
            screen = Screen.Title
        }
        leaving?.let { l ->
            if (l.failed) SaveFailedWindow(
                onStay = { leaving = null; l.resume(); l.stay() },
                onLeave = { leaving = null; l.go() },
            ) else SavingCover(l.slow)
        }
        if (backShown) Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).padding(12.dp), contentAlignment = Alignment.TopCenter) {
            ChromeBox { Text(stringResource(Res.string.back_in_game), color = LocalColors.current.text, style = KitType.Body, modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) }
        }
        TooltipHost(Modifier.matchParentSize())
    } }
}

/** A game being played: waits for the world to be made, then shows it. */
@Composable
private fun Playing(runner: GameThread, sheets: Sheets, settings: Settings, kept: KeptView, pick: MapPick?, copyPick: MutableState<CopyPick?>, onMenu: () -> Unit, onOverlays: () -> Unit, onFinances: () -> Unit, onTown: (Int) -> Unit, goTo: MutableState<Pair<Float, Float>?>, showVehicle: MutableState<ShowVehicle?>, onChat: (() -> Unit)?, chatUnread: Boolean, onMap: () -> Unit, overview: Boolean, townOpen: Boolean, onCloseOverview: () -> Unit, onWindowKey: (KeyAction) -> Boolean) {
    var world by remember(runner) { mutableStateOf<World?>(null) }
    // Picks up the world once it's made, or when a server sends it again.
    LaunchedEffect(runner) {
        while (true) withFrameNanos {
            runner.game?.world?.let {
                if (it !== world) {
                    // A world sent again after going out of step keeps the camera where it was.
                    if (world != null) kept.carry = kept.shown
                    world = it
                }
            }
        }
    }
    val w = world
    if (w == null) {
        Box(Modifier.fillMaxSize().background(LocalColors.current.page))
        return
    }
    key(runner, w) { CompositionLocalProvider(LocalCargo provides remember(w.roster, w.cargoCount) { cargoInPlay(w) }) { GameScreen(runner, w, sheets, settings, kept, pick, copyPick, onMenu, onOverlays, onFinances, onTown, goTo, showVehicle, onChat, chatUnread, onMap, overview, townOpen, onCloseOverview, onWindowKey) } }
}

@Composable
private fun GameScreen(runner: GameThread, world: World, sheets: Sheets, settings: Settings, kept: KeptView, pick: MapPick?, copyPick: MutableState<CopyPick?>, onMenu: () -> Unit, onOverlays: () -> Unit, onFinances: () -> Unit, onTown: (Int) -> Unit, goTo: MutableState<Pair<Float, Float>?>, showVehicle: MutableState<ShowVehicle?>, onChat: (() -> Unit)?, chatUnread: Boolean, onMap: () -> Unit, overview: Boolean, townOpen: Boolean, onCloseOverview: () -> Unit, onWindowKey: (KeyAction) -> Boolean) {
    val me = runner.company
    val c = LocalColors.current
    // The drawings of this game's vehicles: the base pack's come with the app, the others from their packs.
    remember(world) {
        sheets.useVehicles(world.roster.sprites.map { ref ->
            if (ref.pack == Packs.BASE_ID) sheets.baseVehicle(ref.name)
            else InstalledPacks.rects(ref.pack, ref.name)?.let { rects -> VehicleSource(rects) { level -> InstalledPacks.sheet(ref.pack, ref.name, level) } }
        })
        // Pack houses and industry parts go on the static sheet, so they're set before the map draws.
        val own = world.roster.buildingSprites.map { world.roster.sprites[it] }
        sheets.useBuildings(
            if (own.isEmpty()) null
            else BuildingArt(world.roster.buildingSprites, own.map { "${it.pack}/${it.name}" }, own.map { InstalledPacks.rects(it.pack, it.name) }) { i, level -> InstalledPacks.sheet(own[i].pack, own[i].name, level) },
        )
    }
    val screen = androidx.compose.ui.platform.LocalWindowInfo.current.containerSize
    val view = remember {
        // The camera carried over from the same game, or over the biggest town, or the dry land nearest the middle if
        // there are no towns, kept far enough in that the screen stays on the map.
        kept.carry?.takeIf { it.mapWidth == world.width && it.mapHeight == world.height }?.also { kept.carry = null } ?: View(world.width, world.height).apply {
            val town = world.towns.maxByOrNull { it.population }
            val i = if (town != null) world.index(town.x, town.y) else world.landNearMiddle()
            startAt(world, i % world.width + 0.5f, i / world.width + 0.5f, screen.width.toFloat(), screen.height.toFloat())
        }
    }
    kept.shown = view
    val overviewOptions = remember(runner) { OverviewOptions() }
    val mapSharp = remember(runner) { mutableStateOf(false) }
    // The overview's picture made once the map's first screen is sharp, so it doesn't hold up the start, and kept so
    // the window has one the first time it opens.
    LaunchedEffect(runner) {
        snapshotFlow { mapSharp.value }.first { it }
        val at = runner.view
        val snapshot = mapRead(runner) { MapSnapshot(it) }
        val made = withContext(overviewDispatcher) { MapImage(snapshot) }
        // The window may have made a newer one if it opened first.
        if (overviewOptions.image.value == null) {
            overviewOptions.image.value = made
            overviewOptions.imageAt = at
        }
    }
    // Going where a window asked to.
    goTo.value?.let { (x, y) ->
        view.focusX = x
        view.focusY = y
        goTo.value = null
    }

    var paused by remember { mutableStateOf(false) }
    var speed by remember { mutableIntStateOf(0) }
    // What the strip shows, set only when it changes so the screen doesn't compose every frame.
    var day by remember { mutableIntStateOf(runner.day) }
    var money by remember { mutableLongStateOf(runner.money) }
    // The temperature where the map's looking, worked out again when the day or the tile changes.
    var weather by remember { mutableStateOf("") }
    var weatherAt by remember { mutableStateOf(-1L) }
    // The game's latest view of trains, stations and signals; only the cards read it, so only they compose each tick.
    val worldView = remember { mutableStateOf(runner.view) }
    // The links and why cargo can't get there, built by the game thread only while a card or the map's links need them.
    val networkView = remember { mutableStateOf(runner.networkView) }
    val riskView = remember { mutableStateOf(runner.riskView) }
    // What the game thread published, copied over once a display frame when it changes. The game thread publishes
    // only when something changed, so a paused game sets nothing here.
    LaunchedEffect(runner) {
        while (true) withFrameNanos {
            if (runner.day != day) day = runner.day
            if (runner.money != money) money = runner.money
            val wv = runner.view?.weather
            val x = view.focusX.toInt().coerceIn(0, world.width - 1)
            val y = view.focusY.toInt().coerceIn(0, world.height - 1)
            val at = (wv?.day?.toLong() ?: -1L) * world.width * world.height + world.index(x, y)
            if (wv != null && at != weatherAt) {
                weatherAt = at
                weather = degrees(skyHere(world, wv, x, y).temperature)
            }
            if (runner.view !== worldView.value) worldView.value = runner.view
            if (runner.networkView !== networkView.value) networkView.value = runner.networkView
            if (runner.riskView !== riskView.value) riskView.value = runner.riskView
        }
    }

    var tool by remember { mutableStateOf(Tool.Inspect) }
    // The tool last used in each group, so a group's button opens on it.
    val lastTool = remember { mutableStateMapOf<ToolGroup, Tool>() }
    var removing by remember { mutableStateOf(false) }
    var stationAlongX by remember { mutableStateOf(true) }
    var signalKind by remember { mutableIntStateOf(0) }
    var signalSpacing by remember { mutableIntStateOf(4) }
    var signalPlan by remember { mutableStateOf<Command.SignalRun?>(null) }
    var priorityPlan by remember { mutableStateOf<Command.Priority?>(null) }
    var bridgeStyle by remember { mutableIntStateOf(0) }
    // The kind of track the track, station, depot, bridge and tunnel tools build: rail, guideway or tube.
    var kindPicked by remember { mutableIntStateOf(TrackKind.RAIL) }
    // A bore rather than a concrete span, for the bridge tool on tube.
    var boring by remember { mutableStateOf(false) }
    var bridgePlan by remember { mutableStateOf<Command.Bridge?>(null) }
    // The tray folds to its line once something's built, to show more of the map.
    var folded by remember { mutableStateOf(false) }
    var plan by remember { mutableStateOf<Command.Rail?>(null) }
    var stationPlan by remember { mutableStateOf<Command.Station?>(null) }
    // With picking on, platforms with stations of ours in reach wait here, with those stations' ids and names, for which to join.
    var stationPicking by remember { mutableStateOf(false) }
    var stationHeld by remember { mutableStateOf<Pair<Command.Station, List<Pair<Int, String>>>?>(null) }
    var selected by remember { mutableStateOf<Selection?>(null) }
    // The train having stops added by tapping stations, if any.
    var addingStops by remember { mutableStateOf<Int?>(null) }
    var addingRoadStops by remember { mutableStateOf<Int?>(null) }
    // A ship (false) or aircraft (true) having stops added by tapping, and which.
    var addingCraftStops by remember { mutableStateOf<Pair<Boolean, Int>?>(null) }
    // A vehicle the list asked to open: go there and show its card.
    showVehicle.value?.let { s ->
        copyPick.value = null
        view.focusX = s.x
        view.focusY = s.y
        addingStops = null
        addingRoadStops = null
        addingCraftStops = null
        selected = when (s.kind) {
            ShowVehicle.TRAIN -> Selection.Train(s.id)
            ShowVehicle.ROAD -> Selection.RoadVehicle(s.id)
            ShowVehicle.SHIP -> Selection.Ship(s.id)
            else -> Selection.Aircraft(s.id)
        }
        showVehicle.value = null
    }
    copyPick.value?.let { copying ->
        val matches = when (val sel = selected) {
            is Selection.Depot -> copying.kind == ShowVehicle.TRAIN && copying.depot == sel.id
            is Selection.Garage -> copying.kind == ShowVehicle.ROAD && copying.depot == sel.id
            is Selection.Shipyard -> copying.kind == ShowVehicle.SHIP && copying.depot == sel.id
            is Selection.Airport -> copying.kind == ShowVehicle.AIRCRAFT &&
                worldView.value?.airports?.any { it.id == sel.id && it.depot == copying.depot } == true
            else -> false
        }
        if (!matches) copyPick.value = null
    }
    fun pickCopy(kind: Int, depot: Int, count: Int) {
        val active = copyPick.value
        copyPick.value = if (active?.kind == kind && active.depot == depot) null else CopyPick(kind, depot, count)
        addingStops = null
        addingRoadStops = null
        addingCraftStops = null
        tool = Tool.Inspect
    }
    var canalPlan by remember { mutableStateOf<Command.Canal?>(null) }
    var clearPlan by remember { mutableStateOf<Command.ClearArea?>(null) }
    var removePlan by remember { mutableStateOf<Command.RemoveArea?>(null) }
    var levelPlan by remember { mutableStateOf<Command.Level?>(null) }
    var treePlan by remember { mutableStateOf<Command.PlantTrees?>(null) }
    // The track tool lays lines on its own (0), or one piece, a view piece, at a time; and where the drag is now.
    var trackPiece by remember { mutableIntStateOf(0) }
    var dragAt by remember { mutableStateOf<Pick?>(null) }
    var airportKind by remember { mutableIntStateOf(Airports.entries(Calendar.year(world.startYear, world.day)).lastOrNull { it != Airports.SEAPLANE && it != Airports.HELIPORT } ?: Airports.STRIP) }
    var runwayAlongX by remember { mutableStateOf(true) }
    var roadPlan by remember { mutableStateOf<Command.Road?>(null) }
    var roadSurface by remember { mutableIntStateOf(Surface.entries(Calendar.year(world.startYear, world.day)).last()) }
    var mapSize by remember { mutableStateOf(androidx.compose.ui.geometry.Size.Zero) }
    // Where the mouse rests over the map, read only by the tip so the screen doesn't compose as it moves.
    val hover = remember { mutableStateOf<androidx.compose.ui.geometry.Offset?>(null) }
    // The land around the camera, a few times a second. The shore and the trees are counted again every couple of seconds.
    val sound = remember(world) { WorldSound(world) }
    LaunchedEffect(sound) {
        val out = WorldSound.Frame()
        val movers = ArrayList<WorldSound.Mover>(16)
        val stations = ArrayList<WorldSound.StationSpot>(8)
        val clock = TimeSource.Monotonic
        var last = clock.markNow()
        var surveyed = clock.markNow()
        // The world's tick and edits at the last survey: a still world, as when paused, isn't counted again.
        var surveyedTick = -1L
        var surveyedTouches = -1
        var first = true
        var newsPrimed = false
        var lastNewsTick = -1L
        var chimeMark = clock.markNow()
        var chimePlayed = false
        try {
            while (true) {
                delay(200)
                val dt = last.elapsedNow().inWholeMilliseconds / 1000f
                last = clock.markNow()
                if (first || surveyed.elapsedNow().inWholeMilliseconds >= 2_000) {
                    val tick = world.tick
                    val touches = world.touches
                    if (first || tick != surveyedTick || touches != surveyedTouches) {
                        surveyedTick = tick
                        surveyedTouches = touches
                        withContext(Dispatchers.Default) { sound.survey() }
                    }
                    surveyed = clock.markNow()
                    first = false
                }
                val w = mapSize.width
                val h = mapSize.height
                if (w < 1f || h < 1f) continue
                // Tiles from the middle to the edge. Zooming out makes a tile smaller and the reach wider.
                val halfW = (w / (2f * view.halfWidth)).coerceAtLeast(4f)
                val halfH = (h / (2f * view.halfHeight)).coerceAtLeast(4f)
                val hour = (world.tick % world.dayTicks) * 24f / world.dayTicks
                val fx = view.focusX
                val fy = view.focusY
                val listener = WorldSound.Listener(fx, fy, halfW, halfH, view.turn)
                // The latest snapshot. Traction and top speed come from the roster.
                val snap = runner.view
                if (snap == null) sound.frame(listener, hour, dt, out)
                else {
                    heardMovers(world, snap, fx, fy, movers)
                    stations.clear()
                    for (s in snap.stations) stations.add(WorldSound.StationSpot(s.x, s.y, s.waypoint))
                    sound.frame(listener, hour, dt, out, movers, snap.crossings, stations)
                    // The news already on screen when this starts is old. Later items sound once.
                    if (!newsPrimed) {
                        lastNewsTick = snap.news.maxOfOrNull { it.tick } ?: -1L
                        newsPrimed = true
                    } else if (snap.news.isNotEmpty()) {
                        var newest = lastNewsTick
                        for (n in snap.news) {
                            if (n.tick <= lastNewsTick) continue
                            if (n.tick > newest) newest = n.tick
                            val shot = newsShot(n.kind, newsInView(world, sound, listener, movers, n)) ?: continue
                            if (shot.recipe == Recipes.CHIME) {
                                if (chimePlayed && chimeMark.elapsedNow().inWholeMilliseconds < CHIME_GAP_MILLIS) continue
                                chimePlayed = true
                                chimeMark = clock.markNow()
                            }
                            out.shots.add(shot)
                        }
                        lastNewsTick = newest
                    }
                }
                if (AudioEngine.running) {
                    AudioEngine.music(this, out.year, out.season)
                    AudioEngine.scene(out.count, out.keys, out.recipes, out.flags, out.params)
                    for (shot in out.shots) AudioEngine.event(shot.recipe, shot.params, shot.delay, flags = shot.flags)
                }
            }
        } finally {
            if (AudioEngine.running) {
                AudioEngine.scene(0, IntArray(0), IntArray(0), IntArray(0), FloatArray(0))
                AudioEngine.music(this, 0, 0)
            }
        }
    }
    // The scenario editor: time stands still and its own tools are out. The size of town placed or grown, the kind
    // of industry placed and how it's turned, and the area a drag would change.
    val editor = world.editor
    var townSize by remember { mutableIntStateOf(TownSize.MEDIUM) }
    var industryKind by remember { mutableStateOf(placeableKinds(world).firstOrNull()?.key ?: "") }
    var industryTurn by remember { mutableIntStateOf(0) }
    var areaPlan by remember { mutableStateOf<IntArray?>(null) }

    /** The tiles an industry of the kind chosen would take with its middle at ([x], [y]). */
    fun industryArea(x: Int, y: Int): IntArray? {
        val kind = world.roster.industries.firstOrNull { it.key == industryKind } ?: return null
        val w = kind.across(industryTurn)
        val h = kind.along(industryTurn)
        val x0 = x - (w - 1) / 2
        val y0 = y - (h - 1) / 2
        return intArrayOf(x0, y0, x0 + w - 1, y0 + h - 1)
    }

    /** The height of the corner nearest [at], for levelling to. */
    fun cornerHeight(at: Pick) = world.heightAt(at.x.roundToInt().coerceIn(0, world.width), at.y.roundToInt().coerceIn(0, world.height))

    // Build and remove commands sent from the map, for MapInput.builds.
    val buildCount = remember { intArrayOf(0) }

    fun built() {
        buildCount[0]++
        // The tray stays as it is, so the next tap lands where its buttons were. It folds only when the player folds it.
        // Once for the gesture. A drag's tiles share the one sound.
        when (tool) {
            Tool.Track, Tool.Road, Tool.TramRails, Tool.Canal, Tool.Clear, Tool.Remove, Tool.Level, Tool.Trees -> Sounds.earth()
            Tool.Signals, Tool.Bridge, Tool.Wires -> Sounds.clunk()
            else -> {}
        }
    }

    // An editor command that changed nothing says so in the tray for a few seconds.
    var refusals by remember { mutableIntStateOf(0) }
    var refused by remember { mutableStateOf(false) }
    val edits = rememberCoroutineScope()
    LaunchedEffect(refusals) { if (refusals > 0) { refused = true; delay(3000); refused = false } }
    // A bridge or airport that can't go where it was asked says why in the tray for a few seconds, on this screen only.
    var refusal by remember { mutableIntStateOf(Refusal.NONE) }
    var refusalShown by remember { mutableIntStateOf(0) }
    LaunchedEffect(refusalShown) { if (refusalShown > 0) { delay(3000); refusal = Refusal.NONE } }
    fun refuse(why: Int) { refusal = why; refusalShown++ }

    /** Runs editor command [c] on the game thread, and says so if it changed nothing. */
    fun edit(c: Command) {
        runner.onGameThread { g ->
            // Only played alone does a command run at once, to compare.
            val alone = g.broadcast == null && !g.following
            val before = if (alone) g.world.checksum() else 0L
            g.request(c)
            if (alone && g.world.checksum() == before) edits.launch { refusals++ }
        }
    }

    val kind = if (world.kindOpen(kindPicked)) kindPicked else TrackKind.RAIL
    val guideway = kind == TrackKind.GUIDEWAY
    val tube = kind == TrackKind.TUBE
    val onRail = kind == TrackKind.RAIL
    val tubeStyle = if (boring) Spans.TUNNEL else Spans.CONCRETE
    fun railFor(start: Pick, end: Pick): Command.Rail =
        (if (trackPiece == 0 || tool != Tool.Track) trackLine(me, start, end, removing)
        else pieceLine(world, me, start, end, worldPiece(LandPainter(world, view, view.halfWidth), trackPiece), removing)).copy(maglev = guideway, tube = tube)

    val stationNumber = stringResource(Res.string.station_n, "%d")
    // Sends platforms at once, or holds them for a choice when picking is on and stations of ours are in reach.
    fun buildStation(p: Command.Station) {
        val near = if (stationPicking) world.stationsToJoin(me, minOf(p.x0, p.x1)..maxOf(p.x0, p.x1), minOf(p.y0, p.y1)..maxOf(p.y0, p.y1)) else emptyList()
        if (near.isEmpty()) { stationHeld = null; runner.request(p); built(); return }
        stationHeld = p to near.map { it.id to it.name.ifEmpty { stationNumber.replace("%d", (it.id + 1).toString()) } }
    }

    val input = remember(tool, removing, stationAlongX, stationPicking, addingStops, addingRoadStops, addingCraftStops, signalKind, signalSpacing, bridgeStyle, kind, boring, roadSurface, airportKind, runwayAlongX, trackPiece, townSize, industryKind, industryTurn, pick, copyPick.value) {
        object : MapInput {
            override val builds: Int get() = buildCount[0]
            override fun buildArea(from: Pick, to: Pick): IntArray? {
                if (tool == Tool.PlaceIndustry) return industryArea(to.tileX, to.tileY)
                if (tool == Tool.Tunnel) return if (tube) null else world.companies.getOrNull(me)?.let { world.tunnelFrom(it, from.tileX, from.tileY, guideway) }?.let { intArrayOf(it.x0, it.y0, it.x1, it.y1) }
                // A drag's line, which for a diagonal piece ends off the finger.
                return plan?.let { intArrayOf(it.sx, it.sy, it.ex, it.ey) }
            }
            var start: Pick? = null
            // The height Level levels to, from where the drag starts.
            var level = 0
            val editing: Boolean
                get() = editor && tool in EDITOR_DRAGS
            override val drags: Boolean
                get() = pick == null && copyPick.value == null && addingStops == null && addingRoadStops == null && addingCraftStops == null && (editing ||
                    tool == Tool.Track || tool == Tool.Wires || tool == Tool.Signals || tool == Tool.PriorityTrack || tool == Tool.PriorityRoad || tool == Tool.Station || tool == Tool.Bridge || tool == Tool.Road || tool == Tool.TramRails || tool == Tool.Canal || tool == Tool.Clear || tool == Tool.Remove || tool == Tool.Level || tool == Tool.Trees)
            override fun tap(at: Pick) {
                val ground = world.index(at.tileX, at.tileY)
                pick?.let { it.onTile(ground); return }
                copyPick.value?.let { copying ->
                    val key = vehicleAt(world, view, moving(runner), at.screenX, at.screenY, mapSize.width, mapSize.height)
                    val (kind, id) = when {
                        key == NO_VEHICLE -> -1 to -1
                        key >= 0 -> ShowVehicle.TRAIN to key / 256
                        VehicleView.craft(key, VehicleView.SHIP) >= 0 -> ShowVehicle.SHIP to VehicleView.craft(key, VehicleView.SHIP)
                        VehicleView.craft(key, VehicleView.AIRCRAFT) >= 0 -> ShowVehicle.AIRCRAFT to VehicleView.craft(key, VehicleView.AIRCRAFT)
                        else -> ShowVehicle.ROAD to VehicleView.craft(key, VehicleView.ROAD)
                    }
                    if (kind == copying.kind && runner.view?.canCopy(me, kind, id) == true) {
                        runner.request(Command.CopyVehicle(me, kind, id, copying.depot, copying.count))
                        copyPick.value = null
                    }
                    return
                }
                if (editor) {
                    editAreaCommand(tool, me, at.tileX, at.tileY, at.tileX, at.tileY, cornerHeight(at))?.let { edit(it); built(); return }
                    when (tool) {
                        Tool.PlaceTown -> { edit(Command.PlaceTown(me, at.tileX, at.tileY, "", townSize)); built(); return }
                        Tool.GrowTown -> { townNear(world, ground).takeIf { it >= 0 }?.let { edit(Command.GrowTown(me, it, townSize)) } ?: refusals++; return }
                        Tool.PlaceIndustry -> { industryArea(at.tileX, at.tileY)?.let { a -> edit(Command.PlaceIndustry(me, industryKind, a[0], a[1], industryTurn)); built() }; return }
                        Tool.RemoveIndustry -> { world.industryAt(ground)?.takeIf { !it.closed }?.let { edit(Command.RemoveIndustry(me, it.id)) } ?: refusals++; return }
                        else -> {}
                    }
                }
                // Adding stops or looking, a tap on a building's roof means the building, not the land behind it.
                val picking = addingStops != null || addingRoadStops != null || addingCraftStops != null || tool == Tool.Inspect
                val tile = if (!picking) ground else view.buildingAt(world, at, mapSize.width, mapSize.height) {
                    world.depotTiles.containsKey(it) || world.stationTiles.containsKey(it) || world.stationBuildings.containsKey(it) || world.roadStops.containsKey(it) ||
                        world.docks.containsKey(it) || world.airportTiles.containsKey(it) || world.buoys.containsKey(it)
                } ?: ground
                addingStops?.let { id ->
                    // A station, or one of the player's rail depots to go via.
                    val station = world.stationTiles[tile] ?: world.stationBuildings[tile]
                        ?: world.depotTiles[tile]?.takeIf { world.depots.getOrNull(it)?.let { d -> d.owner == me && d.kind == Depots.RAIL } == true }?.let { Order.toDepot(it) }
                    val t = worldView.value?.trains?.firstOrNull { it.id == id }
                    if (station != null && t != null && t.orders.size < Order.ORDERS_MOST) runner.request(Command.TrainOrder(me, id, Command.TrainOrder.ORDERS, t.orders + station))
                    return
                }
                addingRoadStops?.let { id ->
                    // A station, or one of the player's garages to go via.
                    val station = world.roadStops[tile] ?: world.stationTiles[tile] ?: world.stationBuildings[tile]
                        ?: world.depotTiles[tile]?.takeIf { world.depots.getOrNull(it)?.let { d -> d.owner == me && d.kind == Depots.ROAD } == true }?.let { Order.toDepot(it) }
                    val v = worldView.value?.roadVehicles?.firstOrNull { it.id == id }
                    if (station != null && v != null && v.orders.size < Order.ORDERS_MOST) runner.request(Command.RoadOrder(me, id, Command.TrainOrder.ORDERS, v.orders + station))
                    return
                }
                addingCraftStops?.let { (air, id) ->
                    val station = if (air) world.airportTiles[tile]?.let { world.airports.getOrNull(it)?.station }
                    else world.docks[tile] ?: world.buoys[tile]
                    if (station != null) {
                        val orders = if (air) worldView.value?.aircraft?.firstOrNull { it.id == id }?.orders else worldView.value?.ships?.firstOrNull { it.id == id }?.orders
                        if (orders != null && orders.size < Order.ORDERS_MOST) runner.request(Command.CraftOrder(me, air, id, Command.TrainOrder.ORDERS, orders + station))
                    }
                    return
                }
                when (tool) {
                    Tool.Inspect -> {
                        val key = vehicleAt(world, view, moving(runner), at.screenX, at.screenY, mapSize.width, mapSize.height)
                        selected = when {
                            key != NO_VEHICLE && key >= 0 -> Selection.Train(key / 256)
                            key != NO_VEHICLE && VehicleView.craft(key, VehicleView.SHIP) >= 0 -> Selection.Ship(VehicleView.craft(key, VehicleView.SHIP))
                            key != NO_VEHICLE && VehicleView.craft(key, VehicleView.AIRCRAFT) >= 0 -> Selection.Aircraft(VehicleView.craft(key, VehicleView.AIRCRAFT))
                            key != NO_VEHICLE -> Selection.RoadVehicle(VehicleView.craft(key, VehicleView.ROAD))
                            // Another company's airport shows as its station, without buying or building.
                            world.airportTiles.containsKey(tile) -> world.airports.getOrNull(world.airportTiles.getValue(tile))?.let {
                                if (it.owner == me) Selection.Airport(it.id) else Selection.Station(it.station)
                            } ?: Selection.Tile(at.tileX, at.tileY)
                            world.docks.containsKey(tile) -> Selection.Station(world.docks.getValue(tile))
                            world.stationTiles.containsKey(tile) -> Selection.Station(world.stationTiles.getValue(tile))
                            world.stationBuildings.containsKey(tile) -> Selection.Station(world.stationBuildings.getValue(tile))
                            world.roadStops.containsKey(tile) -> Selection.Station(world.roadStops.getValue(tile))
                            world.depotTiles.containsKey(tile) -> world.depotTiles.getValue(tile).let {
                                if (world.depots[it]?.owner != me) Selection.Tile(at.tileX, at.tileY)
                                else when (world.depots[it]?.kind) {
                                    Depots.ROAD -> Selection.Garage(it)
                                    Depots.SHIPYARD -> Selection.Shipyard(it)
                                    else -> Selection.Depot(it)
                                }
                            }
                            else -> Selection.Tile(at.tileX, at.tileY)
                        }
                    }
                    Tool.Track -> { runner.request(railFor(at, at)); built() }
                    Tool.Road -> { runner.request(roadLine(me, at, at, roadSurface, removing)); built() }
                    Tool.TramRails -> { runner.request(roadLine(me, at, at, roadSurface, removing, tram = true)); built() }
                    Tool.RoadStop -> { runner.request(Command.RoadStop(me, at.tileX, at.tileY)); built() }
                    Tool.Garage -> { runner.request(garageAt(world, me, at)); built() }
                    Tool.OneWay -> { runner.request(Command.RoadOneWay(me, at.tileX, at.tileY)); built() }
                    Tool.SaltDepot -> { runner.request(Command.SaltDepot(me, at.tileX, at.tileY)); built() }
                    Tool.Canal -> { runner.request(Command.Canal(me, at.tileX, at.tileY, at.tileX, at.tileY, removing)); built() }
                    Tool.Lock -> { runner.request(Command.Lock(me, at.tileX, at.tileY)); built() }
                    Tool.Dock -> { runner.request(Command.Dock(me, at.tileX, at.tileY)); built() }
                    Tool.Shipyard -> { runner.request(Command.Shipyard(me, at.tileX, at.tileY)); built() }
                    Tool.Buoy -> { runner.request(Command.Buoy(me, at.tileX, at.tileY)); built() }
                    Tool.Airport -> Command.Airport(me, at.tileX, at.tileY, airportKind, if (runwayAlongX) Track.X else Track.Y).let { a ->
                        val why = world.companies.getOrNull(me)?.let { world.airportRefusal(it, a) } ?: Refusal.NONE
                        // Sent anyway, as the check reads the world a few ticks early; the sim has the last word.
                        runner.request(a)
                        if (why != Refusal.NONE) refuse(why) else built()
                    }
                    Tool.Wires -> if (onRail) { runner.request(trackLine(me, at, at, removing).let { Command.Wire(me, it.sx, it.sy, it.ex, it.ey, it.first, it.remove) }); built() }
                    Tool.Signals -> if (removing) signalAt(world, me, at, signalled = true)?.let { runner.request(Command.SignalRun(me, at.tileX, at.tileY, at.tileX, at.tileY, it.piece, Signals.PLACED[signalKind], signalSpacing, true)); built() }
                        else signalAt(world, me, at)?.let { runner.request(it.copy(kind = Signals.PLACED[signalKind])); built() }
                    Tool.Waypoint -> { runner.request(Command.Waypoint(me, at.tileX, at.tileY)); built() }
                    Tool.PriorityTrack, Tool.PriorityRoad -> priorityRun(me, at, at, tool == Tool.PriorityRoad, !removing).let { runner.request(it); built() }
                    Tool.Tunnel -> if (!tube) { runner.request(Command.Tunnel(me, at.tileX, at.tileY, guideway)); built() }
                    Tool.SnowShed, Tool.SnowFence -> { runner.request(Command.SnowWorks(me, at.tileX, at.tileY, shed = tool == Tool.SnowShed)); built() }
                    Tool.Station -> buildStation(stationPlan(me, at, at, stationAlongX).copy(maglev = guideway, tube = tube))
                    Tool.Depot -> {
                        runner.request(depotAt(world, me, at).copy(maglev = guideway, tube = tube))
                        built()
                    }
                    Tool.Clear -> { runner.request(Command.Clear(me, at.tileX, at.tileY)); built() }
                    Tool.Remove -> { runner.request(Command.Remove(me, at.tileX, at.tileY)); built() }
                    Tool.Raise, Tool.Lower -> {
                        runner.request(Command.Terraform(me, at.x.roundToInt(), at.y.roundToInt(), tool == Tool.Raise))
                        built()
                    }
                    Tool.Level -> {
                        runner.request(Command.Level(me, at.tileX, at.tileY, at.tileX, at.tileY, cornerHeight(at)))
                        built()
                    }
                    Tool.Trees -> {
                        runner.request(Command.PlantTrees(me, at.tileX, at.tileY, at.tileX, at.tileY))
                        built()
                    }
                    else -> {}
                }
            }
            override fun dragStart(at: Pick) {
                start = at
                level = cornerHeight(at)
                dragTo(at)
            }
            override fun dragTo(at: Pick) {
                val s = start ?: return
                dragAt = at
                if (editing) {
                    areaPlan = if (tool == Tool.PlaceIndustry) industryArea(at.tileX, at.tileY) else intArrayOf(s.tileX, s.tileY, at.tileX, at.tileY)
                    return
                }
                when (tool) {
                    Tool.Road -> roadPlan = roadLine(me, s, at, roadSurface, removing)
                    Tool.TramRails -> roadPlan = roadLine(me, s, at, roadSurface, removing, tram = true)
                    Tool.Station -> { stationHeld = null; stationPlan = stationPlan(me, s, at, stationAlongX).copy(maglev = guideway, tube = tube) }
                    Tool.Bridge -> bridgePlan = bridgePlan(me, s, at, if (tube) tubeStyle else if (guideway) Spans.CONCRETE else bridgeStyle).copy(maglev = guideway, tube = tube)
                    Tool.Canal -> canalPlan = roadLine(me, s, at, 0, removing).let { Command.Canal(me, it.sx, it.sy, it.ex, it.ey, removing) }
                    Tool.Clear -> clearPlan = Command.ClearArea(me, s.tileX, s.tileY, at.tileX, at.tileY)
                    Tool.Remove -> removePlan = Command.RemoveArea(me, s.tileX, s.tileY, at.tileX, at.tileY)
                    Tool.Level -> levelPlan = Command.Level(me, s.tileX, s.tileY, at.tileX, at.tileY, level)
                    Tool.Trees -> treePlan = Command.PlantTrees(me, s.tileX, s.tileY, at.tileX, at.tileY)
                    Tool.Signals -> signalPlan = signalRun(me, s, at, Signals.PLACED[signalKind], signalSpacing, removing)
                    Tool.PriorityTrack, Tool.PriorityRoad -> priorityPlan = priorityRun(me, s, at, tool == Tool.PriorityRoad, !removing)
                    else -> plan = railFor(s, at)
                }
            }
            override fun dragEnd() {
                areaPlan?.let { a ->
                    val c = if (tool == Tool.PlaceIndustry) Command.PlaceIndustry(me, industryKind, a[0], a[1], industryTurn)
                        else editAreaCommand(tool, me, a[0], a[1], a[2], a[3], level)
                    c?.let { edit(it); built() }
                }
                plan?.let { if (tool == Tool.Wires && !onRail) return@let; runner.request(if (tool == Tool.Wires) Command.Wire(me, it.sx, it.sy, it.ex, it.ey, it.first, it.remove) else it); built() }
                stationPlan?.let { buildStation(it) }
                bridgePlan?.let { b ->
                    val why = world.companies.getOrNull(me)?.let { world.bridgeRefusal(it, b) } ?: Refusal.NONE
                    // A drag that stays on one tile goes nowhere and says nothing.
                    runner.request(b)
                    if (why == Refusal.NONE) built() else if (b.x0 != b.x1 || b.y0 != b.y1) refuse(why)
                }
                roadPlan?.let { runner.request(it); built() }
                canalPlan?.let { runner.request(it); built() }
                clearPlan?.let { runner.request(it); built() }
                removePlan?.let { runner.request(it); built() }
                levelPlan?.let { runner.request(it); built() }
                treePlan?.let { runner.request(it); built() }
                // A drag that stays on one tile is a tap on it.
                priorityPlan?.let { runner.request(it); built() }
                signalPlan?.let { if (it.sx == it.ex && it.sy == it.ey) start?.let { s -> tap(s) } else { runner.request(it); built() } }
                dragCancel()
            }
            override fun dragCancel() {
                plan = null
                stationPlan = null
                bridgePlan = null
                roadPlan = null
                canalPlan = null
                clearPlan = null
                removePlan = null
                levelPlan = null
                treePlan = null
                signalPlan = null
                priorityPlan = null
                areaPlan = null
                dragAt = null
                start = null
            }
        }
    }

    val townLabels = rememberTownLabels(c.chrome, c.text, c.textDim)
    // What the drag would take, how long it is, and whether there's the money: drawn by the finger.
    // A player who just joined may be drawn a frame or two before their company is made; costs go by the first till then.
    val company = world.companies.getOrNull(me) ?: world.companies[0]
    val dragged: Pair<Int, Long>? = plan?.let { p ->
        if (tool == Tool.Wires && !onRail) null
        else if (tool == Tool.Wires) Track.line(world, p.sx, p.sy, p.ex, p.ey, p.first)?.let { it.size to it.sumOf { e -> world.build(Prices.WIRE, Mix.WIRE, e / 64) } }
        else world.railCost(p).let { (cost, n) -> if (cost < 0) null else n to cost }
    } ?: roadPlan?.let { p -> world.roadCost(company, p).takeIf { it >= 0 }?.let { (maxOf(kotlin.math.abs(p.ex - p.sx), kotlin.math.abs(p.ey - p.sy)) + 1) to it } }
        ?: canalPlan?.let { p -> world.canalCost(company, p).let { (cost, n) -> n to cost } }
        ?: clearPlan?.let { p -> world.clearCost(me, p).let { (cost, n) -> n to cost } }
        ?: removePlan?.let { p -> world.removeCost(me, p).let { (cost, n) -> n to cost } }
        ?: levelPlan?.let { p -> world.levelCost(p).let { (cost, n) -> n to cost } }
        ?: treePlan?.let { p -> world.plantCost(p).let { (cost, n) -> n to cost } }
        ?: signalPlan?.takeIf { !it.remove }?.let { p -> world.signalRunCost(p).let { (cost, n) -> n to cost } }
        ?: stationPlan?.let { p ->
            // A tile at a time, as the sim charges it, for the land and frost on each.
            var cost = 0L
            for (y in minOf(p.y0, p.y1)..maxOf(p.y0, p.y1)) for (x in minOf(p.x0, p.x1)..maxOf(p.x0, p.x1)) if (world.inside(x, y)) cost += world.build(if (p.tube) Hyperloop.PLATFORM else if (p.maglev) Maglev.PLATFORM else Prices.PLATFORM, Mix.PLATFORM, world.index(x, y))
            ((kotlin.math.abs(p.x1 - p.x0) + 1) * (kotlin.math.abs(p.y1 - p.y0) + 1)) to cost
        }
        ?: bridgePlan?.let { p -> world.bridgeCost(company, p).takeIf { it >= 0 }?.let { (maxOf(kotlin.math.abs(p.x1 - p.x0), kotlin.math.abs(p.y1 - p.y0)) + 1) to it } }
    // Building's free in the editor.
    val dragText = if (editor) null else dragged?.takeIf { it.first > 0 }?.let { (n, cost) ->
        val tiles = pluralStringResource(if (signalPlan != null) Res.plurals.drag_signals else Res.plurals.drag_tiles, n, n)
        if (cost < 0) stringResource(Res.string.drag_back, tiles, money(-cost))
        else stringResource(Res.string.drag_label, tiles, money(cost))
    }
    val shortOf = dragged != null && dragged.second > money
    // What a right click on the map does, set below with the keys.
    val cancelling = remember { arrayOf<() -> Unit>({}) }
    val measurer = rememberCappedMeasurer()
    // Money as the language writes it, for drawing over the map outside composition.
    val moneyPattern = stringResource(Res.string.money, "%s")
    // Where the mouse is with no button down, for edge scrolling; not state, as only the frame loop reads it.
    val pointer = remember { arrayOf(androidx.compose.ui.geometry.Offset.Unspecified) }
    val watchPointer = Modifier.pointerInput(Unit) {
        awaitPointerEventScope {
            while (true) {
                val e = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                val p = e.changes.firstOrNull() ?: continue
                pointer[0] = if (e.type == androidx.compose.ui.input.pointer.PointerEventType.Exit ||
                    p.type != androidx.compose.ui.input.pointer.PointerType.Mouse || p.pressed
                ) androidx.compose.ui.geometry.Offset.Unspecified else p.position
            }
        }
    }
    BoxWithConstraints(Modifier.fillMaxSize().then(watchPointer)) {
        val layout = screenLayout(maxWidth, maxHeight)
        val edgeScroll = rememberUpdatedState(settings.edgeScroll && isDesktop(maxWidth, maxHeight))
        val edgeZone = with(LocalDensity.current) { EDGE_ZONE.dp.toPx() }
        // A buying list takes up to a good share of an upright screen; on a short one, whatever its card has left.
        val listHeight = if (layout.short) maxHeight else (maxHeight * 0.42f).coerceIn(160.dp, 400.dp)
        val gap = if (layout.compact) 6.dp else 10.dp
        val compactTools = layout.compact || layout.short || layout.narrow
        val safe = WindowInsets.safeDrawing
        mapSize = androidx.compose.ui.geometry.Size(constraints.maxWidth.toFloat(), constraints.maxHeight.toFloat())

        val mapDescription = stringResource(Res.string.map_description)
        val showPriority = settings.priority || tool == Tool.PriorityTrack || tool == Tool.PriorityRoad
        // An industry shows red where it won't fit.
        val areaBad = areaPlan?.let { a ->
            tool == Tool.Lower || tool == Tool.ClearTrees || (tool == Tool.PlaceIndustry && !world.industryFitsAt(industryKind, a[0], a[1], industryTurn))
        } ?: false
        MapView(
            world, sheets, view, { runner.view }, input, { moving(runner) }, Modifier.fillMaxSize().letsGoOfText().semantics { contentDescription = mapDescription },
            overlay = drawLit(world, view, worldView.value, riskView.value, showPriority, settings.risk, plan?.let { p -> { painter -> drawTrackPlan(world, painter, p) } }
                ?: (stationPlan ?: stationHeld?.first)?.let { p -> { painter -> drawStationPlan(world, painter, p) } }
                ?: bridgePlan?.let { p -> { painter -> drawBridgePlan(world, painter, p) } }
                ?: roadPlan?.let { p -> { painter -> drawRoadPlan(world, painter, p) } }
                ?: canalPlan?.let { p -> { painter -> drawCanalPlan(world, painter, p) } }
                ?: clearPlan?.let { p -> { painter -> drawClearPlan(world, painter, p) } }
                ?: removePlan?.let { p -> { painter -> drawClearPlan(world, painter, p) } }
                ?: levelPlan?.let { p -> { painter -> drawAreaPlan(world, painter, intArrayOf(p.x0, p.y0, p.x1, p.y1), removing = false) } }
                ?: treePlan?.let { p -> { painter -> drawAreaPlan(world, painter, intArrayOf(p.x0, p.y0, p.x1, p.y1), removing = false) } }
                ?: signalPlan?.let { p -> { painter -> drawSignalPlan(world, painter, p) } }
                ?: priorityPlan?.let { p -> { painter -> drawPriorityPlan(world, painter, p) } }
                ?: areaPlan?.let { a ->
                    val draw: DrawScope.(LandPainter) -> Unit = { painter -> drawAreaPlan(world, painter, a, removing = areaBad) }
                    draw
                }),
            overlayKey = listOf(
                litKey(worldView.value, riskView.value, showPriority, settings.risk), plan, stationPlan ?: stationHeld?.first, bridgePlan,
                roadPlan, canalPlan, clearPlan, removePlan, levelPlan, treePlan, signalPlan, priorityPlan, areaPlan?.toList(), areaBad,
                Palette.safe,
            ),
            label = dragAt?.takeIf { dragText != null }?.let { at -> { drawDragLabel(world, view, measurer, dragText!!, shortOf, at) } },
            page = c.page,
            loading = remember(c) { LoadingLook(rail = c.textDim, train = c.accent, trim = c.text, text = c.textDim, style = KitType.Dim) },
            onSharp = { mapSharp.value = true },
            onHover = { hover.value = it },
            clockFrames = !overview,
            onRightClick = { cancelling[0]() },
            overlays = (if (settings.grid) MapOverlays.GRID else 0) or (if (settings.heights) MapOverlays.HEIGHTS else 0) or
                (if (settings.snow) MapOverlays.SNOW else 0) or (if (settings.condition) MapOverlays.CONDITION else 0) or (if (settings.safeColours) MapOverlays.SAFE else 0),
            labels = { into ->
                val wv = worldView.value
                with(townLabels) {
                    place(into) {
                        draw(world, view, wv?.towns.orEmpty()) { Numbers.grouped(it.toLong()) }
                        if (wv != null) drawStations(world, view, wv.stations) { it.name.ifEmpty { stationNumber.replace("%d", (it.id + 1).toString()) } }
                        if (wv != null) drawPayments(world, view, wv.payments, runner.tick, c.good) { moneyPattern.replace("%s", Numbers.grouped(it)) }
                    }
                }
            },
        )
        HoverTip(world, view, hover, mapSize, Modifier.matchParentSize())

        // Keep the buttons and readings on separate lines when one row would crowd them.
        val twoLines = maxWidth < (if (onChat != null) 760.dp else 680.dp)
        // On an upright phone with its camera in the top edge, the strip goes up round it: if each camera is small
        // enough to leave room for the buttons, and short enough to stay within the strip's first row.
        val density = LocalDensity.current
        var stripHeight by remember { mutableIntStateOf(0) }
        val windowPx = with(density) { maxWidth.toPx() }
        val rowPx = with(density) { CAMERA_ROW.dp.toPx() }
        val deepestPx = with(density) { (CAMERA_ROW + CAMERA_DEEPER).dp.toPx() }
        val topCameras = cameraCutouts().filter { it.top <= 0f && it.height > 0f }
        val cameras = if (twoLines && topCameras.isNotEmpty() && topCameras.all { it.width <= windowPx * CAMERA_SHARE && it.bottom <= deepestPx }) {
            topCameras.map { it.left..it.right }
        } else emptyList()
        // A camera deeper than the first row takes the strip down with it, so it still sits level with the row.
        val cameraDrop = with(density) { if (cameras.isEmpty()) 0.dp else (topCameras.maxOf { it.bottom } - rowPx).coerceAtLeast(0f).toDp() }
        StatusStrip(
            onMenu,
            paused, { paused = !paused; runner.paused = paused }, speed, { speed = (speed + 1) % SPEEDS.size; runner.speed = SPEEDS[speed] },
            settings.grid || settings.heights || settings.snow || settings.condition || settings.reserved || settings.priority || settings.risk, onOverlays,
            if (editor) stringResource(Res.string.editor) else weekdayDate(day, world.startYear),
            money(money), money < 0,
            { view.askTurn(-1) }, { view.askTurn(1) }, onMap, onFinances,
            weather, { selected = if (selected == Selection.Weather) null else Selection.Weather },
            compact = layout.compact || layout.narrow,
            twoLines = twoLines,
            cameras = cameras,
            timeControls = runner.remote == null && !editor,
            showMoney = me >= 0 && !editor,
            onChat = onChat,
            chatUnread = chatUnread,
            modifier = if (cameras.isNotEmpty()) {
                // Up into the band the camera takes, across the screen, the camera sitting on it with the buttons clear of it.
                Modifier
                    .align(Alignment.TopCenter)
                    .windowInsetsPadding(safe.only(WindowInsetsSides.Horizontal))
                    .padding(start = gap, end = gap, top = CAMERA_GAP.dp + cameraDrop)
                    .fillMaxWidth()
            } else {
                Modifier
                    .align(Alignment.TopCenter)
                    .windowInsetsPadding(safe.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
                    .padding(gap)
                    .then(if (twoLines) Modifier.fillMaxWidth() else Modifier)
            }.onSizeChanged { stripHeight = it.height },
        )

        // Under the strip, the latest news for a few seconds after it comes; a tap goes to where it happened.
        val latest = worldView.value?.news?.lastOrNull { newsForMe(it, me) }
        var shown by remember(world) { mutableStateOf<News?>(null) }
        var seen by remember(world) { mutableStateOf<News?>(null) }
        LaunchedEffect(latest) {
            // The news there when the game opens is old, so only what comes after shows.
            if (seen == null) {
                seen = latest ?: return@LaunchedEffect
                return@LaunchedEffect
            }
            if (latest == null || latest === seen) return@LaunchedEffect
            seen = latest
            shown = latest
            delay(NEWS_MILLIS)
            shown = null
        }
        AnimatedVisibility(shown != null, enter = fadeIn(), exit = fadeOut(), modifier = Modifier.align(Alignment.TopCenter)) {
            val n = shown ?: seen ?: return@AnimatedVisibility
            val ind = if (n.kind >= News.PROSPECTING_FAILED && n.kind != News.INDUSTRY_CLOSING) null else world.industries.getOrNull(n.about)
            val text = newsText(world, n)
            Box(
                Modifier
                    .padding(top = with(density) { stripHeight.toDp() } + gap)
                    .windowInsetsPadding(safe.only(WindowInsetsSides.Horizontal))
                    .padding(horizontal = gap),
            ) {
                val about = newsCompany(world, n)
                MessageChip(text, about?.let { co -> { CompanyInsignia(co, 28.dp) } }) {
                    if (ind != null) {
                        view.focusX = ind.x + 1f
                        view.focusY = ind.y + 1f
                    }
                    if (n.kind == News.SNOWBOUND || n.kind == News.TRAIN_OLD || n.kind == News.TRAIN_STUCK) selected = Selection.Train(n.about)
                    if (n.kind == News.SLID) selected = Selection.RoadVehicle(n.about)
                    if (n.kind == News.DIVERTED) selected = Selection.Aircraft(n.about)
                    if (n.kind == News.RENEW_FAILED || n.kind == News.UPGRADE_FAILED || n.kind == News.RAN_FLAT) {
                        val id = n.about and ((1 shl Autorenew.KIND_SHIFT) - 1)
                        selected = when (n.about shr Autorenew.KIND_SHIFT) {
                            Autorenew.TRAIN -> Selection.Train(id)
                            Autorenew.ROAD -> Selection.RoadVehicle(id)
                            Autorenew.SHIP -> Selection.Ship(id)
                            else -> Selection.Aircraft(id)
                        }
                    }
                    if (n.kind == News.SUBSIDY_OFFERED || n.kind == News.SUBSIDY_AWARDED) subsidyStart(world, n.about).let { (x, y) -> view.focusX = x; view.focusY = y }
                    if (n.kind in News.CONTRACT_OFFERED..News.CONTRACT_DONE) contractMapPlace(world, n.about)?.let { (x, y) -> view.focusX = x; view.focusY = y }
                    if (n.kind == News.GOAL_MET || n.kind == News.GOAL_FAILED) goalPlace(world, n.about)?.let { (x, y) -> view.focusX = x; view.focusY = y }
                    if (n.kind == News.WASHOUT || n.kind == News.FIRE || n.kind == News.AVALANCHE || n.kind == News.BIG_FIRE || n.kind == News.FLOOD) {
                        view.focusX = n.about % world.width + 0.5f
                        view.focusY = n.about / world.width + 0.5f
                    }
                    if (News.isWarning(n.kind)) warnPlace(world, n.about)?.let { (x, y) -> view.focusX = x; view.focusY = y }
                    if (n.kind == News.CRASH) world.crashFor(n.about)?.let { k ->
                        view.focusX = k.tile % world.width + 0.5f
                        view.focusY = k.tile / world.width + 0.5f
                    }
                }
            }
        }

        // The prompt stays above the map so picking can be cancelled with the card open.
        if (pick != null || copyPick.value != null) Box(
            Modifier
                .align(Alignment.TopCenter)
                .padding(top = with(density) { stripHeight.toDp() } + gap)
                .windowInsetsPadding(safe.only(WindowInsetsSides.Horizontal))
                .padding(horizontal = gap),
        ) {
            MessageChip(
                pick?.prompt ?: stringResource(Res.string.tap_to_copy),
                { GlyphIcon(Glyph.Remove, c.text, Modifier.padding(4.dp).size(18.dp)) },
            ) { if (pick != null) pick.onCancel() else copyPick.value = null }
        }

        fun endGesture(inspecting: Boolean) {
            copyPick.value = null
            plan = null
            stationPlan = null
            stationHeld = null
            levelPlan = null
            treePlan = null
            folded = false
            addingStops = null
            addingRoadStops = null
            addingCraftStops = null
            if (!inspecting) selected = null
        }

        // Tabs and choices sit above the line, so folding the tray hides them. Remove's line is the whole tray.
        fun trayFolds(g: ToolGroup): Boolean {
            if (Tool.of(g, editor).size > 1) return true
            return tool == Tool.Airport && Airports.entries(Calendar.year(world.startYear, day), world.settings.future).isNotEmpty()
        }

        // The lit button again puts the tools away. While the tray is only its line, the same press opens it back up.
        fun pickGroup(g: ToolGroup) {
            if (g != ToolGroup.Inspect && tool != Tool.Remove && tool.group == g) {
                if (folded && trayFolds(g)) {
                    folded = false
                    return
                }
                lastTool[g] = tool
                tool = Tool.Inspect
                endGesture(true)
                return
            }
            if (tool != Tool.Remove && tool.group != g) lastTool[tool.group] = tool
            tool = lastTool[g]?.takeIf { it != Tool.Remove && it.ready(editor) } ?: Tool.of(g, editor).first { it.ready(editor) }
            endGesture(g == ToolGroup.Inspect)
        }

        fun pickRemove() {
            if (tool == Tool.Remove) {
                tool = Tool.Inspect
                endGesture(true)
                return
            }
            if (tool != Tool.Inspect) lastTool[tool.group] = tool
            tool = Tool.Remove
            endGesture(false)
        }

        // A tab in the tool's tray.
        fun pickTab(t: Tool) {
            tool = t
            if ((t == Tool.Tunnel || t == Tool.Wires) && kindPicked == TrackKind.TUBE) kindPicked = TrackKind.RAIL
            refusal = Refusal.NONE; plan = null; stationPlan = null; stationHeld = null; signalPlan = null; priorityPlan = null; levelPlan = null; treePlan = null; removing = false
        }

        // Moves the gamepad's cursor, and the map under it past the edges.
        fun moveCursor(c: androidx.compose.ui.geometry.Offset, dx: Float, dy: Float) {
            val r = cursorMove(c.x, c.y, dx, dy, mapSize.width, mapSize.height, CURSOR_MARGIN * minOf(mapSize.width, mapSize.height))
            if (r[2] != 0f || r[3] != 0f) view.pan(r[2], r[3])
            Gamepad.cursor.value = androidx.compose.ui.geometry.Offset(r[0], r[1])
            Gamepad.map?.moved()
        }
        // The cursor stays on the map when it changes size, as on turning the screen.
        LaunchedEffect(mapSize) {
            val c = Gamepad.cursor.value
            if (!c.isSpecified || mapSize.width <= 0f) return@LaunchedEffect
            val to = clampCursor(c, mapSize.width, mapSize.height, CURSOR_MARGIN * minOf(mapSize.width, mapSize.height))
            if (to != c) {
                Gamepad.cursor.value = to
                Gamepad.map?.moved()
            }
        }
        val toolFocus = remember { androidx.compose.ui.focus.FocusRequester() }

        // Puts down what's in hand or closes the card, in that order; false with nothing to close.
        fun cancel(): Boolean {
            when {
                pick != null -> pick.onCancel()
                copyPick.value != null -> copyPick.value = null
                addingStops != null || addingRoadStops != null || addingCraftStops != null -> {
                    addingStops = null
                    addingRoadStops = null
                    addingCraftStops = null
                }
                selected != null -> selected = null
                tool != Tool.Inspect -> {
                    if (tool != Tool.Remove) lastTool[tool.group] = tool
                    tool = Tool.Inspect
                    endGesture(true)
                }
                else -> return false
            }
            return true
        }
        SideEffect { cancelling[0] = { cancel() } }

        // Keys, as the buttons they stand for. Esc lets go of a pick, a card or the tool, in that order, then opens the menu.
        fun onKey(action: KeyAction): Boolean {
            val g = action.group
            if (g != null) {
                if (me < 0) return false
                val next = keyTool(tool, g, editor, lastTool[g]) ?: return false
                if (next == tool) return true
                if (tool != Tool.Remove && next.group == tool.group) {
                    pickTab(next)
                    folded = false
                    return true
                }
                if (tool != Tool.Remove && tool.group != g) lastTool[tool.group] = tool
                tool = next
                endGesture(g == ToolGroup.Inspect)
                return true
            }
            if (action.speed >= 0) {
                if (runner.remote != null || editor) return false
                speed = action.speed
                runner.speed = SPEEDS[speed]
                return true
            }
            val w = mapSize.width
            val h = mapSize.height
            when (action) {
                KeyAction.Pause -> {
                    if (runner.remote != null || editor) return false
                    paused = !paused
                    runner.paused = paused
                }
                KeyAction.Close -> if (!cancel()) onMenu()
                KeyAction.ZoomIn, KeyAction.ZoomOut -> if (w > 0f) {
                    // Round the gamepad's cursor while it's out, else the middle.
                    val c = Gamepad.cursor.value
                    val at = if (Gamepad.shown.value && c.isSpecified) c else androidx.compose.ui.geometry.Offset(w / 2, h / 2)
                    view.zoomAt(if (action == KeyAction.ZoomIn) KEY_ZOOM else 1f / KEY_ZOOM, at.x, at.y, w, h)
                    Gamepad.map?.moved()
                }
                KeyAction.CursorUp, KeyAction.CursorDown, KeyAction.CursorLeft, KeyAction.CursorRight -> if (w > 0f) {
                    val c = Gamepad.cursor.value.takeIf { it.isSpecified } ?: androidx.compose.ui.geometry.Offset(w / 2, h / 2)
                    val dx = if (action == KeyAction.CursorLeft) -1 else if (action == KeyAction.CursorRight) 1 else 0
                    val dy = if (action == KeyAction.CursorUp) -1 else if (action == KeyAction.CursorDown) 1 else 0
                    val to = view.cursorStep(world, c, dx, dy, w, h)
                    moveCursor(c, to.x - c.x, to.y - c.y)
                }
                KeyAction.Tools -> if (me >= 0) runCatching { toolFocus.requestFocus() }.getOrElse { return false } else return false
                KeyAction.TurnLeft -> view.askTurn(-1)
                KeyAction.TurnRight -> view.askTurn(1)
                KeyAction.Map -> onMap()
                KeyAction.Finances -> onFinances()
                KeyAction.Overlays -> onOverlays()
                KeyAction.Vehicles, KeyAction.Industries, KeyAction.Companies, KeyAction.Save -> return onWindowKey(action)
                KeyAction.Remove -> if (me >= 0) pickRemove() else return false
                else -> return false
            }
            return true
        }
        val keyHandler = rememberUpdatedState<(KeyAction) -> Boolean>(::onKey)
        DisposableEffect(Unit) {
            val handler: (KeyAction) -> Boolean = { keyHandler.value(it) }
            KeyInput.game = handler
            onDispose {
                if (KeyInput.game === handler) KeyInput.game = null
                KeyInput.release()
            }
        }
        // The arrow keys move the map while they're held, by a share of the screen a second, and the gamepad's left stick
        // the cursor, by how far it's pushed. The cursor pushes the map along at the edges.
        LaunchedEffect(view) {
            var last = 0L
            var padHover = false
            while (true) withFrameNanos { t ->
                val dt = if (last == 0L) 0f else ((t - last) / 1e9f).coerceAtMost(0.1f)
                last = t
                val held = KeyInput.held
                if (held.isNotEmpty() && !KeyInput.windowOpen) {
                    val step = KEY_PAN * minOf(mapSize.width, mapSize.height) * dt
                    var dx = 0f
                    var dy = 0f
                    if (KeyAction.PanUp in held) dy += step
                    if (KeyAction.PanDown in held) dy -= step
                    if (KeyAction.PanLeft in held) dx += step
                    if (KeyAction.PanRight in held) dx -= step
                    if (dx != 0f || dy != 0f) view.pan(dx, dy)
                }
                val at = pointer[0]
                if (edgeScroll.value && at.isSpecified && !KeyInput.windowOpen) {
                    val step = KEY_PAN * minOf(mapSize.width, mapSize.height) * dt
                    val dx = if (at.x < edgeZone) step else if (at.x > mapSize.width - edgeZone) -step else 0f
                    val dy = if (at.y < edgeZone) step else if (at.y > mapSize.height - edgeZone) -step else 0f
                    if (dx != 0f || dy != 0f) view.pan(dx, dy)
                }
                if (Gamepad.shown.value && KeyInput.cursorMode && mapSize.width > 0f) {
                    val c = Gamepad.cursor.value
                    if (!c.isSpecified) Gamepad.cursor.value = androidx.compose.ui.geometry.Offset(mapSize.width / 2, mapSize.height / 2)
                    else {
                        val d = stickMove(Gamepad.leftX, Gamepad.leftY, CURSOR_SPEED * minOf(mapSize.width, mapSize.height), dt)
                        if (d != androidx.compose.ui.geometry.Offset.Zero) moveCursor(c, d.x, d.y)
                    }
                    hover.value = Gamepad.cursor.value
                    padHover = true
                } else if (padHover) {
                    // The tip goes with the cursor.
                    hover.value = null
                    padHover = false
                }
            }
        }

        // Someone watching only looks, so the building tools are left out.
        if (layout.sideTools && me >= 0) {
            ToolBar(
                tool.group, ::pickGroup, vertical = true, compact = compactTools, remove = tool == Tool.Remove, onRemove = ::pickRemove, editor = editor,
                modifier = Modifier
                    .focusRequester(toolFocus)
                    .align(Alignment.CenterEnd)
                    .windowInsetsPadding(safe.only(WindowInsetsSides.End))
                    .padding(gap),
            )
        }

        // On the left edge, mid-height, where no strip, tool bar or card sits.
        // It starts in a game where we've nothing on the map yet, and goes on in that game, loaded again or resynced,
        // with what it had ticked. Only the last game it started in is kept.
        var wantChecklist by remember(runner, world, me) { mutableStateOf(false) }
        LaunchedEffect(runner, world, me, settings.checklist) {
            if (me < 0 || !settings.checklist) return@LaunchedEffect
            // Not in the editor, a scenario or the campaign.
            val (key, fresh) = mapRead(runner) { w ->
                if (w.editor || w.scenario != null) null else checklistKey(w, me) to startingOut(w, me)
            } ?: return@LaunchedEffect
            if (fresh) {
                settings.checklistGame = key
                settings.checklistTicks = 0
                settings.save()
            }
            wantChecklist = key == settings.checklistGame
        }
        if (wantChecklist && settings.checklist) {
            FirstRouteChecklist(
                runner, worldView.value, me, folded = layout.compact, saved = settings.checklistTicks,
                onTicks = { settings.checklistTicks = it; settings.save() },
                onHide = { settings.checklist = false; settings.checklistGame = ""; settings.save() },
                modifier = Modifier.align(Alignment.CenterStart).windowInsetsPadding(safe.only(WindowInsetsSides.Start)).padding(gap),
            )
        }

        // On wide maps the selection docks beside the tool rail. The construction controls stay centred.
        val dockSelection = layout.shape == ScreenShape.Wide && maxWidth >= 840.dp
        val dockWidth = (maxWidth * 0.38f).coerceAtMost(400.dp)
        Column(
            Modifier
                .align(Alignment.BottomCenter)
                .windowInsetsPadding(safe.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal))
                .padding(gap)
                // Kept below the status strip, so a tall card is cut to fit rather than running under it.
                .padding(top = with(density) { stripHeight.toDp() })
                .then(if (layout.sideTools) Modifier.padding(end = 80.dp) else Modifier)
                .then(if (dockSelection) Modifier.fillMaxWidth() else Modifier),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(gap),
        ) {
            val trayWidth = Modifier.widthIn(max = TRAY_WIDTH.dp).fillMaxWidth()
            // Measured after the tools below it, a card gets the height they leave.
            val cardSize = if (dockSelection) {
                Modifier.align(Alignment.End).widthIn(max = dockWidth).fillMaxWidth().weight(1f, fill = false)
            } else trayWidth.weight(1f, fill = false)
            val wv = worldView.value
            CompositionLocalProvider(LocalSheets provides sheets, LocalBuyListHeight provides listHeight, LocalPrices provides wv?.prices, LocalEnergy provides (wv?.energy == true), LocalNetwork provides networkView.value) {
            when (val sel = selected) {
                is Selection.Tile -> InspectCard(world, sel.x, sel.y, onTown, { selected = null }, cardSize)
                Selection.Weather -> wv?.weather?.let { w ->
                    WeatherCard(world, w, view.focusX.toInt().coerceIn(0, world.width - 1), view.focusY.toInt().coerceIn(0, world.height - 1), wv.forecast, wv.droneOutlook, { selected = null }, cardSize)
                }
                is Selection.Train -> {
                    val t = wv?.trains?.firstOrNull { it.id == sel.id }
                    if (t == null || wv == null) { selected = null; addingStops = null }
                    else {
                        if (t.wrecked && addingStops == t.id) addingStops = null
                        TrainCard(wv, world.roster, t, Calendar.year(world.startYear, day), money, { world.price(it) }, addingStops == t.id, { copyPick.value = null; addingStops = if (addingStops == t.id) null else t.id }, runner::request, { x, y -> view.focusX = x; view.focusY = y; selected = null; addingStops = null }, { selected = null; addingStops = null }, cardSize)
                    }
                }
                is Selection.Depot -> if (wv != null) DepotCard(
                    wv, world.roster, sel.id, Calendar.year(world.startYear, day), money, { world.price(it) }, runner::request,
                    { selected = Selection.Train(it) }, copyPick.value?.kind == ShowVehicle.TRAIN, { pickCopy(ShowVehicle.TRAIN, sel.id, it) }, { copyPick.value = null; selected = null }, cardSize,
                )
                is Selection.RoadVehicle -> {
                    val v = wv?.roadVehicles?.firstOrNull { it.id == sel.id }
                    if (v == null || wv == null) { selected = null; addingRoadStops = null }
                    else {
                        if (v.wrecked && addingRoadStops == v.id) addingRoadStops = null
                        RoadVehicleCard(wv, world.roster, v, Calendar.year(world.startYear, day), money, { world.price(it) }, addingRoadStops == v.id, { copyPick.value = null; addingRoadStops = if (addingRoadStops == v.id) null else v.id }, runner::request, { x, y -> view.focusX = x; view.focusY = y; selected = null; addingRoadStops = null }, { selected = null; addingRoadStops = null }, cardSize)
                    }
                }
                is Selection.Garage -> if (wv != null) GarageCard(
                    wv, world.roster, sel.id, Calendar.year(world.startYear, day), money, { world.price(it) }, runner::request,
                    { selected = Selection.RoadVehicle(it) }, copyPick.value?.kind == ShowVehicle.ROAD, { pickCopy(ShowVehicle.ROAD, sel.id, it) }, { copyPick.value = null; selected = null }, cardSize,
                )
                is Selection.Shipyard -> if (wv != null) ShipyardCard(
                    wv, world.roster, sel.id, Calendar.year(world.startYear, day), money, { world.price(it) }, runner::request,
                    { selected = Selection.Ship(it) }, copyPick.value?.kind == ShowVehicle.SHIP, { pickCopy(ShowVehicle.SHIP, sel.id, it) }, { copyPick.value = null; selected = null }, cardSize,
                )
                is Selection.Airport -> {
                    val a = wv?.airports?.firstOrNull { it.id == sel.id }
                    if (a == null || wv == null) selected = null
                    else AirportCard(wv, world.roster, a, Calendar.year(world.startYear, day), money, { world.price(it) }, runner::request, { selected = Selection.Aircraft(it) }, copyPick.value?.kind == ShowVehicle.AIRCRAFT, { pickCopy(ShowVehicle.AIRCRAFT, a.depot, it) }, { copyPick.value = null; selected = null }, cardSize)
                }
                is Selection.Ship -> {
                    val v = wv?.ships?.firstOrNull { it.id == sel.id }
                    if (v == null || wv == null) { selected = null; addingCraftStops = null }
                    else {
                        ShipCard(wv, world.roster, v, Calendar.year(world.startYear, day), money, { world.price(it) }, addingCraftStops == (false to v.id), { copyPick.value = null; addingCraftStops = if (addingCraftStops == (false to v.id)) null else false to v.id }, runner::request, { x, y -> view.focusX = x; view.focusY = y; selected = null; addingCraftStops = null }, { selected = null; addingCraftStops = null }, cardSize)
                    }
                }
                is Selection.Aircraft -> {
                    val v = wv?.aircraft?.firstOrNull { it.id == sel.id }
                    if (v == null || wv == null) { selected = null; addingCraftStops = null }
                    else {
                        if (v.wrecked && addingCraftStops == (true to v.id)) addingCraftStops = null
                        AircraftCard(wv, world.roster, v, Calendar.year(world.startYear, day), money, { world.price(it) }, addingCraftStops == (true to v.id), { copyPick.value = null; addingCraftStops = if (addingCraftStops == (true to v.id)) null else true to v.id }, runner::request, { x, y -> view.focusX = x; view.focusY = y; selected = null; addingCraftStops = null }, { selected = null; addingCraftStops = null }, cardSize)
                    }
                }
                is Selection.Station -> {
                    val s = wv?.stations?.firstOrNull { it.id == sel.id }
                    if (s == null || wv == null) selected = null
                    else StationCard(wv, world.roster, s, s.handling, s.flows, money, runner::request, { kind, id ->
                        selected = when (kind) {
                            VehicleKind.ROAD -> Selection.RoadVehicle(id)
                            VehicleKind.SHIP -> Selection.Ship(id)
                            VehicleKind.AIRCRAFT -> Selection.Aircraft(id)
                            else -> Selection.Train(id)
                        }
                    }, { selected = null }, cardSize)
                }
                null -> {}
            }
            }
            if (tool.group != ToolGroup.Inspect && addingStops == null && addingRoadStops == null && addingCraftStops == null) {
                val refusedHere = refusal != Refusal.NONE && (tool == Tool.Bridge || tool == Tool.Airport)
                // Costs are quoted for the tile at the middle of the screen, with a mark when its cold or the season raises them.
                val here = world.index(view.focusX.toInt().coerceIn(0, world.width - 1), view.focusY.toInt().coerceIn(0, world.height - 1))
                val mark = world.costMark(here)
                val footings = tool == Tool.Track || tool == Tool.Station || tool == Tool.Depot || tool == Tool.Garage || tool == Tool.RoadStop || tool == Tool.Road || tool == Tool.Airport
                val markText = listOfNotNull(
                    stringResource(Res.string.cost_frost).takeIf { mark and CostMark.FROST != 0 && footings },
                    stringResource(Res.string.cost_winter).takeIf { mark and CostMark.WINTER != 0 },
                ).joinToString(" ").ifEmpty { null }
                val detail = if (editor) (if (refused) stringResource(Res.string.cant_edit_here) else null) else if (refusedHere) stringResource(refusalText(refusal)) else when (tool) {
                    Tool.Track -> if (removing) stringResource(Res.string.cost_lift, money(world.build(if (tube) Hyperloop.TRACK_REMOVE else if (guideway) Maglev.TRACK_REMOVE else Prices.TRACK_REMOVE, Mix.LABOUR, here))) else stringResource(Res.string.cost_track, money(if (tube) world.build(Hyperloop.TRACK, Mix.TUBE, here) else if (guideway) world.build(Maglev.TRACK, Mix.GUIDEWAY, here) else world.build(Prices.TRACK, Mix.TRACK, here)), money(world.build(Prices.FOUNDATION, Mix.FOUNDATION, here, true)))
                    Tool.Signals -> stringResource(Res.string.cost_signal, money(world.build(Prices.SIGNAL, Mix.STEELWORK)))
                    Tool.Waypoint -> stringResource(Res.string.cost_waypoint, money(world.build(Prices.SIGNAL, Mix.STEELWORK)))
                    Tool.PriorityTrack, Tool.PriorityRoad -> worldView.value?.company?.let { stringResource(Res.string.priority_count, it.priorityTiles, money(it.priorityMonth)) }
                    Tool.Bridge -> if (tube && boring) stringResource(Res.string.cost_tile, money(world.build(Hyperloop.BORE, Mix.SPANS[Spans.TUNNEL], here))) else if (tube) stringResource(Res.string.cost_tile, money(world.build(Spans.COST[Spans.CONCRETE], Mix.SPANS[Spans.CONCRETE], here) * Hyperloop.SPAN_TIMES)) else if (guideway) stringResource(Res.string.cost_tile, money(world.build(Spans.COST[Spans.CONCRETE], Mix.SPANS[Spans.CONCRETE], here) * Maglev.SPAN_TIMES)) else stringResource(Res.string.cost_tile, money(world.build(Spans.COST[bridgeStyle], Mix.SPANS[bridgeStyle], here)))
                    Tool.Wires, Tool.TramRails -> if (!onRail && tool == Tool.Wires) null else stringResource(Res.string.cost_tile, money(world.build(Prices.WIRE, Mix.WIRE, here)))
                    Tool.Road -> stringResource(Res.string.cost_tile, money(world.build(Surface.COST[roadSurface], Mix.SURFACES[roadSurface], here)))
                    Tool.RoadStop -> money(world.build(Prices.ROAD_STOP, Mix.ROAD_STOP, here))
                    Tool.Garage -> money(world.build(Prices.DEPOT, Mix.DEPOT, here))
                    Tool.SaltDepot -> money(world.price(world.saltDepotCost()))
                    Tool.Canal -> if (removing) stringResource(Res.string.cost_tile, money(world.build(Prices.CLEAR, Mix.LABOUR, here))) else stringResource(Res.string.cost_tile, money(world.build(CANAL_COST, Mix.CANAL, here)))
                    Tool.Lock -> money(world.build(LOCK_DOLLARS, Mix.LOCK, here))
                    Tool.Dock -> money(world.build(DOCK_COST, Mix.DOCK, here))
                    Tool.Shipyard -> money(world.build(SHIPYARD_COST, Mix.SHIPYARD, here))
                    Tool.Buoy -> money(world.build(BUOY_COST, Mix.BUOY))
                    Tool.Airport -> money(world.build(Airports.COST[airportKind], Mix.AIRPORT, here))
                    Tool.SnowShed -> stringResource(Res.string.cost_tile, money(world.woodBuild(SHED_COST, Mix.SHED, here)))
                    Tool.SnowFence -> stringResource(Res.string.cost_tile, money(world.woodBuild(FENCE_COST, Mix.FENCE, here)))
                    Tool.Tunnel -> if (tube) null else stringResource(Res.string.cost_tile, money(world.build(Spans.COST[Spans.TUNNEL], Mix.SPANS[Spans.TUNNEL]) * if (guideway) Maglev.SPAN_TIMES else 1))
                    Tool.Station -> stringResource(Res.string.cost_tile, money(world.build(if (tube) Hyperloop.PLATFORM else if (guideway) Maglev.PLATFORM else Prices.PLATFORM, Mix.PLATFORM, here)))
                    Tool.Depot -> money(world.build(if (tube) Hyperloop.DEPOT else if (guideway) Maglev.DEPOT else Prices.DEPOT, Mix.DEPOT, here))
                    Tool.Raise, Tool.Lower, Tool.Level -> stringResource(Res.string.cost_corner, money(world.build(Prices.TERRAFORM, Mix.LABOUR, here)))
                    Tool.Remove -> world.removeQuote(here).let { (t, pl) -> stringResource(Res.string.cost_back, money(t), money(pl)) }
                    Tool.Clear, Tool.Trees -> stringResource(Res.string.cost_clear, money(world.build(Prices.TREE, Mix.LABOUR)))
                    else -> null
                }
                val pieceNames = listOf(Res.string.piece_x, Res.string.piece_y, Res.string.piece_n, Res.string.piece_e, Res.string.piece_s, Res.string.piece_w).map { stringResource(it) }
                val year = Calendar.year(world.startYear, day)
                val surfaces = stringArrayResource(Res.array.surfaces)
                val airportKinds = stringArrayResource(Res.array.airport_kinds)
                val bridgeStyles = stringArrayResource(Res.array.bridge_styles)
                val signalKinds = stringArrayResource(Res.array.signal_kinds)
                // The choice picked, named before the cost since the buttons only have glyphs.
                val picked = when (tool) {
                    Tool.Road -> surfaces.getOrNull(roadSurface)
                    Tool.Airport -> airportKinds.getOrNull(airportKind)
                    Tool.Bridge -> if (tube && boring) stringResource(Res.string.bore) else bridgeStyles.getOrNull(if (tube || guideway) Spans.CONCRETE else bridgeStyle)
                    Tool.Signals -> if (removing) null else signalKinds.getOrNull(signalKind)
                    else -> null
                }
                val trayDetail = listOfNotNull(picked.takeUnless { refusedHere }, detail, markText.takeIf { detail != null && !editor && !refusedHere }).joinToString(stringResource(Res.string.list_join)).ifEmpty { null }
                val trackOptions = mutableListOf<@Composable RowScope.() -> Unit>()
                when (tool) {
                    Tool.PlaceIndustry -> trackOptions += { CompositionLocalProvider(LocalSheets provides sheets) { IndustryKinds(world, industryKind) { industryKind = it } } }
                    Tool.Track -> trackOptions += {
                        OptionButton(Glyph.TrackAuto, stringResource(Res.string.track_auto), trackPiece == 0) { trackPiece = 0 }
                        for ((k, piece) in VIEW_PIECES.withIndex()) OptionButton(PIECE_GLYPHS[k], pieceNames[k], trackPiece == piece) { trackPiece = piece }
                    }
                    Tool.PlaceTown, Tool.GrowTown -> trackOptions += {
                        val sizes = stringArrayResource(Res.array.town_sizes)
                        StepSliderRow(Glyph.Home, stringResource(Res.string.town_size_label), TownSize.HOUSES.indices.toList(), townSize, { sizes.getOrElse(it) { "" } }) { townSize = it }
                    }
                    Tool.Road -> trackOptions += {
                        for (s in Surface.entries(year)) OptionButton(SURFACE_GLYPHS[s], surfaces.getOrElse(s) { "" }, roadSurface == s) { roadSurface = s }
                    }
                    Tool.Airport -> if (Airports.entries(year, world.settings.future).isNotEmpty()) trackOptions += {
                        for (k in Airports.entries(year, world.settings.future)) OptionButton(AIRPORT_GLYPHS[k], airportKinds.getOrElse(k) { "" }, airportKind == k) { airportKind = k }
                    }
                    Tool.Bridge -> trackOptions += {
                        if (tube) {
                            OptionButton(BRIDGE_GLYPHS[Spans.CONCRETE], bridgeStyles.getOrElse(Spans.CONCRETE) { "" }, !boring) { boring = false }
                            OptionButton(Glyph.Tunnel, stringResource(Res.string.bore), boring) { boring = true }
                        } else for (s in 0 until 3) if (guideway) { if (s == Spans.CONCRETE) OptionButton(BRIDGE_GLYPHS[s], bridgeStyles.getOrElse(s) { "" }, true) {} } else if (year >= Spans.FROM[s] || s == bridgeStyle) OptionButton(BRIDGE_GLYPHS[s], bridgeStyles.getOrElse(s) { "" }, bridgeStyle == s) { bridgeStyle = s }
                    }
                    Tool.Station -> stationHeld?.let { (p, near) ->
                        trackOptions += {
                            Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                for ((id, name) in near) ActionButton(stringResource(Res.string.join_station, name)) { stationHeld = null; runner.request(p.copy(join = id)); built() }
                                ActionButton(stringResource(Res.string.new_station)) { stationHeld = null; runner.request(p.copy(join = Command.Station.NEW)); built() }
                            }
                        }
                    }
                    Tool.Signals -> if (!removing) {
                        val kinds: @Composable RowScope.() -> Unit = {
                            for (k in Signals.PLACED.indices) OptionButton(SIGNAL_GLYPHS[k], signalKinds.getOrElse(k) { "" }, signalKind == k) { signalKind = k }
                        }
                        val spacing: @Composable RowScope.(Modifier) -> Unit = { m ->
                            StepSliderRow(
                                Glyph.Spacing, stringResource(Res.string.signal_spacing_label), (SIGNAL_SPACING_MIN..SIGNAL_SPACING_MAX).toList(), signalSpacing,
                                { stringResource(Res.string.signal_spacing, it) }, m,
                            ) { signalSpacing = it }
                        }
                        // Landscape has room across but little down, so kind and spacing share a row there.
                        if (layout.sideTools) trackOptions += { kinds(); spacing(Modifier.weight(Signals.PLACED.size + 2f)) }
                        else { trackOptions += kinds; trackOptions += { spacing(Modifier) } }
                    }
                    else -> {}
                }
                ToolTray(tool, ::pickTab, trayDetail, folded, { folded = it }, layout.compact, trayWidth, options = trackOptions, editor = editor, warning = editor && refused || !editor && refusedHere) {
                    if (tool == Tool.PlaceIndustry) TrayToggle(Glyph.TurnRight, stringResource(Res.string.turn_industry), industryTurn != 0) { industryTurn = (industryTurn + 1) % 4 }
                    if (tool == Tool.Track || tool == Tool.Station || tool == Tool.Depot || tool == Tool.Bridge || tool == Tool.Tunnel || tool == Tool.Wires) {
                        if (world.maglevOpen()) TrayToggle(Glyph.Train, stringResource(Res.string.guideway), guideway) { kindPicked = if (guideway) TrackKind.RAIL else TrackKind.GUIDEWAY }
                        if (world.hyperloopOpen() && tool != Tool.Tunnel && tool != Tool.Wires) TrayToggle(Glyph.Tunnel, stringResource(Res.string.tube), tube) { kindPicked = if (tube) TrackKind.RAIL else TrackKind.TUBE }
                    }
                    if (tool == Tool.Track || tool == Tool.Wires || tool == Tool.Signals || tool == Tool.Road || tool == Tool.TramRails || tool == Tool.Canal) TrayToggle(Glyph.Lift, stringResource(Res.string.remove_track), removing) { removing = !removing }
                    if (tool == Tool.PriorityTrack || tool == Tool.PriorityRoad) TrayToggle(Glyph.Lift, stringResource(Res.string.priority_clear), removing) { removing = !removing }
                    if (tool == Tool.Airport && airportKind != Airports.SEAPLANE && airportKind != Airports.HELIPORT && airportKind != Airports.PAD) TrayToggle(Glyph.TurnRight, stringResource(Res.string.runway_other_way), !runwayAlongX) { runwayAlongX = !runwayAlongX }
                    if (tool == Tool.Station) {
                        // PieceX runs down-right, world X while the map is unturned, and the two swap on a quarter turn.
                        val glyph = if ((view.turn % 2 == 0) == stationAlongX) Glyph.PieceX else Glyph.PieceY
                        TrayToggle(glyph, stringResource(Res.string.platforms_other_way), false) { stationAlongX = !stationAlongX }
                        TrayToggle(Glyph.Station, stringResource(Res.string.pick_station_to_join), stationPicking) { stationPicking = !stationPicking; stationHeld = null }
                    }
                }
            }
            if (!layout.sideTools && me >= 0) ToolBar(
                tool.group, ::pickGroup, vertical = false, compact = compactTools, remove = tool == Tool.Remove, onRemove = ::pickRemove,
                modifier = trayWidth.focusRequester(toolFocus), editor = editor,
            )
        }
        // The map's sheets, for the vehicle pictures in the link window.
        if (overview) CompositionLocalProvider(LocalSheets provides sheets) { OverviewWindow(runner, view, mapSize, overviewOptions, world.roster, { mode, id ->
            val wv = networkView.value ?: worldView.value
            val at = when (mode) {
                ShowVehicle.TRAIN -> wv?.trains?.firstOrNull { it.id == id }?.let { it.x to it.y }
                ShowVehicle.ROAD -> wv?.roadVehicles?.firstOrNull { it.id == id }?.let { it.x to it.y }
                ShowVehicle.SHIP -> wv?.ships?.firstOrNull { it.id == id }?.let { it.x to it.y }
                else -> wv?.aircraft?.firstOrNull { it.id == id }?.let { it.x to it.y }
            }
            if (at != null) {
                overviewOptions.link.value = null
                showVehicle.value = ShowVehicle(mode, id, at.first, at.second)
                onCloseOverview()
            }
        }, onCloseOverview) }
        // The game thread builds the network part of the view only while something here shows it.
        val wantsNetwork = (overview && (overviewOptions.links.value || overviewOptions.link.value != null || overviewOptions.demand.value || overviewOptions.pair.value != null)) || townOpen || when (selected) {
            is Selection.Station, is Selection.Train, is Selection.RoadVehicle, is Selection.Ship, is Selection.Aircraft -> true
            else -> false
        }
        LaunchedEffect(runner, wantsNetwork) { runner.showNetwork = wantsNetwork }
        DisposableEffect(runner) { onDispose { runner.showNetwork = false } }
        // The forecast is worked out only while the weather card is open, the snow risk only while it's shown.
        val weatherOpen = selected == Selection.Weather
        LaunchedEffect(runner, weatherOpen) {
            if (!weatherOpen) { runner.forecastAt = -1; return@LaunchedEffect }
            while (true) {
                withFrameNanos {
                    runner.forecastAt = world.index(view.focusX.toInt().coerceIn(0, world.width - 1), view.focusY.toInt().coerceIn(0, world.height - 1))
                }
            }
        }
        LaunchedEffect(runner, settings.risk) { runner.showRisk = settings.risk && me >= 0 }
        DisposableEffect(runner) { onDispose { runner.forecastAt = -1; runner.showRisk = false } }
    }
}

/** What a tap in Inspect picked. */
private sealed interface Selection {
    data class Tile(val x: Int, val y: Int) : Selection
    data class Train(val id: Int) : Selection
    data class Depot(val id: Int) : Selection
    data class Station(val id: Int) : Selection
    data class RoadVehicle(val id: Int) : Selection
    data class Garage(val id: Int) : Selection
    data class Shipyard(val id: Int) : Selection
    data class Airport(val id: Int) : Selection
    data class Ship(val id: Int) : Selection
    data class Aircraft(val id: Int) : Selection
    data object Weather : Selection
}

/** What moves, from the game thread, ready to draw. */
private fun moving(runner: GameThread): Moving? = runner.view?.let { Moving(it, runner.lastView, runner.sinceTick()) }

/** Vehicles the listener can hear, from [snap]. One position per train, its car nearest [camX], [camY]. */
private fun heardMovers(world: World, snap: WorldView, camX: Float, camY: Float, out: MutableList<WorldSound.Mover>) {
    out.clear()
    val cars = snap.vehicles
    val roster = world.roster
    val trainX = HashMap<Int, Float>()
    val trainY = HashMap<Int, Float>()
    val trainD = HashMap<Int, Float>()
    for (i in 0 until cars.count) {
        val id = cars.train(i)
        if (id < 0 || cars.wrecked(i)) continue
        val x = cars.x(i)
        val y = cars.y(i)
        val d = (x - camX) * (x - camX) + (y - camY) * (y - camY)
        val had = trainD[id]
        if (had != null && d >= had) continue
        trainD[id] = d
        trainX[id] = x
        trainY[id] = y
    }
    val trains = snap.trains.associateBy { it.id }
    for ((id, x) in trainX) {
        val t = trains[id] ?: continue
        if (t.inDepot || t.wrecked) continue
        val engine = roster.getOrNull(t.engine) ?: continue
        val y = trainY[id] ?: continue
        out.add(WorldSound.Mover(WorldSound.TRAIN, t.id, x, y, speedFraction(t.kmh, soundTop(engine.traction, t)), engine.traction, waiting = t.waiting))
    }
    val roads = snap.roadVehicles.associateBy { it.id }
    val ships = snap.ships.associateBy { it.id }
    val aircraft = snap.aircraft.associateBy { it.id }
    for (i in 0 until cars.count) {
        if (cars.wrecked(i)) continue
        val x = cars.x(i)
        val y = cars.y(i)
        val road = cars.roadVehicle(i)
        if (road >= 0) {
            val v = roads[road] ?: continue
            if (v.inDepot || v.wrecked) continue
            val model = roster.getOrNull(v.model) ?: continue
            val kind = if (model.tram) WorldSound.TRAM else WorldSound.ROAD
            out.add(WorldSound.Mover(kind, v.id, x, y, speedFraction(v.kmh, model.speed), model.traction))
            continue
        }
        val ship = cars.ship(i)
        if (ship >= 0) {
            val v = ships[ship] ?: continue
            if (v.inDepot) continue
            val model = roster.getOrNull(v.model) ?: continue
            val sound = WorldSound.shipSound(model.traction, model.hovercraft, model.power, model.from)
            out.add(WorldSound.Mover(WorldSound.SHIP, v.id, x, y, speedFraction(v.kmh, model.speed), model.traction, waiting = v.waiting, sound = sound))
            continue
        }
        val air = cars.aircraft(i)
        if (air >= 0) {
            val v = aircraft[air] ?: continue
            if (v.inDepot || v.wrecked) continue
            val model = roster.getOrNull(v.model) ?: continue
            val jet = model.speed >= WorldSound.JET_KMH
            out.add(WorldSound.Mover(WorldSound.AIRCRAFT, v.id, x, y, speedFraction(v.kmh, model.speed), model.traction, jet, sound = WorldSound.airSound(model.runway)))
        }
    }
}

private fun speedFraction(kmh: Int, top: Int) = (kmh.toFloat() / top.coerceAtLeast(1)).coerceIn(0f, 1f)

/** A crash, slide, washout, fire or avalanche close enough to hear. Other news is handled without a place. */
private fun newsInView(world: World, sound: WorldSound, at: WorldSound.Listener, movers: List<WorldSound.Mover>, n: News): Boolean = when (n.kind) {
    News.CRASH -> world.crashFor(n.about)?.let { k -> sound.hears(at, k.tile % world.width + 0.5f, k.tile / world.width + 0.5f) } == true
    News.SLID -> movers.any { m -> (m.kind == WorldSound.ROAD || m.kind == WorldSound.TRAM) && m.id == n.about && sound.hears(at, m.x, m.y) }
    News.WASHOUT, News.FIRE, News.AVALANCHE -> n.about >= 0 && sound.hears(at, n.about % world.width + 0.5f, n.about / world.width + 0.5f)
    else -> false
}

/** A press here takes focus from a text field, so the keys work again. */
@Composable
private fun Modifier.letsGoOfText(): Modifier {
    val focus = androidx.compose.ui.platform.LocalFocusManager.current
    return pointerInput(Unit) {
        awaitPointerEventScope {
            while (true) {
                val e = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                if (e.type == androidx.compose.ui.input.pointer.PointerEventType.Press && KeyInput.typing > 0) focus.clearFocus()
            }
        }
    }
}

/** What's on tile ([x], [y]), as the inspect card's title has it, past an industry's. */
@Composable
private fun tileTitle(world: World, x: Int, y: Int): String = tileKind(world, x, y, languageCode()).let { if (it is StringResource) stringResource(it) else it as String }

/** What's on tile ([x], [y]): a house's name in [lang], or the string for the rest. */
private fun tileKind(world: World, x: Int, y: Int, lang: String): Any {
    val i = world.index(x, y)
    val road = world.road[i].toInt()
    val house = world.roster.houses.getOrNull(houseOf(world.house[i].toInt()))
    return when {
        house != null -> house.name(lang)
        world.canals.contains(i) -> Res.string.kind_canal
        world.locks.containsKey(i) -> Res.string.kind_lock
        road != 0 -> if (road and PAVED != 0) Res.string.paved_street else Res.string.dirt_road
        world.trackAt(x, y) != 0 -> Res.string.kind_track
        world.isWater(x, y) -> Res.string.kind_water
        else -> Res.string.kind_land
    }
}

/** The hover tip's line: an industry's name, or what's on the tile ([kind], as [tileKind] gives it) and its town. */
private class TipText(val industry: String?, val kind: Any?, val town: String?)

/**
 * What's under the mouse, a line by the pointer once it's rested there a moment: the industry, or what's on the tile
 * and the town it's in.
 */
@Composable
private fun HoverTip(world: World, view: View, hover: State<androidx.compose.ui.geometry.Offset?>, size: androidx.compose.ui.geometry.Size, modifier: Modifier) {
    val at = hover.value
    val lang = languageCode()
    var tip by remember { mutableStateOf<TipText?>(null) }
    LaunchedEffect(at) {
        tip = null
        if (at == null) return@LaunchedEffect
        delay(HOVER_MILLIS)
        // The world's lists change on the sim's thread as this reads them, so a read that trips over that shows no tip.
        tip = try {
            view.pick(world, at.x, at.y, size.width, size.height)?.let { p ->
                val i = world.index(p.tileX, p.tileY)
                val industry = world.industryAt(i)
                if (industry != null) TipText(industryName(world, industry, lang), null, null)
                else TipText(null, tileKind(world, p.tileX, p.tileY, lang), world.towns.getOrNull(world.townOf[i].toInt())?.name)
            }
        } catch (_: ConcurrentModificationException) {
            null
        } catch (_: IndexOutOfBoundsException) {
            null
        }
    }
    val t = tip ?: return
    val a = at ?: return
    val kind = t.kind?.let { if (it is StringResource) stringResource(it) else it as String }
    val text = t.industry ?: listOfNotNull(kind, t.town).joinToString(" · ")
    val c = LocalColors.current
    val gap = with(LocalDensity.current) { 16.dp.toPx() }
    // By the pointer, below and to the right, or the other side where it would go off the screen.
    androidx.compose.ui.layout.Layout(
        content = {
            ChromeBox { Text(text, color = c.text, style = KitType.Body, maxLines = 1, modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)) }
        },
        modifier = modifier,
    ) { measurables, constraints ->
        val tip = measurables[0].measure(constraints.copy(minWidth = 0, minHeight = 0))
        layout(constraints.maxWidth, constraints.maxHeight) {
            var x = a.x + gap
            if (x + tip.width > constraints.maxWidth) x = a.x - gap - tip.width
            var y = a.y + gap
            if (y + tip.height > constraints.maxHeight) y = a.y - gap - tip.height
            tip.place(x.toInt().coerceAtLeast(0), y.toInt().coerceAtLeast(0))
        }
    }
}

@Composable
private fun InspectCard(world: World, x: Int, y: Int, onTown: (Int) -> Unit, onClose: () -> Unit, modifier: Modifier) {
    val c = LocalColors.current
    val water = world.isWater(x, y)
    val t = world.trackAt(x, y)
    val i = world.index(x, y)
    val industry = world.industryAt(i)
    if (industry != null) {
        IndustryCard(world, industry, x, y, onClose, modifier)
        return
    }
    val grounds = stringArrayResource(Res.array.grounds)
    val levels = stringArrayResource(Res.array.approval_levels)
    val house = world.roster.houses.getOrNull(houseOf(world.house[i].toInt()))
    val road = world.road[i].toInt()
    val town = world.towns.getOrNull(world.townOf[i].toInt())
    val title = tileTitle(world, x, y)
    Card(title, onClose, modifier) {
        Head(stringResource(Res.string.head_tile), Glyph.Land)
        InfoRow(stringResource(Res.string.tile_label), stringResource(Res.string.tile_xy, x, y), Glyph.Grid)
        if (house != null) {
            InfoRow(stringResource(Res.string.built_label), world.houseYear[i].toInt().toString(), Glyph.Calendar)
            if (house.residents > 0) InfoRow(stringResource(Res.string.residents_label), Numbers.grouped(house.residents.toLong()), Glyph.People)
            if (house.jobs > 0) InfoRow(stringResource(Res.string.jobs_label), Numbers.grouped(house.jobs.toLong()), Glyph.Package)
        } else if (!water) {
            val h = minOf(world.heightAt(x, y), world.heightAt(x + 1, y), world.heightAt(x + 1, y + 1), world.heightAt(x, y + 1))
            InfoRow(stringResource(Res.string.height_label), h.toString(), Glyph.Heights)
            if (road == 0) InfoRow(stringResource(Res.string.ground_label), grounds.getOrElse(world.ground[i].toInt()) { "" }, Glyph.Tree)
        }
        // Snow, ice and mud, as the weather card has them.
        val snow = world.weather.snow[i].toInt() and 255
        val ice = world.weather.ice[i].toInt() and 255
        val mud = if (water) 0 else world.mud(i)
        if ((water && ice >= 5) || snow > 0 || mud > 0) {
            Head(stringResource(Res.string.weather_ground), Glyph.Snow)
            if (water && ice >= 5) InfoRow(stringResource(Res.string.ice), stringResource(Res.string.centimetres, ice), Glyph.Water)
            if (snow > 0) InfoRow(stringResource(Res.string.snow_depth), stringResource(Res.string.centimetres, snow), Glyph.Snow)
            if (mud > 0) FillBarRow(stringResource(Res.string.mud_label), mud / 255f, glyph = Glyph.Land, colour = c.warn)
        }
        if (t != 0) {
            Head(stringResource(Res.string.kind_track), Glyph.Rail)
            val pieces = listOf(
                Track.X to Res.string.piece_x, Track.Y to Res.string.piece_y, Track.N to Res.string.piece_n,
                Track.E to Res.string.piece_e, Track.S to Res.string.piece_s, Track.W to Res.string.piece_w,
            )
            val pieceNames = pieces.filter { t and it.first != 0 }.map { stringResource(it.second) }
            InfoRow(stringResource(Res.string.pieces_label), pieceNames.joinToString(stringResource(Res.string.list_join)), Glyph.TrackAuto)
            FillBarRow(stringResource(Res.string.condition_label), (world.condition[i].toInt() and 255) / 255f, glyph = Glyph.Renew)
            val limit = world.trackLimit(i)
            if (limit > 0) InfoRow(stringResource(Res.string.slow_order_label), stringResource(Res.string.kmh, limit), Glyph.Speed, c.warn)
            world.closed[i]?.let { v ->
                val days = v and 0xffff
                InfoRow(
                    stringResource(if (v shr 16 == Closure.FIRE) Res.string.closed_fire_label else Res.string.closed_washout_label),
                    pluralStringResource(Res.plurals.open_in_days, days, days), Glyph.Alert, c.bad,
                )
            }
            if (world.owner[i].toInt() == LocalCompany.current) InfoRow(stringResource(Res.string.owner_label), stringResource(Res.string.your_company), Glyph.Flag)
        }
        if (town != null) {
            Head(town.name, Glyph.Home)
            InfoRow(stringResource(Res.string.population_label), Numbers.grouped(town.population.toLong()), Glyph.People)
            InfoRow(stringResource(Res.string.picked_up_label), Numbers.grouped(town.servedLastMonth.toLong()), Glyph.Station)
            InfoRow(stringResource(Res.string.standing_label), levels.getOrElse(approvalLevel(town.approval[0])) { "" }, Glyph.Flag)
            ButtonTiles(listOf(TileButton(Glyph.Home, stringResource(Res.string.town_hall)) { onTown(town.id) }))
        }
    }
}

/** An industry: what it made last month and how much of it was carried, and what it takes. */
@Composable
private fun IndustryCard(world: World, ind: Industry, x: Int, y: Int, onClose: () -> Unit, modifier: Modifier) {
    val lang = languageCode()
    val kind = world.roster.industries[ind.kind]
    Card(industryName(world, ind, lang), onClose, modifier) {
        PictureRow(
            kind.name(lang), picture = { IndustryPicture(kind, it) },
            line = world.towns.getOrNull(ind.town)?.name, lineEnd = stringResource(Res.string.tile_xy, x, y),
        )
        if (ind.closing > 0) InfoRow(stringResource(Res.string.closing_label), pluralStringResource(Res.plurals.closing_in, ind.closing, ind.closing), Glyph.Alert, valueColour = LocalColors.current.bad)
        Head(stringResource(Res.string.head_made), Glyph.Up)
        for (cg in 0 until Cargo.MAX) {
            if (kind.outputs and (1 shl cg) == 0) continue
            val made = ind.madeLastMonth[cg]
            CargoRow(cg, Numbers.grouped(made.toLong()), share = if (made == 0) 0f else ind.movedLastMonth[cg].toFloat() / made, percent = if (made == 0) "-" else null)
        }
        if (kind.secondary) {
            Head(stringResource(Res.string.head_takes), Glyph.Down)
            for (cg in 0 until Cargo.MAX) if (kind.takes(cg)) CargoRow(cg, "")
            InfoRow(stringResource(Res.string.brought_label), Numbers.grouped(ind.broughtLastMonth.toLong()), Glyph.Package)
        }
        val stock = world.stockView(ind)
        if (stock != null) {
            val names = cargoNames()
            val stored = (0 until Cargo.MAX).filter { stock.stored and (1 shl it) != 0 }
            if (stored.isNotEmpty()) {
                Head(stringResource(Res.string.head_stores), Glyph.Package)
                for (cg in stored) {
                    val n = stock.stores.getOrElse(cg) { 0 }
                    // One delivery can take a store past its cap, so the bar stops at full.
                    val share = if (stock.storeCap > 0) (n.toFloat() / stock.storeCap).coerceIn(0f, 1f) else 0f
                    CargoRow(cg, Numbers.grouped(n.toLong()), share = 1f - share, percent = stringResource(Res.string.percent, (share * 100).toInt()))
                }
                val recipe = (0 until Cargo.MAX).filter { stock.recipeIn.getOrElse(it) { 0 } > 0 }
                if (recipe.isNotEmpty()) {
                    fun part(list: IntArray, cg: Int) = "${list[cg]} ${names.getOrElse(cg) { "" }}"
                    val out = (0 until Cargo.MAX).filter { stock.recipeOut.getOrElse(it) { 0 } > 0 }
                    InfoRow(stringResource(Res.string.recipe_label), stringResource(Res.string.recipe_line, recipe.joinToString(" + ") { part(stock.recipeIn, it) }, out.joinToString(" + ") { part(stock.recipeOut, it) }), Glyph.Factory)
                }
                InfoRow(stringResource(Res.string.rate_label), stringResource(Res.string.rate_line, Numbers.grouped(stock.rate.toLong())), Glyph.Speed)
            }
            val waiting = (0 until Cargo.MAX).filter { stock.stock.getOrElse(it) { 0 } > 0 }
            if (waiting.isNotEmpty()) {
                Head(stringResource(Res.string.head_stock), Glyph.Up)
                for (cg in waiting) {
                    val n = stock.stock[cg]
                    val cap = stock.stockCaps.getOrElse(cg) { 0 }
                    val share = if (cap > 0) (n.toFloat() / cap).coerceIn(0f, 1f) else 0f
                    CargoRow(cg, Numbers.grouped(n.toLong()), share = 1f - share, percent = stringResource(Res.string.percent, (share * 100).toInt()))
                }
            }
        }
    }
}

/** The company a piece of news is about, if it's about one: for one bought, the buyer. */
internal fun newsCompany(world: World, n: News): com.rm.interchange.sim.Company? = when (n.kind) {
    News.COMPANY_TROUBLE, News.COMPANY_FOR_SALE, News.COMPANY_BANKRUPT, News.COMPANY_RESTARTED, News.COMPANY_STARTED -> world.companies.getOrNull(n.about)
    News.COMPANY_BOUGHT -> world.companies.getOrNull(n.about shr 8)
    News.SUBSIDY_AWARDED -> world.companies.getOrNull(world.subsidies.getOrNull(n.about)?.company ?: -1)
    News.GOAL_MET -> world.companies.getOrNull(world.goals.getOrNull(n.about)?.by ?: -1)
    in News.CONTRACT_MET..News.CONTRACT_DONE -> world.companies.getOrNull(world.contracts.getOrNull(n.about)?.company ?: -1)
    News.CRASH -> world.companies.getOrNull(world.crashFor(n.about)?.vehicles?.firstOrNull()?.owner ?: -1)
    else -> null
}

/** Whether news [n] has anything to say to company [me]: another company's weather warning and its own start don't. */
internal fun newsForMe(n: News, me: Int): Boolean = when (n.kind) {
    News.WARN_SNOW, News.WARN_ICE, News.WARN_STORM, News.WARN_COLD, News.WARN_FIRE, News.WARN_FLOOD, News.WARN_THAW -> Warning.company(n.about) == me
    News.COMPANY_STARTED -> n.about != me
    else -> true
}

/** What a piece of news says. */
@Composable
internal fun newsText(world: World, n: News): String {
    val me = LocalCompany.current
    if (n.kind == News.COMPANY_RESTARTED) return if (n.about == me) stringResource(Res.string.news_you_restart)
        else stringResource(Res.string.news_company_restart, world.companies.getOrNull(n.about)?.name ?: "")
    if (n.kind == News.COMPANY_STARTED) return if (n.about == me) "" else stringResource(Res.string.news_company_started, world.companies.getOrNull(n.about)?.name ?: "")
    if (n.kind == News.NEW_VEHICLE) {
        val e = world.roster.getOrNull(n.about) ?: return ""
        val lang = languageCode()
        return stringResource(Res.string.news_new_vehicle, e.name(lang), e.type(lang).lowercase())
    }
    if (n.kind in News.COMPANY_TROUBLE..News.COMPANY_BANKRUPT) {
        @Composable fun name(id: Int) = if (id == me) stringResource(Res.string.your_company) else world.companies.getOrNull(id)?.name ?: ""
        return when (n.kind) {
            News.COMPANY_TROUBLE -> if (n.about == me) stringResource(Res.string.news_your_trouble) else stringResource(Res.string.news_company_trouble, name(n.about))
            News.COMPANY_FOR_SALE -> stringResource(Res.string.news_company_for_sale, name(n.about))
            News.COMPANY_BOUGHT -> if (n.about and 255 == me) stringResource(Res.string.news_you_were_bought, name(n.about shr 8))
                else stringResource(Res.string.news_company_bought, name(n.about shr 8), name(n.about and 255))
            else -> stringResource(Res.string.news_company_bankrupt, name(n.about))
        }
    }
    if (n.kind == News.SUBSIDY_OFFERED) return stringResource(Res.string.news_subsidy_offered, subsidyRoute(world, n.about))
    if (n.kind == News.SUBSIDY_AWARDED) {
        val co = world.companies.getOrNull(world.subsidies.getOrNull(n.about)?.company ?: -1)
        val name = if (co == null || co.id == me) stringResource(Res.string.your_company) else co.name
        return stringResource(Res.string.news_subsidy_won, name, subsidyRoute(world, n.about))
    }
    if (n.kind == News.GOAL_MET || n.kind == News.GOAL_FAILED) {
        val g = world.goals.getOrNull(n.about) ?: return ""
        if (n.kind == News.GOAL_FAILED) return stringResource(Res.string.news_goal_failed, goalText(world, g))
        val name = if (g.by == me) stringResource(Res.string.your_company) else world.companies.getOrNull(g.by)?.name ?: ""
        return stringResource(Res.string.news_goal_met, name, goalText(world, g))
    }
    if (n.kind in News.CONTRACT_OFFERED..News.CONTRACT_DONE) {
        val k = world.contractView(n.about) ?: return ""
        if (n.kind != News.CONTRACT_OFFERED && k.company != me) return ""
        val text = contractText(world, k)
        return when (n.kind) {
            News.CONTRACT_OFFERED -> stringResource(Res.string.news_contract_offered, text)
            News.CONTRACT_MET -> stringResource(Res.string.news_contract_met, text)
            News.CONTRACT_MISSED -> stringResource(Res.string.news_contract_missed, text)
            News.CONTRACT_FAILED -> stringResource(Res.string.news_contract_failed, text, money(k.penalty))
            else -> stringResource(Res.string.news_contract_done, text)
        }
    }
    if (n.kind == News.FUEL_SHOCK) return stringResource(Res.string.news_fuel_shock, com.rm.interchange.sim.EraCosts.SHOCKS.getOrElse(n.about) { 0 })
    if (n.kind == News.SCENARIO_WON || n.kind == News.SCENARIO_LOST) {
        val title = world.scenario?.title?.ifBlank { null } ?: stringResource(Res.string.untitled)
        return stringResource(if (n.kind == News.SCENARIO_WON) Res.string.news_scenario_won else Res.string.news_scenario_lost, title)
    }
    if (News.isWarning(n.kind)) {
        if (Warning.company(n.about) != me) return ""
        val place = world.towns.getOrNull(Warning.town(n.about))?.name ?: stringResource(Res.string.warn_line)
        val days = Warning.days(n.about).coerceAtLeast(1)
        val when_ = pluralStringResource(Res.plurals.warn_when, days, days)
        return stringResource(when (n.kind) { News.WARN_SNOW -> Res.string.news_warn_snow; News.WARN_ICE -> Res.string.news_warn_ice; News.WARN_STORM -> Res.string.news_warn_storm; News.WARN_FIRE -> Res.string.news_warn_fire; News.WARN_FLOOD -> Res.string.news_warn_flood; News.WARN_THAW -> Res.string.news_warn_thaw; else -> Res.string.news_warn_cold }, place, when_)
    }
    if (n.kind == News.BIG_FIRE || n.kind == News.FLOOD) {
        val town = world.nearestTown(n.about)
        val place = world.towns.getOrNull(town)?.name
        return if (place == null) stringResource(if (n.kind == News.BIG_FIRE) Res.string.news_big_fire_far else Res.string.news_flood_far)
        else stringResource(if (n.kind == News.BIG_FIRE) Res.string.news_big_fire else Res.string.news_flood, place)
    }
    if (n.kind == News.CLIMATE_DECADE) {
        val later = ClimateLine.later(n.about)
        val sooner = ClimateLine.sooner(n.about)
        val open = ClimateLine.open(n.about)
        if (later == ClimateLine.NO_FREEZE) return stringResource(Res.string.news_climate_none)
        return when {
            later == 0 && sooner == 0 && open == 0 -> stringResource(Res.string.news_climate_same)
            later == 0 && sooner == 0 -> stringResource(Res.string.news_climate_open, open)
            later > 0 && sooner > 0 -> stringResource(Res.string.news_climate_season, later, sooner)
            later > 0 -> stringResource(Res.string.news_climate_later, later)
            else -> stringResource(Res.string.news_climate_sooner, sooner)
        }
    }
    if (n.kind == News.PROSPECTING_FAILED) return stringResource(Res.string.news_prospect_failed, world.roster.industries.getOrNull(n.about)?.name(languageCode()) ?: "")
    if (n.kind == News.WASHOUT || n.kind == News.FIRE || n.kind == News.AVALANCHE) return stringResource(when (n.kind) { News.FIRE -> Res.string.news_fire; News.AVALANCHE -> Res.string.news_avalanche; else -> Res.string.news_washout })
    if (n.kind == News.DIVERTED) {
        if (world.aircraft.getOrNull(n.about)?.owner != me) return ""
        val craft = world.aircraft.getOrNull(n.about)
        val name = craft?.name?.takeIf { it.isNotEmpty() } ?: stringResource(Res.string.aircraft_n, craft?.number?.takeIf { it > 0 } ?: n.about + 1)
        return stringResource(Res.string.news_diverted, name)
    }
    if (n.kind == News.RENEW_FAILED || n.kind == News.UPGRADE_FAILED || n.kind == News.RAN_FLAT) {
        val id = n.about and ((1 shl Autorenew.KIND_SHIFT) - 1)
        val v: Carrier = when (n.about shr Autorenew.KIND_SHIFT) {
            Autorenew.TRAIN -> world.trains.getOrNull(id)
            Autorenew.ROAD -> world.roadVehicles.getOrNull(id)
            Autorenew.SHIP -> world.ships.getOrNull(id)
            else -> world.aircraft.getOrNull(id)
        }?.takeIf { it.owner == me } ?: return ""
        val name = when (v) {
            is Train -> v.name.ifEmpty { stringResource(Res.string.train_n, if (v.number > 0) v.number else id + 1) }
            is RoadVehicle -> v.name.ifEmpty { stringResource(Res.string.road_vehicle_n, if (v.number > 0) v.number else id + 1) }
            is Ship -> v.name.ifEmpty { stringResource(Res.string.ship_n, if (v.number > 0) v.number else id + 1) }
            is Aircraft -> v.name.ifEmpty { stringResource(Res.string.aircraft_n, if (v.number > 0) v.number else id + 1) }
            else -> return ""
        }
        // The reason kept is the one the news was about till it changes.
        return when {
            n.kind == News.RENEW_FAILED -> stringResource(Res.string.news_renew_failed, name)
            n.kind == News.RAN_FLAT -> stringResource(Res.string.news_ran_flat, name)
            v.upgradeWhy > UpgradeWhy.OK -> stringResource(Res.string.news_upgrade_failed, name, upgradeWhyText(v.upgradeWhy))
            else -> stringResource(Res.string.news_upgrade_failed_was, name)
        }
    }
    if (n.kind == News.SLID) {
        if (world.roadVehicles.getOrNull(n.about)?.owner != me) return ""
        val road = world.roadVehicles.getOrNull(n.about)
        val name = road?.name?.takeIf { it.isNotEmpty() } ?: stringResource(Res.string.road_vehicle_n, road?.number?.takeIf { it > 0 } ?: n.about + 1)
        return stringResource(Res.string.news_slid, name)
    }
    if (n.kind == News.CRASH) {
        val k = world.crashFor(n.about) ?: return ""
        val names = k.vehicles.map { v ->
            val company = world.companies.getOrNull(v.owner)?.name ?: ""
            when {
                v.name.isNotEmpty() -> v.name
                v.kind == Crash.ROAD -> world.roadVehicles.getOrNull(v.id)?.number.let { n -> val shown = if (n != null && n > 0) n else v.id + 1; if (v.owner == me) stringResource(Res.string.road_vehicle_n, shown) else stringResource(Res.string.company_road_vehicle, company, shown) }
                v.kind == Crash.AIRCRAFT -> world.aircraft.getOrNull(v.id)?.number.let { n -> val shown = if (n != null && n > 0) n else v.id + 1; if (v.owner == me) stringResource(Res.string.aircraft_n, shown) else stringResource(Res.string.company_aircraft, company, shown) }
                v.owner == me -> stringResource(Res.string.train_n, world.trains.getOrNull(v.id)?.number.let { n -> if (n != null && n > 0) n else v.id + 1 })
                else -> stringResource(Res.string.company_train, company, world.trains.getOrNull(v.id)?.number.let { n -> if (n != null && n > 0) n else v.id + 1 })
            }
        }
        val name = if (names.size < 2) names.firstOrNull() ?: "" else stringResource(Res.string.name_and, names.dropLast(1).joinToString(", "), names.last())
        val place = world.towns.getOrNull(k.town)?.name ?: "${k.tile % world.width}, ${k.tile / world.width}"
        return if (k.lost > 0) stringResource(Res.string.news_crash_lost, name, place, k.lost) else stringResource(Res.string.news_crash, name, place)
    }
    if (n.kind == News.SNOWBOUND || n.kind == News.TRAIN_OLD || n.kind == News.TRAIN_STUCK) {
        if (world.trains.getOrNull(n.about)?.owner != me) return ""
        val train = world.trains.getOrNull(n.about)
        val name = train?.name?.takeIf { it.isNotEmpty() } ?: stringResource(Res.string.train_n, train?.number?.takeIf { it > 0 } ?: n.about + 1)
        return stringResource(when (n.kind) { News.SNOWBOUND -> Res.string.news_snowbound; News.TRAIN_STUCK -> Res.string.news_stuck; else -> Res.string.news_old }, name)
    }
    val ind = world.industries.getOrNull(n.about) ?: return ""
    val name = industryName(world, ind, languageCode())
    if (n.kind == News.INDUSTRY_CLOSING) return pluralStringResource(Res.plurals.news_closing, CLOSING_NOTICE, name, CLOSING_NOTICE)
    return stringResource(
        when (n.kind) {
            News.INDUSTRY_OPENS -> Res.string.news_opens
            News.INDUSTRY_CLOSES -> Res.string.news_closes
            News.PRODUCTION_UP -> Res.string.news_more
            else -> Res.string.news_less
        },
        name,
    )
}

/**
 * An industry's name with its town's, as each language puts it: Elmbrook Coal
 * Mine, or Mine de charbon d'Elmbrook.
 */
/** Subsidy [i]'s route as words: what, from where, to where. */
@Composable
fun subsidyRoute(world: World, i: Int): String {
    val s = world.subsidies.getOrNull(i) ?: return ""
    val lang = languageCode()
    val cargo = cargoNames().getOrElse(s.cargo) { "" }
    fun place(id: Int) = if (s.towns) world.towns.getOrNull(id)?.name ?: "" else world.industries.getOrNull(id)?.let { industryName(world, it, lang) } ?: ""
    return stringResource(Res.string.subsidy_route, cargo, place(s.from), place(s.to))
}

/** What goal [g] asks, as words: the town to grow, what to deliver where, and so on, and by when. */
@Composable
fun goalText(world: World, g: Goal): String {
    fun town(id: Int) = world.towns.getOrNull(id)?.name ?: ""
    val amount = Numbers.grouped(g.amount)
    return when (g.kind) {
        Goal.TOWN_POP -> stringResource(Res.string.goal_town, town(g.town), amount, g.deadline)
        Goal.DELIVER -> {
            val cargo = cargoNames().getOrElse(g.cargo) { "" }
            val place = if (g.industry >= 0) world.industries.getOrNull(g.industry)?.let { industryName(world, it, languageCode()) } ?: "" else town(g.town)
            stringResource(Res.string.goal_deliver, amount, cargo, place, g.deadline)
        }
        Goal.CONNECT -> stringResource(Res.string.goal_connect, amount, town(g.town), town(g.town2), g.deadline)
        Goal.COMPANY_VALUE -> stringResource(Res.string.goal_value, money(g.amount), g.deadline)
        else -> stringResource(Res.string.goal_profit, money(g.amount), g.deadline)
    }
}

/** Where goal [i] is on the map, its town or industry, or null for one about a company. */
fun goalPlace(world: World, i: Int): Pair<Float, Float>? {
    val g = world.goals.getOrNull(i) ?: return null
    if (g.industry >= 0) return world.industries.getOrNull(g.industry)?.let { it.x + 1f to it.y + 1f }
    return world.towns.getOrNull(g.town)?.let { it.x + 0.5f to it.y + 0.5f }
}

/** Where subsidy [i]'s route starts, as a map spot to go to. */
fun subsidyStart(world: World, i: Int): Pair<Float, Float> {
    val s = world.subsidies.getOrNull(i) ?: return 0f to 0f
    return if (s.towns) world.towns.getOrNull(s.from)?.let { it.x + 0.5f to it.y + 0.5f } ?: (0f to 0f)
    else world.industries.getOrNull(s.from)?.let { it.x + 1f to it.y + 1f } ?: (0f to 0f)
}

fun industryName(world: World, ind: Industry, lang: String): String =
    // A second of a kind by the same town is numbered.
    industryName(world, ind, lang, world.industries.count { it.id < ind.id && it.kind == ind.kind && it.town == ind.town } + 1)

/** [ind]'s name, the [n]th of its kind by its town. */
fun industryName(world: World, ind: Industry, lang: String, n: Int): String {
    val number = if (n > 1) " $n" else ""
    val kind = world.roster.industries[ind.kind].name(lang)
    val town = world.towns.getOrNull(ind.town)?.name ?: return kind + number
    if (lang != "fr") return "$town $kind$number"
    val vowel = town.firstOrNull()?.lowercaseChar()?.let { it in "aeiouyhéèêàâîôû" } == true
    return (if (vowel) "$kind d'$town" else "$kind de $town") + number
}

/** How often the world being edited is kept, if it's changed. */
private const val EDITOR_AUTOSAVE_MILLIS = 3 * 60 * 1000L

/** The editor's tools that work by dragging over an area, or for an industry, moving it about. */
private val EDITOR_DRAGS = setOf(Tool.Raise, Tool.Lower, Tool.Level, Tool.Trees, Tool.ClearTrees, Tool.PlaceIndustry)

/** The widest the trays and the bottom tool bar go. */
private const val TRAY_WIDTH = 480

/** The glyph on the tray's button for each road surface, airport kind, bridge style and signal kind, by its number. */
private val SURFACE_GLYPHS = listOf(Glyph.RoadDirt, Glyph.RoadGravel, Glyph.Road, Glyph.RoadHighway)
private val AIRPORT_GLYPHS = listOf(Glyph.AirStrip, Glyph.Seaplane, Glyph.Heliport, Glyph.AirRegional, Glyph.AirCity, Glyph.AirInternational, Glyph.Heliport)
private val BRIDGE_GLYPHS = listOf(Glyph.BridgeTrestle, Glyph.BridgeTruss, Glyph.BridgeConcrete)
private val SIGNAL_GLYPHS = listOf(Glyph.Signal, Glyph.SignalPath, Glyph.SignalEntry, Glyph.SignalExit, Glyph.SignalCombo)

/**
 * Round a camera in the top edge, in dp: the gap above the strip, the deepest
 * a camera can reach and still sit within the strip's first row, how much
 * deeper it can be with the strip moved down to meet it, and the widest it can
 * be, as a share of the screen, and leave room for the buttons.
 */
private const val CAMERA_GAP = 6
private const val CAMERA_ROW = 54
private const val CAMERA_DEEPER = 24
private const val CAMERA_SHARE = 0.3f

/** How long a piece of news shows under the strip. */
private const val NEWS_MILLIS = 5000L

/** How long to leave between chimes. */
private const val CHIME_GAP_MILLIS = 4000L

/** What the tray says for [Refusal] [why]. */
private fun refusalText(why: Int): StringResource = when (why) {
    Refusal.NOT_YET -> Res.string.refuse_not_yet
    Refusal.MONEY -> Res.string.not_enough_money
    Refusal.TOWN -> Res.string.refuse_town
    Refusal.NO_ROOM -> Res.string.refuse_no_room
    Refusal.NOT_FLAT -> Res.string.refuse_not_flat
    Refusal.NO_WATER -> Res.string.refuse_no_water
    Refusal.NOT_STRAIGHT -> Res.string.refuse_not_straight
    Refusal.NOTHING_TO_SPAN -> Res.string.refuse_nothing_to_span
    Refusal.TOO_LONG -> Res.string.refuse_too_long
    Refusal.NOT_LEVEL -> Res.string.refuse_not_level
    Refusal.HILL -> Res.string.refuse_hill
    Refusal.ENDS -> Res.string.refuse_ends
    else -> Res.string.refuse_in_the_way
}

/** The speed that counts as flat out for [t]'s engine sound: a dual-mode train is on its diesel speed until it goes faster than that. */
private fun soundTop(traction: Int, t: TrainView) = if (traction == Traction.DUAL && t.kmh <= t.dieselSpeed) t.dieselSpeed else t.topSpeed

/** How long the mouse rests over the map before its tip shows. */
private const val HOVER_MILLIS = 500L

/** How much a press of + or - zooms by. */
private const val KEY_ZOOM = 1.25f

/** How near an edge of the screen the mouse scrolls the map from, in dp. */
private const val EDGE_ZONE = 8

/** How fast the arrow keys move the map, in shares of the screen's short side a second. */
private const val KEY_PAN = 0.8f

/** How fast the gamepad's cursor goes with the stick pushed all the way, in shares of the screen's short side a second. */
private const val CURSOR_SPEED = 0.9f

/** How far in from the map's edges the cursor stops and pushes the map instead, a share of the short side. */
private const val CURSOR_MARGIN = 0.06f

package com.rm.interchange.audio

import com.rm.interchange.platform.logLine
import com.rm.interchange.res.Res
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.ExperimentalResourceApi
import kotlin.concurrent.Volatile

/**
 * The sound engine, on its own audio thread. The game never waits on it:
 * the scene is handed over a few times a second, one-shots are queued, and
 * with no synth the game stays silent.
 */
object AudioEngine {
    private val available: Boolean = runCatching { Synth.load() }
        .onFailure { logLine("Interchange audio: ${it.message}") }.getOrDefault(false)

    @Volatile
    var running = false
        private set

    /** Opens the output and starts the synth with room for [voiceBudget] voices at once. */
    fun start(voiceBudget: Int, output: String = "") {
        if (!available || running) return
        val started = runCatching {
            Synth.selectOutput(output)
            Synth.nativeStart(voiceBudget)
        }.onFailure { logLine("Interchange audio output: ${it.message}") }.getOrDefault(false)
        lastGains = null
        requestedTrack = -1
        installedTracks.fill(false)
        running = started
    }

    fun stop() {
        if (!available || !running) return
        running = false
        musicLoad?.cancel()
        Synth.nativeStop()
    }

    /** Put away, the output stops. Brought back, it picks up where it was. */
    fun pause(paused: Boolean) {
        if (running) Synth.nativePause(paused)
    }

    /**
     * The held sounds now: [count] of them, each with a key that stays the
     * same while the sound lasts, its recipe, flags, and
     * [com.rm.interchange.sim.sound.SharedParams.COUNT] parameters each in [params].
     */
    fun scene(count: Int, keys: IntArray, recipes: IntArray, flags: IntArray, params: FloatArray) {
        if (running) Synth.nativeScene(count, keys, recipes, flags, params)
    }

    /** A one-shot, [delay] seconds from now. [flags] is [com.rm.interchange.sim.sound.VoiceFlags]. */
    fun event(recipe: Int, params: FloatArray, delay: Float = 0f, seed: Int = 0, flags: Int = 0) {
        if (running) Synth.nativeEvent(recipe, flags, seed, delay, params)
    }

    /** How loud each of the [com.rm.interchange.sim.sound.Buses] is, 0 to 1, sent only when it changes. */
    fun busGains(gains: FloatArray) {
        if (!running || lastGains?.contentEquals(gains) == true) return
        lastGains = gains.copyOf()
        Synth.nativeBusGains(gains)
    }

    private var lastGains: FloatArray? = null

    /** How much the town echoes: more in a built-up town than out in the fields. */
    fun room(amount: Float) {
        if (running && amount != lastRoom) {
            lastRoom = amount
            Synth.nativeRoom(amount)
        }
    }

    private var lastRoom = Float.NaN

    /**
     * The game [year] and [season] (0 spring, 1 summer, 2 autumn, 3 winter) for the music, which
     * picks the next recording from them. Year 0 fades out; the MUSIC bus controls loudness.
     */
    @OptIn(ExperimentalResourceApi::class)
    fun music(scope: CoroutineScope, year: Int, season: Int) {
        if (!running) return
        val era = when {
            year < 1918 -> 0
            year < 1952 -> 1
            year < 1978 -> 2
            year < 2000 -> 3
            year < 2040 -> 4
            else -> 5
        }
        val track = if (year <= 0) -1 else era * 2 + if (season >= 2) 1 else 0
        if (track == requestedTrack) return
        requestedTrack = track
        musicLoad?.cancel()
        Synth.nativeMusic(track)
        if (track < 0 || installedTracks[track]) return
        musicLoad = scope.launch {
            val seasonName = if (track % 2 == 0) "summer" else "winter"
            val path = "files/music/${musicEras[era]}_$seasonName.ogg"
            repeat(3) { attempt ->
                if (attempt > 0) delay(2_000)
                if (requestedTrack != track || !running) return@launch
                try {
                    val bytes = Res.readBytes(path)
                    if (requestedTrack != track || !running) return@launch
                    if (Synth.nativeMusicData(track, bytes)) {
                        installedTracks[track] = true
                        return@launch
                    }
                    logLine("Interchange music: could not install $path")
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    logLine("Interchange music: $path: ${e.message}")
                }
            }
        }
    }

    private val musicEras = listOf("1905_parlour", "1935_swing", "1965_sixties", "1990_synth_pop", "2020_ambient", "2060_future")
    private val installedTracks = BooleanArray(musicEras.size * 2)
    private var requestedTrack = -1
    private var musicLoad: Job? = null

    /** Voices sounding now. */
    val activeVoices: Int get() = if (running) Synth.nativeActiveVoices() else 0
}

/** The synth itself. [load] says whether it's there to use. */
internal expect object Synth {
    fun load(): Boolean
    fun nativeActiveVoices(): Int
    fun selectOutput(id: String)
    fun nativeStart(voiceBudget: Int): Boolean
    fun nativeStop()
    fun nativePause(paused: Boolean)
    fun nativeScene(count: Int, keys: IntArray, recipes: IntArray, flags: IntArray, params: FloatArray)
    fun nativeEvent(recipe: Int, flags: Int, seed: Int, delay: Float, params: FloatArray)
    fun nativeBusGains(gains: FloatArray)
    fun nativeRoom(amount: Float)
    fun nativeMusic(track: Int)
    fun nativeMusicData(track: Int, data: ByteArray): Boolean
}

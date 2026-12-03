package com.rm.interchange.audio

import com.rm.interchange.platform.logLine
import javax.sound.sampled.SourceDataLine

internal actual object Synth {
    actual fun load(): Boolean {
        System.loadLibrary("interchange_audio")
        return true
    }

    private var output: SourceDataLine? = null
    private var preferredOutput = ""

    actual fun selectOutput(id: String) { preferredOutput = id }
    private var thread: Thread? = null
    @Volatile private var paused = false
    @Volatile private var stopping = false

    @Synchronized
    actual fun nativeStart(voiceBudget: Int): Boolean {
        if (thread?.isAlive == true) return !stopping
        val requested = preferredOutput
        val explicitJava = requested.startsWith("java:")
        val sink = requested.takeIf { it.startsWith("pulse:") }?.removePrefix("pulse:")
        val selectedJava = if (explicitJava) openJava(requested) else null
        val pulse = if (selectedJava == null && DesktopAudioOutputs.linux) {
            openPulse(sink).takeIf { it != 0L } ?: if (sink == null) 0L else openPulse(null)
        } else 0L
        val line = selectedJava ?: if (pulse == 0L) openJava("") else null
        if (line == null && pulse == 0L) {
            logLine("Interchange audio: no playback output available")
            return false
        }
        try {
            create(DesktopAudioOutputs.format.sampleRate.toInt(), voiceBudget)
            paused = false
            stopping = false
            output = line
            thread = Thread({ play(line, pulse) }, "interchange-sound").apply { isDaemon = true; start() }
        } catch (e: Throwable) {
            output = null
            line?.close()
            if (pulse != 0L) closePulse(pulse)
            throw e
        }
        logLine("Interchange audio output: ${if (pulse != 0L) "PulseAudio" else "Java Sound"}")
        return true
    }

    private fun openJava(id: String): SourceDataLine? = try {
        DesktopAudioOutputs.javaLine(id).also {
            try {
                it.open(DesktopAudioOutputs.format, 512 * 4 * 4)
                it.start()
            } catch (e: Exception) {
                it.close()
                throw e
            }
        }
    } catch (e: Exception) {
        logLine("Interchange Java Sound: ${e.message}")
        null
    }

    private fun play(line: SourceDataLine?, pulse: Long) {
        val bytes = ByteArray(512 * 4)
        try {
            while (!stopping && line?.isOpen != false) {
                if (paused) {
                    Thread.sleep(10)
                } else {
                    render(bytes)
                    if (line != null) line.write(bytes, 0, bytes.size)
                    else if (!writePulse(pulse, bytes)) {
                        logLine("Interchange audio: PulseAudio output stopped")
                        break
                    }
                }
            }
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
        } finally {
            line?.close()
            if (pulse != 0L) closePulse(pulse)
        }
    }

    @Synchronized
    actual fun nativeStop() {
        stopping = true
        output?.close()
        output = null
        // PulseAudio writes can wait on the server. The playback thread owns the connection.
        thread?.join(500)
        if (thread?.isAlive == false) thread = null
    }

    @Synchronized
    actual fun nativePause(paused: Boolean) {
        this.paused = paused
        output?.let {
            if (paused) {
                it.stop()
                it.flush()
            } else it.start()
        }
    }

    private external fun openPulse(sink: String?): Long
    private external fun writePulse(handle: Long, samples: ByteArray): Boolean
    private external fun closePulse(handle: Long)
    private external fun create(rate: Int, voiceBudget: Int)
    private external fun render(samples: ByteArray)
    actual external fun nativeActiveVoices(): Int
    actual external fun nativeScene(count: Int, keys: IntArray, recipes: IntArray, flags: IntArray, params: FloatArray)
    actual external fun nativeEvent(recipe: Int, flags: Int, seed: Int, delay: Float, params: FloatArray)
    actual external fun nativeBusGains(gains: FloatArray)
    actual external fun nativeRoom(amount: Float)
    actual external fun nativeMusic(track: Int)
    actual external fun nativeMusicData(track: Int, data: ByteArray): Boolean
}

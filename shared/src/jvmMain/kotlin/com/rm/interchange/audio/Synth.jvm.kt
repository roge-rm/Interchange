package com.rm.interchange.audio

import javax.sound.sampled.AudioFormat
import javax.sound.sampled.AudioSystem
import javax.sound.sampled.SourceDataLine

internal actual object Synth {
    actual fun load(): Boolean {
        System.loadLibrary("interchange_audio")
        return true
    }

    private var output: SourceDataLine? = null
    private var thread: Thread? = null
    @Volatile private var paused = false

    @Synchronized
    actual fun nativeStart(voiceBudget: Int): Boolean {
        if (output != null) return true
        val format = AudioFormat(48_000f, 16, 2, true, false)
        val line = AudioSystem.getSourceDataLine(format)
        try {
            line.open(format, 512 * 4 * 4)
            create(format.sampleRate.toInt(), voiceBudget)
            paused = false
            line.start()
            output = line
            thread = Thread({ play(line) }, "interchange-sound").apply { isDaemon = true; start() }
        } catch (e: Exception) {
            line.close()
            throw e
        }
        return true
    }

    private fun play(line: SourceDataLine) {
        val bytes = ByteArray(512 * 4)
        while (line.isOpen) {
            if (paused) {
                try {
                    Thread.sleep(10)
                } catch (_: InterruptedException) {
                    return
                }
            } else {
                render(bytes)
                line.write(bytes, 0, bytes.size)
            }
        }
    }

    @Synchronized
    actual fun nativeStop() {
        output?.close()
        output = null
        thread?.join()
        thread = null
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

package com.rm.interchange.audio

import com.rm.interchange.sim.Json
import java.util.concurrent.TimeUnit
import javax.sound.sampled.AudioFormat
import javax.sound.sampled.AudioSystem
import javax.sound.sampled.DataLine
import javax.sound.sampled.Mixer
import javax.sound.sampled.SourceDataLine

internal data class AudioOutput(val id: String, val name: String)

internal object DesktopAudioOutputs {
    val linux = System.getProperty("os.name") == "Linux"
    val format = AudioFormat(48_000f, 16, 2, true, false)
    private val lineInfo = DataLine.Info(SourceDataLine::class.java, format)

    fun list(): List<AudioOutput> = pulseOutputs() + mixers().map { AudioOutput(javaId(it), it.name) }

    fun javaLine(id: String): SourceDataLine {
        if (id.isEmpty()) return AudioSystem.getSourceDataLine(format)
        val mixer = mixers().firstOrNull { javaId(it) == id } ?: error("Selected audio output is unavailable")
        return AudioSystem.getSourceDataLine(format, mixer)
    }

    private fun mixers(): List<Mixer.Info> =
        runCatching { AudioSystem.getMixerInfo() }.getOrDefault(emptyArray()).filter { mixer ->
            runCatching { AudioSystem.getMixer(mixer).isLineSupported(lineInfo) }.getOrDefault(false)
        }

    private fun javaId(mixer: Mixer.Info): String =
        listOf("java", mixer.name, mixer.vendor, mixer.description).joinToString(":").replace('\n', ' ').replace('\r', ' ')

    private fun pulseOutputs(): List<AudioOutput> {
        if (!linux) return emptyList()
        return runCatching {
            val process = ProcessBuilder("pactl", "--format=json", "list", "sinks")
                .redirectError(ProcessBuilder.Redirect.DISCARD).start()
            process.onExit().orTimeout(3, TimeUnit.SECONDS).exceptionally {
                process.destroyForcibly()
                null
            }
            val text = process.inputStream.bufferedReader().use { it.readText() }
            (Json.parse(text) as? List<*>).orEmpty().mapNotNull { item ->
                val sink = item as? Map<*, *> ?: return@mapNotNull null
                val name = sink["name"] as? String ?: return@mapNotNull null
                AudioOutput("pulse:$name", sink["description"] as? String ?: name)
            }
        }.getOrDefault(emptyList())
    }
}

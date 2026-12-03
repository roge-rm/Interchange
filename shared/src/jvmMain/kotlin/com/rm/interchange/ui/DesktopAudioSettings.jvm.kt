package com.rm.interchange.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import com.rm.interchange.audio.AudioOutput
import com.rm.interchange.audio.DesktopAudioOutputs
import com.rm.interchange.res.Res
import com.rm.interchange.res.audio_output
import com.rm.interchange.res.audio_output_default
import com.rm.interchange.res.audio_output_restart
import com.rm.interchange.res.audio_output_unavailable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.stringResource

@Composable
internal actual fun DesktopAudioSettings(settings: Settings) {
    val devices by produceState<List<AudioOutput>>(emptyList()) {
        value = withContext(Dispatchers.IO) { DesktopAudioOutputs.list() }
    }
    val output = stringResource(Res.string.audio_output)
    val default = stringResource(Res.string.audio_output_default)
    val selected = if (settings.audioOutput.isEmpty()) 0 else devices.indexOfFirst { it.id == settings.audioOutput }.let { if (it < 0) -1 else it + 1 }
    val current = when {
        selected == 0 -> default
        selected > 0 -> devices[selected - 1].name
        else -> stringResource(Res.string.audio_output_unavailable)
    }
    MapChoice("$output · $current", output, Glyph.Gear, Modifier.fillMaxWidth(),
        (0..devices.size).toList(), { if (it == 0) default else devices[it - 1].name }, selected) {
        settings.audioOutput = if (it == 0) "" else devices[it - 1].id
        settings.save()
    }
    Text(stringResource(Res.string.audio_output_restart), color = LocalColors.current.textDim, style = KitType.Dim)
}

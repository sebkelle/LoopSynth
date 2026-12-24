package com.example.loopsynth.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.loopsynth.LoopUiState
import com.example.loopsynth.LoopViewModel
import com.example.loopsynth.data.Preset
import com.example.loopsynth.music.Sound
import com.example.loopsynth.ui.theme.Palette
import com.example.loopsynth.ui.theme.color
import kotlin.math.roundToInt

/** Ein Regler des Sound-Editors. */
private class Knob(
    val label: String,
    val range: ClosedFloatingPointRange<Float>,
    val get: (Sound) -> Float,
    val set: (Sound, Float) -> Sound,
    val text: (Float) -> String = { "${(it * 100).roundToInt()} %" }
)

private val Knobs = listOf(
    Knob("🎵 Tonhöhe", -12f..12f, Sound::pitch, { s, v -> s.copy(pitch = v.roundToInt().toFloat()) }) {
        "%+d".format(it.roundToInt()).replace("+0", "0")
    },
    Knob("⏳ Tonlänge", 0.3f..2.5f, Sound::length, { s, v -> s.copy(length = v) }),
    Knob("🎛️ Klangfarbe", 0f..1f, Sound::brightness, { s, v -> s.copy(brightness = v) }),
    Knob("⚡ Drive", 0f..1f, Sound::drive, { s, v -> s.copy(drive = v) }),
    Knob("🌌 Chorus", 0f..1f, Sound::chorus, { s, v -> s.copy(chorus = v) }),
    Knob("🏰 Hall", 0f..1f, Sound::reverb, { s, v -> s.copy(reverb = v) }),
    Knob("🏓 Echo", 0f..1f, Sound::echo, { s, v -> s.copy(echo = v) })
)

/** Klang der gewählten Spur einstellen, vorhören und als eigenen Klang speichern. */
@Composable
internal fun SoundEditorSheet(uiState: LoopUiState, viewModel: LoopViewModel, onDismiss: () -> Unit) {
    val track = uiState.selected
    val sound = uiState.selectedSound
    Sheet(
        title = if (track.symbol in track.label) track.label else "${track.symbol} ${track.label}",
        accent = track.color,
        onDismiss = onDismiss,
        actions = {
            FilledButton("🔊 Vorhören", color = track.color, onClick = viewModel::previewSound)
            RoundButton("↺", "Klang zurücksetzen") { viewModel.setSound(track.defaultSound) }
        }
    ) {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (track.variants.isNotEmpty()) {
                Segments(
                    title = "Klang",
                    options = track.variants.indices.toList(),
                    selected = sound.variant,
                    label = track.variants::get,
                    modifier = Modifier.height(TouchSize),
                    accent = track.color
                ) {
                    viewModel.setSound(sound.copy(variant = it))
                    viewModel.previewSound()
                }
            }
            BoxWithConstraints {
                val rows = if (maxWidth < 560.dp) Knobs.chunked(2) else Knobs.chunked(4)
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (knobs in rows) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            for (knob in knobs) KnobCard(knob, sound, track.color, Modifier.weight(1f), viewModel::setSound)
                        }
                    }
                }
            }
            PresetSection(uiState.presets, track.color, viewModel)
        }
    }
}

@Composable
private fun KnobCard(knob: Knob, sound: Sound, accent: Color, modifier: Modifier, onChange: (Sound) -> Unit) {
    val value = knob.get(sound)
    val text = knob.text(value)
    Surface(modifier, RoundedCornerShape(12.dp), Palette.Raised, border = BorderStroke(1.dp, Palette.Outline)) {
        Column(Modifier.padding(horizontal = 10.dp, vertical = 6.dp)) {
            Row {
                Label(knob.label, Modifier.weight(1f))
                Label(text, color = accent)
            }
            Slider(
                value = value,
                onValueChange = { onChange(knob.set(sound, it)) },
                valueRange = knob.range,
                modifier = Modifier.fillMaxWidth().height(36.dp).semantics {
                    contentDescription = knob.label.substringAfter(' ')
                    stateDescription = text
                },
                colors = SliderDefaults.colors(
                    thumbColor = accent,
                    activeTrackColor = accent,
                    inactiveTrackColor = Palette.TrackInactive
                )
            )
        }
    }
}

@Composable
private fun PresetSection(presets: List<Preset>, accent: Color, viewModel: LoopViewModel) {
    var name by rememberSaveable { mutableStateOf("") }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        NameField(name, "Name, z. B. Mega Bass", "Name des Klangs", Modifier.weight(1f), accent) { name = it }
        FilledButton("💾 Speichern", color = accent, enabled = name.isNotBlank()) {
            viewModel.savePreset(name)
            name = ""
        }
    }
    if (presets.isEmpty()) {
        Label("Noch keine eigenen Klänge gespeichert", color = Palette.TextMuted)
        return
    }
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(presets, key = { it.name }) { preset ->
            Row(
                modifier = Modifier
                    .height(TouchSize)
                    .tile(RoundedCornerShape(16.dp), Palette.Raised, Palette.Outline, 1.dp)
                    .tappable { viewModel.loadPreset(preset) }
                    .describe("Klang ${preset.name} laden")
                    .padding(start = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Label("🎵 ${preset.name}")
                Label(
                    "✕",
                    Modifier
                        .tappable { viewModel.deletePreset(preset.name) }
                        .describe("Klang ${preset.name} löschen")
                        .padding(horizontal = 16.dp, vertical = 16.dp),
                    color = Palette.TextMuted,
                    size = 13.sp
                )
            }
        }
    }
}

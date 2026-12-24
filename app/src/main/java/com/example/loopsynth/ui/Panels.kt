package com.example.loopsynth.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.loopsynth.LoopUiState
import com.example.loopsynth.LoopViewModel
import com.example.loopsynth.music.LiveEffect
import com.example.loopsynth.music.Scale
import com.example.loopsynth.music.Song
import com.example.loopsynth.music.Swing
import com.example.loopsynth.music.Track
import com.example.loopsynth.music.TrackKind
import com.example.loopsynth.music.Tuning
import com.example.loopsynth.ui.theme.Palette
import com.example.loopsynth.ui.theme.color
import kotlin.math.roundToInt

@Composable
private fun Modifier.trackTile(track: Track, uiState: LoopUiState): Modifier {
    val isSelected = uiState.selected == track
    val isAudible = uiState.isAudible(track)
    return tile(
        RoundedCornerShape(12.dp),
        fill = when {
            !isAudible -> Palette.SurfaceSilent
            isSelected -> track.color.copy(alpha = 0.35f)
            else -> Palette.Surface
        },
        border = when {
            !isAudible -> Color.Gray.copy(alpha = 0.3f)
            isSelected -> Color.White
            else -> track.color
        },
        borderWidth = if (isSelected) 2.dp else 1.5.dp
    )
}

/** Antippen wählt die Spur, langes Drücken schaltet sie stumm. */
@Composable
private fun Modifier.trackButton(track: Track, name: String, uiState: LoopUiState, viewModel: LoopViewModel): Modifier {
    val isMuted = track in uiState.song.muted
    return tappable(
        longClickLabel = if (isMuted) "Stumm aufheben" else "Stumm schalten",
        onLongClick = { viewModel.toggleMute(track) },
        onClick = { viewModel.select(track) }
    ).describe(
        name,
        if (uiState.selected == track) "ausgewählt" else null,
        if (isMuted) "stumm" else null
    )
}

private val Track.slotNumber: Int get() = Track.MICS.indexOf(this) + 1

private fun LoopUiState.labelColor(track: Track): Color = when {
    !isAudible(track) -> Color.Gray
    selected == track -> Color.White
    else -> Color.White.copy(alpha = 0.85f)
}

/** So viel breiter ist die gewählte Spur, damit ihre Knöpfe Platz haben. */
private const val SELECTED_WEIGHT = 1.9f
private val MinTileWidth = 60.dp

/** Alle Spuren; auf schmalen Displays in zwei Reihen oder, wenn sie nicht nebeneinander passen, seitlich verschiebbar. */
@Composable
internal fun TrackPanel(uiState: LoopUiState, viewModel: LoopViewModel, isStacked: Boolean, onRecord: (Track) -> Unit) {
    val gap = 6.dp
    fun weight(track: Track) = if (track == uiState.selected) SELECTED_WEIGHT else 1f
    if (isStacked) {
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(gap)) {
            for (tracks in Track.entries.chunked(6)) {
                Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(gap)) {
                    for (track in tracks) TrackTile(track, uiState, viewModel, onRecord, Modifier.weight(weight(track)))
                }
            }
        }
        return
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val weights = Track.entries.map(::weight).sum()
        val needed = MinTileWidth * weights + gap * (Track.entries.size - 1)
        val scrolls = needed > maxWidth
        Row(
            modifier = if (scrolls) Modifier.horizontalScroll(rememberScrollState()) else Modifier,
            horizontalArrangement = Arrangement.spacedBy(gap)
        ) {
            for (track in Track.entries) {
                val size = if (scrolls) Modifier.width(MinTileWidth * weight(track)) else Modifier.weight(weight(track))
                TrackTile(track, uiState, viewModel, onRecord, size)
            }
        }
    }
}

/** Kachel einer Spur. 🎙️-Spuren ohne Aufnahme starten beim Antippen eine. */
@Composable
private fun TrackTile(
    track: Track,
    uiState: LoopUiState,
    viewModel: LoopViewModel,
    onRecord: (Track) -> Unit,
    modifier: Modifier
) {
    val isMic = track.kind == TrackKind.SAMPLE
    val isRecording = uiState.recording == track
    val name = if (isMic) "Ton ${track.slotNumber}" else track.label
    if (isMic && (isRecording || track !in uiState.recorded)) {
        Column(
            modifier = modifier
                .fillMaxHeight()
                .tile(RoundedCornerShape(12.dp), Palette.Danger.copy(alpha = 0.12f), Palette.Danger.copy(alpha = 0.6f))
                .then(if (isRecording) Modifier.blinking(Palette.Danger) else Modifier)
                .tappable { if (isRecording) viewModel.stopRecording() else onRecord(track) }
                .describe(if (isRecording) "Aufnahme stoppen" else "$name aufnehmen"),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Label(if (isRecording) "⏹" else "🎙️", size = 18.sp)
            Label(if (isRecording) "Stopp" else "● $name", color = Color.White.copy(alpha = 0.85f), size = 10.sp)
        }
        return
    }

    val isSelected = uiState.selected == track
    val isMuted = track in uiState.song.muted
    Column(
        modifier = modifier.fillMaxHeight().trackTile(track, uiState).trackButton(track, name, uiState, viewModel),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        val symbol = if (isMuted) "🔇" else track.symbol
        if (isSelected) {
            Label("$symbol $name", size = 11.sp)
            Row(horizontalArrangement = Arrangement.Center) {
                if (isMic) TileButton("●", "$name neu aufnehmen", Palette.Danger) { onRecord(track) }
                TileButton("+", "$name passend zum Loop erzeugen", track.color) { viewModel.composeTrack(track) }
                if (uiState.visibleNotes.any { it.track == track }) {
                    TileButton("×", "$name leeren", Color.White.copy(alpha = 0.8f)) { viewModel.clearTrack(track) }
                }
            }
        } else {
            Label(symbol, size = 18.sp)
            Label(name, color = uiState.labelColor(track), size = 10.sp)
        }
    }
}

/** Kleiner runder Knopf in einer Kachel; die Fläche zum Tippen ist größer als das Symbol. */
@Composable
private fun RowScope.TileButton(symbol: String, description: String, fill: Color, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .weight(1f, fill = false)
            .size(44.dp, 38.dp)
            .clip(CircleShape)
            .tappable(onClick = onClick)
            .describe(description),
        contentAlignment = Alignment.Center
    ) {
        Box(Modifier.size(26.dp).background(fill, CircleShape), contentAlignment = Alignment.Center) {
            Label(symbol, color = Color.Black, size = 16.sp, weight = FontWeight.ExtraBold)
        }
    }
}

@Composable
private fun Modifier.blinking(color: Color): Modifier {
    val alpha = rememberInfiniteTransition(label = "Aufnahme").animateFloat(
        initialValue = 0.2f,
        targetValue = 0.8f,
        animationSpec = infiniteRepeatable(tween(500, easing = LinearEasing), RepeatMode.Reverse),
        label = "Aufnahme"
    )
    return drawBehind { drawRect(color.copy(alpha = alpha.value)) }
}

/** Live-Effekte: Sie wirken, solange das Pad gedrückt ist. */
@Composable
internal fun EffectPanel(active: LiveEffect?, onChange: (LiveEffect?) -> Unit, isStacked: Boolean) {
    val pads = @Composable { padModifier: Modifier ->
        for (effect in LiveEffect.entries) {
            EffectPad(effect, effect == active, onChange, padModifier)
        }
    }
    if (isStacked) {
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(6.dp)) { pads(Modifier.weight(1f).fillMaxWidth()) }
    } else {
        Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(6.dp)) { pads(Modifier.weight(1f).fillMaxHeight()) }
    }
}

@Composable
private fun EffectPad(effect: LiveEffect, isActive: Boolean, onChange: (LiveEffect?) -> Unit, modifier: Modifier) {
    val haptic = LocalHapticFeedback.current
    val currentOnChange by rememberUpdatedState(onChange)
    Row(
        modifier = modifier
            .tile(
                RoundedCornerShape(14.dp),
                fill = effect.color.copy(alpha = if (isActive) 0.7f else 0.18f),
                border = if (isActive) Color.White else effect.color.copy(alpha = 0.7f),
                borderWidth = if (isActive) 2.5.dp else 1.5.dp
            )
            .pointerInput(effect) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    currentOnChange(effect)
                    waitForUpOrCancellation()
                    currentOnChange(null)
                }
            }
            .describe("${effect.label}-Effekt, gedrückt halten", if (isActive) "aktiv" else null),
        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Label(effect.symbol, size = 20.sp)
        Label(effect.label, size = 13.sp, weight = FontWeight.ExtraBold)
    }
}

/** Alles, was den ganzen Loop betrifft: Tempo, Tonart, Länge und Swing. */
@Composable
internal fun SongPanel(song: Song, viewModel: LoopViewModel, isStacked: Boolean) {
    val gap = Arrangement.spacedBy(8.dp)
    if (isStacked) {
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(Modifier.weight(1f)) { TempoSetting(song.bpm, viewModel::setBpm, 1f) }
            Row(Modifier.weight(1f), horizontalArrangement = gap) { KeySettings(song, viewModel) }
            Row(Modifier.weight(1f), horizontalArrangement = gap) { TimeSettings(song, viewModel) }
        }
    } else {
        Row(Modifier.fillMaxSize(), horizontalArrangement = gap) {
            TempoSetting(song.bpm, viewModel::setBpm, 1.5f)
            KeySettings(song, viewModel)
            TimeSettings(song, viewModel)
        }
    }
}

@Composable
private fun RowScope.KeySettings(song: Song, viewModel: LoopViewModel) {
    Setting("Grundton", Track.SYNTH.color, 0.6f) {
        Picker("Grundton", (0..11).toList(), song.root, Tuning::rootName, it, Track.SYNTH.color, viewModel::setRoot)
    }
    Setting("Skala", Track.BASS.color, 0.9f) {
        Picker("Skala", Scale.entries, song.scale, Scale::label, it, Track.BASS.color, viewModel::setScale)
    }
}

@Composable
private fun RowScope.TimeSettings(song: Song, viewModel: LoopViewModel) {
    Setting("Takte", Palette.Accent, 0.9f) {
        Segments("Takte", Song.BAR_OPTIONS, song.bars, Int::toString, it, Palette.Accent, viewModel::setBars)
    }
    Setting("Swing", Palette.Tempo, 1.3f) {
        Segments("Swing", Swing.entries, song.swing, Swing::label, it, Palette.Tempo, viewModel::setSwing)
    }
}

@Composable
private fun RowScope.TempoSetting(bpm: Int, onChange: (Int) -> Unit, weight: Float) {
    val haptic = LocalHapticFeedback.current
    Setting("Tempo: $bpm BPM", Palette.Tempo, weight) { modifier ->
        Slider(
            value = bpm.toFloat(),
            onValueChange = {
                val value = it.roundToInt()
                if (value != bpm) {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onChange(value)
                }
            },
            valueRange = Song.BPM.first.toFloat()..Song.BPM.last.toFloat(),
            modifier = modifier.semantics { contentDescription = "Tempo" },
            colors = SliderDefaults.colors(
                thumbColor = Palette.Tempo,
                activeTrackColor = Palette.Tempo,
                inactiveTrackColor = Palette.TrackInactive
            )
        )
    }
}

@Composable
private fun RowScope.Setting(title: String, accent: Color, weight: Float, content: @Composable (Modifier) -> Unit) {
    Column(Modifier.weight(weight).fillMaxHeight()) {
        Label(title, color = accent, size = 10.sp)
        content(Modifier.weight(1f).fillMaxWidth())
    }
}

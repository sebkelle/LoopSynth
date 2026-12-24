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
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import com.example.loopsynth.music.Tuning
import com.example.loopsynth.ui.theme.Palette
import com.example.loopsynth.ui.theme.color

/** Eine Reihe gleich breiter Felder über die ganze Höhe des Bedienfelds. */
@Composable
private fun PanelRow(content: @Composable RowScope.() -> Unit) = Row(
    modifier = Modifier.fillMaxSize(),
    horizontalArrangement = Arrangement.spacedBy(6.dp),
    content = content
)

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
private fun Modifier.trackButton(track: Track, uiState: LoopUiState, viewModel: LoopViewModel, vararg states: String?): Modifier {
    val isMuted = track in uiState.song.muted
    return tappable(
        longClickLabel = if (isMuted) "Stumm aufheben" else "Stumm schalten",
        onLongClick = { viewModel.toggleMute(track) },
        onClick = { viewModel.select(track) }
    ).describe(
        if (track in Track.MICS) "Aufnahme-Slot ${track.slotNumber}" else track.label,
        if (uiState.selected == track) "ausgewählt" else null,
        *states,
        if (isMuted) "stumm" else null
    )
}

private val Track.slotNumber: Int get() = Track.MICS.indexOf(this) + 1

private fun LoopUiState.labelColor(track: Track): Color = when {
    !isAudible(track) -> Color.Gray
    selected == track -> Color.White
    else -> Color.White.copy(alpha = 0.85f)
}

/** Kleiner runder Knopf in der Ecke einer Kachel; die Fläche zum Tippen ist größer als das Symbol. */
@Composable
private fun CornerButton(symbol: String, description: String, fill: Color, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier = modifier.size(34.dp).clip(CircleShape).tappable(onClick = onClick).describe(description),
        contentAlignment = Alignment.Center
    ) {
        Box(Modifier.size(20.dp).background(fill, CircleShape), contentAlignment = Alignment.Center) {
            Label(symbol, color = Color.Black, size = 14.sp, weight = FontWeight.ExtraBold)
        }
    }
}

@Composable
internal fun TrackPanel(uiState: LoopUiState, viewModel: LoopViewModel) = PanelRow {
    for (track in Track.INSTRUMENTS) {
        val isMuted = track in uiState.song.muted
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .trackTile(track, uiState)
                .trackButton(track, uiState, viewModel),
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Label(track.symbol, size = 18.sp)
                Label(track.label, color = uiState.labelColor(track), size = 10.sp)
            }
            if (isMuted) {
                Label("🔇", Modifier.align(Alignment.TopEnd).padding(4.dp), size = 10.sp)
            } else {
                if (uiState.selected == track) {
                    CornerButton("+", "${track.label} passend zum Loop erzeugen", track.color, Modifier.align(Alignment.TopStart)) {
                        viewModel.composeTrack(track)
                    }
                }
                if (uiState.visibleNotes.any { it.track == track }) {
                    CornerButton("×", "${track.label} leeren", Palette.Danger, Modifier.align(Alignment.TopEnd)) {
                        viewModel.clearTrack(track)
                    }
                }
            }
        }
    }
}

@Composable
internal fun MicPanel(uiState: LoopUiState, viewModel: LoopViewModel, onRecord: (Track) -> Unit) = PanelRow {
    for (track in Track.MICS) {
        val isMuted = track in uiState.song.muted
        val isRecorded = track in uiState.recorded
        Row(
            modifier = Modifier.weight(1f).fillMaxHeight().trackTile(track, uiState).padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(10.dp))
                    .trackButton(track, uiState, viewModel, if (isRecorded) "aufgenommen" else "leer")
                    .padding(horizontal = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Label(track.label, color = uiState.labelColor(track))
                Label(if (isMuted) "🔇" else if (isRecorded) "✓" else "", Modifier.weight(1f), Palette.Success)
                if (!isMuted && uiState.visibleNotes.any { it.track == track }) {
                    CornerButton("×", "Slot ${track.slotNumber} leeren", Palette.Danger) { viewModel.clearTrack(track) }
                }
            }
            RecordButton(track, uiState.recording == track, onRecord, viewModel::stopRecording)
        }
    }
}

@Composable
private fun RecordButton(track: Track, isRecording: Boolean, onRecord: (Track) -> Unit, onStop: () -> Unit) {
    val shape = RoundedCornerShape(10.dp)
    Box(
        modifier = Modifier
            .width(TouchSize)
            .fillMaxHeight()
            .tile(shape, Palette.Danger.copy(alpha = 0.25f), Palette.Danger.copy(alpha = 0.7f), 1.dp)
            .then(if (isRecording) Modifier.blinking(Palette.Danger) else Modifier)
            .tappable { if (isRecording) onStop() else onRecord(track) }
            .describe(if (isRecording) "Aufnahme stoppen" else "Slot ${track.slotNumber} aufnehmen"),
        contentAlignment = Alignment.Center
    ) { Label(if (isRecording) "⏹" else "●", color = Palette.Danger, size = 13.sp) }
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
internal fun EffectPanel(active: LiveEffect?, onChange: (LiveEffect?) -> Unit) = PanelRow {
    val haptic = LocalHapticFeedback.current
    val currentOnChange by rememberUpdatedState(onChange)
    for (effect in LiveEffect.entries) {
        val isActive = effect == active
        Row(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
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
}

/** Skala, Grundton, Loop-Länge und Swing. */
@Composable
internal fun SongPanel(song: Song, viewModel: LoopViewModel) = Row(
    modifier = Modifier.fillMaxSize(),
    horizontalArrangement = Arrangement.spacedBy(10.dp)
) {
    Setting("Grundton", Track.SYNTH.color, 0.7f) {
        Picker("Grundton", (0..11).toList(), song.root, Tuning::rootName, it, Track.SYNTH.color, viewModel::setRoot)
    }
    Setting("Skala", Track.BASS.color) {
        Picker("Skala", Scale.entries, song.scale, Scale::label, it, Track.BASS.color, viewModel::setScale)
    }
    Setting("Takte", Palette.Accent) {
        Segments("Takte", Song.BAR_OPTIONS, song.bars, Int::toString, it, Palette.Accent, viewModel::setBars)
    }
    Setting("Swing", Palette.Tempo, 1.4f) {
        Segments("Swing", Swing.entries, song.swing, Swing::label, it, Palette.Tempo, viewModel::setSwing)
    }
}

@Composable
private fun RowScope.Setting(title: String, accent: Color, weight: Float = 1f, content: @Composable (Modifier) -> Unit) {
    Column(Modifier.weight(weight).fillMaxHeight()) {
        Label(title, color = accent, size = 9.sp)
        content(Modifier.weight(1f).fillMaxWidth())
    }
}

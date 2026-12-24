package com.example.loopsynth.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.loopsynth.LoopUiState
import com.example.loopsynth.LoopViewModel
import com.example.loopsynth.music.Song
import com.example.loopsynth.music.Track
import com.example.loopsynth.ui.theme.Palette
import com.example.loopsynth.ui.theme.color
import kotlin.math.roundToInt

/** Mischpult: eine Fläche je Spur, deren Füllung die Lautstärke zeigt. */
@Composable
internal fun MixerPanel(uiState: LoopUiState, viewModel: LoopViewModel, isStacked: Boolean) {
    val tracks = Track.INSTRUMENTS + Track.MICS.filter { it in uiState.recorded }
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Label("Ziehen: Lautstärke  ·  Tippen: Solo  ·  Halten: Stumm", color = Color.White.copy(alpha = 0.6f), size = 9.sp)
        for (row in tracks.chunked(if (isStacked) 4 else tracks.size)) {
            Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for (track in row) {
                    MixerTrack(
                        track = track,
                        volume = uiState.song.volume(track),
                        isMuted = track in uiState.song.muted,
                        isSolo = track in uiState.solo,
                        isAudible = uiState.isAudible(track),
                        viewModel = viewModel,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

@Composable
private fun MixerTrack(
    track: Track,
    volume: Float,
    isMuted: Boolean,
    isSolo: Boolean,
    isAudible: Boolean,
    viewModel: LoopViewModel,
    modifier: Modifier
) {
    val shape = RoundedCornerShape(12.dp)
    val percent = (volume * 100).roundToInt()
    val level = volume / Song.MAX_VOLUME
    val fill = if (isAudible) track.color else Color.Gray

    var widthPx by remember { mutableIntStateOf(1) }
    // Ungerundeter Wert, damit auch langsames Ziehen über die 5-%-Schritte kommt
    var dragged by remember { mutableFloatStateOf(0f) }
    val currentVolume by rememberUpdatedState(volume)

    Box(
        modifier = modifier
            .fillMaxHeight()
            .onSizeChanged { widthPx = it.width.coerceAtLeast(1) }
            .clip(shape)
            .background(Palette.Surface)
            .drawBehind {
                drawRect(fill.copy(alpha = if (isAudible) 0.45f else 0.2f), size = Size(size.width * level, size.height))
                // Marke bei 100 %
                val mark = size.width / Song.MAX_VOLUME
                drawLine(Color.White.copy(alpha = 0.35f), Offset(mark, 0f), Offset(mark, size.height), 1.dp.toPx())
            }
            .border(
                if (isSolo) 2.dp else 1.5.dp,
                when {
                    isSolo -> Palette.Solo
                    isAudible -> track.color
                    else -> Color.Gray.copy(alpha = 0.3f)
                },
                shape
            )
            .draggable(
                state = rememberDraggableState { delta ->
                    dragged = (dragged + delta / widthPx * Song.MAX_VOLUME).coerceIn(0f, Song.MAX_VOLUME)
                    viewModel.setVolume(track, dragged)
                },
                orientation = Orientation.Horizontal,
                onDragStarted = { dragged = currentVolume }
            )
            .combinedClickable(
                onClickLabel = if (isSolo) "Solo ausschalten" else "Solo einschalten",
                onLongClickLabel = if (isMuted) "Stumm aufheben" else "Stumm schalten",
                onLongClick = { viewModel.toggleMute(track) },
                onClick = { viewModel.toggleSolo(track) }
            )
            .semantics {
                contentDescription = "${track.label}, Lautstärke"
                stateDescription = listOfNotNull(
                    "$percent Prozent",
                    if (isSolo) "Solo" else null,
                    if (isMuted) "stumm" else null
                ).joinToString(", ")
                progressBarRangeInfo = ProgressBarRangeInfo(volume, 0f..Song.MAX_VOLUME, 29)
                setProgress { viewModel.setVolume(track, it); true }
            },
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Label(
                if (track in Track.MICS) track.label else "${track.symbol} ${track.label}",
                color = if (isAudible) Color.White else Color.Gray,
                size = 11.sp
            )
            Label(
                when {
                    isMuted -> "🔇"
                    isSolo -> "SOLO $percent %"
                    else -> "$percent %"
                },
                color = when {
                    isSolo && !isMuted -> Palette.Solo
                    isAudible -> Color.White
                    else -> Color.Gray
                },
                size = 11.sp,
                weight = FontWeight.ExtraBold
            )
        }
    }
}

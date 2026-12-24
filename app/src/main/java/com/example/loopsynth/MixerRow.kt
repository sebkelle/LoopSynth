package com.example.loopsynth

import androidx.compose.foundation.ExperimentalFoundationApi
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
import androidx.compose.material3.Text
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
import kotlin.math.roundToInt

internal val SoloColor = Color(0xFFFFD740)

/** Mischpult: eine Fläche je Spur, deren Füllung die Lautstärke zeigt. */
@Composable
internal fun MixerRow(
    uiState: LoopUiState,
    onVolumeChange: (Int, Float) -> Unit,
    onToggleSolo: (Int) -> Unit,
    onToggleMute: (Int) -> Unit
) {
    val tracks = Instruments + CustomInstruments.filter { (it.index - 7) in uiState.recordedCustomSlots }
    Column(modifier = Modifier.fillMaxSize()) {
        Text(
            text = "Ziehen: Lautstärke  ·  Tippen: Solo  ·  Halten: Stumm",
            color = Color.White.copy(alpha = 0.6f),
            fontSize = 9.sp,
            lineHeight = 11.sp,
            fontWeight = FontWeight.Bold
        )
        Row(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            tracks.forEach { track ->
                MixerTrack(
                    track = track,
                    volume = uiState.volume(track.index),
                    isMuted = track.index in uiState.mutedInstruments,
                    isSolo = track.index in uiState.soloInstruments,
                    isAudible = uiState.isAudible(track.index),
                    onVolumeChange = { onVolumeChange(track.index, it) },
                    onToggleSolo = { onToggleSolo(track.index) },
                    onToggleMute = { onToggleMute(track.index) },
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MixerTrack(
    track: InstrumentInfo,
    volume: Float,
    isMuted: Boolean,
    isSolo: Boolean,
    isAudible: Boolean,
    onVolumeChange: (Float) -> Unit,
    onToggleSolo: () -> Unit,
    onToggleMute: () -> Unit,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(12.dp)
    val percent = (volume * 100).roundToInt()
    val level = volume / LoopViewModel.MAX_VOLUME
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
            .background(Color(0xFF161C27))
            .drawBehind {
                drawRect(fill.copy(alpha = if (isAudible) 0.45f else 0.2f), size = Size(size.width * level, size.height))
                // Marke bei 100 %
                val mark = size.width / LoopViewModel.MAX_VOLUME
                drawLine(Color.White.copy(alpha = 0.35f), Offset(mark, 0f), Offset(mark, size.height), 1.dp.toPx())
            }
            .border(
                if (isSolo) 2.dp else 1.5.dp,
                when {
                    isSolo -> SoloColor
                    isAudible -> track.color
                    else -> Color.Gray.copy(alpha = 0.3f)
                },
                shape
            )
            .draggable(
                state = rememberDraggableState { delta ->
                    dragged = (dragged + delta / widthPx * LoopViewModel.MAX_VOLUME).coerceIn(0f, LoopViewModel.MAX_VOLUME)
                    onVolumeChange(dragged)
                },
                orientation = Orientation.Horizontal,
                onDragStarted = { dragged = currentVolume }
            )
            .combinedClickable(
                onClickLabel = if (isSolo) "Solo ausschalten" else "Solo einschalten",
                onLongClickLabel = if (isMuted) "Stumm aufheben" else "Stumm schalten",
                onLongClick = onToggleMute,
                onClick = onToggleSolo
            )
            .semantics {
                contentDescription = "${track.name}, Lautstärke"
                stateDescription = listOfNotNull(
                    "$percent Prozent",
                    if (isSolo) "Solo" else null,
                    if (isMuted) "stumm" else null
                ).joinToString(", ")
                progressBarRangeInfo = ProgressBarRangeInfo(volume, 0f..LoopViewModel.MAX_VOLUME, 29)
                setProgress { onVolumeChange(it); true }
            },
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = if (track.index >= 7) track.name else "${track.symbol} ${track.name}",
                color = if (isAudible) Color.White else Color.Gray,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1
            )
            Text(
                text = when {
                    isMuted -> "🔇"
                    isSolo -> "SOLO $percent %"
                    else -> "$percent %"
                },
                color = when {
                    isSolo && !isMuted -> SoloColor
                    isAudible -> Color.White
                    else -> Color.Gray
                },
                fontSize = 11.sp,
                fontWeight = FontWeight.ExtraBold,
                maxLines = 1
            )
        }
    }
}

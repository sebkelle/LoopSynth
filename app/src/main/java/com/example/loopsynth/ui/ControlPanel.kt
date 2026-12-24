package com.example.loopsynth.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.loopsynth.LoopUiState
import com.example.loopsynth.LoopViewModel
import com.example.loopsynth.music.Style
import com.example.loopsynth.music.Track
import com.example.loopsynth.ui.theme.Palette
import com.example.loopsynth.ui.theme.color
import kotlinx.coroutines.launch

private enum class Tab(val symbol: String, val label: String, val accent: Color) {
    TRACKS("🎹", "Spuren", Palette.Accent),
    MIX("🎚️", "Mix", Track.SYNTH.color),
    SONG("🎼", "Song", Track.BASS.color),
    EFFECTS("⚡", "Effekte", Palette.Tempo)
}

/**
 * Bedienfeld unter dem Spielfeld: oben Wiedergabe, Tabs und Werkzeuge, darunter der Inhalt des gewählten Tabs.
 *
 * @param isStacked Schmales Hochformat: Tabs und Inhalt verteilen sich auf mehrere Zeilen.
 * @param isLarge Viel Platz wie auf Tablets: höhere Bedienflächen.
 */
@Composable
internal fun ControlPanel(
    uiState: LoopUiState,
    viewModel: LoopViewModel,
    isStacked: Boolean,
    isLarge: Boolean,
    onRecord: (Track) -> Unit,
    onOpenSound: () -> Unit,
    onOpenLibrary: () -> Unit,
    modifier: Modifier = Modifier
) {
    var tab by rememberSaveable { mutableStateOf(Tab.TRACKS) }
    val tabs = @Composable { tabModifier: Modifier ->
        TabRow(tab, uiState.solo.isNotEmpty(), tabModifier) { tab = it }
    }
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = Palette.Panel,
        border = BorderStroke(1.5.dp, Palette.Outline)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                PlayButton(uiState.isPlaying, viewModel::togglePlay)
                if (isStacked) Spacer(Modifier.weight(1f)) else tabs(Modifier.weight(1f).padding(horizontal = 6.dp))
                IconTile("🎛️", "Klang der gewählten Spur einstellen", onClick = onOpenSound)
                IconTile("📂", "Meine Loops: speichern, laden, exportieren", onClick = onOpenLibrary)
                IconTile("↩️", "Rückgängig", enabled = uiState.canUndo, onClick = viewModel::undo)
                GrooveButton(uiState.song.style, viewModel::randomGroove)
                HoldToClearButton(viewModel::clearAll)
            }
            if (isStacked) tabs(Modifier.fillMaxWidth())
            Box(Modifier.fillMaxWidth().height(if (isStacked) 176.dp else if (isLarge) 96.dp else 62.dp)) {
                when (tab) {
                    Tab.TRACKS -> TrackPanel(uiState, viewModel, isStacked, onRecord)
                    Tab.MIX -> MixerPanel(uiState, viewModel, isStacked)
                    Tab.SONG -> SongPanel(uiState.song, viewModel, isStacked)
                    Tab.EFFECTS -> EffectPanel(uiState.effect, viewModel::setEffect, isStacked)
                }
            }
        }
    }
}

@Composable
private fun PlayButton(isPlaying: Boolean, onClick: () -> Unit) {
    val color = if (isPlaying) Palette.Accent else Palette.Danger
    Box(
        modifier = Modifier
            .size(TouchSize)
            .tile(CircleShape, color.copy(alpha = 0.25f), color, 2.dp)
            .tappable(onClick = onClick)
            .describe(if (isPlaying) "Pause" else "Abspielen"),
        contentAlignment = Alignment.Center
    ) { Label(if (isPlaying) "⏸" else "▶", color = color, size = 18.sp) }
}

@Composable
private fun TabRow(selected: Tab, hasSolo: Boolean, modifier: Modifier, onSelect: (Tab) -> Unit) {
    Row(modifier.height(TouchSize).tile(RoundedCornerShape(14.dp), Color.Transparent, Palette.Outline)) {
        for (tab in Tab.entries) {
            val isSelected = tab == selected
            // Solo lässt andere Spuren schweigen; das soll auch in anderen Tabs auffallen
            val showSolo = tab == Tab.MIX && hasSolo
            val color = if (isSelected) tab.accent else Color.White.copy(alpha = 0.7f)
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .background(
                        when {
                            isSelected -> tab.accent.copy(alpha = 0.3f)
                            showSolo -> Palette.Solo.copy(alpha = 0.35f)
                            else -> Color.Transparent
                        }
                    )
                    .tappable { onSelect(tab) }
                    .describe(
                        tab.label,
                        if (isSelected) "ausgewählt" else null,
                        if (showSolo) "Solo aktiv" else null
                    ),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Label(tab.symbol, size = 15.sp)
                Label(tab.label, color = color, size = 10.sp, weight = FontWeight.ExtraBold)
            }
        }
    }
}

/** 🎲: Tippen zeigt die Stile, langes Drücken würfelt gleich im aktuellen Stil. */
@Composable
private fun GrooveButton(current: Style?, onRoll: (Style) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    val haptic = LocalHapticFeedback.current
    Box {
        Box(
            modifier = Modifier
                .size(TouchSize)
                .tile(RoundedCornerShape(12.dp), Color.White.copy(alpha = 0.12f), Color.White.copy(alpha = 0.3f))
                .tappable(
                    longClickLabel = "Im selben Stil neu würfeln",
                    onLongClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        if (current != null) onRoll(current) else expanded = true
                    },
                    onClick = { expanded = true }
                )
                .describe("Neuen Groove erzeugen, Stil wählen", current?.label),
            contentAlignment = Alignment.Center
        ) { Label("🎲", size = 18.sp) }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            for (style in Style.entries) {
                DropdownMenuItem(
                    text = {
                        Label("${style.symbol} ${style.label}", color = if (style == current) Palette.Accent else Color.White, size = 14.sp)
                    },
                    onClick = {
                        expanded = false
                        onRoll(style)
                    }
                )
            }
        }
    }
}

/** Löscht erst nach kurzem Halten, damit ein Versehen nichts kostet. */
@Composable
private fun HoldToClearButton(onClear: () -> Unit) {
    val progress = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val currentOnClear by rememberUpdatedState(onClear)
    Box(
        modifier = Modifier
            .size(TouchSize)
            .tile(RoundedCornerShape(12.dp), Palette.Danger.copy(alpha = 0.12f), Palette.Danger)
            .pointerInput(Unit) {
                detectTapGestures(
                    onPress = {
                        val hold = scope.launch {
                            progress.animateTo(1f, tween(HOLD_MILLIS, easing = LinearEasing))
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            currentOnClear()
                            progress.snapTo(0f)
                        }
                        tryAwaitRelease()
                        hold.cancel()
                        scope.launch { progress.animateTo(0f, tween(80)) }
                    }
                )
            }
            .describe("Alles löschen, gedrückt halten")
            .semantics { onClick(label = "Alles löschen") { currentOnClear(); true } }
            .drawBehind {
                if (progress.value == 0f) return@drawBehind
                drawRect(Palette.Danger.copy(alpha = 0.35f * progress.value))
                val inset = 4.5.dp.toPx()
                drawArc(
                    color = Palette.Danger,
                    startAngle = -90f,
                    sweepAngle = 360f * progress.value,
                    useCenter = false,
                    topLeft = Offset(inset, inset),
                    size = Size(size.width - 2 * inset, size.height - 2 * inset),
                    style = Stroke(3.dp.toPx(), cap = StrokeCap.Round)
                )
            },
        contentAlignment = Alignment.Center
    ) { Label("🗑", color = Palette.Danger, size = 18.sp) }
}

private const val HOLD_MILLIS = 600

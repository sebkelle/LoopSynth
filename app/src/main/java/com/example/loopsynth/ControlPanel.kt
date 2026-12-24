package com.example.loopsynth

import android.os.SystemClock
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/** Markiert ein Element für TalkBack als Button mit Beschreibung und optionalem Zustand. */
private fun Modifier.a11yButton(description: String, stateDesc: String? = null): Modifier =
    semantics {
        contentDescription = description
        role = Role.Button
        if (stateDesc != null) stateDescription = stateDesc
    }

data class InstrumentInfo(
    val index: Int,
    val name: String,
    val symbol: String,
    val color: Color
)

/**
 * Die 7 Musikinstrumente mit zugehörigen Emojis/Symbolen und Farben (0 bis 6).
 */
val Instruments = listOf(
    InstrumentInfo(0, "Kick", "🥁", InstrumentNeonColors[0]),
    InstrumentInfo(1, "Snare", "👏", InstrumentNeonColors[1]),
    InstrumentInfo(2, "Hi-Hat", "✨", InstrumentNeonColors[2]),
    InstrumentInfo(3, "Bass", "🎸", InstrumentNeonColors[3]),
    InstrumentInfo(4, "Synth", "🎹", InstrumentNeonColors[4]),
    InstrumentInfo(5, "Marimba", "🪵", InstrumentNeonColors[5]),
    InstrumentInfo(6, "Pad", "🚀", InstrumentNeonColors[6])
)

/**
 * Die 4 Custom-Mikrofon-Slots (7 bis 10) mit zugehörigen Farben.
 */
val CustomInstruments = listOf(
    InstrumentInfo(7, "🎙️ 1", "🎙️", InstrumentNeonColors[7]),
    InstrumentInfo(8, "🎙️ 2", "🎙️", InstrumentNeonColors[8]),
    InstrumentInfo(9, "🎙️ 3", "🎙️", InstrumentNeonColors[9]),
    InstrumentInfo(10, "🎙️ 4", "🎙️", InstrumentNeonColors[10])
)

data class DjPadInfo(
    val index: Int,
    val name: String,
    val symbol: String,
    val color: Color
)

/**
 * Die 3 Live-DJ-Performance-Pads.
 */
val DjPads = listOf(
    DjPadInfo(0, "Stutter", "❄️", Color(0xFF00E5FF)),
    DjPadInfo(1, "Unterwasser", "🌊", Color(0xFF2979FF)),
    DjPadInfo(2, "Tape-Stop", "⏪", Color(0xFFFF6E40))
)

/**
 * Kompaktes Bedienfeld für LoopSynth (128.dp Gesamthöhe, kein horizontales Scrollen).
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ControlPanel(
    uiState: LoopUiState,
    selectedInstrument: Int,
    onSelectInstrument: (Int) -> Unit,
    onTogglePlay: () -> Unit,
    onBpmChange: (Int) -> Unit,
    onGeneratePresetPattern: (Int) -> Unit,
    onClearAll: () -> Unit,
    modifier: Modifier = Modifier,
    onUndo: () -> Unit = {},
    onGenerateRandomGroove: () -> Unit = {},
    onToggleMute: (Int) -> Unit = {},
    onRecordSlot: (Int) -> Unit = {},
    onStopRecordingEarly: () -> Unit = {},
    onClearInstrument: (Int) -> Unit = {},
    onOpenSynthEditor: () -> Unit = {},
    activeDjEffect: Int? = uiState.activeDjEffect,
    onDjEffectChange: (Int?) -> Unit = {},
    onScaleModeChange: (Int) -> Unit = {},
    onBarsChange: (Int) -> Unit = {},
    onSwingChange: (Int) -> Unit = {},
    onOpenLibrary: () -> Unit = {},
    onVolumeChange: (Int, Float) -> Unit = { _, _ -> },
    onToggleSolo: (Int) -> Unit = {}
) {
    // 0 = Instrumente, 1 = Mikrofon-Slots, 2 = DJ-Pads, 3 = Musik (Skala, Takte, Swing), 4 = Mischpult
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }

    LaunchedEffect(selectedInstrument) {
        if (selectedInstrument in 7..10) {
            if (selectedTab == 0) selectedTab = 1
        }
    }

    val haptic = LocalHapticFeedback.current

    val infiniteTransition = rememberInfiniteTransition(label = "recPulse")
    val recAlpha by infiniteTransition.animateFloat(
        initialValue = 0.3f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(500, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "recAlpha"
    )

    Surface(
        modifier = modifier
            .height(128.dp)
            .fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = Color(0xF00D111A),
        border = androidx.compose.foundation.BorderStroke(1.5.dp, Color(0xFF2A364F)),
        shadowElevation = 8.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            // Obere Zeile (Hauptsteuerung)
            BoxWithConstraints {
                // Je weniger Platz, desto weniger Beschriftungen und Knöpfe, damit der Tempo-Regler bedienbar bleibt
                val isCompact = maxWidth < 795.dp
                val isNarrow = maxWidth < 700.dp
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // 1. Play / Pause Button (Groß & Farbig, 44.dp)
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(
                                if (uiState.isPlaying) Color(0xFF00E5FF).copy(alpha = 0.25f)
                                else Color(0xFFFF5252).copy(alpha = 0.25f)
                            )
                            .border(
                                2.dp,
                                if (uiState.isPlaying) Color(0xFF00E5FF) else Color(0xFFFF5252),
                                CircleShape
                            )
                            .clickable { onTogglePlay() }
                            .a11yButton(if (uiState.isPlaying) "Pause" else "Abspielen"),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (uiState.isPlaying) "⏸" else "▶",
                            color = if (uiState.isPlaying) Color(0xFF00E5FF) else Color(0xFFFF5252),
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    // 5. Tempo-Regler (BPM-Slider)
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .padding(horizontal = 2.dp)
                    ) {
                        Text(
                            text = "${uiState.bpm} BPM",
                            color = Color(0xFFFFD740),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.ExtraBold
                        )

                        Slider(
                            value = uiState.bpm.toFloat(),
                            onValueChange = { onBpmChange(it.roundToInt()) },
                            valueRange = LoopViewModel.MIN_BPM.toFloat()..LoopViewModel.MAX_BPM.toFloat(),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(32.dp)
                                .semantics { contentDescription = "Tempo" },
                            colors = SliderDefaults.colors(
                                thumbColor = Color(0xFFFFD740),
                                activeTrackColor = Color(0xFFFFD740),
                                inactiveTrackColor = Color(0xFF263248)
                            )
                        )
                    }

                    // 4. Tab-Umschalter (Instrumente | Meine Töne | FX) als segmentierte Auswahl
                    Row(
                        modifier = Modifier
                            .height(48.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .border(1.5.dp, Color(0xFF2A364F), RoundedCornerShape(14.dp))
                    ) {
                        val tabs = listOf(
                            Triple("🎹" to "Inst.", Color(0xFF00E5FF), "Instrumente"),
                            Triple("🎙️" to "Töne", Color(0xFFAEEA00), "Meine Töne"),
                            Triple("⚡" to "FX", Color(0xFFFFD54F), "Effekt-Pads"),
                            Triple("🎼" to "Musik", Color(0xFFB388FF), "Skala, Takte und Swing"),
                            Triple("🎚️" to "Mix", Color(0xFF69F0AE), "Lautstärke und Solo")
                        )
                        tabs.forEachIndexed { i, (label, accent, desc) ->
                            val selected = selectedTab == i
                            // Solo lässt andere Spuren schweigen; das soll auch in anderen Tabs auffallen
                            val hasSolo = i == 4 && uiState.soloInstruments.isNotEmpty()
                            Box(
                                modifier = Modifier
                                    .fillMaxHeight()
                                    .widthIn(min = if (isNarrow) 44.dp else 48.dp)
                                    .background(
                                        when {
                                            selected -> accent.copy(alpha = 0.3f)
                                            hasSolo -> SoloColor.copy(alpha = 0.35f)
                                            else -> Color.Transparent
                                        }
                                    )
                                    .clickable {
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        selectedTab = i
                                    }
                                    .a11yButton(
                                        desc,
                                        stateDesc = listOfNotNull(
                                            if (selected) "ausgewählt" else null,
                                            if (hasSolo) "Solo aktiv" else null
                                        ).joinToString(", ").ifEmpty { null }
                                    )
                                    .padding(horizontal = 8.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    // Nur der aktive Tab zeigt Text, damit der Tempo-Regler Platz behält
                                    text = if (selected && !isCompact) "${label.first} ${label.second}" else label.first,
                                    color = if (selected) accent else Color.White.copy(alpha = 0.7f),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    maxLines = 1
                                )
                            }
                        }
                    }


                    // Trenner Transport | Bearbeiten
                    if (!isNarrow) Spacer(modifier = Modifier.width(6.dp))

                    if (!isNarrow) {
                        // 4b. Sound-Editor Button (🎛️ Sound)
                        Box(
                            modifier = Modifier
                                .height(48.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(Color(0xFFB0BEC5).copy(alpha = 0.25f))
                                .border(
                                    1.5.dp,
                                    Color(0xFFB0BEC5),
                                    RoundedCornerShape(14.dp)
                                )
                                .clickable { onOpenSynthEditor() }
                                .a11yButton("Sound-Editor öffnen")
                                .widthIn(min = 48.dp)
                                .padding(horizontal = 6.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = if (isCompact) "🎛️" else "🎛️ Sound",
                                color = Color(0xFFB0BEC5),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                        }

                        // 4c. Bibliothek (📂, 48.dp)
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color(0xFFB0BEC5).copy(alpha = 0.25f))
                                .border(1.5.dp, Color(0xFFB0BEC5), RoundedCornerShape(12.dp))
                                .clickable { onOpenLibrary() }
                                .a11yButton("Meine Loops: speichern, laden, exportieren"),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(text = "📂", fontSize = 16.sp)
                        }
                    }

                    // 2. Undo-Button (↩️, 48.dp)
                    val canUndo = uiState.canUndo
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(
                                if (canUndo) Color(0xFFB0BEC5).copy(alpha = 0.25f)
                                else Color.White.copy(alpha = 0.05f)
                            )
                            .border(
                                1.5.dp,
                                if (canUndo) Color(0xFFB0BEC5) else Color.White.copy(alpha = 0.15f),
                                RoundedCornerShape(12.dp)
                            )
                            .clickable(enabled = canUndo) { onUndo() }
                            .a11yButton("Rückgängig"),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "↩️",
                            color = if (canUndo) Color(0xFFB0BEC5) else Color.White.copy(alpha = 0.3f),
                            fontSize = 16.sp
                        )
                    }

                    if (!isNarrow) {
                        // 3. Random-Groove Button (🎲, 48.dp)
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color(0xFFB0BEC5).copy(alpha = 0.25f))
                                .border(
                                    1.5.dp,
                                    Color(0xFFB0BEC5),
                                    RoundedCornerShape(12.dp)
                                )
                                .clickable {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    onGenerateRandomGroove()
                                }
                                .a11yButton("Zufälligen Groove erzeugen"),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "🎲",
                                fontSize = 16.sp
                            )
                        }
                    } else {
                        MoreMenu(onOpenSynthEditor, onOpenLibrary, onGenerateRandomGroove)
                    }

                    // 6. Löschen-Button (🗑️, Hold-to-Clear, 48.dp)
                    HoldToClearResetPill(
                        onClearAll = onClearAll,
                        modifier = Modifier.size(48.dp)
                    )
                }
            }

            // Untere Zeile (DJ Performance Pads ODER Sound-Auswahl)
            if (selectedTab == 4) {
                MixerRow(uiState, onVolumeChange, onToggleSolo, onToggleMute)
            } else if (selectedTab == 3) {
                MusicSettingsRow(uiState, onScaleModeChange, onBarsChange, onSwingChange)
            } else if (selectedTab == 2) {
                // 3 große DJ-Performance-Pads (gleichmäßig über die volle Breite verteilt, mind. 52.dp hoch)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 52.dp)
                        .fillMaxHeight(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    DjPads.forEach { pad ->
                        val isActive = (activeDjEffect == pad.index)

                        val padBg = if (isActive) {
                            pad.color.copy(alpha = 0.55f)
                        } else {
                            pad.color.copy(alpha = 0.18f)
                        }

                        val padBorder = if (isActive) {
                            Color.White
                        } else {
                            pad.color.copy(alpha = 0.7f)
                        }

                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .clip(RoundedCornerShape(14.dp))
                                .background(padBg)
                                .border(
                                    width = if (isActive) 2.5.dp else 1.5.dp,
                                    color = padBorder,
                                    shape = RoundedCornerShape(14.dp)
                                )
                                .pointerInput(pad.index, onDjEffectChange) {
                                    awaitEachGesture {
                                        awaitFirstDown(requireUnconsumed = false)
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        onDjEffectChange(pad.index)

                                        waitForUpOrCancellation()
                                        onDjEffectChange(null)
                                    }
                                }
                                .a11yButton("${pad.name}-Effekt, gedrückt halten", stateDesc = if (isActive) "aktiv" else null),
                            contentAlignment = Alignment.Center
                        ) {
                            if (isActive) {
                                Canvas(modifier = Modifier.fillMaxSize()) {
                                    drawRect(
                                        color = pad.color.copy(alpha = 0.4f)
                                    )
                                }
                            }

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = pad.symbol,
                                    fontSize = 20.sp
                                )
                                Text(
                                    text = pad.name,
                                    color = if (isActive) Color.White else Color.White.copy(alpha = 0.95f),
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            } else if (selectedTab == 1) {
                // 4 Custom-Mikrofon-Slots (🎙️ 1 bis 🎙️ 4)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .fillMaxHeight(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CustomInstruments.forEach { inst ->
                        val slotIndex = inst.index - 7
                        val isSelected = (selectedInstrument == inst.index)
                        val isMuted = uiState.mutedInstruments.contains(inst.index)
                        val isSilent = !uiState.isAudible(inst.index)
                        val isRecording = (uiState.recordingSlotIndex == slotIndex)
                        val isRecorded = uiState.recordedCustomSlots.contains(slotIndex)
                        val hasActiveNotes = uiState.orbs.any { it.instrumentType == inst.index }

                        val bg = when {
                            isSilent -> Color(0xFF121620).copy(alpha = 0.6f)
                            isSelected -> inst.color.copy(alpha = 0.35f)
                            else -> Color(0xFF161C27)
                        }
                        val borderColor = when {
                            isSilent -> Color.Gray.copy(alpha = 0.3f)
                            isSelected -> Color.White
                            else -> inst.color
                        }

                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .clip(RoundedCornerShape(14.dp))
                                .background(bg)
                                .border(if (isSelected) 2.dp else 1.5.dp, borderColor, RoundedCornerShape(14.dp))
                                .padding(3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            // Links: Auswahl / Name / Farbe / Checkmark / Clear-Button
                            Row(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(
                                        if (isSelected) inst.color.copy(alpha = 0.4f)
                                        else Color.White.copy(alpha = 0.05f)
                                    )
                                    .combinedClickable(
                                        onClick = { onSelectInstrument(inst.index) },
                                        onLongClick = { onToggleMute(inst.index) },
                                        onLongClickLabel = if (isMuted) "Stumm aufheben" else "Stumm schalten"
                                    )
                                    .a11yButton(
                                        "Aufnahme-Slot ${slotIndex + 1}",
                                        stateDesc = listOfNotNull(
                                            if (isSelected) "ausgewählt" else null,
                                            if (isRecorded) "aufgenommen" else "leer",
                                            if (isMuted) "stumm" else null
                                        ).joinToString(", ")
                                    )
                                    .padding(horizontal = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        text = inst.name,
                                        color = when {
                                            isSilent -> Color.Gray
                                            isSelected -> Color.White
                                            else -> Color.White.copy(alpha = 0.9f)
                                        },
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        maxLines = 1
                                    )

                                    if (isRecorded && !isMuted) {
                                        Box(
                                            modifier = Modifier
                                                .size(16.dp)
                                                .clip(CircleShape)
                                                .background(Color(0xFF00E676)),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                text = "✓",
                                                color = Color(0xFF080B12),
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                    }

                                    if (isMuted) {
                                        Text(text = "🔇", fontSize = 10.sp)
                                    }
                                }

                                // Kleines × zum Leeren der Spur, wenn aktiv
                                if (hasActiveNotes && !isMuted) {
                                    Box(
                                        modifier = Modifier
                                            .size(36.dp)
                                            .clip(CircleShape)
                                            .clickable { onClearInstrument(inst.index) }
                                            .a11yButton("Slot ${slotIndex + 1} leeren"),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(22.dp)
                                                .clip(CircleShape)
                                                .background(Color(0xFFFF5252).copy(alpha = 0.3f)),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                text = "×",
                                                color = Color(0xFFFF5252),
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                    }
                                }
                            }

                            // Rechts: Klarer roter Aufnahme-Knopf (●)
                            val recBg = if (isRecording) {
                                Color(0xFFFF1744).copy(alpha = 0.4f + 0.6f * recAlpha)
                            } else {
                                Color(0xFFFF1744).copy(alpha = 0.25f)
                            }
                            val recBorderColor = if (isRecording) Color(0xFFFF5252) else Color(0xFFFF1744).copy(alpha = 0.7f)

                            Box(
                                modifier = Modifier
                                    .width(48.dp)
                                    .fillMaxHeight()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(recBg)
                                    .border(1.dp, recBorderColor, RoundedCornerShape(10.dp))
                                    .clickable {
                                        if (isRecording) {
                                            onStopRecordingEarly()
                                        } else {
                                            onRecordSlot(slotIndex)
                                        }
                                    }
                                    .a11yButton(
                                        if (isRecording) "Aufnahme stoppen" else "Slot ${slotIndex + 1} aufnehmen"
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = if (isRecording) "⏹" else "●",
                                    color = Color(0xFFFF5252),
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            } else {
                // 7 Standard-Instrumente gleichmäßig über die Breite
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .fillMaxHeight(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Instruments.forEach { inst ->
                        val isSelected = (selectedInstrument == inst.index)
                        val isMuted = uiState.mutedInstruments.contains(inst.index)
                        val isSilent = !uiState.isAudible(inst.index)
                        val hasActiveNotes = uiState.orbs.any { it.instrumentType == inst.index }

                        val bg = when {
                            isSilent -> Color(0xFF121620).copy(alpha = 0.6f)
                            isSelected -> inst.color.copy(alpha = 0.35f)
                            else -> Color(0xFF161C27)
                        }
                        val borderColor = when {
                            isSilent -> Color.Gray.copy(alpha = 0.3f)
                            isSelected -> Color.White
                            else -> inst.color
                        }

                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .clip(RoundedCornerShape(12.dp))
                                .background(bg)
                                .border(if (isSelected) 2.dp else 1.5.dp, borderColor, RoundedCornerShape(12.dp))
                                .combinedClickable(
                                    onClick = { onSelectInstrument(inst.index) },
                                    onLongClick = { onToggleMute(inst.index) },
                                    onLongClickLabel = if (isMuted) "Stumm aufheben" else "Stumm schalten"
                                )
                                .a11yButton(
                                    inst.name,
                                    stateDesc = listOfNotNull(
                                        if (isSelected) "ausgewählt" else null,
                                        if (isMuted) "stumm" else null
                                    ).joinToString(", ").ifEmpty { null }
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center,
                                modifier = Modifier.padding(vertical = 2.dp)
                            ) {
                                Text(
                                    text = inst.symbol,
                                    fontSize = 18.sp,
                                    color = if (isSilent) Color.Gray else Color.Unspecified
                                )
                                Text(
                                    text = inst.name,
                                    color = when {
                                        isSilent -> Color.Gray.copy(alpha = 0.6f)
                                        isSelected -> Color.White
                                        else -> Color.White.copy(alpha = 0.85f)
                                    },
                                    fontSize = 10.sp,
                                    fontWeight = if (isSelected) FontWeight.ExtraBold else FontWeight.Bold,
                                    maxLines = 1
                                )
                            }

                            if (isSelected && !isMuted) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.TopStart)
                                        .size(34.dp)
                                        .clip(CircleShape)
                                        .clickable { onGeneratePresetPattern(inst.index) }
                                        .a11yButton("${inst.name}-Pattern erzeugen"),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(20.dp)
                                            .clip(CircleShape)
                                            .background(inst.color),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = "+",
                                            color = Color.Black,
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            textAlign = TextAlign.Center
                                        )
                                    }
                                }
                            }

                            if (hasActiveNotes && !isMuted) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .size(34.dp)
                                        .clip(CircleShape)
                                        .clickable { onClearInstrument(inst.index) }
                                        .a11yButton("${inst.name} leeren"),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(20.dp)
                                            .clip(CircleShape)
                                            .background(Color(0xFFFF5252)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = "×",
                                            color = Color.White,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Bold,
                                            textAlign = TextAlign.Center
                                        )
                                    }
                                }
                            } else if (isMuted) {
                                Text(
                                    text = "🔇",
                                    fontSize = 10.sp,
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .padding(2.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Skala, Loop-Länge und Swing als drei Auswahlgruppen. */
@Composable
private fun MusicSettingsRow(
    uiState: LoopUiState,
    onScaleModeChange: (Int) -> Unit,
    onBarsChange: (Int) -> Unit,
    onSwingChange: (Int) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxSize(),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        ChoiceGroup("Skala", Tuning.SCALE_NAMES, uiState.scaleMode, Color(0xFFB388FF), Modifier.weight(1f), onScaleModeChange)
        ChoiceGroup(
            title = "Takte",
            options = LoopViewModel.BAR_OPTIONS.map { it.toString() },
            selectedIndex = LoopViewModel.BAR_OPTIONS.indexOf(uiState.bars),
            accent = Color(0xFF00E5FF),
            modifier = Modifier.weight(1f)
        ) { onBarsChange(LoopViewModel.BAR_OPTIONS[it]) }
        ChoiceGroup("Swing", listOf("Aus", "Leicht", "Stark"), uiState.swing, Color(0xFFFFD740), Modifier.weight(1f), onSwingChange)
    }
}

@Composable
private fun ChoiceGroup(
    title: String,
    options: List<String>,
    selectedIndex: Int,
    accent: Color,
    modifier: Modifier = Modifier,
    onSelect: (Int) -> Unit
) {
    val haptic = LocalHapticFeedback.current
    Column(modifier = modifier.fillMaxHeight()) {
        Text(text = title, color = accent, fontSize = 9.sp, lineHeight = 11.sp, fontWeight = FontWeight.Bold)
        Row(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .border(1.5.dp, accent.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
        ) {
            options.forEachIndexed { i, option ->
                val selected = i == selectedIndex
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .background(if (selected) accent.copy(alpha = 0.35f) else Color.Transparent)
                        .clickable {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            onSelect(i)
                        }
                        .a11yButton("$title $option", stateDesc = if (selected) "ausgewählt" else null),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = option,
                        color = if (selected) Color.White else Color.White.copy(alpha = 0.7f),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

/** Takt-Auswahl am rechten Rand des Spielfelds; der gerade gespielte Takt ist gefüllt. */
@Composable
fun BarSelector(
    bars: Int,
    viewBar: Int,
    playBar: Int?,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = Color(0xFF00E5FF)
    Column(modifier = modifier.width(34.dp)) {
        repeat(bars) { bar ->
            val selected = bar == viewBar
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .padding(2.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (bar == playBar) accent.copy(alpha = 0.4f) else Color(0xE60D111A))
                    .border(if (selected) 2.dp else 1.dp, if (selected) Color.White else accent.copy(alpha = 0.4f), RoundedCornerShape(10.dp))
                    .clickable { onSelect(bar) }
                    .a11yButton("Takt ${bar + 1}", stateDesc = if (selected) "ausgewählt" else null),
                contentAlignment = Alignment.Center
            ) {
                Text("${bar + 1}", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold)
            }
        }
    }
}

/** Ersetzt auf schmalen Displays mehrere Knöpfe. */
@Composable
private fun MoreMenu(onOpenSynthEditor: () -> Unit, onOpenLibrary: () -> Unit, onGenerateRandomGroove: () -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(Color(0xFFB0BEC5).copy(alpha = 0.25f))
                .border(1.5.dp, Color(0xFFB0BEC5), RoundedCornerShape(12.dp))
                .clickable { expanded = true }
                .a11yButton("Weitere Funktionen"),
            contentAlignment = Alignment.Center
        ) {
            Text(text = "⋮", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            containerColor = Color(0xFF1B2333)
        ) {
            listOf(
                "🎛️ Sound-Editor" to onOpenSynthEditor,
                "📂 Meine Loops" to onOpenLibrary,
                "🎲 Zufalls-Groove" to onGenerateRandomGroove
            ).forEach { (label, action) ->
                DropdownMenuItem(
                    text = { Text(label, color = Color.White, fontSize = 14.sp) },
                    onClick = {
                        expanded = false
                        action()
                    }
                )
            }
        }
    }
}

@Composable
private fun HoldToClearResetPill(
    onClearAll: () -> Unit,
    modifier: Modifier = Modifier
) {
    var holdProgress by remember { mutableFloatStateOf(0f) }
    var isHolding by remember { mutableStateOf(false) }
    val haptic = LocalHapticFeedback.current

    LaunchedEffect(isHolding) {
        if (isHolding) {
            val startTime = SystemClock.elapsedRealtime()
            val holdDuration = 600L
            while (isHolding && holdProgress < 1f) {
                val elapsed = SystemClock.elapsedRealtime() - startTime
                holdProgress = (elapsed.toFloat() / holdDuration).coerceIn(0f, 1f)
                if (holdProgress >= 1f) {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onClearAll()
                    isHolding = false
                    holdProgress = 0f
                    break
                }
                delay(16)
            }
        } else {
            while (holdProgress > 0f) {
                holdProgress = (holdProgress - 0.2f).coerceAtLeast(0f)
                delay(16)
            }
        }
    }

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0xFF2C1417))
            .border(1.5.dp, Color(0xFFFF5252), RoundedCornerShape(12.dp))
            .pointerInput(Unit) {
                detectTapGestures(
                    onPress = {
                        isHolding = true
                        tryAwaitRelease()
                        isHolding = false
                    }
                )
            }
            .semantics {
                role = Role.Button
                contentDescription = "Alles löschen, gedrückt halten"
                onClick(label = "Alles löschen") { onClearAll(); true }
            },
        contentAlignment = Alignment.Center
    ) {
        if (holdProgress > 0f) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val strokeWidth = 3.dp.toPx()
                val diameter = minOf(size.width, size.height) - strokeWidth * 2
                val topLeftOffset = Offset(
                    (size.width - diameter) / 2f,
                    (size.height - diameter) / 2f
                )

                drawRect(
                    color = Color(0xFFFF5252).copy(alpha = 0.35f * holdProgress)
                )

                drawArc(
                    color = Color(0xFFFF5252),
                    startAngle = -90f,
                    sweepAngle = 360f * holdProgress,
                    useCenter = false,
                    topLeft = topLeftOffset,
                    size = Size(diameter, diameter),
                    style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
                )
            }
        }

        Text(
            text = "🗑",
            fontSize = 18.sp,
            color = Color(0xFFFF5252)
        )
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF080B12)
@Composable
fun ControlPanelPreview() {
    val sampleState = LoopUiState(isPlaying = true, bpm = 120, canUndo = true, scaleMode = 0)
    Box(modifier = Modifier.padding(16.dp)) {
        ControlPanel(
            uiState = sampleState,
            selectedInstrument = 0,
            onSelectInstrument = {},
            onTogglePlay = {},
            onBpmChange = {},
            onGeneratePresetPattern = {},
            onClearAll = {},
            onUndo = {},
            onGenerateRandomGroove = {},
            onToggleMute = {},
            onRecordSlot = {},
            onStopRecordingEarly = {},
            onClearInstrument = {},
            onOpenSynthEditor = {},
            activeDjEffect = null,
            onDjEffectChange = {}
        )
    }
}

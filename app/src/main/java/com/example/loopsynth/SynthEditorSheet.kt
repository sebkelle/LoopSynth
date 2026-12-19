package com.example.loopsynth

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

/**
 * Modernes, dunkles Synthesizer-Editor Dialog/Overlay Sheet (#121722).
 *
 * @param trackName Name der aktuellen Spur (z. B. "🎹 Synth")
 * @param trackColor Akzentfarbe der aktuellen Spur
 * @param activePatch Aktueller DSP-Patch der Spur
 * @param savedPresets Liste aller vom Nutzer gespeicherten Named-Patches
 * @param onPatchChange Callback bei Änderungen an den 6 Reglern
 * @param onPreviewSound Callback zum Abspielen eines Test-Tons (🔊 Vorhören)
 * @param onResetPatch Callback zum Zurücksetzen des Klangs auf Standard (↺)
 * @param onSavePreset Callback zum Speichern des aktuellen Klangs unter einem Namen
 * @param onLoadPreset Callback zum Laden eines gespeicherten Presets
 * @param onDeletePreset Callback zum Löschen eines gespeicherten Presets
 * @param onDismiss Callback zum Schließen des Editors (✕)
 */
@Composable
fun SynthEditorSheet(
    modifier: Modifier = Modifier,
    trackName: String = "🎹 Synth",
    trackColor: Color = Color(0xFF69F0AE),
    activePatch: SynthPatch = SynthPatch(),
    savedPresets: List<Pair<String, SynthPatch>> = emptyList(),
    onPatchChange: (SynthPatch) -> Unit = {},
    onPreviewSound: () -> Unit = {},
    onResetPatch: () -> Unit = {},
    onSavePreset: (String) -> Unit = {},
    onLoadPreset: (SynthPatch) -> Unit = {},
    onDeletePreset: (String) -> Unit = {},
    onDismiss: () -> Unit = {}
) {
    var presetNameText by remember { mutableStateOf("") }
    val pitch = activePatch.pitchOffsetSemitones

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp, bottomStart = 16.dp, bottomEnd = 16.dp))
            .border(
                width = 1.dp,
                color = trackColor.copy(alpha = 0.35f),
                shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp, bottomStart = 16.dp, bottomEnd = 16.dp)
            ),
        color = Color(0xFF121722)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // -----------------------------------------------------------------
            // 1. KOPFZEILE (Spurname/Farbe, Vorhören, Reset, Schließen)
            // -----------------------------------------------------------------
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Spur-Farbindikator & Name
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(14.dp)
                            .clip(CircleShape)
                            .background(trackColor)
                    )
                    Text(
                        text = trackName,
                        color = Color.White,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                // Header-Aktions-Buttons
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Test-Ton Vorhören Button
                    Button(
                        onClick = onPreviewSound,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = trackColor.copy(alpha = 0.22f),
                            contentColor = Color.White
                        ),
                        border = BorderStroke(1.dp, trackColor),
                        shape = RoundedCornerShape(20.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = "🔊 Vorhören",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }

                    // Reset-Button
                    IconButton(
                        onClick = onResetPatch,
                        modifier = Modifier
                            .size(36.dp)
                            .background(Color(0xFF1B2333), CircleShape)
                            .border(1.dp, Color(0xFF2A364F), CircleShape)
                    ) {
                        Text(
                            text = "↺",
                            color = Color.White,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    // Schließen-Button
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .size(36.dp)
                            .background(Color(0xFF1B2333), CircleShape)
                            .border(1.dp, Color(0xFF2A364F), CircleShape)
                    ) {
                        Text(
                            text = "✕",
                            color = Color.White,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            // -----------------------------------------------------------------
            // 2. 6 REGLER (2x3 Grid im Querformat, ideal für Smartphone-Screens)
            // -----------------------------------------------------------------
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Zeile 1: Tonhöhe, Tonlänge, Chorus
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    // 1. Tonhöhe (-12 bis +12 Halbtöne)
                    SynthControlCard(
                        title = "Tonhöhe",
                        icon = "🎵",
                        valueText = if (pitch > 0f) "+${pitch.roundToInt()} st" else "${pitch.roundToInt()} st",
                        value = activePatch.pitchOffsetSemitones,
                        valueRange = -12f..12f,
                        step = 1f,
                        minLabel = "-12",
                        maxLabel = "+12",
                        trackColor = trackColor,
                        onValueChange = { onPatchChange(activePatch.copy(pitchOffsetSemitones = it)) },
                        modifier = Modifier.weight(1f)
                    )

                    // 2. Tonlänge (30% bis 250%)
                    SynthControlCard(
                        title = "Tonlänge",
                        icon = "⏳",
                        valueText = "${(activePatch.lengthMultiplier * 100).roundToInt()}%",
                        value = activePatch.lengthMultiplier,
                        valueRange = 0.3f..2.5f,
                        minLabel = "30%",
                        maxLabel = "250%",
                        trackColor = trackColor,
                        onValueChange = { onPatchChange(activePatch.copy(lengthMultiplier = it)) },
                        modifier = Modifier.weight(1f)
                    )

                    // 3. Chorus / Breite (0% bis 100%)
                    SynthControlCard(
                        title = "Chorus",
                        icon = "🌌",
                        valueText = "${(activePatch.chorus * 100).roundToInt()}%",
                        value = activePatch.chorus,
                        valueRange = 0.0f..1.0f,
                        minLabel = "0%",
                        maxLabel = "100%",
                        trackColor = trackColor,
                        onValueChange = { onPatchChange(activePatch.copy(chorus = it)) },
                        modifier = Modifier.weight(1f)
                    )
                }

                // Zeile 2: Hall, Klangfarbe, Drive
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    // 4. Hall / Echo (0% bis 100%)
                    SynthControlCard(
                        title = "Hall",
                        icon = "🏰",
                        valueText = "${(activePatch.reverb * 100).roundToInt()}%",
                        value = activePatch.reverb,
                        valueRange = 0.0f..1.0f,
                        minLabel = "0%",
                        maxLabel = "100%",
                        trackColor = trackColor,
                        onValueChange = { onPatchChange(activePatch.copy(reverb = it)) },
                        modifier = Modifier.weight(1f)
                    )

                    // 5. Klangfarbe / Filter (0% Warm bis 100% Hell)
                    SynthControlCard(
                        title = "Klangfarbe",
                        icon = "🎛️",
                        valueText = "${(activePatch.brightness * 100).roundToInt()}%",
                        value = activePatch.brightness,
                        valueRange = 0.0f..1.0f,
                        minLabel = "0% (Warm)",
                        maxLabel = "100% (Hell)",
                        trackColor = trackColor,
                        onValueChange = { onPatchChange(activePatch.copy(brightness = it)) },
                        modifier = Modifier.weight(1f)
                    )

                    // 6. Drive / Effekt (0% bis 100%)
                    SynthControlCard(
                        title = "Drive",
                        icon = "⚡",
                        valueText = "${(activePatch.drive * 100).roundToInt()}%",
                        value = activePatch.drive,
                        valueRange = 0.0f..1.0f,
                        minLabel = "0%",
                        maxLabel = "100%",
                        trackColor = trackColor,
                        onValueChange = { onPatchChange(activePatch.copy(drive = it)) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            // -----------------------------------------------------------------
            // 3. SPEICHERN & LADEN LEISTE UNTEN
            // -----------------------------------------------------------------
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFF161D2B), RoundedCornerShape(14.dp))
                    .border(1.dp, Color(0xFF243044), RoundedCornerShape(14.dp))
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Textfeld + Speichern-Button
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = presetNameText,
                        onValueChange = { presetNameText = it },
                        placeholder = {
                            Text(
                                text = "Sound-Name (z.B. Mega Bass)",
                                color = Color(0xFF63748D),
                                fontSize = 12.sp
                            )
                        },
                        singleLine = true,
                        modifier = Modifier
                            .weight(1f)
                            .height(46.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = Color(0xFF1B2333),
                            unfocusedContainerColor = Color(0xFF1B2333),
                            focusedBorderColor = trackColor,
                            unfocusedBorderColor = Color(0xFF2B384F),
                            focusedTextColor = Color.White,
                            unfocusedTextColor = Color.White
                        ),
                        shape = RoundedCornerShape(10.dp)
                    )

                    Button(
                        onClick = {
                            if (presetNameText.isNotBlank()) {
                                onSavePreset(presetNameText.trim())
                                presetNameText = ""
                            }
                        },
                        enabled = presetNameText.isNotBlank(),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = trackColor,
                            disabledContainerColor = trackColor.copy(alpha = 0.25f),
                            contentColor = Color.Black,
                            disabledContentColor = Color.White.copy(alpha = 0.35f)
                        ),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.height(46.dp),
                        contentPadding = PaddingValues(horizontal = 14.dp)
                    ) {
                        Text(
                            text = "💾 Speichern",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                // Horizontale Chip-Leiste mit allen gespeicherten Sounds
                if (savedPresets.isNotEmpty()) {
                    LazyRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        items(savedPresets, key = { it.first }) { (name, patch) ->
                            Surface(
                                color = Color(0xFF1E283A),
                                shape = RoundedCornerShape(16.dp),
                                border = BorderStroke(1.dp, Color(0xFF2E3E5B)),
                                modifier = Modifier.clickable { onLoadPreset(patch) }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = "🎵 $name",
                                        color = Color.White,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Medium
                                    )
                                    Box(
                                        modifier = Modifier
                                            .size(18.dp)
                                            .clip(CircleShape)
                                            .background(Color(0xFF2B3A54))
                                            .clickable { onDeletePreset(name) },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = "×",
                                            color = Color(0xFFCFD8DC),
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold,
                                            textAlign = TextAlign.Center
                                        )
                                    }
                                }
                            }
                        }
                    }
                } else {
                    Text(
                        text = "Keine gespeicherten Sounds vorhanden",
                        color = Color(0xFF55667E),
                        fontSize = 11.sp,
                        fontStyle = FontStyle.Italic,
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                    )
                }
            }
        }
    }
}

/**
 * Einzelne Regler-Karte für das 2x3 Grid.
 */
@Composable
private fun SynthControlCard(
    title: String,
    icon: String,
    valueText: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    minLabel: String,
    maxLabel: String,
    trackColor: Color,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    step: Float = 0f
) {
    Card(
        modifier = modifier,
        colors = CardDefaults.cardColors(containerColor = Color(0xFF171E2B)),
        border = BorderStroke(1.dp, Color(0xFF253147)),
        shape = RoundedCornerShape(12.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(8.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // Karten-Kopfzeile (Icon, Titel, Wert-Badge)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(text = icon, fontSize = 13.sp)
                    Text(
                        text = title,
                        color = Color(0xFFCBD5E1),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Surface(
                    color = trackColor.copy(alpha = 0.18f),
                    shape = RoundedCornerShape(6.dp),
                    border = BorderStroke(1.dp, trackColor.copy(alpha = 0.45f))
                ) {
                    Text(
                        text = valueText,
                        color = trackColor,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(2.dp))

            // Slider
            Slider(
                value = value,
                onValueChange = { newValue ->
                    val finalVal = if (step > 0f) {
                        (newValue / step).roundToInt() * step
                    } else newValue
                    onValueChange(finalVal)
                },
                valueRange = valueRange,
                colors = SliderDefaults.colors(
                    thumbColor = trackColor,
                    activeTrackColor = trackColor,
                    inactiveTrackColor = Color(0xFF28364E)
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(26.dp)
            )

            // Min & Max Beschriftung
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(text = minLabel, color = Color(0xFF64748B), fontSize = 9.sp)
                Text(text = maxLabel, color = Color(0xFF64748B), fontSize = 9.sp)
            }
        }
    }
}

@Preview(name = "Synth Editor Sheet Preview", widthDp = 640, heightDp = 360)
@Composable
private fun SynthEditorSheetPreview() {
    SynthEditorSheet(
        trackName = "🎹 Synth",
        trackColor = Color(0xFF69F0AE),
        activePatch = SynthPatch(
            pitchOffsetSemitones = 2f,
            lengthMultiplier = 1.2f,
            chorus = 0.4f,
            reverb = 0.25f,
            brightness = 0.85f,
            drive = 0.15f
        ),
        savedPresets = listOf(
            "Mega Bass" to SynthPatch(pitchOffsetSemitones = -12f, drive = 0.8f),
            "Robo Stimme" to SynthPatch(chorus = 0.9f, brightness = 1.0f),
            "Soft Pad" to SynthPatch(lengthMultiplier = 2.0f, reverb = 0.6f)
        )
    )
}

package com.example.loopsynth.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.loopsynth.ui.theme.Palette

private val Hints = listOf(
    "👆 Tippen setzt einen Ton, Wischen malt eine Linie",
    "✋ Ziehen verschiebt einen Ton, Antippen ändert die Lautstärke, Doppeltippen löscht ihn",
    "↔️ Kurz halten, dann ziehen: So lange klingt der Ton",
    "🎹 Spuren und eigene Aufnahmen, 🎚️ Lautstärke, 🎼 Tempo und Tonart, ⚡ Effekte findest du unten",
    "🎲 komponiert einen Groove in deinem Stil, ＋ ein einzelnes Instrument dazu",
    "📂 speichert deine Loops und exportiert sie als Audio",
    "🔇 Instrument lange drücken schaltet es stumm"
)

/** Kurze Einführung beim ersten Start. */
@Composable
internal fun Onboarding(onDemo: () -> Unit, onSkip: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.85f))
            .pointerInput(Unit) { detectTapGestures { } }
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically)
    ) {
        Label("Willkommen bei LoopSynth", size = 22.sp)
        for (hint in Hints) Text(hint, color = Color.White.copy(alpha = 0.85f), fontSize = 14.sp)
        Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            FilledButton("▶ Demo-Groove starten", onClick = onDemo)
            FilledButton("Selbst loslegen", color = Palette.Neutral, onClick = onSkip)
        }
    }
}

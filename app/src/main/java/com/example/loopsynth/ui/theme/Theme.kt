package com.example.loopsynth.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable

private val Colors = darkColorScheme(
    primary = Palette.Accent,
    onPrimary = Palette.Background,
    secondary = Palette.Neutral,
    background = Palette.Background,
    onBackground = Palette.Text,
    surface = Palette.Sheet,
    onSurface = Palette.Text,
    onSurfaceVariant = Palette.TextMuted,
    surfaceContainer = Palette.Raised,
    outline = Palette.Outline,
    error = Palette.Danger
)

@Composable
fun LoopSynthTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = Colors, content = content)
}

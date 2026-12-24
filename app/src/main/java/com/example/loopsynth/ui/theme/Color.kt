package com.example.loopsynth.ui.theme

import androidx.compose.ui.graphics.Color
import com.example.loopsynth.music.LiveEffect
import com.example.loopsynth.music.Track

/** Die Farben der App; es gibt nur ein dunkles Design. */
object Palette {
    val Background = Color(0xFF080B12)
    val Panel = Color(0xF00D111A)
    val Sheet = Color(0xFF121722)
    val Surface = Color(0xFF161C27)
    val SurfaceSilent = Color(0x99121620)
    val Raised = Color(0xFF1B2333)
    val Outline = Color(0xFF2A364F)
    val TrackInactive = Color(0xFF28364E)

    val Accent = Color(0xFF00E5FF)
    val Danger = Color(0xFFFF5252)
    val Tempo = Color(0xFFFFD740)
    val Solo = Color(0xFFFFD740)
    val Success = Color(0xFF00E676)
    val Neutral = Color(0xFFB0BEC5)

    val Text = Color.White
    val TextMuted = Color(0xFF8FA3BF)
}

val Track.color: Color get() = Color(argb)
val LiveEffect.color: Color get() = Color(argb)

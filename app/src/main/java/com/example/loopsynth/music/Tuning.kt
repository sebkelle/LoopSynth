package com.example.loopsynth.music

import kotlin.math.pow

/** Zuordnung der Tonlinien zu Frequenzen und Notennamen. */
object Tuning {
    private const val BASE_FREQ_C3 = 130.81f
    private val NOTE_NAMES = listOf("C", "C♯", "D", "E♭", "E", "F", "F♯", "G", "A♭", "A", "B♭", "B")

    fun frequency(scale: Scale, degree: Int): Float = BASE_FREQ_C3 * 2f.pow(scale.semitone(degree) / 12f)

    /** Notennamen der Linien von oben (hoch) nach unten (tief), z. B. "C4". */
    fun noteLabels(scale: Scale, transpose: Int = 0): List<String> = (Song.DEGREES - 1 downTo 0).map { degree ->
        val semitone = scale.semitone(degree) + transpose
        "${NOTE_NAMES[semitone.mod(12)]}${3 + semitone.floorDiv(12)}"
    }
}

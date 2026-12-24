package com.example.loopsynth.music

import kotlin.math.pow

/** Zuordnung der Tonlinien zu Frequenzen und Notennamen. */
object Tuning {
    private const val BASE_FREQ_C3 = 130.81f
    private val NOTE_NAMES = listOf("C", "C♯", "D", "E♭", "E", "F", "F♯", "G", "A♭", "A", "B♭", "B")

    /** Verschiebung durch den Grundton: höchstens eine halbe Oktave, damit alles in guter Lage bleibt. */
    fun rootShift(root: Int): Int = if (root > 6) root - 12 else root

    fun frequency(scale: Scale, root: Int, degree: Int): Float =
        BASE_FREQ_C3 * 2f.pow((scale.semitone(degree) + rootShift(root)) / 12f)

    fun rootName(root: Int): String = NOTE_NAMES[root]

    /** Notennamen der Linien von oben (hoch) nach unten (tief), z. B. "C4". */
    fun noteLabels(scale: Scale, root: Int = 0, transpose: Int = 0): List<String> = (Song.DEGREES - 1 downTo 0).map { degree ->
        val semitone = scale.semitone(degree) + rootShift(root) + transpose
        "${NOTE_NAMES[semitone.mod(12)]}${3 + semitone.floorDiv(12)}"
    }
}

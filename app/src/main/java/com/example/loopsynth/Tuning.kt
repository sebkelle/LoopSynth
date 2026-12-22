package com.example.loopsynth

import kotlin.math.pow
import kotlin.math.roundToInt

/** Zuordnung der 10 Tonlinien des Spielfelds zu Tonstufen und Frequenzen (ohne Android-Abhängigkeiten). */
object Tuning {
    /** Y-Positionen der Tonlinien von oben (hoch) nach unten (tief). */
    val Y_LEVELS = listOf(0.14f, 0.22f, 0.30f, 0.38f, 0.46f, 0.54f, 0.62f, 0.70f, 0.78f, 0.86f)

    val SCALE_NAMES = listOf("Dur", "Moll", "Japan")

    private const val BASE_FREQ_C3 = 130.81f
    private const val LOWEST_PITCH = 0.14f
    private const val PITCH_SPAN = 0.72f

    /** Halbtöne über C3 je Skala: Dur-Pentatonik, Moll-Pentatonik, Hirajoshi (je 2 Oktaven). */
    private val SCALE_SEMITONES = arrayOf(
        intArrayOf(0, 2, 4, 7, 9, 12, 14, 16, 19, 21),
        intArrayOf(0, 3, 5, 7, 10, 12, 15, 17, 19, 22),
        intArrayOf(0, 2, 3, 7, 8, 12, 14, 15, 19, 20),
    )

    private val NOTE_NAMES = listOf("C", "C♯", "D", "E♭", "E", "F", "F♯", "G", "A♭", "A", "B♭", "B")

    /** Tonstufe 0 (tiefste Linie) bis 9 (höchste Linie) für eine normierte Tonhöhe (1 - y). */
    fun degreeForPitch(normalizedPitch: Float): Int =
        ((normalizedPitch - LOWEST_PITCH) / PITCH_SPAN * 9f).roundToInt().coerceIn(0, 9)

    fun yForDegree(degree: Int): Float = Y_LEVELS[9 - degree.coerceIn(0, 9)]

    fun semitones(scaleMode: Int, degree: Int): Int =
        SCALE_SEMITONES[scaleMode.coerceIn(0, 2)][degree.coerceIn(0, 9)]

    fun frequency(scaleMode: Int, normalizedPitch: Float): Float =
        BASE_FREQ_C3 * 2f.pow(semitones(scaleMode, degreeForPitch(normalizedPitch)) / 12f)

    /** Notennamen der Linien von oben nach unten, z. B. "C4". */
    fun noteLabels(scaleMode: Int, transpose: Int = 0): List<String> = (9 downTo 0).map { degree ->
        val semitone = semitones(scaleMode, degree) + transpose
        "${NOTE_NAMES[semitone.mod(12)]}${3 + semitone.floorDiv(12)}"
    }
}

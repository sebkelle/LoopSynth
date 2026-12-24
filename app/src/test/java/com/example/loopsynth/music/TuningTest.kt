package com.example.loopsynth.music

import kotlin.math.log2
import org.junit.Assert.assertEquals
import org.junit.Test

class TuningTest {
    @Test
    fun everyLinePlaysItsExactScaleNote() {
        for (scale in Scale.entries) for (degree in 0..9) {
            val freq = Tuning.frequency(scale, 0, degree)
            val semitones = 12f * log2(freq / 130.81f)
            assertEquals("scale=$scale degree=$degree", scale.semitone(degree).toFloat(), semitones, 0.01f)
        }
    }

    @Test
    fun labelsRunFromHighToLow() {
        assertEquals(listOf("A4", "G4", "E4", "D4", "C4", "A3", "G3", "E3", "D3", "C3"), Tuning.noteLabels(Scale.MAJOR))
        assertEquals("C2", Tuning.noteLabels(Scale.MINOR, transpose = -12).last())
        assertEquals("B2", Tuning.noteLabels(Scale.MAJOR, transpose = -1).last())
    }
}

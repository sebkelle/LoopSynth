package com.example.loopsynth

import kotlin.math.log2
import org.junit.Assert.assertEquals
import org.junit.Test

class TuningTest {
    @Test
    fun everyLinePlaysItsExactScaleNote() {
        for (mode in 0..2) for (degree in 0..9) {
            val freq = Tuning.frequency(mode, 1f - Tuning.yForDegree(degree))
            val semitones = 12f * log2(freq / 130.81f)
            assertEquals("mode=$mode degree=$degree", Tuning.semitones(mode, degree).toFloat(), semitones, 0.01f)
        }
    }

    @Test
    fun labelsRunFromHighToLow() {
        assertEquals(listOf("A4", "G4", "E4", "D4", "C4", "A3", "G3", "E3", "D3", "C3"), Tuning.noteLabels(0))
        assertEquals("C2", Tuning.noteLabels(1, transpose = -12).last())
        assertEquals("B2", Tuning.noteLabels(0, transpose = -1).last())
    }
}

package com.example.loopsynth.ui

import com.example.loopsynth.music.Note
import com.example.loopsynth.music.Track
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HitTest {
    @Test
    fun selectedTrackWins() {
        val own = Note(Track.SYNTH, bar = 0, step = 4, degree = 5)
        val other = Note(Track.KICK, bar = 0, step = 2, degree = 5)
        fun hit(step: Float) = findHitNote(listOf(other, own), Track.SYNTH, 2f, 1f) { abs(it.step - step) }
        assertEquals(own, hit(2.4f))
        assertEquals(other, hit(1.6f))
        assertNull(hit(0.5f))
    }
}

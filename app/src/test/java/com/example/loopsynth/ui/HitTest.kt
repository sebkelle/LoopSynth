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
        fun hit(step: Float) = findHitNote(listOf(other, own), Track.SYNTH) { abs(it.step - step) / if (it == own) 2f else 1f }
        assertEquals(own, hit(2.4f))
        assertEquals(other, hit(1.6f))
        assertNull(hit(0.5f))
    }

    @Test
    fun fastStrokesLeaveNoGaps() {
        assertEquals(listOf(3 to 6), line(2 to 5, 3 to 6))
        assertEquals(listOf(2 to 7), line(2 to 5, 2 to 7))
        assertEquals(listOf(3 to 3, 4 to 5, 5 to 6, 6 to 8), line(2 to 1, 6 to 8).map { it.first to it.second })
        assertEquals(listOf(4 to 5, 3 to 5), line(5 to 5, 3 to 5))
    }
}

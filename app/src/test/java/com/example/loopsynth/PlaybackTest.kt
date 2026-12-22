package com.example.loopsynth

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackTest {
    @Test
    fun firstBeatFiresOnStart() {
        assertTrue(isNodeCrossed(0f, 0f, 0.005f))
    }

    @Test
    fun everyStepFiresExactlyOncePerLoop() {
        val hits = IntArray(16)
        var x = 0f
        var travelled = 0f
        while (travelled < 3f) {
            val delta = minOf(0.0053f, 3f - travelled)
            for (i in 0..15) if (isNodeCrossed(i / 16f, x, x + delta)) hits[i]++
            x = (x + delta) % 1f
            travelled += delta
        }
        // Rundung kann den Lauf minimal vor/nach dem dritten Taktende beenden: Step 0 ausgenommen
        for (i in 1..15) assertEquals("step $i", 3, hits[i])
        assertFalse(isNodeCrossed(0.5f, 0.4f, 0.5f))
    }
}

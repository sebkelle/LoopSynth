package com.example.loopsynth

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackTest {
    @Test
    fun firstBeatFiresOnStart() {
        assertTrue(isNodeCrossed(0f, 0, 0f, 0.005f))
    }

    @Test
    fun everyStepFiresExactlyOncePerLoop() {
        val hits = IntArray(16)
        var x = 0f
        var travelled = 0f
        while (travelled < 3f) {
            val delta = minOf(0.0053f, 3f - travelled)
            for (i in 0..15) if (isNodeCrossed(i / 16f, 0, x, x + delta)) hits[i]++
            x = (x + delta) % 1f
            travelled += delta
        }
        // Rundung kann den Lauf minimal vor/nach dem dritten Taktende beenden: Step 0 ausgenommen
        for (i in 1..15) assertEquals("step $i", 3, hits[i])
        assertFalse(isNodeCrossed(0.5f, 0, 0.4f, 0.5f))
    }

    @Test
    fun barChangePlaysEndOfOldAndStartOfNewBar() {
        fun hit(x: Float, bar: Int) = isNodeCrossed(x, bar, 0.99f, 1.01f, playBar = 0, nextBar = 1)
        assertTrue(hit(0.995f, 0))
        assertTrue(hit(0f, 1))
        assertFalse(hit(0f, 0))
        assertFalse(hit(0.995f, 1))
    }

    @Test
    fun swingDelaysOnlyOffbeatSixteenthsAndIsReversible() {
        for (swing in 0..2) for (step in 0..16) {
            val x = step / 16f
            val time = gridToTime(x, swing)
            val delay = if (step % 2 == 1) (SWING_RATIOS[swing] - 0.5f) / 8f else 0f
            assertEquals(x + delay, time, 1e-5f)
            assertEquals(x, timeToGrid(time, swing), 1e-5f)
        }
    }
}

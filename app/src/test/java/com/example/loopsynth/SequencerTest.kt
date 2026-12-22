package com.example.loopsynth

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SequencerTest {
    private val rate = 44100
    private val block = 256

    private data class Hit(val id: String, val frame: Long)

    private fun note(step: Int, bar: Int = 0, instrument: Int = 0) =
        LoopNode(id = "$bar/$step", x = step / 16f, y = 0.5f, instrumentType = instrument, bar = bar)

    /** Spielt [frames] Samples; [stateAt] liefert den Zustand am jeweiligen Blockanfang. */
    private fun play(frames: Long, sequencer: Sequencer = Sequencer(rate), stateAt: (Long) -> LoopUiState): List<Hit> {
        val hits = mutableListOf<Hit>()
        for (start in 0 until frames step block.toLong()) {
            sequencer.advance(stateAt(start), block) { node, offset ->
                assertTrue(offset in 0 until block)
                hits += Hit(node.id, start + offset)
            }
        }
        return hits.sortedBy { it.frame }
    }

    @Test
    fun everyStepIsSampleAccurateOverManyLoops() {
        for (bpm in listOf(60, 97, 110, 160)) for (swing in 0..2) for (bars in listOf(1, 2, 4)) {
            val nodes = (0 until bars).flatMap { bar -> (0..15).map { note(it, bar) } }
            val state = LoopUiState(nodes = nodes, bpm = bpm, swing = swing, bars = bars)
            val barFrames = 240.0 / bpm * rate
            val hits = play((barFrames * 12).toLong()) { state }

            assertTrue(hits.size >= 12 * 16)
            hits.forEachIndexed { i, hit ->
                val step = i % 16
                val delay = if (step % 2 == 1) (SWING_RATIOS[swing] - 0.5) / 8 else 0.0
                val expected = (i / 16 + step / 16.0 + delay) * barFrames
                assertEquals("${i / 16 % bars}/$step", hit.id)
                assertEquals("bpm=$bpm swing=$swing hit=$i", expected, hit.frame.toDouble(), 1.5)
            }
        }
    }

    @Test
    fun firstBeatPlaysOnTheVeryFirstSample() {
        assertEquals(listOf(Hit("0/0", 0L)), play(block.toLong()) { LoopUiState(nodes = listOf(note(0))) })
    }

    @Test
    fun mutedTracksStaySilent() {
        val state = LoopUiState(nodes = listOf(note(0), note(4, instrument = 1)), mutedInstruments = setOf(0))
        assertEquals(setOf("0/4"), play(rate * 3L) { state }.map { it.id }.toSet())
    }

    @Test
    fun stutterRepeatsOneSixteenthAndThenContinues() {
        val nodes = (0..15).map { note(it) }
        val step = 240.0 / 120 * rate / 16
        val pressed = 0L until (step * 8).toLong()
        val hits = play((step * 12).toLong()) { frame ->
            LoopUiState(nodes = nodes, bpm = 120, activeDjEffect = if (frame in pressed) 0 else null)
        }
        assertEquals(List(8) { "0/0" }, hits.take(8).map { it.id })
        hits.take(8).forEachIndexed { i, hit -> assertEquals(i * step, hit.frame.toDouble(), 1.5) }
        assertTrue(hits.any { it.id == "0/1" })
    }

    @Test
    fun stutterAcrossTheBarLineRepeatsTheNextBarsFirstNote() {
        val sequencer = Sequencer(rate)
        val state = LoopUiState(nodes = listOf(note(0, bar = 1)), bpm = 120, bars = 2)
        // Knapp vor das Ende von Takt 1 spielen (Taktlänge 88200 Frames)
        play(87_040L, sequencer) { state }
        val hits = play(5513L * 4, sequencer) { state.copy(activeDjEffect = 0) }
        assertEquals(List(hits.size) { "1/0" }, hits.map { it.id })
        assertTrue(hits.size in 4..5)
    }

    @Test
    fun tapeStopSlowsDownAndRecovers() {
        val sequencer = Sequencer(rate)
        play(rate.toLong(), sequencer) { LoopUiState(activeDjEffect = 2) }
        assertEquals(0.15f, sequencer.tapeFactor, 0.001f)
        play(block.toLong(), sequencer) { LoopUiState() }
        assertEquals(1f, sequencer.tapeFactor, 0f)
    }

    @Test
    fun shorteningTheLoopWhilePlayingKeepsRunning() {
        val sequencer = Sequencer(rate)
        val nodes = (0..3).map { note(0, it) }
        play(88_200L * 3 + 5000, sequencer) { LoopUiState(nodes = nodes, bpm = 120, bars = 4) }
        assertEquals(3, sequencer.bar)
        val hits = play(88_200L * 2, sequencer) { LoopUiState(nodes = nodes.take(1), bpm = 120, bars = 1) }
        assertEquals(2, hits.size)
        assertEquals(0, sequencer.bar)
    }

    @Test
    fun swingIsReversible() {
        for (swing in 0..2) for (step in 0..16) {
            val x = step / 16.0
            assertEquals(x, timeToGrid(gridToTime(x, swing), swing), 1e-9)
        }
    }
}

package com.example.loopsynth

import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GrooveTest {
    private fun LoopNode.degree() = Tuning.degreeForPitch(1f - y)
    private fun LoopNode.step() = (x * 16).toInt()

    @Test
    fun bassAndMelodyFollowTheChords() {
        for (mode in 0..2) for (bars in LoopViewModel.BAR_OPTIONS) for (seed in 0..199) {
            val random = Random(seed)
            val chords = Groove.chordRoots(mode, bars, random)
            assertEquals(bars * 2, chords.size)
            val nodes = Groove.generate(mode, bars, chords, random)
            fun chord(n: LoopNode) = chords[n.bar * 2 + n.step() / 8]

            nodes.filter { it.instrumentType == 3 }.forEach { assertEquals(chord(it), it.degree() % 5) }

            val melody = nodes.filter { it.instrumentType in 4..5 }.sortedBy { it.bar + it.x }
            assertEquals("ends on root", 0, melody.last().degree() % 5)
            melody.dropLast(1).filter { it.step() % 4 == 0 }.forEach {
                assertTrue(Groove.isChordTone(mode, chord(it), it.degree()))
            }
            assertEquals("no stacked notes", nodes.size, nodes.map { Triple(it.instrumentType, it.bar, it.x) }.toSet().size)
            assertEquals((0 until bars).toSet(), nodes.map { it.bar }.toSet())
        }
    }

    @Test
    fun savedLoopSurvivesRoundTrip() {
        val loop = SavedLoop(Groove.generate(1, 4, Random(1)), 4, 95, 1, 2, setOf(2, 5))
        val restored = LoopStorage.decode(LoopStorage.encode(loop))!!
        fun SavedLoop.withoutIds() = copy(nodes = nodes.map { it.copy(id = "") })
        assertEquals(loop.withoutIds(), restored.withoutIds())

        val empty = SavedLoop(emptyList(), 1, 110, 0, 0, emptySet())
        assertEquals(empty, LoopStorage.decode(LoopStorage.encode(empty)))
        assertNull(LoopStorage.decode("kaputt"))
        assertNull(LoopStorage.decode("v1;1;110;0;0;\n0;abc"))
    }
}

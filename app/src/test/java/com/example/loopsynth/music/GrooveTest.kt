package com.example.loopsynth.music

import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GrooveTest {
    @Test
    fun bassAndMelodyFollowTheChords() {
        for (scale in Scale.entries) for (bars in Song.BAR_OPTIONS) for (seed in 0..199) {
            val random = Random(seed)
            val chords = Groove.chordRoots(scale, bars, random)
            assertEquals(bars * 2, chords.size)
            val nodes = Groove.generate(scale, bars, chords, random)
            fun chord(n: Note) = chords[n.bar * 2 + n.step / 8]

            nodes.filter { it.track == Track.BASS }.forEach { assertEquals(chord(it), it.degree % 5) }

            val melody = nodes.filter { it.track == Track.SYNTH || it.track == Track.MARIMBA }.sortedBy { it.bar * 16 + it.step }
            assertEquals("ends on root", 0, melody.last().degree % 5)
            melody.dropLast(1).filter { it.step % 4 == 0 }.forEach {
                assertTrue(Groove.isChordTone(scale, chord(it), it.degree))
            }
            assertEquals("no stacked notes", nodes.size, nodes.map { Triple(it.track, it.bar, it.step) }.toSet().size)
            assertEquals((0 until bars).toSet(), nodes.map { it.bar }.toSet())
        }
    }
}

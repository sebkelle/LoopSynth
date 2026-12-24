package com.example.loopsynth.music

import kotlin.math.abs
import kotlin.random.Random

/** Erzeugt Grooves aus Drums, Bass und Melodie über einer gemeinsamen Akkordfolge. */
object Groove {
    /** Akkordtöne (Tonstufen 0..4 innerhalb der Oktave) je Skala und Grundton-Stufe. */
    private val CHORDS = listOf(
        mapOf(0 to setOf(0, 2, 3), 1 to setOf(1, 3, 4), 3 to setOf(3, 1), 4 to setOf(4, 0, 2)),
        mapOf(0 to setOf(0, 1, 3), 1 to setOf(1, 3, 4), 2 to setOf(2, 0), 3 to setOf(3, 4, 2), 4 to setOf(4, 2)),
        mapOf(0 to setOf(0, 2, 3), 3 to setOf(3, 1), 4 to setOf(4, 0, 2)),
    )

    private val PROGRESSIONS = listOf(
        listOf(listOf(0, 4, 1, 3), listOf(0, 3, 4, 3), listOf(0, 4, 0, 3)),
        listOf(listOf(0, 1, 4, 3), listOf(0, 4, 2, 3), listOf(0, 2, 1, 4)),
        listOf(listOf(0, 4, 0, 3), listOf(0, 4, 3, 3), listOf(0, 3, 4, 3)),
    )

    private val KICKS = listOf(listOf(0, 4, 8, 12), listOf(0, 3, 8, 11), listOf(0, 6, 8, 12))
    private val MOTIFS = listOf(listOf(0, 2, 4, 6), listOf(0, 3, 6), listOf(0, 2, 5), listOf(0, 3, 4, 6))

    private const val MELODY_LOW = 3
    private const val MELODY_HIGH = 9
    private const val ROOT = 5

    fun isChordTone(scale: Scale, root: Int, degree: Int): Boolean =
        degree % 5 in CHORDS[scale.ordinal].getValue(root)

    /** Grundton-Stufe für jede Takthälfte; die Folge geht immer genau im Loop auf. */
    fun chordRoots(scale: Scale, bars: Int, random: Random): List<Int> {
        val progression = PROGRESSIONS[scale.ordinal].random(random)
        return when (bars) {
            1 -> listOf(progression.first(), progression.last())
            2 -> progression
            else -> List(bars * 2) { progression[it / 2 % progression.size] }
        }
    }

    fun generate(scale: Scale, bars: Int, random: Random = Random.Default): List<Note> =
        generate(scale, bars, chordRoots(scale, bars, random), random)

    internal fun generate(scale: Scale, bars: Int, chords: List<Int>, random: Random): List<Note> {
        val kick = KICKS.random(random)
        return drums(bars, kick, random) + bass(bars, kick, chords, random) + melody(scale, chords, random)
    }

    private fun note(bar: Int, step: Int, degree: Int, track: Track, intensity: Float) =
        Note(track, bar, step, degree, intensity)

    private fun drums(bars: Int, kick: List<Int>, random: Random): List<Note> {
        val eighthHats = random.nextBoolean()
        val fill = random.nextBoolean()
        return (0 until bars).flatMap { bar ->
            val snare = if (fill && bar == bars - 1) listOf(4, 12, 14) else listOf(4, 12)
            val hats = if (eighthHats) (0..14 step 2).toList() else listOf(2, 6, 10, 14)
            kick.map { note(bar, it, 0, Track.KICK, if (it == 0) 1.0f else 0.85f) } +
                snare.map { note(bar, it, 1, Track.SNARE, if (it == 14) 0.5f else 0.85f) } +
                hats.map { note(bar, it, 8, Track.HIHAT, if (it % 4 == 2) 0.75f else 0.5f) }
        }
    }

    /** Bass spielt mit der Kick den Grundton des Akkords, als Auftakt die Oktave. */
    private fun bass(bars: Int, kick: List<Int>, chords: List<Int>, random: Random): List<Note> {
        val pickup = random.nextBoolean()
        return (0 until bars).flatMap { bar ->
            val notes = kick.map { step ->
                note(bar, step, chords[bar * 2 + step / 8], Track.BASS, if (step % 8 == 0) 0.9f else 0.75f)
            }
            if (pickup) notes + note(bar, 14, chords[bar * 2 + 1] + 5, Track.BASS, 0.6f) else notes
        }
    }

    /**
     * Ein Motiv (Rhythmus + Kontur) wandert durch die Akkorde: Auf den Schlägen liegen Akkordtöne,
     * dazwischen Nachbartöne. Der letzte Ton des Loops landet auf dem Grundton.
     */
    private fun melody(scale: Scale, chords: List<Int>, random: Random): List<Note> {
        val track = listOf(Track.SYNTH, Track.MARIMBA).random(random)
        val steps = MOTIFS.random(random)
        val contour = steps.map { listOf(-2, -1, 1, 2).random(random) }
        val start = (4..7).random(random)

        return chords.flatMapIndexed { half, root ->
            var degree = start
            steps.mapIndexed { i, step ->
                if (i > 0) degree = (degree + contour[i]).coerceIn(MELODY_LOW, MELODY_HIGH)
                if (step % 4 == 0) degree = nearestChordTone(scale, root, degree)
                if (half == chords.lastIndex && i == steps.lastIndex) degree = ROOT
                val intensity = if (step == 0) 0.9f else if (step % 4 == 0) 0.8f else 0.65f
                note(half / 2, half % 2 * 8 + step, degree, track, intensity)
            }
        }
    }

    private fun nearestChordTone(scale: Scale, root: Int, degree: Int): Int =
        (MELODY_LOW..MELODY_HIGH).filter { isChordTone(scale, root, it) }.minBy { abs(it - degree) }
}

package com.example.loopsynth.music

import kotlin.math.abs

/**
 * Tonleiter mit den Akkorden, die gut zu ihr passen.
 *
 * @param semitones Halbtöne über dem Grundton.
 * @param chords Akkordtöne als Stufen der Leiter, je Grundstufe; bei Siebenton-Leitern übereinandergestapelte Terzen.
 * @param progressions Vier Grundstufen, die nacheinander gut klingen.
 */
enum class Scale(
    val label: String,
    private val semitones: List<Int>,
    private val chords: Map<Int, List<Int>>?,
    internal val progressions: List<List<Int>>
) {
    MAJOR(
        "Dur", listOf(0, 2, 4, 7, 9),
        mapOf(0 to listOf(0, 2, 3), 1 to listOf(1, 3, 4), 3 to listOf(3, 1), 4 to listOf(4, 0, 2)),
        listOf(listOf(0, 4, 1, 3), listOf(0, 3, 4, 3), listOf(0, 4, 0, 3), listOf(4, 0, 3, 1))
    ),
    MINOR(
        "Moll", listOf(0, 3, 5, 7, 10),
        mapOf(0 to listOf(0, 1, 3), 1 to listOf(1, 3, 4), 2 to listOf(2, 0), 3 to listOf(3, 4, 2), 4 to listOf(4, 2)),
        listOf(listOf(0, 1, 4, 3), listOf(0, 4, 2, 3), listOf(0, 2, 1, 4), listOf(0, 1, 2, 4))
    ),
    JAPANESE(
        "Japan", listOf(0, 2, 3, 7, 8),
        mapOf(0 to listOf(0, 2, 3), 3 to listOf(3, 1), 4 to listOf(4, 0, 2)),
        listOf(listOf(0, 4, 0, 3), listOf(0, 4, 3, 3), listOf(0, 3, 4, 3))
    ),
    BLUES(
        "Blues", listOf(0, 3, 5, 6, 7, 10),
        mapOf(0 to listOf(0, 1, 4), 1 to listOf(1, 4, 5), 2 to listOf(2, 0), 4 to listOf(4, 5, 2), 5 to listOf(5, 2)),
        listOf(listOf(0, 2, 0, 4), listOf(0, 5, 2, 0), listOf(0, 1, 2, 0), listOf(0, 0, 2, 4))
    ),
    MAJOR_7(
        "Dur 7", listOf(0, 2, 4, 5, 7, 9, 11), null,
        listOf(listOf(0, 4, 5, 3), listOf(0, 5, 3, 4), listOf(5, 3, 0, 4), listOf(3, 4, 2, 5), listOf(1, 4, 0, 5))
    ),
    MINOR_7(
        "Moll 7", listOf(0, 2, 3, 5, 7, 8, 10), null,
        listOf(listOf(0, 5, 2, 6), listOf(0, 3, 5, 6), listOf(0, 6, 5, 6), listOf(0, 2, 6, 3), listOf(3, 0, 5, 6))
    ),
    DORIAN(
        "Dorisch", listOf(0, 2, 3, 5, 7, 9, 10), null,
        listOf(listOf(0, 3, 0, 3), listOf(0, 3, 6, 3), listOf(0, 2, 3, 0), listOf(0, 6, 3, 0))
    ),
    ORIENT(
        "Orient", listOf(0, 1, 4, 5, 7, 8, 10), null,
        listOf(listOf(0, 1, 0, 1), listOf(0, 1, 6, 0), listOf(0, 3, 1, 0))
    );

    /** Töne je Oktave. */
    val size: Int get() = semitones.size

    /** Grundstufen, für die es Akkorde gibt. */
    internal val chordRoots: Collection<Int> get() = chords?.keys ?: semitones.indices.toList()

    /** Akkordtöne über der Grundstufe [root], der Grundton zuerst. */
    internal fun chord(root: Int): List<Int> =
        chords?.getValue(root) ?: listOf(root, (root + 2) % size, (root + 4) % size)

    /** Halbtöne über dem tiefsten Grundton. */
    fun semitone(degree: Int): Int = semitones[degree.mod(size)] + 12 * degree.floorDiv(size)

    /** Linie, deren Ton [semitone] am nächsten liegt; zu hohe Töne rücken eine Oktave tiefer. */
    internal fun nearestDegree(semitone: Int): Int {
        val highest = semitone(Song.DEGREES - 1) + 1
        val reachable = if (semitone > highest) semitone - 12 else semitone
        return (0 until Song.DEGREES).minBy { abs(semitone(it) - reachable) }
    }
}

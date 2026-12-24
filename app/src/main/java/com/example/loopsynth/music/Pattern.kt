package com.example.loopsynth.music

/** Einfache Vorlage aus vier Tönen auf den Schlägen, mit der sich eine leere Spur füllen lässt. */
fun simplePattern(track: Track, bar: Int): List<Note> {
    val degrees = when (track) {
        Track.KICK -> listOf(0, 1, 0, 1)
        Track.SNARE -> listOf(1, 2, 1, 2)
        Track.HIHAT -> listOf(9, 7, 8, 7)
        Track.BASS -> listOf(0, 1, 2, 3)
        Track.SYNTH -> listOf(4, 5, 6, 7)
        Track.MARIMBA -> listOf(6, 4, 6, 9)
        Track.PAD -> listOf(4, 5, 8, 7)
        else -> List(4) { 4 }
    }
    return degrees.mapIndexed { beat, degree -> Note(track, bar, beat * 4, degree) }
}

package com.example.loopsynth

import com.example.loopsynth.data.Document
import com.example.loopsynth.data.LibraryLoop
import com.example.loopsynth.data.Preset
import com.example.loopsynth.music.LiveEffect
import com.example.loopsynth.music.Note
import com.example.loopsynth.music.Song
import com.example.loopsynth.music.Sound
import com.example.loopsynth.music.Track

/**
 * Alles, was die Oberfläche zeigt, außer der laufenden Abspielposition (siehe PlaybackDisplay).
 *
 * @param viewBar Angezeigter und bearbeiteter Takt.
 * @param solo Ist die Menge nicht leer, schweigen alle anderen Spuren.
 * @param recorded 🎙️-Spuren mit Aufnahme.
 * @param recording Spur, die gerade aufnimmt.
 * @param library Gespeicherte Loops, neueste zuerst.
 */
data class LoopUiState(
    val document: Document = Document(),
    val canUndo: Boolean = false,
    val isPlaying: Boolean = false,
    val selected: Track = Track.KICK,
    val viewBar: Int = 0,
    val solo: Set<Track> = emptySet(),
    val effect: LiveEffect? = null,
    val recorded: Set<Track> = emptySet(),
    val recording: Track? = null,
    val library: List<LibraryLoop> = emptyList(),
    val presets: List<Preset> = emptyList(),
    val isExporting: Boolean = false
) {
    val song: Song get() = document.song
    val selectedSound: Sound get() = song.sound(selected)

    /** Töne des angezeigten Takts. */
    val visibleNotes: List<Note> get() = song.notes.filter { it.bar == viewBar }

    fun isAudible(track: Track): Boolean = song.isAudible(track, solo)

    val hasAudibleNotes: Boolean get() = song.notes.any { isAudible(it.track) && song.volume(it.track) > 0f }
}

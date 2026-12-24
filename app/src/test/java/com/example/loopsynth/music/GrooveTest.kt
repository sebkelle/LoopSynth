package com.example.loopsynth.music

import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GrooveTest {
    private val Note.position get() = bar * Song.STEPS + step
    private fun Song.of(vararg tracks: Track) = notes.filter { it.track in tracks }

    private fun forEverySong(check: (name: String, song: Song, random: Random) -> Unit) {
        for (scale in Scale.entries) for (bars in Song.BAR_OPTIONS) for (style in Style.entries) for (seed in 0..39) {
            val random = Random(seed)
            check("$scale $bars $style $seed", Groove.generate(Song(scale = scale, bars = bars), style, random), random)
        }
    }

    @Test
    fun groovesAreCompleteAndPlayable() = forEverySong { name, song, _ ->
        assertEquals(name, (0 until song.bars).toSet(), song.notes.map { it.bar }.toSet())
        assertTrue(name, song.of(Track.KICK, Track.SNARE).isNotEmpty() && song.of(Track.HIHAT).isNotEmpty())
        assertTrue(name, song.of(Track.BASS).isNotEmpty() && song.of(Track.SYNTH, Track.MARIMBA).isNotEmpty())
        for (note in song.notes) {
            assertTrue("$name $note", note.degree in 0 until Song.DEGREES && note.step in 0 until Song.STEPS)
            assertTrue("$name $note", note.length in 0..Note.MAX_LENGTH && note.intensity in Note.MIN_INTENSITY..1f)
        }
        val places = song.notes.map { listOf(it.track, it.position, if (it.track.isPolyphonic) it.degree else 0) }
        assertEquals(name, places.size, places.toSet().size)
        assertTrue(name, song.bpm in song.style!!.bpm)
    }

    @Test
    fun melodyFollowsTheChordsAndLeavesRoom() {
        for (scale in Scale.entries) for (seed in 0..99) {
            val style = Style.entries[seed % 4]
            val chords = Groove.chordRoots(scale, style, 4, Random(seed))
            val song = Groove.generate(Song(scale = scale, bars = 4), style, Random(seed))
            assertEquals(chords.size, 8)
            val melody = listOf(Track.SYNTH, Track.MARIMBA).map { song.of(it) }.first { notes -> notes.any { it.intensity > 0.5f } }
            assertTrue("rests", melody.size / 4f <= 7.5f)
            assertEquals("ends at home", 0, melody.maxBy { it.position }.degree % scale.size)
            melody.dropLast(1).filter { it.step % 4 == 0 }.forEach {
                assertTrue(it.degree % scale.size in scale.chord(chords[it.bar * 2 + it.step / 8]))
            }
        }
    }

    @Test
    fun motifsReturn() {
        var repeated = 0
        for (seed in 0..99) {
            val song = Groove.generate(Song(bars = 4), Style.HOUSE, Random(seed))
            val lead = listOf(Track.SYNTH, Track.MARIMBA).map { song.of(it) }.first { notes -> notes.any { it.intensity > 0.5f } }
            fun rhythm(bar: Int) = lead.filter { it.bar == bar }.map { it.step }
            assertEquals("bar 1 and 3 share the rhythm", rhythm(0), rhythm(2))
            if (rhythm(0) == rhythm(1)) repeated++
        }
        assertTrue("but bar 2 usually varies: $repeated", repeated < 50)
    }

    @Test
    fun newTracksFitTheRunningLoop() = forEverySong { name, song, random ->
        val chords = checkNotNull(Groove.chordsOf(song))
        for (track in Track.entries) {
            val notes = Groove.track(song, track, random)
            assertTrue("$name $track", notes.isNotEmpty() && notes.all { it.track == track && it.degree in 0 until Song.DEGREES })
            if (track == Track.PAD) for (note in notes) {
                val rest = Groove.chordsOf(song.withTrack(Track.PAD, emptyList()))!!
                assertTrue("$name $note", note.degree % song.scale.size in song.scale.chord(rest[note.bar * 2 + note.step / 8]))
            }
        }
        assertEquals(song.bars * 2, chords.size)
    }

    @Test
    fun chordsAreHeardFromTheBass() {
        val bass = listOf(0, 4, 1, 3).mapIndexed { half, root -> Note(Track.BASS, half / 2, half % 2 * 8, root) }
        assertEquals(listOf(0, 4, 1, 3), Groove.chordsOf(Song(bass, bars = 2)))
    }

    @Test
    fun rollingAgainKeepsTempoAndSounds() {
        val song = Groove.generate(Song(), Style.LO_FI, Random(1))
            .copy(bpm = 77, swing = Swing.OFF).withSound(Track.BASS, Sound(drive = 0.5f, variant = 2))
        val again = Groove.generate(song, Style.LO_FI, Random(2))
        assertEquals(listOf(77, Swing.OFF, song.sounds), listOf(again.bpm, again.swing, again.sounds))
        val house = Groove.generate(song, Style.HOUSE, Random(2))
        assertEquals(Sound(drive = 0.5f, variant = 0), house.sound(Track.BASS))
    }

    @Test
    fun scalesKeepTheMelodyWhenTheyChange() {
        val song = Song((0..9).map { Note(Track.SYNTH, 0, it, it) } + Note(Track.KICK, 0, 0, 9))
        assertEquals(song.notes, song.withScale(Scale.MINOR).notes)
        val full = song.withScale(Scale.MAJOR_7)
        assertEquals(listOf(0, 1, 2, 4, 5, 7, 8, 9), full.notes.filter { it.track == Track.SYNTH }.take(8).map { it.degree })
        assertEquals(9, full.notes.last().degree)
    }
}

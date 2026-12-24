package com.example.loopsynth.data

import com.example.loopsynth.MemoryStore
import com.example.loopsynth.music.Groove
import com.example.loopsynth.music.Note
import com.example.loopsynth.music.Scale
import com.example.loopsynth.music.Song
import com.example.loopsynth.music.Sound
import com.example.loopsynth.music.Style
import com.example.loopsynth.music.Swing
import com.example.loopsynth.music.Track
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LoopRepositoryTest {
    private fun Song.withoutIds() = copy(notes = notes.map { it.copy(id = 0) })
    private fun note(track: Track, bar: Int, step: Int, degree: Int, intensity: Float) =
        Note(track, bar, step, degree, intensity, id = 0)

    @Test
    fun songSurvivesRoundTrip() {
        val song = Song(
            notes = Groove.generate(Song(bars = 4), Style.LO_FI, Random(1)).notes,
            bars = 4, bpm = 95, scale = Scale.MINOR, root = 9, style = Style.LO_FI, swing = Swing.STRONG,
            muted = setOf(Track.HIHAT, Track.MARIMBA),
            volumes = mapOf(Track.BASS to 0.5f, Track.MIC4 to 1.5f),
            sounds = mapOf(Track.KICK to Sound(drive = 0.4f), Track.SYNTH to Sound(pitch = -12f, reverb = 1f, echo = 0.3f, variant = 2))
        )
        for (expected in listOf(song, Song())) {
            assertEquals(expected.withoutIds(), SongFormat.decode(SongFormat.encode(expected))!!.withoutIds())
        }
    }

    @Test
    fun unknownEntriesAreIgnoredAndBrokenTextIsRejected() {
        val text = SongFormat.encode(Song(bpm = 80))
        assertEquals(80, SongFormat.decode("$text\nfuture=1;2\nstyle=POLKA")!!.bpm)
        for (broken in listOf("", "kaputt", "v1;1;110;0;0;\n0;abc", "v2\nbars=3", "$text\nnote=KICK;1;0;0;1")) {
            assertNull(broken, SongFormat.decode(broken))
        }
    }

    @Test
    fun loopFromVersion15Loads() {
        val song = SongFormat.decode("v2\nbars=1\nbpm=99\nscale=MINOR\nswing=LIGHT\nnote=PAD;0;4;7;0.8")!!
        assertEquals(Song(listOf(note(Track.PAD, 0, 4, 7, 0.8f)), 1, 99, Scale.MINOR, swing = Swing.LIGHT), song.withoutIds())
    }

    /** Wörtlich so hat Version 1.3 gespeichert. */
    @Test
    fun loopFromVersion13Loads() {
        val text = "v1;2;95;1;2;2;3:0.5,10:1.5;0:0.0,1.0,0.0,0.0,0.8,0.4|4:-12.0,1.0,0.0,1.0,0.8,0.0\n" +
            "0;0.0;0.86;0;1.0\n1;0.9375;0.14;4;0.65\n0;0.25;0.55;7;0.8"
        val expected = Song(
            notes = listOf(
                note(Track.KICK, 0, 0, 0, 1f),
                note(Track.SYNTH, 1, 15, 9, 0.65f),
                note(Track.MIC1, 0, 4, 4, 0.8f)
            ),
            bars = 2, bpm = 95, scale = Scale.MINOR, swing = Swing.STRONG,
            muted = setOf(Track.HIHAT),
            volumes = mapOf(Track.BASS to 0.5f, Track.MIC4 to 1.5f),
            sounds = mapOf(Track.KICK to Sound(drive = 0.4f), Track.SYNTH to Sound(pitch = -12f, reverb = 1f))
        )
        assertEquals(expected, SongFormat.decode(text)!!.withoutIds())
    }

    @Test
    fun everythingFromVersion13IsTakenOver() {
        val store = MemoryStore(
            "current_loop" to "v1;1;110;0;0;2,5\n0;0.25;0.46;4;0.8",
            "current_loop_name" to "Mein Loop",
            "current_patch_3" to "0.0,1.0,0.0,0.0,0.8,0.7",
            "current_patch_0" to "0.0,1.0,0.0,0.0,0.8,0.0",
            "saved_presets" to "Mega Bass|-12.0,1.0,0.0,0.0,0.8,0.8;Robo|0.0,1.0,0.9,0.0,1.0,0.0",
            "loop:Refrain; 1" to "200\nv1;4;90;2;1;;;\n3;0.5;0.3;6;0.5",
            "loop:Alt" to "100\nv1;1;100;0;0;",
            "loop:Defekt" to "300\nkaputt"
        )
        val repository = LoopRepository(store)
        val current = repository.loadCurrent()!!
        assertEquals("Mein Loop", current.name)
        assertEquals(setOf(Track.HIHAT, Track.MARIMBA), current.song.muted)
        assertEquals(mapOf(Track.BASS to Sound(drive = 0.7f)), current.song.sounds)
        assertEquals(listOf("Refrain; 1", "Alt"), repository.loadLibrary().map { it.name })
        assertEquals(note(Track.PAD, 3, 8, 7, 0.5f), repository.loadLibrary().first().song.notes.single().copy(id = 0))
        assertEquals(listOf("Mega Bass" to -12f, "Robo" to 0f), repository.loadPresets().map { it.name to it.sound.pitch })

        // Nach dem ersten Speichern zählt nur noch das neue Format
        repository.saveCurrent(current.copy(song = current.song.withSound(Track.BASS, Sound())))
        assertTrue(repository.loadCurrent()!!.song.sounds.isEmpty())
        assertTrue(store.texts.keys.none { it.startsWith("current_patch") })
        assertEquals(2, repository.loadLibrary().size)
    }

    @Test
    fun soundsWithoutEchoAndVariantAreFromVersion14() {
        assertEquals(Sound(pitch = 2f, drive = 0.5f), SongFormat.decodeSound("2.0,1.0,0.0,0.0,0.8,0.5"))
        assertEquals(Sound(variant = 2), SongFormat.decodeSound("0,1,0,0,0.8,0,0,99"))
    }

    @Test
    fun libraryNamesMayContainAnything() {
        val repository = LoopRepository(MemoryStore())
        val loop = LibraryLoop("Mein; Loop|:=", 42L, Song(bpm = 70))
        repository.saveToLibrary(loop)
        assertEquals(listOf(loop), repository.loadLibrary())
        repository.deleteFromLibrary(loop.name)
        assertTrue(repository.loadLibrary().isEmpty())
    }
}

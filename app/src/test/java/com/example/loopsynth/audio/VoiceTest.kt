package com.example.loopsynth.audio

import com.example.loopsynth.music.Note
import com.example.loopsynth.music.Scale
import com.example.loopsynth.music.Song
import com.example.loopsynth.music.Sound
import com.example.loopsynth.music.Track
import com.example.loopsynth.music.TrackKind
import com.example.loopsynth.music.Tuning
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.log2
import kotlin.math.sin
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceTest {
    private val dry = Sound(brightness = 1f)

    /** Linker Kanal eines einzelnen Tons ohne Effekte. */
    private fun render(track: Track, sound: Sound = dry, degree: Int = 5, seconds: Int = 4, samples: SampleStore = SampleStore()): FloatArray {
        return render(Song().withSound(track, sound), Note(track, bar = 0, step = 0, degree), seconds, samples)
    }

    private fun render(song: Song, note: Note, seconds: Int, samples: SampleStore = SampleStore()): FloatArray {
        val mixer = Mixer(samples, Random(1))
        mixer.play(song, note)
        val block = ShortArray(AudioEngine.BLOCK_FRAMES * 2)
        val out = FloatArray(seconds * AudioEngine.SAMPLE_RATE / AudioEngine.BLOCK_FRAMES * AudioEngine.BLOCK_FRAMES)
        for (start in out.indices step AudioEngine.BLOCK_FRAMES) {
            mixer.render(song, block)
            for (i in 0 until AudioEngine.BLOCK_FRAMES) out[start + i] = block[2 * i] / 32768f
        }
        return out
    }

    @Test
    fun everyVariantSoundsAndFadesOutWithoutAClick() {
        for (track in Track.INSTRUMENTS) for (variant in 0..2) for (length in listOf(0.3f, 1f, 2.5f)) {
            val name = "${track.label} ${track.variants[variant]} $length"
            val pcm = render(track, dry.copy(variant = variant, length = length), seconds = 12)
            val peak = pcm.maxOf { abs(it) }
            assertTrue("$name is audible: $peak", peak > 0.05f)
            val end = pcm.indexOfLast { it != 0f }
            assertTrue("$name ends", end < pcm.size - 1000)
            val tail = (maxOf(0, end - 100)..end).maxOf { abs(pcm[it]) }
            assertTrue("$name ends softly: ${tail / peak}", tail < 0.01f * peak)
        }
    }

    @Test
    fun tonalInstrumentsAreInTune() {
        for (track in Track.INSTRUMENTS.filter { it.kind == TrackKind.TONAL }) for (variant in 0..2) for (degree in listOf(2, 5)) {
            val pcm = render(track, dry.copy(variant = variant), degree).copyOfRange(4000, 22000)
            val expected = Tuning.frequency(Scale.MAJOR, 0, degree) * if (track == Track.BASS) 0.5f else 1f
            val heard = detectPitch(pcm, AudioEngine.SAMPLE_RATE)
            val name = "${track.label} ${track.variants[variant]} $degree"
            assertNotNull(name, heard)
            assertEquals(name, 0f, 12 * log2(heard!! / expected), 0.25f)
        }
    }

    @Test
    fun recordingsAreTunedToTheScale() {
        val rate = MicRecorder.RATE
        val samples = SampleStore()
        for (sung in listOf(196f, 233f, 330f)) {
            samples[Track.MIC1] = FloatArray(rate) { (sin(2 * PI * sung * it / rate) * 0.8).toFloat() }
            for (degree in listOf(4, 5, 7)) {
                val pcm = render(Track.MIC1, degree = degree, samples = samples)
                val heard = detectPitch(pcm.copyOfRange(0, 24000), AudioEngine.SAMPLE_RATE)!!
                val octaves = log2(heard / Tuning.frequency(Scale.MAJOR, 0, degree))
                assertEquals("$sung Hz on line $degree", 0f, octaves - Math.round(octaves), 0.02f)
            }
        }
    }

    @Test
    fun heldNotesLastAsLongAsTheyShould() {
        for (track in Track.INSTRUMENTS.filter { it.kind == TrackKind.TONAL }) for (variant in 0..2) {
            fun loudness(length: Int, atSeconds: Float): Float {
                val song = Song(bpm = 60).withSound(track, dry.copy(variant = variant)) // Ein Schritt dauert 0,25 s
                val pcm = render(song, Note(track, 0, 0, 5, length = length), 4)
                val from = (atSeconds * AudioEngine.SAMPLE_RATE).toInt()
                return (from until from + 4000).maxOf { abs(pcm[it]) }
            }
            val name = "${track.label} ${track.variants[variant]}"
            assertTrue("$name still sounds", loudness(8, 1.7f) > 0.01f)
            assertTrue("$name is over", loudness(1, 2.2f) < 0.02f)
        }
    }

    @Test
    fun noiseHasNoPitch() {
        val random = Random(3)
        assertNull(detectPitch(FloatArray(40000) { random.nextFloat() - 0.5f }, 44100))
        assertNull(detectPitch(FloatArray(500), 44100))
        assertNull(detectPitch(FloatArray(40000), 44100))
    }

    @Test
    fun fullVolumeNeverClips() {
        val song = Song(
            volumes = Track.entries.associateWith { Song.MAX_VOLUME },
            sounds = Track.INSTRUMENTS.associateWith { Sound(reverb = 1f, echo = 1f, chorus = 1f, drive = 1f, brightness = 1f) }
        )
        val mixer = Mixer(SampleStore(), Random(1))
        val block = ShortArray(AudioEngine.BLOCK_FRAMES * 2)
        repeat(400) { i ->
            if (i % 20 == 0) for (track in Track.INSTRUMENTS) mixer.play(song, Note(track, 0, 0, i / 20 % 10, 1f))
            mixer.render(song, block)
            assertTrue(block.all { abs(it.toInt()) <= 31800 })
        }
    }
}

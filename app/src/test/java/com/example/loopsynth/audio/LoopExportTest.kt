package com.example.loopsynth.audio

import com.example.loopsynth.music.Note
import com.example.loopsynth.music.Song
import com.example.loopsynth.music.Track
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.roundToInt
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LoopExportTest {
    private val rate = AudioEngine.SAMPLE_RATE

    private fun note(step: Int, track: Track) = Note(track, bar = 0, step, degree = 5)

    private fun render(song: Song, length: ExportLength, solo: Set<Track> = emptySet()) =
        LoopExport.render(song, solo, SampleStore(), length)

    private fun ShortArray.peak(range: IntRange = indices) = range.maxOf { abs(this[it].toInt()) }

    @Test
    fun seamlessLoopHasExactlyOneLoopLength() {
        for (bpm in listOf(60, 97, 160)) for (bars in listOf(1, 4)) {
            val pcm = render(Song(notes = listOf(note(0, Track.KICK)), bpm = bpm, bars = bars), ExportLength.LOOP)
            assertEquals((bars * 240.0 / bpm * rate).roundToInt(), pcm.size)
            assertTrue(pcm.peak(0..2000) > 3000)
        }
    }

    @Test
    fun seamlessLoopContinuesAcrossItsEnd() {
        // Ein Pad kurz vor Schluss klingt über das Loop-Ende hinaus und muss am Anfang weiterklingen
        val pcm = render(Song(notes = listOf(note(14, Track.PAD)), bpm = 120), ExportLength.LOOP)
        val largestStep = (1 until pcm.size).maxOf { abs(pcm[it] - pcm[it - 1]) }
        assertTrue(pcm.peak(0..2000) > 1000)
        assertTrue(abs(pcm.first() - pcm.last()) <= largestStep)
    }

    @Test
    fun repeatedExportEndsWithoutTheNextFirstBeat() {
        val kick = Song(notes = listOf(note(0, Track.KICK)), bpm = 120)
        val bar = 2 * rate
        val pcm = render(kick, ExportLength.SHORT)
        assertEquals("kick is over before the bar ends", 4 * bar, pcm.size)
        repeat(4) { assertTrue(pcm.peak(it * bar..it * bar + 2000) > 3000) }
        assertEquals(0, pcm.peak(pcm.size - rate until pcm.size))
    }

    @Test
    fun repeatedExportKeepsTheTail() {
        val pcm = render(Song(notes = listOf(note(15, Track.PAD)), bpm = 120), ExportLength.SHORT)
        assertTrue(pcm.size > 4 * 2 * rate + rate / 2)
        assertTrue(pcm.size < 4 * 2 * rate + 5 * rate)
    }

    @Test
    fun exportFollowsVolumeMuteAndSolo() {
        val song = Song(notes = listOf(note(0, Track.KICK), note(8, Track.SYNTH)), bpm = 120)
        val half = rate
        val full = render(song, ExportLength.SHORT)
        val quiet = render(song.withVolume(Track.SYNTH, 0.25f), ExportLength.SHORT)
        assertTrue(quiet.peak(half..half + 4000) < full.peak(half..half + 4000) / 2)
        // Der Kick bleibt gleich laut, bis auf den zufälligen Rauschanteil im Anschlag
        assertEquals(1.0, quiet.peak(0..4000).toDouble() / full.peak(0..4000), 0.05)

        val muted = render(song.copy(muted = setOf(Track.SYNTH)), ExportLength.SHORT)
        assertEquals(0, muted.peak(half..half + 4000))
        val solo = render(song, ExportLength.SHORT, solo = setOf(Track.SYNTH))
        assertEquals(0, solo.peak(0..4000))
        assertTrue(solo.peak(half..half + 4000) > 1000)
    }

    @Test
    fun wavHeaderDescribesTheData() {
        val pcm = shortArrayOf(1, -2, 32767)
        val bytes = ByteArrayOutputStream().also { LoopExport.writeWav(pcm, it) }.toByteArray()
        val b = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(50, bytes.size)
        assertEquals("RIFF", String(bytes, 0, 4))
        assertEquals(42, b.getInt(4))
        assertEquals("WAVEfmt ", String(bytes, 8, 8))
        assertEquals(listOf(1, 1), listOf(b.getShort(20).toInt(), b.getShort(22).toInt()))
        assertEquals(listOf(rate, rate * 2), listOf(b.getInt(24), b.getInt(28)))
        assertEquals("data", String(bytes, 36, 4))
        assertEquals(6, b.getInt(40))
        assertArrayEquals(pcm, ShortArray(3) { b.getShort(44 + it * 2) })
    }

    @Test
    fun fileNamesAreSafe() {
        assertEquals("Mein Töne_ 1 110 BPM.wav", LoopExport.fileName("Mein Töne/ 1", 110))
        assertEquals("LoopSynth 90 BPM.wav", LoopExport.fileName(null, 90))
        assertEquals("LoopSynth 90 BPM.wav", LoopExport.fileName("  ", 90))
    }
}

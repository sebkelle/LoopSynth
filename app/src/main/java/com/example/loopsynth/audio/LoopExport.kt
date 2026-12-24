package com.example.loopsynth.audio

import com.example.loopsynth.music.Song
import com.example.loopsynth.music.Track
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.roundToInt
import kotlin.random.Random

/** Länge der exportierten Datei. */
enum class ExportLength(val label: String, val repeats: Int, val seamless: Boolean) {
    /** Genau ein Durchlauf; der Ausklang liegt am Anfang, damit die Datei ohne Lücke in Schleife läuft. */
    LOOP("1× nahtlos", 1, true),
    SHORT("4×", 4, false),
    LONG("8×", 8, false)
}

/** Rendert Loops mit demselben Sequencer und Mixer wie die Wiedergabe in eine Audiodatei. */
object LoopExport {
    private const val RATE = AudioEngine.SAMPLE_RATE

    /** So lange können Töne und Hall höchstens nachklingen. */
    private const val MAX_TAIL_SECONDS = 5
    private const val SILENCE = 8

    /** Ergebnis sind abwechselnd linke und rechte Samples. */
    internal fun render(
        song: Song,
        solo: Set<Track>,
        samples: SampleStore,
        length: ExportLength,
        random: Random = Random.Default
    ): ShortArray {
        val loopFrames = song.bars * 240.0 / song.bpm * RATE
        // Für den nahtlosen Loop so lange vorlaufen, bis alles Nachklingende eingeschwungen ist
        val leadIn = if (length.seamless) ceil(MAX_TAIL_SECONDS * RATE / loopFrames).toInt() else 0
        val from = (leadIn * loopFrames).roundToInt()
        val end = from + (length.repeats * loopFrames).roundToInt()
        val total = if (length.seamless) end else end + MAX_TAIL_SECONDS * RATE

        val playing = Playback(song, solo, isPlaying = true)
        val fading = playing.copy(isPlaying = false)
        val renderer = LoopRenderer(samples, random)
        val block = ShortArray(AudioEngine.BLOCK_FRAMES * 2)
        val pcm = ShortArray((total + Limiter.LOOK_AHEAD) * 2 + block.size)
        for (start in 0 until total + Limiter.LOOK_AHEAD step AudioEngine.BLOCK_FRAMES) {
            // Die Eins des nächsten Durchlaufs gehört nicht mehr in die Datei
            renderer.render(if (start < end) playing else fading, block) { _, offset -> start + offset < end - 2 }
            block.copyInto(pcm, start * 2)
        }
        // Der Limiter verzögert alles ein wenig; die Datei soll trotzdem genau auf der Eins beginnen
        fun range(first: Int, last: Int) =
            pcm.copyOfRange((first + Limiter.LOOK_AHEAD) * 2, (last + Limiter.LOOK_AHEAD) * 2)
        if (length.seamless) return range(from, end)
        val lastSound = pcm.indexOfLast { abs(it.toInt()) > SILENCE } / 2 - Limiter.LOOK_AHEAD
        return range(0, maxOf(end, lastSound + 1).coerceAtMost(total))
    }

    /** Schreibt [pcm] als WAV (Stereo, 16 Bit). */
    fun writeWav(pcm: ShortArray, out: OutputStream) {
        val dataBytes = pcm.size * 2
        val buffer = ByteBuffer.allocate(44 + dataBytes).order(ByteOrder.LITTLE_ENDIAN)
        buffer.put("RIFF".toByteArray()).putInt(36 + dataBytes).put("WAVE".toByteArray())
        buffer.put("fmt ".toByteArray()).putInt(16)
            .putShort(1) // PCM
            .putShort(2) // Stereo
            .putInt(RATE).putInt(RATE * 4).putShort(4).putShort(16)
        buffer.put("data".toByteArray()).putInt(dataBytes)
        buffer.asShortBuffer().put(pcm)
        out.write(buffer.array())
    }

    /** Dateiname ohne Zeichen, die Dateisysteme nicht mögen. */
    fun fileName(loopName: String?, bpm: Int): String {
        val base = loopName.orEmpty().replace(Regex("[^\\p{L}\\p{N} _-]"), "_").trim().ifEmpty { "LoopSynth" }
        return "$base $bpm BPM.wav"
    }
}

package com.example.loopsynth.audio

import com.example.loopsynth.music.Track
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.IOException
import java.util.concurrent.atomic.AtomicReferenceArray
import kotlin.concurrent.thread

/** Eine Aufnahme; [tuning] verschiebt gesungene oder gespielte Töne um so viele Halbtöne auf das nächste C. */
class Sample(val data: FloatArray) {
    val tuning: Float by lazy { detectPitch(data, MicRecorder.RATE)?.let(::halfStepsToC) ?: 0f }
}

/**
 * Mikrofon-Aufnahmen der vier 🎙️-Spuren, im Speicher und als Datei (16 Bit, Big Endian).
 *
 * @param dir Ordner der App; null hält die Aufnahmen nur im Speicher.
 */
class SampleStore(private val dir: File? = null) {
    private val samples = AtomicReferenceArray<Sample?>(Track.MICS.size)

    init {
        for (track in Track.MICS) {
            val file = file(track)?.takeIf { it.length() >= 2 } ?: continue
            try {
                val data = DataInputStream(file.inputStream().buffered()).use { input ->
                    FloatArray((file.length() / 2).toInt()) { input.readShort() / 32768f }
                }
                samples[slot(track)] = Sample(data)
            } catch (_: IOException) {
                // Unlesbare Aufnahme: Der Slot bleibt leer und kann neu bespielt werden
            }
        }
        // Die Tonhöhen-Suche soll weder den Start noch den Audio-Thread aufhalten
        if (recorded().isNotEmpty()) thread(isDaemon = true) { Track.MICS.forEach { this[it]?.tuning } }
    }

    operator fun get(track: Track): Sample? = samples[slot(track)]

    operator fun set(track: Track, data: FloatArray) {
        samples[slot(track)] = Sample(data).also { it.tuning }
        val file = file(track) ?: return
        try {
            val temp = File(file.path + ".tmp")
            DataOutputStream(temp.outputStream().buffered()).use { out ->
                for (value in data) out.writeShort((value * 32767f).toInt().coerceIn(-32768, 32767))
            }
            temp.renameTo(file)
        } catch (_: IOException) {
            // Speicher voll: Die Aufnahme bleibt bis zum Beenden der App nutzbar
        }
    }

    fun recorded(): Set<Track> = Track.MICS.filter { this[it] != null }.toSet()

    private fun slot(track: Track) = Track.MICS.indexOf(track)
    private fun file(track: Track) = dir?.let { File(it, "custom_slot_${slot(track)}.pcm") }
}

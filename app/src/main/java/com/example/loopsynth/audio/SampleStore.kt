package com.example.loopsynth.audio

import com.example.loopsynth.music.Track
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.IOException
import java.util.concurrent.atomic.AtomicReferenceArray

/**
 * Mikrofon-Aufnahmen der vier 🎙️-Spuren, im Speicher und als Datei (16 Bit, Big Endian).
 *
 * @param dir Ordner der App; null hält die Aufnahmen nur im Speicher.
 */
class SampleStore(private val dir: File? = null) {
    private val samples = AtomicReferenceArray<FloatArray?>(Track.MICS.size)

    init {
        for (track in Track.MICS) {
            val file = file(track)?.takeIf { it.length() >= 2 } ?: continue
            try {
                samples[slot(track)] = DataInputStream(file.inputStream().buffered()).use { input ->
                    FloatArray((file.length() / 2).toInt()) { input.readShort() / 32768f }
                }
            } catch (_: IOException) {
                // Unlesbare Aufnahme: Der Slot bleibt leer und kann neu bespielt werden
            }
        }
    }

    operator fun get(track: Track): FloatArray? = samples[slot(track)]

    operator fun set(track: Track, sample: FloatArray) {
        samples[slot(track)] = sample
        val file = file(track) ?: return
        try {
            val temp = File(file.path + ".tmp")
            DataOutputStream(temp.outputStream().buffered()).use { out ->
                for (value in sample) out.writeShort((value * 32767f).toInt().coerceIn(-32768, 32767))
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

package com.example.loopsynth.audio

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext

/** Nimmt einzelne kurze Klänge mit dem Mikrofon auf. */
class MicRecorder {
    @Volatile
    private var isRecording = false

    /** Beendet eine laufende Aufnahme; [record] liefert dann, was bis dahin zu hören war. */
    fun stop() {
        isRecording = false
    }

    /**
     * Nimmt höchstens [MAX_SECONDS] auf und endet von selbst, wenn es nach dem Klang still wird.
     * Liefert den zugeschnittenen Klang oder null, wenn nichts zu hören war.
     */
    @SuppressLint("MissingPermission")
    suspend fun record(): FloatArray? = withContext(Dispatchers.IO) {
        val bytes = AudioRecord.getMinBufferSize(RATE, CHANNEL, ENCODING)
        if (bytes <= 0) return@withContext null
        val recorder = try {
            AudioRecord(MediaRecorder.AudioSource.MIC, RATE, CHANNEL, ENCODING, maxOf(bytes, 2048))
        } catch (_: RuntimeException) {
            return@withContext null
        }
        isRecording = true
        try {
            if (recorder.state == AudioRecord.STATE_INITIALIZED) trimSample(read(recorder), RATE) else null
        } catch (_: IllegalStateException) {
            null // Mikrofon belegt
        } finally {
            isRecording = false
            recorder.release()
        }
    }

    private suspend fun read(recorder: AudioRecord): FloatArray {
        val buffer = FloatArray(MAX_SECONDS * RATE)
        val chunk = ShortArray(512)
        var size = 0
        var heard = false
        var silent = 0
        recorder.startRecording()
        while (isRecording && currentCoroutineContext().isActive && size < buffer.size) {
            val count = recorder.read(chunk, 0, minOf(chunk.size, buffer.size - size))
            if (count <= 0) break
            for (i in 0 until count) {
                val value = chunk[i] / 32768f
                buffer[size++] = value
                if (abs(value) > START_LEVEL) {
                    heard = true
                    silent = 0
                } else if (heard) {
                    silent++
                }
            }
            if (silent >= RATE / 4) break
        }
        recorder.stop()
        return buffer.copyOf(size)
    }

    companion object {
        /** Feste Rate der gespeicherten Aufnahmen. */
        const val RATE = 44100
        private const val CHANNEL = AudioFormat.CHANNEL_IN_MONO
        private const val ENCODING = AudioFormat.ENCODING_PCM_16BIT
        private const val MAX_SECONDS = 2
        private const val START_LEVEL = 0.03f
    }
}

/** Schneidet Stille ab, bringt den Klang auf volle Lautstärke und blendet die Ränder. */
internal fun trimSample(raw: FloatArray, rate: Int): FloatArray? {
    val first = raw.indexOfFirst { abs(it) > 0.025f }
    if (first < 0) return null
    val last = raw.indexOfLast { abs(it) > 0.025f }
    val margin = rate / 200
    val trimmed = raw.copyOfRange(maxOf(0, first - margin), minOf(raw.size, last + 1 + margin))
    val gain = 0.95f / trimmed.maxOf { abs(it) }
    val fade = minOf(150, trimmed.size / 2)
    for (i in trimmed.indices) {
        val edge = minOf(i, trimmed.size - 1 - i)
        trimmed[i] *= gain * if (edge < fade) edge / fade.toFloat() else 1f
    }
    return trimmed
}

package com.example.loopsynth.audio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTimestamp
import android.media.AudioTrack
import com.example.loopsynth.music.Note
import com.example.loopsynth.music.Song
import java.util.concurrent.ConcurrentLinkedQueue

/** Gibt [playback] in einem eigenen Audio-Thread aus. */
class AudioEngine(private val samples: SampleStore) {
    /** Was gerade klingen soll; der Audio-Thread übernimmt Änderungen mit dem nächsten Block. */
    @Volatile
    var playback = Playback()

    private class Preview(val song: Song, val note: Note)

    private val previews = ConcurrentLinkedQueue<Preview>()

    @Volatile
    private var isRunning = false
    private var track: AudioTrack? = null
    private var thread: Thread? = null

    @Volatile
    private var writtenFrames = 0L
    private var heardFrames = 0L
    private val timestamp = AudioTimestamp()
    private var hasTimestamp = false
    private var timestampReadNanos = 0L

    // Vorausberechnet; die Anzeige übernimmt sie, sobald sie zu hören sind
    private val positions = MarkRing(512)
    private val hits = MarkRing(1024)

    /** Spielt einen einzelnen Ton mit den Klängen von [song], unabhängig vom laufenden Loop. */
    fun preview(song: Song, note: Note) {
        // Ohne laufenden Audio-Thread würden sich Töne ansammeln und später gleichzeitig erklingen
        if (isRunning) previews += Preview(song, note)
    }

    @Synchronized
    fun start() {
        if (isRunning) return
        val channels = AudioFormat.CHANNEL_OUT_STEREO
        val encoding = AudioFormat.ENCODING_PCM_16BIT
        val newTrack = AudioTrack.Builder()
            .setAudioAttributes(AUDIO_ATTRIBUTES)
            .setAudioFormat(
                AudioFormat.Builder().setSampleRate(SAMPLE_RATE).setChannelMask(channels).setEncoding(encoding).build()
            )
            .setBufferSizeInBytes(maxOf(AudioTrack.getMinBufferSize(SAMPLE_RATE, channels, encoding) * 2, MIN_BUFFER_BYTES))
            .setTransferMode(AudioTrack.MODE_STREAM)
            .setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
            .build()
        track = newTrack
        writtenFrames = 0L
        heardFrames = 0L
        hasTimestamp = false
        timestampReadNanos = 0L
        newTrack.play()
        isRunning = true
        thread = Thread({ audioLoop(newTrack) }, "AudioEngine").apply { start() }
    }

    @Synchronized
    fun release() {
        isRunning = false
        thread?.join(500)
        thread = null
        track?.release()
        track = null
        previews.clear()
        // Die Frame-Zählung beginnt beim nächsten Start neu
        positions.clear()
        hits.clear()
    }

    private val renderer = LoopRenderer(samples)

    private fun audioLoop(track: AudioTrack) {
        android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_URGENT_AUDIO)
        val pcm = ShortArray(BLOCK_FRAMES * 2)
        renderer.mixer.clear()
        while (isRunning) {
            while (true) {
                val preview = previews.poll() ?: break
                renderer.mixer.play(preview.song, preview.note)
            }
            val current = playback
            val start = writtenFrames
            renderer.render(current, pcm) { note, offset ->
                hits.add(start + offset, note.id)
                true
            }
            if (current.isPlaying) {
                val position = renderer.sequencer.bar + renderer.sequencer.x.toDouble()
                positions.add(start + BLOCK_FRAMES, position.toRawBits())
            }
            val written = track.write(pcm, 0, pcm.size)
            if (written < 0) break
            writtenFrames = start + BLOCK_FRAMES
        }
    }

    /**
     * Meldet, was seit dem letzten Aufruf zu hören war. Nur aus einem Thread aufrufen.
     *
     * @param onPosition Takt und Position darin, z. B. 1.5 für die Mitte des zweiten Takts.
     * @param onHit ID des erklungenen Tons.
     */
    fun drainHeard(onPosition: (Double) -> Unit, onHit: (Long) -> Unit) {
        val heard = heardFrames()
        positions.drainUntil(heard) { onPosition(Double.fromBits(it)) }
        hits.drainUntil(heard, onHit)
    }

    /** Anzahl der Frames seit [start], die bereits zu hören waren. */
    @Synchronized
    private fun heardFrames(): Long {
        val track = track ?: return heardFrames
        val now = System.nanoTime()
        if (!hasTimestamp || now - timestampReadNanos > TIMESTAMP_REFRESH_NANOS) {
            hasTimestamp = track.getTimestamp(timestamp)
            timestampReadNanos = now
        }
        val position = if (hasTimestamp) {
            timestamp.framePosition + (now - timestamp.nanoTime) * SAMPLE_RATE / 1_000_000_000L
        } else {
            track.playbackHeadPosition.toLong() and 0xFFFFFFFFL
        }
        heardFrames = maxOf(heardFrames, minOf(position, writtenFrames))
        return heardFrames
    }

    companion object {
        const val SAMPLE_RATE = 48000
        const val BLOCK_FRAMES = 256
        private const val MIN_BUFFER_BYTES = 16384
        private const val TIMESTAMP_REFRESH_NANOS = 500_000_000L

        val AUDIO_ATTRIBUTES: AudioAttributes by lazy {
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                .build()
        }
    }
}

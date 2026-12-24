package com.example.loopsynth.audio

import com.example.loopsynth.music.Note
import com.example.loopsynth.music.Song
import com.example.loopsynth.music.Track
import kotlin.random.Random

/**
 * Sammelt die Stimmen je Spur, führt sie durch deren Klangregelung und mischt sie mit Hall, Echo,
 * Live-Effekt und Limiter zu Stereo. Nicht threadsicher.
 */
internal class Mixer(private val samples: SampleStore, random: Random) {
    private val context = VoiceContext(random)
    private val voices = Array(Track.entries.size) { ArrayList<Voice>() }
    private val channels = Array(Track.entries.size) { Channel(Track.entries[it].pan) }
    private val mix = StereoBuffer()
    private val reverbSend = FloatArray(AudioEngine.BLOCK_FRAMES)
    private val echoSend = FloatArray(AudioEngine.BLOCK_FRAMES)
    private val reverb = Reverb()
    private val echo = Echo()
    private val underwater = Underwater()
    private val limiter = Limiter()

    var tapeSpeed: Float by context::tapeSpeed
    var isUnderwater = false

    /** Startet [note] mit den Klängen von [song]; [frameOffset] ist der Versatz im nächsten Block. */
    fun play(song: Song, note: Note, frameOffset: Int = 0) {
        val voice = createVoice(song, note, samples, context) ?: return
        val sounding = voices[note.track.ordinal]
        // Ein neuer Schlag schließt das offene Becken, ein neuer Basston beendet den alten
        if (note.track == Track.HIHAT || note.track == Track.BASS) sounding.forEach { if (it.hasStarted) it.stop() }
        if (sounding.size >= MAX_VOICES) sounding[sounding.size - MAX_VOICES].stop()
        voice.startOffset = frameOffset
        sounding += voice
    }

    /** Füllt [pcm] abwechselnd mit linken und rechten Samples; [song] liefert Klang und Lautstärke der Spuren. */
    fun render(song: Song, pcm: ShortArray) {
        mix.clear()
        reverbSend.fill(0f)
        echoSend.fill(0f)
        for (track in Track.entries) renderTrack(track, song)
        echo.process(echoSend, mix, song.bpm)
        reverb.process(reverbSend, mix)
        for (i in mix.left.indices) {
            mix.left[i] *= MASTER_GAIN
            mix.right[i] *= MASTER_GAIN
        }
        underwater.process(mix, isUnderwater)
        limiter.process(mix)
        for (i in mix.left.indices) {
            pcm[2 * i] = (mix.left[i] * 32767f).toInt().toShort()
            pcm[2 * i + 1] = (mix.right[i] * 32767f).toInt().toShort()
        }
    }

    private fun renderTrack(track: Track, song: Song) {
        val sounding = voices[track.ordinal]
        val channel = channels[track.ordinal]
        sounding.removeAll { it.isFinished }
        if (sounding.isEmpty() && !channel.isActive) return
        // Nach dem letzten Ton noch einen Block, damit Filter und Chorus leerlaufen
        channel.isActive = sounding.isNotEmpty()
        val buffer = channel.buffer
        buffer.clear()
        for (voice in sounding) voice.render(buffer)
        val sound = song.sound(track)
        channel.process(sound, song.volume(track))
        for (i in buffer.left.indices) {
            mix.left[i] += buffer.left[i]
            mix.right[i] += buffer.right[i]
            val mono = (buffer.left[i] + buffer.right[i]) * 0.5f
            reverbSend[i] += mono * sound.reverb
            echoSend[i] += mono * sound.echo * 0.7f
        }
    }

    fun clear() = voices.forEach { it.clear() }

    private companion object {
        /** Gleichzeitige Töne je Spur; darüber hinaus verstummt der älteste. */
        const val MAX_VOICES = 12
        const val MASTER_GAIN = 0.7f
    }
}

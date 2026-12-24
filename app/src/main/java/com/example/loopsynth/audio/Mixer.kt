package com.example.loopsynth.audio

import com.example.loopsynth.music.Note
import com.example.loopsynth.music.Song
import com.example.loopsynth.music.Track
import kotlin.math.tanh
import kotlin.random.Random

/** Mischt alle klingenden Stimmen mit Hall, Live-Effekt und Limiter. Nicht threadsicher. */
internal class Mixer(private val samples: SampleStore, random: Random) {
    private val context = VoiceContext(random)
    private val voices = ArrayList<Voice>()
    private val dry = FloatArray(AudioEngine.BLOCK_FRAMES)
    private val send = FloatArray(AudioEngine.BLOCK_FRAMES)
    private val reverb = ReverbEffect()
    private val underwaterFilter = UnderwaterFilter()

    var tapeSpeed: Float by context::tapeSpeed
    var underwater = false

    /** Startet [note] mit den Klängen von [song]; [frameOffset] ist der Versatz im nächsten Block. */
    fun play(song: Song, note: Note, frameOffset: Int = 0) {
        val sound = song.sound(note.track)
        // Trommeln und Aufnahmen haben keine Tonleiter, sondern eine stufenlose Höhe von 0 bis 1
        val height = 0.14f + 0.08f * note.degree
        val dyn = note.intensity
        val voice: Voice = when (note.track) {
            Track.KICK -> KickVoice(height, dyn, sound, context)
            Track.SNARE -> SnareVoice(height, dyn, sound, context)
            Track.HIHAT -> HiHatVoice(height, dyn, sound, context)
            Track.BASS -> WarmBassVoice(note.degree, dyn, song.scale, sound, context)
            Track.SYNTH -> CosmicPluckVoice(note.degree, dyn, song.scale, sound, context)
            Track.MARIMBA -> MarimbaVoice(note.degree, dyn, song.scale, sound, context)
            Track.PAD -> SpacePadVoice(note.degree, dyn, song.scale, sound, context)
            Track.MIC1, Track.MIC2, Track.MIC3, Track.MIC4 ->
                CustomSampleVoice(samples[note.track] ?: return, height, dyn, sound, context)
        }
        voice.startOffset = frameOffset
        voice.gain = song.volume(note.track)
        voices += voice
    }

    fun render(pcm: ShortArray) {
        dry.fill(0f)
        send.fill(0f)
        voices.removeAll { it.isFinished }
        for (voice in voices) {
            val first = voice.startOffset
            voice.startOffset = 0
            for (i in first until dry.size) {
                if (voice.isFinished) break
                val sample = voice.nextSample() * voice.gain
                dry[i] += sample
                send[i] += sample * voice.sound.reverb
            }
        }
        for (i in dry.indices) {
            var mixed = dry[i] + reverb.process(send[i])
            if (underwater) mixed = underwaterFilter.process(mixed)
            pcm[i] = (tanh(mixed * 0.85f) * 32767f).toInt().toShort()
        }
    }

    fun clear() = voices.clear()
}

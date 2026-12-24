package com.example.loopsynth.audio

import com.example.loopsynth.music.LiveEffect
import com.example.loopsynth.music.Note
import com.example.loopsynth.music.Sequencer
import com.example.loopsynth.music.Song
import com.example.loopsynth.music.Track
import kotlin.random.Random

/** Was gerade klingen soll. */
data class Playback(
    val song: Song = Song(),
    val solo: Set<Track> = emptySet(),
    val effect: LiveEffect? = null,
    val isPlaying: Boolean = false
)

/** Rechnet Blöcke aus Sequencer und Mixer; Wiedergabe und Export nutzen denselben Weg. */
internal class LoopRenderer(samples: SampleStore, random: Random = Random.Default) {
    val sequencer = Sequencer(AudioEngine.SAMPLE_RATE)
    val mixer = Mixer(samples, random)

    /** Füllt [pcm] mit Stereo-Samples; [onNote] meldet jeden Ton mit seinem Versatz im Block und entscheidet, ob er erklingt. */
    inline fun render(playback: Playback, pcm: ShortArray, crossinline onNote: (Note, Int) -> Boolean) {
        val song = playback.song
        if (playback.isPlaying) {
            sequencer.advance(song, playback.solo, playback.effect, AudioEngine.BLOCK_FRAMES) { note, offset ->
                if (onNote(note, offset)) mixer.play(song, note, offset)
            }
        }
        mixer.tapeSpeed = if (playback.effect == LiveEffect.TAPE_STOP) sequencer.tapeFactor else 1f
        mixer.isUnderwater = playback.effect == LiveEffect.UNDERWATER
        mixer.render(song, pcm)
    }
}

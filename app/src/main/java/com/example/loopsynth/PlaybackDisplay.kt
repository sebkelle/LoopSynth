package com.example.loopsynth

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.setValue
import com.example.loopsynth.audio.AudioEngine

/**
 * Was gerade zu hören ist. Getrennt vom [LoopUiState], weil es sich mit jedem Bild ändert: Wer
 * [frameTime] und [position] nur beim Zeichnen liest, löst keine neue Komposition aus.
 */
class PlaybackDisplay(private val engine: AudioEngine) {
    /** Gerade gespielter Takt. */
    var bar by mutableIntStateOf(0)
        private set

    /** Position im Takt (0..1). */
    var position by mutableFloatStateOf(0f)
        private set

    /** Zeit des letzten Bildes in Millisekunden. */
    var frameTime by mutableLongStateOf(0L)
        private set

    private val hitTimes = HashMap<Long, Long>()

    /** Übernimmt vor jedem Bild, was seit dem letzten zu hören war. */
    fun update(frameNanos: Long) {
        val now = frameNanos / 1_000_000
        engine.drainHeard(
            onPosition = {
                bar = it.toInt()
                position = (it - it.toInt()).toFloat()
            },
            onHit = { hitTimes[it] = now }
        )
        hitTimes.values.removeAll { now - it > HIT_MILLIS }
        frameTime = now
    }

    /** Zeigt die Töne, die in den letzten [HIT_MILLIS] erklungen sind; nur beim Zeichnen aufrufen. */
    fun millisSinceHit(noteId: Long): Long? = hitTimes[noteId]?.let { frameTime - it }

    companion object {
        const val HIT_MILLIS = 320L
    }
}

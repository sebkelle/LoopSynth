package com.example.loopsynth.music

import kotlin.math.floor

/** Live-Effekte, die wirken, solange ihr Pad gedrückt ist. */
enum class LiveEffect(val label: String, val symbol: String, val argb: Long) {
    STUTTER("Stutter", "❄️", 0xFF00E5FF),
    UNDERWATER("Unterwasser", "🌊", 0xFF2979FF),
    TAPE_STOP("Tape-Stop", "⏪", 0xFFFF6E40)
}

/** Rasterposition [0..1) → Zeitposition im Takt: Das zweite 16tel jedes 8tels kommt später. */
internal fun gridToTime(x: Double, swing: Swing): Double = warpEighths(x, 0.5, swing.ratio)

/** Umkehrung von [gridToTime]. */
internal fun timeToGrid(time: Double, swing: Swing): Double = warpEighths(time, swing.ratio, 0.5)

private fun warpEighths(x: Double, from: Double, to: Double): Double {
    val eighths = x * 8.0
    val whole = floor(eighths)
    val part = eighths - whole
    val warped = if (part < from) part / from * to else to + (part - from) / (1.0 - from) * (1.0 - to)
    return (whole + warped) / 8.0
}

/**
 * Samplegenauer Loop-Sequencer. Läuft blockweise im Audio-Thread und ist nicht threadsicher.
 * Der Blockanfang zählt mit, das Blockende nicht; jeder Ton fällt so pro Durchlauf genau einmal.
 */
internal class Sequencer(private val sampleRate: Int) {
    /** Aktueller Takt. */
    var bar = 0
        private set

    /** Aktuelle Position im Raster [0..1), ein Schritt entspricht 1/16. */
    val x: Float get() = timeToGrid(time, swing).toFloat().coerceIn(0f, 0.9999f)

    /** Geschwindigkeits- und Tonhöhenfaktor des Tape-Stop-Effekts. */
    var tapeFactor = 1f
        private set

    private var time = 0.0
    private var swing = Swing.OFF

    private var isStuttering = false
    private var stutterStart = 0.0
    private var stutterBar = 0
    private var stutterOffset = 0.0

    /** Rückt um [frames] Samples vor und meldet jeden hörbaren Ton mit seinem Versatz im Block. */
    fun advance(
        song: Song,
        solo: Set<Track>,
        effect: LiveEffect?,
        frames: Int,
        onNote: (note: Note, frameOffset: Int) -> Unit
    ) {
        if (song.swing != swing) {
            // Rasterposition beibehalten, damit beim Umschalten kein Ton doppelt fällt oder ausbleibt
            time = gridToTime(timeToGrid(time, swing), song.swing)
            swing = song.swing
        }
        val bars = song.bars
        bar %= bars

        tapeFactor = if (effect == LiveEffect.TAPE_STOP) {
            (tapeFactor - frames.toFloat() / sampleRate * TAPE_DECAY_PER_SEC).coerceAtLeast(MIN_TAPE_FACTOR)
        } else {
            1f
        }
        val perFrame = song.bpm / 240.0 / sampleRate * tapeFactor
        val delta = perFrame * frames

        fun emit(note: Note, distance: Double) {
            if (song.isAudible(note.track, solo)) {
                onNote(note, (distance / perFrame).toInt().coerceIn(0, frames - 1))
            }
        }

        val stutter = effect == LiveEffect.STUTTER
        if (stutter && !isStuttering) {
            stutterStart = time
            stutterBar = bar
            stutterOffset = 0.0
        }
        isStuttering = stutter

        if (stutter) {
            stutterBar %= bars
            val end = stutterOffset + delta
            for (note in song.notes) {
                val noteTime = gridToTime(note.step / Song.STEPS.toDouble(), swing)
                val distance = when {
                    note.bar == stutterBar && noteTime >= stutterStart -> noteTime - stutterStart
                    note.bar == (stutterBar + 1) % bars -> noteTime + 1.0 - stutterStart
                    else -> continue
                }
                if (distance >= STUTTER_LENGTH) continue
                if (distance >= stutterOffset && distance < end) {
                    emit(note, distance - stutterOffset)
                } else if (distance < end - STUTTER_LENGTH) {
                    emit(note, STUTTER_LENGTH - stutterOffset + distance)
                }
            }
            stutterOffset = end % STUTTER_LENGTH
            val position = stutterStart + stutterOffset
            time = position % 1.0
            bar = if (position >= 1.0) (stutterBar + 1) % bars else stutterBar
            return
        }

        val nextBar = (bar + 1) % bars
        val end = time + delta
        for (note in song.notes) {
            val noteTime = gridToTime(note.step / Song.STEPS.toDouble(), swing)
            // Exakt dieselben Grenzwerte wie beim Setzen von time, damit an Blockgrenzen nichts verloren geht
            if (note.bar == bar && noteTime >= time && noteTime < end) {
                emit(note, noteTime - time)
            } else if (note.bar == nextBar && noteTime < end - 1.0) {
                emit(note, 1.0 - time + noteTime)
            }
        }
        if (end >= 1.0) {
            time = end - 1.0
            bar = nextBar
        } else {
            time = end
        }
    }

    private companion object {
        const val STUTTER_LENGTH = 1.0 / 16.0
        const val MIN_TAPE_FACTOR = 0.15f
        const val TAPE_DECAY_PER_SEC = (1f - MIN_TAPE_FACTOR) / 0.6f
    }
}

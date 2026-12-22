package com.example.loopsynth

import kotlin.math.floor

/** Anteil des ersten 16tels an einem 8tel je Swing-Stufe (gerade, leicht, stark). */
internal val SWING_RATIOS = doubleArrayOf(0.5, 0.57, 0.64)

/** Rasterposition [0..1) → Zeitposition im Takt: Das zweite 16tel jedes 8tels kommt später. */
internal fun gridToTime(x: Double, swing: Int): Double = warpEighths(x, 0.5, SWING_RATIOS[swing])

/** Umkehrung von [gridToTime]. */
internal fun timeToGrid(time: Double, swing: Int): Double = warpEighths(time, SWING_RATIOS[swing], 0.5)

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

    /** Aktuelle Position im Raster [0..1), passend zu [LoopNode.x]. */
    val x: Float get() = timeToGrid(time, swing).toFloat().coerceIn(0f, 0.9999f)

    /** Geschwindigkeits- und Tonhöhenfaktor des Tape-Stop-Effekts. */
    var tapeFactor = 1f
        private set

    private var time = 0.0
    private var swing = 0

    private var isStuttering = false
    private var stutterStart = 0.0
    private var stutterBar = 0
    private var stutterOffset = 0.0

    /** Rückt um [frames] Samples vor und meldet jeden hörbaren Ton mit seinem Versatz im Block. */
    fun advance(state: LoopUiState, frames: Int, onNote: (node: LoopNode, frameOffset: Int) -> Unit) {
        if (state.swing != swing) {
            // Rasterposition beibehalten, damit beim Umschalten kein Ton doppelt fällt oder ausbleibt
            time = gridToTime(timeToGrid(time, swing), state.swing)
            swing = state.swing
        }
        val bars = state.bars
        bar %= bars

        tapeFactor = if (state.activeDjEffect == 2) {
            (tapeFactor - frames.toFloat() / sampleRate * TAPE_DECAY_PER_SEC).coerceAtLeast(MIN_TAPE_FACTOR)
        } else {
            1f
        }
        val perFrame = state.bpm / 240.0 / sampleRate * tapeFactor
        val delta = perFrame * frames

        fun emit(node: LoopNode, distance: Double) {
            if (node.instrumentType !in state.mutedInstruments) {
                onNote(node, (distance / perFrame).toInt().coerceIn(0, frames - 1))
            }
        }

        val stutter = state.activeDjEffect == 0
        if (stutter && !isStuttering) {
            stutterStart = time
            stutterBar = bar
            stutterOffset = 0.0
        }
        isStuttering = stutter

        if (stutter) {
            stutterBar %= bars
            val end = stutterOffset + delta
            for (node in state.nodes) {
                val noteTime = gridToTime(node.x.toDouble(), swing)
                val distance = when {
                    node.bar == stutterBar && noteTime >= stutterStart -> noteTime - stutterStart
                    node.bar == (stutterBar + 1) % bars -> noteTime + 1.0 - stutterStart
                    else -> continue
                }
                if (distance >= STUTTER_LENGTH) continue
                if (distance >= stutterOffset && distance < end) {
                    emit(node, distance - stutterOffset)
                } else if (distance < end - STUTTER_LENGTH) {
                    emit(node, STUTTER_LENGTH - stutterOffset + distance)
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
        for (node in state.nodes) {
            val noteTime = gridToTime(node.x.toDouble(), swing)
            // Exakt dieselben Grenzwerte wie beim Setzen von time, damit an Blockgrenzen nichts verloren geht
            if (node.bar == bar && noteTime >= time && noteTime < end) {
                emit(node, noteTime - time)
            } else if (node.bar == nextBar && noteTime < end - 1.0) {
                emit(node, 1.0 - time + noteTime)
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

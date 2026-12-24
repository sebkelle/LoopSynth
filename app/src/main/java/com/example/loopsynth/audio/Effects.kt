package com.example.loopsynth.audio

private class CombFilter(private val delaySamples: Int, private val feedback: Float = 0.70f) {
    private val buffer = FloatArray(delaySamples)
    private var pos = 0

    fun process(input: Float): Float {
        val out = buffer[pos]
        buffer[pos] = input + (out * feedback)
        pos = (pos + 1) % delaySamples
        return out
    }
}

internal class ReverbEffect {
    // 3 parallel comb filter delays (~29ms, ~37ms, ~43ms at 44100Hz)
    // 29ms = 1279 samples, 37ms = 1632 samples, 43ms = 1896 samples
    private val comb1 = CombFilter(1279, 0.74f)
    private val comb2 = CombFilter(1632, 0.71f)
    private val comb3 = CombFilter(1896, 0.68f)

    fun process(input: Float): Float {
        val c1 = comb1.process(input)
        val c2 = comb2.process(input)
        val c3 = comb3.process(input)
        return (c1 + c2 + c3) * 0.35f
    }
}

/**
 * Smooth 1-pole low-pass filter (cutoff ~350 Hz @ 44100 Hz) with subtle resonance boost for underwater master effect.
 */
internal class UnderwaterFilter {
    private var lpState = 0.0f
    private var prevLpState = 0.0f
    private val alpha = (TWO_PI * 350.0f / AudioEngine.SAMPLE_RATE).coerceIn(0.01f, 0.99f)
    private val resonance = 0.25f

    fun process(input: Float): Float {
        val resFeedback = (lpState - prevLpState) * resonance
        prevLpState = lpState
        lpState += alpha * (input - lpState + resFeedback)
        return lpState * 1.15f
    }
}
